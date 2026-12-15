package dev.krunchytv.tv.dados

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Autenticação real na Crunchyroll.
 *
 * - Código de TV (preferido): POST /auth/v1/device/code e /auth/v1/device/token,
 *   o fluxo de ativação em crunchyroll.com/activate documentado em
 *   ferramentas/AUTENTICACAO_CRUNCHYROLL.md (RFC 8628).
 * - E-mail e senha: POST /auth/v1/token com grant_type password, como nas etapas 1-3
 *   do protótipo. A senha só existe dentro da chamada.
 * - Em ambos, o refresh token vai cifrado para [SessaoSegura] e nunca é logado.
 *
 * Toda chamada roda em [dispatcher] (padrão Dispatchers.IO): a TelaLogin chama a partir
 * do escopo da composição, que é da thread principal, e rede na principal quebra no Android.
 */
class AutenticacaoCrunchyroll(
    private val sessao: SessaoCrunchyroll,
    private val relogio: () -> Long = System::currentTimeMillis,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val espera: suspend (Long) -> Unit = { delay(it) },
) : AutenticacaoRepositorio {

    private val _estado = MutableStateFlow<EstadoAutenticacao>(
        if (sessao.temSessao()) EstadoAutenticacao.Autorizado else EstadoAutenticacao.Ocioso,
    )
    override val estado: StateFlow<EstadoAutenticacao> = _estado.asStateFlow()

    private var deviceCode: String? = null
    private var expiraEm: Long = 0
    private var ultimaConsulta: Long = 0

    override val intervaloConsultaMs: Long get() = sessao.intervaloConsultaMs

    override suspend fun entrarComEmail(email: String, senha: String) {
        _estado.value = EstadoAutenticacao.Carregando
        executar {
            sessao.entrarComSenha(email.trim(), senha)
            EstadoAutenticacao.Autorizado
        }
    }

    override suspend fun iniciarCodigoDispositivo() {
        _estado.value = EstadoAutenticacao.Carregando
        executar {
            val json = sessao.pedirCodigoDispositivo()
            val codigo = json.optString("user_code")
            if (codigo.isBlank()) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
            deviceCode = json.optString("device_code")
            ultimaConsulta = 0
            expiraEm = expiracaoEmMs(json, relogio())
            EstadoAutenticacao.CodigoExibido(
                codigo = codigo,
                url = urlDeAtivacao(json.optString("verification_uri")),
                expiraEm = expiraEm,
                urlQr = urlDoQr(
                    codigo,
                    json.optString("verification_uri").takeIf { it.isNotBlank() },
                    json.optString("verification_uri_complete").takeIf { it.isNotBlank() },
                ),
            )
        }
    }

    override suspend fun consultarCodigoDispositivo() {
        val codigo = deviceCode ?: return
        if (_estado.value !is EstadoAutenticacao.CodigoExibido) return
        if (relogio() >= expiraEm) {
            _estado.value = EstadoAutenticacao.Erro(CodigoErro.CODIGO_EXPIRADO)
            return
        }
        // A tela pode consultar em intervalo fixo; aqui respeitamos o intervalo da API
        // (que cresce com slow_down).
        if (ultimaConsulta > 0) {
            val faltando = intervaloConsultaMs - (relogio() - ultimaConsulta)
            if (faltando > 0) espera(faltando)
        }
        ultimaConsulta = relogio()
        try {
            if (withContext(dispatcher) { sessao.consultarCodigoDispositivo(codigo) } != null) {
                deviceCode = null
                _estado.value = EstadoAutenticacao.Autorizado
            }
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            _estado.value = erroDe(erro)
        }
    }

    override suspend fun sair() {
        withContext(dispatcher) { sessao.sair() }
        deviceCode = null
        ultimaConsulta = 0
        _estado.value = EstadoAutenticacao.Ocioso
    }

    override fun cancelar() {
        deviceCode = null
        ultimaConsulta = 0
        _estado.value = EstadoAutenticacao.Ocioso
    }

    private suspend fun executar(acao: suspend () -> EstadoAutenticacao) {
        try {
            _estado.value = withContext(dispatcher) { acao() }
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: Exception) {
            _estado.value = erroDe(erro)
        }
    }

    private fun erroDe(erro: Throwable): EstadoAutenticacao.Erro {
        val status = (erro as? ErroDados)?.status
        Diagnostico.registrar(erro, status)
        val codigo = if (erro is ErroDados) erro.codigo else classificar(erro)
        return EstadoAutenticacao.Erro(codigo, Diagnostico.detalheSeguro(erro, status))
    }
}
