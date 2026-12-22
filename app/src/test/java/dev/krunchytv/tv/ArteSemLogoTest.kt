package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Arte sem logo: URL montada pelo id da série, sem chamada para conferir. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ArteSemLogoTest {

    private val escopoTeste = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun cancelarVerificacoesDoTeste() { escopoTeste.cancel() }

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private val urls = mutableListOf<String>()
    private var corpo = "{}"

    private val transporte = TransporteHttp { requisicao ->
        if (requisicao.url.contains("/auth/v1/token")) {
            RespostaHttpCrua(
                200,
                """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
            )
        } else {
            urls += requisicao.url
            RespostaHttpCrua(200, corpo.toByteArray())
        }
    }

    private fun repositorio(): RepositorioCrunchyroll {
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(
                ArmazenamentoMemoria(),
                AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
            ),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao,
            escopoDeVerificacaoDublados = escopoTeste,
        )
    }

    private fun arte(id: String) =
        "https://imgsrv.crunchyroll.com/cdn-cgi/image/fit=cover,format=jpeg,quality=85,width=1920/keyart/$id-backdrop_wide"

    @Test
    fun serieDoCatalogoGanhaAUrlSemChamadaExtra() = runBlocking {
        corpo = """{"data":[{"id":"GY5P48XEY","title":"Serie Ficticia"}]}"""
        val anime = repositorio().anime("GY5P48XEY")
        assertEquals(arte("GY5P48XEY"), anime.arteSemLogo)
        assertTrue(urls.any { it.contains("/content/v2/cms/series/GY5P48XEY") })
        assertTrue(urls.none { it.contains("keyart") })
    }

    @Test
    fun buscaTrazAArte() = runBlocking {
        corpo = """{"data":[{"type":"series","items":[{"id":"ABC123","type":"series","title":"Achado"}]}]}"""
        assertEquals(arte("ABC123"), repositorio().buscar("achado").single().arteSemLogo)
    }

    @Test
    fun browseTrazAArte() = runBlocking {
        // animesDoGenero é o /discover/browse: os itens da série vêm direto em data[].
        corpo = """{"data":[{"id":"ABC123","type":"series","title":"Achado"}]}"""
        val repo = repositorio()
        assertEquals(arte("ABC123"), repo.animesDoGenero("acao").single().arteSemLogo)
        assertEquals(true, urls.single().contains("/discover/browse"))
    }

    @Test
    fun painelDeEpisodioUsaOIdDaSerieNuncaODoEpisodio() = runBlocking {
        // Minha lista com o episódio em andamento; os objetos falham e vale o painel.
        corpo = """{"data":[{"panel":{"id":"EP999","title":"E","episode_metadata":{"series_id":"SERIE1","season_number":1,"episode_number":3}}}],"total":1}"""
        val lista = repositorio().minhaLista()
        // A mesma resposta vale para a watchlist e para os objetos (que não trazem série): vale o painel.
        assertEquals(listOf("SERIE1"), lista.map { it.id })
        assertEquals(arte("SERIE1"), lista.single().arteSemLogo)
    }

    @Test
    fun painelDeEpisodioSemSerieFicaSemArte() = runBlocking {
        corpo = """{"data":[{"id":"EP999","type":"episode","title":"E","episode_metadata":{"season_number":1}}]}"""
        // anime() de um objeto que é episódio: o id é do episódio, então nada de arte.
        assertNull(repositorio().anime("EP999").arteSemLogo)
    }

    @Test
    fun idEstranhoNaoEntraNaUrl() = runBlocking {
        listOf("../x", "a b", "a?b=1", "a/b", "x".repeat(41)).forEach { id ->
            corpo = """{"data":[{"id":${org.json.JSONObject.quote(id)},"title":"T"}]}"""
            val anime = repositorio().anime("x")
            assertNull(id, anime.arteSemLogo)
        }
    }

    @Test
    fun animeFalsoOuNovoNaoTemArte() {
        assertNull(Anime("a", "t", "", 2020, emptyList(), "14", false, false, "", "").arteSemLogo)
    }
}
