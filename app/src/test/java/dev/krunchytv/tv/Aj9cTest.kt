package dev.krunchytv.tv

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import dev.krunchytv.tv.ui.TelaPlayer
import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CorTextoLegenda
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.abrirEditorDeLegendasDaTv
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ajustes 9, Etapa 3. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9cTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val contexto get() = ApplicationProvider.getApplicationContext<Context>()

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj9").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    @Test
    fun submenuDeLegendaESetasMudamOValor() {
        PreferenciasApp.limparTudo(contexto)
        val perfil = PerfisRepositorioFalso.perfisPadrao().first()
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides perfil) {
                    TelaAjustes(abaAtiva = Aba.Ajustes, aoEscolherAba = {}, secaoInicial = SecaoAjustes.AudioELegendas)
                }
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:legenda:personalizar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:legenda:estilo").assertIsFocused()
        tecla(Key.DirectionDown, 2)
        fun cor() = PreferenciasApp.lerEstiloLegenda(contexto, perfil.id).corTexto
        tecla(Key.DirectionRight)
        assertEquals(CorTextoLegenda.entries[1], cor())
        assertEquals(EstiloLegenda.Personalizado, PreferenciasApp.lerEstiloLegenda(contexto, perfil.id).estilo)
        capturar("submenu_legenda")
        tecla(Key.DirectionLeft)
        assertEquals(CorTextoLegenda.entries[0], cor())
        // No primeiro valor, Esquerda permanece na linha; só Voltar volta à linha que o abriu.
        tecla(Key.DirectionLeft)
        regra.onNodeWithTag("ajustes:legenda:cor").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        capturar("ajustes_audio_e_legendas")
        PreferenciasApp.limparTudo(contexto)
    }

    @Test
    fun semTelaDeLegendasNaTvDevolveFalse() {
        // O Robolectric não tem a tela do sistema registrada.
        assertFalse(abrirEditorDeLegendasDaTv(contexto))
    }

    @Test
    fun trocaRapidaDeGeneroBuscaSoOUltimoEUsaOCache() {
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val buscas = mutableListOf<String>()
        val repo = object : Repositorio by base {
            override suspend fun animesDoGenero(generoId: String) =
                base.animesDoGenero(generoId).also { buscas += generoId }
        }
        val generos = runBlocking { base.generos() }
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(repositorio = repo, abaAtiva = Aba.Generos, aoEscolherAba = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("g:${generos[0].id}").assertIsFocused()
        regra.mainClock.autoAdvance = false
        fun passar(ms: Long) {
            regra.mainClock.advanceTimeBy(ms)
            regra.waitForIdle()
        }
        fun rapido(k: Key) = repeat(3) {
            regra.onRoot().performKeyInput { pressKey(k) }
            passar(100L)
        }
        rapido(Key.DirectionRight)
        passar(600L)
        regra.onNodeWithTag("g:${generos[3].id}").assertIsFocused()
        assertEquals(listOf(generos[0].id, generos[3].id), buscas)
        rapido(Key.DirectionLeft)
        passar(600L)
        regra.onNodeWithTag("g:${generos[0].id}").assertIsFocused()
        assertEquals("o primeiro veio do cache", listOf(generos[0].id, generos[3].id), buscas)
    }

    @Test
    fun generosAbreDiretoETrocaSemEsqueleto() {
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val buscas = mutableListOf<String>()
        val repo = object : Repositorio by base {
            override suspend fun animesDoGenero(generoId: String) =
                base.animesDoGenero(generoId).also { buscas += generoId }
        }
        val generos = runBlocking { base.generos() }
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(repositorio = repo, abaAtiva = Aba.Generos, aoEscolherAba = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("g:${generos[0].id}").assertIsFocused()
        regra.onNodeWithTag("gp:${runBlocking { base.animesDoGenero(generos[0].id) }.first().id}").assertExists()
        capturar("generos_direto")
        tecla(Key.DirectionRight)
        tecla(Key.DirectionLeft)
        // Voltar a um gênero já visto não busca de novo.
        assertEquals(listOf(generos[0].id, generos[1].id), buscas.toList())
        assertTrue(regra.onAllNodesWithTag("grade:carregando").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun menuDeAudioMostraCincoERola() {
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = base.anime(animeId).copy(audios = (1..8).map { "Áudio $it" })
        }
        regra.setContent {
            KrunchyTVTheme { TelaPlayer(repositorio = repo, animeId = "113415", episodioId = "113415-t1e1") }
        }
        regra.waitUntil(10_000) { regra.onAllNodesWithTag("player:aba:Audio").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("player:aba:Audio").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("player:audio:4").assertIsDisplayed()
        regra.onNodeWithTag("player:audio:5").assertIsNotDisplayed()
        regra.onNodeWithTag("player:audio:mais").assertExists()
        tecla(Key.DirectionDown, 7)
        regra.onNodeWithTag("player:audio:7").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun segurarASetaTemVelocidadeLimitada() {
        val limite = LimiteRepeticao(130L)
        val baixo = KeyEvent.KEYCODE_DPAD_DOWN
        assertFalse(limite.descartar(baixo, 0, 1_000))
        // Controle repetindo a cada 50 ms: passa uma repetição a cada 130 ms.
        val passaram = (1..10).count { !limite.descartar(baixo, it, 1_000 + it * 50L) }
        assertEquals(3, passaram)
        // Clique a clique nunca é cortado, nem OK segurado.
        assertFalse(limite.descartar(baixo, 0, 1_501))
        assertFalse(limite.descartar(baixo, 0, 1_502))
        assertFalse(limite.descartar(KeyEvent.KEYCODE_DPAD_CENTER, 3, 1_503))
    }
}
