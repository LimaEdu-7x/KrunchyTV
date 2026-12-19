package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.BuscaAniList
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.dados.TransporteHttp
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Perfil ou conta trocam com uma requisição em voo: a resposta do anterior não pode ir para o cache
 * do novo. Cada teste segura a rota de um cache, troca a sessão, solta a rota e confere que o
 * perfil novo refaz a leitura (o cache do anterior não vaza).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CacheTrocaDeSessaoTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private val pedidos = mutableListOf<String>()
    private var conta = "conta-a"
    private var rotaSegurada: String? = null
    private var portao = CompletableDeferred<Unit>()
    private var entrou = CompletableDeferred<Unit>()
    private val vazio = RespostaHttpCrua(200, """{"data":[],"total":0}""".toByteArray())

    private fun chamadas(trecho: String) = pedidos.count { it.contains(trecho) }

    private val transporte = TransporteHttp { r ->
        val url = r.url
        if (url.contains("/auth/v1/token")) {
            return@TransporteHttp RespostaHttpCrua(
                200, """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"$conta"}""".toByteArray(),
            )
        }
        pedidos += url
        if (rotaSegurada != null && url.contains(rotaSegurada!!)) {
            entrou.complete(Unit)
            portao.await()
        }
        when {
            url.contains("/up_next/") -> vazio
            url.contains("/watch-history") ->
                RespostaHttpCrua(200, """{"data":[{"panel":{"id":"EPS","title":"x","episode_metadata":{"series_id":"SERIES","season_number":1,"episode_number":2,"duration_ms":1440000}},"playhead":1440,"fully_watched":true}],"total":1}""".toByteArray())
            url.contains("/watchlist?") -> vazio
            url.contains("/objects/") -> RespostaHttpCrua(500, ByteArray(0))
            url.contains("/accounts/v1/me/profile") -> RespostaHttpCrua(200, """{"email":"pessoa.ficticia@example.com"}""".toByteArray())
            url.contains("/cms/series/") && url.contains("/seasons") ->
                RespostaHttpCrua(200, """{"data":[{"id":"t1","season_number":1}]}""".toByteArray())
            url.contains("/cms/seasons/") ->
                RespostaHttpCrua(200, """{"data":[{"id":"t1-e1","episode_number":1,"season_number":1}],"total":1}""".toByteArray())
            url.contains("/playheads?") -> RespostaHttpCrua(200, "{}".toByteArray())
            url.contains("/cms/series/") ->
                RespostaHttpCrua(200, """{"data":[{"id":"SERIES","title":"Serie","series_metadata":{"is_simulcast":false}}]}""".toByteArray())
            else -> error("rota não prevista: $url")
        }
    }

    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
        "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
    )

    private fun repositorio(busca: BuscaAniList = BuscaAniList()): RepositorioCrunchyroll {
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao,
            relogio = { 1_000_000L }, audioDoApp = { "ja-JP" }, buscaAniList = busca,
        )
    }

    private fun segurar(rota: String) {
        rotaSegurada = rota
        portao = CompletableDeferred()
        entrou = CompletableDeferred()
    }

    /** Troca de conta e perfil com a leitura segurada em voo; depois solta. */
    private suspend fun trocarEmVoo() {
        kotlinx.coroutines.withTimeout(5_000) { entrou.await() }
        sessao.sair()
        conta = "conta-b"
        sessao.entrarComSenha("outra@example.com", "senha-ficticia")
        rotaSegurada = null
        portao.complete(Unit)
    }

    @Test
    fun temporadasDoPerfilAnteriorNaoVaoParaOCacheDoNovo() = runBlocking {
        val repo = repositorio()
        segurar("/seasons?")
        val voo = async { repo.temporadas("SERIEX") }
        trocarEmVoo()
        voo.await()
        repo.temporadas("SERIEX")
        assertEquals(2, chamadas("/seasons?"))
    }

    @Test
    fun episodiosDaTemporadaDoPerfilAnteriorNaoVaoParaOCacheDoNovo() = runBlocking {
        val repo = repositorio()
        segurar("/cms/seasons/t1/episodes")
        val voo = async { repo.episodiosDaTemporada("SERIEX", 1) }
        trocarEmVoo()
        voo.await()
        repo.episodiosDaTemporada("SERIEX", 1)
        assertEquals(2, chamadas("/cms/seasons/t1/episodes"))
    }

    @Test
    fun emailMascaradoDoPerfilAnteriorNaoVaiParaOCacheDoNovo() = runBlocking {
        val repo = repositorio()
        segurar("/accounts/v1/me/profile")
        val voo = async { repo.emailMascarado() }
        trocarEmVoo()
        voo.await()
        repo.emailMascarado()
        assertEquals(2, chamadas("/accounts/v1/me/profile"))
    }

    @Test
    fun buscaNoAniListDoPerfilAnteriorNaoVaiParaOCacheDoNovo() = runBlocking {
        var envios = 0
        val busca = BuscaAniList({
            envios++
            if (envios == 1) {
                entrou.complete(Unit)
                portao.await()
            }
            RespostaHttpCrua(200, """{"data":{"Page":{"characters":[{"name":{"full":"Pessoa"},"image":{"large":"https://s4.anilist.co/a.png"},"media":{"nodes":[]}}]}}}""".toByteArray())
        })
        val repo = repositorio(busca)
        segurar("nenhuma-rota-crunchyroll")
        val voo = async { repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM) }
        trocarEmVoo()
        voo.await()
        repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM)
        assertEquals(2, envios)
    }

    @Test
    fun vistoDoPerfilAnteriorNaoVaiParaOCacheDoNovo() = runBlocking {
        val repo = repositorio()
        repo.historico(1)
        segurar("/playheads?")
        val voo = async { repo.visto("SERIES") }
        trocarEmVoo()
        voo.await()
        // O perfil novo também vê a série no histórico: o selo dele é lido de novo.
        repo.historico(1)
        val antes = chamadas("/playheads?")
        repo.visto("SERIES")
        assertEquals(true, chamadas("/playheads?") > antes)
    }

    @Test
    fun serieConhecidaDoPerfilAnteriorNaoViraConhecidaDoNovo() = runBlocking {
        val repo = repositorio()
        segurar("/objects/")
        val voo = async { repo.historico(1) }
        trocarEmVoo()
        voo.await()
        // O perfil novo nunca listou a série: sem último episódio conhecido, nenhuma consulta.
        pedidos.clear()
        assertNull(repo.visto("SERIES"))
        assertEquals(0, chamadas("/playheads?"))
    }
}
