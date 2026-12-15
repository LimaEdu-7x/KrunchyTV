package dev.krunchytv.tv

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.EstadoTeclado
import dev.krunchytv.tv.ui.RegistroFoco
import dev.krunchytv.tv.ui.TECLAS_123
import dev.krunchytv.tv.ui.TECLAS_ABC
import dev.krunchytv.tv.ui.TecladoTv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** teclado: grade da foto da Apple TV, Espaço à esquerda, estados da aba e nomes de tecla únicos. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj12Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val digitado = StringBuilder()

    private fun montar(extra: List<String> = emptyList()) {
        val estado = EstadoTeclado()
        val registro = RegistroFoco()
        regra.setContent {
            KrunchyTVTheme {
                TecladoTv(
                    estado = estado,
                    registro = registro,
                    prefixoTecla = "t:",
                    prefixoAba = "a:",
                    aoDigitar = { digitado.append(it) },
                    aoEspaco = {},
                    aoApagar = {},
                    aoLimpar = {},
                    linhaExtra = extra,
                    modifier = Modifier.width(226.dp).background(Color(0xFF2B2B2F)),
                )
            }
        }
        regra.waitForIdle()
    }

    private fun focar(tag: String) = regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)

    private fun tecla(k: Key) {
        regra.onRoot().performKeyInput { pressKey(k) }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj12").canonicalFile.apply { mkdirs() }
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    /** Brilho do fundo da pílula, longe do texto. */
    private fun brilho(tag: String): Float {
        val imagem = regra.onNodeWithTag(tag).captureToImage()
        return imagem.toPixelMap()[imagem.width / 5, imagem.height / 2].luminance()
    }

    @Test
    fun abaAtivaSemFocoECinzaTranslucidaEComFocoEBranca() {
        montar()
        focar("t:a")
        val inativa = brilho("a:123")
        val semFoco = brilho("a:abc")
        assertTrue("sem foco: cinza translúcida ($semFoco)", semFoco > inativa + 0.05f && semFoco < 0.5f)
        focar("a:abc")
        regra.waitForIdle()
        val comFoco = brilho("a:abc")
        assertTrue("com foco: branca ($comFoco)", comFoco > 0.85f)
    }

    @Test
    fun linhasSoOAbcGanhaAFileiraExtra() {
        val teclado = EstadoTeclado()
        val atalhos = listOf("@", ".com")
        assertEquals(TECLAS_ABC + listOf(atalhos), teclado.linhas(atalhos))
        teclado.maiusculas = true
        assertEquals("A", teclado.linhas()[0][0])
        teclado.numerico = true
        assertEquals(TECLAS_123, teclado.linhas(atalhos))
    }

    @Test
    fun a123TemSeteFileirasDeSeisSemRepetir() {
        assertEquals(List(7) { 6 }, TECLAS_123.map { it.size })
        assertEquals(42, TECLAS_123.flatten().toSet().size)
    }

    @Test
    fun descerDeYeZCaiNoEspaco() {
        montar()
        for (letra in listOf("y", "z")) {
            focar("t:$letra")
            tecla(Key.DirectionDown)
            regra.onNodeWithTag("t:espaco").assertIsFocused()
        }
    }

    @Test
    fun shiftDepoisDoLimparLigaMaiusculas() {
        montar()
        focar("t:limpar")
        tecla(Key.DirectionRight)
        regra.onNodeWithTag("t:shift").assertIsFocused()
        tecla(Key.DirectionCenter)
        focar("t:A")
        tecla(Key.DirectionCenter)
        assertEquals("A", digitado.toString())
        capturar("teclado_maiusculas")
    }

    @Test
    fun abaAtivaMudaENa123AparecemAs42TeclasEOPontoCom() {
        montar(listOf("@", ".com"))
        regra.onNodeWithContentDescription("abc, selecionado").assertExists()
        capturar("teclado_abc")
        focar("a:123")
        tecla(Key.DirectionCenter)
        regra.onNodeWithContentDescription("123, selecionado").assertExists()
        TECLAS_123.flatten().forEach { regra.onNodeWithTag("t:$it").assertIsDisplayed() }
        focar("t:.com")
        tecla(Key.DirectionCenter)
        assertEquals(".com", digitado.toString())
        focar("t:8")
        capturar("teclado_123")
    }
}
