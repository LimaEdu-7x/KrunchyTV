package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class BuscarTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun abrirBuscar(repo: RepositorioFalso) {
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Buscar").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Buscar").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun focoInicialNaTeclaAEAtalhosVisiveis() {
        val repo = repositorio()
        val primeiroAnimeEmAlta = runBlocking { repo.fileirasInicio() }.first().animes.first()
        abrirBuscar(repo)

        regra.onNodeWithTag("tecla:a").assertIsFocused()
        regra.onNodeWithTag("titulo:emAlta").assertIsDisplayed()
        regra.onNodeWithTag("emAlta:${primeiroAnimeEmAlta.id}").assertIsDisplayed()
    }

    @Test
    fun abrirAnimeEmAltaEVoltarDevolveAoMesmoCartao() {
        val repo = repositorio()
        val primeiroAnimeEmAlta = runBlocking { repo.fileirasInicio() }.first().animes.first()
        abrirBuscar(repo)

        // Navega da tecla "a" até a última coluna ("f") e depois Direita -> primeiro pôster de Em alta.
        repeat(6) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("emAlta:${primeiroAnimeEmAlta.id}").assertIsFocused()

        regra.onNodeWithTag("emAlta:${primeiroAnimeEmAlta.id}").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("emAlta:${primeiroAnimeEmAlta.id}").assertIsFocused()
    }

    @Test
    fun digitarMostraResultadosEVoltarFocaOMenu() {
        val repo = repositorio()
        val resultados = runBlocking { repo.buscar("one") }
        abrirBuscar(repo)

        regra.onNodeWithTag("buscar:campo").performTextInput("one")
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()

        regra.waitUntil(timeoutMillis = 3_000) {
            regra.onAllNodesWithTag("bp:${resultados.first().id}").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("bp:${resultados.first().id}").assertIsDisplayed()

        regra.onNodeWithTag("bp:${resultados.first().id}").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("bp:${resultados.first().id}").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("menu:Buscar").assertIsFocused()
    }

    @Test
    fun buscaSemResultadoMostraFraseDoDesign() {
        val repo = repositorio()
        abrirBuscar(repo)

        regra.onNodeWithTag("buscar:campo").performTextInput("zzzzinexistente")
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()

        regra.onNodeWithTag("buscar:vazio")
            .assertIsDisplayed()
            .assertTextEquals("Nada encontrado para “zzzzinexistente”. Tente o nome original ou menos palavras.")
    }

    @Test
    fun capturaBuscarAtalhos() {
        val repo = repositorio()
        abrirBuscar(repo)
        regra.mainClock.advanceTimeBy(500)
        capturar("jvm_buscar_atalhos")
    }

    @Test
    fun capturaBuscarResultados() {
        val repo = repositorio()
        abrirBuscar(repo)
        regra.onNodeWithTag("buscar:campo").performTextInput("a")
        regra.mainClock.advanceTimeBy(500)
        regra.waitForIdle()
        capturar("jvm_buscar_resultados")
    }

    @Test
    fun capturaBuscarSemResultado() {
        val repo = repositorio()
        abrirBuscar(repo)
        regra.onNodeWithTag("buscar:campo").performTextInput("xyz")
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        capturar("jvm_buscar_sem_resultado")
    }
}
