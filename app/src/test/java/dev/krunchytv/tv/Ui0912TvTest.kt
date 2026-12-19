package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.ItemHistoricoEpisodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.delay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912TvTest {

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

    // T1: retomada chega antes dos episódios; a chegada posterior da temporada vizinha não pode resetar o scroll.
    @Test
    fun t1_abrirAnimeComCarregamentoGradualECacheMantemFileiraNoEpisodioAContinuar() {
        val base = repositorio()
        val t1 = (1..20).map { n ->
            Episodio(
                id = "ep-$n",
                animeId = "113415",
                temporada = 1,
                numero = n,
                titulo = "Episódio $n",
                duracaoSeg = 1440,
                miniatura = "",
                progressoSeg = 0,
                vistoEm = null,
            )
        }
        val t2 = (1..10).map { n ->
            Episodio("t2-e$n", "113415", 2, n, "T2 E$n", 1440, "")
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(
                Temporada(1, "Temporada 1", 20),
                Temporada(2, "Temporada 2", 10),
            )
            override suspend fun episodios(animeId: String) = t1
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                delay(if (temporada == 1) 80L else 180L)
                return if (temporada == 1) t1 else t2
            }
            override suspend fun retomada(animeId: String): Retomada {
                delay(60L)
                return Retomada("ep-5", 1, 5, false)
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()

        // E5 fica em foco visual inicial depois de T1, T2 e retomada chegarem em momentos diferentes.
        regra.onNodeWithTag("ep:ep-5").assertIsDisplayed()
        regra.onNodeWithTag("ep:ep-1").assertDoesNotExist()
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/t1_retoma_e5.png")
    }

    // T3: Player > Configurações > Qualidade abre já com a opção atual focada após o Crossfade.
    @Test
    fun t3_playerConfiguracoesQualidadeAbreFocadoNaOpcaoAtual() {
        val base = repositorio()
        val controle = ControleFaixasPlayerFalso(
            qualidadesDisponiveis = listOf("Automática", "1080p", "720p"),
            qualidadeInicial = "1080p",
        )
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = base,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controle,
                )
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        pressionar(Key.DirectionUp)
        repeat(6) {
            if (runCatching { regra.onNodeWithTag("player:aba:Configuracoes").assertIsFocused(); true }.getOrDefault(false).not()) {
                pressionar(Key.DirectionRight)
            }
        }
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:config:qualidade").assertIsFocused()

        // Abre Qualidade por dentro de Configurações -> "1080p" (índice 1) vem focado sem precisar apertar Baixo.
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:qualidade:1").assertIsFocused()
    }

    // T10: Em Minha área com Continuar e Minha lista cheios, carregar Histórico sob demanda e depois subir
    // a partir de Minhas listas alcança a fileira Histórico e o título "Histórico" para abrir TelaHistorico.
    @Test
    fun t10_minhaAreaComExtrasSobDemandaAlcancaFileiraETituloHistoricoAoSubirDeMinhasListas() {
        val base = repositorio()
        val a1 = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val aHist = a1.copy(id = "hist-1", titulo = "Anime Histórico")
        val epCont = Episodio("ep-cont", a1.id, 1, 1, "Ep 1", 1440, "", 300)
        val epHist = Episodio("ep-h1", aHist.id, 1, 2, "Ep Hist", 1440, "", 500, vistoEm = "2026-12-18")
        val repo = object : Repositorio by base {
            override suspend fun continuar() = listOf(Continuar(a1, epCont))
            override suspend fun minhaLista(): List<Anime> = listOf(a1)
            override suspend fun historico(pagina: Int): List<Anime> {
                delay(1000L)
                return if (pagina == 1) listOf(aHist) else emptyList()
            }
            override suspend fun crunchylistas(): List<Fileira> {
                delay(1000L)
                return emptyList()
            }
            override suspend fun historicoEpisodios(pagina: Int) = if (pagina == 1) {
                listOf(ItemHistoricoEpisodio(aHist, epHist, epHist.vistoEm))
            } else emptyList()
        }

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

        // Continuar -> Baixo vai para Minha lista (dispara extras sob demanda) -> Baixo cai em Minhas listas antes dos extras chegarem.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("a:minha_lista:${a1.id}").assertIsFocused()
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()

        // Extras (Histórico) chegam e entram acima de Minhas listas.
        regra.mainClock.advanceTimeBy(1200L)
        regra.waitForIdle()

        // Cima a partir de Minhas listas DEVE subir para a fileira Histórico (não pular para Minha lista),
        // e outro Cima foca titulo:historico -> OK abre TelaHistorico.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("a:historico:${aHist.id}").assertIsFocused()
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("titulo:historico").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("historico:tela").assertIsDisplayed()
    }
}
