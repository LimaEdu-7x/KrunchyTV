package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CookR01Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun esperarArteDestaque(urlEsperada: String) {
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("destaque:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(ChaveArteDestaque) == urlEsperada
        }
        regra.waitForIdle()
    }

    private fun avancarRelogioMs(ms: Long) {
        val passo = 100L
        var restante = ms
        while (restante > 0L) {
            val agora = minOf(passo, restante)
            ShadowLooper.idleMainLooper(agora, TimeUnit.MILLISECONDS)
            regra.mainClock.advanceTimeBy(agora)
            restante -= agora
        }
        regra.waitForIdle()
    }

    @Test
    fun capturaCookR01Destaque() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        // Zera e avança 4s para mostrar a pílula de progresso pela metade dentro da pílula contêiner.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        avancarRelogioMs(4_000L)
        capturar("cook_r01_destaque")
    }

    @Test
    fun capturaCookR01Fileira() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        val primeiraFileiraPosteres = runBlocking { repo.fileirasInicio() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        // Desce: destaque -> Continuar -> 1ª fileira de pôsteres (Em alta) e foca o 4º cartão (como R01).
        regra.descerAteFocar("a:${primeiraFileiraPosteres.id}:${primeiraFileiraPosteres.animes.first().id}")
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("a:${primeiraFileiraPosteres.id}:${primeiraFileiraPosteres.animes[3].id}").assertIsFocused()
        // Garante que existe exatamente 1 pílula fixa no topo.
        org.junit.Assert.assertEquals(
            1,
            regra.onAllNodesWithTag("menu:pilula").fetchSemanticsNodes().size,
        )
        capturar("cook_r01_fileira")
        capturar("cook_r02_R01")
        capturar("cook_r03_R01")
        capturar("cook_r04_R01")
        capturar("cook_r05_R01")

        // Desce para a fileira seguinte (Novos episódios) e foca o 4º cartão (como R02).
        val segundaFileiraPosteres = runBlocking { repo.fileirasInicio() }[1]
        regra.descerAteFocar("a:${segundaFileiraPosteres.id}:${segundaFileiraPosteres.animes.first().id}")
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("a:${segundaFileiraPosteres.id}:${segundaFileiraPosteres.animes[3].id}").assertIsFocused()
        org.junit.Assert.assertEquals(
            1,
            regra.onAllNodesWithTag("menu:pilula").fetchSemanticsNodes().size,
        )
        capturar("cook_r02_R02")
        capturar("cook_r03_R02")
        capturar("cook_r04_R02")
        capturar("cook_r05_R02")
    }
}
