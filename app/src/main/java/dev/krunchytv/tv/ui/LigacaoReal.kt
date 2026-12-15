package dev.krunchytv.tv.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.krunchytv.tv.dados.AutenticacaoRepositorio as AutenticacaoDados
import dev.krunchytv.tv.dados.Diagnostico
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.EstadoAutenticacao as EstadoDados
import dev.krunchytv.tv.dados.Perfil
import dev.krunchytv.tv.dados.PerfisConta
import dev.krunchytv.tv.dados.classificar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Liga o AutenticacaoRepositorio real do Backend ao contrato da tela de Login.
 * A senha so atravessa entrarComEmail; nada e guardado aqui.
 */
class AutenticacaoReal(
    private val real: AutenticacaoDados,
    escopo: CoroutineScope,
) : AutenticacaoRepositorio {

    private val _estado = MutableStateFlow(mapear(real.estado.value))
    override val estado: StateFlow<EstadoAutenticacao> = _estado.asStateFlow()

    init {
        escopo.launch { real.estado.collect { _estado.value = mapear(it) } }
    }

    private fun mapear(estado: EstadoDados): EstadoAutenticacao = when (estado) {
        is EstadoDados.Ocioso -> EstadoAutenticacao.Ocioso
        is EstadoDados.Carregando -> EstadoAutenticacao.Carregando
        is EstadoDados.CodigoExibido -> EstadoAutenticacao.CodigoExibido(estado.codigo, estado.url, estado.expiraEm, estado.urlQr)
        is EstadoDados.Autorizado -> EstadoAutenticacao.Autorizado
        is EstadoDados.Erro -> EstadoAutenticacao.Erro(estado.codigoErro.id, estado.detalhe)
    }

    override suspend fun entrarComEmail(email: String, senha: String) = real.entrarComEmail(email, senha)

    override suspend fun iniciarCodigoDispositivo() = real.iniciarCodigoDispositivo()

    override suspend fun consultarCodigoDispositivo() = real.consultarCodigoDispositivo()

    override fun cancelar() = real.cancelar()
}

/**
 * Liga os perfis reais da conta (assíncronos) ao contrato sincrono da tela.
 *
 * Em release nunca cai em dados falsos: se a Crunchyroll falhar, [erro] fica preenchido
 * (com KTV-* e Detalhe) e a tela mostra o popup. Em debug, uma falha ainda mostra os
 * perfis falsos e deixa o log.
 */
class PerfisReais(
    private val real: PerfisConta,
    private val escopo: CoroutineScope,
) : PerfisRepositorio {

    private var lista by mutableStateOf<List<PerfilUsuario>>(emptyList())
    private var selecionado by mutableStateOf<PerfilUsuario?>(null)
    private var limite by mutableStateOf(PerfisRepositorio.MAX_PERFIS)
    override val limitePerfis: Int get() = limite
    override var erro by mutableStateOf<ErroCatalogo?>(null)
        private set

    private suspend fun carregar() {
        erro = null
        try {
            val perfis = withContext(Dispatchers.IO) { real.listar() }
            limite = real.limitePerfis
            lista = perfis.take(PerfisRepositorio.MAX_PERFIS).map(::converter)
            selecionado = lista.firstOrNull { it.id == perfis.firstOrNull { p -> p.selecionado }?.id }
                ?: lista.firstOrNull()
            erro = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            registrar(e)
            lista = emptyList()
            selecionado = null
        }
    }

    private fun converter(perfil: Perfil): PerfilUsuario = PerfilUsuario(
        id = perfil.id,
        nome = perfil.nome,
        avatarUrl = perfil.avatar,
        fundo = perfil.fundo,
    )

    override fun listar(): List<PerfilUsuario> = lista

    override fun atual(): PerfilUsuario =
        selecionado ?: lista.firstOrNull() ?: PerfilUsuario(id = "", nome = "")

    override fun escolher(id: String): PerfilUsuario {
        val escolhido = lista.firstOrNull { it.id == id && id.isNotBlank() } ?: atual()
        selecionado = escolhido
        return escolhido
    }

    override suspend fun escolherEAguardar(id: String): Boolean {
        if (id.isBlank()) return false
        return try {
            withContext(Dispatchers.IO) { real.escolher(id) }
            selecionado = lista.firstOrNull { it.id == id } ?: selecionado
            erro = null
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            registrar(e)
            false
        }
    }

    override fun tentarDeNovo() {
        erro = null
        escopo.launch { carregar() }
    }

    override suspend fun recarregar() {
        // No escopo do repositório: se a tela sair, a recarga termina assim mesmo.
        escopo.launch { carregar() }.join()
    }

    override fun limparErro() {
        erro = null
    }

    override fun limpar() {
        lista = emptyList()
        selecionado = null
        limite = PerfisRepositorio.MAX_PERFIS
        erro = null
    }

    private fun registrar(e: Exception) {
        Diagnostico.registrar(e, (e as? ErroDados)?.status)
        val codigo = if (e is ErroDados) e.codigo else classificar(e)
        erro = mapearCodigoErroAutenticacao(codigo.id).copy(
            detalhe = Diagnostico.detalheSeguro(e, (e as? ErroDados)?.status),
        )
    }
}
