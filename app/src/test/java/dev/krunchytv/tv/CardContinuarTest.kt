package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.avisoDeErro
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.Textos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Card novo do "Continuar assistindo": barra larga na base, T/E com título do episódio, tempo restante,
 * menu (segurar OK ou tecla Menu) com "Marcar como assistido" e "Ir para o anime".
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CardContinuarTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val abriuPlayer = mutableListOf<Pair<String, String>>()
    private val abriuAnime = mutableListOf<String>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun comporInicio(repo: Repositorio): List<Continuar> {
        val itens = runBlocking { repo.continuar() }.toList()
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = { abriuAnime += it },
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { anime, ep -> abriuPlayer += anime to ep },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        return itens
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/continuar").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun abrirMenuSegurandoOk() {
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(700L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()
    }

    @Test
    fun card_mostraBarraLargaTituloDoEpisodioETempoRestante() {
        val itens = comporInicio(repoFalso())
        val primeiro = itens.first()
        regra.onNodeWithTag("c:${primeiro.anime.id}").requestFocus()
        regra.waitForIdle()

        regra.onNodeWithTag("c:barra:${primeiro.anime.id}").assertExists()
        val ep = primeiro.episodio
        regra.onNodeWithText("T${ep.temporada} E${ep.numero} · ${ep.titulo}").assertExists()
        assertTrue(regra.onAllNodesWithText(primeiro.anime.titulo).fetchSemanticsNodes().isNotEmpty())
        val faltam = kotlin.math.ceil((ep.duracaoSeg - ep.progressoSeg).coerceAtLeast(0) / 60.0).toInt()
        regra.onNodeWithText("$faltam min restantes").assertExists()
        capturar("card_focado")
    }

    @Test
    fun okCurtoContinuaTocandoOEpisodio() {
        val itens = comporInicio(repoFalso())
        val primeiro = itens.first()
        regra.onNodeWithTag("c:${primeiro.anime.id}").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        assertEquals(listOf(primeiro.anime.id to primeiro.episodio.id), abriuPlayer)
        assertEquals(0, regra.onAllNodesWithTag("c:menu:${primeiro.anime.id}").fetchSemanticsNodes().size)
    }

    @Test
    fun segurarOkAbreMenuComFocoEmMarcarEDownUpAndamEntreItens() {
        val itens = comporInicio(repoFalso())
        val primeiro = itens.first()
        val id = primeiro.anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()

        abrirMenuSegurandoOk()

        regra.onNodeWithTag("c:menu:$id").assertExists()
        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
        assertTrue("segurar OK não pode tocar o episódio", abriuPlayer.isEmpty())
        capturar("menu_aberto")

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:anime:$id").assertIsFocused()

        // Esquerda e Direita ficam no menu: não trocam de card.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:anime:$id").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
    }

    @Test
    fun teclaMenuAbreMenuEBackFechaEDevolveFocoAoCard() {
        val itens = comporInicio(repoFalso())
        val id = itens.first().anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { pressKey(Key.Menu) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()

        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()

        assertEquals(0, regra.onAllNodesWithTag("c:menu:$id").fetchSemanticsNodes().size)
        regra.onNodeWithTag("c:$id").assertIsFocused()
    }

    @Test
    fun irParaOAnimeAbreAPaginaDoAnime() {
        val itens = comporInicio(repoFalso())
        val id = itens.first().anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.Menu) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:anime:$id").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        assertEquals(listOf(id), abriuAnime)
        assertTrue(abriuPlayer.isEmpty())
    }

    @Test
    fun marcarComoAssistidoChamaORepositorioEOCardSaiSemPerderOFoco() {
        val repo = repoFalso()
        val itens = comporInicio(repo)
        val primeiro = itens.first()
        val segundo = itens[1]
        regra.onNodeWithTag("c:${primeiro.anime.id}").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.Menu) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:menu:marcar:${primeiro.anime.id}").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("c:${primeiro.anime.id}").fetchSemanticsNodes().isEmpty()
        }
        regra.waitForIdle()

        val restantes = runBlocking { repo.continuar() }
        assertTrue(restantes.none { it.episodio.id == primeiro.episodio.id })
        assertEquals(0, regra.onAllNodesWithTag("c:menu:${primeiro.anime.id}").fetchSemanticsNodes().size)
        // O foco não se perde: vai para o card que ocupou o lugar.
        regra.onNodeWithTag("c:${segundo.anime.id}").assertIsFocused()
    }

    @Test
    fun erroAoMarcarViraAvisoLegivelEOCardContinua() {
        val base = repoFalso()
        val erro = ErroDados(CodigoErro.SEM_CONEXAO)
        val repo = object : Repositorio by base {
            override suspend fun marcarAssistido(episodioId: String) {
                throw erro
            }
        }
        val itens = comporInicio(repo)
        val primeiro = itens.first()
        regra.onNodeWithTag("c:${primeiro.anime.id}").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.Menu) }
        regra.waitForIdle()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithText(avisoDeErro(erro)).assertExists()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertExists()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()
        assertEquals(0, regra.onAllNodesWithTag("c:menu:${primeiro.anime.id}").fetchSemanticsNodes().size)
        regra.onNodeWithTag("c:${itens[1].anime.id}").assertIsNotFocused()
    }

    @Test
    fun textoDoCartaoTemTamanho28PorCentoMenorSemMudarTextosApoio() {
        assertEquals(14f, Textos.apoio.fontSize.value, 0.01f)
        val itens = comporInicio(repoFalso())
        val primeiro = itens.first()
        val ep = primeiro.episodio
        val faltam = kotlin.math.ceil((ep.duracaoSeg - ep.progressoSeg).coerceAtLeast(0) / 60.0).toInt()
        val dentroDoCartao = hasAnyAncestor(hasTestTag("c:${primeiro.anime.id}"))

        fun tamanhoSp(texto: String): Float {
            val resultados = mutableListOf<TextLayoutResult>()
            regra.onNode(hasText(texto) and dentroDoCartao, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!(resultados)
            return resultados.first().layoutInput.style.fontSize.value
        }

        assertEquals(10.08f, tamanhoSp(primeiro.anime.titulo), 0.02f)
        assertEquals(10.08f, tamanhoSp("T${ep.temporada} E${ep.numero} · ${ep.titulo}"), 0.02f)
        assertEquals(10.08f, tamanhoSp("$faltam min restantes"), 0.02f)
    }
}
