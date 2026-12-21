package dev.krunchytv.tv

import androidx.activity.ComponentActivity
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.*
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.LocalPlayerConteudoRecompositionProbe
import dev.krunchytv.tv.ui.LocalBeforeAutoSkipFrameForTest
import dev.krunchytv.tv.ui.MotorPlayer
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.PreferenciasApp
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0913PlayerTest {
    @get:Rule val regra = createAndroidComposeRule<ComponentActivity>()

    @After fun restaurarPreferencias() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 10)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarAvancarSeg(regra.activity, 10)
    }

    private val anime = Anime("v913", "Player v0.9.13", "Teste de barra.", 2026,
        listOf("acao"), "14", true, false, "file:///android_asset/img/poster/101922.webp",
        "file:///android_asset/img/paisagem/101922.webp")
    private fun episodio(n: Int, pos: Int, trechos: List<TrechoPular>) = Episodio(
        id = "v913-$n", animeId = anime.id, temporada = 1, numero = n, titulo = "Teste de player",
        duracaoSeg = 1440, miniatura = "file:///android_asset/img/episodio/1-t1e1.webp",
        progressoSeg = pos, trechosPular = trechos,
    )
    private fun repo(pos: Int, trechos: List<TrechoPular>): Repositorio {
        val eps = listOf(episodio(1, pos, trechos), episodio(2, 0, emptyList()))
        return object : Repositorio {
            override suspend fun continuar() = emptyList<Continuar>()
            override suspend fun fileirasInicio() = emptyList<Fileira>()
            override suspend fun generos() = emptyList<Genero>()
            override suspend fun animesDoGenero(id: String) = emptyList<Anime>()
            override suspend fun minhaLista() = emptyList<Anime>()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas() = emptyList<Fileira>()
            override suspend fun anime(id: String) = anime
            override suspend fun episodios(animeId: String) = eps
            override suspend fun buscar(texto: String) = emptyList<Anime>()
        }
    }

    private fun mostrar(pos: Int, trechos: List<TrechoPular> = emptyList(), extras: ExtrasReproducao? = null) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = repo(pos, trechos), animeId = anime.id, episodioId = "v913-1",
                    posicaoInicialSeg = pos, extrasReproducao = extras)
            }
        }
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
    }
    private fun avancar(ms: Long) { regra.mainClock.advanceTimeBy(ms); regra.waitForIdle() }
    private fun tecla(key: Key) { regra.onRoot().performKeyInput { pressKey(key) }; avancar(100) }
    private fun teclaImediata(key: Key) { regra.onRoot().performKeyInput { pressKey(key) }; regra.waitForIdle() }
    private fun teclaRaiz(key: Key) {
        regra.onRoot().performKeyInput { keyDown(key); keyUp(key) }
        avancar(100)
    }
    private fun esperarReal(ms: Long) {
        Thread.sleep(ms)
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }
    private fun teclaNativa(keyCode: Int) {
        regra.runOnUiThread {
            regra.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            regra.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        avancar(100)
    }
    private fun teclaNaRaizAndroid(keyCode: Int) {
        regra.runOnUiThread {
            regra.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            regra.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        avancar(100)
    }
    private fun capturar(nome: String) {
        val pasta = System.getProperty("bettercr.captureDir")?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        pasta.mkdirs()
        regra.onRoot().captureRoboImage(File(pasta, nome).absolutePath)
    }

    private fun barra(percent: Int, pos: Int) {
        mostrar(pos)
        regra.onNodeWithTag("player:aba:Info").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        regra.onNodeWithTag("player:barra").assertIsNotFocused()
        avancar(250)
        capturar("barra_${percent}_sem_foco.png")
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        avancar(250)
        val trilho = regra.onNodeWithTag("player:barra:trilho").fetchSemanticsNode().boundsInRoot
        val thumb = regra.onNodeWithTag("player:barra:thumb").fetchSemanticsNode().boundsInRoot
        val larguraThumb = thumb.width
        val esperado = (trilho.left + trilho.width * (pos / 1440f))
            .coerceIn(trilho.left + larguraThumb / 2f, trilho.right - larguraThumb / 2f)
        assertTrue("thumb is a horizontal pill at $percent%", thumb.width > thumb.height)
        assertEquals("pill keeps its 20 x 10 dp proportions at $percent%", 2f,
            thumb.width / thumb.height, 0.2f)
        assertTrue("pill is thicker than the 6 dp progress line at $percent%", thumb.height > trilho.height)
        assertEquals("pill center stays at the current progress point at $percent%", esperado, thumb.center.x, 1.6f)
        assertEquals("pill is centered on the progress line at $percent%", trilho.center.y, thumb.center.y, 1.0f)
        assertTrue("pill stays inside both ends of the bar at $percent%", thumb.left >= trilho.left && thumb.right <= trilho.right)
        capturar("barra_${percent}_foco.png")
    }
    @Test fun centroDoThumbCoincideComFimAssistidoEmZero() = barra(0, 0)
    @Test fun centroDoThumbCoincideComFimAssistidoEmDois() = barra(2, 29)
    @Test fun centroDoThumbCoincideComFimAssistidoNaMetade() = barra(50, 720)
    @Test fun centroDoThumbCoincideComFimAssistidoEmCem() = barra(100, 1440)

    @Test fun contagemDoProximoNaoRecompoePlayerEmCadaTick() {
        val recomposicoes = AtomicInteger()
        regra.mainClock.autoAdvance = false
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        regra.setContent {
            CompositionLocalProvider(LocalPlayerConteudoRecompositionProbe provides { recomposicoes.incrementAndGet() }) {
                KrunchyTVTheme {
                    TelaPlayer(repositorio = repo(1430, emptyList()), animeId = anime.id, episodioId = "v913-1",
                        posicaoInicialSeg = 1430)
                }
            }
        }
        avancar(600)
        regra.onNodeWithTag("player:cardProximo").assertExists()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        val antes = recomposicoes.get()
        avancar(1_000)
        val durante = recomposicoes.get() - antes
        assertTrue("Next countdown should not recompose PlayerConteudo 32 times/sec; observed $durante in one second",
            durante <= 3)
    }

    @Test fun okNaPilulaAutoCancelaEMantemPularManual() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        val abertura = TrechoPular(TipoTrechoPular.Abertura, 30, 300)
        mostrar(54, listOf(abertura))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(300)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onNodeWithText("Cancelar pulo", substring = true).assertExists()
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        capturar("pular_e_cancelar.png")
        teclaRaiz(Key.DirectionCenter)
        capturar("depois_de_cancelar.png")
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        assertTrue(regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
        teclaRaiz(Key.Enter)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        teclaRaiz(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
    }

    @Test fun segundoOkDepoisDeCancelarPulaNaHoraComControlesEscondidos() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(54, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(300) // termina o fade de saída dos controles
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        teclaRaiz(Key.DirectionCenter)
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)

        teclaRaiz(Key.Enter)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        tecla(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")
    }

    @Test fun botaoManualContinuaDepoisDeCancelarEEsperarQuinzeSegundos() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(54, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        esperarReal(1_000)

        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaRaiz(Key.DirectionCenter)
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        esperarReal(15_000)

        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaRaiz(Key.Enter)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        teclaRaiz(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")
    }

    @Test fun automaticoDesligadoMantemBotaoManualAteFimDoTrecho() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        mostrar(20, listOf(TrechoPular(TipoTrechoPular.Abertura, 10, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        esperarReal(15_000)

        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        assertTrue(regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
        teclaRaiz(Key.DirectionCenter)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        teclaRaiz(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")
    }

    @Test fun focoVoltaAoBotaoDepoisDoAutoEsconderControles() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        mostrar(54, listOf(TrechoPular(TipoTrechoPular.Abertura, 10, 300)))
        regra.onAllNodesWithTag("player:controles").assertCountEquals(1)
        regra.onNodeWithTag("player:barra").assertIsFocused()

        esperarReal(6_000)

        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
    }

    @Test fun cancelamentoSobreviveAExtrasQueCorrigemInicioDuranteEspera() {
        val extrasLiberados = kotlinx.coroutines.CompletableDeferred<List<Trecho>>()
        val extras = object : ExtrasReproducao {
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun trechosParaPular(idEp: String): List<Trecho> = extrasLiberados.await()
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
            override var fontePadrao: String = "AniList"
        }
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(54, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)), extras)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(300)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaRaiz(Key.DirectionCenter)
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()

        extrasLiberados.complete(listOf(Trecho(TipoTrecho.ABERTURA, 35, 320)))
        regra.waitForIdle()
        avancar(100)
        esperarReal(15_000)

        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        teclaRaiz(Key.Enter)
        teclaRaiz(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:20")
    }

    @Test fun cimaNaBarraComTrechoAtivoVaiAoBotaoPelaRaiz() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 10)
        mostrar(400, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)))
        regra.onAllNodesWithTag("player:controles").assertCountEquals(1)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        repeat(11) { teclaRaiz(Key.DirectionLeft) } // o botão aparece depois do seek, sem mover o foco
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:barra").assertIsFocused()

        teclaNaRaizAndroid(KeyEvent.KEYCODE_DPAD_UP)

        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
    }

    @Test fun navegacaoDoBotaoPularComControlesAbertos() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        mostrar(54, listOf(TrechoPular(TipoTrechoPular.Abertura, 10, 300)))

        regra.onNodeWithTag("player:barra").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_UP)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        teclaNativa(KeyEvent.KEYCODE_DPAD_LEFT)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_RIGHT)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        teclaNativa(KeyEvent.KEYCODE_DPAD_DOWN)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_UP)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_UP)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
    }

    @Test fun semBotaoPularCimaNaBarraVaiAsAbas() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        mostrar(400)
        regra.onAllNodesWithTag("player:pularTrecho").assertCountEquals(0)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_UP)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
    }

    @Test fun puloAutoDesligadoFocaBotaoEOkPulaComControlesEscondidos() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 10)
        mostrar(40, listOf(TrechoPular(TipoTrechoPular.Abertura, 10, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(5_500)

        regra.onAllNodesWithTag("player:pularTrecho").assertCountEquals(1)
        teclaNativa(KeyEvent.KEYCODE_DPAD_DOWN)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_LEFT)
        teclaNativa(KeyEvent.KEYCODE_DPAD_LEFT) // volta para 0:20, ainda dentro do trecho
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(300)

        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaNativa(KeyEvent.KEYCODE_DPAD_CENTER)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)

        tecla(Key.DirectionUp)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:01")
    }

    @Test fun creditosComProximoCompartilhamColunaSemPerderFoco() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(1310, listOf(TrechoPular(TipoTrechoPular.Creditos, 1300, 1390)))
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        regra.onNodeWithTag("player:cardProximo").assertExists()
        capturar("creditos_com_proximo.png")
        regra.onNodeWithTag("player:cardProximo").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()
        regra.onNodeWithTag("player:pularTrecho").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionUp)
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()
        teclaImediata(Key.DirectionDown)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        teclaImediata(Key.DirectionDown)
        regra.onNodeWithTag("player:barra").assertIsFocused()
    }

    @Test fun trechoNovoAdjacenteReiniciaContagem() {
        val trechos = listOf(
            TrechoPular(TipoTrechoPular.Recapitulacao, 0, 30),
            TrechoPular(TipoTrechoPular.Abertura, 30, 300),
        )
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(20, trechos)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(17_000)
        assertTrue("the adjacent opening's fresh five second countdown must finish",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isEmpty())
    }

    @Test fun cancelarESeekDentroDoMesmoTrechoPermanecemCancelados() {
        val abertura = TrechoPular(TipoTrechoPular.Abertura, 30, 300)
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 30)
        mostrar(40, listOf(abertura))
        regra.onNodeWithTag("player:pularTrecho").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionRight)
        teclaImediata(Key.Enter)
        avancar(4_200)
        teclaImediata(Key.DirectionUp)
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionRight)
        avancar(1_400)
        assertTrue("seek lands inside opening", regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isNotEmpty())
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        assertTrue("cancel remains effective after an in-segment seek",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
        assertTrue("same-segment seek does not restart automatic countdown",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
        teclaImediata(Key.DirectionLeft) // exits the opening
        avancar(100) // allow the out-of-segment state to clear the prior cancellation
        teclaImediata(Key.DirectionRight) // re-enters the opening
        avancar(1_300) // let the returned seek settle and arm the fresh automatic countdown
        assertTrue("leaving and re-entering restarts the countdown",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun voltaDosCreditosAteAntesDaAberturaContaEPula() {
        val trechos = listOf(
            TrechoPular(TipoTrechoPular.Abertura, 30, 300),
            TrechoPular(TipoTrechoPular.Creditos, 1300, 1390),
        )
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 30)
        mostrar(1310, trechos)
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(43) { teclaImediata(Key.DirectionLeft) }
        regra.onNodeWithTag("player:tempoDecorrido").assertExists()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(16_000)
        assertTrue("opening countdown finishes and skips after returning from credits",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isEmpty())
    }

    @Test fun seekEsquerdaAtravessaAberturaSemDispararPulo() {
        val abertura = TrechoPular(TipoTrechoPular.Abertura, 30, 300)
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 1)
        mostrar(290, listOf(abertura))
        teclaImediata(Key.DirectionUp)
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(20) {
            teclaImediata(Key.DirectionLeft)
            avancar(300)
        }
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:tempoDecorrido").assertExists()
        assertTrue("holding Left across the opening must keep its automatic skip armed",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun sairDaAberturaEVoltarContaCincoSegundosDeNovo() {
        val abertura = TrechoPular(TipoTrechoPular.Abertura, 30, 300)
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarRetrocederSeg(regra.activity, 20)
        mostrar(40, listOf(abertura))
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionLeft) // 20, fora
        teclaImediata(Key.DirectionRight) // 30, reentrou no início da abertura
        avancar(1_300) // espera o seek assentar; a nova contagem fica armada
        assertTrue("re-entered opening must have a fresh automatic countdown",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(7_000)
        assertTrue("re-entered opening should count again and auto-skip",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isEmpty())
    }

    @Test fun seekManualNaoCancelaEPrazoLibertaContagemMesmoSemMotorChegar() {
        val abertura = TrechoPular(TipoTrechoPular.Abertura, 30, 300)
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(40, listOf(abertura))
        regra.onNodeWithTag("player:aba:Info").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionRight)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar(300)
        regra.onAllNodesWithTag("player:controles").assertCountEquals(0)
        avancar(5_500)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        assertTrue("countdown remains active before the seek gate plus five seconds",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
        avancar(1_500)
        assertTrue("stalled seek releases the countdown within its deadline",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
    }

    @Test fun seekReiniciaOsCincoSegundosDoPulo() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        dev.krunchytv.tv.ui.PreferenciasPlayer.salvarAvancarSeg(regra.activity, 10)
        mostrar(40, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(4_100)
        teclaImediata(Key.DirectionUp)
        regra.onNodeWithTag("player:barra").performSemanticsAction(SemanticsActions.RequestFocus)
        teclaImediata(Key.DirectionRight)
        avancar(1_300) // settles the seek while controls keep the countdown frozen
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(2_000)
        assertTrue("manual seek restarts the five second automatic skip countdown",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun trechosColadosDoMesmoTipoRecomecamContagem() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        val trechos = listOf(
            TrechoPular(TipoTrechoPular.Abertura, 0, 100),
            TrechoPular(TipoTrechoPular.Abertura, 100, 300),
        )
        mostrar(95, trechos)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(5_500) // playback reaches the adjacent opening as the first countdown expires
        tecla(Key.DirectionUp)
        assertTrue("adjacent opening with a different start must get a new countdown",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun fimDoTrechoCorrigidoPelaRedeEUsadoNoPulo() {
        val liberarTrechos = kotlinx.coroutines.CompletableDeferred<List<Trecho>>()
        val extras = object : ExtrasReproducao {
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun trechosParaPular(idEp: String): List<Trecho> = liberarTrechos.await()
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
            override var fontePadrao: String = "AniList"
        }
        val motor = MotorPlayerDeTeste()
        val fonte = FonteStreamDeTeste()
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(40, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)), extras, fonte, motor)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(4_100)
        regra.runOnUiThread {
            liberarTrechos.complete(listOf(Trecho(TipoTrecho.ABERTURA, 30, 250)))
        }
        regra.waitForIdle()
        avancar(1_200)
        assertEquals("automatic skip must use the corrected network end", 250, motor.ultimaPosicaoBuscada)
    }

    @Test fun cancelarNoUltimoSegundoEvitaPuloAutomatico() {
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        mostrar(40, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300)))
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(4_500)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:pularTrecho").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithText("Cancelar pulo", substring = true).assertExists()
        teclaImediata(Key.Enter)
        regra.onNodeWithText("Pular abertura", substring = true).assertExists()
        tecla(Key.DirectionUp)
        avancar(700)
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        assertTrue("cancelling in the final second must suppress the pending skip",
            regra.onAllNodesWithTag("player:pularTrecho:progresso").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("0:46")
    }

    @Test fun cancelamentoNoQuadroFinalVenceCorridaDoPulo() {
        val cancelamentoAplicado = AtomicInteger()
        val motor = MotorPlayerDeTeste()
        val extras = object : ExtrasReproducao {
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun trechosParaPular(idEp: String): List<Trecho> = emptyList()
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
            override var fontePadrao: String = "AniList"
        }
        PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            CompositionLocalProvider(LocalBeforeAutoSkipFrameForTest provides { cancelar ->
                cancelamentoAplicado.incrementAndGet()
                cancelar()
            }) {
                KrunchyTVTheme {
                    dev.krunchytv.tv.ui.TelaPlayerComMotor(
                        repositorio = repo(40, listOf(TrechoPular(TipoTrechoPular.Abertura, 30, 300))),
                        animeId = anime.id, episodioId = "v913-1", posicaoInicialSeg = 40,
                        extrasReproducao = extras, fonteStream = FonteStreamDeTeste(), motorDeTeste = motor,
                    )
                }
            }
        }
        avancar(600)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(300)
        avancar(5_500)
        assertEquals("last-second cancellation must be checked after the pending frame", 1, cancelamentoAplicado.get())
        assertEquals("final-frame cancellation prevents the automatic seek", null, motor.ultimaPosicaoBuscada)
    }

    private fun mostrar(
        pos: Int,
        trechos: List<TrechoPular>,
        extras: ExtrasReproducao,
        fonte: FonteStreamDeTeste,
        motor: MotorPlayerDeTeste,
    ) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.TelaPlayerComMotor(
                    repositorio = repo(pos, trechos), animeId = anime.id, episodioId = "v913-1",
                    posicaoInicialSeg = pos, extrasReproducao = extras, fonteStream = fonte, motorDeTeste = motor,
                )
            }
        }
        avancar(600)
    }

    private class FonteStreamDeTeste : FonteStream {
        override suspend fun abrirStream(episodioId: String) = StreamReproducao(
            episodioId, "https://example.test/manifest.mpd", 60, emptyList(), emptyList(),
        )
        override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray) = byteArrayOf(1)
        override fun cabecalhosParaHost(host: String) = emptyMap<String, String>()
        override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {}
        override suspend fun encerrarStream(stream: StreamReproducao) {}
        override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {}
    }

    private class MotorPlayerDeTeste : MotorPlayer {
        override var posicaoAtualSeg = 0
        override var duracaoSeg = 1440
        override var tocando = false
        override var faixasVideo = emptyList<FaixaVideo>()
        override var infoReproducao = InfoReproducaoPlayer("1920x1080", "4500 kbps", "avc1", "0", "0s")
        var ultimaPosicaoBuscada: Int? = null
        override fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit) {
            posicaoAtualSeg = posicaoInicialSeg
            tocando = true
        }
        override fun pausar() { tocando = false }
        override fun retomar() { tocando = true }
        override fun buscarPara(posicaoSeg: Int) { ultimaPosicaoBuscada = posicaoSeg; posicaoAtualSeg = posicaoSeg }
        override fun aplicarQualidade(qualidade: String) {}
        override fun aplicarLegenda(idioma: String?, rotulo: String?) {}
        override fun aplicarAudio(idioma: String) {}
        override fun parar() { tocando = false }
        override fun liberar() { tocando = false }
    }
}
