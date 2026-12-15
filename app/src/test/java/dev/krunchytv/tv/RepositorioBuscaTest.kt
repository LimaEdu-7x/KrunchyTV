package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

/**
 * Busca no repositório real: a API devolve grupos misturados em top_results
 * (episódio, filme...), então a busca de anime precisa pedir o grupo de séries.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioBuscaTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String) = RespostaHttpCrua(200, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    /** Responde pela URL: cada trecho cadastrado vale para os pedidos que o contêm. */
    private class TransporteRoteado : TransporteHttp {
        val respostas = linkedMapOf<String, RespostaHttpCrua>()
        val pedidos = mutableListOf<RequisicaoHttp>()
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            val chave = respostas.keys.firstOrNull { requisicao.url.contains(it) }
            check(chave != null) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.getValue(chave)
        }
    }

    private val transporte = TransporteRoteado()
    private var agora = 1_000_000L
    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(
            ArmazenamentoMemoria(),
            AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        ),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas["/auth/v1/token"] = json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun repositorio() = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)

    @Test
    fun buscaOneAchaOnePiece() = runBlocking {
        entrar()
        // top_results traz só episódio e filme; a série aparece no grupo de séries.
        transporte.respostas["type=top_results"] = json("catalogo/busca_top_results.json")
        transporte.respostas["type=series"] = json("catalogo/busca_series.json")

        val resultados = repositorio().buscar("one")

        assertTrue(resultados.any { it.titulo == "One Piece" })
        assertTrue(transporte.pedidos.any { it.url.contains("q=one") && it.url.contains("type=series") })
    }

    @Test
    fun sugestoesSemTextoVemDosPopularesDaApi() = runBlocking {
        entrar()
        transporte.respostas["sort_by=popularity"] = json("catalogo/browse_populares.json")

        val sugestoes = repositorio().sugestoes("")

        assertEquals(
            listOf("One Piece", "Naruto", "Bleach", "Frieren", "Jujutsu Kaisen"),
            sugestoes,
        )
    }

    @Test
    fun sugestoesDeOneColocamOnePiecePrimeiro() = runBlocking {
        entrar()
        transporte.respostas["type=series"] = json("catalogo/busca_series.json")
        transporte.respostas["/discover/categories"] = json("auth/categorias_repetidas.json")

        val sugestoes = repositorio().sugestoes("ONE")

        assertEquals("One Piece", sugestoes.first())
        assertTrue("Another One" in sugestoes)
        assertEquals(sugestoes.size, sugestoes.distinct().size)
        assertTrue(sugestoes.size <= 5)
    }
}
