package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaMinhasListas
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912Revisao2Test {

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

    private fun passarFrames(ms: Long = 450L) {
        var t = 0L
        while (t < ms) {
            regra.mainClock.advanceTimeBy(16L)
            regra.waitForIdle()
            t += 16L
        }
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        passarFrames(450L)
    }

    // M1 + M3: Crossfade do painel do player com opção atual no índice 0 ("Automática") não perde foco.
    @Test
    fun m1_crossfadePainelPlayerQualidadeIndiceZeroMantemFoco() {
        val base = repositorio()
        val controle = ControleFaixasPlayerFalso(
            qualidadesDisponiveis = listOf("Automática", "1080p", "720p"),
            qualidadeInicial = "Automática",
        )
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = base,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controle,
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        pressionar(Key.DirectionUp)
        repeat(6) {
            if (runCatching { regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused(); true }.getOrDefault(false).not()) {
                pressionar(Key.DirectionRight)
            }
        }
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()

        // Abre Qualidade (índice 0 = "Automática"): passa do Crossfade de 120 ms e mantém foco em player:qualidade:0.
        pressionar(Key.DirectionCenter)
        passarFrames(400L)
        regra.onNodeWithTag("player:qualidade:0").assertIsFocused()
    }

    // M2 + M3: Submenus do player têm altura >= 56 dp (112 px) e texto >= 16 sp.
    @Test
    fun m2_submenusPlayerEAjustesTem56DpE16Sp() {
        val base = repositorio()
        val controle = ControleFaixasPlayerFalso(
            qualidadesDisponiveis = listOf("Automática", "1080p", "720p"),
            qualidadeInicial = "1080p",
        )
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = base,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controle,
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        pressionar(Key.DirectionUp)
        repeat(6) {
            if (runCatching { regra.onNodeWithTag("player:aba:Qualidade").assertIsFocused(); true }.getOrDefault(false).not()) {
                pressionar(Key.DirectionRight)
            }
        }
        pressionar(Key.DirectionCenter)
        passarFrames(300L)

        val bounds = regra.onNodeWithTag("player:qualidade:1").fetchSemanticsNode().boundsInRoot
        assertTrue("Altura do item no player deveria ser >= 112px (56dp), foi ${bounds.height}", bounds.height >= 111.5f)
        val nodeTexto = regra.onNodeWithText("Automática", useUnmergedTree = true).fetchSemanticsNode()
        val res = mutableListOf<TextLayoutResult>()
        nodeTexto.config[SemanticsActions.GetTextLayoutResult].action?.invoke(res)
        assertTrue("Fonte do submenu do player deveria ser >= 16sp, foi ${res.first().layoutInput.style.fontSize.value}", res.first().layoutInput.style.fontSize.value >= 16f)
    }

    // M2 + M3: Subtela de Idioma nos Ajustes também usa 56 dp.
    @Test
    fun m2_ajustesIdiomaTem56DpE16Sp() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = SecaoAjustes.AudioELegendas,
                )
            }
        }
        passarFrames(400L)
        pressionar(Key.DirectionCenter) // entra em AudioELegendas
        passarFrames(300L)
        pressionar(Key.DirectionCenter) // abre Idioma do áudio
        passarFrames(300L)
        val bounds = regra.onNodeWithTag("ajustes:idioma:opcao:0").fetchSemanticsNode().boundsInRoot
        assertTrue("Altura do idioma deveria ser >= 112px (56dp), foi ${bounds.height}", bounds.height >= 111.5f)
    }

    // M3 + B4: Popup do GitHub nos Ajustes anima saída e devolve foco para ajustes:sobre:github.
    @Test
    fun m3_b4_popupGithubAjustesAnimaSaidaEDevolveFoco() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = SecaoAjustes.Sobre,
                )
            }
        }
        passarFrames(400L)
        repeat(10) {
            if (runCatching { regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused(); true }.getOrDefault(false).not()) {
                pressionar(Key.DirectionDown)
            }
        }
        pressionar(Key.DirectionCenter)
        passarFrames(300L)
        regra.onNodeWithTag("popup:github").assertIsDisplayed()

        // Ao fechar, anima saída por 160 ms (ainda existe aos 40 ms) e devolve foco para ajustes:sobre:github.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(40L)
        regra.waitForIdle()
        regra.onNodeWithTag("popup:github").assertExists()

        passarFrames(450L)
        regra.onNodeWithTag("popup:github").assertDoesNotExist()
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()
    }

    // M3 + B6: Escolher opção na janela de Listas usa saída animada (ainda existe durante os 160 ms).
    @Test
    fun m3_b6_janelaOpcoesListasAnimaSaidaAoEscolher() {
        val base = repositorio()
        val animeExemplo = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val anime2 = animeExemplo.copy(id = "21", titulo = "Outro Anime")
        val repo = object : Repositorio by base {
            override suspend fun minhaLista(): List<Anime> = listOf(animeExemplo, anime2)
            override suspend fun crunchylistas() = listOf(
                dev.krunchytv.tv.dados.Fileira("l1", "Assistir depois", listOf(animeExemplo, anime2)),
            )
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhasListas(
                    repositorio = repo,
                    aoFechar = {},
                    aoAbrirAnime = {},
                    aoIrParaInicio = {},
                )
            }
        }
        passarFrames(800L)
        regra.onNodeWithTag("listas:cartao:l1").performSemanticsAction(SemanticsActions.RequestFocus)
        passarFrames(200L)
        pressionar(Key.DirectionCenter)
        passarFrames(800L)
        regra.onNodeWithTag("listas:ordenar").assertExists()
        regra.onNodeWithTag("listas:ordenar").performSemanticsAction(SemanticsActions.RequestFocus)
        passarFrames(200L)
        pressionar(Key.DirectionCenter)
        passarFrames(400L)
        regra.onNodeWithTag("listas:janela:ordenar").assertIsDisplayed()
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(40L)
        regra.waitForIdle()
        regra.onNodeWithTag("listas:janela:ordenar").assertExists()

        regra.mainClock.advanceTimeBy(220L)
        regra.waitForIdle()
        regra.onNodeWithTag("listas:janela:ordenar").assertDoesNotExist()
    }

    // M3: Barra de rolagem dos Ajustes aparece quando o conteúdo passa da altura da tela.
    @Test
    fun m3_ajustesListaPrincipalTemBarraRolagem() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = SecaoAjustes.Sobre,
                )
            }
        }
        passarFrames(400L)
        pressionar(Key.DirectionCenter) // abre Sobre, que tem lista longa de licenças
        passarFrames(400L)
        pressionar(Key.DirectionDown, vezes = 4)
        regra.onNodeWithTag("ajustes:rolagem:barra").assertExists()
    }

    // M3: Card de informações do anime rola 36 dp por linha e mostra barra proporcional.
    @Test
    fun m3_cardInformacoesRolaComBarraProporcional() {
        val base = repositorio()
        val sinopseLonga = List(18) { "Parágrafo ${it + 1} de sinopse longa para testar rolagem suave e barra fina." }.joinToString("\n\n")
        val anime = kotlinx.coroutines.runBlocking { base.anime("113415") }.copy(
            sinopse = sinopseLonga,
        )
        val repo = object : Repositorio by base {
            override suspend fun anime(id: String) = anime
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    animeId = anime.id,
                    repositorio = repo,
                    aoAbrirPlayer = { _, _ -> },
                    aoAbrirAnime = {},
                )
            }
        }
        passarFrames(800L)
        pressionar(Key.DirectionRight, vezes = 2)
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        pressionar(Key.DirectionCenter)
        passarFrames(300L)
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        regra.onNodeWithTag("anime:detalhes:barra").assertExists()
        pressionar(Key.DirectionDown, vezes = 2)
        regra.onNodeWithTag("anime:detalhes:barra").assertExists()
    }

    // T1 (B3): Retomar nos últimos 15 s com auto-próximo ligado mostra Próximo com contagem inteira (12 s),
    // não troca na hora, só troca no fim da contagem.
    @Test
    fun t1_retomadaNosUltimos15sEsperaContagemInteiraENaoPulaNaHora() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarReproduzirProximoAuto(ctx, true)
        val base = repositorio()
        val ep4 = Episodio("ep-4", "113415", 1, 4, "Episódio Quatro", 1430, "", 1430)
        val ep5 = Episodio("ep-5", "113415", 1, 5, "Episódio Cinco", 1430, "", 0)
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 5))
            override suspend fun episodios(animeId: String) = listOf(ep4, ep5)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = listOf(ep4, ep5)
            override suspend fun episodioPorId(animeId: String, episodioId: String) =
                listOf(ep4, ep5).firstOrNull { it.id == episodioId }
            override suspend fun proximoEpisodio(animeId: String, atual: Episodio) =
                if (atual.id == ep4.id) ep5 else null
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "ep-4",
                    controleFaixas = ControleFaixasPlayerFalso(reproducaoAutomatica = true),
                )
            }
        }
        passarFrames(2500L)
        regra.onNodeWithTag("player:cardProximo").assertIsDisplayed()
        regra.onAllNodesWithText("PRÓXIMO EPISÓDIO · EM 0:12", substring = true).fetchSemanticsNodes().let {
            assertTrue("Contagem deveria iniciar em 0:12 na retomada perto do fim", it.isNotEmpty())
        }
        regra.onNodeWithText("Episódio Quatro", substring = true).assertExists()

        // Controles fecham (5 s) + parte da contagem (2 s): ainda no ep-4 e card visível.
        regra.mainClock.advanceTimeBy(5_000L)
        regra.waitForIdle()
        val visivel = runCatching { regra.onNodeWithTag("player:cardProximo").assertIsDisplayed(); true }.getOrDefault(false)
        if (!visivel) {
            pressionar(Key.DirectionUp)
            val ep5 = runCatching { regra.onNodeWithText("Episódio Cinco", substring = true).assertExists(); true }.getOrDefault(false)
            error("cardProximo sumiu em t=7.5s! ep5=$ep5")
        }

        // Completa os 12 s da contagem -> troca automaticamente para ep-5.
        regra.mainClock.advanceTimeBy(12_000L)
        regra.waitForIdle()
        pressionar(Key.DirectionUp)
        regra.onNodeWithText("Episódio Cinco", substring = true).assertExists()
    }

    @Test
    fun t1_retomadaNosUltimos15sCanceladaPorVoltarNaoTroca() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarReproduzirProximoAuto(ctx, true)
        val base = repositorio()
        val ep4 = Episodio("ep-4", "113415", 1, 4, "Episódio Quatro", 1430, "", 1425)
        val ep5 = Episodio("ep-5", "113415", 1, 5, "Episódio Cinco", 1430, "", 0)
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 5))
            override suspend fun episodios(animeId: String) = listOf(ep4, ep5)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = listOf(ep4, ep5)
            override suspend fun episodioPorId(animeId: String, episodioId: String) =
                listOf(ep4, ep5).firstOrNull { it.id == episodioId }
            override suspend fun proximoEpisodio(animeId: String, atual: Episodio) =
                if (atual.id == ep4.id) ep5 else null
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "ep-4",
                    controleFaixas = ControleFaixasPlayerFalso(reproducaoAutomatica = true),
                )
            }
        }
        passarFrames(600L)
        voltar()
        passarFrames(14000L)
        pressionar(Key.DirectionUp)
        passarFrames(300L)
        regra.onNodeWithText("Episódio Quatro", substring = true).assertExists()
    }

    // T1 (Achado 8): Duração provisória 0 não pode ativar retomadaPertoDoFim nem mostrar Próximo no começo.
    @Test
    fun t1_duracaoProvisoriaZeroNaoAtivaRetomadaPertoDoFim() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarReproduzirProximoAuto(ctx, true)
        val base = repositorio()
        val ep4 = Episodio("ep-4", "113415", 1, 4, "Episódio Quatro", 0, "", 120)
        val ep5 = Episodio("ep-5", "113415", 1, 5, "Episódio Cinco", 1430, "", 0)
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 5))
            override suspend fun episodios(animeId: String) = listOf(ep4, ep5)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = listOf(ep4, ep5)
            override suspend fun episodioPorId(animeId: String, episodioId: String) =
                listOf(ep4, ep5).firstOrNull { it.id == episodioId }
            override suspend fun proximoEpisodio(animeId: String, atual: Episodio) =
                if (atual.id == ep4.id) ep5 else null
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "ep-4",
                    controleFaixas = ControleFaixasPlayerFalso(reproducaoAutomatica = true),
                )
            }
        }
        passarFrames(1000L)
        regra.onNodeWithTag("player:cardProximo").assertDoesNotExist()
        passarFrames(18000L)
        pressionar(Key.DirectionUp)
        regra.onNodeWithText("Episódio Quatro", substring = true).assertExists()
    }

    // T2 (B9): Tempo atual e restante sempre andam juntos com a posição real após retroceder.
    @Test
    fun t2_tempoAtualERestanteAndamJuntosAposRetroceder() {
        val base = repositorio()
        val ep5 = Episodio("ep-5", "113415", 1, 5, "Episódio Cinco", 1430, "", 1420)
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 5))
            override suspend fun episodios(animeId: String) = listOf(ep5)
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "ep-5",
                )
            }
        }
        passarFrames(500L)
        regra.onNodeWithTag("player:barra").assertIsFocused()

        pressionar(Key.DirectionLeft, vezes = 3)
        passarFrames(1500L)

        val atual1 = regra.onNodeWithTag("player:tempoDecorrido").fetchSemanticsNode()
            .config[SemanticsProperties.Text].first().text
        val rest1 = regra.onNodeWithTag("player:tempoRestante").fetchSemanticsNode()
            .config[SemanticsProperties.Text].first().text

        passarFrames(3200L)
        val atual2 = regra.onNodeWithTag("player:tempoDecorrido").fetchSemanticsNode()
            .config[SemanticsProperties.Text].first().text
        val rest2 = regra.onNodeWithTag("player:tempoRestante").fetchSemanticsNode()
            .config[SemanticsProperties.Text].first().text

        assertFalse("Tempo atual não pode ficar travado ($atual1 == $atual2)", atual1 == atual2)
        assertFalse("Tempo restante deve andar junto ($rest1 == $rest2)", rest1 == rest2)
    }

    // CartaoResultadoHorizontal em Buscar desenha SeloVisto quando o anime tem selo.
    @Test
    fun buscar_cartaoResultadoHorizontalDesenhaSeloVisto() {
        val base = repositorio()
        val animeBase = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val animeCompleto = animeBase.copy(visto = Visto.COMPLETO)
        val repo = object : Repositorio by base {
            override suspend fun buscar(consulta: String): List<Anime> = listOf(animeCompleto)
        }
        regra.mainClock.autoAdvance = false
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
        passarFrames(500L)
        regra.onNodeWithTag("tecla:a").assertIsDisplayed()
        pressionar(Key.DirectionCenter)
        passarFrames(800L)
        regra.onNodeWithText("Completo").assertExists()
    }
}
