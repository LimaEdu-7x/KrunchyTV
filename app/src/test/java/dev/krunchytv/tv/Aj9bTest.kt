package dev.krunchytv.tv

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsNotFocused
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.ui.PreferenciasApp
import kotlinx.coroutines.awaitCancellation
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.media3.common.text.Cue
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.dados.NotaEpisodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.VersaoAudio
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.EstiloLegendaConfig
import dev.krunchytv.tv.ui.PosicaoLegenda
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.reposicionarCues
import dev.krunchytv.tv.ui.rotuloAudio
import dev.krunchytv.tv.ui.rotuloLegenda
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ajustes 9, Etapa 2. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9bTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj9").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    private fun esperar(tag: String) = regra.waitUntil(10_000) {
        regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    @Test
    fun menuDeLegendasMostraCincoRolaEOAjusteFicaNaEngrenagem() {
        val base = repoFalso()
        val nomes = (1..9).map { "Idioma $it" }
        val repo = object : Repositorio by base {
            override suspend fun anime(animeId: String) = base.anime(animeId).copy(legendas = nomes)
        }
        regra.setContent {
            KrunchyTVTheme { TelaPlayer(repositorio = repo, animeId = "113415", episodioId = "113415-t1e1") }
        }
        esperar("player:aba:Legendas")
        focar("player:aba:Legendas")
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        regra.onNodeWithTag("player:legenda:5").assertIsDisplayed()
        regra.onNodeWithTag("player:legenda:6").assertIsNotDisplayed()
        regra.onNodeWithTag("player:legenda:mais").assertExists()
        capturar("menu_legendas_rolagem")
        tecla(Key.DirectionDown, 9)
        regra.onNodeWithTag("player:legenda:9").assertIsFocused().assertIsDisplayed()
        regra.onNodeWithTag("player:legenda:mais").assertDoesNotExist()
        capturar("menu_legendas_fim")
        focar("player:aba:Configuracoes")
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:legendaTemp").assertIsDisplayed()
        regra.onNodeWithTag("player:config:retroceder:10", useUnmergedTree = true)
        capturar("config_ajuste_legenda")
    }

    private fun repoLongo(chamadas: MutableList<String>): Repositorio {
        val base = repoFalso()
        return object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String): List<Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..12).flatMap { temp ->
                    (1..4).map { num ->
                        modelo.copy(id = "$animeId-t${temp}e$num", temporada = temp, numero = num, curtidas = null)
                    }
                }
            }

            override suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio {
                chamadas += episodioId
                return NotaEpisodio(7_300, 0, 7_300)
            }
        }
    }

    @Test
    fun temporadasComSetasSemCortarECurtidasDoEpisodioFocado() {
        val chamadas = mutableListOf<String>()
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = repoLongo(chamadas), animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        esperar("botao:episodios")
        focar("botao:episodios")
        tecla(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        regra.onNodeWithTag("temporadas:mais").assertExists()
        regra.onNodeWithTag("temporadas:menos").assertDoesNotExist()
        // Só o episódio focado foi consultado, uma vez.
        assertEquals(listOf("113415-t1e1"), chamadas.toList())
        assertEquals(1, regra.onAllNodesWithText("7,3", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
        capturar("episodio_focado_curtidas")
        focar("temporada:Temporada 1")
        // A temporada focada fica no centro da barra; no meio há setas dos dois lados.
        tecla(Key.DirectionRight, 5)
        regra.onNodeWithTag("temporada:Temporada 6").assertIsFocused()
        regra.onNodeWithTag("temporadas:menos").assertExists()
        regra.onNodeWithTag("temporadas:mais").assertExists()
        capturar("temporadas_dois_lados")
        tecla(Key.DirectionRight, 6)
        regra.onNodeWithTag("temporadas:mais").assertDoesNotExist()
        capturar("temporadas_fim")
    }

    @Test
    fun menuDaPilulaAbertoBarraOFocoNosEpisodios() {
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = repoFalso(), animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        esperar("botao:episodios")
        focar("botao:episodios")
        tecla(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        // O foco cai no episódio em andamento, qualquer que seja.
        // Vai para a esquerda até o menu abrir, guardando o último cartão focado.
        var card = ""
        for (passo in 1..12) {
            if (regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().isNotEmpty()) break
            card = regra.onAllNodes(isFocused()).fetchSemanticsNodes().first()
                .config[SemanticsProperties.TestTag]
            tecla(Key.DirectionLeft)
        }
        assertTrue(card, card.startsWith("ep:"))
        regra.onNodeWithTag("menu:painel").assertExists()
        focar(card)
        regra.onNodeWithTag(card).assertIsNotFocused()
    }

    @Test
    fun qualidadePadraoDosAjustesChegaAoPlayer() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarQualidadePadrao(contexto, "720p")
        // Play que não responde: o controlador real existe e nada é reproduzido.
        val fonte = object : FonteStream {
            override suspend fun abrirStream(episodioId: String): StreamReproducao = awaitCancellation()
            override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray) = ByteArray(0)
            override fun cabecalhosParaHost(host: String) = emptyMap<String, String>()
            override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) = Unit
            override suspend fun encerrarStream(stream: StreamReproducao) = Unit
            override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) = Unit
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = repoFalso(), animeId = "113415", episodioId = "113415-t1e1", fonteStream = fonte)
            }
        }
        esperar("player:aba:Configuracoes")
        focar("player:aba:Configuracoes")
        tecla(Key.DirectionCenter)
        assertEquals(1, regra.onAllNodesWithText("720p", useUnmergedTree = true).fetchSemanticsNodes().size)
        PreferenciasApp.limparTudo(contexto)
    }

    @Test
    fun soOAudioOriginalGanhaORotulo() {
        val versao = VersaoAudio("g", "ja-JP", "Japonês", emUso = false, original = true)
        assertEquals("Japonês (original)", rotuloAudio(versao))
        assertEquals("Português", rotuloAudio(versao.copy(nome = "Português", original = false)))
        val legenda = LegendaStream("pt-BR", "u", "ass", nome = "Português", doOriginal = true)
        assertEquals("Português", rotuloLegenda(legenda))
    }

    @Test
    fun posicaoVerticalValeParaFalaJaPosicionada() {
        fun cue(linha: Float, tipo: Int, ancora: Int) =
            Cue.Builder().setText("x").setLine(linha, tipo).setLineAnchor(ancora).build()
        val falaAss = cue(0.95f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_END)
        val falaVtt = cue(-1f, Cue.LINE_TYPE_NUMBER, Cue.ANCHOR_TYPE_START)
        val placa = cue(0.05f, Cue.LINE_TYPE_FRACTION, Cue.ANCHOR_TYPE_START)
        val config = EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, posicao = PosicaoLegenda.Alta)
        val saida = reposicionarCues(listOf(falaAss, falaVtt, placa), config)
        // As duas de rodapé são simultâneas: a de baixo (VTT, -1) fica na posição escolhida e a outra empilha acima.
        assertEquals(1f - PosicaoLegenda.Alta.fracaoBase, saida[1].line, 0.001f)
        assertTrue(saida[0].line < saida[1].line)
        assertEquals(1f - PosicaoLegenda.Alta.fracaoBase, reposicionarCues(listOf(falaAss), config)[0].line, 0.001f)
        assertEquals(0.05f, saida[2].line, 0.001f)
        assertEquals(0.95f, reposicionarCues(listOf(falaAss), config.copy(estilo = EstiloLegenda.Tv))[0].line, 0.001f)
    }
}
