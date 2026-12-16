package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Avaliacao
import dev.krunchytv.tv.dados.NotaSerie
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.EstiloLegendaConfig
import dev.krunchytv.tv.ui.FundoLegenda
import dev.krunchytv.tv.ui.LegendaPedida
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.avisarSemLetreiros
import dev.krunchytv.tv.ui.PreferenciasAvaliacao
import dev.krunchytv.tv.ui.TamanhoLegenda
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.capa16x9DoFundo
import dev.krunchytv.tv.ui.estilosTemporariosLegenda
import dev.krunchytv.tv.ui.mensagemLegendasVaziaDe
import dev.krunchytv.tv.ui.primeiroDaJanela
import dev.krunchytv.tv.ui.selecionarAvaliacaoPrincipal
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ajustes 11: janela das fileiras, MAIS da sinopse, estilos de legenda e fonte de avaliação. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj11Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aJanelaSoAndaQuandoOFocoSaiDela() {
        assertEquals(0, primeiroDaJanela(atual = 0, alvo = 1, visiveis = 2))
        assertEquals(1, primeiroDaJanela(atual = 0, alvo = 2, visiveis = 2))
        assertEquals(1, primeiroDaJanela(atual = 1, alvo = 1, visiveis = 2))
        assertEquals(0, primeiroDaJanela(atual = 1, alvo = 0, visiveis = 2))
    }

    @Test
    fun tamanhosTemporariosTemOMesmoEstilo() {
        val base = EstiloLegendaConfig(fundo = FundoLegenda.Preto80)
        val opcoes = estilosTemporariosLegenda(base)
        assertEquals(EstiloLegenda.Tv, opcoes.first().estilo)
        assertEquals(TamanhoLegenda.entries, opcoes.drop(1).map { it.tamanho })
        assertEquals(1, opcoes.drop(1).map { it.copy(tamanho = TamanhoLegenda.Medio) }.distinct().size)
    }

    @Test
    fun menuExplicaQuandoNaoHaLetreiros() {
        val opcoes = listOf("Desativadas", "Português (Brasil)")
        assertNotNull(mensagemLegendasVaziaDe(opcoes, null, semLetreiros = true))
        assertNull(mensagemLegendasVaziaDe(opcoes, null))
    }

    @Test
    fun quemEscolheCrunchyrollNaoVeNotaDeOutraFonte() {
        val notas = listOf(Avaliacao("MyAnimeList", "8,0/10"))
        assertNull(selecionarAvaliacaoPrincipal(notas, "Crunchyroll"))
    }

    private fun abrirAnime(sinopse: String, nome: String) {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val falso = RepositorioFalso { contexto.assets.open(it).bufferedReader().use { r -> r.readText() } }
        val repositorio = object : Repositorio by falso {
            override suspend fun anime(id: String): Anime = falso.anime(id).copy(sinopse = sinopse)
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repositorio, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("anime:sinopse:texto", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        val pasta = File("../../build/stills/aj11").canonicalFile.apply { mkdirs() }
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun textoDaSinopse(): String =
        regra.onNodeWithTag("anime:sinopse:texto", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }.trim()

    @Test
    fun sinopseCurtaNaoTemMais() {
        abrirAnime("Um garoto sem magia quer ser o Rei Mago.", "sinopse_curta")
        assertEquals("Um garoto sem magia quer ser o Rei Mago.", textoDaSinopse())
    }

    @Test
    fun comSinopseCurtaOUpDosBotoesSaiParaAPilula() {
        abrirAnime("Curta.", "sinopse_up")
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
    }

    @Test
    fun seletorSoListaFonteComDadoESalvaAntigaCaiNoPadrao() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(listOf("AniList", "Crunchyroll"), PreferenciasAvaliacao.fontesDisponiveis)
        val prefs = contexto.getSharedPreferences("krunchytv_avaliacao_prefs", Context.MODE_PRIVATE)
        for (antiga in listOf("MyAnimeList", "IMDb")) {
            prefs.edit().putString("fonte_padrao", antiga).commit()
            assertEquals("Crunchyroll", PreferenciasAvaliacao.lerFontePadrao(contexto))
        }
        // Escolha já salva continua valendo.
        prefs.edit().putString("fonte_padrao", "AniList").commit()
        assertEquals("AniList", PreferenciasAvaliacao.lerFontePadrao(contexto))
        prefs.edit().clear().commit()
    }

    @Test
    fun avisoDeLetreirosCalaDepoisDeEscolhaNoMenuERelêAPreferencia() {
        assertEquals(true, avisarSemLetreiros("Desativadas", null, true))
        assertEquals(false, avisarSemLetreiros("Desativadas", LegendaPedida(null, manual = true), true))
        assertEquals(false, avisarSemLetreiros("Português (Brasil)", null, true))
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val antes = PreferenciasApp.versaoLegenda
        PreferenciasApp.salvarIdiomaLegenda(contexto, "Português (Brasil)")
        assertEquals(antes + 1, PreferenciasApp.versaoLegenda)
    }

    @Test
    fun miniaturaDoFundoUsaAVersao16x9DaMesmaArte() {
        assertEquals("https://x/assets/wallpaper/1920x1080/a.jpg", capa16x9DoFundo("https://x/assets/wallpaper/360x115/a.jpg"))
    }

    @Test
    fun notaQueChegaDepoisDosEpisodiosEntraNoCache() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val falso = RepositorioFalso { contexto.assets.open(it).bufferedReader().use { r -> r.readText() } }
        val nota = CompletableDeferred<NotaSerie?>()
        val repositorio = object : Repositorio by falso {
            override suspend fun avaliacao(animeId: String): NotaSerie? = nota.await()
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repositorio, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(5_000) { CacheTelas.animePara(repositorio, "113415") != null }
        assertNull(CacheTelas.animePara(repositorio, "113415")?.notaSerie)
        val chegou = NotaSerie(4.8, 100, null)
        nota.complete(chegou)
        regra.waitUntil(5_000) { CacheTelas.animePara(repositorio, "113415")?.notaSerie == chegou }
        CacheTelas.limpar()
    }

    @Test
    fun sinopseLongaNoCartaoSobreNaoPerdeOMais() {
        abrirAnime("Um garoto sem magia quer ser o Rei Mago. ".repeat(20), "sobre_longa")
        regra.onNodeWithTag("botao:principal").performSemanticsAction(SemanticsActions.RequestFocus)
        for (i in 1..8) {
            if (regra.onAllNodesWithTag("anime:sobre").fetchSemanticsNodes().isNotEmpty()) break
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
        }
        assertEquals(1, regra.onAllNodesWithText("MAIS", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun sinopseLongaTemMais() {
        abrirAnime("Um garoto sem magia quer ser o Rei Mago. ".repeat(10), "sinopse_longa")
        assertEquals(true, textoDaSinopse().endsWith("MAIS"))
    }
}
