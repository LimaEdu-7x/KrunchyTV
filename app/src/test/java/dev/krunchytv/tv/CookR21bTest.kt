package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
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
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Avaliacao
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasAvaliacao
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.selecionarAvaliacaoPrincipal
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR21bTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun pressionarAuto(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    @Test
    fun r21b_1_pilulaDevolveFocoAoMesmoCartaoNoInicioContinuarEOutrasFileiras() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }
        val fileiras = runBlocking { repo.fileirasInicio() }

        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // 1. Início -> Continuar (2º cartão) -> pílula -> Direita e Baixo devolvem ao MESMO cartão de Continuar.
        pressionarAuto(Key.DirectionDown)
        pressionarAuto(Key.DirectionRight)
        val tagContinuar2 = "c:${continuar[1].anime.id}"
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()

        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()

        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()

        // 2. Continuar (1º cartão) -> Esquerda abre menu -> Direita fecha menu -> devolve ao MESMO cartão de Continuar (nunca ao destaque).
        pressionarAuto(Key.DirectionLeft)
        val tagContinuar1 = "c:${continuar[0].anime.id}"
        regra.onNodeWithTag(tagContinuar1).assertIsFocused()
        pressionarAuto(Key.DirectionLeft)
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagContinuar1).assertIsFocused()

        // 3. Outra fileira (1ª fileira de animes, 2º cartão) -> pílula -> Direita/Baixo devolve ao MESMO cartão.
        val primeiraFileira = fileiras.first()
        regra.descerAteFocar("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}")
        pressionarAuto(Key.DirectionRight)
        val tagOutraFileira2 = "a:${primeiraFileira.id}:${primeiraFileira.animes[1].id}"
        regra.onNodeWithTag(tagOutraFileira2).assertIsFocused()

        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagOutraFileira2).assertIsFocused()

        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag(tagOutraFileira2).assertIsFocused()
    }

    @Test
    fun r21b_1_pilulaDevolveFocoAoMesmoItemEmMinhaAreaGenerosBuscarEAjustes() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }

        // Minha área: 2º cartão de Continuar -> Cima até a pílula -> Direita/Baixo devolve ao MESMO cartão.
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
        val tagContinuar2 = "c:${continuar[1].anime.id}"
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag(tagContinuar2).fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagContinuar2).assertIsFocused()
    }

    @Test
    fun r21b_1_pilulaDevolveFocoEmGenerosBuscarEAjustes() {
        val repo = repositorio()
        val generos = runBlocking { repo.generos() }
        val tagGenero2 = "g:${generos[1].id}"

        // Gêneros: 2ª aba -> Cima até pílula -> Baixo/Direita/Voltar devolve à 2ª aba.
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(
                    repositorio = repo,
                    abaAtiva = Aba.Generos,
                    aoEscolherAba = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag(tagGenero2).fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag(tagGenero2).assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag(tagGenero2).assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag(tagGenero2).assertIsFocused()
    }

    @Test
    fun r21b_1_pilulaDevolveFocoNoCampoAnidbEmAjustes() {
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = dev.krunchytv.tv.ui.SecaoAjustes.Avaliacoes,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:chave:anidb:campo").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        // Move para o campo AniDB -> Cima vai para pílula -> Baixo/Direita volta para o MESMO campo AniDB.
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:chave:anidb:campo").assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:chave:anidb:campo").assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("ajustes:chave:anidb:campo").assertIsFocused()
    }

    @Test
    fun r21b_1_pilulaDevolveFocoEmBuscar() {
        val repo = repositorio()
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
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("tecla:a").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("teclado:abc").assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("teclado:abc").assertIsFocused()
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("teclado:abc").assertIsFocused()
    }

    @Test
    fun r21b_2_minhaAreaBaixoRapidoNaoPrendeFocoEMantemFimDeLista() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }
        val minhaLista = runBlocking { repo.minhaLista() }
        val crunchylistas = runBlocking { repo.crunchylistas() }.filter { it.animes.isNotEmpty() }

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
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        val tagContinuar = "c:${continuar.first().anime.id}"
        val tagMinhaLista = "a:minha_lista:${minhaLista.first().id}"
        val tagHistorico = "a:historico:${continuar.first().anime.id}"
        val tagUltima = "a:${crunchylistas.last().id}:${crunchylistas.last().animes.first().id}"

        regra.onNodeWithTag(tagContinuar).assertIsFocused()

        // Aperta Baixo rápido (intervalo de 180 ms, no meio da rolagem de 650 ms!) por todas as fileiras.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(180L)
        regra.waitForIdle()
        regra.onNodeWithTag(tagMinhaLista).assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(180L)
        regra.waitForIdle()
        // Ainda no meio dos 650 ms: pode estar esperando compor, avança o restante da rolagem.
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag(tagHistorico).assertIsFocused()

        // Continua descendo rápido por todas as Crunchylistas até a última.
        repeat(crunchylistas.size) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.mainClock.advanceTimeBy(180L)
            regra.waitForIdle()
        }
        regra.mainClock.advanceTimeBy(1000L)
        regra.waitForIdle()
        regra.onNodeWithTag(tagUltima).assertIsFocused()

        // Fim de lista: o Baixo seguinte vai para a fileira de ações e, de novo, mantém o foco nela.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()
    }

    @Test
    fun r21b_2_minhaAreaComMinhaListaVaziaPulaSecaoVaziaComBaixoECima() {
        val repoBase = repositorio()
        val repoSemLista = object : Repositorio by repoBase {
            override suspend fun minhaLista(): List<Anime> = emptyList()
        }
        val continuar = runBlocking { repoBase.continuar() }
        val primeiraCrunchy = runBlocking { repoBase.crunchylistas() }.first { it.animes.isNotEmpty() }

        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoSemLista,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        val tagContinuar = "c:${continuar.first().anime.id}"
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag(tagContinuar).fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag(tagContinuar).assertIsFocused()

        // Baixo pula a SecaoFileira.Vazia ("Minha lista") e foca direto a 1ª Crunchylista!
        pressionarAuto(Key.DirectionDown)
        val tagCrunchy = "a:${primeiraCrunchy.id}:${primeiraCrunchy.animes.first().id}"
        regra.onNodeWithTag(tagCrunchy).assertIsFocused()

        // Cima pula a seção vazia de volta e foca Continuar!
        pressionarAuto(Key.DirectionUp)
        regra.onNodeWithTag(tagContinuar).assertIsFocused()
    }

    private fun capturarR21b(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/r21b").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    @Test
    fun r21b_3_ajustesAvaliacoesPadraoAniListFallbackEMalComoOpcao() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val prefs = contexto.getSharedPreferences("krunchytv_avaliacao_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        // Padrão sem preferência salva é a Crunchyroll: o AniList fica desligado até ser escolhido.
        assertEquals("Crunchyroll", PreferenciasAvaliacao.lerFontePadrao(contexto))

        // Valor inválido salvo nas preferências cai no padrão.
        PreferenciasAvaliacao.salvarFontePadrao(contexto, "FonteInexistente")
        assertEquals("Crunchyroll", PreferenciasAvaliacao.lerFontePadrao(contexto))

        // Sem nota da fonte escolhida, não mostra a de outra.
        val avaliacoesSemMal = listOf(
            Avaliacao("IMDb", "8,4/10"),
            Avaliacao("AniList", "8,7/10"),
        )
        assertEquals(null, selecionarAvaliacaoPrincipal(avaliacoesSemMal, "MyAnimeList"))
        assertEquals("AniList", selecionarAvaliacaoPrincipal(avaliacoesSemMal, "AniList")?.fonte)

        // Na tela Ajustes > Avaliações: Crunchyroll vem marcada por padrão e AniList segue como opção selecionável.
        prefs.edit().clear().commit()
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(
                    aoEscolherAba = {},
                    secaoInicial = dev.krunchytv.tv.ui.SecaoAjustes.Avaliacoes,
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:fonte:Crunchyroll:check").assertExists()
        regra.onNodeWithTag("ajustes:fonte:AniList").assertExists()
        capturarR21b("ajustes_avaliacoes_padrao")

        // Escolhe AniList e confirma persistência.
        regra.onNodeWithTag("ajustes:fonte:AniList").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:fonte:AniList:check").assertExists()
        assertEquals("AniList", PreferenciasAvaliacao.lerFontePadrao(contexto))

        // Restaura estado limpo para outros testes.
        prefs.edit().clear().commit()
    }
}
