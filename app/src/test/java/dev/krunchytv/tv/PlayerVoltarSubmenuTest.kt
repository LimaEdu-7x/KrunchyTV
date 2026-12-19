package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class PlayerVoltarSubmenuTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun compor() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repositorio(),
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 0,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(220L)
            regra.waitForIdle()
        }
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
    }

    @Test
    fun voltarDeCadaSubmenuFocaAAbaCorrespondenteEDepoisEscondeControles() {
        compor()
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Sobe para a barra de abas (em t=0s não há botão Pular).
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()

        val abas = listOf("Info", "Legendas", "Audio", "Qualidade", "Configuracoes")
        abas.forEachIndexed { idx, nomeAba ->
            val tagAba = "player:aba:$nomeAba"
            regra.onNodeWithTag(tagAba).assertIsFocused()

            // Abre o painel com OK.
            pressionar(Key.DirectionCenter)
            assertTrue(
                "Painel da aba $nomeAba deveria estar aberto",
                regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isNotEmpty(),
            )

            // Voltar fecha o painel e foca a própria aba.
            voltar()
            assertTrue(
                "Painel da aba $nomeAba deveria ter fechado",
                regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isEmpty(),
            )
            regra.onNodeWithTag(tagAba).assertIsFocused()

            // Avança para a próxima aba (se houver).
            if (idx < abas.lastIndex) {
                pressionar(Key.DirectionRight)
            }
        }

        // Voltar novamente, já na aba, esconde os controles.
        voltar()
        assertTrue(
            "Controles deveriam ter sido escondidos ao voltar da aba",
            regra.onAllNodesWithTag("player:barra").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun voltarDeQualidadeAbertaPorConfiguracoesFocaAbaQualidade() {
        compor()
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight, 4)
        regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused()

        // Abre Configurações -> foca Qualidade (1ª opção) -> OK abre painel de Qualidade.
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()
        pressionar(Key.DirectionCenter)
        assertTrue(regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isNotEmpty())

        // Voltar deve focar a aba Qualidade (que está acesa).
        voltar()
        assertTrue(regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("player:aba:Qualidade").assertIsFocused()
    }
}
