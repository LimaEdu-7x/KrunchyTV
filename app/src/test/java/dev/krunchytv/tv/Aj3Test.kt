package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Ajustes 3: pílula compacta fora do Início, lista de gêneros, favorito + listas,
 * fundo escurecido ao descer, menu do Continuar sem piscar e rotação do banner.
 * Capturas em build/stills/aj3/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj3Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj3").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun luminanciaMedia(
        x0: Int = 0,
        x1: Int = Int.MAX_VALUE,
        y0: Int = 0,
        y1: Int = Int.MAX_VALUE,
    ): Float {
        val mapa = regra.onRoot().captureToImage().toPixelMap()
        var soma = 0f
        var total = 0
        for (y in y0.coerceAtLeast(0) until mapa.height step 4) {
            if (y > y1) break
            for (x in x0.coerceAtLeast(0) until mapa.width step 4) {
                if (x > x1) break
                val c = mapa[x, y]
                soma += (c.red + c.green + c.blue) / 3f
                total++
            }
        }
        return if (total == 0) 0f else soma / total
    }

    // (8) Fora do Início a pílula é só seta + ícone do local.
    @Test
    fun pilulaCompactaForaDoInicio() {
        val repo = repoFalso()
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertExists()
        assertTrue(
            "a pílula compacta não mostra o perfil",
            regra.onAllNodesWithTag("menu:pilula:perfil").fetchSemanticsNodes().isEmpty(),
        )
        capturar("pilula_compacta_anime")
    }

    // (14) Gêneros lista os gêneros primeiro.
    @Test
    fun generosListaOsGeneros() {
        val repo = repoFalso()
        val generos = runBlocking { repo.generos() }
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(
                    repositorio = repo,
                    abaAtiva = Aba.Generos,
                    aoEscolherAba = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        // Ajustes 9: sem grade de gêneros; a fileira e os pôsteres vêm direto.
        regra.onNodeWithTag("gp:${runBlocking { repo.animesDoGenero(generos.first().id) }.first().id}").assertExists()
        regra.onNodeWithTag("g:${generos.first().id}").assertIsFocused()
        capturar("generos_lista")
    }

    // (12) Um só botão de lista na página do anime (o "+"), no lugar do coração + "+" antigos.
    @Test
    fun umSoBotaoDeListaNaPaginaDoAnime() {
        val repo = repoFalso()
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:adicionarLista").assertExists()
        assertTrue("o coração antigo saiu", regra.onAllNodesWithTag("botao:minhaLista").fetchSemanticsNodes().isEmpty())
        val principal = regra.onNodeWithTag("botao:principal").fetchSemanticsNode().boundsInRoot
        val listas = regra.onNodeWithTag("botao:adicionarLista").fetchSemanticsNode().boundsInRoot
        assertTrue("o botão de lista na mesma linha do Assistir", abs(principal.top - listas.top) < 4f)
        assertTrue("o botão de lista à direita do Assistir", principal.left < listas.left)
        capturar("anime_botao_lista")
    }

    // (13) Descer para os episódios escurece o fundo.
    @Test
    fun fundoEscureceAoDescerParaEpisodios() {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:principal").requestFocus()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        // Região do fundo sem conteúdo (canto superior direito).
        val antes = luminanciaMedia(x0 = 1500, x1 = 1900, y0 = 120, y1 = 320)

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(900L)
        regra.waitForIdle()
        val depois = luminanciaMedia(x0 = 1500, x1 = 1900, y0 = 120, y1 = 320)
        assertTrue("fundo deve escurecer ao descer (antes=$antes depois=$depois)", depois < antes)
        capturar("anime_fundo_escurecido")
    }

    // (7) Segurar OK no Continuar abre o menu sem levar o foco à pílula.
    @Test
    fun menuDoContinuarNaoLevaFocoAPilula() {
        val repo = repoFalso()
        val itens = runBlocking { repo.continuar() }.toList()
        val id = itens.first().anime.id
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
            regra.onAllNodesWithTag("c:$id").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(700L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsNotFocused()
        capturar("continuar_menu_sem_foco_na_pilula")
    }

    // (9) O banner do Início troca sozinho depois do intervalo de 8 s (foco fora dos botões do destaque).
    @Test
    fun bannerDoInicioTrocaSozinho() {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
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
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        // O 1º destaque está ativo: seu ponto vira "progresso".
        regra.onNodeWithTag("destaque:progresso").assertExists()
        regra.onNodeWithTag("destaque:ponto:0").assertDoesNotExist()
        capturar("inicio_banner_1")

        // Com o foco nos botões do destaque ele não gira; o foco na pílula do menu deixa girar.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(8_500L)
        regra.waitForIdle()
        // Depois do intervalo, o 1º ponto volta a ser ponto e o 2º é o progresso.
        regra.onNodeWithTag("destaque:ponto:0").assertExists()
        capturar("inicio_banner_2")
    }
}
