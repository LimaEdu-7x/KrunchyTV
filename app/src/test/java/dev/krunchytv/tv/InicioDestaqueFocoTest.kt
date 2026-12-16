package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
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
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** O destaque do Início não troca sozinho com o foco em qualquer botão dele (o OK cairia em outro anime). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class InicioDestaqueFocoTest {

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

    private var abriu: String? = null

    private fun abrir() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val r = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(r, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = { abriu = it }, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(1200L)
        regra.waitForIdle()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun passar(ms: Long) { regra.mainClock.advanceTimeBy(ms); regra.waitForIdle() }
    private fun focar(tag: String) { regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus); regra.waitForIdle() }

    /** O 1º destaque ainda é o atual: o ponto 0 é o "progresso", não um ponto comum. */
    private fun noPrimeiro() = existe("destaque:progresso") && !existe("destaque:ponto:0")

    @Test
    fun focoEmQualquerBotaoDoDestaque_naoTrocaSozinho() {
        abrir()
        for (botao in listOf("destaque:principal", "destaque:lista", "destaque:info", "destaque:proximo")) {
            if (!existe(botao)) continue
            focar(botao)
            passar(20_000)
            assertTrue("com o foco em $botao o destaque não pode trocar sozinho", noPrimeiro())
        }
    }

    @Test
    fun okNoFimDeUmaEspera_abreOAnimeQueEstavaNaTela() {
        abrir()
        focar("destaque:info")
        passar(4_000)
        val esperado = abriuAposOk()
        assertTrue("o OK abriu o anime do destaque que estava na tela ($esperado)", esperado != null)
        passar(9_000)
        abriu = null
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passar(300)
        assertEquals("depois de esperar o destaque continua o mesmo", esperado, abriu)
    }

    private fun abriuAposOk(): String? {
        abriu = null
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passar(300)
        return abriu
    }

    @Test
    fun focoForaDosBotoes_voltaAGirar() {
        abrir()
        focar("destaque:principal")
        passar(10_000)
        assertTrue(noPrimeiro())
        focar("menu:pilula")
        passar(9_000)
        assertTrue("fora dos botões o destaque volta a girar", !noPrimeiro())
    }
}
