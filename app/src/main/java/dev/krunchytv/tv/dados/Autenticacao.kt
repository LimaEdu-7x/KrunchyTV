package dev.krunchytv.tv.dados

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Estado da página de login.
 *
 * [CodigoExibido.expiraEm] é epoch em milissegundos; a tela calcula o que falta.
 */
sealed interface EstadoAutenticacao {
    data object Ocioso : EstadoAutenticacao
    data object Carregando : EstadoAutenticacao
    data class CodigoExibido(
        val codigo: String,
        val url: String,
        val expiraEm: Long,
        val urlQr: String? = null,
    ) : EstadoAutenticacao
    data object Autorizado : EstadoAutenticacao
    data class Erro(val codigoErro: CodigoErro, val detalhe: String? = null) : EstadoAutenticacao
}

/**
 * Login na conta Crunchyroll, por e-mail e senha ou por código de dispositivo
 * (a TV mostra código e endereço; o usuário confirma no celular e a TV consulta
 * até autorizar ou expirar).
 *
 * Regras:
 * - A senha só atravessa a chamada: nunca é guardada, logada nem devolvida.
 * - O token vai para armazenamento cifrado ([SessaoSegura], mesmo esquema do cofre).
 * - Nada de conta para terceiros, de contornar assinatura, região ou DRM.
 */
interface AutenticacaoRepositorio {
    val estado: StateFlow<EstadoAutenticacao>

    /** (a) E-mail e senha. Termina em [EstadoAutenticacao.Autorizado] ou [EstadoAutenticacao.Erro]. */
    suspend fun entrarComEmail(email: String, senha: String)

    /** (b) Pede o código ao serviço e passa a [EstadoAutenticacao.CodigoExibido]. */
    suspend fun iniciarCodigoDispositivo()

    /** (b) Consulta o serviço uma vez (a tela repete no intervalo): autoriza, expira ou segue. */
    suspend fun consultarCodigoDispositivo()

    /** Intervalo sugerido entre consultas; cresce se o servidor pedir slow_down. */
    val intervaloConsultaMs: Long get() = 5_000

    /** Sai da conta: revoga/apaga o token guardado. */
    suspend fun sair()

    fun cancelar()
}

/**
 * URL que vai no QR do login por código.
 *
 * Usa `verification_uri_complete` quando a resposta do device code traz (RFC 8628).
 * Senão monta a página de ativação com o código no parâmetro `code`, que é o nome lido
 * pelo próprio bundle público de crunchyroll.com/activate. O texto na tela continua
 * mostrando o endereço curto e o código para digitar à mão.
 */
fun urlDoQr(
    codigo: String,
    verificationUri: String? = null,
    verificationUriComplete: String? = null,
): String {
    val completa = verificationUriComplete?.trim()?.takeIf { it.isNotBlank() && urlPermitida(it) }
    if (completa != null) return completa
    val base = urlDeAtivacao(verificationUri)
    val separador = if ('?' in base) '&' else '?'
    val codificado = java.net.URLEncoder.encode(codigo, "UTF-8").replace("+", "%20")
    return base + separador + "code=" + codificado
}

/** Endereço curto mostrado na tela: só https em host da Crunchyroll; senão o oficial. */
fun urlDeAtivacao(verificationUri: String?): String =
    verificationUri?.trim()?.takeIf { it.isNotBlank() && urlPermitida(it) }
        ?: "https://www.crunchyroll.com/activate"

/** O QR e o texto só podem abrir https em host da Crunchyroll. */
private fun urlPermitida(url: String): Boolean = runCatching {
    val uri = java.net.URI(url)
    uri.scheme == "https" && TransporteHttpUrlConnection.hostPermitido(uri.host)
}.getOrDefault(false)

/**
 * Implementação falsa para o Telas montar a página sem rede.
 *
 * Por padrão simula sucesso: e-mail válido autoriza na hora e o código autoriza na
 * segunda consulta. [relogio] é injetável para testar expiração.
 */
class AutenticacaoFalsa(
    private val sessao: SessaoSegura? = null,
    private val relogio: () -> Long = System::currentTimeMillis,
    private val validadeCodigoMs: Long = 5 * 60_000,
    private val consultasAteAutorizar: Int = 2,
    private val codigo: String = "ABC123",
    private val url: String = "https://www.crunchyroll.com/activate",
    private val token: String = "token-falso",
) : AutenticacaoRepositorio {

    private val _estado = MutableStateFlow<EstadoAutenticacao>(EstadoAutenticacao.Ocioso)
    override val estado: StateFlow<EstadoAutenticacao> = _estado.asStateFlow()

    private var consultas = 0
    private var expiraEm = 0L

    override suspend fun entrarComEmail(email: String, senha: String) {
        _estado.value = EstadoAutenticacao.Carregando
        if (!email.contains("@") || email.isBlank() || senha.isBlank()) {
            _estado.value = EstadoAutenticacao.Erro(CodigoErro.LOGIN_INVALIDO)
            return
        }
        _estado.value = EstadoAutenticacao.Autorizado
        sessao?.guardar(token)
    }

    override suspend fun iniciarCodigoDispositivo() {
        _estado.value = EstadoAutenticacao.Carregando
        consultas = 0
        expiraEm = relogio() + validadeCodigoMs
        _estado.value = EstadoAutenticacao.CodigoExibido(codigo, url, expiraEm, urlDoQr(codigo, url))
    }

    override suspend fun consultarCodigoDispositivo() {
        if (_estado.value !is EstadoAutenticacao.CodigoExibido) return
        if (relogio() >= expiraEm) {
            _estado.value = EstadoAutenticacao.Erro(CodigoErro.TEMPO_ESGOTADO)
            return
        }
        consultas++
        if (consultas >= consultasAteAutorizar) {
            _estado.value = EstadoAutenticacao.Autorizado
            sessao?.guardar(token)
        }
    }

    override suspend fun sair() {
        sessao?.encerrar()
        _estado.value = EstadoAutenticacao.Ocioso
    }

    override fun cancelar() {
        _estado.value = EstadoAutenticacao.Ocioso
    }
}
