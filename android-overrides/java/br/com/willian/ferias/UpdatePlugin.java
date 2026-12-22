package br.com.willian.ferias;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Atualização do app pelas Releases do GitHub.
 * O JavaScript descobre a versão nova; aqui ficam só o que o WebView não consegue fazer:
 * saber o versionCode instalado, baixar o APK, conferir e abrir o instalador do Android.
 * O arquivo baixado fica em cache/update/ e é apagado na abertura seguinte do app.
 */
@CapacitorPlugin(name = "Update")
public class UpdatePlugin extends Plugin {

    private static final String DIR = "update";
    private static final String FILE_NAME = "Gestao-de-Ferias.apk";
    private static final long MIN_SIZE = 1_000_000L;
    private static final int MAX_REDIRECTS = 8;

    private static final AtomicBoolean DOWNLOADING = new AtomicBoolean(false);
    private static volatile long doneBytes = 0;
    private static volatile long totalBytes = 0;

    private File updateDir(Context ctx) {
        File d = new File(ctx.getCacheDir(), DIR);
        if (!d.exists()) {
            //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        }
        return d;
    }

    private void clearDir(Context ctx) {
        File d = new File(ctx.getCacheDir(), DIR);
        File[] list = d.listFiles();
        if (list == null) {
            return;
        }
        for (File f : list) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Versão instalada (versionCode e versionName) e se o Android já deixa este app instalar APKs. */
    @PluginMethod
    public void info(PluginCall call) {
        try {
            Context ctx = getContext();
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            JSObject o = new JSObject();
            long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            o.put("versionCode", code);
            o.put("versionName", pi.versionName == null ? "" : pi.versionName);
            o.put("canInstall", ctx.getPackageManager().canRequestPackageInstalls());
            call.resolve(o);
        } catch (Exception e) {
            call.reject("Não foi possível ler a versão instalada.");
        }
    }

    /** Andamento do download (o JavaScript consulta de tempos em tempos). */
    @PluginMethod
    public void status(PluginCall call) {
        JSObject o = new JSObject();
        o.put("downloading", DOWNLOADING.get());
        o.put("done", doneBytes);
        o.put("total", totalBytes);
        call.resolve(o);
    }

    /** Apaga o que sobrou em cache/update/ (só se não houver download em andamento). */
    @PluginMethod
    public void cleanup(PluginCall call) {
        if (!DOWNLOADING.get()) {
            try {
                clearDir(getContext());
            } catch (Exception ignored) {
                // limpeza é só higiene; não deve atrapalhar a abertura do app
            }
        }
        call.resolve();
    }

    /** Baixa o APK dentro do app e abre o instalador do Android. */
    @PluginMethod
    public void install(final PluginCall call) {
        final String url = call.getString("url");
        if (url == null || !url.startsWith("https://")) {
            call.reject("Endereço de download inválido (precisa ser https).");
            return;
        }
        final Context ctx = getContext();
        if (!ctx.getPackageManager().canRequestPackageInstalls()) {
            Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.getPackageName()));
            s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(s);
            } catch (Exception ignored) {
                // sem a tela de ajustes, o JavaScript explica o caminho manual
            }
            JSObject r = new JSObject();
            r.put("status", "need_permission");
            call.resolve(r);
            return;
        }
        if (!DOWNLOADING.compareAndSet(false, true)) {
            call.reject("Já existe um download em andamento.");
            return;
        }
        doneBytes = 0;
        totalBytes = 0;
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    clearDir(ctx);
                    File apk = download(ctx, url);
                    conferir(ctx, apk);
                    abrirInstalador(ctx, apk);
                    JSObject r = new JSObject();
                    r.put("status", "installing");
                    call.resolve(r);
                } catch (Exception e) {
                    try {
                        clearDir(ctx);
                    } catch (Exception ignored) {
                        // nada a fazer
                    }
                    String m = e.getMessage();
                    call.reject(m == null || m.isEmpty() ? "Falha ao baixar a atualização." : m);
                } finally {
                    DOWNLOADING.set(false);
                }
            }
        }, "ferias-update");
        t.start();
    }

    private File download(Context ctx, String first) throws Exception {
        String current = first;
        HttpURLConnection c = null;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            if (!current.startsWith("https://")) {
                throw new Exception("O download foi redirecionado para um endereço sem https.");
            }
            c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "GestaoDeFerias-Update");
            c.setRequestProperty("Accept", "application/octet-stream");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty()) {
                    throw new Exception("Redirecionamento sem destino (HTTP " + code + ").");
                }
                current = new URL(new URL(current), loc).toString();
                c = null;
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new Exception("O GitHub respondeu HTTP " + code + " ao baixar o arquivo.");
            }
            break;
        }
        if (c == null) {
            throw new Exception("Redirecionamentos demais ao baixar o arquivo.");
        }
        long total = c.getContentLengthLong();
        totalBytes = total > 0 ? total : 0;
        File part = new File(updateDir(ctx), FILE_NAME + ".part");
        File out = new File(updateDir(ctx), FILE_NAME);
        long written = 0;
        long lastEmit = 0;
        InputStream in = null;
        OutputStream os = null;
        try {
            in = c.getInputStream();
            os = new FileOutputStream(part);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                os.write(buf, 0, n);
                written += n;
                doneBytes = written;
                long now = System.currentTimeMillis();
                if (now - lastEmit >= 250) {
                    lastEmit = now;
                    JSObject p = new JSObject();
                    p.put("done", written);
                    p.put("total", totalBytes);
                    notifyListeners("progress", p);
                }
            }
            os.flush();
        } finally {
            try {
                if (os != null) {
                    os.close();
                }
            } catch (Exception ignored) {
                // já fechado
            }
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Exception ignored) {
                // já fechado
            }
            c.disconnect();
        }
        if (total > 0 && written != total) {
            throw new Exception("Download incompleto (" + written + " de " + total + " bytes). Tente de novo.");
        }
        if (written < MIN_SIZE) {
            throw new Exception("O arquivo baixado é pequeno demais para ser o app (" + written + " bytes).");
        }
        if (!part.renameTo(out)) {
            throw new Exception("Não foi possível guardar o arquivo baixado.");
        }
        JSObject p = new JSObject();
        p.put("done", written);
        p.put("total", written);
        notifyListeners("progress", p);
        return out;
    }

    private void conferir(Context ctx, File apk) throws Exception {
        PackageManager pm = ctx.getPackageManager();
        PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), 0);
        if (pi == null) {
            throw new Exception("O arquivo baixado não é um aplicativo válido.");
        }
        if (!ctx.getPackageName().equals(pi.packageName)) {
            throw new Exception("O arquivo baixado é de outro aplicativo (" + pi.packageName + ").");
        }
    }

    private void abrirInstalador(final Context ctx, File apk) throws Exception {
        Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".updates", apk);
        final Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        if (getActivity() != null) {
            getActivity().runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        ctx.startActivity(i);
                    } catch (Exception ignored) {
                        // sem instalador, o usuário ainda pode baixar pelo navegador
                    }
                }
            });
        } else {
            ctx.startActivity(i);
        }
    }
}
