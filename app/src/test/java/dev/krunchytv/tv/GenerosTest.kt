package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class GenerosTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun abrirAbaGeneros(repo: RepositorioFalso) {
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun focoInicialEmGeneros() {
        val repo = repositorio()
        val primeiroGenero = runBlocking { repo.generos() }.first()
        abrirAbaGeneros(repo)
        regra.onNodeWithTag("g:${primeiroGenero.id}").assertIsFocused()
    }

    @Test
    fun navegarAbrirGeneroEVoltarParaOMesmoGenero() {
        val repo = repositorio()
        val generos = runBlocking { repo.generos() }
        val segundoGenero = generos[1]
        val animes = runBlocking { repo.animesDoGenero(segundoGenero.id) }
        abrirAbaGeneros(repo)

        regra.onNodeWithTag("g:${generos[0].id}").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("g:${segundoGenero.id}").assertIsFocused()

        regra.onNodeWithTag("g:${segundoGenero.id}").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()

        regra.onNodeWithTag("gp:${animes.first().id}").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        // R23-7: Voltar no conteúdo de Gêneros abre a pílula/menu; Voltar de novo devolve o foco ao pôster.
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("gp:${animes.first().id}").assertIsFocused()
    }

    @Test
    fun generoParaAnimeEVoltarDevolveAoPosterEDepoisAoGenero() {
        val repo = repositorio()
        val generos = runBlocking { repo.generos() }
        val generoAlvo = generos[1]
        val animes = runBlocking { repo.animesDoGenero(generoAlvo.id) }
        val animeAlvo = animes[1]
        abrirAbaGeneros(repo)

        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("g:${generoAlvo.id}").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        regra.onNodeWithTag("gp:${animes[0].id}").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("gp:${animeAlvo.id}").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("gp:${animeAlvo.id}").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
    }

    @Test
    fun voltarDeGenerosFocaMenuEVoltaAoInicio() {
        val repo = repositorio()
        val primeiroGenero = runBlocking { repo.generos() }.first()
        abrirAbaGeneros(repo)

        regra.onNodeWithTag("g:${primeiroGenero.id}").assertIsFocused()
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("menu:Generos").assertIsFocused()

        // R20 A4: Voltar com o menu aberto fecha o menu e devolve foco ao gênero anterior.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("g:${primeiroGenero.id}").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
    }

    @Test
    fun capturaGenerosFocado() {
        val repo = repositorio()
        val generos = runBlocking { repo.generos() }
        abrirAbaGeneros(repo)
        regra.onNodeWithTag("g:${generos[0].id}").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(500)
        capturar("jvm_generos_focado")
    }

    @Test
    fun capturaGeneroGrade() {
        val repo = repositorio()
        val primeiroGenero = runBlocking { repo.generos() }.first()
        abrirAbaGeneros(repo)
        regra.onNodeWithTag("g:${primeiroGenero.id}").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(500)
        capturar("jvm_genero_grade")
    }
}
