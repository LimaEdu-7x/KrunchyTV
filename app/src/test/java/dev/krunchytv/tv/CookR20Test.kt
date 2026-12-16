package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.PreferenciasAvaliacao
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR20Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }.comRetomadaPeloProgresso()
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun pressionarAuto(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun pressionarManual(tecla: Key, vezes: Int = 1, avancarMs: Long = 220L) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(avancarMs)
            regra.waitForIdle()
        }
    }

    @Test
    fun r20_a1_bannerCircularUltimoParaPrimeiroAvancaExatamenteUmaVez() {
        val repo = repositorio()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        fun tituloAtualDestaque(): String =
            regra.onNodeWithTag("destaque:titulo").fetchSemanticsNode()
                .config[SemanticsProperties.Text].joinToString("") { it.text }

        val tituloPrimeiro = tituloAtualDestaque()

        // Vai até o botão "Próximo destaque" (Direita 3x) e avança até o último destaque (índice 5).
        pressionarManual(Key.DirectionRight, 3, avancarMs = 120L)
        regra.onNodeWithTag("destaque:proximo").assertIsFocused()
        repeat(5) {
            pressionarManual(Key.DirectionCenter, avancarMs = 120L)
        }
        val tituloUltimo = tituloAtualDestaque()
        assertNotEquals("Deveria estar no último destaque, diferente do primeiro", tituloPrimeiro, tituloUltimo)

        // O carrossel só gira com o foco fora dos botões do destaque: vai para a pílula do menu.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        // 400 ms (pílula) + 8 s (intervalo) + 4 s de espera pela arte, que aqui não chega.
        repeat(126) {
            regra.mainClock.advanceTimeBy(100L)
        }
        regra.waitForIdle()

        // Deve ter avançado EXATAMENTE 1 vez: do último (5) de volta para o primeiro (0), nunca pulando para o 2º.
        assertEquals(
            "Na volta circular último->primeiro deve trocar exatamente 1 vez",
            tituloPrimeiro,
            tituloAtualDestaque(),
        )
    }

    @Test
    fun r20_a3_e_a4_pilulaDevolveFocoContinuarEVoltarNuncaSaiDoApp() {
        val repo = repositorio()
        var saiuDoApp = false
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = { saiuDoApp = true })
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Desce para Continuar assistindo e foca o 2º cartão.
        pressionarAuto(Key.DirectionDown)
        pressionarAuto(Key.DirectionRight)
        val continuarItens = kotlinx.coroutines.runBlocking { repo.continuar() }
        val tagSegundoContinuar = "c:${continuarItens[1].anime.id}"
        regra.onNodeWithTag(tagSegundoContinuar).assertIsFocused()

        // A3: vai para a pílula e volta com Direita -> volta ao MESMO cartão de Continuar (não vai pro banner!).
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagSegundoContinuar).assertIsFocused()

        // A3: vai para a pílula e volta com Voltar -> volta ao MESMO cartão de Continuar.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag(tagSegundoContinuar).assertIsFocused()

        // A4: abre o menu lateral e aperta Voltar -> fecha o menu e devolve foco ao mesmo item sem sair do app.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag(tagSegundoContinuar).assertIsFocused()
        assertFalse("Voltar com menu aberto não pode fechar o app", saiuDoApp)

        // R23-7: Voltar em Continuar abre o menu; Voltar de novo fecha e devolve o foco sem sair do app.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag(tagSegundoContinuar).assertIsFocused()
        assertFalse("Voltar na raiz do Início nunca fecha o app", saiuDoApp)

        // Captura S2_inicio.png com foco na fileira Em alta.
        pressionarAuto(Key.DirectionDown, 1)
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        capturar("r20_S2_inicio")
    }

    @Test
    fun r20_b2_b4_b7_paginaAnimeTemporadasContinuasDetalheEpisodioInfoERodape() {
        val repo = repositorio()
        val eps = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val epsT1 = eps.filter { it.temporada == 1 }
        val primeiroT2 = eps.first { it.temporada == 2 }

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    animeId = "113415",
                    repositorio = repo,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Captura S3_info.png (PainelDetalhesAnime aberto via botão i).
        pressionarAuto(Key.DirectionRight, 3)
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        capturar("r20_S3_info")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()

        // B2: Vai para episódios -> sobe para aba -> seleciona Temporada 1 -> navega continuamente até T2!
        pressionarAuto(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        pressionarAuto(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        pressionarAuto(Key.DirectionLeft)
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:${epsT1.first().id}").assertIsFocused()

        // Avança todos os episódios da T1 até cruzar a divisa para o 1º episódio da T2.
        pressionarAuto(Key.DirectionRight, epsT1.size)
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:${primeiroT2.id}").assertIsFocused()
        // B1: título grande do anime continua visível no topo acima do fade.
        regra.onNodeWithTag("anime:tituloTopo").assertIsDisplayed()
        capturar("r20_S3_temporadas")

        // B4: Baixo foca a descrição do episódio; OK abre o card de detalhe do episódio com TODAS as avaliações.
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ep:desc:${primeiroT2.id}").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:cardDetalhe").assertIsDisplayed()
        regra.onNodeWithText("AniList").assertIsDisplayed()
        regra.onNodeWithText("MyAnimeList").assertIsDisplayed()
        regra.onNodeWithText("IMDb").assertIsDisplayed()
        capturar("r20_S3_ep_detalhe")

        // Voltar fecha o card e devolve foco à descrição.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("ep:cardDetalhe").assertDoesNotExist()
        regra.onNodeWithTag("ep:desc:${primeiroT2.id}").assertIsFocused()

        // B7: Desce até Sobre + rodapé.
        pressionarAuto(Key.DirectionDown, 4)
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag("anime:rodape").assertIsDisplayed()
        capturar("r20_S3_rodape")
    }

    @Test
    fun r20_b4_ajustesSalvaFonteDeAvaliacaoPadrao() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasAvaliacao.salvarFontePadrao(contexto, "AniList")

        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = dev.krunchytv.tv.ui.SecaoAjustes.Avaliacoes,
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:fonte:AniList").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:fonte:Crunchyroll").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        assertEquals("Crunchyroll", PreferenciasAvaliacao.lerFontePadrao(contexto))
        regra.onNodeWithTag("ajustes:fonte:Crunchyroll:check").assertExists()

        // Restaura padrão AniList.
        PreferenciasAvaliacao.salvarFontePadrao(contexto, "AniList")
    }

    @Test
    fun r20_c1_c2_c3_playerEsquerdaDireitaNoPainelEPular90sEProximo() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 0,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Pausa para congelar o tempo enquanto testa os controles.
        pressionarManual(Key.DirectionCenter)

        // C1 / R23-3: Sobe para Info -> Direita para Legendas -> OK abre e entra no painel.
        pressionarManual(Key.DirectionUp)
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        // Ajustes 3: dentro do menu, Esquerda/Direita não trocam de aba.
        pressionarManual(Key.DirectionLeft)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()

        // Sobe além do topo do menu (ajuste temporário e, depois, a aba) -> Direita -> Áudio -> OK abre o painel.
        pressionarManual(Key.DirectionUp)
        pressionarManual(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Audio").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:audio:0").assertIsFocused()
        pressionarManual(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Audio").assertIsFocused()

        // C3: Navega até "Pular 1:30 min" (Direita 3x: Qualidade -> Config -> Pular 1:30 min) e captura S7_botoes.
        pressionarManual(Key.DirectionRight, 3)
        regra.onNodeWithTag("player:pular90").assertIsFocused()
        capturar("r20_S7_botoes")

        // OK em "Pular 1:30 min" avança exatamente 90 s (0:00 -> 1:30).
        // Mapa de foco: o seek entrando na abertura NÃO leva o foco ao Pular com os controles abertos.
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithText("1:30").assertIsDisplayed()
        regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()

        // C2: Volta ao botão "Pular 1:30 min", Direita vai para o ícone SVG de "Próximo episódio" e OK troca para T1 E2.
        regra.onNodeWithTag("player:pular90").requestFocus()
        regra.waitForIdle()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:proximo").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithText("T1 E2", substring = true).assertIsDisplayed()
    }

    @Test
    fun r20_c4_pularAberturaECardProximoNosCreditos() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        // Abre em 45s (dentro da abertura 30..120s).
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 45,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Mapa de foco: com os controles abertos nada puxa o foco sozinho; a barra fica focada.
        regra.onNodeWithTag("player:pularTrecho").assertIsDisplayed()
        regra.onNodeWithText("Pular abertura").assertIsDisplayed()
        regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()
        regra.onNodeWithTag("player:barra").assertIsFocused()
        // Up da barra chega ao botão visível (Pular).
        pressionarManual(Key.DirectionUp)
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
        capturar("r20_S7_pular_abertura")

        // OK pula direto para o fim da abertura (120s = 2:00) e o botão desaparece (com fade-out).
        pressionarManual(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        val tempoDecorrido = regra.onNodeWithTag("player:tempoDecorrido").fetchSemanticsNode()
            .config[SemanticsProperties.Text].joinToString("") { it.text }
        org.junit.Assert.assertTrue("Deveria estar em 2:0x, está em $tempoDecorrido", tempoDecorrido.startsWith("2:0"))
        regra.onNodeWithTag("player:pularTrecho").assertDoesNotExist()
    }

    @Test
    fun r20_c2_cardProximoEpisodioNosCreditos() {
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        regra.mainClock.autoAdvance = false
        // Abre 12 s antes do fim (dentro dos créditos).
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = (ep1.duracaoSeg - 12).coerceAtLeast(0),
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Mapa de foco: com os controles abertos nada puxa o foco sozinho; depois que a
        // interface some (5 s), o card Próximo recebe o foco automático (prioridade sobre o Pular).
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:cardProximo").assertIsDisplayed()
        regra.onNodeWithTag("player:cardProximo").assertIsNotFocused()
        regra.mainClock.advanceTimeBy(5_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:cardProximo").assertIsFocused()
        capturar("r20_S7_proximo")
    }
}
