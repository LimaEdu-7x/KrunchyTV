package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.PreferenciasPlayer
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR18Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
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

    private class RepoEpisodioSemDescricao(
        private val base: Repositorio,
    ) : Repositorio by base {
        override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
        override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
        override suspend fun episodios(animeId: String): List<Episodio> {
            return base.episodios(animeId).map { it.copy(sinopse = null) }
        }
    }

    @Test
    fun r18_1_pilulaDevolveFocoAoMesmoCartaoComDireitaEBaixo_eCapturaContorno() {
        val repo = repositorio()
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
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Desce até a fileira "Em alta" pela tag e vai até o 3º cartão (cartão do meio).
        val primeiraFileira = kotlinx.coroutines.runBlocking { repo.fileirasInicio() }.first()
        regra.descerAteFocar("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}")
        pressionarAuto(Key.DirectionRight, 2)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        // Captura S2_contorno.png (pôster focado com contorno branco 3 dp + folga 3 dp).
        capturar("r18_S2_contorno")

        val tagTerceiro = "a:${primeiraFileira.id}:${primeiraFileira.animes[2].id}"
        regra.onNodeWithTag(tagTerceiro).assertIsFocused()

        // Vai para a pílula do topo e aperta Direita -> deve voltar ao MESMO cartão.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagTerceiro).assertIsFocused()

        // Volta para a pílula e aperta Baixo -> deve voltar ao MESMO cartão.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag(tagTerceiro).assertIsFocused()
    }

    @Test
    fun r18_2_e_3_paginaAnimeTemporadaContornoECardProprioSinopse() {
        val repo = repositorio()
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

        // R18-3: Sobe para a sinopse e aperta OK -> abre CardSinopseAnime (separado de anime:detalhes).
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("anime:sinopse").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(350L)
        regra.waitForIdle()

        regra.onNodeWithTag("anime:sinopseCard").assertIsDisplayed()
        regra.onNodeWithTag("anime:detalhes").assertDoesNotExist()
        capturar("r18_S3_sinopse")

        // Voltar fecha o card de sinopse e devolve o foco para a sinopse.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:sinopseCard").assertDoesNotExist()
        regra.onNodeWithTag("anime:sinopse").assertIsFocused()

        // R18-2: Desce para botões -> episódios -> sobe para aba Temporada 2 -> Esquerda para Temporada 1.
        pressionarAuto(Key.DirectionDown, 2)
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        pressionarAuto(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        capturar("r18_S3_temporada_focada")
    }

    @Test
    fun r18_4_playerInfoComDescricaoDoEpisodio() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e2",
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        pressionarManual(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:painelAba").assertIsDisplayed()
        regra.onNodeWithText("Temporada 1, Episódio 2", substring = true).assertIsDisplayed()
        capturar("r18_S7_info")
    }

    @Test
    fun r18_4_playerInfoSemDescricaoMostraAvisoPadraoENuncaSinopseDoAnime() {
        val repoBase = repositorio()
        val anime = kotlinx.coroutines.runBlocking { repoBase.anime("113415") }
        val repoSemDesc = RepoEpisodioSemDescricao(repoBase)

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repoSemDesc,
                    animeId = "113415",
                    episodioId = "113415-t1e2",
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        pressionarManual(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithText("Este episódio não tem descrição.").assertIsDisplayed()
        regra.onNodeWithText(anime.sinopse).assertDoesNotExist()
        capturar("r18_S7_info_sem_descricao")
    }

    @Test
    fun r18_5_7_8_playerPaineisFocaveisQualidadeConfigEPuloSalvo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasPlayer.salvarAvancarSeg(contexto, 10)
        PreferenciasPlayer.salvarRetrocederSeg(contexto, 10)

        val repo = repositorio()
        val controleFaixas = ControleFaixasPlayerFalso(
            infoReproducao = InfoReproducaoPlayer(
                resolucao = "1920x1080",
                taxaBits = "6,4 Mbps",
                codec = "H.264 / AAC",
                quadrosPerdidos = "0",
                buffer = "18 s",
            ),
        )
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controleFaixas,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // R18-5 / R23-3: Sobe para Info -> Direita para Legendas -> OK abre e entra na lista vertical -> OK escolhe.
        pressionarManual(Key.DirectionUp)
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0").assertIsFocused()
        // O RepositorioFalso não traz legendas: o menu mostra "Desativadas" marcada e um texto.
        regra.onNodeWithTag("player:legenda:vazio").assertExists()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:legenda:0:check").assertExists()
        capturar("r18_S7_legendas")

        // Sobe de volta à aba Legendas -> Direita para Áudio -> Direita para Qualidade -> escolhe 1080p.
        pressionarManual(Key.DirectionUp, 2)
        regra.onNodeWithTag("player:aba:Legendas").assertIsFocused()
        pressionarManual(Key.DirectionRight, 2)
        regra.onNodeWithTag("player:aba:Qualidade").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:qualidade:0").assertIsFocused()
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("player:qualidade:1").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        assertEquals("1080p", controleFaixas.qualidadeAtual)
        regra.onNodeWithTag("player:qualidade:1:check").assertExists()
        capturar("r18_S7_qualidade")

        // Sobe à aba Qualidade -> Direita para Configurações (engrenagem).
        pressionarManual(Key.DirectionUp, 2)
        regra.onNodeWithTag("player:aba:Qualidade").assertIsFocused()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()

        // Desce (ajuste da legenda) -> Avançar -> Direita para 15s -> OK salva 15s.
        pressionarManual(Key.DirectionDown, 2)
        regra.onNodeWithTag("player:config:avancar:10").assertIsFocused()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:config:avancar:15").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        assertEquals(15, PreferenciasPlayer.lerAvancarSeg(contexto))

        // Desce para Retroceder -> Direita 2x para 30s -> OK salva 30s.
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("player:config:retroceder:10").assertIsFocused()
        pressionarManual(Key.DirectionRight, 2)
        regra.onNodeWithTag("player:config:retroceder:30").assertIsFocused()
        pressionarManual(Key.DirectionCenter)
        assertEquals(30, PreferenciasPlayer.lerRetrocederSeg(contexto))
        capturar("r18_S7_config")

        // Fecha painel com Voltar -> foca a aba Configurações -> Baixo vai à barra -> pausa -> testa Direita (+15s) e Esquerda (-30s).
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused()
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("player:barra").assertIsFocused()
        // Pausa para congelar o relógio de reprodução durante a verificação exata dos saltos.
        pressionarManual(Key.DirectionCenter)
        // Zera se já havia algum segundo rodado e testa +15s / +15s / -30s.
        pressionarManual(Key.DirectionLeft, 3)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:00")
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:15")
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:30")
        pressionarManual(Key.DirectionLeft)
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:00")
    }

    @Test
    fun r18_6_playerPausaEVoltarEscondeTudoDepoisSai() {
        val repo = repositorio()
        var saiuDoPlayer = false
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                BackHandler {
                    saiuDoPlayer = true
                }
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e2",
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // OK na barra pausa e mostra símbolo de pausa grande à direita acima da barra.
        pressionarManual(Key.DirectionCenter)
        regra.onNodeWithTag("player:pausa").assertIsDisplayed()
        capturar("r18_S7_pausa")

        // Voltar esconde tudo (controles, título e pausa) sem sair do player.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(50L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(350L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:controles").assertDoesNotExist()
        regra.onNodeWithTag("player:pausa").assertDoesNotExist()
        assertTrue("Primeiro Voltar não deve sair do player", !saiuDoPlayer)

        // Qualquer tecla mostra tudo de novo (inclusive pausa).
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("player:controles").assertIsDisplayed()
        regra.onNodeWithTag("player:pausa").assertIsDisplayed()

        // Voltar esconde de novo; segundo Voltar com tudo escondido sai do player.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(50L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(350L)
        regra.waitForIdle()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        assertTrue("Segundo Voltar com tudo escondido deve sair do player", saiuDoPlayer)
    }
}
