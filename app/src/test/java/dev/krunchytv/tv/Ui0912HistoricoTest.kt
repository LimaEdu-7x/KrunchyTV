package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ItemHistoricoEpisodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaHistorico
import dev.krunchytv.tv.ui.TelaMinhaArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912HistoricoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(260L)
            regra.waitForIdle()
        }
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
    }

    @Test
    fun tituloHistoricoSoFocaVindoDeBaixoEAbreEFechaDevolvendoFoco() {
        val base = repositorio()
        val catalogo = kotlinx.coroutines.runBlocking { base.animesDoGenero("action") }.ifEmpty {
            kotlinx.coroutines.runBlocking { base.minhaLista() }
        }
        val a1 = catalogo.first()
        val listaHist = (1..6).map { idx ->
            a1.copy(id = "h-$idx", titulo = "Hist $idx")
        }
        val a4 = listaHist[3]
        val ep = Episodio("ep-hist-1", a4.id, 1, 3, "O Início", 1440, "", 600, vistoEm = "2026-12-18")
        val repo = object : Repositorio by base {
            override suspend fun continuar() = emptyList<dev.krunchytv.tv.dados.Continuar>()
            override suspend fun minhaLista() = listOf(a1)
            override suspend fun historico(pagina: Int) = if (pagina == 1) listaHist else emptyList()
            override suspend fun crunchylistas() = emptyList<dev.krunchytv.tv.dados.Fileira>()
            override suspend fun historicoEpisodios(pagina: Int) = if (pagina == 1) {
                listOf(ItemHistoricoEpisodio(a4, ep, ep.vistoEm))
            } else emptyList()
        }

        regra.mainClock.autoAdvance = false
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
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Foco nasce em Minha lista; desce para Histórico e vai até o 4º cartão (h-4).
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("a:historico:h-1").assertIsFocused()
        pressionar(Key.DirectionRight, vezes = 3)
        regra.onNodeWithTag("a:historico:h-4").assertIsFocused()

        // Apertar Cima a partir da fileira do Histórico foca o título "Histórico".
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("titulo:historico").assertIsFocused()

        // OK no título abre a tela de Histórico por episódio.
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:tela").assertIsDisplayed()
        regra.onNodeWithText("${a4.titulo} · T1 E3").assertExists()
        regra.onNodeWithText("O Início").assertExists()
        regra.onNodeWithText("18/12/2026").assertExists()

        // Voltar fecha com saída animada e devolve foco ao título "Histórico", sem rolar a fileira de volta ao item 1.
        voltar()
        regra.onNodeWithTag("historico:tela").assertDoesNotExist()
        regra.onNodeWithTag("titulo:historico").assertIsFocused()

        // Baixo volta ao mesmo cartão h-4 (Achado 6), e Cima -> Cima sobe para Minha lista.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("a:historico:h-4").assertIsFocused()
        pressionar(Key.DirectionUp, vezes = 2)
        regra.onNodeWithTag("a:minha_lista:${a1.id}").assertIsFocused()
    }

    @Test
    fun telaHistoricoPaginacaoOkAbrePlayerESegurarOkMarcaAssistido() {
        val base = repositorio()
        val a1 = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val pag1 = (1..6).map { i ->
            ItemHistoricoEpisodio(
                anime = a1,
                episodio = Episodio("ep-$i", a1.id, 1, i, "Episódio $i", 1440, "", 720),
                vistoEm = "2026-12-${(19 - i).toString().padStart(2, '0')}T10:00:00Z",
            )
        }
        val pag2 = listOf(
            ItemHistoricoEpisodio(
                anime = a1,
                episodio = Episodio("ep-7", a1.id, 1, 7, "Episódio 7", 1440, "", 300),
                vistoEm = "2026-12-10",
            ),
        )
        var abriuPlayer: Pair<String, String>? = null
        var abriuAnime: String? = null
        var marcouAssistido: String? = null
        val travaRede = kotlinx.coroutines.CompletableDeferred<Unit>()
        val repo = object : Repositorio by base {
            override suspend fun historicoEpisodios(pagina: Int) = when (pagina) {
                1 -> pag1
                2 -> pag2
                else -> emptyList()
            }
            override suspend fun marcarAssistido(episodioId: String) {
                marcouAssistido = episodioId
                travaRede.await()
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaHistorico(
                    repositorio = repo,
                    aoFechar = {},
                    aoAbrirPlayer = { a, e -> abriuPlayer = a to e },
                    aoAbrirAnime = { abriuAnime = it },
                )
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:item:0").assertIsFocused()
        regra.onNodeWithTag("historico:item:0:progresso").assertExists()

        // Rola até perto do fim para carregar página 2.
        pressionar(Key.DirectionDown, vezes = 3)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithText("7 episódios").assertExists()

        // Segurar OK abre menu de opções; ao escolher "Marcar como assistido", o foco volta JÁ antes da rede terminar (Achado 1).
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(750L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:menu").assertIsDisplayed()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        assertEquals("ep-4", marcouAssistido)
        regra.onNodeWithTag("historico:item:3").assertIsFocused()
        travaRede.complete(Unit)
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()

        // OK curto abre o player no episódio.
        pressionar(Key.DirectionCenter)
        assertEquals(a1.id to "ep-4", abriuPlayer)

        // Segurar OK -> "Ir para a série" abre a página do anime.
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(750L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        assertEquals(a1.id, abriuAnime)
    }

    @Test
    fun telaHistoricoVazioEErroComVoltar() {
        val base = repositorio()
        var falhar = true
        var fechou = false
        val repo = object : Repositorio by base {
            override suspend fun historicoEpisodios(pagina: Int): List<ItemHistoricoEpisodio> {
                if (falhar) throw RuntimeException("Rede indisponível")
                return emptyList()
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaHistorico(
                    repositorio = repo,
                    aoFechar = { fechou = true },
                    aoAbrirPlayer = { _, _ -> },
                    aoAbrirAnime = {},
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar seu histórico.").assertExists()

        // Tentar de novo agora retorna vazio.
        falhar = false
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:vazio").assertIsDisplayed()
        regra.onNodeWithTag("historico:vazio").assertIsFocused()

        voltar()
        assertTrue(fechou)
    }
}
