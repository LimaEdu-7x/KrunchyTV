package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PainelAdicionarALista
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhasListas
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.alvoDeFocoCarregando
import dev.krunchytv.tv.ui.rolarSuavePara
import dev.krunchytv.tv.ui.tentarFocar
import dev.krunchytv.tv.ui.tentarFocarRepetindo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.pow

/** Carregando que não pode ficar preso: falha rápida repetida, tempo esgotado e troca de temporada; aro e rolagem estáveis. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class FocoCargaFalhasTest {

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

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun existeTexto(t: String) = regra.onAllNodesWithText(t).fetchSemanticsNodes().isNotEmpty()

    private fun quadros(n: Int, ms: Long = 16L) {
        repeat(n) {
            regra.mainClock.advanceTimeBy(ms)
            regra.waitForIdle()
        }
    }

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun tecla(k: Key, ms: Long = 700L) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar(ms)
    }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else "(sem tag)"
        }

    // ------------------------------------------------------------------ Hub: falha repetida imediata e cancelamento

    @Test
    fun hub_falhaRepetidaImediata_voltaParaTentarDeNovo() {
        val b = base()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                throw ErroDados(CodigoErro.FALHA_REDE)
            }
        }
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        assertEquals(listOf("listas:tentar"), tagsFocadas())
        tecla(Key.DirectionCenter, 1500)
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_HUB_FALHA_REPETIDA chamadas=$chamadas carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        assertTrue("depois da 2a falha imediata o botão deve voltar a Tentar de novo", tentar && !carregando)
    }

    @Test
    fun hub_timeoutCancellation_ficaCarregando() {
        val b = base()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                if (chamadas == 1) throw ErroDados(CodigoErro.FALHA_REDE)
                withTimeout(40) { delay(5000) }
                return emptyList()
            }
        }
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        tecla(Key.DirectionCenter, 200)
        quadros(20)
        regra.mainClock.advanceTimeBy(1000)
        regra.waitForIdle()
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_HUB_CANCELAMENTO chamadas=$chamadas carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        assertTrue("depois do timeout/cancelamento o botão deve voltar a Tentar de novo", tentar && !carregando)
    }

    // ------------------------------------------------------------------ Painel +: cancelamento

    @Test
    fun painelMais_timeoutCancellation_ficaCarregando() {
        val b = base()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                if (chamadas == 1) throw ErroDados(CodigoErro.FALHA_REDE)
                withTimeout(40) { delay(5000) }
                return emptyList()
            }
            override suspend fun listasDoAnime(animeId: String) = emptyList<String>()
        }
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(repositorio = r, animeId = "113415", tituloAnime = "Teste", aoFechar = {}, aoMudou = {}, aoAviso = {})
            }
        }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        assertEquals(listOf("listas:tentar"), tagsFocadas())
        tecla(Key.DirectionCenter, 200)
        quadros(20)
        regra.mainClock.advanceTimeBy(1000)
        regra.waitForIdle()
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_PAINEL_CANCELAMENTO chamadas=$chamadas carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        assertTrue("depois do timeout/cancelamento o botão deve voltar a Tentar de novo", tentar && !carregando)
    }

    // ------------------------------------------------------------------ Temporada do Anime

    private fun repoDuasTemporadas(falhaT2: suspend (Int) -> List<Episodio>): Repositorio {
        val b = base()
        return object : Repositorio by b {
            override suspend fun temporadas(animeId: String): List<Temporada> =
                listOf(Temporada(1, "Temporada 1", 5), Temporada(2, "Temporada 2", 4))

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                if (temporada == 2) return falhaT2(temporada)
                val modelo = b.episodios(animeId).first()
                return (1..5).map { n ->
                    modelo.copy(id = "$animeId-t1e$n", animeId = animeId, temporada = 1, numero = n, progressoSeg = 0)
                }
            }
        }
    }

    @Test
    fun temporada_falhaRepetidaImediata_voltaParaTentarDeNovo() {
        var chamadasT2 = 0
        val r = repoDuasTemporadas { throw RuntimeException("falha da temporada 2") }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        passar(1200)
        regra.waitUntil(10_000) { existe("anime:temporada:tentar") }
        tecla(Key.DirectionDown)
        // Conta as chamadas via retornos; já houve a falha do preload automático.
        tecla(Key.DirectionCenter, 300)
        quadros(20)
        passar(1200)
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_TEMPORADA_FALHA_REPETIDA carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        assertTrue("depois da 2a falha imediata o botão deve voltar a Tentar de novo", tentar && !carregando)
    }

    @Test
    fun temporada_timeoutCancellation_ficaCarregando() {
        var chamadasT2 = 0
        val r = repoDuasTemporadas {
            if (++chamadasT2 == 1) throw RuntimeException("falha da temporada 2")
            withTimeout(40) { delay(5000) }
            emptyList()
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        passar(1200)
        regra.waitUntil(10_000) { existe("anime:temporada:tentar") }
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter, 300)
        quadros(20)
        regra.mainClock.advanceTimeBy(1000)
        regra.waitForIdle()
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_TEMPORADA_CANCELAMENTO chamadasT2=$chamadasT2 carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        assertTrue("depois do timeout/cancelamento o botão deve voltar a Tentar de novo", tentar && !carregando)
    }

    @Test
    fun temporada_trocaDeAbaDuranteRetry_naoMostraErroNaOutraTemporada() {
        val b = base()
        val portaoT2 = CompletableDeferred<Unit>()
        val portaoT3 = CompletableDeferred<Unit>()
        var chamadasT2 = 0
        var chamadasT3 = 0
        val r = object : Repositorio by b {
            override suspend fun temporadas(animeId: String): List<Temporada> =
                listOf(Temporada(1, "Temporada 1", 5), Temporada(2, "Temporada 2", 4), Temporada(3, "Temporada 3", 3))

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                if (temporada == 2) {
                    chamadasT2++
                    if (chamadasT2 == 1) throw RuntimeException("falha da temporada 2")
                    portaoT2.await()
                    return emptyList()
                }
                if (temporada == 3) {
                    chamadasT3++
                    portaoT3.await()
                    return emptyList()
                }
                val modelo = b.episodios(animeId).first()
                return (1..5).map { n ->
                    modelo.copy(id = "$animeId-t1e$n", animeId = animeId, temporada = 1, numero = n, progressoSeg = 0)
                }
            }
        }
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        passar(1200)
        regra.waitUntil(10_000) { existe("anime:temporada:tentar") }
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter, 300)
        quadros(10)
        assertTrue("retry da T2 em andamento", existeTexto("Carregando…"))
        // Sai da T2 (ainda carregando) para a T3, que está carregando pela primeira vez.
        regra.onNodeWithTag("temporada:Temporada 3").performSemanticsAction(SemanticsActions.RequestFocus)
        quadros(30)
        regra.waitUntil(5_000) { chamadasT3 >= 1 }
        quadros(20)
        val erroTextoT3 = existeTexto("Não foi possível carregar esta temporada.")
        val carregando = existeTexto("Carregando…")
        println("PROBE_TEMPORADA_TROCA_T3 chamadasT2=$chamadasT2 chamadasT3=$chamadasT3 erroTextoT3=$erroTextoT3 carregando=$carregando foco=${tagsFocadas()}")
        portaoT2.complete(Unit)
        portaoT3.complete(Unit)
        assertFalse("T3 está só carregando: não pode mostrar erro nem botão Carregando… da T2", erroTextoT3 && carregando)
    }

    // ------------------------------------------------------------------ Aro de 500 ms: estabilidade sob recomposição

    @Test
    fun aro_naoPiscaComRecomposicoes() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                var n by remember { mutableIntStateOf(0) }
                val foco = remember { androidx.compose.ui.focus.FocusRequester() }
                val aro = dev.krunchytv.tv.ui.rememberAroCarregando()
                LaunchedEffect(Unit) {
                    while (n < 60) { delay(50); n++ }
                }
                LaunchedEffect(Unit) {
                    androidx.compose.runtime.withFrameNanos { }
                    tentarFocarRepetindo(4) { foco.tentarFocar() }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .testTag("probe:alvo")
                        .alvoDeFocoCarregando(foco, aro),
                ) {
                    dev.krunchytv.tv.ui.Texto("n=$n", estilo = dev.krunchytv.tv.ui.Textos.apoio)
                }
            }
        }
        var ultimo: Boolean? = null
        var transicoes = 0
        val leitura = ArrayList<String>()
        repeat(80) {
            regra.mainClock.advanceTimeBy(16)
            regra.waitForIdle()
            val comAro = regra.onAllNodes(isFocused()).fetchSemanticsNodes().any { SemanticsProperties.StateDescription in it.config }
            if (ultimo != null && comAro != ultimo) transicoes++
            ultimo = comAro
            if (it % 8 == 0) leitura += "$it:${if (comAro) "aro" else "sem"}"
        }
        regra.mainClock.autoAdvance = true
        println("PROBE_ARO transicoes=$transicoes leitura=$leitura")
        assertEquals("o aro não pode piscar sob recomposição", 1, transicoes)
    }

    // ------------------------------------------------------------------ Player: contraste em arte colorida

    private fun luminancia(argb: Int): Double {
        fun c(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else (Math.pow((x + 0.055) / 1.055, 2.4)) }
        return 0.2126 * c((argb shr 16) and 255) + 0.7152 * c((argb shr 8) and 255) + 0.0722 * c(argb and 255)
    }

    private fun criarArteColorida(): File {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val f = File(ctx.cacheDir, "arte_colorida.png")
        val bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        // Metades bem vivas e claras, pior caso para texto branco.
        p.color = AndroidColor.YELLOW; c.drawRect(0f, 0f, 1920f, 360f, p)
        p.color = AndroidColor.CYAN; c.drawRect(0f, 360f, 1920f, 720f, p)
        p.color = AndroidColor.MAGENTA; c.drawRect(0f, 720f, 1920f, 1080f, p)
        p.color = AndroidColor.WHITE; c.drawRect(0f, 820f, 1920f, 1080f, p)
        bmp.compress(Bitmap.CompressFormat.PNG, 100, f.outputStream())
        return f
    }

    @Test
    fun player_contraste_em_arte_colorida() {
        val arte = criarArteColorida()
        val b = base()
        val r = object : Repositorio by b {
            override suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? {
                val ep = b.episodioPorId(animeId, episodioId) ?: return null
                return ep.copy(miniatura = "file:///${arte.absolutePath}")
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = r, animeId = "113415", episodioId = "113415-t1e1", posicaoInicialSeg = 300)
            }
        }
        regra.mainClock.advanceTimeBy(900)
        regra.waitForIdle()
        val img = regra.onRoot().captureToImage()
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        val px = IntArray(img.width * img.height)
        img.readPixels(px, 0, 0, img.width, img.height, 0, img.width)
        for (tag in listOf("player:tituloAnime", "player:tituloEpisodio", "player:tempoDecorrido", "player:tempoRestante")) {
            val bnd = regra.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val lum = ArrayList<Double>()
            for (y in bnd.top.toInt().coerceAtLeast(0) until bnd.bottom.toInt().coerceAtMost(img.height)) {
                for (x in bnd.left.toInt().coerceAtLeast(0) until bnd.right.toInt().coerceAtMost(img.width)) lum += luminancia(px[y * img.width + x])
            }
            lum.sort()
            val texto = lum[(lum.size * 0.99).toInt().coerceAtMost(lum.size - 1)]
            val fundo = lum.filter { it < texto * 0.6 }.let { f -> if (f.isEmpty()) lum.first() else f[(f.size * 0.9).toInt().coerceAtMost(f.size - 1)] }
            val contraste = (texto + 0.05) / (fundo + 0.05)
            println("PROBE_CONTRASTE_COLORIDA $tag texto=$texto fundo=$fundo contraste=$contraste")
            assertTrue("arte colorida $tag: contraste $contraste < 4,5", contraste >= 4.5)
        }
        regra.mainClock.autoAdvance = true
    }

    // ------------------------------------------------------------------ Saída da tela e reabertura

    @Test
    fun hub_sairEReabrir_duranteRetry_naoFicaPreso() {
        val b = base()
        var chamadas = 0
        val portao = CompletableDeferred<Unit>()
        val r = object : Repositorio by b {
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                if (chamadas == 1) throw ErroDados(CodigoErro.FALHA_REDE)
                if (chamadas == 2) { portao.await(); return emptyList() }
                throw ErroDados(CodigoErro.FALHA_REDE)
            }
        }
        var mostrar by mutableStateOf(true)
        regra.setContent { KrunchyTVTheme { if (mostrar) TelaMinhasListas(repositorio = r, aoFechar = {}) else Box(Modifier.fillMaxSize()) } }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        tecla(Key.DirectionCenter, 300)
        quadros(10)
        assertTrue("retry pendente", existeTexto("Carregando…"))
        regra.runOnUiThread { mostrar = false }
        quadros(20)
        regra.runOnUiThread { mostrar = true }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_HUB_SAIDA_REABRIR chamadas=$chamadas carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        portao.complete(Unit)
        assertTrue("ao reabrir depois de sair no retry, o botão normal volta", tentar && !carregando)
    }

    @Test
    fun painel_sairEReabrir_duranteRetry_naoFicaPreso() {
        val b = base()
        var chamadas = 0
        val portao = CompletableDeferred<Unit>()
        val r = object : Repositorio by b {
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                if (chamadas == 1) throw ErroDados(CodigoErro.FALHA_REDE)
                if (chamadas == 2) { portao.await(); return emptyList() }
                throw ErroDados(CodigoErro.FALHA_REDE)
            }
            override suspend fun listasDoAnime(animeId: String) = emptyList<String>()
        }
        var mostrar by mutableStateOf(true)
        regra.setContent {
            KrunchyTVTheme {
                if (mostrar) PainelAdicionarALista(repositorio = r, animeId = "113415", tituloAnime = "Teste", aoFechar = {}, aoMudou = {}, aoAviso = {})
                else Box(Modifier.fillMaxSize())
            }
        }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        tecla(Key.DirectionCenter, 300)
        quadros(10)
        assertTrue("retry pendente", existeTexto("Carregando…"))
        regra.runOnUiThread { mostrar = false }
        quadros(20)
        regra.runOnUiThread { mostrar = true }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(1000)
        val carregando = existeTexto("Carregando…")
        val tentar = existeTexto("Tentar de novo")
        println("PROBE_PAINEL_SAIDA_REABRIR chamadas=$chamadas carregando=$carregando tentar=$tentar foco=${tagsFocadas()}")
        portao.complete(Unit)
        assertTrue("ao reabrir depois de sair no retry, o botão normal volta", tentar && !carregando)
    }

    // ------------------------------------------------------------------ Rolagem com Reduzir movimento ligado/desligado

    private fun medirRolagem(reduzir: Boolean): Triple<Int, Int, Int> {
        regra.mainClock.autoAdvance = false
        lateinit var estado: androidx.compose.foundation.lazy.LazyListState
        regra.setContent {
            KrunchyTVTheme {
                val e = rememberLazyListState()
                estado = e
                LazyColumn(state = e, modifier = Modifier.fillMaxSize()) {
                    items(20) { i -> Box(Modifier.fillMaxWidth().height(100.dp).testTag("item:$i")) }
                }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    withFrameNanos { }
                    e.rolarSuavePara(10, 0, reduzir)
                }
            }
        }
        regra.mainClock.advanceTimeBy(16)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(16)
        regra.waitForIdle()
        val idx0 = estado.firstVisibleItemIndex
        regra.mainClock.advanceTimeBy(100)
        regra.waitForIdle()
        val idx100 = estado.firstVisibleItemIndex
        regra.mainClock.advanceTimeBy(900)
        regra.waitForIdle()
        val idxFim = estado.firstVisibleItemIndex
        regra.mainClock.autoAdvance = true
        println("PROBE_ROLAGEM reduzir=$reduzir idx0=$idx0 idx100=$idx100 idxFim=$idxFim")
        return Triple(idx0, idx100, idxFim)
    }

    @Test
    fun rolagem_reduzirLigado_eImediata() {
        val (i0, i100, fim) = medirRolagem(true)
        assertEquals(10, i0)
        assertEquals(10, i100)
        assertEquals(10, fim)
    }

    @Test
    fun rolagem_reduzirDesligado_animaAteOFim() {
        val (i0, i100, fim) = medirRolagem(false)
        assertTrue("com animação, no primeiro quadro ainda não chegou: $i0", i0 < 10)
        assertTrue("com animação, em 100 ms está no meio: $i100", i100 in 1..9)
        assertEquals("ao fim o alvo é alcançado", 10, fim)
    }
}
