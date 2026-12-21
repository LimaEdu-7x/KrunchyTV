package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.idiomasAudioParaExibicao
import dev.krunchytv.tv.ui.CacheTelas
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnimeSelo0913Test {
    @get:Rule val regra = createAndroidComposeRule<ComponentActivity>()

    private fun base(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun animeBase(repo: Repositorio): Anime = kotlinx.coroutines.runBlocking { repo.anime("113415") }

    private fun abrir(repo: Repositorio, id: String = "113415") {
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, id, aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun seloDubladoSoApareceParaTrueEVerificacaoNaoAtrasaNemRoubaFoco() {
        val base = base()
        val prova = CompletableDeferred<Boolean?>()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId, dublado = true, dublagemPtBrVerificada = null,
            )
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 1))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) =
                listOf(Episodio("e1", animeId, 1, 1, "Episódio", 1440, ""))
            override suspend fun verificarDublagemAnime(animeId: String): Boolean? = prova.await()
        }
        abrir(repo)
        val tamanhoAntes = regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot
        val episodiosAntes = regra.onNodeWithTag("botao:episodios").fetchSemanticsNode().boundsInRoot
        val alturaPaginaAntes = regra.onNodeWithTag("anime:pagina").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
        regra.onNodeWithTag("botao:principal").assertIsDisplayed().assertIsFocused()
        regra.onNodeWithTag("anime:selo:dublado").assertDoesNotExist()
        prova.complete(true)
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("anime:selo:dublado").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("anime:selo:dublado").assertIsDisplayed()
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        assertEquals(tamanhoAntes, regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot)
        assertEquals(episodiosAntes, regra.onNodeWithTag("botao:episodios").fetchSemanticsNode().boundsInRoot)
        assertEquals(
            alturaPaginaAntes,
            regra.onNodeWithTag("anime:pagina").fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].maxValue(),
        )
        regra.waitUntil(5_000) {
            CacheTelas.animePara(repo, "113415")?.anime?.dublagemPtBrVerificada == true
        }
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/anime_selo_dublado_verificado.png")
    }

    @Test
    fun seloDubladoNaoApareceParaFalseOuNull() {
        val base = base()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId, dublado = true, dublagemPtBrVerificada = null,
            )
            override suspend fun verificarDublagemAnime(animeId: String) = false
        }
        abrir(repo)
        regra.onNodeWithTag("anime:selo:dublado").assertDoesNotExist()
    }

    @Test
    fun seloDubladoNaoApareceQuandoVerificacaoRetornaNull() {
        val base = base()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId, dublado = true, dublagemPtBrVerificada = null,
            )
            override suspend fun verificarDublagemAnime(animeId: String): Boolean? = null
        }
        abrir(repo)
        regra.onNodeWithTag("anime:selo:dublado").assertDoesNotExist()
    }

    @Test
    fun falhaDeVerificacaoPreservaDublagemVerificadaNoCache() {
        val base = base()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId, dublado = true, dublagemPtBrVerificada = null,
            )
            override suspend fun verificarDublagemAnime(animeId: String): Boolean? = null
        }
        val episodio = Episodio("cached-e1", "113415", 1, 1, "Episódio", 1440, "")
        CacheTelas.salvarAnime(
            repo,
            "113415",
            CacheTelas.PaginaAnime(
                animeBase(base).copy(id = "113415", dublagemPtBrVerificada = true),
                listOf(episodio),
                emptyMap(),
                false,
                temporadas = listOf(Temporada(1, "Temporada 1", 1)),
            ),
        )
        abrir(repo)
        regra.onNodeWithTag("anime:selo:dublado").assertIsDisplayed()
        regra.waitForIdle()
        regra.onNodeWithTag("anime:selo:dublado").assertIsDisplayed()
        assertEquals(true, CacheTelas.animePara(repo, "113415")?.anime?.dublagemPtBrVerificada)
    }

    @Test
    fun legendaPtBrMostraSeloHdSemProvaNaoAparece() {
        val base = base()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId,
                legendas = listOf("ja-JP", "Português (Brasil)"),
                dublagemPtBrVerificada = false,
            )
            override suspend fun verificarDublagemAnime(animeId: String) = false
        }
        abrir(repo)
        regra.onNodeWithTag("anime:selo:legendado").assertIsDisplayed()
        regra.onNodeWithText("HD").assertDoesNotExist()
    }

    @Test
    fun animeSemLegendaPtBrNaoMostraSeloLegendado() {
        val base = base()
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(id = animeId, legendas = listOf("en-US"))
        }
        abrir(repo)
        regra.onNodeWithTag("anime:selo:legendado").assertDoesNotExist()
    }

    @Test
    fun idiomaAudioDistingueProvaSemAlterarListaUsadaPeloPlayer() {
        val anime = Anime(
            id = "audio", titulo = "Teste", sinopse = "", ano = 0, generos = emptyList(),
            classificacao = "", dublado = true, episodioNovo = false, poster = "", paisagem = "",
            audios = listOf("Japonês (original)", "Português (Brasil)"),
        )
        assertEquals(anime.audios, idiomasAudioParaExibicao(anime, null))
        assertEquals(anime.audios, idiomasAudioParaExibicao(anime, true))
        assertEquals(
            listOf("Japonês (original)", "Português (Brasil), em alguns episódios"),
            idiomasAudioParaExibicao(anime, false),
        )
        assertEquals(listOf("Japonês (original)", "Português (Brasil)"), anime.audios)
    }

    @Test
    fun relacionadosUsaSimilarToMesmoSemGeneroEExibeNoMaximoDoze() {
        val base = base()
        val similares = (1..15).map { n -> animeBase(base).copy(id = "similar-$n", titulo = "Similar $n") }
        var chamadas = 0
        var chamadaGenero = false
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(id = animeId, generos = emptyList())
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 1))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) =
                listOf(Episodio("related-e1", animeId, 1, 1, "Episódio", 1440, ""))
            override suspend fun animesDoGenero(id: String): List<Anime> { chamadaGenero = true; return emptyList() }
            override suspend fun relacionados(animeId: String, generoFallbackId: String): List<Anime> {
                chamadas++
                assertEquals("", generoFallbackId)
                return similares
            }
        }
        abrir(repo)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitUntil(8_000) { chamadas == 1 }
        assertTrue(!chamadaGenero)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("a:relacionados:similar-1").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("a:relacionados:similar-1").performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(11) { regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) } }
        regra.onNodeWithTag("a:relacionados:similar-12").assertIsDisplayed()
        regra.onNodeWithTag("a:relacionados:similar-13").assertDoesNotExist()
    }

    @Test
    fun respostaTardiaDeAnimeAnteriorNaoMudaSeloDoAnimeAtual() {
        val base = base()
        val lenta = CompletableDeferred<Boolean?>()
        val idAtual = androidx.compose.runtime.mutableStateOf("anime-antigo")
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = animeBase(base).copy(
                id = animeId, dublado = true, dublagemPtBrVerificada = null,
            )
            override suspend fun verificarDublagemAnime(animeId: String): Boolean? =
                if (animeId == "anime-antigo") lenta.await() else null
        }
        CacheTelas.salvarAnime(
            repo,
            "anime-atual",
            CacheTelas.PaginaAnime(
                animeBase(base).copy(id = "anime-atual", dublado = true, dublagemPtBrVerificada = true),
                emptyList(),
                emptyMap(),
                false,
            ),
        )
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, idAtual.value, aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnUiThread { idAtual.value = "anime-atual" }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("anime:selo:dublado").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("anime:selo:dublado").assertIsDisplayed()
        lenta.complete(false)
        regra.waitForIdle()
        regra.onNodeWithTag("anime:selo:dublado").assertIsDisplayed()
        assertEquals(true, CacheTelas.animePara(repo, "anime-atual")?.anime?.dublagemPtBrVerificada)
    }
}
