package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * F4: Crunchylists na Minha área, adicionar à lista na página do anime e limpar histórico.
 * As capturas vão para build/stills/f4/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class F4Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    /** Uma única Crunchylist conhecida ("minha-lista"), que reflete adicionar/remover/apagar. */
    private fun repoComListaUnica(): Pair<Repositorio, List<Anime>> {
        val base = repoFalso()
        val catalogo = runBlocking { base.fileirasInicio() }.first().animes.take(2)
        val repo = object : Repositorio by base {
            var animes: List<Anime> = catalogo
            var apagada = false
            override suspend fun crunchylistas(): List<Fileira> =
                if (apagada) emptyList() else listOf(Fileira("minha-lista", "Favoritos", animes))

            override suspend fun adicionarNaLista(listaId: String, animeId: String) {
                val anime = catalogo.firstOrNull { it.id == animeId } ?: return
                if (animes.none { it.id == animeId }) animes = animes + anime
            }

            override suspend fun removerDaLista(listaId: String, animeId: String) {
                animes = animes.filterNot { it.id == animeId }
            }

            override suspend fun apagarLista(listaId: String) {
                apagada = true
            }
        }
        return repo to catalogo
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/f4").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun comporInicio(repo: Repositorio): List<Continuar> {
        val itens = runBlocking { repo.continuar() }.toList()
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
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        return itens
    }

    private fun comporMinhaArea(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun clicar(tag: String) {
        regra.onNodeWithTag(tag).requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag(tag).performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    @Test
    fun menuDoContinuarFicaOpacoPorCimaDoCard() {
        val itens = comporInicio(repoFalso())
        val id = itens.first().anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(700L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("c:menu:$id").assertExists()
        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
        capturar("menu_continuar_opaco")
    }

    @Test
    fun minhaAreaAbrePainelDeListasNoPrimeiroBotao() {
        comporMinhaArea(repoFalso())
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)

        clicar("acao:minhaArea:acoes:listas")
        regra.onNodeWithTag("listas:painel").assertExists()
        regra.onNodeWithTag("listas:criar").assertIsFocused()
        capturar("minha_area_listas")
    }

    @Test
    fun criarListaPeloPainel() {
        comporMinhaArea(repoFalso())
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)
        clicar("acao:minhaArea:acoes:listas")
        clicar("listas:criar")

        regra.onNodeWithTag("listas:texto").requestFocus()
        regra.onNodeWithTag("listas:texto").performTextInput("Nova")
        regra.waitForIdle()
        clicar("listas:salvar")
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("listas:painel").fetchSemanticsNodes().isNotEmpty() &&
                regra.onAllNodesWithTag("listas:criar").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithText("Nova (0)").assertExists()
    }

    @Test
    fun apagarListaPedeConfirmacaoComFocoNoCancelar() {
        comporMinhaArea(repoComListaUnica().first)
        regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 30)
        clicar("acao:minhaArea:acoes:listas")
        clicar("listas:abrir:minha-lista")
        clicar("listas:apagarLista")

        regra.onNodeWithTag("listas:apagar:nao").assertIsFocused()
        capturar("confirmar_apagar_lista")
        clicar("listas:apagar:sim")
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("listas:abrir:minha-lista").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun limparHistoricoPedeConfirmacaoComFocoNoCancelar() {
        val repo = repoFalso()
        comporMinhaArea(repo)
        regra.descerAteFocar("acao:minhaArea:acoes:limparHistorico", maxPassos = 30)
        clicar("acao:minhaArea:acoes:limparHistorico")
        regra.onNodeWithTag("historico:confirmar").assertExists()
        regra.onNodeWithTag("historico:cancelar").assertIsFocused()
        capturar("confirmar_limpar_historico")

        clicar("historico:limpar")
        regra.waitUntil(timeoutMillis = 5_000) {
            runBlocking { repo.historico(1) }.isEmpty()
        }
    }

    @Test
    fun animeAdicionaERemoveDaLista() {
        val (repo, animes) = repoComListaUnica()
        val animeId = animes.first().id
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = animeId,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:adicionarLista").fetchSemanticsNodes().isNotEmpty()
        }
        clicar("botao:adicionarLista")
        regra.onNodeWithTag("listas:painel").assertExists()
        capturar("anime_adicionar_a_lista")

        // O anime da própria página já está na lista: o botão mostra o check.
        regra.onNodeWithText("Favoritos (2)  ✓").assertExists()
        regra.onNodeWithTag("listas:alternar:minha-lista").requestFocus()
        regra.onNodeWithTag("listas:alternar:minha-lista")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithText("Favoritos (1)").assertExists()

        regra.onNodeWithTag("listas:alternar:minha-lista")
            .performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithText("Favoritos (2)  ✓").assertExists()
    }
}
