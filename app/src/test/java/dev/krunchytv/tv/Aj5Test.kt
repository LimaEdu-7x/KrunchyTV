package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.App
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.TipoTrechoPular
import dev.krunchytv.tv.dados.TrechoPular
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.contadorComposicaoCartaoAnime
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Ajustes 5, etapa 2/3: P2 fades, P3 Próximo menor/12 s/desce, P4 pílula fixa e
 * P5 transição de páginas. Capturas em build/stills/aj5/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj5Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj5").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun repoFalso(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }.comRetomadaPeloProgresso()
    }

    /** Dois episódios com abertura e créditos, para o card Próximo e o Pular créditos. */
    private fun repoComDoisEpisodios(): Repositorio {
        val anime = Anime(
            id = "tempo-anime",
            titulo = "Tempo na Tela",
            sinopse = "Teste.",
            ano = 2024,
            generos = listOf("acao"),
            classificacao = "14",
            dublado = true,
            episodioNovo = false,
            poster = "file:///android_asset/img/poster/101922.webp",
            paisagem = "file:///android_asset/img/paisagem/101922.webp",
        )
        fun ep(numero: Int) = Episodio(
            id = "tempo-ep$numero",
            animeId = anime.id,
            temporada = 1,
            numero = numero,
            titulo = "Episódio $numero",
            duracaoSeg = 1440,
            miniatura = "file:///android_asset/img/episodio/1-t1e1.webp",
            trechosPular = listOf(
                TrechoPular(TipoTrechoPular.Abertura, inicioSeg = 30, fimSeg = 120),
                TrechoPular(TipoTrechoPular.Creditos, inicioSeg = 1300, fimSeg = 1390),
            ),
        )
        val eps = listOf(ep(1), ep(2))
        return object : Repositorio {
            override suspend fun continuar() = emptyList<Continuar>()
            override suspend fun fileirasInicio() = emptyList<Fileira>()
            override suspend fun generos() = emptyList<Genero>()
            override suspend fun animesDoGenero(id: String) = emptyList<Anime>()
            override suspend fun minhaLista() = emptyList<Anime>()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas() = emptyList<Fileira>()
            override suspend fun anime(id: String) = anime
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String) = eps
            override suspend fun buscar(texto: String) = emptyList<Anime>()
        }
    }

    private fun montarPlayer(posicaoInicialSeg: Int) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repoComDoisEpisodios(),
                    animeId = "tempo-anime",
                    episodioId = "tempo-ep1",
                    posicaoInicialSeg = posicaoInicialSeg,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    // P3: Próximo 25% menor (largura <= 260 dp); ambos permanecem enquanto os créditos estão ativos.
    @Test
    fun proximoMenorMantemPosicaoEnquantoPularCreditosFicaVisivel() {
        dev.krunchytv.tv.ui.PreferenciasApp.salvarPularAberturaAuto(regra.activity, false)
        montarPlayer(1310)
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        val antes = regra.onNodeWithTag("player:cardProximo").getBoundsInRoot()
        val larguraAntes = antes.right.value - antes.left.value
        assertTrue(
            "Próximo devia ter no máximo 260 dp de largura, tem $larguraAntes",
            larguraAntes <= 260f,
        )
        // Os controles abertos ao entrar congelam os botões (v0.9.6): só depois de sumirem o tempo corre.
        regra.mainClock.advanceTimeBy(5_000L)
        regra.waitForIdle()
        // A contagem automática termina, mas o botão manual permanece durante os créditos.
        regra.mainClock.advanceTimeBy(5_200L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        val depois = regra.onNodeWithTag("player:cardProximo").getBoundsInRoot()
        assertTrue(
            "Pular continua ocupando a posição abaixo do cartão Próximo " +
                "(antes=${antes.bottom.value}, depois=${depois.bottom.value})",
            depois.bottom.value >= antes.bottom.value + 50f,
        )
        capturar("proximo_com_pular_persistente")
    }

    // P3: o card fica 12 s (antes 8 s) e só some depois, com fade.
    @Test
    fun proximoFica12sNaTela() {
        montarPlayer(1310)
        regra.mainClock.advanceTimeBy(5_000L) // controles abertos congelam o tempo
        regra.mainClock.advanceTimeBy(8_600L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:cardProximo").assertExists()
        regra.mainClock.advanceTimeBy(4_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:cardProximo").assertDoesNotExist()
    }

    // P4: pílula com cor de fundo fixa (sem a camada de vidro fosco).
    @Test
    fun pilulaComCorFixa() {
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
        regra.onNodeWithTag("menu:pilula").assertExists()
        assertTrue(
            "A camada fosca não pode existir",
            regra.onAllNodesWithTag("menu:pilula:fosco").fetchSemanticsNodes().isEmpty(),
        )
        capturar("pilula_fixa")
    }

    // P5: transição entre páginas com fade curto (captura no meio do fade).
    @Test
    fun transicaoEntrePaginasComFade() {
        val repo = repoFalso()
        val fileira = kotlinx.coroutines.runBlocking { repo.fileirasInicio() }.first()
        val anime = fileira.animes.first()
        val tagPoster = "a:${fileira.id}:${anime.id}"
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.descerAteFocar(tagPoster, maxPassos = 8)

        // Troca de página (Início -> anime) e captura no meio do fade de 150 ms.
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(60L)
        capturar("fade_transicao")

        // O fade termina e a página nova fica utilizável.
        regra.mainClock.autoAdvance = true
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("botao:principal").assertIsDisplayed()
    }

    private fun anotar(linha: String) {
        val pasta = File("build/medicoes").canonicalFile
        pasta.mkdirs()
        File(pasta, "aj5.txt").appendText(linha + "\n")
    }

    private fun comporAnimeComEpisodios() {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
    }

    // R1: mede o custo (ms de CPU e composições de card) da troca de temporada.
    @Test
    fun medirTrocaDeTemporada() {
        comporAnimeComEpisodios()
        regra.onNodeWithTag("temporada:Temporada 2").requestFocus()
        regra.waitForIdle()

        val composicoesAntes = contadorComposicaoCartaoAnime
        val inicio = System.nanoTime()
        regra.onNodeWithTag("temporada:Temporada 2").performKeyInput { pressKey(Key.DirectionCenter) }
        repeat(14) {
            regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
        }
        val msAnimacao = (System.nanoTime() - inicio) / 1_000_000
        repeat(6) {
            regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
        }
        val msTotal = (System.nanoTime() - inicio) / 1_000_000
        val composicoes = contadorComposicaoCartaoAnime - composicoesAntes
        anotar("Troca de temporada: animacao=$msAnimacao ms, total=$msTotal ms, $composicoes composicoes de cartao")
        capturar("troca_temporada")

        assertTrue("troca de temporada deve ser leve (composicoes=$composicoes)", composicoes <= 40)
    }

    // R3: indicador de temporadas redesenhado (chevron Material Symbols), sem cobrir o texto.
    @Test
    fun capturaIndicadorDeTemporadas() {
        val base = repoFalso()
        val muitos = object : dev.krunchytv.tv.dados.Repositorio by base {
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String): List<dev.krunchytv.tv.dados.Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..12).flatMap { temp ->
                    (1..4).map { num ->
                        modelo.copy(id = "$animeId-t${temp}e$num", temporada = temp, numero = num)
                    }
                }
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = muitos, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        regra.onNodeWithTag("temporadas:mais").assertExists()
        // Nenhum texto de temporada pode estar embaixo do indicador.
        val indicador = regra.onNodeWithTag("temporadas:mais").fetchSemanticsNode().boundsInRoot
        val abas = regra.onAllNodesWithText("Temporada", substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertTrue(
            "abas sob o indicador: ${abas.filter { it.boundsInRoot.overlaps(indicador) }.map { it.boundsInRoot }}",
            abas.none { it.boundsInRoot.overlaps(indicador) },
        )
        capturar("indicador_temporadas")
    }
}
