# Gestão de Férias: documentação completa do projeto

Documento de passagem para retomar o projeto em outra conta do Claude, sem o histórico da conversa original. Tudo o que a próxima conversa precisa saber está aqui e no código do ZIP. A versão do app descrita é a **1.2.1** (a função Update entrou na 1.2.0).

## 1. Como usar este documento em outra conta

1. Crie uma conversa nova (ou um Projeto) na outra conta.
2. Anexe o `ferias-colaboradores.zip` e este arquivo `DOCUMENTACAO-PROJETO.md`.
3. Cole o texto da seção 11 ("Prompt de retomada") como primeira mensagem.

O ZIP já contém este arquivo na raiz. O código é suficiente para recompilar o app; este texto explica o porquê das decisões e o que ficou pendente.

## 2. O que é o app

Aplicativo Android (Android 13 ou superior) para cadastrar e acompanhar as férias de colaboradores. Funciona offline; os dados ficam no próprio aparelho (localStorage da WebView). O nome na instalação é "Gestão de Férias", o identificador é `br.com.willian.ferias`, e o ícone é um guarda-sol sobre um calendário (adaptativo, gerado por `tools/gerar_icones.py`).

Telas (barra inferior com 5 botões):

| Tela | O que faz |
|---|---|
| Resumo | Quem está de férias hoje, saídas dos próximos 60 dias, pendências com botão Aprovar |
| Cadastros | Lista com busca (nome ou matrícula) e filtros por setor e situação; toque no cartão para editar ou excluir |
| Calendário | Mês com destaque de cor quando é o mês atual, dia de hoje marcado, bolinha vermelha nos dias com férias, coluna com o número da semana, respeita os filtros, toque no dia lista quem está de férias, deslizar troca o mês |
| Exportar | PDF A4 retrato (indicadores, resumo por setor, tabela paginada, rodapé "Página X de Y"); escopo completo ou período específico, com filtro opcional por setor |
| Opções | No topo, o cartão **Atualização do app** (verifica as Releases do GitHub, selo verde na aba quando há versão nova, instala por cima). Depois: backup automático (pasta do Android e frequência), importação do banco (substituir ou mesclar, com desfazer), cópia do banco para compartilhar, e no fim: dados do desenvolvedor, versão atual e data da última atualização |

O botão **+ Novo** aparece só em Resumo e Cadastros (pedido do usuário; controlado em `renderScreen`, que também põe a classe `sem-fab` em `#main` para reduzir o espaço no fim das outras telas).

Formulário de cadastro (botão + Novo): nome, matrícula (opcional), setor, início, fim, situação (aprovada ou pendente), observações. Mostra os dias corridos e a data de retorno, avisa quando passa de 30 dias, quando tem menos de 5 dias e quando outro colaborador do mesmo setor tem férias no período. As datas podem ser **digitadas** (máscara dd/mm/aaaa) ou escolhidas num calendário próprio em que tocar no mês ou no ano abre uma grade para pular direto.

Registro de dados: `{ id, nome, matricula, setor, inicio, fim, status, obs }`, com datas em ISO `AAAA-MM-DD` e `status` igual a `aprovada` ou `pendente`. A situação exibida (Pendente, Programada, Em férias, Concluída) é calculada na hora, não gravada.

## 3. Tecnologia

- **App**: um único arquivo HTML com JavaScript puro (estilo ES5, dentro de uma IIFE), sem framework.
- **Empacotamento**: Capacitor 6.2.x (Android), `webDir` = `www`. Plugins oficiais Filesystem e Share (entrega do PDF) e dois plugins próprios em Java (`Backup` e `Update`).
- **PDF**: jsPDF 2.5.1, embutido em `www/vendor/jspdf.umd.min.js` para funcionar sem internet.
- **Android**: minSdk 33, compile e target 34, Java 17.
- **Compilação**: GitHub Actions (`.github/workflows/build-apk.yml`). O projeto Android **não está no repositório**: é gerado a cada build com `npx cap add android`, e os arquivos de `android-overrides/` são copiados por cima.
- **Fontes**: Bricolage Grotesque e Atkinson Hyperlegible via Google Fonts, com alternativas do sistema (sem internet o app usa as do sistema).
- **Tema**: claro e escuro automático, tokens de cor em `tools/head.html` (`--bg --surface --ink --muted --line --brand --sun --alert`).

