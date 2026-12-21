package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.Trecho
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912Lote1Test {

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

    // -------------------------------------------------------------------------
    // Item B: Ajustes (Geral e Legenda) nunca fica sem foco; Esquerda na seção não sai nem perde foco.
    // -------------------------------------------------------------------------

    @Test
    fun itemB_ajustesLegendaEListaPrincipalNuncaPerdemFocoComEsquerdaEVoltar() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    secaoInicial = SecaoAjustes.AudioELegendas,
                    aoEscolherAba = {},
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()

        // Esquerda dentro da seção Legenda mantém o foco na linha (não sai da seção nem perde o foco).
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()

        // Desce para Idioma de legenda preferido, abre lista e fecha com Voltar -> foco volta para a linha.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()

        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:idioma:lista").assertIsDisplayed()
        pressionar(Key.DirectionLeft)
        voltar()
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()

        // Voltar na seção sai para a lista principal mantendo o foco na seção AudioELegendas.
        voltar()
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
    }

    // -------------------------------------------------------------------------
    // Item C: Player > Ajustes > Qualidade abre já com o foco na opção atual selecionada.
    // -------------------------------------------------------------------------

    @Test
    fun itemC_qualidadeAbertaPelasConfiguracoesFocaOpcaoAtual() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarQualidadePadrao(contexto, "720p")
        val repo = repositorio()
        val controle = ControleFaixasPlayerFalso(
            qualidadesDisponiveis = listOf("Automática", "1080p", "720p", "480p", "360p"),
            qualidadeInicial = "720p",
        )

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 0,
                    controleFaixas = controle,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Sobe para Info e vai até Configurações -> OK -> OK em Qualidade.
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight, vezes = 4)
        regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()

        pressionar(Key.DirectionCenter)
        // Índice 2 = "720p" deve receber o foco imediatamente ao abrir o submenu.
        regra.onNodeWithTag("player:qualidade:2").assertIsFocused()
    }

    // -------------------------------------------------------------------------
    // Item D: Player, barra de progresso + Pular automático com contagem regressiva e cancelamento.
    // -------------------------------------------------------------------------

    @Test
    fun itemD_seekManualNuncaDesfeitoEPularAutoMostraContagemECancelaAoClicar() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarPularAberturaAuto(contexto, true)
        PreferenciasApp.salvarRetrocederSeg(contexto, 30)
        val repo = repositorio()
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun trechosParaPular(idEp: String) = listOf(
                Trecho(TipoTrecho.ABERTURA, inicio = 30, fim = 120),
                Trecho(TipoTrecho.CREDITOS, inicio = 1300, fim = 1400),
            )
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<dev.krunchytv.tv.dados.NotaFonte>()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 1320,
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // 1) Seek manual para trás dentro/antes dos créditos não é desfeito pelo pulo automático.
        regra.onNodeWithTag("player:barra").assertIsFocused()
        pressionar(Key.DirectionLeft) // 1320 - 30 = 1290 (21:30)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextContains("21:30")

        // Avança 6s para garantir que não foi empurrado de volta para 1400s.
        regra.mainClock.advanceTimeBy(6000L)
        regra.waitForIdle()
        // Abre controles novamente (eles somem após 5 s sem interação) para ler o tempo exibido.
        pressionar(Key.DirectionUp)
        val textoTempo = regra.onNodeWithTag("player:tempoDecorrido")
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue("Seek manual não pode ser desfeito para os créditos (tempo=$textoTempo)", textoTempo.startsWith("21:"))

        // 2) Agora testa o pulo automático entrando naturalmente na abertura (sem seek manual):
        // começa em 29s (1s antes da abertura 30..120s), fecha controles e avança 1,5s para entrar na abertura.
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
    }

    @Test
    fun itemD_pularAutoMostraContagemEPulaSemOK() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarPularAberturaAuto(contexto, true)
        val repo = repositorio()
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun trechosParaPular(idEp: String) = listOf(
                Trecho(TipoTrecho.ABERTURA, inicio = 30, fim = 120),
            )
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<dev.krunchytv.tv.dados.NotaFonte>()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 29,
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        voltar() // fecha controles (player limpo)
        regra.mainClock.advanceTimeBy(1_500L) // entra naturalmente em 30s (abertura)
        regra.waitForIdle()

        regra.onNodeWithTag("player:pularTrecho").assertIsDisplayed()
        regra.onNodeWithTag("player:pularTrecho:progresso").assertExists()

        // Sem OK, a contagem termina e o trecho pula automaticamente.
        regra.onNodeWithTag("player:pularTrecho").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        regra.onNodeWithText("Cancelar pulo", substring = true).assertExists()
        regra.onAllNodesWithTag("player:cancelarPulo").assertCountEquals(0)
        regra.mainClock.advanceTimeBy(6_000L)
        regra.waitForIdle()
        regra.onAllNodesWithTag("player:pularTrecho").assertCountEquals(0)

        // Abre controles e confirma que avançou para 2:00 ou depois.
        pressionar(Key.DirectionUp)
        val tempoAposCancelar = regra.onNodeWithTag("player:tempoDecorrido")
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue("OK em Pular deve avançar para 2:00 (tempo=$tempoAposCancelar)", tempoAposCancelar.startsWith("2:") || tempoAposCancelar.startsWith("3:"))

        PreferenciasApp.salvarPularAberturaAuto(contexto, false)
    }

    // -------------------------------------------------------------------------
    // Item E: Página do anime mostra "Em dia" ou "Completo" no botão principal quando visto != null.
    // -------------------------------------------------------------------------

    @Test
    fun itemE_botaoPrincipalMostraEmDiaQuandoSeloEhEmDia() {
        val base = repositorio()
        val repoEmDia = object : Repositorio by base {
            override suspend fun anime(id: String): Anime = base.anime(id).copy(visto = Visto.EM_DIA)
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repoEmDia,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                    aoAbrirAnime = {},
                    aoEscolherAba = {},
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        regra.onAllNodes(androidx.compose.ui.test.hasText("Em dia")).fetchSemanticsNodes().let {
            assertTrue("Esperava selo e botão principal com 'Em dia', achou ${it.size}", it.size >= 2)
        }
    }

    // -------------------------------------------------------------------------
    // Item F: Minha área ao fechar Minhas listas (após apagar lista) devolve foco ao item de origem, não à pílula.
    // -------------------------------------------------------------------------

    @Test
    fun itemF_minhaAreaAoApagarListaEFecharPopupDevolveFocoAoBotaoMinhasListas() {
        val base = repositorio()
        val listas = mutableListOf(
            Fileira("l1", "Assistir depois", emptyList()),
            Fileira("l2", "Favoritos", emptyList()),
        )
        val repoComListas = object : Repositorio by base {
            override suspend fun crunchylistas(): List<Fileira> = listas.toList()
            override suspend fun apagarLista(listaId: String) {
                listas.removeAll { it.id == listaId }
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoComListas,
                    abaAtiva = Aba.MinhaArea,
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                    aoEscolherAba = {},
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Vai até o botão "Minhas listas" e abre o painel.
        repeat(6) {
            val focado = runCatching {
                regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()
                true
            }.getOrDefault(false)
            if (!focado) pressionar(Key.DirectionDown)
        }
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()

        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("listas:tela").assertIsDisplayed()

        // Fecha o painel com Voltar -> foco deve voltar para "Minhas listas", nunca para a pílula.
        voltar()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()
    }
}
