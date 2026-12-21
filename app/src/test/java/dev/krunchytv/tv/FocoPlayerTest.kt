package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Mapa de foco do player (2026-12-11): prioridade Próximo > Pular > barra > abas;
 * controles fechados o botão que surge pega o foco e Up/Down trocam entre Próximo e Pular;
 * controles abertos nada puxa o foco sozinho. Teclas reais e relógio controlado.
 * Capturas em build/stills/player3/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class FocoPlayerTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/player4").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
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

    private fun compor(posicaoInicialSeg: Int, episodioId: String = "113415-t1e1") {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repositorio(),
                    animeId = "113415",
                    episodioId = episodioId,
                    posicaoInicialSeg = posicaoInicialSeg,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    private fun avancar(ms: Long) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    @Test
    fun controlesAbertosSeekNaAberturaNaoRoubaOFoco() {
        // Abre em 45 s, dentro da abertura (30..120 s), com os controles abertos.
        compor(45)
        avancar(400L)
        regra.onNodeWithTag("player:pularTrecho").assertIsDisplayed()
        // Nada puxa o foco sozinho: a barra continua focada, o Pular não.
        regra.onNodeWithTag("player:barra").assertIsFocused()
        assertTrue(
            "O Pular não pode roubar o foco com os controles abertos",
            !estaFocado("player:pularTrecho"),
        )
        capturar("controles_abertos_seek_na_abertura")
    }

    @Test
    fun controlesFechadosPularSurgeEFoca() {
        // Abre em 25 s, antes da abertura; os controles somem aos 5 s e a abertura começa depois.
        compor(25)
        avancar(6_000L)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        assertTrue(
            "Com os controles fechados a interface não fica na tela",
            regra.onAllNodesWithTag("player:controles").fetchSemanticsNodes().isEmpty(),
        )
        capturar("controles_fechados_pular_focado")
    }

    @Test
    fun voltarEscondeControlesEOLugarDoFoco() {
        compor(45)
        avancar(400L)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(400L)
        val candidatos = listOf("player:pularTrecho", "player:cardProximo", "player:barra", "player:aba:Info")
        val focado = candidatos.filter { estaFocado(it) }
        org.junit.Assert.assertEquals("onde o foco parou", listOf("player:pularTrecho"), focado)
    }

    @Test
    fun upDownTrocamEntreProximoEPularSemAbrirBarra() {
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        compor(posicaoInicialSeg = (ep1.duracaoSeg - 18).coerceAtLeast(0), episodioId = ep1.id)
        // Deixa os controles fecharem; o card Próximo tem prioridade sobre o Pular.
        avancar(6_000L)
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()

        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()

        assertTrue(
            "Up/Down entre os botões não pode abrir a barra",
            regra.onAllNodesWithTag("player:controles").fetchSemanticsNodes().isEmpty(),
        )
        capturar("troca_proximo_pular_sem_barra")
    }

    @Test
    fun ordemVerticalBarraPularAbas() {
        compor(45)
        avancar(400L)
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Barra -> Up: botão visível (Pular), prioridade sobre as abas.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        // Pular -> Up: abas de cima.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()

        // Abas -> Down: de volta ao botão visível.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        // Botão -> Down: barra.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        capturar("ordem_vertical")
    }

    @Test
    fun botaoFocadoTemFundoBranco() {
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        compor(posicaoInicialSeg = (ep1.duracaoSeg - 18).coerceAtLeast(0), episodioId = ep1.id)
        avancar(6_000L)
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()
        capturar("card_proximo_branco")
    }

    @Test
    fun menuAbertoFechaQuandoOFocoSai() {
        compor(0)
        avancar(400L)
        // Pausa para os controles não sumirem.
        pressionar(Key.DirectionCenter)
        // Sobe para a aba Info, abre o painel e desce para a barra: o painel fecha.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionar(Key.DirectionCenter)
        assertTrue(regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isNotEmpty())
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        assertTrue(
            "O painel aberto fecha quando o foco sai dele",
            regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().isEmpty(),
        )
        capturar("menu_fecha_ao_sair")
    }

    @Test
    fun primeiroUpFocaABarraDeProgresso() {
        compor(0)
        avancar(400L)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        // Esconde a interface: o próximo Up deve abrir focando a BARRA, não a aba Info.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(400L)
        pressionar(Key.DirectionUp)
        avancar(300L)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        regra.onNodeWithTag("player:aba:Info").assertIsNotFocused()
        capturar("barra_focada")
    }

    @Test
    fun menuPrendeEsquerdaEDireita() {
        compor(0)
        avancar(400L)
        // Barra -> Up (Pular não existe em 0:00) -> aba Info -> Direita -> Legendas -> OK.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()

        // Dentro do menu, Esquerda/Direita não trocam de aba.
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        capturar("menu_legendas_reais")

        // Sai subindo além do topo do menu: primeiro o ajuste temporário, depois a aba.
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
    }

    @Test
    fun botaoPularTemProgressoDoTempoAteSumir() {
        dev.krunchytv.tv.ui.PreferenciasApp.salvarPularAberturaAuto(regra.activity, true)
        compor(45)
        avancar(400L)
        // Foca o Pular pela barra e deixa o progresso avançar até o meio dos 5 s.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        avancar(2_400L)
        regra.onNodeWithTag("player:pularTrecho:progresso").assertExists()
        capturar("botao_com_progresso")
    }

    @Test
    fun pularPermaneceAposEsgotarContagem() {
        compor(45)
        avancar(400L)
        // Controles abertos congelam a contagem; ao esgotar, o botão manual segue visível.
        avancar(5_000L)
        avancar(3_700L)
        assertTrue(
            "Antes de esgotar a contagem o botão está na tela",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isNotEmpty(),
        )
        avancar(1_900L)
        assertTrue(
            "Depois da contagem o botão manual permanece no trecho",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun menuAudioMarcaAVersaoEmUso() {
        compor(0)
        avancar(400L)
        // Barra -> Up -> Info -> Direita -> Legendas -> Direita -> Áudio -> OK.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionar(Key.DirectionRight, 2)
        regra.onNodeWithTag("player:aba:Audio").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:audio:0").assertIsFocused()
        // O áudio em uso fica marcado com o check.
        regra.onNodeWithTag("player:audio:0:check").assertExists()
        capturar("menu_audio_em_uso")
    }

    private fun estaFocado(tag: String): Boolean {
        val no = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull() ?: return false
        return no.config.any { it.key.name == "Focused" && it.value == true }
    }
}
