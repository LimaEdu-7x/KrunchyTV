package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.NotaFonte
import dev.krunchytv.tv.dados.CrunchyrollReproducao
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasComCache
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.FonteAniList
import dev.krunchytv.tv.dados.FonteCrunchyroll
import dev.krunchytv.tv.dados.SeletorQualidade
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.Trecho
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExtrasReproducaoTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private class CrunchyrollGravada(private val respostas: Map<String, String>) : FonteCrunchyroll {
        val pedidos = mutableListOf<String>()
        override suspend fun get(url: String): String {
            pedidos += url
            val chave = respostas.keys.firstOrNull { url.contains(it) }
                ?: error("Sem resposta gravada para $url")
            return respostas.getValue(chave)
        }
    }

    private class AniListGravado(private val resposta: String) : FonteAniList {
        var ultimoCorpo: String? = null
        override suspend fun consultar(corpo: String): String {
            ultimoCorpo = corpo
            return resposta
        }
    }

    private fun crunchyrollPadrao() = CrunchyrollGravada(
        mapOf(
            "up_next" to resposta("up_next.json"),
            "skip-events" to resposta("skip_events.json"),
            "me/profile" to resposta("perfil_autoplay.json"),
            "rating/episode" to resposta("crunchyroll_avaliacao.json"),
        ),
    )

    private fun extras(
        crunchyroll: CrunchyrollGravada = crunchyrollPadrao(),
        anilist: AniListGravado = AniListGravado(resposta("anilist_avaliacao.json")),
    ) = CrunchyrollReproducao(crunchyroll, anilist)

    // ---------------------------------------------------------------- próximo episódio

    @Test
    fun proximoEpisodioLeCamposEMiniatura() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf(
                "up_next" to resposta("up_next.json"),
                "cms/episodes" to """{"data":[{"season_number":1,"episode_number":5}]}""",
            ),
        )
        val episodio = extras(crunchyroll).proximoEpisodio("ep-anterior")
        assertNotNull(episodio)
        episodio!!
        assertEquals("G6VQ0GZ9Y", episodio.id)
        assertEquals("GY9PJ5KWR", episodio.animeId)
        assertEquals(1, episodio.temporada)
        assertEquals(6, episodio.numero)
        assertEquals("A promessa dos garotos", episodio.titulo)
        assertEquals(1440, episodio.duracaoSeg)
        assertTrue(episodio.miniatura.endsWith("exemplo_full.jpg"))
        assertTrue(crunchyroll.pedidos.first().contains("/content/v2/discover/up_next/ep-anterior"))
    }

    @Test
    fun proximoEpisodioNaoDevolveOMesmoId() = runBlocking {
        val crunchyroll = CrunchyrollGravada(mapOf("up_next" to resposta("up_next.json")))
        assertNull(extras(crunchyroll).proximoEpisodio("G6VQ0GZ9Y"))
    }

    @Test
    fun proximoEpisodioNaoDevolveOutraVersaoDoMesmoEpisodio() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf(
                "up_next" to resposta("up_next_bc_mesmo.json"),
                "cms/episodes" to resposta("cms_episodio_bc.json"),
            ),
        )
        assertNull(extras(crunchyroll).proximoEpisodio("ep-bc-1-pt"))
    }

    @Test
    fun proximoEpisodioDeOutroNumeroPassa() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf(
                "up_next" to resposta("up_next_bc_proximo.json"),
                "cms/episodes" to resposta("cms_episodio_bc.json"),
            ),
        )
        assertEquals("ep-bc-2-ja", extras(crunchyroll).proximoEpisodio("ep-bc-1-pt")?.id)
    }

    @Test
    fun proximoEpisodioSemResultadoDevolveNull() = runBlocking {
        val crunchyroll = CrunchyrollGravada(mapOf("up_next" to """{"data":[]}"""))
        assertNull(extras(crunchyroll).proximoEpisodio("SEM-EPISODIO"))
    }

    @Test
    fun autoplayLePreferenciaDaConta() = runBlocking {
        assertEquals(false, extras().autoplayAtivo())
    }

    @Test
    fun autoplayAssumeTrueQuandoAApiNaoInforma() = runBlocking {
        val crunchyroll = CrunchyrollGravada(mapOf("me/profile" to resposta("perfil_sem_autoplay.json")))
        assertEquals(true, extras(crunchyroll).autoplayAtivo())
    }

    // ---------------------------------------------------------------- trechos

    @Test
    fun trechosMapeiamOsQuatroTiposEmSegundos() = runBlocking {
        val crunchyroll = crunchyrollPadrao()
        val trechos = extras(crunchyroll).trechosParaPular("G6VQ0GZ9Y")
        assertEquals(listOf(TipoTrecho.RECAP, TipoTrecho.ABERTURA, TipoTrecho.CREDITOS, TipoTrecho.PREVIA),
            trechos.map { it.tipo })
        assertEquals(Trecho(TipoTrecho.RECAP, 0, 12), trechos[0])
        assertEquals(Trecho(TipoTrecho.ABERTURA, 12, 102), trechos[1])
        assertEquals(Trecho(TipoTrecho.CREDITOS, 1320, 1380), trechos[2])
        assertEquals(Trecho(TipoTrecho.PREVIA, 1380, 1440), trechos[3])
        assertTrue(crunchyroll.pedidos.single().endsWith("/skip-events/production/G6VQ0GZ9Y.json"))
    }

    @Test
    fun creditsComEndNuloVaiAteOFimDoEpisodio() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf("skip-events" to """{"credits":{"start":1300,"end":null},"preview":{"start":1380,"end":1440}}"""),
        )
        val trechos = extras(crunchyroll).trechosParaPular("E423")
        assertEquals(listOf(TipoTrecho.CREDITOS, TipoTrecho.PREVIA), trechos.map { it.tipo })
        assertEquals(Trecho(TipoTrecho.CREDITOS, 1300, Int.MAX_VALUE), trechos[0])
        assertEquals(Trecho(TipoTrecho.PREVIA, 1380, 1440), trechos[1])
    }

    @Test
    fun creditsComEndIgualADuracaoEGuardado() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf("skip-events" to """{"credits":{"start":1300,"end":1440}}"""),
        )
        assertEquals(
            listOf(Trecho(TipoTrecho.CREDITOS, 1300, 1440)),
            extras(crunchyroll).trechosParaPular("E423"),
        )
    }

    @Test
    fun trechoDeAberturaSozinhoEBemLido() = runBlocking {
        val crunchyroll = CrunchyrollGravada(
            mapOf("skip-events" to """{"intro":{"start":30,"end":120},"credits":null}"""),
        )
        assertEquals(
            listOf(Trecho(TipoTrecho.ABERTURA, 30, 120)),
            extras(crunchyroll).trechosParaPular("E1"),
        )
    }

    @Test
    fun trechosSemEventosDevolveListaVazia() = runBlocking {
        val crunchyroll = CrunchyrollGravada(mapOf("skip-events" to "{}"))
        assertTrue(extras(crunchyroll).trechosParaPular("X").isEmpty())
    }

    // ---------------------------------------------------------------- avaliações

    @Test
    fun avaliacoesJuntamAniListECrunchyrollComAniListPrimeiro() = runBlocking {
        val anilist = AniListGravado(resposta("anilist_avaliacao.json"))
        val avaliacoes = extras(anilist = anilist).avaliacoes("113415", "G6VQ0GZ9Y")
        assertEquals("AniList", avaliacoes.first().fonte)
        assertEquals(84.0, avaliacoes.first().valor, 0.001)
        assertEquals("0-100", avaliacoes.first().escala)
        assertEquals(300, avaliacoes.first().votos)
        assertTrue(avaliacoes.any { it.fonte == "Crunchyroll curtidas" && it.valor == 320.0 })
        assertTrue(avaliacoes.any { it.fonte == "Crunchyroll descurtidas" && it.valor == 12.0 })
        assertTrue(anilist.ultimoCorpo!!.contains("\"id\":113415"))
    }

    @Test
    fun fontePadraoConfiguravelMudaAOrdem() = runBlocking {
        val extras = extras()
        extras.fontePadrao = "Crunchyroll curtidas"
        assertEquals("Crunchyroll curtidas", extras.avaliacoes("113415", "E1").first().fonte)
    }

    // ---------------------------------------------------------------- cache

    @Test
    fun cacheEvitaRepetirChamadaEExpira() = runBlocking {
        var agora = 0L
        val origem = ExtrasContado()
        val cache = ExtrasComCache(origem, validadeMs = 1_000, relogio = { agora })
        cache.trechosParaPular("E1")
        cache.trechosParaPular("E1")
        assertEquals(1, origem.chamadas)
        agora = 1_001
        cache.trechosParaPular("E1")
        assertEquals(2, origem.chamadas)
        cache.limpar()
        cache.trechosParaPular("E1")
        assertEquals(3, origem.chamadas)
    }

    private class ExtrasContado : ExtrasReproducao {
        var chamadas = 0
        override var fontePadrao: String = "AniList"
        override suspend fun proximoEpisodio(idEp: String): Episodio? = null
        override suspend fun autoplayAtivo(): Boolean = true
        override suspend fun trechosParaPular(idEp: String): List<Trecho> {
            chamadas++
            return listOf(Trecho(TipoTrecho.ABERTURA, 10, 90))
        }
        override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
    }

    // ---------------------------------------------------------------- qualidade

    @Test
    fun seletorDeQualidadeEscolhePelaAltura() {
        val faixas = listOf(FaixaVideo(360), FaixaVideo(720), FaixaVideo(1080))
        assertEquals(720, SeletorQualidade.escolher(faixas, "720p")!!.altura)
        assertEquals(360, SeletorQualidade.escolher(faixas, "480p")!!.altura)
        assertEquals(1080, SeletorQualidade.escolher(faixas, "1440p")!!.altura)
        assertEquals(1080, SeletorQualidade.escolher(faixas, SeletorQualidade.AUTOMATICA)!!.altura)
        assertNull(SeletorQualidade.escolher(emptyList(), "720p"))
    }
}
