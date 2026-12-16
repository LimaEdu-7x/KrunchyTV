package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.AFASTAMENTO_VIZINHO_CONTINUAR_DP
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * O cartão focado do Continuar não encosta no vizinho: os dois vizinhos saem alguns dp para o lado
 * enquanto ele está em foco e voltam quando o foco sai. O cartão focado não anda.
 * Mede o centro horizontal de cada cartão (a escala de foco cresce em torno do centro e não o move).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class ContinuarAfastamentoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun prepararCoil() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(contexto).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarCoil() = SingletonImageLoader.reset()

    private fun base(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private val ids: List<String> by lazy { runBlocking { base().continuar() }.map { "c:${it.anime.id}" } }

    private fun passar(ms: Long = 700L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun focar(tag: String, ms: Long = 700L) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar(ms)
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun focoAtual(): String =
        regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
            .fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.TestTag).orEmpty()

    // Centro sem o corte da tela (boundsInRoot recorta cartões que passam da borda).
    private fun centroX(tag: String): Float {
        val no = regra.onNodeWithTag(tag).fetchSemanticsNode()
        return no.layoutInfo.coordinates.localToRoot(Offset(no.size.width / 2f, no.size.height / 2f)).x
    }

    private val seisDp get() = AFASTAMENTO_VIZINHO_CONTINUAR_DP * regra.density.density

    private fun abrir(minhaArea: Boolean, reduzir: Boolean = false) {
        assertTrue("o falso precisa de 3 ou mais em Continuar", ids.size >= 3)
        regra.setContent {
            CompositionLocalProvider(LocalReduzirMovimento provides reduzir) {
                KrunchyTVTheme {
                    if (minhaArea) {
                        TelaMinhaArea(
                            repositorio = base(), abaAtiva = Aba.MinhaArea, aoEscolherAba = {},
                            aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> },
                        )
                    } else {
                        TelaInicio(
                            repositorio = base(), abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {},
                            aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> },
                        )
                    }
                }
            }
        }
        regra.waitUntil(8_000) { existe(ids.first()) }
        passar(900L)
        // Linha de base limpa: foco fora da fileira (o foco inicial pode já estar num cartão).
        focar(ids.first())
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        passar()
        assertTrue("o foco saiu do Continuar: ${focoAtual()}", !focoAtual().startsWith("c:"))
    }

    /** Distância entre os centros de dois cartões: a rolagem da fileira move todos juntos e não a muda. */
    private fun dist(a: Int, b: Int) = centroX(ids[b]) - centroX(ids[a])

    private val tol = 0.5f

    /** Entra na fileira pelo 1º cartão (a TV devolve o foco ao lembrado) e anda com a seta direita. */
    private fun irPara(indice: Int) {
        focar(ids.first())
        tecla(Key.DirectionRight, indice)
        assertEquals(ids[indice], focoAtual())
    }

    private fun conferirMeio(minhaArea: Boolean) {
        abrir(minhaArea)
        val d01 = dist(0, 1); val d12 = dist(1, 2)
        irPara(1)
        // Vizinhos 0 e 2 saem 6 dp para fora; o 1 (focado) fica.
        assertEquals("o 0 saiu 6 dp para a esquerda", d01 + seisDp, dist(0, 1), tol)
        assertEquals("o 2 saiu 6 dp para a direita", d12 + seisDp, dist(1, 2), tol)
        // Foco para o cartão seguinte: o 1 vira vizinho da esquerda e o 0 volta ao lugar.
        tecla(Key.DirectionRight)
        assertEquals(ids[2], focoAtual())
        assertEquals("o 0 voltou e o 1 saiu 6 dp", d01 - seisDp, dist(0, 1), tol)
        assertEquals("o 1 saiu 6 dp e o 2 está parado", d12 + seisDp, dist(1, 2), tol)
        // Foco sai da fileira (para cima): todos voltam.
        tecla(Key.DirectionUp)
        assertTrue("o foco saiu do Continuar: ${focoAtual()}", !focoAtual().startsWith("c:"))
        assertEquals(d01, dist(0, 1), tol)
        assertEquals(d12, dist(1, 2), tol)
    }

    @Test
    fun inicio_meioDaFileira_vizinhosSaem6dpEVoltam() = conferirMeio(minhaArea = false)

    @Test
    fun minhaArea_meioDaFileira_vizinhosSaem6dpEVoltam() = conferirMeio(minhaArea = true)

    @Test
    fun primeiroCartao_soOVizinhoDaDireitaSai() {
        abrir(minhaArea = false)
        val d01 = dist(0, 1); val d12 = dist(1, 2)
        irPara(0)
        assertEquals(d01 + seisDp, dist(0, 1), tol)
        assertEquals("o 1 saiu 6 dp e o 2 não anda", d12 - seisDp, dist(1, 2), tol)
    }

    @Test
    fun ultimoCartao_soOVizinhoDaEsquerdaSai() {
        abrir(minhaArea = false)
        val n = ids.size
        irPara(n - 1)
        val comFoco = dist(n - 3, n - 2) to dist(n - 2, n - 1)
        tecla(Key.DirectionUp)
        val sem = dist(n - 3, n - 2) to dist(n - 2, n - 1)
        assertEquals("o penúltimo saiu 6 dp para a esquerda", sem.first - seisDp, comFoco.first, tol)
        assertEquals("e o último ficou onde estava", sem.second + seisDp, comFoco.second, tol)
    }

    @Test
    fun comMovimentoNormalOVizinhoAnimaPeloCaminho() {
        abrir(minhaArea = false)
        irPara(0) // o 1 é vizinho da direita: 6 dp para fora
        val de = dist(1, 2)
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        passar(60L)
        val meio = dist(1, 2)
        assertTrue("em movimento: $de < $meio < ${de + 2 * seisDp}", meio > de + tol && meio < de + 2 * seisDp - tol)
        passar(500L)
        assertEquals("o 1 volta e o 2 sai", de + 2 * seisDp, dist(1, 2), tol)
    }

    @Test
    fun reduzirMovimento_oVizinhoVaiDireitoAoLugar() {
        abrir(minhaArea = false, reduzir = true)
        irPara(0)
        val de = dist(1, 2)
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        passar(60L)
        assertEquals("sem animação", de + 2 * seisDp, dist(1, 2), tol)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        // O foco sai num quadro e o vizinho volta no seguinte: sem passar por valor intermediário (animação).
        val antes = de + 2 * seisDp
        val depois = de + seisDp
        repeat(10) {
            passar(16L)
            val d = dist(1, 2)
            assertTrue("sem valor intermediário: $d", kotlin.math.abs(d - antes) <= tol || kotlin.math.abs(d - depois) <= tol)
        }
        assertEquals("e volta direto", depois, dist(1, 2), tol)
    }
}
