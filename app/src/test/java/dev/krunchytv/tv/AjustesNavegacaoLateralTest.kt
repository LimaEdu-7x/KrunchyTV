package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.runtime.CompositionLocalProvider
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalAbrirEscolherPerfil
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.PreferenciasAvaliacao
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class AjustesNavegacaoLateralTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limpar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
    }

    private fun montar(
        secao: SecaoAjustes? = null,
        aoAbrirPerfil: () -> Unit = {},
    ) {
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalAbrirEscolherPerfil provides aoAbrirPerfil) {
                    TelaAjustes(
                        aoEscolherAba = {},
                        secaoInicial = secao,
                    )
                }
            }
        }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(tecla) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300)
        regra.waitForIdle()
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        regra.waitForIdle()
    }

    @Test
    fun direitaNaListaPrincipalNaoEntraNaSecaoEEsquerdaAbreMenu() {
        montar(null)
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:lista").assertExists()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:lista").assertExists()
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()

        // Esquerda na lista principal continua abrindo o menu do app.
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("menu:Ajustes").assertIsFocused()
    }

    @Test
    fun direitaDentroDasSecoesNaoAcionaAcao() {
        var abriuPerfil = 0
        montar(SecaoAjustes.PerfilEConta, aoAbrirPerfil = { abriuPerfil++ })
        regra.onNodeWithTag("ajustes:perfil:atual").assertIsFocused()
        pressionar(Key.DirectionRight, 2)
        assertEquals(0, abriuPerfil)
        regra.onNodeWithTag("ajustes:perfil:atual").assertIsFocused()

        voltar()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:subtela:AudioELegendas").assertExists()

        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        pressionar(Key.DirectionRight, 2)
        regra.onNodeWithTag("ajustes:legenda:previa").assertDoesNotExist()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
    }

    @Test
    fun esquerdaNuncaSaiEmNenhumaLinhaDeTodasAsSecoes() {
        montar(null)

        // 1. Perfil e conta
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
        pressionar(Key.DirectionCenter)
        for (tag in listOf("ajustes:perfil:atual", "ajustes:perfil:conta", "ajustes:perfil:sair")) {
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionLeft, 3)
            regra.onNodeWithTag("ajustes:subtela:PerfilEConta").assertExists()
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionDown)
        }
        voltar()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        // 2. Reprodução
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()
        pressionar(Key.DirectionCenter)
        for (tag in listOf(
            "ajustes:reproducao:qualidade",
            "ajustes:reproducao:avancar",
            "ajustes:reproducao:retroceder",
            "ajustes:reproducao:proximoAuto",
            "ajustes:reproducao:pularAbertura",
        )) {
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionLeft, 6)
            regra.onNodeWithTag("ajustes:subtela:Reproducao").assertExists()
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionDown)
        }
        voltar()
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()

        // 3. Áudio e legendas (+ listas de idioma + Personalizar legenda)
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // Idioma de áudio e lista de idioma de áudio
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:AudioELegendas").assertExists()
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:idioma:lista").assertExists()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:idioma:lista").assertExists()
        voltar()
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()

        // Idioma de legenda e lista de idioma de legenda
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:AudioELegendas").assertExists()
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:idioma:lista").assertExists()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:idioma:lista").assertExists()
        voltar()
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()

        // Personalizar legenda e todas as 6 linhas internas
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:AudioELegendas").assertExists()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        for (tag in listOf(
            "ajustes:legenda:estilo",
            "ajustes:legenda:tamanho",
            "ajustes:legenda:cor",
            "ajustes:legenda:fundo",
            "ajustes:legenda:contorno",
            "ajustes:legenda:posicao",
        )) {
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionLeft, 6)
            regra.onNodeWithTag("ajustes:legenda:previa").assertExists()
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionDown)
        }
        voltar()
        regra.onNodeWithTag("ajustes:legenda:personalizar").assertIsFocused()

        // Editor de legendas da TV
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:editorTv").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:AudioELegendas").assertExists()
        regra.onNodeWithTag("ajustes:legenda:editorTv").assertIsFocused()
        voltar()
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()

        // 4. Avaliações (abre na opção atual; sobe até a primeira fonte e percorre todas)
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Avaliacoes").assertIsFocused()
        pressionar(Key.DirectionCenter)
        val primeiraFonte = "ajustes:fonte:${PreferenciasAvaliacao.fontesDisponiveis.first()}"
        repeat(PreferenciasAvaliacao.fontesDisponiveis.size) {
            val noTopo = runCatching {
                regra.onNodeWithTag(primeiraFonte).assertIsFocused()
                true
            }.getOrDefault(false)
            if (!noTopo) pressionar(Key.DirectionUp)
        }
        for (fonte in PreferenciasAvaliacao.fontesDisponiveis) {
            val tag = "ajustes:fonte:$fonte"
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionLeft, 3)
            regra.onNodeWithTag("ajustes:subtela:Avaliacoes").assertExists()
            regra.onNodeWithTag(tag).assertIsFocused()
            pressionar(Key.DirectionDown)
        }
        voltar()
        regra.onNodeWithTag("ajustes:secao:Avaliacoes").assertIsFocused()

        // 5. Aparência
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Aparencia").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:aparencia:reduzirMovimento").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:Aparencia").assertExists()
        regra.onNodeWithTag("ajustes:aparencia:reduzirMovimento").assertIsFocused()
        voltar()
        regra.onNodeWithTag("ajustes:secao:Aparencia").assertIsFocused()

        // 6. Sobre (info, github, licenças)
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Sobre").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:Sobre").assertExists()
        regra.onNodeWithTag("ajustes:sobre:github").assertIsFocused()

        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("ajustes:sobre:info").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:Sobre").assertExists()
        regra.onNodeWithTag("ajustes:sobre:info").assertIsFocused()

        pressionar(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:sobre:licencas").assertIsFocused()
        pressionar(Key.DirectionLeft, 3)
        regra.onNodeWithTag("ajustes:subtela:Sobre").assertExists()
        regra.onNodeWithTag("ajustes:sobre:licencas").assertIsFocused()

        voltar()
        regra.onNodeWithTag("ajustes:secao:Sobre").assertIsFocused()
    }

    @Test
    fun setasTrocamValorENaPontaMantemFocoNaLinha() {
        montar(SecaoAjustes.Reproducao)
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
        val qualidades = PreferenciasApp.qualidadesDisponiveis
        val primeiro = qualidades.first()
        val segundo = qualidades[1]

        // Na primeira opção ("Automática"), Esquerda não sai e mantém o valor.
        regra.onNodeWithTag("ajustes:reproducao:qualidade:valor", useUnmergedTree = true).assertTextEquals(primeiro)
        pressionar(Key.DirectionLeft, 2)
        regra.onNodeWithTag("ajustes:subtela:Reproducao").assertExists()
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
        regra.onNodeWithTag("ajustes:reproducao:qualidade:valor", useUnmergedTree = true).assertTextEquals(primeiro)

        // Direita avança para o próximo valor.
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:reproducao:qualidade:valor", useUnmergedTree = true).assertTextEquals(segundo)

        // Esquerda volta ao primeiro, e outro Esquerda não sai.
        pressionar(Key.DirectionLeft, 2)
        regra.onNodeWithTag("ajustes:reproducao:qualidade:valor", useUnmergedTree = true).assertTextEquals(primeiro)
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
    }
}
