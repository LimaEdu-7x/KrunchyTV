package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.graphics.toPixelMap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import kotlinx.coroutines.runBlocking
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
class PainelAnimeBarraRolagemTest {
    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(sinopse: String): Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val animeBase = runBlocking { base.anime("113415") }
        return object : Repositorio by base {
            override suspend fun anime(id: String): Anime = animeBase.copy(
                sinopse = sinopse,
                ano = 0,
                generos = emptyList(),
                estudio = null,
                audios = emptyList(),
                legendas = emptyList(),
            )
        }
    }

    private fun abrirDetalhes(sinopse: String) {
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repositorio(sinopse), animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitUntil(8_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        repeat(3) { regra.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) } }
        regra.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        regra.waitUntil(8_000) {
            regra.onAllNodesWithTag("anime:detalhes").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
    }

    private fun abrirSinopse(sinopse: String) {
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repositorio(sinopse), animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitUntil(8_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionUp) }
        regra.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        regra.waitUntil(8_000) {
            regra.onAllNodesWithTag("anime:sinopseCard").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = System.getProperty("bettercr.captureDir")?.takeIf { it.isNotBlank() }?.let(::File) ?: return
        pasta.mkdirs()
        regra.onRoot().captureRoboImage(File(pasta, nome).absolutePath)
    }

    @Test
    fun painelLongoMostraPilhaSemRolarMantem28DpEAcompanhaAteOFim() {
        abrirDetalhes(List(42) { "Trecho longo ${it + 1}: informações para verificar a rolagem contínua do painel." }.joinToString(" "))
        val barra = regra.onNodeWithTag("anime:detalhes:barra")
        barra.assertIsDisplayed()

        capturar("painel_info.png")

        val densidade = regra.activity.resources.displayMetrics.density
        val bounds = barra.getBoundsInRoot()
        val imagemInicial = regra.onRoot().captureToImage()
        val inicio = intervaloPilha(imagemInicial, bounds.left.value, bounds.top.value, bounds.bottom.value, densidade)
        assertEquals("a pílula tem 28 dp", (28 * densidade).toInt(), inicio.last - inicio.first + 1)
        assertTrue("a pílula começa junto ao topo", inicio.first <= (bounds.top.value * densidade).toInt() + 1)

        repeat(50) {
            regra.onRoot().performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionDown) }
        }
        regra.waitForIdle()
        val imagemFinal = regra.onRoot().captureToImage()
        val fim = intervaloPilha(imagemFinal, bounds.left.value, bounds.top.value, bounds.bottom.value, densidade)
        assertTrue("a pílula chega à base no fim do texto", fim.last >= (bounds.bottom.value * densidade).toInt() - 1)
        assertEquals("a pílula mantém 28 dp no fim", (28 * densidade).toInt(), fim.last - fim.first + 1)
    }

    @Test
    fun painelSemConteudoRolavelNaoMostraPilha() {
        abrirDetalhes("Curta.")
        regra.onNodeWithTag("anime:detalhes:barra").assertDoesNotExist()
    }

    @Test
    fun sinopseLongaMostraPilhaSemRolar() {
        abrirSinopse(List(24) { "Texto da sinopse ${it + 1}, longo o bastante para exigir rolagem no painel." }.joinToString(" "))
        val barra = regra.onNodeWithTag("anime:sinopseCard:barra")
        barra.assertIsDisplayed()
        val densidade = regra.activity.resources.displayMetrics.density
        val bounds = barra.getBoundsInRoot()
        val range = intervaloPilha(
            regra.onRoot().captureToImage(), bounds.left.value, bounds.top.value, bounds.bottom.value, densidade,
        )
        assertEquals("a pílula da sinopse tem 28 dp", (28 * densidade).toInt(), range.last - range.first + 1)
    }

    private fun intervaloPilha(imagem: ImageBitmap, leftDp: Float, topDp: Float, bottomDp: Float, densidade: Float): IntRange {
        val mapa = imagem.toPixelMap()
        val x = ((leftDp + 1.5f) * densidade).toInt().coerceIn(0, imagem.width - 1)
        val inicio = (topDp * densidade).toInt().coerceIn(0, imagem.height - 1)
        val fim = (bottomDp * densidade).toInt().coerceIn(inicio + 1, imagem.height)
        val pixels = (inicio until fim).filter { y ->
            val cor = mapa[x, y]
            minOf(cor.red, cor.green, cor.blue) > 0.38f &&
                maxOf(cor.red, cor.green, cor.blue) - minOf(cor.red, cor.green, cor.blue) < 0.12f
        }
        assertTrue("a pílula deve estar desenhada", pixels.isNotEmpty())
        return pixels.first()..pixels.last()
    }
}
