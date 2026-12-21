package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.ItemHistoricoEpisodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalConsultaVisto
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912TvTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(260L)
            regra.waitForIdle()
        }
    }

    // T1 regressão original: E5 segue visível após T2 chegar depois.
    @Test
    fun t1_episodioE5ContinuaVisivelQuandoTemporadaVizinhaChegaDepois() {
        val base = repositorio()
        val t1 = (1..20).map { n ->
            Episodio("ep-$n", "113415", 1, n, "Episódio $n", 1440, "")
        }
        val t2 = (1..10).map { n -> Episodio("t2-e$n", "113415", 2, n, "T2 E$n", 1440, "") }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(
                Temporada(1, "Temporada 1", 20), Temporada(2, "Temporada 2", 10),
            )
            override suspend fun episodios(animeId: String) = t1
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                delay(if (temporada == 1) 80L else 180L)
                return if (temporada == 1) t1 else t2
            }
            override suspend fun retomada(animeId: String): Retomada {
                delay(60L)
                return Retomada("ep-5", 1, 5, false)
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()

        regra.onNodeWithTag("ep:ep-5").assertIsDisplayed()
        regra.onNodeWithTag("ep:ep-1").assertDoesNotExist()
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/t1_retoma_e5.png")
    }

    // O histórico usa outra dublagem, episódios completos e retomada tardia; Baixo do Continuar foca E3.
    @Test
    fun t1_retomaPorOutroAudioBaixoDoContinuarFocaE3() {
        val base = repositorio()
        val t1 = (1..20).map { n ->
            Episodio(
                id = "ep-$n-ja",
                animeId = "113415",
                temporada = 1,
                numero = n,
                titulo = "Episódio $n",
                duracaoSeg = 1440,
                miniatura = "",
                progressoSeg = when (n) { 1, 3, 4 -> 1440; 2 -> 1420; else -> 0 },
                vistoEm = when (n) {
                    1 -> "2026-12-19T10:00:00Z"
                    3 -> "2026-12-18T10:00:00Z"
                    else -> null
                },
                outrosIds = if (n == 3) listOf("ep-3-pt") else emptyList(),
                terminado = n == 1 || n == 4,
            )
        }
        val t2 = (1..10).map { n ->
            Episodio("t2-e$n", "113415", 2, n, "T2 E$n", 1440, "")
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(
                Temporada(1, "Temporada 1", 20),
                Temporada(2, "Temporada 2", 10),
            )
            override suspend fun episodios(animeId: String) = t1
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                delay(if (temporada == 1) 80L else 180L)
                return if (temporada == 1) t1 else t2
            }
            override suspend fun retomada(animeId: String): Retomada {
                delay(400L)
                return Retomada("ep-3-pt", 1, 3, false)
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()

        // O botão e a fileira resolvem o mesmo episódio, mesmo com retomada tardia por outro áudio.
        regra.onNodeWithTag("botao:principal").assertIsDisplayed()
        regra.onNodeWithTag("botao:principal").performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:ep-3-ja").assertIsFocused()
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/t1_retoma_e3.png")
    }

    @Test
    fun playerAbreMesmoIdEscolhidoParaBotaoPrincipal() {
        val base = repositorio()
        val eps = (1..8).map { n ->
            Episodio("ep-$n-ja", "113415", 1, n, "Episódio $n", 1440, "", progressoSeg = if (n == 3) 500 else 0)
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 8))
            override suspend fun episodios(animeId: String) = eps
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = eps
            override suspend fun retomada(animeId: String) = Retomada("ep-3-pt", 1, 3, false)
        }
        var idAberto: String? = null
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", aoAbrirPlayer = { _, id -> idAberto = id }) } }
        repeat(60) { regra.mainClock.advanceTimeByFrame() }
        regra.waitForIdle()
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("botao:principal").assertIsDisplayed().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        assertEquals("ep-3-ja", idAberto)
    }

    @Test
    fun episodioTerminadoE30NaT2Numerada26a37ContinuaNoE31() {
        val base = repositorio()
        val t2 = (26..37).map { numero ->
            Episodio("continuous-e$numero", "113415", 2, numero, "Episódio $numero", 1000, "")
        }
        val t3 = (1..12).map { numero ->
            Episodio("continuous-t3e$numero", "113415", 3, numero, "Episódio $numero", 1000, "")
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(
                Temporada(1, "Temporada 1", 12), Temporada(2, "Temporada 2", 12), Temporada(3, "Temporada 3", 12),
            )
            override suspend fun retomada(animeId: String) = Retomada("continuous-e30", 2, 30, true)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = if (temporada == 2) t2 else t3
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", aoAbrirPlayer = { _, _ -> }) } }
        repeat(60) { regra.mainClock.advanceTimeByFrame() }
        regra.waitForIdle()
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:continuous-e31").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("ep:continuous-e31").assertIsFocused()
    }

    @Test
    fun botaoEsperaRetomadaAte1500msExtrasSemMudarDeTamanho() {
        val base = repositorio()
        val retomadaSuspensa = CompletableDeferred<Retomada?>()
        val eps = (1..8).map { n -> Episodio("delay-e$n", "113415", 1, n, "E$n", 1000, "", progressoSeg = if (n == 3) 200 else 0) }
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String): Anime { delay(900); return base.anime(animeId) }
            override suspend fun temporadas(animeId: String): List<Temporada> { delay(900); return listOf(Temporada(1, "Temporada 1", 8)) }
            override suspend fun generos() = base.generos().also { delay(900) }
            override suspend fun minhaLista() = base.minhaLista().also { delay(900) }
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = eps
            override suspend fun retomada(animeId: String): Retomada? = retomadaSuspensa.await()
        }
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        repeat(60) { regra.mainClock.advanceTimeByFrame() }
        regra.waitForIdle()
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
        val boundsBefore = regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot
        assertEquals(boundsBefore.size, regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot.size)
        regra.mainClock.advanceTimeBy(1_550L)
        regra.waitForIdle()
        regra.onNodeWithText("Continuar T1 E3").assertIsDisplayed()
        regra.onNodeWithText("Continuar T1 E3").assertIsDisplayed()
        val boundsAfter = regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot
        assertEquals("o botÃ£o conserva as dimensÃµes quando o texto da retomada aparece", boundsBefore.size, boundsAfter.size)
    }

    @Test
    fun okDuranteCarregamentoAbreOIdResolvidoDoBotao() {
        val base = repositorio()
        val eps = (1..8).map { n -> Episodio("pending-e$n", "113415", 1, n, "E$n", 1000, "") }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", eps.size))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = eps
            override suspend fun retomada(animeId: String): Retomada { delay(500L); return Retomada("pending-e4", 1, 4, false) }
        }
        val abertos = mutableListOf<String>()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalConsultaVisto provides { null }) {
                    TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id })
                }
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        assertEquals(listOf("pending-e4"), abertos)
    }

    private fun repoSerieTerminada(visto: Visto?): Repositorio {
        val base = repositorio()
        val episodios = listOf(
            Episodio("first-e1", "113415", 1, 1, "E1", 1000, ""),
            Episodio("final-t31e12", "113415", 31, 12, "E12", 1000, "", progressoSeg = 1000, terminado = true),
        )
        return object : Repositorio by base {
            override suspend fun anime(animeId: String) = base.anime(animeId).copy(visto = visto)
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 1), Temporada(31, "Temporada 31", 12))
            override suspend fun retomada(animeId: String) = Retomada("final-t31e12", 31, 12, true)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios.filter { it.temporada == temporada }
        }
    }

    private class RepoSerieTerminadaSobDemanda(private val base: Repositorio) : Repositorio by base {
        val liberarT1 = CompletableDeferred<Unit>()
        val pedidosT1 = AtomicInteger()
        val respostasT1 = AtomicInteger()
        @Volatile var falhasT1 = 0

        override suspend fun temporadas(animeId: String) = listOf(
            Temporada(1, "Temporada 1", 3), Temporada(31, "Temporada 31", 12),
        )

        override suspend fun retomada(animeId: String) = Retomada("final-t31e12", 31, 12, true)

        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
            if (temporada == 1) {
                val pedido = pedidosT1.incrementAndGet()
                liberarT1.await()
                if (pedido <= falhasT1) error("sem rede")
                respostasT1.incrementAndGet()
                return (1..3).map { Episodio("t1e$it", animeId, 1, it, "T1 E$it", 1000, "") }
            }
            if (temporada == 31) {
                return listOf(Episodio("final-t31e12", animeId, 31, 12, "E12", 1000, "", progressoSeg = 1000, terminado = true))
            }
            return emptyList()
        }
    }

    @Test
    fun serieTerminadaMostraBotaoSemEsperarT1EReusaPedidoPendenteAoAbrir() {
        val repo = RepoSerieTerminadaSobDemanda(repositorio())
        val abertos = mutableListOf<String>()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalConsultaVisto provides { null }) {
                    TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id })
                }
            }
        }
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("T1 n\u00E3o \u00E9 carregada para decidir o r\u00F3tulo", 0, repo.pedidosT1.get())
        regra.onNodeWithText("Assistir do in\u00EDcio").assertIsDisplayed()
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(8_000) { repo.pedidosT1.get() == 1 }
        regra.waitForIdle()
        assertEquals("OK enquanto T1 carrega reaproveita o pedido existente", 1, repo.pedidosT1.get())
        repo.liberarT1.complete(Unit)
        regra.waitUntil(8_000) { abertos.isNotEmpty() }
        assertEquals(listOf("t1e1"), abertos)
    }

    @Test
    fun serieTerminadaCimaCancelaAberturaEnquantoT1Carrega() {
        val repo = RepoSerieTerminadaSobDemanda(repositorio())
        val abertos = mutableListOf<String>()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalConsultaVisto provides { null }) {
                    TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id })
                }
            }
        }
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(8_000) { repo.pedidosT1.get() == 1 }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        repo.liberarT1.complete(Unit)
        regra.waitUntil(8_000) { repo.respostasT1.get() == 1 }
        regra.waitForIdle()
        assertTrue("Cima cancela o OK pendente", abertos.isEmpty())
    }

    @Test
    fun serieTerminadaFalhaT1MostraAvisoEPermiteTentarDeNovo() {
        val repo = RepoSerieTerminadaSobDemanda(repositorio()).apply {
            falhasT1 = 1
            liberarT1.complete(Unit)
        }
        val abertos = mutableListOf<String>()
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalConsultaVisto provides { null }) {
                    TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id })
                }
            }
        }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithText("Assistir do in\u00EDcio").assertIsDisplayed()
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(8_000) { repo.pedidosT1.get() == 1 }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("anime:temporada:erro").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(regra.onAllNodesWithText("N\u00E3o foi poss\u00EDvel carregar esta temporada.").fetchSemanticsNodes().isNotEmpty())
        regra.onNodeWithTag("temporada:Temporada 31").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("temporada:Temporada 31").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.onNodeWithTag("temporada:Temporada 1").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.onNodeWithTag("anime:temporada:tentar").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(8_000) { repo.pedidosT1.get() == 2 }
        regra.waitUntil(8_000) { repo.respostasT1.get() == 1 }
        assertTrue("abrir a aba T1 depois da falha n\u00E3o abre o player", abertos.isEmpty())
    }

    private fun conferirBotaoSerieTerminada(visto: Visto?, texto: String) {
        val abertos = mutableListOf<String>()
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalConsultaVisto provides { visto }) {
                    TelaAnime(repositorio = repoSerieTerminada(visto), animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id })
                }
            }
        }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        val arvore = regra.onRoot(useUnmergedTree = true).printToString()
        check(arvore.contains(texto)) { arvore }
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(2_000) { abertos.isNotEmpty() }
        assertEquals("first-e1", abertos.single())
    }

    @Test
    fun serieTerminadaSemSeloAnunciaAssistirDoInicioEAbreEsseId() {
        conferirBotaoSerieTerminada(null, "Assistir do in\u00EDcio")
    }

    @Test
    fun serieTerminadaComSeloCompletoAnunciaEstadoEAbreT1E1() {
        conferirBotaoSerieTerminada(Visto.COMPLETO, "Completo")
    }

    @Test
    fun serieTerminadaComSeloEmDiaAnunciaEstadoEAbreT1E1() {
        conferirBotaoSerieTerminada(Visto.EM_DIA, "Em dia")
    }

    @Test
    fun continuarT21E1100CabeInteiroNoBotao() {
        val base = repositorio()
        val episodio = Episodio("wide-e1100", "113415", 21, 1100, "E1100", 1000, "", progressoSeg = 350)
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(21, "Temporada 21", 1100))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = listOf(episodio)
            override suspend fun retomada(animeId: String) = Retomada(episodio.id, 21, 1100, false)
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithText("Continuar T21 E1100").assertIsDisplayed()
        val resultados = mutableListOf<TextLayoutResult>()
        regra.onNodeWithText("Continuar T21 E1100").fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(resultados)
        assertEquals(1, resultados.size)
        assertEquals(false, resultados.single().hasVisualOverflow)
    }

    @Test
    fun falhaDeRedeComCacheSaiDeCarregandoEAbreEpisodioDoCache() {
        val base = repositorio()
        var falhar = false
        val episodios = (1..3).map { n -> Episodio("cached-e$n", "113415", 1, n, "E$n", 1000, "", progressoSeg = if (n == 3) 350 else 0) }
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String): Anime = if (falhar) error("rede indisponível") else base.anime(animeId)
            override suspend fun temporadas(animeId: String): List<Temporada> = if (falhar) error("rede indisponível") else listOf(Temporada(1, "Temporada 1", 3))
            override suspend fun retomada(animeId: String): Retomada? = if (falhar) error("rede indisponível") else Retomada("cached-e3", 1, 3, false)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = if (falhar) error("rede indisponível") else episodios
        }
        val abertos = mutableListOf<String>()
        val mostrando = mutableStateOf(true)
        regra.setContent { if (mostrando.value) KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, id -> abertos += id }) } else Box {} }
        regra.waitUntil(8_000) { regra.onNodeWithText("Continuar T1 E3").fetchSemanticsNode().let { true } }
        regra.waitForIdle()
        mostrando.value = false
        regra.waitForIdle()
        falhar = true
        mostrando.value = true
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.waitUntil(8_000) { runCatching { regra.onNodeWithText("Continuar T1 E3").fetchSemanticsNode(); true }.getOrDefault(false) }
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(2_000) { abertos.isNotEmpty() }
        assertEquals(listOf("cached-e3"), abertos)
    }

    @Test
    fun t1_baixoDoBotaoEpisodiosFocaMesmoEpisodioDoBotaoPrincipal() {
        val base = repositorio()
        val eps = (1..20).map { n ->
            Episodio(
                id = "ep-$n-ja", animeId = "113415", temporada = 1, numero = n,
                titulo = "Episódio $n", duracaoSeg = 1440, miniatura = "",
                progressoSeg = when (n) { 1, 3, 4 -> 1440; 2 -> 1420; else -> 0 },
                vistoEm = if (n == 3) "2026-12-19T10:00:00Z" else null,
                outrosIds = if (n == 3) listOf("ep-3-pt") else emptyList(),
            )
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 20))
            override suspend fun episodios(animeId: String) = eps
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = eps
            override suspend fun retomada(animeId: String): Retomada {
                delay(400L)
                return Retomada("ep-3-pt", 1, 3, false)
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").assertIsDisplayed()
        regra.onRoot().performKeyInput { keyDown(Key.DirectionLeft); keyUp(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").assertIsFocused()
        regra.onRoot().performKeyInput { keyDown(Key.DirectionDown); keyUp(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:ep-3-ja").assertIsFocused()
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/t1_episodios_baixo_e3.png")
    }

    // T3: Player > Configurações > Qualidade abre já com a opção atual focada após o Crossfade.
    @Test
    fun t3_playerConfiguracoesQualidadeAbreFocadoNaOpcaoAtual() {
        val base = repositorio()
        val controle = ControleFaixasPlayerFalso(
            qualidadesDisponiveis = listOf("Automática", "1080p", "720p"),
            qualidadeInicial = "1080p",
        )
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = base,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controle,
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        pressionar(Key.DirectionUp)
        repeat(6) {
            if (runCatching { regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused(); true }.getOrDefault(false).not()) {
                pressionar(Key.DirectionRight)
            }
        }
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()

        // Abre Qualidade por dentro de Configurações -> "1080p" (índice 1) vem focado sem precisar apertar Baixo.
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:qualidade:1").assertIsFocused()
    }

    // T10: Em Minha área com Continuar e Minha lista cheios, carregar Histórico sob demanda e depois subir
    // a partir de Minhas listas alcança a fileira Histórico e o título "Histórico" para abrir TelaHistorico.
    @Test
    fun t10_minhaAreaComExtrasSobDemandaAlcancaFileiraETituloHistoricoAoSubirDeMinhasListas() {
        val base = repositorio()
        val a1 = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val aHist = a1.copy(id = "hist-1", titulo = "Anime Histórico")
        val epCont = Episodio("ep-cont", a1.id, 1, 1, "Ep 1", 1440, "", 300)
        val epHist = Episodio("ep-h1", aHist.id, 1, 2, "Ep Hist", 1440, "", 500, vistoEm = "2026-12-18")
        val repo = object : Repositorio by base {
            override suspend fun continuar() = listOf(Continuar(a1, epCont))
            override suspend fun minhaLista(): List<Anime> = listOf(a1)
            override suspend fun historico(pagina: Int): List<Anime> {
                delay(1000L)
                return if (pagina == 1) listOf(aHist) else emptyList()
            }
            override suspend fun crunchylistas(): List<Fileira> {
                delay(1000L)
                return emptyList()
            }
            override suspend fun historicoEpisodios(pagina: Int) = if (pagina == 1) {
                listOf(ItemHistoricoEpisodio(aHist, epHist, epHist.vistoEm))
            } else emptyList()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Continuar -> Baixo vai para Minha lista (dispara extras sob demanda) -> Baixo cai em Minhas listas antes dos extras chegarem.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("a:minha_lista:${a1.id}").assertIsFocused()
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()

        // Extras (Histórico) chegam e entram acima de Minhas listas.
        regra.mainClock.advanceTimeBy(1200L)
        regra.waitForIdle()

        // Cima a partir de Minhas listas DEVE subir para a fileira Histórico (não pular para Minha lista),
        // e outro Cima foca titulo:historico -> OK abre TelaHistorico.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("a:historico:${aHist.id}").assertIsFocused()
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("titulo:historico").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:tela").assertIsDisplayed()
    }
}
