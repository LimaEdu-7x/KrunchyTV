package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.MarcaRestauracao
import dev.krunchytv.tv.ui.SecaoFileira
import dev.krunchytv.tv.ui.TelaComFileiras
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v0.9.9: bug 1 do Continuar (marca de restauração e foco da pílula). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class ContinuarMarcaDeRestauracaoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun estaFocado(tag: String): Boolean {
        val no = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull() ?: return false
        return no.config.any { it.key.name == "Focused" && it.value == true }
    }

    private fun esperarFocado(tag: String, timeoutMs: Long = 8_000) {
        regra.waitUntil(timeoutMillis = timeoutMs) { estaFocado(tag) }
        regra.waitForIdle()
    }

    private fun tagFocada(): String? =
        regra.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes().firstOrNull()
            ?.config?.let { c -> if (SemanticsProperties.TestTag in c) c[SemanticsProperties.TestTag] else null }

    // ------------------------------------------------------------ 1. Marca de restauração

    @Test
    fun marcaRestauracao_soOEfeitoAtualDesarma() {
        val marca = MarcaRestauracao()
        marca.armar()
        val antigo = marca.iniciarEfeito()
        val novo = marca.iniciarEfeito()
        marca.terminarEfeito(antigo)
        assertTrue("o finally do efeito cancelado não pode desarmar a restauração do novo", marca.ativa)
        marca.terminarEfeito(novo)
        assertTrue("o efeito atual desarma ao terminar", !marca.ativa)
    }

    @Test
    fun marcaRestauracao_desarmaNaSaidaAntecipada() {
        val marca = MarcaRestauracao()
        marca.armar()
        val efeito = marca.iniciarEfeito()
        // Saída antecipada do efeito (ex.: menu abriu): o finally termina.
        marca.terminarEfeito(efeito)
        assertTrue("saída antecipada desarma", !marca.ativa)
        assertTrue("depois de desarmar, qualquer id volta a atualizar o foco", marca.aceita("outro", "pedido"))
    }

    // ------------------------------------------------------------ 2. Restauração não rouba a pílula

    @Test
    fun restaurarFocoNaoRoubaOFocoDaPilula() {
        val itens = runBlocking { repoFalso().continuar() }
        var sinal by mutableStateOf(0)
        regra.setContent {
            KrunchyTVTheme {
                TelaComFileiras(
                    ativa = true,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    carregando = false,
                    erro = null,
                    aoTentar = {},
                    secoes = listOf(SecaoFileira.Continuar(itens)),
                    nomesGeneros = emptyMap(),
                    mensagemVazia = "",
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                    sinalDeFoco = sinal,
                )
            }
        }
        regra.waitForIdle()
        val primeiro = "c:${itens.first().anime.id}"
        esperarFocado(primeiro)
        pressionar(Key.DirectionRight, 2)
        esperarFocado("c:${itens[2].anime.id}")
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")

        // Um sinal de foco novo não pode puxar o foco de volta ao conteúdo.
        regra.runOnIdle { sinal++ }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        assertTrue("A restauração roubou o foco da pílula; foco em ${tagFocada()}", estaFocado("menu:pilula"))
    }
}
