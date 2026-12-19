package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PerfisRepositorio
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.PreferenciasPlayer
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TamanhoLegenda
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaPlayer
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
class CookR22Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limparPreferencias() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        PreferenciasPlayer.salvarAvancarSeg(contexto, 10)
        PreferenciasPlayer.salvarRetrocederSeg(contexto, 10)
    }

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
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

    private fun capturarR22(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/r22").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    @Test
    fun r22_a_escolherPerfilInicialFocoVoltarAdicionarEEscolherAtualizaPilula() {
        val repo = repositorio()
        val perfisRepo = PerfisRepositorioFalso()
        var saiuDoApp = false

        // Limite de 5 perfis respeitado pelo repositório.
        val muitosPerfis = (1..8).map { PerfilUsuario(id = "p$it", nome = "Perfil $it") }
        assertEquals(PerfisRepositorio.MAX_PERFIS, PerfisRepositorioFalso(muitosPerfis).listar().size)

        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = { saiuDoApp = true },
                    perfisRepositorio = perfisRepo,
                    iniciarNaEscolhaDePerfil = true,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("perfis:item:perfil1").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Foco inicial no perfil atual (Perfil 1), título, Adicionar perfil e Gerenciar perfis visíveis (E5c).
        regra.onNodeWithTag("perfis:titulo").assertIsDisplayed()
        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()
        regra.onNodeWithTag("perfis:adicionar").assertIsDisplayed()
        regra.onNodeWithTag("perfis:gerenciar").assertIsDisplayed()

        // Voltar na tela inicial de perfis fica parada (nunca fecha o app).
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        assertFalse("Voltar na tela inicial de perfil não pode fechar o app", saiuDoApp)
        regra.onNodeWithTag("perfis:tela").assertIsDisplayed()

        // Navega para "Perfil 2" e escolhe -> vai ao Início e o nome "Perfil 2" aparece na pílula.
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        assertEquals("perfil2", perfisRepo.atual().id)
        regra.onNodeWithTag("menu:pilula:perfil", useUnmergedTree = true).assertIsDisplayed()
        regra.onNodeWithText("Perfil 2", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun r22_a_abrirPerfilPeloMenuEVoltarDevolveParaOndeEstava() {
        val repo = repositorio()
        val perfisRepo = PerfisRepositorioFalso()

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
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Abre menu lateral -> sobe até Buscar -> sobe até menu:perfil -> OK abre tela de perfis.
        pressionarAuto(Key.DirectionLeft)
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        pressionarAuto(Key.DirectionUp, 2)
        regra.onNodeWithTag("menu:perfil").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("perfis:tela").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Como veio da pílula/menu, Voltar devolve para o Início.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("perfis:tela").assertDoesNotExist()
    }

    @Test
    fun r22_b_ajustesListaSubtelasFocoVoltarEReescolherAba() {
        var sinalTopo by mutableIntStateOf(0)

        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    sinalVoltarAoTopo = sinalTopo,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:secao:PerfilEConta").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Captura lista principal de Ajustes.
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
        capturarR22("ajustes_lista")

        // 1. Perfil e conta: entra com OK -> abre popup Sair -> Voltar devolve foco ao botão Sair -> Esquerda volta à lista no mesmo item.
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:perfil:atual").assertIsFocused()
        pressionarAuto(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:perfil:sair").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:popup:sair").assertIsDisplayed()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitUntil(2_000) {
            regra.onAllNodesWithTag("ajustes:popup:sair").fetchSemanticsNodes().isEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:popup:sair").assertDoesNotExist()
        regra.onNodeWithTag("ajustes:perfil:sair").assertIsFocused()

        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        // 2. Desce para Reprodução -> entra com OK -> altera valores -> captura -> volta com Voltar ao mesmo item.
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // Automática -> 1080p
        pressionarAuto(Key.DirectionDown) // Avançar
        pressionarAuto(Key.DirectionCenter) // 10 s -> 30 s
        pressionarAuto(Key.DirectionDown) // Retroceder
        pressionarAuto(Key.DirectionCenter) // 10 s -> 30 s
        pressionarAuto(Key.DirectionDown) // Próximo auto
        pressionarAuto(Key.DirectionDown) // Pular abertura auto
        pressionarAuto(Key.DirectionCenter) // liga
        capturarR22("ajustes_reproducao")

        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()

        // 3. Desce para Áudio e legendas -> entra -> altera tamanho para Grande -> captura -> volta.
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        pressionarAuto(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:tamanho").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // Médio -> Grande
        regra.onNodeWithTag("ajustes:legenda:previa").assertExists()
        capturarR22("ajustes_legendas")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()

        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()

        // 4. Vai até Sobre -> entra -> valida conteúdo e captura.
        pressionarAuto(Key.DirectionDown, 3)
        regra.onNodeWithTag("ajustes:secao:Sobre").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()
        regra.onNodeWithText("LimaEdu-7x").assertIsDisplayed()
        regra.onNodeWithTag("ajustes:sobre:aviso").assertTextContains("Projeto independente", substring = true)
        regra.onNodeWithTag("ajustes:sobre:licencas").assertIsDisplayed()
        capturarR22("ajustes_sobre")

        // Reescolher a aba Ajustes (sinalVoltarAoTopo) volta ao topo da lista principal!
        regra.runOnUiThread { sinalTopo++ }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
    }

    @Test
    fun r22_b_preferenciasPersistemEPlayerLeMesmoPulo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = repositorio()

        // Altera preferências em PreferenciasApp e verifica persistência.
        PreferenciasApp.salvarQualidadePadrao(contexto, "720p")
        PreferenciasApp.salvarAvancarSeg(contexto, 30)
        PreferenciasApp.salvarRetrocederSeg(contexto, 30)
        PreferenciasApp.salvarReproduzirProximoAuto(contexto, false)
        PreferenciasApp.salvarPularAberturaAuto(contexto, true)
        assertEquals("Seguir o perfil", PreferenciasApp.lerIdiomaAudio(contexto))
        assertEquals(null, PreferenciasApp.localeAudioSalvo(contexto))
        assertEquals("Seguir o perfil", PreferenciasApp.idiomasAudioDisponiveis.first())
        PreferenciasApp.salvarIdiomaAudio(contexto, "Seguir o perfil")
        assertEquals(null, PreferenciasApp.localeAudioSalvo(contexto))
        PreferenciasApp.salvarIdiomaAudio(contexto, "Japonês")
        assertEquals("ja-JP", PreferenciasApp.localeAudioSalvo(contexto))
        PreferenciasApp.salvarIdiomaAudio(contexto, "Português (Brasil)")
        PreferenciasApp.salvarIdiomaLegenda(contexto, "Inglês")
        PreferenciasApp.salvarTamanhoLegenda(contexto, TamanhoLegenda.Grande)
        PreferenciasApp.salvarReduzirMovimento(contexto, true)

        assertEquals("720p", PreferenciasApp.lerQualidadePadrao(contexto))
        assertEquals(30, PreferenciasApp.lerAvancarSeg(contexto))
        assertEquals(30, PreferenciasPlayer.lerAvancarSeg(contexto))
        assertEquals(30, PreferenciasApp.lerRetrocederSeg(contexto))
        assertEquals(30, PreferenciasPlayer.lerRetrocederSeg(contexto))
        assertFalse(PreferenciasApp.lerReproduzirProximoAuto(contexto))
        assertTrue(PreferenciasApp.lerPularAberturaAuto(contexto))
        assertEquals("Português (Brasil)", PreferenciasApp.lerIdiomaAudio(contexto))
        assertEquals("Inglês", PreferenciasApp.lerIdiomaLegenda(contexto))
        assertEquals(TamanhoLegenda.Grande, PreferenciasApp.lerTamanhoLegenda(contexto))
        assertTrue(PreferenciasApp.lerReduzirMovimento(contexto))

        // Desliga pularAberturaAuto antes de testar o pulo manual de 30 s no player (para não pular abertura em 120 s).
        PreferenciasApp.salvarPularAberturaAuto(contexto, false)

        // Abre o Player e confirma que Direita na barra pula exatamente os 30 s salvos em Ajustes!
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 300,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        // Pausa para congelar o relógio em 5:00.
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")

        // Direita pula 30 s -> 5:30!
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:30")

        // Esquerda retrocede 30 s -> volta a 5:00!
        pressionarManual(Key.DirectionLeft)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("5:00")
    }
}
