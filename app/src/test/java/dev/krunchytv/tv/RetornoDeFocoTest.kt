package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PainelMinhasListas
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaBuscar
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v0.9.9: defeitos achados na TV depois da vitral-098.
 * A sugestão do Buscar é escolhida com a lista de resultados rolada: o 1º cartão
 * só volta a compor no quadro seguinte ao scrollToItem, mais de um quadro depois
 * da tentativa de foco.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class RetornoDeFocoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    /** Resultados longos para a lista poder rolar e o 1º cartão sair da composição. */
    private fun repoComResultadosLongos(): Repositorio {
        val base = repoFalso()
        val extras: List<Anime> = runBlocking { base.fileirasInicio() }
            .flatMap { it.animes }
            .distinctBy { it.id }
        return object : Repositorio by base {
            override suspend fun buscar(texto: String): List<Anime> {
                val achados = base.buscar(texto)
                val ids = achados.map { it.id }.toSet()
                return achados + extras.filter { it.id !in ids }
            }
        }
    }

    private fun comporBuscar(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = {}, aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("tecla:o").fetchSemanticsNodes().isNotEmpty()
        }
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

    private fun tagFocada(): String? {
        val no = regra.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull() ?: return null
        return if (SemanticsProperties.TestTag in no.config) no.config[SemanticsProperties.TestTag] else null
    }

    @Test
    fun sugestaoComListaRoladaFocaOPrimeiroCartao() {
        val repo = repoComResultadosLongos()
        PreferenciasApp.limparHistoricoBusca(ApplicationProvider.getApplicationContext())
        comporBuscar(repo)

        for (letra in listOf("o", "n", "e")) {
            regra.onNodeWithTag("tecla:$letra").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty()
        }

        // Rola a lista de resultados para longe do topo: o 1º cartão deixa de estar composto.
        regra.onNodeWithTag("buscar:resultados").performScrollToIndex(6)
        regra.waitForIdle()

        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        val textoSugestao = runBlocking { repo.sugestoes("one") }.first()
        pressionar(Key.DirectionCenter)

        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()

        val esperado = "bp:${runBlocking { repo.buscar(textoSugestao) }.first().id}"
        val compostos = regra.onAllNodes(
            androidx.compose.ui.test.SemanticsMatcher("bp") { n ->
                SemanticsProperties.TestTag in n.config &&
                    n.config[SemanticsProperties.TestTag].startsWith("bp:")
            },
        ).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }

        assertTrue(
            "Foco esperado em $esperado; focado em ${tagFocada()}; cartões compostos: $compostos",
            estaFocado(esperado),
        )
    }

    @Test
    fun voltarDaListaDevolveFocoAoCartaoDaLista() {
        val repo = repoFalso()
        regra.setContent {
            KrunchyTVTheme {
                PainelMinhasListas(repositorio = repo, animeId = null, aoFechar = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("listas:criar").fetchSemanticsNodes().isNotEmpty()
        }
        val lista = runBlocking { repo.crunchylistas() }.first()
        val cartao = "listas:abrir:${lista.id}"
        regra.onNodeWithTag(cartao).requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        assertTrue("Foco de volta em $cartao; focado em ${tagFocada()}", estaFocado(cartao))
    }
}
