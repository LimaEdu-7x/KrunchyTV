package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * F4: Crunchylists na Minha área, adicionar à lista na página do anime e limpar histórico.
 * As capturas vão para build/stills/f4/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class F4Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/f4").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun comporInicio(repo: Repositorio): List<Continuar> {
        val itens = runBlocking { repo.continuar() }.toList()
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        return itens
    }

    private fun comporMinhaArea(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun clicar(tag: String) {
        regra.onNodeWithTag(tag).requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    @Test
    fun menuDoContinuarFicaOpacoPorCimaDoCard() {
        val itens = comporInicio(repoFalso())
        val id = itens.first().anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(700L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("c:menu:$id").assertExists()
        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
        capturar("menu_continuar_opaco")
    }

    @Test
    fun limparHistoricoPedeConfirmacaoComFocoNoCancelar() {
        val repo = repoFalso()
        comporMinhaArea(repo)
        regra.descerAteFocar("acao:minhaArea:acoes:limparHistorico", maxPassos = 30)
        clicar("acao:minhaArea:acoes:limparHistorico")
        regra.onNodeWithTag("historico:confirmar").assertExists()
        regra.onNodeWithTag("historico:cancelar").assertIsFocused()
        capturar("confirmar_limpar_historico")

        clicar("historico:limpar")
        regra.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.historico(1) }.isEmpty()
        }
    }

}
