package dev.krunchytv.tv

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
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
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ContornoLegenda
import dev.krunchytv.tv.ui.CorTextoLegenda
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.EstiloLegendaConfig
import dev.krunchytv.tv.ui.FundoLegenda
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PosicaoLegenda
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TamanhoLegenda
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.estiloCaptionCompat
import dev.krunchytv.tv.ui.mensagemLegendasVaziaDe
import dev.krunchytv.tv.dados.nomeIdioma
import org.junit.Assert.assertNotEquals
import dev.krunchytv.tv.dados.RepositorioFalso
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Ajustes 6: estilo de legenda (TV ou personalizado), salvo por perfil; ajuste temporário
 * no player (não grava) e legenda embutida desliga a soft. Capturas em build/stills/aj6/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj6Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val perfilId = PerfisRepositorioFalso.perfisPadrao().first().id
    private val perfil = PerfisRepositorioFalso.perfisPadrao().first()

    @Before
    fun limpar() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj6").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    @Test
    fun estiloPersonalizadoMapeiaCoresContornoEFundo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val config = EstiloLegendaConfig(
            estilo = EstiloLegenda.Personalizado,
            tamanho = TamanhoLegenda.Grande,
            corTexto = CorTextoLegenda.Amarelo,
            fundo = FundoLegenda.Preto80,
            contorno = ContornoLegenda.Contorno,
            posicao = PosicaoLegenda.Alta,
        )
        val estilo = estiloCaptionCompat(config, contexto)
        assertEquals(CorTextoLegenda.Amarelo.cor.toInt(), estilo.foregroundColor)
        // Preto 80% = alfa 204.
        assertEquals((204 shl 24) or 0x000000, estilo.backgroundColor)
        assertEquals(androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE, estilo.edgeType)
        assertEquals(PosicaoLegenda.Alta.fracaoBase, config.posicao.fracaoBase)
    }

    @Test
    fun estiloSalvoPorPerfilNaoVazaParaOutro() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val outro = PerfisRepositorioFalso.perfisPadrao().first { it.id != perfilId }.id
        val config = EstiloLegendaConfig(
            estilo = EstiloLegenda.Personalizado,
            tamanho = TamanhoLegenda.Grande,
            corTexto = CorTextoLegenda.Ciano,
            fundo = FundoLegenda.Preto50,
            contorno = ContornoLegenda.Sombra,
            posicao = PosicaoLegenda.Baixa,
        )
        PreferenciasApp.salvarEstiloLegenda(contexto, perfilId, config)
        assertEquals(config, PreferenciasApp.lerEstiloLegenda(contexto, perfilId))
        assertNotEquals(config, PreferenciasApp.lerEstiloLegenda(contexto, outro))
        assertEquals(EstiloLegenda.Tv, PreferenciasApp.lerEstiloLegenda(contexto, outro).estilo)
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(220L)
            regra.waitForIdle()
        }
    }

    @Test
    fun ajusteTemporarioDoPlayerNaoGrava() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(EstiloLegenda.Tv, PreferenciasApp.lerEstiloLegenda(contexto, perfilId).estilo)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repoFalso(),
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 0,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        // Barra -> Up -> Info -> Direita -> Legendas -> OK abre o menu.
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight)
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0").assertExists()
        // Ajustes 9: o ajuste temporário fica na engrenagem.
        regra.onNodeWithTag("player:aba:Configuracoes").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:legendaTemp").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithText("Personalizado (pequeno)").assertExists()
        capturar("player_legenda_temporaria")
        // Voltou ao normal: o estilo salvo continua "Seguir a TV" (nada foi gravado).
        assertEquals(EstiloLegenda.Tv, PreferenciasApp.lerEstiloLegenda(contexto, perfilId).estilo)
    }

    private fun abrirPersonalizarLegenda() {
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:legenda:personalizar").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
    }

    @Test
    fun ajustesMostramEstiloDaTv() {
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides perfil) {
                    TelaAjustes(
                        abaAtiva = Aba.Ajustes,
                        aoEscolherAba = {},
                        secaoInicial = SecaoAjustes.AudioELegendas,
                    )
                }
            }
        }
        regra.waitForIdle()
        regra.onAllNodesWithTag("ajustes:legenda:previa").fetchSemanticsNodes()
        abrirPersonalizarLegenda()
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:legenda:previa").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("ajustes:legenda:estilo").assertExists()
        capturar("ajustes_legenda")
    }

    @Test
    fun ajustesMostramLegendaPersonalizadaComPrevia() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarEstiloLegenda(
            contexto,
            perfilId,
            EstiloLegendaConfig(
                estilo = EstiloLegenda.Personalizado,
                tamanho = TamanhoLegenda.Grande,
                corTexto = CorTextoLegenda.Amarelo,
                fundo = FundoLegenda.Preto50,
                contorno = ContornoLegenda.Contorno,
                posicao = PosicaoLegenda.Alta,
            ),
        )
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides perfil) {
                    TelaAjustes(
                        abaAtiva = Aba.Ajustes,
                        aoEscolherAba = {},
                        secaoInicial = SecaoAjustes.AudioELegendas,
                    )
                }
            }
        }
        abrirPersonalizarLegenda()
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:legenda:previa").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        capturar("legenda_personalizada")
    }

    @Test
    fun todoLocaleDaCrunchyrollTemNome() {
        val locales = "ar-ME ar-SA ca-ES de-DE en-GB en-IN en-US es-419 es-ES es-LA fr-FR hi-IN id-ID it-IT " +
            "ja-JP ko-KR ms-MY pl-PL pt-BR pt-PT ru-RU ta-IN te-IN th-TH tr-TR vi-VN zh-CN zh-HK zh-TW"
        locales.split(" ").forEach { assertNotEquals(it, nomeIdioma(it)) }
        mapOf(
            "ca-ES" to "Catalão", "en-IN" to "Inglês (Índia)", "id-ID" to "Indonésio", "ms-MY" to "Malaio",
            "pl-PL" to "Polonês", "ta-IN" to "Tâmil", "te-IN" to "Télugo", "th-TH" to "Tailandês",
            "tr-TR" to "Turco", "vi-VN" to "Vietnamita", "zh-HK" to "Chinês (Hong Kong)",
        ).forEach { (locale, nome) -> assertEquals(nome, nomeIdioma(locale)) }
    }

    @Test
    fun menuSemFaixasDistingueHardsubDeSemLegenda() {
        val so = listOf("Desativadas")
        assertEquals("Legenda embutida no vídeo (Português (Brasil)).", mensagemLegendasVaziaDe(so, "pt-BR"))
        assertEquals("Nenhuma legenda disponível para este episódio.", mensagemLegendasVaziaDe(so, null))
        assertNull(mensagemLegendasVaziaDe(so + "English", "pt-BR"))
    }
}
