package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.AnimeLigado
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ResultadoAniList
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.PainelAdicionarALista
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaEditarPerfil
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

/**
 * Regra geral: nenhuma tela fica sem foco em carregando, vazio, erro ou conteúdo.
 * Em cada estado, exatamente um item está focado e visível.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class FocoQuatroEstadosTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        CacheTelas.limpar()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ctx).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurar() = SingletonImageLoader.reset()

    private fun base(): RepositorioFalso {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun passar(ms: Long = 1000L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun tecla(k: Key) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar(700)
    }

    /** Exatamente um item focado, dentro da tela. */
    private fun exigirUmFocoVisivel(estado: String) {
        val focados = regra.onAllNodes(isFocused()).fetchSemanticsNodes()
        val tags = focados.map { if (SemanticsProperties.TestTag in it.config) it.config[SemanticsProperties.TestTag] else "(sem tag)" }
        assertEquals("$estado: exatamente um focado; foco=$tags", 1, focados.size)
        val b = focados.first().boundsInRoot
        assertTrue(
            "$estado: o focado precisa estar visível; $tags em $b",
            b.width > 0f && b.height > 0f && b.left >= 0f && b.top >= 0f && b.right <= 1920f && b.bottom <= 1080f,
        )
    }

    /** O foco do esqueleto aparece (aro discreto) só depois de ~500 ms; antes disso, em carga rápida, nada pisca. */
    private fun indicioVisivelDoFoco(): Boolean =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().any { SemanticsProperties.StateDescription in it.config }

    private fun exigirRealceSoDepoisDe500ms(estado: String, aoCarregar: () -> Unit) {
        regra.mainClock.autoAdvance = false
        aoCarregar()
        // Espera o foco pousar no esqueleto e confere que ainda não há realce (< 500 ms focado).
        var n = 0
        while (regra.onAllNodes(isFocused()).fetchSemanticsNodes().isEmpty() && n++ < 200) { regra.mainClock.advanceTimeBy(16); regra.waitForIdle() }
        assertTrue("$estado: o foco pousa no esqueleto", regra.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
        assertTrue("$estado: sem realce nos primeiros quadros (carga rápida não pisca)", !indicioVisivelDoFoco())
        regra.mainClock.advanceTimeBy(900)
        regra.waitForIdle()
        assertTrue("$estado: depois de 500 ms há indício visível do foco", indicioVisivelDoFoco())
        exigirUmFocoVisivel(estado)
    }

    // ------------------------------------------------------------------ Hub de listas

    private class RepoHub(
        val b: RepositorioFalso,
        val portao: CompletableDeferred<Unit>? = null,
        val falha: Boolean = false,
        val quantas: Int = 0,
    ) : Repositorio by b {
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> {
            portao?.await()
            if (falha) throw RuntimeException("falha das listas")
            return (1..quantas).map { Fileira("l$it", "Lista $it", emptyList()) }
        }
    }

    private fun abrirHub(r: Repositorio) {
        regra.mainClock.autoAdvance = true
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitForIdle()
    }

    @Test
    fun hub_carregando() {
        val portao = CompletableDeferred<Unit>()
        abrirHub(RepoHub(base(), portao = portao))
        passar(1500)
        exigirUmFocoVisivel("hub carregando")
        portao.complete(Unit)
        passar()
    }

    @Test
    fun hub_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        exigirRealceSoDepoisDe500ms("hub carregando") {
            regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = RepoHub(base(), portao = portao), aoFechar = {}) } }
        }
        // O aro fica só no primeiro bloco (borda esquerda, meio da altura); o segundo bloco da linha não o tem.
        val caixa = regra.onNodeWithTag("listas:esqueleto").fetchSemanticsNode().boundsInRoot
        val img = regra.onRoot().captureToImage()
        val px = IntArray(img.width * img.height)
        img.readPixels(px, 0, 0, img.width, img.height, 0, img.width)
        fun brilho(x: Float, y: Float): Int { val c = px[y.toInt() * img.width + x.toInt()]; return (c shr 16 and 255) + (c shr 8 and 255) + (c and 255) }
        val y = caixa.top + 95f * 2
        val larguraBloco = (caixa.width - 40f * 2) / 3
        val noPrimeiro = brilho(caixa.left + 3f, y)
        val noSegundo = brilho(caixa.left + larguraBloco + 40f + 3f, y)
        val bordaDireita = brilho(caixa.right - 4f, y)
        assertTrue("aro no primeiro bloco ($noPrimeiro) acima do segundo ($noSegundo)", noPrimeiro > noSegundo + 60)
        assertTrue("sem aro na borda da grade ($bordaDireita)", bordaDireita < noPrimeiro - 60)
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun hub_repeticao_botaoContinuaFocadoComCarregando() {
        val portao = CompletableDeferred<Unit>()
        var chamadas = 0
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun crunchylistas(): List<Fileira> {
                if (++chamadas == 1) throw RuntimeException("falha das listas")
                portao.await()
                return listOf(Fileira("l1", "Lista 1", emptyList()))
            }
        }
        abrirHub(r)
        passar(2000)
        exigirUmFocoVisivel("hub erro")
        tecla(Key.DirectionCenter)
        passar(1500)
        assertTrue("o botão segue na tela com Carregando…", existe("listas:tentar"))
        assertTrue(regra.onAllNodesWithText("Carregando…").fetchSemanticsNodes().isNotEmpty())
        exigirUmFocoVisivel("hub repetindo")
        tecla(Key.DirectionDown)
        exigirUmFocoVisivel("hub repetindo, depois de Baixo")
        portao.complete(Unit)
        regra.waitUntil(10_000) { existe("listas:grade") }
        passar(1500)
        exigirUmFocoVisivel("hub depois da repetição")
    }

    @Test
    fun hub_erro() {
        abrirHub(RepoHub(base(), falha = true))
        passar(2000)
        exigirUmFocoVisivel("hub erro")
    }

    @Test
    fun hub_vazio() {
        abrirHub(RepoHub(base(), quantas = 0))
        regra.waitUntil(10_000) { existe("listas:grade") }
        passar(1500)
        exigirUmFocoVisivel("hub sem listas")
    }

    @Test
    fun hub_conteudo() {
        abrirHub(RepoHub(base(), quantas = 4))
        regra.waitUntil(10_000) { existe("listas:grade") }
        passar(1500)
        exigirUmFocoVisivel("hub com listas")
        tecla(Key.DirectionDown)
        exigirUmFocoVisivel("hub depois de descer")
    }

    // ------------------------------------------------------------------ Painel "+"

    private class RepoPainel(
        val b: RepositorioFalso,
        val portao: CompletableDeferred<Unit>? = null,
        val falhas: Int = 0,
        val quantas: Int = 3,
    ) : Repositorio by b {
        var chamadas = 0
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> {
            if (++chamadas <= falhas) throw RuntimeException("falha das listas")
            portao?.await()
            return (1..quantas).map { Fileira("l$it", "Lista $it", emptyList()) }
        }
        override suspend fun listasDoAnime(animeId: String): List<String> = emptyList()
    }

    private fun abrirPainel(r: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(repositorio = r, animeId = "113415", tituloAnime = "Teste", aoFechar = {}, aoMudou = {}, aoAviso = {})
            }
        }
    }

    @Test
    fun painelMais_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        exigirRealceSoDepoisDe500ms("painel + carregando") { abrirPainel(RepoPainel(base(), portao = portao)) }
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun painelMais_erro_repeticao_e_conteudo() {
        val portao = CompletableDeferred<Unit>()
        regra.mainClock.autoAdvance = true
        abrirPainel(RepoPainel(base(), portao = portao, falhas = 2))
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        exigirUmFocoVisivel("painel + com erro")
        tecla(Key.DirectionCenter) // 2ª falha: o botão volta a "Tentar de novo", focado
        passar(1500)
        assertTrue(existe("listas:tentar"))
        exigirUmFocoVisivel("painel + erro de novo")
        tecla(Key.DirectionCenter) // 3ª tentativa fica esperando o portão
        passar(1500)
        assertTrue("o botão segue na tela com Carregando…", regra.onAllNodesWithText("Carregando…").fetchSemanticsNodes().isNotEmpty())
        exigirUmFocoVisivel("painel + repetindo")
        tecla(Key.DirectionDown)
        exigirUmFocoVisivel("painel + repetindo, depois de Baixo")
        portao.complete(Unit)
        passar(2000)
        assertTrue(existe("listas:painel:lista"))
        exigirUmFocoVisivel("painel + com conteúdo")
    }

    // ------------------------------------------------------------------ Editor: catálogo de avatar

    private fun abrirCatalogo(avatares: suspend () -> List<CategoriaAvatares>) {
        val falso = PerfisRepositorioFalso()
        val g = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> = avatares()
        }
        regra.mainClock.autoAdvance = true
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(
                    perfilInicial = PerfilUsuario("p1", "Perfil 1"),
                    gerenciamento = g,
                    aoSalvarComSucesso = { _, _ -> },
                    aoApagarComSucesso = { _, _ -> },
                    aoCancelar = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("perfil:editar:avatar") }
        passar()
        regra.onNodeWithTag("perfil:editar:avatar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar(300)
        tecla(Key.DirectionCenter)
        passar(1500)
    }

    @Test
    fun editorCatalogo_carregando() {
        val portao = CompletableDeferred<Unit>()
        abrirCatalogo { portao.await(); emptyList() }
        exigirUmFocoVisivel("catálogo carregando")
        portao.complete(Unit)
        passar()
    }

    @Test
    fun editorCatalogo_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        val falso = PerfisRepositorioFalso()
        val g = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> { portao.await(); return emptyList() }
        }
        regra.mainClock.autoAdvance = true
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(
                    perfilInicial = PerfilUsuario("p1", "Perfil 1"), gerenciamento = g,
                    aoSalvarComSucesso = { _, _ -> }, aoApagarComSucesso = { _, _ -> }, aoCancelar = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("perfil:editar:avatar") }
        passar()
        regra.onNodeWithTag("perfil:editar:avatar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar(300)
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        var n = 0
        while (!existe("perfil:avatar:skeleton") && n++ < 200) { regra.mainClock.advanceTimeBy(16); regra.waitForIdle() }
        while (regra.onAllNodes(isFocused()).fetchSemanticsNodes().none { SemanticsProperties.TestTag in it.config && it.config[SemanticsProperties.TestTag] == "perfil:avatar:skeleton" } && n++ < 400) {
            regra.mainClock.advanceTimeBy(16); regra.waitForIdle()
        }
        regra.mainClock.advanceTimeBy(900)
        regra.waitForIdle()
        assertTrue("catálogo carregando: indício visível do foco", indicioVisivelDoFoco())
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun editorCatalogo_vazio() {
        abrirCatalogo { emptyList() }
        exigirUmFocoVisivel("catálogo vazio")
    }

    @Test
    fun editorCatalogo_erro() {
        abrirCatalogo { throw RuntimeException("falha do catálogo") }
        exigirUmFocoVisivel("catálogo com erro")
    }

    // ------------------------------------------------------------------ Buscar: Personagens

    private fun abrirPersonagens(resposta: suspend () -> List<ResultadoAniList>) {
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList) = resposta()
        }
        regra.mainClock.autoAdvance = true
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(repositorio = r, abaAtiva = Aba.Buscar, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("luffy")
        passar(1500)
        regra.waitUntil(10_000) { existe("buscar:cat:Personagens") }
        regra.onNodeWithTag("buscar:cat:Personagens").performSemanticsAction(SemanticsActions.RequestFocus)
        passar(300)
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("buscar:anilist:botao") }
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        passar(1500)
    }

    @Test
    fun buscarPersonagens_carregando() {
        val portao = CompletableDeferred<Unit>()
        abrirPersonagens { portao.await(); emptyList() }
        exigirUmFocoVisivel("personagens carregando")
        portao.complete(Unit)
        passar()
    }

    @Test
    fun buscarPersonagens_vazio() {
        abrirPersonagens { emptyList() }
        exigirUmFocoVisivel("personagens vazio")
    }

    @Test
    fun buscarPersonagens_erro() {
        abrirPersonagens { throw RuntimeException("falha do AniList") }
        exigirUmFocoVisivel("personagens com erro")
    }

    @Test
    fun buscarPersonagens_resultado() {
        abrirPersonagens { listOf(ResultadoAniList("Luffy", null, listOf(AnimeLigado("One Piece", 1999, "GRMG8ZQZR")))) }
        exigirUmFocoVisivel("personagens com resultado")
    }

    // ------------------------------------------------------------------ Anime: tela e temporada

    @Test
    fun anime_carregando() {
        val portao = CompletableDeferred<Unit>()
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun anime(id: String): Anime { portao.await(); return b.anime(id) }
        }
        regra.mainClock.autoAdvance = true
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        passar(1500)
        exigirUmFocoVisivel("anime carregando")
        portao.complete(Unit)
        passar()
    }

    @Test
    fun inicio_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun fileirasInicio(): List<Fileira> { portao.await(); return b.fileirasInicio() }
        }
        exigirRealceSoDepoisDe500ms("início carregando") {
            regra.setContent {
                KrunchyTVTheme {
                    dev.krunchytv.tv.ui.TelaInicio(r, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun minhaArea_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun continuar() = run { portao.await(); b.continuar() }
        }
        exigirRealceSoDepoisDe500ms("minha área carregando") {
            regra.setContent {
                KrunchyTVTheme {
                    dev.krunchytv.tv.ui.TelaMinhaArea(repositorio = r, abaAtiva = Aba.MinhaArea, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun anime_carregando_temRealceDepoisDe500ms() {
        val portao = CompletableDeferred<Unit>()
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun anime(id: String): Anime { portao.await(); return b.anime(id) }
        }
        exigirRealceSoDepoisDe500ms("anime carregando") {
            regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        }
        regra.mainClock.autoAdvance = true
        portao.complete(Unit)
    }

    @Test
    fun anime_repeticaoDaTemporada_botaoContinuaFocadoComCarregando() {
        val b = base()
        val portao = CompletableDeferred<Unit>()
        var chamadasT2 = 0
        val r = object : Repositorio by b {
            override suspend fun temporadas(animeId: String): List<Temporada> =
                listOf(Temporada(1, "Temporada 1", 5), Temporada(2, "Temporada 2", 4))

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                if (temporada == 2 && ++chamadasT2 == 1) throw RuntimeException("falha da temporada 2")
                if (temporada == 2) portao.await()
                val modelo = b.episodios(animeId).first()
                val total = if (temporada == 1) 5 else 4
                return (1..total).map { n ->
                    modelo.copy(id = "$animeId-t${temporada}e$n", animeId = animeId, temporada = temporada, numero = n, progressoSeg = 0)
                }
            }
        }
        regra.mainClock.autoAdvance = true
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        regra.onNodeWithTag("temporada:Temporada 2").performSemanticsAction(SemanticsActions.RequestFocus)
        passar(700)
        regra.waitUntil(10_000) { existe("anime:temporada:tentar") }
        tecla(Key.DirectionDown)
        exigirUmFocoVisivel("temporada com erro")
        tecla(Key.DirectionCenter)
        passar(1500)
        assertTrue("o botão segue na tela", existe("anime:temporada:tentar"))
        assertTrue(regra.onAllNodesWithText("Carregando…").fetchSemanticsNodes().isNotEmpty())
        exigirUmFocoVisivel("temporada repetindo")
        tecla(Key.DirectionDown)
        exigirUmFocoVisivel("temporada repetindo, depois de Baixo")
        portao.complete(Unit)
        regra.waitUntil(10_000) { existe("ep:113415-t2e1") }
        passar(1500)
        exigirUmFocoVisivel("temporada com conteúdo")
    }

    @Test
    fun anime_erro() {
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun anime(id: String): Anime = throw RuntimeException("falha do anime")
        }
        regra.mainClock.autoAdvance = true
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        passar(2000)
        exigirUmFocoVisivel("anime com erro")
    }
}
