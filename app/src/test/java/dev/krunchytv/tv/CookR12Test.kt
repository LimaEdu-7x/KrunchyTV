package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.contadorComposicaoCartaoAnime
import dev.krunchytv.tv.ui.contadorComposicaoFileiraAnime
import dev.krunchytv.tv.ui.contadorDesenhoArteDestaque
import dev.krunchytv.tv.ui.contadorGeracaoSombraCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR12Test {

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

    @Test
    fun benchmarkRolagemFileiraSemBlurPorQuadroESemRecomposicaoDeAnimacao() {
        val repo = repositorio()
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

        // Desce para Continuar -> captura S2_continuar.png -> desce para Em alta -> captura S2_inicio.png.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        capturar("S2_continuar")

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()

        // Captura S2 para comparação visual (foco na Em alta).
        capturar("S2_inicio")
        capturar("S2_r12_fileira")

        // Zera contadores após a fileira estabilizada e navega 5 cartões para a direita.
        contadorGeracaoSombraCache = 0
        contadorComposicaoFileiraAnime = 0
        contadorComposicaoCartaoAnime = 0
        contadorDesenhoArteDestaque = 0

        repeat(5) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(250L)
            regra.waitForIdle()
        }

        val sombrasGeradas = contadorGeracaoSombraCache
        val recompFileira = contadorComposicaoFileiraAnime
        val recompCartoes = contadorComposicaoCartaoAnime
        val desenhosArteDestaque = contadorDesenhoArteDestaque

        println("R15 BENCHMARK (5 teclas Direita): sombrasGeradas=$sombrasGeradas, desenhosArteDestaque=$desenhosArteDestaque, recompFileira=$recompFileira, recompCartoes=$recompCartoes")

        // 0 gerações de sombra e 0 desenhos da arte do destaque durante a rolagem nas fileiras.
        assertEquals("Nenhuma sombra deveria ser recalculada durante a rolagem", 0, sombrasGeradas)
        assertEquals("Arte do destaque não deve desenhar quando fora da tela", 0, desenhosArteDestaque)
        // 0 recomposições da FileiraAnime durante a navegação horizontal.
        assertEquals("FileiraAnime não deve recompor ao navegar entre cartões", 0, recompFileira)
        // Apenas os cartões que mudam focado recompõem 1x por tecla (sem recompor nos frames da animação de 180 ms).
        assertTrue(
            "Esperado <= 16 recomposições de CartaoAnime em 5 teclas (2 por tecla + novos itens), mas houve $recompCartoes",
            recompCartoes <= 16,
        )
    }
}