## 4. Estrutura do repositório

```
ferias-colaboradores/
├── .github/workflows/build-apk.yml   receita do build (atenção ao ponto no início de .github)
├── android-overrides/
│   ├── debug.keystore                chave de assinatura fixa (PKCS12, alias androiddebugkey, senha android)
│   ├── java/br/com/willian/ferias/   MainActivity, BackupPlugin, BackupCore, BackupWorker, UpdatePlugin, UpdateFileProvider
│   └── res/                          ícone adaptativo (mipmap-*), splash, xml do ícone, xml/ferias_update_paths.xml
├── capacitor.config.json
├── package.json                      gravado por build.py (a versão que vale para o build vem de www/index.html)
├── tools/
│   ├── head.html                     <title>, fontes, todo o CSS
│   ├── body.html                     marcação + todo o JavaScript do app
│   ├── build.py                      gera www/index.html e tools/simulacao.html
│   ├── simulacao.html                versão com dados de exemplo (gerada)
│   └── gerar_icones.py               gera os PNG do ícone
├── www/
│   ├── index.html                    app real, gerado (é o que entra no APK)
│   └── vendor/jspdf.umd.min.js
├── README.md                         instruções de uso e de build para o usuário
└── DOCUMENTACAO-PROJETO.md           este arquivo
```

**Regra central**: nunca edite `www/index.html` nem `tools/simulacao.html` à mão. Edite `tools/head.html` e `tools/body.html` e rode `python3 tools/build.py`, que também grava a versão no `package.json`.

## 5. Como o app é montado (`tools/build.py`)

`head.html` + `body.html` viram dois arquivos. No `body.html` há marcadores substituídos pelo script:

- `__DEMO__`: `false` no app real, `true` na simulação (com dados de exemplo, banner e backup simulado).
- `__JSPDF__`: caminho local no app real, CDN (cdnjs) na simulação.
- `__VERSION__` e `__BUILD_DATE__`: versão (constante `VERSION` em `build.py`) e data do dia do build.

Para lançar uma versão nova: altere `VERSION` em `tools/build.py`, atualize a lista `NOVIDADES` em `body.html`, rode `python3 tools/build.py`, e envie ao GitHub pelo menos `tools/*`, `www/index.html` e `package.json`.

## 6. Mapa do JavaScript (`tools/body.html`)

Funções principais, na ordem em que aparecem: `seed` (dados de exemplo, só na simulação), `load` e `save` (localStorage, `save` também chama `syncNative`), `situacao`, `filtered`, `cardHTML`, `viewResumo`, `resultsCad`, `calHTML` (inclui coluna de semanas via `isoWeek`), `resultsCal`, `renderScreen`, `go`, `viewExport`, `expRecords`, `renderExpRes`, `buildPdf` (jsPDF), `entregarPdf` e `gerarPdf` (gravam em cache e abrem o compartilhar), backup (`bridge`, `backupJSON`, `syncNative`, `catchUp`, `bkPick`, `bkNow`, `bkToggle`, `bkFreq`), importação (`validISO`, `impParse`, `impRead`, `impApply`, `impUndo`), `viewOpcoes`, campo de data (`dateField`, `maskDate`, `parseBR`, `getDate`, `setDate`, `pkOpen`, `pkRender`, `pkStep`, `pkBind`) e formulário (`setErr`, `updateCalc`, `openForm`, `closeForm`, `submitForm`, `askDelete`). Os eventos da tela principal usam delegação em `#main`.

Chaves do localStorage: `gestao-ferias.v1` (dados), `gestao-ferias.antes-importacao` (cópia para desfazer importação), `gestao-ferias.update` (última verificação, versão encontrada, versão ignorada, frequência e horário da busca automática), `gestao-ferias.mock` (backup simulado, só na simulação).

