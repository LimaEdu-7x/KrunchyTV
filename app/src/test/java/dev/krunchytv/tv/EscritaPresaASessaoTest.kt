package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Escrita que espera trava (ou leitura) não pode gravar no perfil novo: a identidade é capturada
 * antes da espera e, se mudou, a escrita aborta sem enviar nada.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EscritaPresaASessaoTest {

    private val conta = ContaFalsaListas()

    private fun codigo(r: Result<*>) = (r.exceptionOrNull() as? ErroDados)?.codigo

    @Test
    fun adicionarNaListaEsperandoATravaNaoEscreveNoPerfilNovo() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            conta.lista("l1")
            val repositorio = conta.repositorio()
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "GET" && it.url.contains("/custom-lists/l1")) portao.await() }

            val primeira = async { runCatching { repositorio.adicionarNaLista("l1", "a") } }
            yield()
            val segunda = async { runCatching { repositorio.adicionarNaLista("l1", "b") } } // espera a trava da l1
            yield()
            conta.sessao.trocarPerfil("perfil-novo")
            portao.complete(Unit)

            assertEquals(CodigoErro.SESSAO, codigo(primeira.await()))
            assertEquals(CodigoErro.SESSAO, codigo(segunda.await()))
            assertEquals(0, conta.contar("POST", "/custom-lists/l1"))
            assertTrue(conta.listas.getValue("l1").isEmpty())
        }
    }

    @Test
    fun marcarNaMinhaListaEsperandoATravaNaoEscreveNoPerfilNovo() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val repositorio = conta.repositorio()
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "GET" && it.url.contains("/watchlist")) portao.await() }

            val primeira = async { runCatching { repositorio.adicionarNaMinhaLista("x") } }
            yield()
            val segunda = async { runCatching { repositorio.adicionarNaMinhaLista("x") } }
            yield()
            conta.sessao.trocarPerfil("perfil-novo")
            portao.complete(Unit)

            assertEquals(CodigoErro.SESSAO, codigo(primeira.await()))
            assertEquals(CodigoErro.SESSAO, codigo(segunda.await()))
            assertEquals(0, conta.contar("POST", "/watchlist"))
            assertTrue(conta.watchlist.isEmpty())
        }
    }

    @Test
    fun marcarAssistidoNaoGravaNoPerfilQueMudouDuranteALeituraDaDuracao() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val repositorio = conta.repositorio()
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "GET" && it.url.contains("/cms/episodes/")) portao.await() }

            val marca = async { runCatching { repositorio.marcarAssistido("ep-1") } }
            yield()
            conta.sessao.trocarPerfil("perfil-novo")
            portao.complete(Unit)

            assertEquals(CodigoErro.SESSAO, codigo(marca.await()))
            assertEquals(0, conta.contar("POST", "/playheads"))
        }
    }

    @Test
    fun salvarProgressoNaoGravaNoPerfilQueMudouDuranteALeituraDoPontoSalvo() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val fonte = FonteStreamCrunchyroll(conta.cliente(), conta.sessao, logar = {})
            conta.sessao.progressoNaoLido.add(conta.sessao.chaveDoProgresso("ep-1"))
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "GET" && it.url.contains("/playheads")) portao.await() }

            val grava = async { runCatching { fonte.salvarProgresso("ep-1", 300) } }
            yield()
            conta.sessao.trocarPerfil("perfil-novo")
            portao.complete(Unit)

            // O ponto lido veio vazio (0) e 300 > 0 gravaria; com a troca no meio, nada vai.
            assertEquals(CodigoErro.SESSAO, codigo(grava.await()))
            assertEquals(0, conta.contar("POST", "/playheads"))
        }
    }

    @Test
    fun criarPerfilEsperandoATravaNaoCriaNaContaNova() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val gerenciamento = PerfisGerenciamentoCrunchyroll(conta.cliente(), relogio = { conta.agora })
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "POST" && it.url.endsWith("/multiprofile")) portao.await() }

            val primeira = async { runCatching { gerenciamento.criarPerfil(DadosPerfilEdicao("Ana", null, null)) } }
            yield()
            val segunda = async { runCatching { gerenciamento.criarPerfil(DadosPerfilEdicao("Beto", null, null)) } }
            yield()
            conta.contaDoToken = "conta-outra"
            conta.sessao.entrarComSenha("outra@example.com", "senha-ficticia")
            portao.complete(Unit)
            primeira.await()

            assertEquals(CodigoErro.SESSAO, codigo(segunda.await()))
            assertEquals(1, conta.contar("POST", "/multiprofile"))
        }
    }
}
