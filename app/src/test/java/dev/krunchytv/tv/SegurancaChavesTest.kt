package dev.krunchytv.tv

import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.CofreDeChaves
import dev.krunchytv.tv.dados.FonteComChave
import dev.krunchytv.tv.dados.GerenciadorDeChaves
import dev.krunchytv.tv.dados.HttpSimples
import dev.krunchytv.tv.dados.RespostaHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import javax.crypto.spec.SecretKeySpec

class SegurancaChavesTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) {
            valores[nome] = valor
        }
        override fun apagar(nome: String) {
            valores.remove(nome)
        }
    }

    private class HttpGravado(private val resposta: (String) -> RespostaHttp) : HttpSimples {
        val chamadas = mutableListOf<Pair<String, Map<String, String>>>()
        override suspend fun get(url: String, cabecalhos: Map<String, String>): RespostaHttp {
            chamadas += url to cabecalhos
            return resposta(url)
        }
    }

    // Chave fixa só para o teste: nenhum segredo real no arquivo.
    private val chaveFixa = SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")
    private val memoria = ArmazenamentoMemoria()
    private val cofre = CofreDeChaves(memoria, AesGcmCriptografia(chaveFixa))

    @Test
    fun guardaCifradoEDevolveIgual() {
        cofre.guardar(FonteComChave.TRAKT, "minha-chave-secreta")
        assertTrue(memoria.valores.values.none { it.contains("minha-chave-secreta") })
        assertEquals("minha-chave-secreta", cofre.ler(FonteComChave.TRAKT))
        assertEquals(setOf(FonteComChave.TRAKT), cofre.fontesComChave())
    }

    @Test
    fun removerApagaDoCofre() {
        cofre.guardar(FonteComChave.ANIDB, "cliente-anidb")
        cofre.remover(FonteComChave.ANIDB)
        assertNull(cofre.ler(FonteComChave.ANIDB))
        assertTrue(cofre.fontesComChave().isEmpty())
    }

    @Test
    fun valorAdulteradoNaoDecifraEApagaAEntrada() {
        cofre.guardar(FonteComChave.TRAKT, "chave")
        val nome = memoria.valores.keys.first()
        memoria.valores[nome] = memoria.valores.getValue(nome).dropLast(4) + "AAAA"
        assertNull(cofre.ler(FonteComChave.TRAKT))
        assertTrue(memoria.valores.isEmpty())
        assertTrue(cofre.fontesComChave().isEmpty())
    }

    @Test
    fun cancelamentoNaoEhEngolido() = runBlocking {
        val http = HttpGravado { throw CancellationException("cancelado") }
        val erro = runCatching {
            GerenciadorDeChaves(cofre, http).ativar(FonteComChave.TRAKT, "x")
        }.exceptionOrNull()
        assertTrue(erro is CancellationException)
    }

    @Test
    fun ativarGuardaSoDepoisDeValidar() = runBlocking {
        val http = HttpGravado { RespostaHttp(200, resposta("trakt_trending.json")) }
        val gerenciador = GerenciadorDeChaves(cofre, http)
        assertTrue(gerenciador.ativar(FonteComChave.TRAKT, "chave-boa").valida)
        assertTrue(gerenciador.ativa(FonteComChave.TRAKT))
        assertEquals("chave-boa", http.chamadas.single().second["trakt-api-key"])
    }

    @Test
    fun chaveRecusadaNaoEhGuardada() = runBlocking {
        val http = HttpGravado { RespostaHttp(401) }
        val gerenciador = GerenciadorDeChaves(cofre, http)
        val validacao = gerenciador.ativar(FonteComChave.TRAKT, "chave-ruim")
        assertFalse(validacao.valida)
        assertEquals(CodigoErro.CHAVE_INVALIDA, validacao.erro)
        assertFalse(gerenciador.ativa(FonteComChave.TRAKT))
    }

    @Test
    fun anidbComErroNoCorpoNaoEhGuardada() = runBlocking {
        val http = HttpGravado { RespostaHttp(200, resposta("anidb_erro.xml")) }
        val gerenciador = GerenciadorDeChaves(cofre, http)
        assertEquals(CodigoErro.CHAVE_INVALIDA, gerenciador.ativar(FonteComChave.ANIDB, "cliente").erro)
        assertFalse(gerenciador.ativa(FonteComChave.ANIDB))
    }

    @Test
    fun anidbValidoEhGuardado() = runBlocking {
        val http = HttpGravado { RespostaHttp(200, resposta("anidb_ok.xml")) }
        val gerenciador = GerenciadorDeChaves(cofre, http)
        assertTrue(gerenciador.ativar(FonteComChave.ANIDB, "cliente").valida)
        assertTrue(gerenciador.ativa(FonteComChave.ANIDB))
    }

    @Test
    fun limiteERedeViramCodigo() = runBlocking {
        assertEquals(
            CodigoErro.LIMITE,
            GerenciadorDeChaves(cofre, HttpGravado { RespostaHttp(429) })
                .ativar(FonteComChave.TRAKT, "x").erro,
        )
        assertEquals(
            CodigoErro.SEM_CONEXAO,
            GerenciadorDeChaves(cofre, HttpGravado { throw ConnectException() })
                .ativar(FonteComChave.TRAKT, "x").erro,
        )
    }
}
