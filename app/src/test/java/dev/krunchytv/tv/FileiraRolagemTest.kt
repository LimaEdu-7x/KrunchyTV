package dev.krunchytv.tv

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FileiraRolagemTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun enviarTeclaAndroid(keyCode: Int) {
        regra.runOnUiThread {
            regra.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            regra.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    private fun avancarQuadros(ms: Long) {
        var restante = ms
        while (restante > 0L) {
            val passo = minOf(16L, restante)
            regra.mainClock.advanceTimeBy(passo)
            restante -= passo
        }
    }

    private fun executarCaminhoAteO14(
        larguraTelaDp: Float,
        intervaloMs: Long = 320L,
        capturarFim: String? = null,
    ) {
        val repo = repositorio()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Desce do destaque -> Continuar -> Recomendados -> Em alta na Crunchyroll (14 animes)
        enviarTeclaAndroid(KeyEvent.KEYCODE_DPAD_DOWN)
        regra.waitForIdle()
        enviarTeclaAndroid(KeyEvent.KEYCODE_DPAD_DOWN)
        regra.waitForIdle()
        enviarTeclaAndroid(KeyEvent.KEYCODE_DPAD_DOWN)
        regra.waitForIdle()

        val primeiroTag = "a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}"
        regra.onNodeWithTag(primeiroTag).assertIsFocused()

        // Anda com DPAD_RIGHT real até o 14º cartão, avançando quadro a quadro
        regra.mainClock.autoAdvance = false
        try {
            for (i in 1 until primeiraFileira.animes.size) {
                enviarTeclaAndroid(KeyEvent.KEYCODE_DPAD_RIGHT)
                avancarQuadros(intervaloMs)
                val esperado = "a:${primeiraFileira.id}:${primeiraFileira.animes[i].id}"
                regra.onNodeWithTag(esperado).assertIsFocused()
            }
            // Deixa a animação do 14º cartão assentar e valida margem
            avancarQuadros(500L)
            val ultimoTag = "a:${primeiraFileira.id}:${primeiraFileira.animes.last().id}"
            regra.onNodeWithTag(ultimoTag).assertIsFocused()
            val b = regra.onNodeWithTag(ultimoTag).getBoundsInRoot()
            assertTrue("ultimo left=${b.left.value} < 30", b.left.value >= 30f)
            assertTrue("ultimo right=${b.right.value} > ${larguraTelaDp - 30f}", b.right.value <= larguraTelaDp - 30f)
            if (capturarFim != null) {
                val pasta = File("../capturas").canonicalFile
                pasta.mkdirs()
                regra.onRoot().captureRoboImage("${pasta.absolutePath}/$capturarFim.png")
            }
        } finally {
            regra.mainClock.autoAdvance = true
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
    fun emAltaChegaAo14EmTvXhdpi2xRapido() {
        executarCaminhoAteO14(larguraTelaDp = 960f, intervaloMs = 16L)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
    fun emAltaChegaAo14EmTvXhdpi2x() {
        executarCaminhoAteO14(larguraTelaDp = 960f, intervaloMs = 320L, capturarFim = "a2_fileira_fim")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1440dp-h810dp-television-tvdpi-notouch-dpad")
    fun emAltaChegaAo14EmTvTvdpi() {
        executarCaminhoAteO14(larguraTelaDp = 1440f, intervaloMs = 320L)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1920dp-h1080dp-television-mdpi-notouch-dpad")
    fun emAltaChegaAo14EmTvMdpi1x() {
        executarCaminhoAteO14(larguraTelaDp = 1920f, intervaloMs = 320L)
    }
}
