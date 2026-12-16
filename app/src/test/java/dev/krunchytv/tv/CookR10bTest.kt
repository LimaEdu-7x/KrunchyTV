package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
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
class CookR10bTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }.comRetomadaPeloProgresso()
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    @Test
    fun tituloDaFileiraAnimeSobeComFolgaAcimaDoCartaoEscaladoEVoltaAoLugar() {
        val repo = repositorio()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        val primeiroCartaoTag = "a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}"
        val tituloTag = "titulo:${primeiraFileira.id}"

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

        fun tagSecaoDoTitulo(): String {
            var no = regra.onNodeWithTag(tituloTag).fetchSemanticsNode()
            while (true) {
                val pai = no.parent ?: error("Titulo sem secao")
                val tag = pai.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag)
                if (tag != null && tag.startsWith("secao:")) return tag
                no = pai
            }
        }

        // Compõe a fileira descendo até ela e volta 1: repouso (sem foco) medido na mesma seção.
        regra.descerAteFocar(primeiroCartaoTag)
        pressionar(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()

        val secaoRepouso = regra.onNodeWithTag(tagSecaoDoTitulo()).getBoundsInRoot()
        val tituloRepouso = regra.onNodeWithTag(tituloTag).getBoundsInRoot()
        val offsetRepouso = tituloRepouso.top.value - secaoRepouso.top.value

        // Desce para a 2ª fileira (FileiraAnime) -> foco no 1º pôster.
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()
        regra.onNodeWithTag(primeiroCartaoTag).assertIsFocused()

        val secaoFocada = regra.onNodeWithTag(tagSecaoDoTitulo()).getBoundsInRoot()
        val tituloFocado = regra.onNodeWithTag(tituloTag).getBoundsInRoot()
        val cartaoFocado = regra.onNodeWithTag(primeiroCartaoTag).getBoundsInRoot()
        val offsetFocado = tituloFocado.top.value - secaoFocada.top.value

        val subida = offsetRepouso - offsetFocado
        assertTrue("Título deveria subir ~13.75 dp, subiu $subida dp", subida >= 12f)

        val folga = cartaoFocado.top.value - tituloFocado.bottom.value
        assertTrue(
            "Folga entre base do título (${tituloFocado.bottom.value}) e topo do cartão escalado (${cartaoFocado.top.value}) deveria ser >= 4 dp, foi $folga dp",
            folga >= 4f,
        )

        capturar("S2_fileira_focada")

        // Sobe de volta para Continuar -> título volta exatamente à posição original.
        pressionar(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()
        val secaoDepois = regra.onNodeWithTag(tagSecaoDoTitulo()).getBoundsInRoot()
        val tituloDepois = regra.onNodeWithTag(tituloTag).getBoundsInRoot()
        val offsetDepois = tituloDepois.top.value - secaoDepois.top.value
        assertEquals("Título deveria voltar à posição original", offsetRepouso, offsetDepois, 0.5f)
    }

    @Test
    fun tituloDosEpisodiosSobeComFolgaAcimaDoCartaoEscaladoEVoltaAoLugar() {
        val repo = repositorio()
        val anime = runBlocking { repo.anime("113415") }

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("anime:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(ChaveArteDestaque) == anime.paisagem
        }
        regra.waitForIdle()

        // Desce para episódios, sobe para aba T2, vai para aba T1 (sem foco na fileira de episódios -> repouso).
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionLeft)
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()

        val tituloRepouso = regra.onNodeWithTag("titulo:episodios").getBoundsInRoot()

        // Desce para o 1º episódio da T1 e anda para o 2º episódio.
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionRight)
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t1e2").assertIsFocused()

        val tituloFocado = regra.onNodeWithTag("titulo:episodios").getBoundsInRoot()
        val pilula = regra.onNodeWithTag("menu:pilula").getBoundsInRoot()
        val epFocado = regra.onNodeWithTag("ep:113415-t1e2").getBoundsInRoot()

        val folgaPilula = tituloFocado.top.value - pilula.bottom.value
        assertTrue(
            "Folga entre base da pílula (${pilula.bottom.value}) e topo das abas (${tituloFocado.top.value}) deveria ser >= 12 dp (24 px), foi $folgaPilula dp",
            folgaPilula >= 12f,
        )

        val subida = tituloRepouso.top.value - tituloFocado.top.value
        assertTrue("Abas/título de episódios deveria subir ~8.62 dp, subiu $subida dp", subida >= 7.5f)

        val topoVisualMiniatura = epFocado.top.value - (115.5f * 0.08f / 2f)
        val folga = topoVisualMiniatura - tituloFocado.bottom.value
        assertTrue(
            "Folga entre base das abas (${tituloFocado.bottom.value}) e topo visual da miniatura ($topoVisualMiniatura) deveria ser >= 4 dp, foi $folga dp",
            folga >= 4f,
        )

        capturar("S3_episodios_focado")

        // Sobe de volta para a aba -> volta à posição original.
        pressionar(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        val tituloDepois = regra.onNodeWithTag("titulo:episodios").getBoundsInRoot()
        assertEquals("Abas deveriam voltar à posição original", tituloRepouso.top.value, tituloDepois.top.value, 0.5f)
    }
}
