package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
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
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaBuscar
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
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR08Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun tagFocada(): String {
        val nos = regra.onAllNodes(isFocused()).fetchSemanticsNodes()
        return nos.firstOrNull()?.config?.getOrNull(SemanticsProperties.TestTag).orEmpty()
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
    fun navegacaoCompletaComTeclasNoTecladoSugestoesEResultados() {
        val repo = repositorio()
        val resultadosJu = runBlocking { repo.buscar("ju") }
        assertTrue("Esperado resultados para 'ju'", resultadosJu.isNotEmpty())

        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("tecla:a").assertIsFocused()

        // Digita "ju" usando apenas setas e OK no teclado próprio:
        // "a" (0,0) -> Baixo -> "g" (1,0) -> 3x Direita -> "j" (1,3) -> OK
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionRight, 3)
        regra.onNodeWithTag("tecla:j").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // "j" (1,3) -> 2x Baixo -> "v" (3,3) -> Esquerda -> "u" (3,2) -> OK
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("tecla:u").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // Aguarda debounce de 250 ms
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 3_000) {
            regra.onAllNodesWithTag("bp:${resultadosJu.first().id}").fetchSemanticsNodes().isNotEmpty()
        }

        // Direita até passar a última coluna ("x") -> entra nos resultados.
        pressionar(Key.DirectionRight, 4)
        assertTrue("Direita do teclado deve ir a um resultado, foi '${tagFocada()}'", tagFocada().startsWith("bp:"))

        // Esquerda na 1ª coluna volta ao teclado.
        pressionar(Key.DirectionLeft)
        assertTrue("Esquerda dos resultados deve voltar ao teclado, foi '${tagFocada()}'", tagFocada().startsWith("tecla:"))

        // Baixo até as sugestões embaixo do teclado.
        repeat(4) {
            if (!tagFocada().startsWith("sugestao:")) pressionar(Key.DirectionDown)
        }
        regra.onNodeWithTag("sugestao:0").assertIsFocused()

        // OK na 1ª sugestão preenche o campo.
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()
        regra.onNodeWithTag("bp:${resultadosJu.first().id}").assertIsDisplayed()
    }

    @Test
    fun capturasCookR08Busca() {
        val repo = repositorio()
        val resultadosJu = runBlocking { repo.buscar("ju") }
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("tecla:a").assertIsFocused()

        // 1. S4_vazio.png (foco na tecla "a")
        capturar("S4_vazio")

        // Digita "ju" pelo teclado próprio: "a" -> "j" -> OK -> "u" -> OK
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionRight, 3)
        regra.onNodeWithTag("tecla:j").assertIsFocused()
        pressionar(Key.DirectionCenter)
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("tecla:u").assertIsFocused()
        pressionar(Key.DirectionCenter)

        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 3_000) {
            regra.onAllNodesWithTag("bp:${resultadosJu.first().id}").fetchSemanticsNodes().isNotEmpty()
        }

        // 2. S4_sugestoes.png (texto "ju", foco na 1ª sugestão)
        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("sugestao:0").assertIsFocused()
        capturar("S4_sugestoes")

        // 3. S4_texto.png (texto "ju", foco num resultado)
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("bp:${resultadosJu.first().id}").assertIsFocused()
        capturar("S4_texto")
    }

    @Test
    fun capturaS5MenuAbertoNoInicio() {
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
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("destaque:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(dev.krunchytv.tv.ui.ChaveArteDestaque) == primeiro.anime.paisagem
        }
        regra.waitForIdle()

        // Abre o menu lateral com Esquerda no destaque principal -> foco em Início.
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        regra.onNodeWithTag("menu:Ajustes").assertIsDisplayed()
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()
        capturar("S5_menu")
    }

    @Test
    fun capturasS6GenerosEMinhaArea() {
        val repo = repositorio()
        val primeiroGenero = runBlocking { repo.generos() }.first()
        val primeiroAnimeGenero = runBlocking { repo.animesDoGenero(primeiroGenero.id) }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }

        // Navega para Gêneros pelo menu -> desce para o 1º pôster da grade de 6 colunas.
        pressionar(Key.DirectionLeft)
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("g:${primeiroGenero.id}").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        // OK no gênero entra nele e foca o primeiro anime da grade.
        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("gp:${primeiroAnimeGenero.id}").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("gp:${primeiroAnimeGenero.id}").assertIsFocused()
        regra.mainClock.advanceTimeBy(350)
        regra.waitForIdle()
        capturar("S6_generos")

        // Navega para Minha área pelo menu -> foco em Continuar / desce para Minha lista.
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("menu:MinhaArea").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(450)
        regra.waitForIdle()
        capturar("S6_minha_area")
    }
}
