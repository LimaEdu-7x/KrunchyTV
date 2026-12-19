package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.OpcaoPopupVidro
import dev.krunchytv.tv.ui.PopupOpcoesVidro
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912Lote2Test {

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
        regra.mainClock.advanceTimeBy(260L)
        regra.waitForIdle()
    }

    // -------------------------------------------------------------------------
    // Item 1: Foco ao fechar confirmação de limpar histórico volta à origem.
    // -------------------------------------------------------------------------

    @Test
    fun item1_confirmarLimparHistoricoAoCancelarDevolveFocoAoBotaoLimpar() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Desce até o botão "Limpar histórico".
        repeat(8) {
            val focado = runCatching {
                try {
            regra.onNodeWithTag("acao:minhaArea:acoes:limparHistorico").assertIsFocused()
        } catch (e: AssertionError) {
            val focado = regra.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
                .joinToString { it.config.toString() }
            throw AssertionError("Foco atual apos voltar: [$focado]", e)
        }
                true
            }.getOrDefault(false)
            if (!focado) {
                val emListas = runCatching {
                    regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()
                    true
                }.getOrDefault(false)
                pressionar(if (emListas) Key.DirectionRight else Key.DirectionDown)
            }
        }
        try {
            regra.onNodeWithTag("acao:minhaArea:acoes:limparHistorico").assertIsFocused()
        } catch (e: AssertionError) {
            val focado = regra.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
                .joinToString { it.config.toString() }
            throw AssertionError("Foco atual antes de abrir: [$focado]", e)
        }

        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("historico:confirmar").assertIsDisplayed()
        regra.onNodeWithTag("historico:cancelar").assertIsFocused()

        // Cancela e verifica que o foco volta exatamente ao botão de origem.
        voltar()
        var t = 0L
        while (t < 400L) {
            regra.mainClock.advanceTimeBy(16L)
            regra.waitForIdle()
            t += 16L
        }
        try {
            regra.onNodeWithTag("acao:minhaArea:acoes:limparHistorico").assertIsFocused()
        } catch (e: AssertionError) {
            val focado = regra.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
                .joinToString { it.config.toString() }
            throw AssertionError("Foco atual apos voltar: [$focado]", e)
        }
    }

    // -------------------------------------------------------------------------
    // Item 2: Card de informações do anime rola suavemente com barra fina proporcional e fecha animado.
    // -------------------------------------------------------------------------

    @Test
    fun item2_cardInformacoesRolaComBarraFinaESinopseFechaComAnimacao() {
        val base = repositorio()
        val sinopseLonga = List(18) { "Parágrafo ${it + 1} de sinopse longa para testar rolagem suave e barra fina." }.joinToString("\n\n")
        val repoLongo = object : Repositorio by base {
            override suspend fun anime(id: String): Anime = base.anime(id).copy(sinopse = sinopseLonga)
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repoLongo,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Abre o Card de informações pelo botão detalhes.
        pressionar(Key.DirectionRight, vezes = 2)
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        regra.onNodeWithTag("anime:detalhes:barra").assertExists()

        // Rola por passos de 36 dp / 260 ms e fecha com Voltar (saída 160 ms).
        pressionar(Key.DirectionDown, vezes = 3)
        voltar()
        regra.mainClock.advanceTimeBy(260L)
        regra.waitForIdle()
        assertTrue(regra.onAllNodesWithTag("anime:detalhes").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
    }

    // -------------------------------------------------------------------------
    // Item 3: PopupOpcoesVidro (opções >= 56 dp, altura <= 70%, saída animada) + Ajustes foco na opção atual.
    // -------------------------------------------------------------------------

    @Test
    fun item3_popupOpcoesVidroTemAlturaMinimaELimite70PorcentoESaidaAnimada() {
        var alturaMinima56Px = 0f
        var alturaMax70Px = 0f
        var fechou = false

        regra.mainClock.autoAdvance = false
        regra.setContent {
            val dens = LocalDensity.current
            alturaMinima56Px = with(dens) { 56.dp.toPx() }
            alturaMax70Px = with(dens) { (540 * 0.70f).dp.toPx() }
            KrunchyTVTheme {
                var aberto by remember { mutableStateOf(true) }
                val foco = remember { FocusRequester() }
                if (aberto) {
                    androidx.compose.runtime.LaunchedEffect(Unit) { foco.requestFocus() }
                    PopupOpcoesVidro(
                        titulo = "Muitas opções",
                        opcoes = (1..12).map { i -> OpcaoPopupVidro("op$i", "Opção $i") {} },
                        focoInicial = foco,
                        aoFechar = {
                            fechou = true
                            aberto = false
                        },
                    )
                }
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        val boundsPopup = regra.onNodeWithTag("popup:opcoes").fetchSemanticsNode().boundsInRoot
        val boundsItem = regra.onNodeWithTag("popup:opcoes:item:op1").fetchSemanticsNode().boundsInRoot
        assertTrue("Opção deve ter altura >= 56 dp (foi ${boundsItem.height}px, min=$alturaMinima56Px)", boundsItem.height >= alturaMinima56Px - 1f)
        assertTrue("Popup não pode passar de 70% da tela (foi ${boundsPopup.height}px, max=$alturaMax70Px)", boundsPopup.height <= alturaMax70Px + 2f)

        // Inicia saída com Voltar: durante os primeiros 80 ms ainda está animando (não fechou de imediato).
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(60L)
        regra.waitForIdle()
        assertFalse("Saída animada de 160 ms deve segurar fechamento durante a animação", fechou)

        // Após 160 ms, conclui a saída e chama aoFechar.
        regra.mainClock.advanceTimeBy(180L)
        regra.waitForIdle()
        assertTrue("Popup deve fechar ao fim da animação de saída", fechou)
    }

    @Test
    fun item3_ajustesSubmenuIdiomaFocaOpcaoAtualSelecionada() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val idiomas = PreferenciasApp.idiomasLegendaDisponiveis
        val alvoIdx = (idiomas.size - 1).coerceAtLeast(1)
        PreferenciasApp.salvarIdiomaLegenda(contexto, idiomas[alvoIdx])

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

        // Entra em "Idioma de legenda preferido" e confirma foco na opção atual (alvoIdx).
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:idioma:lista").assertIsDisplayed()
        regra.onNodeWithTag("ajustes:idioma:opcao:$alvoIdx").assertIsFocused()
    }
}
