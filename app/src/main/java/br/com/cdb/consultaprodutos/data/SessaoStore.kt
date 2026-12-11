package br.com.cdb.consultaprodutos.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Configuração e sessão do usuário, guardadas CRIPTOGRAFADAS no aparelho
 * (chave no Android Keystore). Nada disso fica no código-fonte.
 */
class SessaoStore(context: Context) {

    private val prefs: SharedPreferences = abrir(context)

    var urlApi: String
        get() = prefs.getString(K_URL, URL_PADRAO) ?: URL_PADRAO
        set(value) { prefs.edit().putString(K_URL, value).apply() }

    var lojaId: Long
        get() = prefs.getLong(K_LOJA, 1L)
        set(value) { prefs.edit().putLong(K_LOJA, value).apply() }

    var usuario: String?
        get() = prefs.getString(K_USUARIO, null)
        set(value) { prefs.edit().putString(K_USUARIO, value).apply() }

    /** Só é guardada se o usuário marcar "Lembrar senha"; permite reconectar sozinho. */
    var senha: String?
        get() = prefs.getString(K_SENHA, null)
        set(value) { prefs.edit().putString(K_SENHA, value).apply() }

    var accessToken: String?
        get() = prefs.getString(K_ACCESS, null)
        set(value) { prefs.edit().putString(K_ACCESS, value).apply() }

    var refreshToken: String?
        get() = prefs.getString(K_REFRESH, null)
        set(value) { prefs.edit().putString(K_REFRESH, value).apply() }

    var cookie: String?
        get() = prefs.getString(K_COOKIE, null)
        set(value) { prefs.edit().putString(K_COOKIE, value).apply() }

    // ---- Configuração da correção de estoque (ajustes no Varejo Fácil) ----

    /** Funcionário registrado nos ajustes de estoque (o login da API não informa). */
    var funcionarioId: Long?
        get() = prefs.getLong(K_FUNCIONARIO, -1L).takeIf { it > 0 }
        set(value) { prefs.edit().putLong(K_FUNCIONARIO, value ?: -1L).apply() }

    var localEstoqueId: Long
        get() = prefs.getLong(K_LOCAL, 1L)
        set(value) { prefs.edit().putLong(K_LOCAL, value).apply() }

    var tipoAjusteEntradaId: Long
        get() = prefs.getLong(K_TIPO_ENTRADA, 1L)
        set(value) { prefs.edit().putLong(K_TIPO_ENTRADA, value).apply() }

    var tipoAjusteSaidaId: Long
        get() = prefs.getLong(K_TIPO_SAIDA, 2L)
        set(value) { prefs.edit().putLong(K_TIPO_SAIDA, value).apply() }

    /** Alterações de preço feitas por este aparelho (JSON). A API não tem histórico de preço. */
    var historicoPrecosJson: String?
        get() = prefs.getString(K_HIST_PRECOS, null)
        set(value) { prefs.edit().putString(K_HIST_PRECOS, value).apply() }

    val temSessao: Boolean
        get() = !accessToken.isNullOrBlank() || !cookie.isNullOrBlank()

    /** Sessão expirada: descarta os tokens, mantém URL, loja e usuário. */
    fun limparTokens() {
        prefs.edit().remove(K_ACCESS).remove(K_REFRESH).remove(K_COOKIE).apply()
    }

    /** Botão "Sair": descarta tokens e senha guardada. */
    fun sair() {
        prefs.edit().remove(K_ACCESS).remove(K_REFRESH).remove(K_COOKIE).remove(K_SENHA).apply()
    }

    companion object {
        const val URL_PADRAO = "https://supermercadocarnaubais.varejofacil.com/api"
        private const val ARQUIVO = "sessao_varejo_facil"
        private const val K_URL = "url_api"
        private const val K_LOJA = "loja_id"
        private const val K_USUARIO = "usuario"
        private const val K_SENHA = "senha"
        private const val K_ACCESS = "access_token"
        private const val K_REFRESH = "refresh_token"
        private const val K_COOKIE = "cookie"
        private const val K_FUNCIONARIO = "funcionario_id"
        private const val K_LOCAL = "local_estoque_id"
        private const val K_TIPO_ENTRADA = "tipo_ajuste_entrada_id"
        private const val K_TIPO_SAIDA = "tipo_ajuste_saida_id"
        private const val K_HIST_PRECOS = "historico_precos"

        private fun criar(context: Context): SharedPreferences {
            val chave = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                ARQUIVO,
                chave,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }

        private fun abrir(context: Context): SharedPreferences =
            try {
                criar(context)
            } catch (e: Exception) {
                // Chave do Keystore perdida/corrompida (raro): recomeça do zero.
                context.deleteSharedPreferences(ARQUIVO)
                criar(context)
            }
    }
}
