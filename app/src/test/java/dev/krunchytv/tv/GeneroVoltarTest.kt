package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaGenero
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v0.9.9: Voltar na página de UM gênero cai no mesmo cartão e na mesma rolagem. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class GeneroVoltarTest {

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

    private fun posicao(tag: String): Pair<Float, Float> {
        val p = regra.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot
        return p.x to p.y
    }

    /** Repositório com muitas linhas no gênero, para a grade rolar de verdade. */
    private fun repoComGeneroLongo(n: Int): Pair<Repositorio, String> {
        val base = repoFalso()
        val generoId = runBlocking { base.generos().first().id }
        val modelo = runBlocking { base.animesDoGenero(generoId) }
        val longos = (0 until n).map { i -> modelo[i % modelo.size].copy(id = "g$i") }
        val repo = object : Repositorio by base {
            override suspend fun animesDoGenero(id: String): List<Anime> = longos
        }
        return repo to generoId
    }

    @Test
    fun voltar_paginaDeUmGeneroMesmoCartaoMesmaRolagem() {
        val (repo, generoId) = repoComGeneroLongo(30)
        var fora by mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                val estado = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (!fora) {
                    estado.SaveableStateProvider("genero") {
                        TelaGenero(
                            generoId = generoId,
                            repositorio = repo,
                            aoAbrirAnime = { fora = true },
                            aoVoltar = {},
                        )
                    }
                } else {
                    estado.SaveableStateProvider("outra") {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.testTag("fora"),
                        )
                    }
                }
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("gp:g0").fetchSemanticsNodes().isNotEmpty()
        }
        esperarFocado("gp:g0")

        // Desce duas linhas e anda 2 cartões: o cartão focado exige rolagem.
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionRight, 2)
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        val alvo = tagFocada() ?: error("nada focado antes de abrir")
        assertTrue("o cartão alvo é da grade: $alvo", alvo.startsWith("gp:"))
        val antes = posicao(alvo)

        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty()
        }
        regra.runOnIdle { fora = false }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()

        assertTrue("Depois de voltar o foco devia estar em $alvo, mas está em ${tagFocada()}", estaFocado(alvo))
        val depois = posicao(alvo)
        assertEquals("$alvo: x depois de voltar", antes.first, depois.first, 2f)
        assertEquals("$alvo: y depois de voltar (rolagem)", antes.second, depois.second, 2f)
    }
}
