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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaEditarPerfil
import dev.krunchytv.tv.ui.TelaMinhasListas
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capturas das transições de Listas e Editor. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CapturasTransicoesListasEditorTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ctx).coroutineContext(Dispatchers.Unconfined).build(),
        )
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

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else "(sem tag)"
        }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    // ------------------------------------------------------------------ 1. Player: tempo restante sobre arte clara

    private fun capturarPlayer(nome: String, miniaturaClara: Boolean, urlMiniatura: String = "file:///android_asset/img/episodio/156415-t1e15.webp") {
        val b = base()
        val r = if (!miniaturaClara) b else object : Repositorio by b {
            override suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? {
                val ep = b.episodioPorId(animeId, episodioId) ?: return null
                return ep.copy(miniatura = urlMiniatura)
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = r, animeId = "113415", episodioId = "113415-t1e1", posicaoInicialSeg = 300)
            }
        }
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()
        capturar(nome)
        verificarContrasteDoPlayer(nome)
        // Mesmo quadro sem os controles: o fundo atrás do tempo fica exatamente igual para medir o contraste.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        quadros(30)
        capturar("${nome}_sem_controles")
        regra.mainClock.autoAdvance = true
    }

    private fun luminancia(argb: Int): Double {
        fun c(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
        return 0.2126 * c((argb shr 16) and 255) + 0.7152 * c((argb shr 8) and 255) + 0.0722 * c(argb and 255)
    }

    /**
     * Mede o contraste de cada texto do bloco inferior na captura com controles: o "fundo" é o pior caso
     * (percentil 90 das luminâncias que não são traço do texto) e o "texto" é o núcleo do traço (percentil 99).
     */
    private fun verificarContrasteDoPlayer(nome: String) {
        val img = regra.onRoot().captureToImage()
        val px = IntArray(img.width * img.height)
        img.readPixels(px, 0, 0, img.width, img.height, 0, img.width)
        for (tag in listOf("player:tituloAnime", "player:tituloEpisodio", "player:tempoDecorrido", "player:tempoRestante")) {
            val b = regra.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val lum = ArrayList<Double>()
            for (y in b.top.toInt().coerceAtLeast(0) until b.bottom.toInt().coerceAtMost(img.height)) {
                for (x in b.left.toInt().coerceAtLeast(0) until b.right.toInt().coerceAtMost(img.width)) lum += luminancia(px[y * img.width + x])
            }
            lum.sort()
            val texto = lum[(lum.size * 0.99).toInt().coerceAtMost(lum.size - 1)]
            val fundo = lum.filter { it < texto * 0.6 }.let { f -> if (f.isEmpty()) lum.first() else f[(f.size * 0.9).toInt().coerceAtMost(f.size - 1)] }
            val contraste = (texto + 0.05) / (fundo + 0.05)
            println("CONTRASTE_PLAYER $nome $tag texto=$texto fundo=$fundo contraste=$contraste")
            assertTrue("$nome $tag: contraste $contraste < 4,5", contraste >= 4.5)
        }
    }

    @Test
    fun player_controles_arte_padrao() {
        capturarPlayer("player_controles_arte_padrao", miniaturaClara = false)
    }

    @Test
    fun player_controles_arte_branca() {
        // Pior caso: arte toda branca. A sombra dos textos soma ao degradê.
        val f = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "arte_branca.png")
        val bmp = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        capturarPlayer("player_controles_arte_branca", miniaturaClara = true, urlMiniatura = "file:///${f.absolutePath}")
    }

    @Test
    fun player_controles_arte_clara() {
        capturarPlayer("player_controles_arte_clara", miniaturaClara = true)
    }

    // ------------------------------------------------------------------ Carregando: foco visível

    @Test
    fun carregando_focoVisivel() {
        val b = base()
        val portao = kotlinx.coroutines.CompletableDeferred<Unit>()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun crunchylistas(): List<Fileira> {
                if (++chamadas == 1) { portao.await(); throw RuntimeException("falha") }
                kotlinx.coroutines.CompletableDeferred<Unit>().await()
                return emptyList()
            }
            override suspend fun listasDoAnime(animeId: String): List<String> = emptyList()
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.PainelAdicionarALista(
                    repositorio = r, animeId = "113415", tituloAnime = "Jujutsu Kaisen", aoFechar = {}, aoMudou = {}, aoAviso = {},
                )
            }
        }
        quadros(70)
        capturar("carregando_painel_mais_esqueleto_com_aro")
        portao.complete(Unit)
        quadros(40)
        capturar("carregando_painel_mais_erro")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        quadros(40)
        capturar("carregando_painel_mais_retry_carregando")
        regra.mainClock.autoAdvance = true
    }

    // ------------------------------------------------------------------ 2. Hub com 11 listas: Criar lista e transição

    private class RepoOnzeListas(val b: RepositorioFalso) : Repositorio by b {
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> =
            (1..11).map { i -> Fileira("l$i", "Lista $i", emptyList()) }
    }

    @Test
    fun hub_onzeListas_criarLista_foco() {
        val r = RepoOnzeListas(base())
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:grade") }
        passar(900)
        repeat(4) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            quadros(8, 32)
        }
        passar(900)
        val no = regra.onNodeWithTag("listas:criar").fetchSemanticsNode()
        val sobra = 1080f - no.boundsInRoot.bottom
        println("CAPTURA_HUB foco=${tagsFocadas()} bounds=${no.boundsInRoot} sobraRodapePx=$sobra")
        capturar("hub_11_listas_criar")
    }

    // ------------------------------------------------------------------ 3. Transições e Reduzir movimento

    private fun repoDuasListas(): Repositorio {
        val b = base()
        val anime = runBlocking { b.fileirasInicio() }.first().animes.first()
        return object : Repositorio by b {
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun crunchylistas(): List<Fileira> = listOf(Fileira("favs", "Favoritos", listOf(anime)))
        }
    }

    private fun capturarTransicaoLista(nome: String, reduzir: Boolean) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            CompositionLocalProvider(LocalReduzirMovimento provides reduzir) {
                KrunchyTVTheme {
                    TelaMinhasListas(repositorio = repoDuasListas(), aoFechar = {})
                }
            }
        }
        quadros(30)
        while (!existe("listas:cartao:favs") && existe("listas:grade").not()) quadros(1)
        focar("listas:cartao:favs")
        quadros(20)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        if (reduzir) {
            quadros(6)
            assertFalse("com Reduzir movimento a troca é imediata, sem fade", existe("listas:cartao:favs"))
            assertTrue("a lista já está na tela", existe("listas:lista:titulo"))
        } else {
            quadros(4)
            assertTrue("no meio do fade o hub ainda aparece", existe("listas:cartao:favs"))
            assertTrue("no meio do fade a lista já aparece", existe("listas:lista:titulo"))
        }
        capturar(nome)
        regra.mainClock.autoAdvance = true
    }

    @Test
    fun listas_transicao_meio() = capturarTransicaoLista("listas_transicao_meio", reduzir = false)

    @Test
    fun listas_transicao_reduzir_movimento() = capturarTransicaoLista("listas_transicao_reduzida", reduzir = true)

    private fun capturarTransicaoEditor(nome: String, reduzir: Boolean) {
        val falso = PerfisRepositorioFalso()
        val g = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria() = falso.listarAvataresDisponiveis().chunked(8)
                .mapIndexed { i, itens -> dev.krunchytv.tv.ui.CategoriaAvatares("Coleção ${i + 1}", itens) }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            CompositionLocalProvider(LocalReduzirMovimento provides reduzir) {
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
        }
        quadros(40)
        while (!existe("perfil:editar:avatar")) quadros(1)
        focar("perfil:editar:avatar")
        quadros(10)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        if (reduzir) {
            quadros(6)
            assertFalse("com Reduzir movimento a troca é imediata, sem fade", existe("perfil:editar:avatar"))
            assertTrue("o catálogo já está na tela", existe("perfil:editar:subtela_avatar"))
        } else {
            quadros(4)
            assertTrue("no meio do fade o formulário ainda aparece", existe("perfil:editar:avatar"))
            assertTrue("no meio do fade o catálogo já aparece", existe("perfil:editar:subtela_avatar"))
        }
        capturar(nome)
        regra.mainClock.autoAdvance = true
    }

    @Test
    fun editor_transicao_meio() = capturarTransicaoEditor("editor_transicao_meio", reduzir = false)

    @Test
    fun editor_transicao_reduzir_movimento() = capturarTransicaoEditor("editor_transicao_reduzida", reduzir = true)
}
