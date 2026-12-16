package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.allowHardware
import dev.krunchytv.tv.ui.ArteDestaque
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.KrunchyTVTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** O texto do destaque troca na hora; a arte do anime anterior não pode ficar presa embaixo dele. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArteDestaqueTrocaTest {
    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val pedidos = mutableListOf<ImageRequest>()
    private var travarTudo = false

    private fun arte(nome: String): String {
        val arquivo = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, nome)
        arquivo.outputStream().use {
            Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return "file:///${arquivo.absolutePath}"
    }

    private fun esperar(url: String) {
        val limite = System.currentTimeMillis() + 10_000
        while (exibida() != url && System.currentTimeMillis() < limite) {
            passar(48)
            Thread.sleep(10)
        }
        assertEquals(url, exibida())
    }

    private fun montar(url: () -> String?): String {
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { ArteDestaque(url = url(), urlProximo = null, altura = 300.dp) } }
        return arte("arte_a.png")
    }

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val travada = object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                pedidos += chain.request
                return if (travarTudo || chain.request.data.toString().contains("lenta")) awaitCancellation() else chain.proceed()
            }
        }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>())
                .components { add(travada) }
                .coroutineContext(Dispatchers.Unconfined)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurar() = SingletonImageLoader.reset()

    private fun exibida() = regra.onNodeWithTag("destaque:arte").fetchSemanticsNode().config[ChaveArteDestaque]

    private fun passar(ms: Long) {
        repeat((ms / 16).toInt()) {
            regra.mainClock.advanceTimeBy(16)
            regra.waitForIdle()
        }
    }

    private fun trocarPara(segunda: String, conferir: (String) -> Unit) {
        var url by mutableStateOf<String?>(null)
        val primeira = montar { url }
        url = primeira
        esperar(primeira)
        url = segunda
        conferir(primeira)
    }

    @Test
    fun arteNovaQueFalhaNaoDeixaAAntiga() = trocarPara("file:///nao/existe.png") {
        val limite = System.currentTimeMillis() + 10_000
        while (exibida() != "" && System.currentTimeMillis() < limite) {
            passar(48)
            Thread.sleep(10)
        }
        assertEquals("", exibida())
    }

    @Test
    fun arteNovaLentaTiraAAntigaLogo() = trocarPara("file:///lenta.png") { primeira ->
        passar(64)
        assertEquals("o cache tem a folga para responder", primeira, exibida())
        passar(400)
        assertEquals("", exibida())
    }

    @Test
    fun toquesSeguidosNaoSeguramAAntiga() {
        var url by mutableStateOf<String?>(null)
        val primeira = montar { url }
        url = primeira
        esperar(primeira)
        repeat(5) {
            url = "file:///lenta$it.png"
            passar(64)
        }
        passar(64)
        assertEquals("", exibida())
    }

    @Test
    fun arteDoVizinhoJaProntaTrocaSemFundoLiso() {
        var url by mutableStateOf<String?>(null)
        var vizinho by mutableStateOf<String?>(null)
        var pronta: String? = null
        val primeira = arte("arte_a.png")
        val segunda = arte("arte_b.png")
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { ArteDestaque(url = url, urlProximo = vizinho, altura = 300.dp, aoProximaPronta = { pronta = it }) }
        }
        url = primeira
        vizinho = segunda
        esperar(primeira)
        val limite = System.currentTimeMillis() + 10_000
        while (pronta != segunda && System.currentTimeMillis() < limite) {
            passar(48)
            Thread.sleep(10)
        }
        assertEquals(segunda, pronta)
        // A partir daqui qualquer pedido travaria: só a arte já pronta pode aparecer.
        travarTudo = true
        url = segunda
        vizinho = null
        repeat(50) {
            passar(16)
            assertTrue("nunca fundo liso", exibida().isNotEmpty())
        }
        assertEquals(segunda, exibida())
    }

    @Test
    fun pedidoDaArteAceitaOBitmapHardwareDoCache() {
        var url by mutableStateOf<String?>(null)
        val primeira = montar { url }
        url = primeira
        esperar(primeira)
        assertTrue("allowHardware(false) faz o Coil recusar o cache de memória", pedidos.all { it.allowHardware })
    }
}