Funções do Update (bloco "atualização pelas Releases do GitHub", logo antes de `viewOpcoes`): `upLoad`, `upSave`, `upParseTag`, `upParseRelease`, `upHasNew`, `upBadgeOn`, `upBadge`, `upFetchReal`, `upSimular`, `upCheck`, `upDue`, `upAuto`, `upBar`, `upWatch`, `upSimDownload`, `upInstall`, `upInfo`, `upInit`, `upNotesHTML`, `viewUpdate` e `upAction` (cliques com `data-up="..."`).

Constantes que o dono pode querer mudar: `DEV = { nome: 'Willian', contato: <e-mail do desenvolvedor> }`, `VERSION`, `NOVIDADES` e, no bloco do Update, `UPDATE_REPO` (hoje `willianwrr1-oss/ferias`: confirmado em uso; se o repositório mudar de nome, trocar essa linha em `tools/body.html` e rodar o `build.py`).

O módulo expõe `window.GestaoFerias = { buildPdf, impParse, upParseTag, upParseRelease, upDue, upState }` para testes.

## 7. Backup automático (código nativo)

- Plugin Capacitor `Backup` (Java) com `status`, `pickFolder`, `configure`, `syncData`, `backupNow`.
- A pasta é escolhida com o seletor do Android (`ACTION_OPEN_DOCUMENT_TREE`) e a permissão é persistida. O Android não deixa escolher a raiz do armazenamento nem a pasta Download.
- Os dados são espelhados num arquivo interno (`ferias-data.json`) a cada alteração, para que o agendador consiga gravar o backup com o app fechado.
- Agendamento por WorkManager 2.9.1 (`PeriodicWorkRequest`, política UPDATE). Frequências: 6 h, 12 h, diário, semanal. Guarda as 10 cópias mais recentes. Arquivos: `ferias-backup-AAAA-MM-DD_HH-mm-ss.json`.
- Se a cópia estiver atrasada (economia de bateria do Android), o JavaScript faz uma nova ao abrir o app (`catchUp`).
- `MainActivity` registra o plugin **antes** de `super.onCreate`. A dependência `androidx.work:work-runtime:2.9.1` é inserida no `build.gradle` pelo workflow.
- Fora do Android (navegador, simulação) a função fica desativada com aviso, e a simulação usa um backup de mentira.

## 7A. Atualização pelo próprio app (Update)

Função da versão 1.2.0, feita a partir do prompt "Update via Releases". O app procura a versão nova nas Releases do repositório e deixa o usuário decidir; a atualização entra por cima do app instalado, mantendo os dados.

**Regras que não podem mudar**
- A chave `android-overrides/debug.keystore` e o `applicationId` (`br.com.willian.ferias`) nunca mudam. Chave diferente ou `versionCode` menor ou igual ao instalado = "App não instalado".
- O `versionCode` é calculado no workflow (minutos desde 1970) e sempre cresce.
- O número da versão tem uma fonte só: `VERSION` em `tools/build.py` (vai para `www/index.html`). O workflow lê `var VERSION = '...'` de `www/index.html` e usa o mesmo número no `versionName`, na tag e no nome da Release.
- O repositório precisa ser **público** (a API do GitHub é lida sem login).

**Release (feita pelo workflow)**
- Tag no formato `v<versão>-<versionCode>`, por exemplo `v1.2.0-29965751`. O app compara só o número depois do último hífen com o `versionCode` instalado.
- APK com nome fixo `Gestao-de-Ferias.apk`.
- Texto da Release: as `NOVIDADES` de `www/index.html` em lista, uma linha `versionCode: N` e as instruções de instalação manual (o app mostra só o que vem antes da linha `versionCode:`).

