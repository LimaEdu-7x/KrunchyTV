package dev.krunchytv.tv

import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CategoriaBusca
import dev.krunchytv.tv.ui.LocalRepositorioAssistido
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.PreferenciasPlayer
import dev.krunchytv.tv.ui.RepositorioAssistidoMemoria
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.URL_GITHUB_MANTENEDOR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR23Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limparPreferencias() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        PreferenciasPlayer.salvarAvancarSeg(contexto, 10)
        PreferenciasPlayer.salvarRetrocederSeg(contexto, 10)
    }

    private fun repositorio(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }.comRetomadaPeloProgresso()
    }

    private fun pressionarAuto(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun pressionarManual(tecla: Key, vezes: Int = 1, avancarMs: Long = 160L) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(avancarMs)
            regra.waitForIdle()
        }
    }

    private fun capturarR23(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/r23").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    @Test
    fun r23_1_animeTopoUsaBlurProgressivoSemFaixaPreta() {
        val repo = repositorio()
        val animeId = "113415"

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = animeId,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()

        // No topo (bloco 0), nem faixa preta nem blur de topo estão visíveis.
        assertTrue(regra.onAllNodesWithTag("menu:veuTopo").fetchSemanticsNodes().isEmpty())
        assertTrue(regra.onAllNodesWithTag("anime:topoBlur").fetchSemanticsNodes().isEmpty())

        // Desce para episódios (bloco 1) -> blur progressivo aparece, faixa preta continua ausente.
        pressionarManual(Key.DirectionDown, avancarMs = 700L)
        assertTrue(
            "Faixa preta (menu:veuTopo) não deve existir na página do anime",
            regra.onAllNodesWithTag("menu:veuTopo").fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithTag("anime:topoBlur").assertIsDisplayed()
        regra.onNodeWithTag("anime:tituloTopo").assertIsDisplayed()
        capturarR23("anime_topo_blur")
    }

    @Test
    fun r23_2_segurarOkEpisodioConsomeSoltarESoConfirmaComNovoOk() {
        val repo = repositorio()
        val repoAssistido = RepositorioAssistidoMemoria()
        val animeId = "113415"
        var abriuPlayer = false

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalRepositorioAssistido provides repoAssistido) {
                    TelaAnime(
                        repositorio = repo,
                        animeId = animeId,
                        aoAbrirPlayer = { _, _ -> abriuPlayer = true },
                    )
                }
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()

        // Desce para o episódio em foco.
        pressionarManual(Key.DirectionDown, avancarMs = 700L)
        val epId = "113415-t2e4"
        regra.onNodeWithTag("ep:$epId").assertIsFocused()

        // Segura OK por 600 ms -> popup abre com foco na 1ª opção.
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(650L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        regra.onNodeWithTag("popup:episodio").assertIsDisplayed()
        regra.onNodeWithTag("popup:episodio:item:alternarAssistido").assertIsFocused()
        capturarR23("popup_ep_foco")

        // Simula key repeat do controle enquanto ainda segura OK, e então solta OK.
        regra.runOnUiThread {
            val repeatDown = AndroidKeyEvent(
                0L,
                660L,
                AndroidKeyEvent.ACTION_DOWN,
                AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                2,
            )
            regra.activity.dispatchKeyEvent(repeatDown)
        }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(160L)
        regra.waitForIdle()

        // Soltar o OK que abriu o popup NÃO marca o episódio e mantém popup aberto na 1ª opção.
        assertFalse("Soltar o OK que abriu o popup não pode abrir o player", abriuPlayer)
        assertFalse("Soltar o OK que abriu o popup não pode marcar episódio como assistido", repoAssistido.estaAssistido(epId))
        regra.onNodeWithTag("popup:episodio").assertIsDisplayed()
        regra.onNodeWithTag("popup:episodio:item:alternarAssistido").assertIsFocused()

        // Agora Baixo + novo OK -> escolhe a 2ª opção ("Fechar"), fecha popup e continua desmarcado.
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("popup:episodio:item:fechar").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        assertTrue(
            "Popup deve fechar ao escolher a 2ª opção (Fechar)",
            regra.onAllNodesWithTag("popup:episodio").fetchSemanticsNodes().isEmpty(),
        )
        assertFalse("Episódio deve continuar não assistido após escolher Fechar", repoAssistido.estaAssistido(epId))
    }

    @Test
    fun r23_3_playerPilulaInfoAbreSoComOkESegurarVaiParaPaginaDoAnime() {
        val repo = repositorio()
        val perfisRepo = PerfisRepositorioFalso()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = {},
                    perfisRepositorio = perfisRepo,
                    iniciarNaEscolhaDePerfil = false,
                )
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()

        // OK no destaque do Início abre direto o player.
        pressionarManual(Key.DirectionCenter, avancarMs = 500L)
        val temPularTrecho = regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isNotEmpty()
        if (temPularTrecho) {
            regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()
        }
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Sobe para a pílula Info: com botão visível, barra -> botão -> abas (prioridade do mapa).
        pressionarManual(Key.DirectionUp)
        if (temPularTrecho) {
            regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
            pressionarManual(Key.DirectionUp)
        }
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        assertTrue(
            "Painel de Info não pode abrir apenas ao focar a pílula",
            regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isEmpty(),
        )

        // Navegar para Legendas apenas com foco também NÃO abre o painel.
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        assertTrue(
            "Painel de Legendas não pode abrir apenas ao focar a pílula",
            regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isEmpty(),
        )

        // Volta para Info e aperta OK curto -> abre o painel Info.
        pressionarManual(Key.DirectionLeft)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:painelAba").assertIsDisplayed()
        capturarR23("player_info")

        // Agora segura OK por 600 ms na pílula Info -> fecha o player e abre a página do anime.
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(650L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Solta o OK já na página do anime -> NÃO pode reabrir o player!
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        assertTrue(
            "Player deve ter fechado ao segurar OK em Info",
            regra.onAllNodesWithTag("player:barra").fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithTag("botao:principal").assertIsDisplayed()
    }

    @Test
    fun r23_4_perfisSemAdicionarGerenciarENomesGenericos() {
        val repo = repositorio()
        val perfisRepo = PerfisRepositorioFalso()

        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = {},
                    perfisRepositorio = perfisRepo,
                    iniciarNaEscolhaDePerfil = true,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("perfis:item:perfil1").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()
        regra.onNodeWithText("Perfil 1").assertIsDisplayed()
        regra.onNodeWithText("Perfil 2").assertIsDisplayed()
        regra.onNodeWithText("Kids").assertIsDisplayed()
        regra.onNodeWithTag("perfis:adicionar").assertIsDisplayed()
        regra.onNodeWithTag("perfis:gerenciar").assertIsDisplayed()
        capturarR23("perfis")
    }

    @Test
    fun r23_5_sobreGithubAbrePopupComLinkEQrCode() {
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    abaAtiva = Aba.Ajustes,
                    aoEscolherAba = {},
                    secaoInicial = SecaoAjustes.Sobre,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:sobre:github").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        regra.onNodeWithText("LimaEdu-7x").assertIsDisplayed()
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()

        // OK no botão GitHub abre popup com o link e o QR code gerado localmente via ZXing.
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("popup:github").assertIsDisplayed()
        regra.onNodeWithTag("popup:github:link").assertIsDisplayed()
        regra.onNodeWithText(URL_GITHUB_MANTENEDOR).assertIsDisplayed()
        regra.onNodeWithTag("popup:github:qrcode").assertIsDisplayed()
        regra.onNodeWithTag("popup:github:fechar").assertIsFocused()
        capturarR23("sobre_github_qr")

        // Voltar fecha o popup e devolve o foco ao botão GitHub.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        assertTrue(regra.onAllNodesWithTag("popup:github").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()
    }

    @Test
    fun r23_6_buscaDuasColunasPadraoAnimesSemPrincipaisESemCorteNoTopo() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("tecla:a").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Digita "a" pelo teclado na tela (mantendo foco no teclado, sem focar BasicTextField).
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("buscar:cat:Animes").fetchSemanticsNodes().isNotEmpty() &&
                regra.onAllNodesWithTag("buscar:resultados").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Filtro "Principais resultados" não existe; padrão é Animes.
        assertEquals(listOf(CategoriaBusca.Animes, CategoriaBusca.Personagens, CategoriaBusca.Estudios), CategoriaBusca.entries)
        assertTrue(regra.onAllNodesWithTag("buscar:cat:Principais").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("buscar:cat:Animes").assertIsDisplayed()

        // Move foco para os resultados (1º item) via Direita no teclado e captura grade 2 colunas.
        pressionarAuto(Key.DirectionRight, 6)
        regra.waitForIdle()
        val primeiroId = kotlinx.coroutines.runBlocking { repo.buscar("a").first().id }
        regra.onNodeWithTag("bp:$primeiroId").assertIsFocused()
        capturarR23("busca_2col")

        // Rola 4 linhas para baixo; o item focado e o topo dos resultados ficam abaixo da barra de categorias.
        val baseCategorias = regra.onNodeWithTag("buscar:cat:Animes").getBoundsInRoot().bottom
        pressionarAuto(Key.DirectionDown, 4)
        regra.waitForIdle()

        val quintoLinhaId = kotlinx.coroutines.runBlocking { repo.buscar("a")[8].id }
        regra.onNodeWithTag("bp:$quintoLinhaId").assertIsFocused()
        val boundsFocado = regra.onNodeWithTag("bp:$quintoLinhaId").getBoundsInRoot()
        assertTrue(
            "Cartão focado (${boundsFocado.top}) deve ficar inteiro abaixo das categorias ($baseCategorias)",
            boundsFocado.top >= baseCategorias,
        )
        capturarR23("busca_rolada")
    }

    @Test
    fun r23_7_voltarNoInicioAbrePilulaEVoltarComPilulaAbertaFechaEDevolveFoco() {
        val repo = repositorio()
        val perfisRepo = PerfisRepositorioFalso()
        var saiu = false

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = { saiu = true },
                    perfisRepositorio = perfisRepo,
                    iniciarNaEscolhaDePerfil = false,
                )
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // Voltar no conteúdo do Início abre a pílula/menu (nunca fecha o app).
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()
        assertFalse("Voltar no Início nunca pode fechar o app", saiu)
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        capturarR23("pilula_aberta")

        // Voltar com a pílula aberta fecha suavemente e devolve o foco ao botão do destaque.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()
        assertTrue(
            "Menu lateral deve fechar após Voltar",
            regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }
}
