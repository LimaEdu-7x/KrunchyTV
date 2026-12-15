package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class MinhaAreaTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun abrirMinhaArea(repo: RepositorioFalso) {
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:MinhaArea").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:MinhaArea").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun focoInicialEmMinhaArea() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        abrirMinhaArea(repo)
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()
    }

    @Test
    fun navegarEntreFileirasEVoltarParaOMenu() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }.first()
        val minhaLista = runBlocking { repo.minhaLista() }.first()
        val crunchylista = runBlocking { repo.crunchylistas() }.first()
        abrirMinhaArea(repo)

        regra.onNodeWithTag("c:${continuar.anime.id}").performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("a:minha_lista:${minhaLista.id}").assertIsFocused()

        regra.onNodeWithTag("a:minha_lista:${minhaLista.id}").performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("a:historico:${continuar.anime.id}").assertIsFocused()

        regra.onNodeWithTag("a:historico:${continuar.anime.id}").performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("a:${crunchylista.id}:${crunchylista.animes.first().id}").assertIsFocused()

        // R23-7: Voltar no conteúdo de Minha área abre o menu lateral; escolher Início volta ao Início.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:MinhaArea").assertIsFocused()

        regra.onNodeWithTag("menu:Inicio").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }

    @Test
    fun abrirAnimeEVoltarDevolveAoMesmoCartao() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }.first()
        val minhaLista = runBlocking { repo.minhaLista() }.first()
        abrirMinhaArea(repo)

        regra.onNodeWithTag("c:${continuar.anime.id}").performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        val tag = "a:minha_lista:${minhaLista.id}"
        regra.onNodeWithTag(tag).assertIsFocused()

        regra.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag(tag).assertIsFocused()
    }

    @Test
    fun fileiraEmFocoFicaSempreNaMesmaAltura() {
        val repo = repositorio()
        val crunchylistas = runBlocking { repo.crunchylistas() }.filter { it.animes.isNotEmpty() }
        abrirMinhaArea(repo)

        val alturaInicial = regra.onNodeWithTag("minhaArea:secao:0").getBoundsInRoot().top.value

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        val alturaSegunda = regra.onNodeWithTag("minhaArea:secao:1").getBoundsInRoot().top.value
        assertEquals("2ª fileira da Minha área na mesma altura", alturaInicial, alturaSegunda, 0.5f)

        // Desce por Histórico + crunchylistas
        repeat(1 + crunchylistas.size) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
        }
        val ultimoIndice = 2 + crunchylistas.size
        val alturaUltima = regra.onNodeWithTag("minhaArea:secao:$ultimoIndice").getBoundsInRoot().top.value
        assertEquals("última fileira da Minha área na mesma altura", alturaInicial, alturaUltima, 0.5f)
    }

    @Test
    fun capturaMinhaAreaFocado() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }.first()
        abrirMinhaArea(repo)
        regra.onNodeWithTag("c:${continuar.anime.id}").performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        capturar("jvm_minha_area_focado")
    }
}
