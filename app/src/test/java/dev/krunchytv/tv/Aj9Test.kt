package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaInicio
import org.junit.Assert.assertEquals
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import dev.krunchytv.tv.ui.ControleFaixasPlayer
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.CorTextoLegenda
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.extrairFaixasVideo
import dev.krunchytv.tv.ui.parametrosDeQualidade
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9Test {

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

    @Test
    fun abrirOMenuPelaPilulaNaoRolaOInicio() {
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repoFalso(),
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        fun topoDoBotao() =
            regra.onNodeWithTag("destaque:principal").fetchSemanticsNode().positionInRoot.y
        val antes = topoDoBotao()
        fun tecla(k: Key) {
            regra.onRoot().performKeyInput { pressKey(k) }
            regra.mainClock.advanceTimeBy(1_500L)
            regra.waitForIdle()
        }
        // Guarda o card de Continuar (desce, anota o foco e volta ao destaque).
        tecla(Key.DirectionDown)
        val card = regra.onAllNodes(isFocused()).fetchSemanticsNodes().first()
            .config[SemanticsProperties.TestTag]
        tecla(Key.DirectionUp)
        tecla(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("menu:painel").assertExists()
        assertEquals(antes, topoDoBotao(), 2f)
        // Na TV o foco pode escapar para o conteúdo quando a pílula some: não pode rolar.
        regra.onNodeWithTag(card).performSemanticsAction(SemanticsActions.RequestFocus)
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        capturar("menu_pela_pilula")
        assertEquals(antes, topoDoBotao(), 2f)
    }

    @Test
    fun mudarUmAtributoDaLegendaLigaOPersonalizado() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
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
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:legenda:cor").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("ajustes:legenda:cor").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        val salvo = PreferenciasApp.lerEstiloLegenda(contexto, perfil.id)
        assertEquals(EstiloLegenda.Personalizado, salvo.estilo)
        assertEquals(CorTextoLegenda.Amarelo, salvo.corTexto)
        capturar("ajustes_cor_liga_personalizado")
        PreferenciasApp.limparTudo(contexto)
    }

    @Test
    fun qualidadeEscolhidaFixaAFaixaENaoOTeto() {
        fun video(altura: Int) = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(altura * 16 / 9).setHeight(altura).build()
        val grupo = TrackGroup(video(360), video(720), video(1080))
        fun tracks(suporte1080: Int) = Tracks(
            listOf(
                Tracks.Group(
                    grupo,
                    true,
                    intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, suporte1080),
                    booleanArrayOf(true, false, false),
                ),
            ),
        )
        val base = TrackSelectionParameters.Builder().build()
        val completo = tracks(C.FORMAT_HANDLED)

        val fixado = parametrosDeQualidade(base, completo, "1080p")
        assertEquals(listOf(2), fixado.overrides.getValue(grupo).trackIndices)
        // Reaplicar não muda nada (senão onTracksChanged entraria em laço).
        assertEquals(fixado, parametrosDeQualidade(fixado, completo, "1080p"))
        assertTrue(parametrosDeQualidade(fixado, completo, "Automática").overrides.isEmpty())

        // 1080p que o aparelho não decodifica não entra na lista; a escolha cai na maior que existe.
        val sem1080 = tracks(C.FORMAT_EXCEEDS_CAPABILITIES)
        assertEquals(listOf(720, 360), extrairFaixasVideo(sem1080).map { it.altura })
        assertEquals(listOf(1), parametrosDeQualidade(base, sem1080, "1080p").overrides.getValue(grupo).trackIndices)
    }

    @Test
    fun menuMarcaQualidadeQueOEpisodioNaoTem() {
        val repo = repoFalso()
        val anime = runBlocking { repo.fileirasInicio() }.first().animes.first()
        val episodio = runBlocking { repo.episodios(anime.id) }.first()
        val controle = object : ControleFaixasPlayer by ControleFaixasPlayerFalso() {
            override val qualidadesIndisponiveis = setOf("1080p", "480p")
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = repo, animeId = anime.id, episodioId = episodio.id, controleFaixas = controle)
            }
        }
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("player:aba:Qualidade").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("player:aba:Qualidade").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        capturar("menu_qualidade_indisponivel")
        assertEquals(2, regra.onAllNodesWithText("Indisponível", useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
