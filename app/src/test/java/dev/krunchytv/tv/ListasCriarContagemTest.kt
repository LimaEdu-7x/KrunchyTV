package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
 * Criar lista e voltar ao hub: a contagem já inclui a nova, mesmo com a Crunchyroll devagar ou devolvendo
 * o índice velho por um instante (o que a TV viu e o teste antigo, com repositório instantâneo, não pegava).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class ListasCriarContagemTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        CacheTelas.limpar()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ctx).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurar() = SingletonImageLoader.reset()

    /** [leiturasVelhas]: quantas leituras depois da criação ainda devolvem o índice sem a lista nova. */
    private class Conta(base: RepositorioFalso, val demoraMs: Long, var leiturasVelhas: Int) : Repositorio by base {
        val servidor = mutableListOf(Fileira("favs", "Favoritos", emptyList()))
        var velho: List<Fileira> = servidor.toList()
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> {
            delay(demoraMs)
            if (leiturasVelhas > 0) { leiturasVelhas--; return velho }
            return servidor.toList()
        }
        override suspend fun criarLista(titulo: String): String {
            delay(demoraMs)
            servidor += Fileira("nova-1", titulo, emptyList())
            return "nova-1"
        }
    }

    private fun passar(ms: Long = 700L) { regra.mainClock.advanceTimeBy(ms); regra.waitForIdle() }
    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun tecla(k: Key) { regra.onRoot().performKeyInput { pressKey(k) }; passar() }
    private fun focar(tag: String) { regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus); passar() }
    private fun resumo(): String =
        regra.onNodeWithTag("listas:resumo").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun criarEVoltar(c: Conta) {
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = c, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:criar") }
        passar(1000)
        assertTrue("começa com 2 listas: ${resumo()}", resumo().startsWith("2 listas"))
        focar("listas:criar")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:nome:tela") }
        focar("listas:nome:tecla:a")
        tecla(Key.DirectionCenter)
        focar("listas:nome:concluir")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:cartao:nova-1") }
        passar(300)
    }

    @Test
    fun repositorioQueDemora_hubMostraAContagemNova() {
        val c = Conta(base(), demoraMs = 400, leiturasVelhas = 0)
        criarEVoltar(c)
        assertTrue("o hub volta com 3 listas: ${resumo()}", resumo().startsWith("3 listas"))
    }

    @Test
    fun repositorioQueDevolveAListaAntigaPorUmInstante_hubMostraAContagemNova() {
        val c = Conta(base(), demoraMs = 100, leiturasVelhas = 2)
        criarEVoltar(c)
        assertTrue("o hub volta com 3 listas mesmo com o índice velho: ${resumo()}", resumo().startsWith("3 listas"))
        assertTrue("o cartão da lista nova existe", existe("listas:cartao:nova-1"))
        // Quando a leitura seguinte já traz a lista, não duplica.
        passar(2000)
        assertEquals(1, regra.onAllNodesWithTag("listas:cartao:nova-1").fetchSemanticsNodes().size)
    }

    private fun base(): RepositorioFalso {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
    }
}
