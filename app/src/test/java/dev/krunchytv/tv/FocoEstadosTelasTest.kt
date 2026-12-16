package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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

/** Achados de foco nas telas novas/alteradas. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class FocoEstadosTelasTest {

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

    private fun passar(ms: Long = 700L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun quadros(n: Int, ms: Long = 16L) {
        repeat(n) {
            regra.mainClock.advanceTimeBy(ms)
            regra.waitForIdle()
        }
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else "(sem tag)"
        }

    private fun focoVisivel(tag: String): Boolean {
        val nos = regra.onAllNodesWithTag(tag).fetchSemanticsNodes()
        val no = nos.firstOrNull() ?: return false
        val focado = no.config.any { it.key.name == "Focused" && it.value == true }
        return focado && no.boundsInRoot.width > 0f && no.boundsInRoot.height > 0f &&
            no.boundsInRoot.left >= 0f && no.boundsInRoot.top >= 0f &&
            no.boundsInRoot.right <= 1920f && no.boundsInRoot.bottom <= 1080f
    }

    // ------------------------------------------------------------------ Buscar: Personagens e Estúdios

    private fun repoAniList(resposta: suspend (String, TipoBuscaAniList) -> List<ResultadoAniList>): Repositorio {
        val b = base()
        return object : Repositorio by b {
            override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList) = resposta(texto, tipo)
        }
    }

    private fun abrirCategoriaAniList(r: Repositorio, categoria: String) {
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = r, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = {}, aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("luffy")
        passar(1200)
        regra.waitUntil(10_000) { existe("buscar:cat:$categoria") }
        focar("buscar:cat:$categoria")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("buscar:anilist:botao") }
        // Do jeito da TV: Descer da aba leva ao botão.
        tecla(Key.DirectionDown)
        regra.waitUntil(5_000) { tagsFocadas().contains("buscar:anilist:botao") }
    }

    @Test
    fun buscar_personagens_aoTocarNoBotaoFocoNaoFicaInvisivelDuranteOCarregamento() {
        val portao = CompletableDeferred<Unit>()
        val r = repoAniList { _, _ ->
            portao.await()
            listOf(ResultadoAniList("Monkey D. Luffy", null, listOf(AnimeLigado("One Piece", 1999, "GRMG8ZQZR"))))
        }
        abrirCategoriaAniList(r, "Personagens")
        assertTrue("botão focado antes do OK: ${tagsFocadas()}", tagsFocadas() == listOf("buscar:anilist:botao"))
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        quadros(20)
        regra.waitUntil(5_000) { existe("buscar:anilist:carregando") }
        val foco = tagsFocadas()
        println("ANILIST_CARREGANDO foco=$foco")
        assertTrue(
            "durante o carregamento o foco sumiu (nenhum elemento focado); foco=$foco",
            foco.isNotEmpty() && foco.any { focoVisivel(it) },
        )
        portao.complete(Unit)
        passar(500)
    }

    @Test
    fun buscar_personagens_resultadoComItensDeveFocarOPrimeiroCartao() {
        val r = repoAniList { _, _ ->
            listOf(
                ResultadoAniList("Monkey D. Luffy", null, listOf(AnimeLigado("One Piece", 1999, "GRMG8ZQZR"))),
                ResultadoAniList("Luffy Sem Id", null, listOf(AnimeLigado("Fora do Catálogo", 2010, null))),
            )
        }
        abrirCategoriaAniList(r, "Personagens")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(10_000) { existe("bal:0") }
        passar(1200)
        val foco = tagsFocadas()
        println("ANILIST_RESULTADO foco=$foco")
        assertEquals("o 1º cartão do resultado deve receber o foco", listOf("bal:0"), foco)
    }

    @Test
    fun buscar_estudios_resultadoComItensDeveFocarOPrimeiroCartao() {
        val r = repoAniList { _, _ ->
            listOf(
                ResultadoAniList("MAPPA", null, listOf(AnimeLigado("Jujutsu Kaisen", 2020, "GRMG8ZQZR"))),
                ResultadoAniList("Bones", null, listOf(AnimeLigado("My Hero Academia", 2016, null))),
            )
        }
        abrirCategoriaAniList(r, "Estudios")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(10_000) { existe("bal:0") }
        passar(1200)
        val foco = tagsFocadas()
        println("ANILIST_ESTUDIOS foco=$foco")
        assertEquals("o 1º cartão do resultado deve receber o foco", listOf("bal:0"), foco)
    }

    @Test
    fun buscar_voltarDeAnimeAbertoPorPersonagemRoladoDevolveOFocoAoCartaO() {
        var chamadas = 0
        val lista = (0 until 12).map { i ->
            ResultadoAniList(
                "Personagem $i",
                null,
                listOf(AnimeLigado("Anime $i", 2000 + i, "anime-$i")),
            )
        }
        val r = repoAniList { _, _ -> chamadas++; lista }
        var fora by mutableStateOf(false)
        val abertos = mutableListOf<String>()
        regra.setContent {
            KrunchyTVTheme {
                val holder = rememberSaveableStateHolder()
                if (!fora) {
                    holder.SaveableStateProvider("aba:Buscar") {
                        TelaBuscar(
                            repositorio = r, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                            aoAbrirAnime = { abertos += it; fora = true }, aoAbrirGenero = {},
                        )
                    }
                } else {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.testTag("fora"))
                }
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("luffy")
        passar(1200)
        regra.waitUntil(10_000) { existe("buscar:cat:Personagens") }
        focar("buscar:cat:Personagens")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("buscar:anilist:botao") }
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("bal:0") }
        passar(800)
        // Rola até o fim (2 cartões por linha; bal:10/11 na última linha) e foca o bal:11 no teclado real.
        regra.onNodeWithTag("buscar:resultados").performScrollToIndex(5)
        passar(800)
        regra.waitUntil(5_000) { existe("bal:11") }
        focar("bal:11")
        tecla(Key.DirectionCenter)
        assertEquals(listOf("anime-11"), abertos)
        regra.runOnUiThread { fora = false }
        passar(1200)
        regra.waitUntil(10_000) { existe("bal:11") }
        passar(800)
        val foco = tagsFocadas()
        println("ANILIST_VOLTA foco=$foco chamadas=$chamadas")
        assertEquals("nenhuma chamada nova ao AniList ao voltar", 1, chamadas)
        assertEquals("o foco volta ao mesmo cartão rolado", listOf("bal:11"), foco)
    }

    // ------------------------------------------------------------------ Editor: catálogo lento e vazio

    private fun abrirEditor(gerenciamento: PerfisGerenciamento) {
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(
                    perfilInicial = PerfilUsuario("p1", "Perfil 1"),
                    gerenciamento = gerenciamento,
                    aoSalvarComSucesso = { _, _ -> },
                    aoApagarComSucesso = { _, _ -> },
                    aoCancelar = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("perfil:editar:avatar") }
        passar(900)
        assertTrue("foco inicial no formulário: ${tagsFocadas()}", tagsFocadas() == listOf("perfil:editar:nome"))
        focar("perfil:editar:avatar")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    @Test
    fun editor_avatarComCatalogoLentoMantemUmFocoVisivel() {
        val portao = CompletableDeferred<Unit>()
        val falso = PerfisRepositorioFalso()
        val g = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> {
                portao.await()
                return emptyList()
            }
        }
        regra.mainClock.autoAdvance = false
        abrirEditor(g)
        quadros(30) // atravessa a transição de 230 ms e ainda está carregando
        regra.waitUntil(5_000) { existe("perfil:avatar:skeleton") }
        val foco = tagsFocadas()
        println("EDITOR_CARREGANDO foco=$foco")
        regra.mainClock.autoAdvance = true
        assertTrue(
            "carregando o catálogo de avatar o foco some; foco=$foco",
            foco.isNotEmpty() && foco.any { focoVisivel(it) },
        )
        portao.complete(Unit)
        passar(300)
    }

    @Test
    fun editor_avatarComCatalogoVazioTemAlgumFocoNavegavel() {
        val falso = PerfisRepositorioFalso()
        val g = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> = emptyList()
        }
        regra.mainClock.autoAdvance = true
        abrirEditor(g)
        passar(1000)
        val foco = tagsFocadas()
        println("EDITOR_VAZIO foco=$foco")
        assertTrue(
            "catálogo vazio não deixa nenhum elemento focado; foco=$foco",
            foco.isNotEmpty() && foco.any { focoVisivel(it) },
        )
    }

    // ------------------------------------------------------------------ Hub com 11 listas: navegação até Criar lista

    private class RepoOnzeListas(val b: RepositorioFalso) : Repositorio by b {
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> =
            (1..11).map { i -> Fileira("l$i", "Lista $i", emptyList()) }
    }

    @Test
    fun hub_onzeListasDesceAteCriarListaComSetasEFocoSempreVisivel() {
        val r = RepoOnzeListas(base())
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:grade") }
        passar(900)
        assertTrue("foco inicial: ${tagsFocadas()}", tagsFocadas() == listOf("listas:cartao:minha_lista"))
        var passos = 0
        while (!tagsFocadas().contains("listas:criar") && passos < 20) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            quadros(10, 32)
            passos++
            val foco = tagsFocadas()
            assertTrue("foco sumiu no passo $passos (${foco})", foco.isNotEmpty() && foco.any { focoVisivel(it) })
        }
        println("HUB_ONZE foco=${tagsFocadas()} passos=$passos")
        assertTrue("Descer do 1º cartão deve alcançar Criar lista; parou em ${tagsFocadas()}", tagsFocadas() == listOf("listas:criar"))
        // No Cartão Criar lista, o cartão não pode encostar no rodapé (margem de 30 dp = 60 px).
        val no = regra.onNodeWithTag("listas:criar").fetchSemanticsNode()
        val sobraRodapePx = 1080f - no.boundsInRoot.bottom
        println("HUB_ONZE criar=$no sobraRodapePx=$sobraRodapePx")
        assertTrue("Criar lista com margem de rodapé (sobra=${sobraRodapePx}px)", sobraRodapePx >= 40f)
    }

    // ------------------------------------------------------------------ Painel "+" com 11 listas

    private class RepoPainel(val b: RepositorioFalso, val quantas: Int) : Repositorio by b {
        val animes = runBlocking { b.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> =
            (1..quantas).map { i -> Fileira("l$i", "Lista $i", if (i == quantas - 1) listOf(animes[0]) else emptyList()) }
        override suspend fun listasDoAnime(animeId: String): List<String> = emptyList()
    }

    @Test
    fun painelMais_onzeListasFocaAListaForaDaTelaENaoDeixaOFocoVazar() {
        val r = RepoPainel(base(), 11)
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(
                    repositorio = r, animeId = "113415", tituloAnime = "Teste",
                    aoFechar = {}, aoMudou = {}, aoAviso = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("listas:painel:lista") }
        passar(900)
        println("PAINEL_ONZE focoInicial=${tagsFocadas()}")
        assertTrue("foco inicial numa linha visível do painel", tagsFocadas().size == 1 && tagsFocadas()[0].startsWith("listas:alternar:"))
        var passos = 0
        while (!tagsFocadas().contains("listas:criar") && passos < 15) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            quadros(8, 32)
            passos++
            val foco = tagsFocadas()
            assertTrue("foco vazou/sumiu no passo $passos: $foco", foco.isNotEmpty() && foco.any { focoVisivel(it) && it.startsWith("listas:") })
        }
        println("PAINEL_ONZE focoFinal=${tagsFocadas()} passos=$passos")
        assertTrue("chegou a Criar nova lista: ${tagsFocadas()}", tagsFocadas() == listOf("listas:criar"))
    }

    // ------------------------------------------------------------------ Anime: falha de temporada e Tentar de novo

    @Test
    fun anime_tentarDeNovoAposFalhaDeTemporadaMantemFocoVisivel() {
        val b = base()
        var falharProximaT2 = true
        val r = object : Repositorio by b {
            override suspend fun temporadas(animeId: String): List<Temporada> =
                listOf(Temporada(1, "Temporada 1", 5), Temporada(2, "Temporada 2", 4))

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                if (temporada == 2 && falharProximaT2) {
                    falharProximaT2 = false
                    throw RuntimeException("falha da temporada 2")
                }
                val modelo = b.episodios(animeId).first()
                val total = if (temporada == 1) 5 else 4
                return (1..total).map { n ->
                    modelo.copy(id = "$animeId-t${temporada}e$n", animeId = animeId, temporada = temporada, numero = n, progressoSeg = 0)
                }
            }
        }
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200)
        assertTrue("foco inicial no principal", tagsFocadas() == listOf("botao:principal"))
        // Desce aos episódios, sobe à aba da T1 e vai para a T2 (que falhou).
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        regra.waitUntil(10_000) { existe("anime:temporada:tentar") }
        tecla(Key.DirectionDown)
        regra.waitUntil(5_000) { tagsFocadas() == listOf("anime:temporada:tentar") }
        println("ANIME_FALHA focoNoBotao=${tagsFocadas()}")
        // OK em Tentar de novo: a temporada carrega e precisa sobrar um foco visível.
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("ep:113415-t2e1") }
        passar(1200)
        val foco = tagsFocadas()
        println("ANIME_FALHA focoDepoisDeCarregar=$foco")
        assertTrue(
            "depois de Tentar de novo o foco sumiu; foco=$foco",
            foco.isNotEmpty() && foco.any { focoVisivel(it) },
        )
    }

    @Test
    fun anime_trocaRapidaDeTemporadaMantemFocoNaUltimaAba() {
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun temporadas(animeId: String): List<Temporada> = listOf(
                Temporada(1, "Temporada 1", 5), Temporada(2, "Temporada 2", 4), Temporada(3, "Temporada 3", 3),
            )

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                val modelo = b.episodios(animeId).first()
                if (temporada == 3) delay(400)
                val total = if (temporada == 1) 5 else 3
                return (1..total).map { n ->
                    modelo.copy(id = "$animeId-t${temporada}e$n", animeId = animeId, temporada = temporada, numero = n, progressoSeg = 0)
                }
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        quadros(40)
        while (!existe("botao:principal")) quadros(1)
        quadros(40)
        tecla(Key.DirectionDown)
        quadros(30)
        tecla(Key.DirectionUp)
        quadros(20)
        regra.waitUntil(5_000) { existe("temporada:Temporada 3") }
        focar("temporada:Temporada 1")
        quadros(5)
        // Duas Direitas rápidas (sem esperar a T3 carregar): o foco termina na T3 e fica.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        quadros(2)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        quadros(80)
        regra.mainClock.autoAdvance = true
        passar(1200)
        regra.waitUntil(10_000) { existe("ep:113415-t3e1") }
        val foco = tagsFocadas()
        println("ANIME_TROCA_RAPIDA foco=$foco")
        assertEquals("o foco fica na última aba escolhida", listOf("temporada:Temporada 3"), foco)
    }
}
