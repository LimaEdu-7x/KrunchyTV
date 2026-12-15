package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** v0.9.6, parte 3: capturas da tela de Ajustes no estilo da Apple TV (lista e cada seção). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj12AjustesTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limpar() {
        PreferenciasApp.limparTudo(ApplicationProvider.getApplicationContext<Context>())
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj12").canonicalFile.apply { mkdirs() }
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun montar(secao: SecaoAjustes?) {
        regra.setContent { KrunchyTVTheme { TelaAjustes(aoEscolherAba = {}, secaoInicial = secao) } }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(tecla) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
    }

    @Test fun lista() { montar(null); capturar("ajustes_lista") }
    @Test fun perfil() { montar(SecaoAjustes.PerfilEConta); capturar("ajustes_perfil_e_conta") }
    @Test fun reproducao() { montar(SecaoAjustes.Reproducao); capturar("ajustes_reproducao") }
    @Test fun audioELegendas() { montar(SecaoAjustes.AudioELegendas); capturar("ajustes_audio_e_legendas") }
    @Test fun avaliacoes() { montar(SecaoAjustes.Avaliacoes); capturar("ajustes_avaliacoes") }
    @Test fun aparencia() { montar(SecaoAjustes.Aparencia); capturar("ajustes_aparencia") }
    @Test fun sobre() { montar(SecaoAjustes.Sobre); capturar("ajustes_sobre") }

    // Mapa de foco mantido: Baixo anda, o glifo e a legenda acompanham a linha, OK entra e Voltar volta ao mesmo item.
    @Test
    fun listaAcompanhaOFocoEEntraComOk() {
        montar(null)
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
        regra.onNodeWithTag("ajustes:glifo:legenda", useUnmergedTree = true)
            .assertTextEquals(SecaoAjustes.AudioELegendas.descricao)
        capturar("ajustes_lista_audio_em_foco")
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
    }

    // Direita entra, as setas mudam o valor e Esquerda no primeiro valor sai para a lista.
    @Test
    fun setasMudamOValorEEsquerdaSai() {
        montar(null)
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
        val antes = PreferenciasApp.lerQualidadePadrao(ApplicationProvider.getApplicationContext<Context>())
        pressionar(Key.DirectionRight)
        val depois = PreferenciasApp.lerQualidadePadrao(ApplicationProvider.getApplicationContext<Context>())
        assertEquals(PreferenciasApp.qualidadesDisponiveis[PreferenciasApp.qualidadesDisponiveis.indexOf(antes) + 1], depois)
        regra.onNodeWithTag("ajustes:reproducao:qualidade:valor", useUnmergedTree = true).assertTextEquals(depois)
        capturar("ajustes_reproducao_valor_mudou")
        pressionar(Key.DirectionLeft, 2)
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()
    }

    // Personalizar legenda: prÃ©via na esquerda, ajustes na direita; Voltar devolve a linha "Personalizar legenda".
    @Test
    fun personalizarLegendaMostraPreviaEVolta() {
        montar(SecaoAjustes.AudioELegendas)
        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:legenda:previa").assertExists()
        regra.onNodeWithTag("ajustes:legenda:estilo").assertIsFocused()
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionRight)
        capturar("ajustes_personalizar_legenda")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
    }

    // AvaliaÃ§Ãµes e Sobre passam da altura da tela: o foco rola a coluna; capturas do fim de cada uma.
    @Test
    fun avaliacoesRolaAteAsChaves() {
        montar(SecaoAjustes.Avaliacoes)
        pressionar(Key.DirectionRight)
        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:chave:trakt:campo").assertIsFocused()
        capturar("ajustes_avaliacoes_chaves")
    }

    @Test
    fun sobreRolaAteAsLicencas() {
        montar(SecaoAjustes.Sobre)
        // Tecla real: Baixo no botão GitHub chega às Licenças (o cartão pai não pode interceptar).
        repeat(3) {
            if (runCatching { regra.onNodeWithTag("ajustes:sobre:licencas").assertIsFocused() }.isFailure) pressionar(Key.DirectionDown)
        }
        regra.onNodeWithTag("ajustes:sobre:licencas").assertIsFocused()
        capturar("ajustes_sobre_licencas")
    }

    @Test
    fun sairDaContaPedeConfirmacao() {
        montar(SecaoAjustes.PerfilEConta)
        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:perfil:sair").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:popup:sair").assertExists()
        capturar("ajustes_sair_confirmacao")
    }
}
