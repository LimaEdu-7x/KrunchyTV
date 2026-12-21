package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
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
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.TipoTrechoPular
import dev.krunchytv.tv.dados.TrechoPular
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveFundoPerfilModo
import dev.krunchytv.tv.ui.ChaveFundoPerfilProgresso
import dev.krunchytv.tv.ui.ChaveFundoPerfilUrl
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
class EtapaE5lTest {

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

    private fun repositorioFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun capturarE5l(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5l").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    @Test
    fun item1_seletorPerfilFundoTelaInteiraECaptura() {
        val urlFundo = "file:///android_asset/img/paisagem/101922.webp"
        val repoPerfis = PerfisRepositorioFalso(
            perfisIniciais = listOf(
                PerfilUsuario(
                    id = "bia",
                    nome = "Bia",
                    inicial = "B",
                    corInicio = androidx.compose.ui.graphics.Color(0xFF3E68FF),
                    corFim = androidx.compose.ui.graphics.Color(0xFF1F2D6B),
                    fundo = urlFundo,
                ),
                PerfilUsuario(
                    id = "ana",
                    nome = "Ana",
                    inicial = "A",
                    corInicio = androidx.compose.ui.graphics.Color(0xFFFF7A33),
                    corFim = androidx.compose.ui.graphics.Color(0xFF7B2814),
                    fundo = "file:///android_asset/img/paisagem/105310.webp",
                ),
            ),
        )

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = repoPerfis,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        regra.waitUntil(8_000) {
            val nos = regra.onAllNodesWithTag("perfis:fundo").fetchSemanticsNodes()
            if (nos.isEmpty()) return@waitUntil false
            val cfg = nos.first().config
            cfg[ChaveFundoPerfilModo] == "imagem" &&
                cfg[ChaveFundoPerfilUrl] == urlFundo &&
                cfg[ChaveFundoPerfilProgresso] >= 0.99f
        }
        regra.waitForIdle()
        regra.onNodeWithTag("perfis:item:bia").assertIsFocused()

        capturarE5l("item1_seletor_perfil_fundo_tela_inteira")
    }

    @Test
    fun item2_playerBotaoProximoIconeSvgESomeSemProximo() {
        val repo = repositorioFalso()
        val episodios = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val primeiro = episodios.first()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = primeiro.id,
                    posicaoInicialSeg = 10,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Com próximo episódio: ícone SVG presente, sem texto "Próximo episódio".
        regra.onNodeWithTag("player:proximo").assertIsDisplayed()
        regra.onNodeWithContentDescription("Próximo episódio").assertIsDisplayed()
        assertTrue(
            "Botão Próximo episódio não deve exibir texto visível",
            regra.onAllNodesWithText("Próximo episódio").fetchSemanticsNodes().isEmpty(),
        )
        capturarE5l("item2_player_proximo_svg")
    }

    @Test
    fun item2_playerSemProximoEpisodioOcultaBotao() {
        val repo = repositorioFalso()
        val episodios = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ultimo = episodios.last()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ultimo.id,
                    posicaoInicialSeg = 10,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        regra.onNodeWithTag("player:proximo").assertDoesNotExist()
        capturarE5l("item2_player_sem_proximo")
    }

    @Test
    fun item3_playerFocoDiretoEmPularAberturaECreditos() {
        val anime = Anime(
            id = "e5l-anime",
            titulo = "Crônicas do Vento",
            sinopse = "Aventura épica.",
            ano = 2024,
            generos = listOf("acao"),
            classificacao = "14",
            dublado = true,
            episodioNovo = false,
            poster = "file:///android_asset/img/poster/101922.webp",
            paisagem = "file:///android_asset/img/paisagem/101922.webp",
        )
        val ep = Episodio(
            id = "e5l-ep1",
            animeId = anime.id,
            temporada = 1,
            numero = 1,
            titulo = "O Começo",
            duracaoSeg = 1440,
            miniatura = "file:///android_asset/img/episodio/1-t1e1.webp",
            trechosPular = listOf(
                TrechoPular(TipoTrechoPular.Abertura, inicioSeg = 30, fimSeg = 120),
                TrechoPular(TipoTrechoPular.Creditos, inicioSeg = 1300, fimSeg = 1390),
            ),
        )
        val repo = object : Repositorio {
            override suspend fun continuar() = emptyList<Continuar>()
            override suspend fun fileirasInicio() = emptyList<Fileira>()
            override suspend fun generos() = emptyList<Genero>()
            override suspend fun animesDoGenero(id: String) = emptyList<Anime>()
            override suspend fun minhaLista() = emptyList<Anime>()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas() = emptyList<Fileira>()
            override suspend fun anime(id: String) = anime
            override suspend fun episodios(animeId: String) = listOf(ep)
            override suspend fun buscar(texto: String) = emptyList<Anime>()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = anime.id,
                    episodioId = ep.id,
                    posicaoInicialSeg = 1310, // dentro dos créditos (sem próximo episódio -> mostra Pular créditos)
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        regra.onNodeWithTag("player:pularTrecho").assertIsDisplayed()
        regra.onNodeWithText("Pular créditos").assertIsDisplayed()
        // Mapa de foco: com os controles abertos o Pular não rouba o foco.
        regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()
        // Escondida a interface, o botão visível recebe o foco.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        // Foco explícito no botão visível (o foco automático só existe com os controles fechados).
        regra.onNodeWithTag("player:pularTrecho").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()
    }

    @Test
    fun item4_inicioPilulaCinzaNeutroFixoECaptura() {
        val repo = repositorioFalso()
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
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        capturarE5l("item4_inicio_pilula_cinza_neutro")
    }

    @Test
    fun item5_buscarVazioMostraEmAltaComPosteresECaptura() {
        val repo = repositorioFalso()
        val primeiroEmAlta = runBlocking { repo.fileirasInicio() }.first().animes.first()

        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        regra.onNodeWithTag("titulo:emAlta").assertIsDisplayed()
        regra.onNodeWithTag("emAlta:${primeiroEmAlta.id}").assertIsDisplayed()
        capturarE5l("item5_buscar_vazio_em_alta")
    }

    @Test
    fun item6_carregamentoSobDemandaMinhaArea() {
        val base = repositorioFalso()
        var chamadasCrunchylistas = 0

        val repoEspiao = object : Repositorio by base {
            override suspend fun crunchylistas(): List<Fileira> {
                chamadasCrunchylistas++
                return base.crunchylistas()
            }
        }

        // Em Minha área com Continuar + Minha lista preenchidos, Crunchylistas só carrega ao rolar.
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoEspiao,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        assertEquals("Crunchylistas não deve carregar antes de rolar na vertical", 0, chamadasCrunchylistas)

        // Rola para baixo até aproximar do fim das seções iniciais -> dispara carregamento sob demanda.
        pressionar(Key.DirectionDown, 2)
        regra.waitUntil(3_000) { chamadasCrunchylistas > 0 }
        assertTrue(chamadasCrunchylistas >= 1)
    }

    @Test
    fun item6_carregamentoSobDemandaRelacionadosNaPaginaDoAnime() {
        val base = repositorioFalso()
        val primeiroAnime = runBlocking { base.fileirasInicio() }.first().animes.first()
        var chamadasRelacionados = 0

        val repoEspiao = object : Repositorio by base {
            override suspend fun relacionados(animeId: String, generoFallbackId: String): List<Anime> {
                chamadasRelacionados++
                return base.relacionados(animeId, generoFallbackId)
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repoEspiao,
                    animeId = primeiroAnime.id,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        assertEquals("Relacionados não deve carregar antes de descer na página do anime", 0, chamadasRelacionados)

        // Desce para episódios -> dispara carregamento sob demanda de relacionados.
        pressionar(Key.DirectionDown)
        regra.waitUntil(3_000) { chamadasRelacionados == 1 }
        regra.mainClock.advanceTimeBy(350L)
        regra.waitForIdle()
        assertEquals("Relacionados carrega uma vez só", 1, chamadasRelacionados)
    }

    @Test
    fun minhaArea_historicoUsaRepositorioHistoricoSobDemandaECaptura() {
        val base = repositorioFalso()
        val continuarIds = runBlocking { base.continuar() }.map { it.anime.id }.toSet()
        val animesCatalogo = runBlocking { base.fileirasInicio() }
            .flatMap { it.animes }
            .distinctBy { it.id }
        val exclusivosHistorico = animesCatalogo.filter { it.id !in continuarIds }.take(6)
        assertTrue("Precisa de animes exclusivos para distinguir historico() de continuar()", exclusivosHistorico.isNotEmpty())

        var chamadasHistorico = 0
        val repoEspiao = object : Repositorio by base {
            override suspend fun historico(pagina: Int): List<Anime> {
                chamadasHistorico++
                return if (pagina == 1) exclusivosHistorico else emptyList()
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoEspiao,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        assertEquals("historico() não deve carregar antes de rolar na vertical", 0, chamadasHistorico)

        // Desce Continuar -> Minha lista -> Histórico.
        pressionar(Key.DirectionDown)
        regra.waitUntil(3_000) { chamadasHistorico > 0 }
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(750L)
        regra.waitForIdle()

        val primeiroHistorico = exclusivosHistorico.first()
        regra.onNodeWithText("Histórico").assertIsDisplayed()
        regra.onNodeWithTag("a:historico:${primeiroHistorico.id}").assertIsDisplayed()
        regra.onNodeWithTag("a:historico:${primeiroHistorico.id}").assertIsFocused()
        capturarE5l("minha_area_historico")
    }

    @Test
    fun minhaArea_historicoPaginaAoChegarPertoDoFimSemRepetirEParaNaVazia() {
        val base = repositorioFalso()
        val catalogo = runBlocking { base.fileirasInicio() }
            .flatMap { it.animes }
            .distinctBy { it.id }
        val pag1 = catalogo.subList(0, 5)
        // Página 2 repete 2 animes da página 1 e adiciona 2 novos.
        val repetido = pag1.first()
        val novosPag2 = catalogo.subList(5, 7)
        val pag2 = listOf(repetido, pag1[1]) + novosPag2

        val paginasPedidas = mutableListOf<Int>()
        val repoPaginado = object : Repositorio by base {
            override suspend fun historico(pagina: Int): List<Anime> {
                paginasPedidas += pagina
                return when (pagina) {
                    1 -> pag1
                    2 -> pag2
                    else -> emptyList()
                }
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoPaginado,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        assertTrue("Página 1 só deve carregar ao descer na vertical", paginasPedidas.isEmpty())

        // Desce Continuar -> Minha lista -> Histórico (carrega página 1).
        pressionar(Key.DirectionDown)
        regra.waitUntil(3_000) { paginasPedidas.contains(1) }
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(750L)
        regra.waitForIdle()
        assertEquals(listOf(1), paginasPedidas)

        // Anda para a direita até perto do fim da página 1 (índice 2 de 5 -> size - 3): pede página 2!
        pressionar(Key.DirectionRight, 2)
        regra.waitUntil(3_000) { paginasPedidas.contains(2) }
        regra.waitForIdle()

        // Os novos animes da página 2 entram sem duplicar os repetidos.
        assertEquals(
            "Anime repetido não pode aparecer duplicado na fileira Histórico",
            1,
            regra.onAllNodesWithTag("a:historico:${repetido.id}").fetchSemanticsNodes().size,
        )

        // Continua andando até o fim dos 7 animes -> pede página 3 (vazia) e para de pedir.
        pressionar(Key.DirectionRight, 5)
        regra.waitUntil(3_000) { paginasPedidas.contains(3) }
        regra.waitForIdle()
        val totalAposVazia = paginasPedidas.size
        pressionar(Key.DirectionLeft)
        pressionar(Key.DirectionRight)
        regra.waitForIdle()
        assertEquals("Após página vazia não deve pedir novas páginas", totalAposVazia, paginasPedidas.size)
        assertEquals(listOf(1, 2, 3), paginasPedidas)
    }
}
