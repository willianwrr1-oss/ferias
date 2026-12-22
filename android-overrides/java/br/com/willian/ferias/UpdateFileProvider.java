package br.com.willian.ferias;

/**
 * FileProvider só do Update (authority "${applicationId}.updates"). Uma subclasse própria evita
 * o conflito com o FileProvider que o Capacitor já declara no manifesto.
 */
public class UpdateFileProvider extends androidx.core.content.FileProvider {
}
