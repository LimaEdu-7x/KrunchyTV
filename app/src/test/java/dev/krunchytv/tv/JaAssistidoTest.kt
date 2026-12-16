package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.Visto
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Selo "já assistido": só vira true quando a API garante. O selo nunca mente.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class JaAssistidoTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private val pedidos = mutableListOf<RequisicaoHttp>()
    private var watchlist = "{}"

    private val transporte = TransporteHttp { requisicao ->
        when {
            requisicao.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                200,
                """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
            )
            else -> {
                pedidos += requisicao
                if (requisicao.url.contains("/watchlist?")) RespostaHttpCrua(200, watchlist.toByteArray())
                else RespostaHttpCrua(500, ByteArray(0)) // objetos falham: vale o painel da lista
            }
        }
    }

    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(
            ArmazenamentoMemoria(),
            AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        ),
        "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
    )

    private fun serie(
        id: String,
        fullyWatched: String? = "true",
        simulcast: String? = "false",
        comEpisodio: Boolean = false,
    ): String {
        val serieMeta = simulcast?.let { ""","series_metadata":{"is_simulcast":$it}""" }.orEmpty()
        val episodio = if (comEpisodio) {
            ""","episode_metadata":{"series_id":"$id","season_number":1,"episode_number":12}"""
        } else {
            ""
        }
        val assistido = fullyWatched?.let { ""","fully_watched":$it""" }.orEmpty()
        return """{"panel":{"id":"$id","title":"Anime $id"$serieMeta$episodio,"images":{"poster_tall":[[{"source":"https://static.crunchyroll.com/$id.jpg"}]]}}$assistido}"""
    }

    private fun minhaLista(vararg itens: String): List<dev.krunchytv.tv.dados.Anime> = runBlocking {
        watchlist = """{"data":[${itens.joinToString(",")}],"total":${itens.size}}"""
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
        RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).minhaLista()
    }

    @Test
    fun serieCompletaForaDeLancamentoViraTrue() {
        assertEquals(Visto.COMPLETO, minhaLista(serie("a")).single().visto)
    }

    @Test
    fun serieEmLancamentoVistaTodaViraEmDiaENuncaCompleto() {
        assertEquals(Visto.EM_DIA, minhaLista(serie("a", simulcast = "true")).single().visto)
    }

    @Test
    fun semCertezaSobreOLancamentoFicaDesconhecido() {
        assertNull(minhaLista(serie("a", simulcast = null)).single().visto)
    }

    @Test
    fun fullyWatchedDeEpisodioNaoVale_ParaASerie() {
        assertNull(minhaLista(serie("a", comEpisodio = true)).single().visto)
    }

    @Test
    fun semOCampoOuFalsoFicaDesconhecidoENuncaFalse() {
        val lista = minhaLista(serie("a", fullyWatched = null), serie("b", fullyWatched = "false"))
        assertEquals(listOf(null, null), lista.map { it.visto })
    }

    @Test
    fun cadaSerieTemOSeuEstadoEOEstadoNaoCustaChamadaExtra() {
        val lista = minhaLista(serie("a"), serie("b", fullyWatched = "false"), serie("c"))
        assertEquals(listOf(Visto.COMPLETO, null, Visto.COMPLETO), lista.map { it.visto })
        // 1 watchlist + 1 lote de objetos, igual a antes; nenhuma chamada por cartão.
        assertEquals(2, pedidos.size)
    }

    @Test
    fun animeNovoNasceDesconhecido() {
        assertNull(dev.krunchytv.tv.dados.Anime("a", "t", "", 2020, emptyList(), "14", false, false, "", "").visto)
    }
}