**No app (Opções, cartão no topo)**
- `GET https://api.github.com/repos/<UPDATE_REPO>/releases/latest`, com tempo limite de 12 s. Erros (sem internet, 404, 403/429, JSON estranho, sem .apk, tag fora do padrão) viram mensagem clara e não travam o app.
- Há versão nova quando o `versionCode` da tag é maior que o instalado (lido do Android por `Update.info()`).
- Selo: círculo verde (#1D9E75) com "!" amarelo (#FAC775) e halo que pulsa sobre o ícone da aba Opções (sem animação quando o aparelho pede para reduzir animações). "Ignorar esta versão" tira o selo daquela versão; depois o botão vira "Voltar a avisar". "Agora não" só recolhe o cartão.
- Busca: manual ("Verificar agora") ou automática (só quando pedir, ao abrir o app, uma vez por dia ou uma vez por semana, com horário). A automática roda com o app aberto (ao abrir, ao voltar para ele e a cada minuto, respeitando o horário) e não insiste: no máximo uma tentativa a cada 30 minutos. Busca com o app fechado exigiria WorkManager e não foi feita.
- **Nada é baixado nem instalado sem tocar em "Atualizar agora".**
- Fora do app instalado (navegador, simulação) existe o botão "Simular nova versão".

**Parte nativa (`UpdatePlugin.java`, plugin `Update`)**
- `info()`: `versionCode`, `versionName` e se o app já pode instalar APKs. `status()`: andamento do download (o JavaScript consulta a cada 400 ms; o plugin também emite o evento `progress`). `cleanup()`: apaga `cache/update/` se não houver download em andamento (chamado toda vez que o app abre). `install({url})`: se `canRequestPackageInstalls()` for falso, abre a tela de "Instalar apps desconhecidos" do próprio app e devolve `need_permission` (o app explica: ative, volte e toque de novo). Se for verdadeiro, baixa numa thread (só https, seguindo redirecionamentos na mão, porque o GitHub redireciona para outro domínio), grava em `cache/update/Gestao-de-Ferias.apk`, confere tamanho mínimo (1 MB), tamanho recebido e o nome do pacote com `getPackageArchiveInfo`, e abre o instalador com `FileProvider` + `ACTION_VIEW`.
- `UpdateFileProvider` é uma subclasse vazia de `FileProvider` com authority `${applicationId}.updates` e caminhos em `res/xml/ferias_update_paths.xml` (`<cache-path name="update" path="update/"/>`). Não se reaproveita o FileProvider do Capacitor.
- Se o download falhar, o app **não** abre o navegador sozinho: mostra o motivo e oferece o botão "Baixar pelo navegador".
- A confirmação final do Android ("Deseja atualizar este app?") sempre aparece. O APK baixado é apagado na abertura seguinte do app (não dá para apagar durante a instalação).

**Workflow:** o passo "Preparar a atualização pelo app" cria sozinho o XML e a classe `UpdateFileProvider` se não vierem de `android-overrides/`, e põe no `AndroidManifest.xml` gerado a permissão `REQUEST_INSTALL_PACKAGES` e o `<provider>`. Assim um arquivo esquecido no upload não derruba o build com `AAPT: resource xml/... not found`.

**Primeira instalação:** a 1.2.0 precisa ser instalada **manualmente** (baixando o APK em Releases), porque o app instalado antes dela não tem o código nativo do Update. Dali em diante as atualizações podem ser feitas por dentro do app.

**Pasta Segura:** se o app estiver instalado lá, é uma cópia separada e precisa ser atualizada nas duas.

**Estado:** a 1.2.0 compilou no GitHub, foi instalada no celular do usuário e a consulta às Releases respondeu "Você está na versão mais recente" (captura de 22/12/2026), o que confirma o `UPDATE_REPO`. Falta confirmar no aparelho o download e a instalação por dentro do app; a 1.2.1 é a primeira oportunidade. Testado no navegador (Playwright, com o Capacitor simulado): verificação, selo, ignorar, permissão, progresso, falha de download, erros de rede, regras de horário da busca automática, tema escuro e simulação. Java conferido só com `javac` contra stubs.

## 8. Build e instalação (o que o workflow faz)

Etapas de `build-apk.yml`: checkout, Node 20, Java 17 (Temurin), cache do Gradle (`~/.gradle/caches` e `wrapper`), **definir versão e versionCode** (lê `www/index.html`), `npm install`, `npx cap add android`, **etapa de ajustes**, **preparar o Update** (permissão, FileProvider, XML), `npx cap sync android`, `./gradlew assembleDebug` (até 4 tentativas, com espera crescente, por causa do erro 429 do Maven Central), renomear o APK, conferir versão e assinatura (resumo da execução), montar o texto da Release, guardar como artefato, publicar em Releases (tag `v<versão>-<versionCode>`) e escrever um link direto no resumo.

A etapa de ajustes: copia `res/` e `java/` por cima do projeto gerado; copia `debug.keystore` para `~/.android/` **e** para `android/app/`; define `minSdkVersion = 33`; define `versionCode` como minutos desde 1970 (`date +%s` dividido por 60) e `versionName` lido de `www/index.html` (o mesmo número que aparece em Opções); injeta no `build.gradle` um bloco `signingConfigs { debug { ... } }` apontando para `debug.keystore`; e acrescenta a dependência do WorkManager.

Disparos: a cada push em qualquer branch e manualmente em Actions > Gerar APK > Run workflow. O APK sai em **Releases** (Assets, arquivo `Gestao-de-Ferias.apk`) e no **Summary** da execução. Não baixe "Source code (zip)" nem "Source code (tar.gz)": são só o código. O artefato do fim da execução é um ZIP com o APK dentro.

## 9. Problemas já enfrentados e o que foi decidido

| Sintoma | Causa | Solução |
|---|---|---|
| Baixava um `.tar` em vez de `.apk` | O workflow não existia: o arquivo estava em `github/workflows/` (sem o ponto). O que rodava era só o `pages-build-deployment` | Caminho correto: `.github/workflows/build-apk.yml` |
| Commit não disparava o Actions | Gatilho original só em `main` e `master` | Gatilho em todas as branches, mais execução manual |
| Atualizar por cima do app instalado falha ("App não instalado") | Ver abaixo | Em andamento |

**Atualização por cima do app instalado (pendência principal).** Para o Android aceitar uma atualização, o APK novo precisa ter a mesma assinatura e um `versionCode` maior ou igual ao instalado. Foram corrigidos dois pontos: (1) o `versionCode` usava o número da execução do GitHub, que volta para 1 quando o repositório é refeito, e passou a ser baseado no horário; (2) a chave de assinatura fixa agora é declarada explicitamente no `build.gradle`, em vez de depender da cópia para `~/.android`. Também foi adicionada ao Summary de cada build a linha "Dados do APK", com o `versionCode` e duas assinaturas SHA-256: a do APK e a esperada. A impressão digital esperada da chave do projeto começa em `B4:69:A5:B3` (completa: `B4:69:A5:B3:CC:73:7B:F2:30:51:CF:E5:5D:28:B8:BB:A2:F8:8E:AF:E1:64:56:B6:2C:72:8D:67:79:25:72:31`).

Estado: a 1.1.2 (assinatura explícita) foi tratada como validada pelo usuário ao pedir a implementação seguinte. A confirmação definitiva de "atualizar por cima" vem de instalar a 1.2.0 sobre a 1.1.2 (ou qualquer build seguinte sobre ela). Se aparecer "App não instalado", o roteiro de verificação continua valendo:
1. Commit do `build-apk.yml` atual e esperar o build.
2. No Summary, as duas assinaturas devem ser iguais.
3. Desinstalar o app antigo uma única vez (o instalado pode ter sido assinado por outra chave) e instalar o APK novo. Antes de desinstalar, usar o backup em Opções.
4. Gerar um build seguinte e testar a atualização por cima. Se funcionar, a pendência está resolvida.
5. Se não funcionar, pedir o texto exato do erro do Android e as duas assinaturas.

Observações sobre a chave: `debug.keystore` é uma chave de **teste** que vai junto no repositório, de propósito, para qualquer build sair com a mesma assinatura. Serve para uso pessoal; para publicar na Play Store seria preciso uma chave de lançamento própria, mantida em segredo.

## 10. Testes e limites do ambiente onde o projeto foi feito

- Testes funcionais com jsdom (Node) sobre `tools/simulacao.html` e `www/index.html`: navegação, calendário e semanas, filtros, cadastro, validações, datas digitadas e calendário de escolha, exportação, PDF, backup simulado, importação. Os scripts ficaram no ambiente da conversa antiga e **não estão no ZIP**; para refazer, escreva novos com `jsdom`.
- O PDF foi conferido renderizando as páginas com `pdftoppm`.
- O código Java foi só compilado (javac contra o `android.jar` real, com stubs). **Nunca houve um build Gradle completo no ambiente de desenvolvimento** (sem acesso ao Maven). Se o build do GitHub falhar, o primeiro passo é pegar o nome da etapa e o texto do erro no log.
- A simulação existia como Artifact do claude.ai (link da conta antiga, que não é transferido). Na conta nova, publique `tools/simulacao.html` de novo se quiser a prévia. No Artifact o download de arquivo fica bloqueado (o app avisa).

## 11. Prompt de retomada (cole na conversa nova)

> Estou retomando um projeto: app Android "Gestão de Férias" (Capacitor 6, HTML/JS puro, build pelo GitHub Actions). Anexei o ZIP do projeto e o arquivo DOCUMENTACAO-PROJETO.md, que explica tudo. Leia a documentação inteira antes de qualquer coisa e confirme em poucas linhas o que entendeu.
>
> Regras de trabalho: respondo e escrevo em português do Brasil; só tenho acesso à interface web do GitHub (não uso terminal), então toda instrução deve ser em cliques e colar arquivos no site; mande sempre os arquivos alterados ou o ZIP completo; teste o que puder antes de entregar; escreva de forma natural e direta, sem fórmulas prontas.
>
> Primeira tarefa: [descreva aqui a próxima mudança, ou: "ajude a resolver a atualização do APK por cima do app instalado, seguindo o roteiro da seção 9"].

## 12. Preferências do usuário (resumo)

- Idioma: português do Brasil.
- Compilação somente pela interface web do GitHub, sem comandos de terminal.
- Quer ver uma simulação antes da versão final de mudanças grandes.
- Textos naturais, específicos e sem estrutura mecânica ou repetitiva.
- Entrega preferida: só os arquivos alterados desde a revisão anterior, em pastas com os caminhos do repositório (avisando quais são novos); o pacote completo, incluindo `.github`, só quando ele pedir.

## 13. Histórico de versões

| Versão | O que entrou |
|---|---|
| 1.0.0 | Resumo, Cadastros, Calendário (mês atual destacado, bolinha vermelha, filtros), ícone adaptativo |
| 1.1.0 | Exportar em PDF (completo ou período), coluna de semanas no calendário, backup automático, importação do banco, seção Sobre em Opções, chave de assinatura fixa |
| 1.1.1 | Datas digitáveis com máscara e calendário com troca rápida de ano e mês; correção do `versionCode` |
| 1.1.2 | Alinhamento de Matrícula e Setor no formulário; assinatura explícita no `build.gradle`; conferência de versão e assinatura no Summary |
| 1.2.0 | Função Update em Opções: verifica as Releases do GitHub, selo na aba, busca automática, download e instalação dentro do app; workflow com tag `v<versão>-<versionCode>`, texto da Release com as novidades, tentativas e cache do Gradle |
| 1.2.1 | Botão + Novo só em Resumo e Cadastros |

## 14. Ideias de próximos passos (não pedidas ainda)

- Confirmar no aparelho a atualização por dentro do app, da 1.2.0 para a 1.2.1 (seção 7A).
- Busca da atualização com o app fechado (exigiria WorkManager).
- Opção de alterar o nome e o contato do desenvolvedor sem recompilar.
- Saldo de férias por colaborador (período aquisitivo).
- Chave de assinatura de lançamento, se um dia o app for distribuído fora do uso pessoal.
