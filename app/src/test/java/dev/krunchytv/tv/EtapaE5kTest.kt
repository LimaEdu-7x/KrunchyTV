package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaE5kTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun configurarAmbiente() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(contexto)
                .coroutineContext(Dispatchers.Unconfined)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarImageLoader() {
        SingletonImageLoader.reset()
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun capturarE5k(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5k").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    private fun criarRepositorioE5k(dublagemVerificada: Boolean? = true): Pair<Repositorio, Anime> {
        val animeSemAno = Anime(
            id = "e5k-anime",
            titulo = "Crônicas do Mar Infinito",
            sinopse = "Uma jornada épica por mares desconhecidos em busca de um tesouro lendário que mudou o destino do mundo.",
            ano = 0,
            generos = listOf("aventura", "acao"),
            classificacao = "14",
            dublado = dublagemVerificada == true,
            episodioNovo = false,
            poster = "file:///android_asset/img/poster/101922.webp",
            paisagem = "file:///android_asset/img/paisagem/101922.webp",
            audios = listOf("Japonês", "pt-BR"),
            legendas = if (dublagemVerificada == true) listOf("pt-BR", "en-US") else emptyList(),
            dublagemPtBrVerificada = dublagemVerificada,
        )
        val animeSecundario = Anime(
            id = "e5k-anime-2",
            titulo = "Lâmina do Crepúsculo",
            sinopse = "Guerreiros protegem a fronteira sob um céu eterno.",
            ano = 0,
            generos = listOf("acao"),
            classificacao = "16",
            dublado = false,
            episodioNovo = true,
            poster = "file:///android_asset/img/poster/105310.webp",
            paisagem = "file:///android_asset/img/paisagem/105310.webp",
        )
        val episodios = buildList {
            for (temp in 1..15) {
                val baseNum = (temp - 1) * 30 + 1
                add(
                    Episodio(
                        id = "ep-t$temp-$baseNum",
                        animeId = animeSemAno.id,
                        temporada = temp,
                        numero = baseNum,
                        titulo = "Abertura da Temporada $temp",
                        duracaoSeg = 1440,
                        miniatura = "file:///android_asset/img/episodio/1-t1e1.webp",
                        progressoSeg = 0,
                    ),
                )
                if (temp == 15) {
                    add(
                        Episodio(
                            id = "ep-t15-425",
                            animeId = animeSemAno.id,
                            temporada = 15,
                            numero = 425,
                            titulo = "O Despertar da Maré",
                            duracaoSeg = 1440,
                            miniatura = "file:///android_asset/img/episodio/1-t1e2.webp",
                            progressoSeg = 720,
                        ),
                    )
                    add(
                        Episodio(
                            id = "ep-t15-426",
                            animeId = animeSemAno.id,
                            temporada = 15,
                            numero = 426,
                            titulo = "Além do Horizonte",
                            duracaoSeg = 1440,
                            miniatura = "file:///android_asset/img/episodio/1-t1e3.webp",
                            progressoSeg = 0,
                        ),
                    )
                }
            }
        }
        val generos = listOf(
            Genero("aventura", "Aventura", "file:///android_asset/img/paisagem/101922.webp"),
            Genero("acao", "Ação", "file:///android_asset/img/paisagem/105310.webp"),
        )
        val repo = object : Repositorio {
            override suspend fun continuar(): List<Continuar> = emptyList()
            override suspend fun fileirasInicio(): List<Fileira> = listOf(
                Fileira("populares", "Populares", listOf(animeSemAno, animeSecundario)),
            )
            override suspend fun generos(): List<Genero> = generos
            override suspend fun animesDoGenero(id: String): List<Anime> = listOf(animeSemAno, animeSecundario)
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas(): List<Fileira> = emptyList()
            override suspend fun anime(id: String): Anime = if (id == animeSecundario.id) animeSecundario else animeSemAno
            override suspend fun episodios(animeId: String): List<Episodio> = episodios
            override suspend fun buscar(texto: String): List<Anime> = listOf(animeSemAno, animeSecundario)
        }
        return repo.comRetomadaPeloProgresso() to animeSemAno
    }

    @Test
    fun e5k_inicioAnoZeroSemSeparadorEPaisagemWide() {
        val (repo, animeSemAno) = criarRepositorioE5k()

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

        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Arte wide 16:9 carregada no destaque.
        val arteUrl = regra.onNodeWithTag("destaque:arte")
            .fetchSemanticsNode()
            .config[ChaveArteDestaque]
        assertEquals(animeSemAno.paisagem, arteUrl)

        // Ano 0 escondido sem separador "·" sobrando.
        assertTrue(
            "Não deve exibir '0 ·' no banner do Início",
            regra.onAllNodesWithText("0 ·", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithText("Dublado e legendado", substring = true).assertIsDisplayed()

        capturarE5k("inicio")
    }

    @Test
    fun e5k_inicioSemProvaDeIdiomaOmiteRotulos() {
        val (repo) = criarRepositorioE5k(dublagemVerificada = null)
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
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        assertTrue(regra.onAllNodesWithText("Dublado", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(regra.onAllNodesWithText("Legendado", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(regra.onAllNodesWithText("Legendas em português", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun e5k_animeAnoZeroETemporadaEmAndamento() {
        val (repo, animeSemAno) = criarRepositorioE5k()

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = animeSemAno.id,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }

        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Arte wide 16:9 carregada no herói da página do anime.
        val arteUrl = regra.onNodeWithTag("anime:arte")
            .fetchSemanticsNode()
            .config[ChaveArteDestaque]
        assertEquals(animeSemAno.paisagem, arteUrl)

        // Botão principal mostra o episódio em andamento da temporada 15 e está em foco.
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        regra.onNodeWithText("Continuar T15 E425").assertIsDisplayed()

        // Ano 0 não aparece na linha de dados do topo.
        assertTrue(
            "Não deve exibir '0' como ano na linha de dados do topo",
            regra.onAllNodesWithText("0 ·", substring = true).fetchSemanticsNodes().isEmpty(),
        )

        capturarE5k("anime")

        // Ao descer para episódios, o foco cai direto em T15 E425 e a aba Temporada 15 está ativa e visível.
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(750L)
        regra.waitForIdle()

        regra.onNodeWithTag("ep:ep-t15-425").assertIsFocused()
        regra.onNodeWithTag("temporada:Temporada 15")
            .assertIsSelected()
            .assertIsDisplayed()

        // Em Sobre/Informações, Lançamento não deve aparecer quando ano == 0.
        assertTrue(
            "Não deve exibir 'Lançamento' quando anime.ano == 0",
            regra.onAllNodesWithText("Lançamento").fetchSemanticsNodes().isEmpty(),
        )

        capturarE5k("anime_episodios")
    }
}
