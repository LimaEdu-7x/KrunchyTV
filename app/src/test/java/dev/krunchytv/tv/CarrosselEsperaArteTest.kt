package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** O carrossel automático só avança com a arte seguinte pronta, e nunca trava num item. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CarrosselEsperaArteTest {
    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private val liberar = CompletableDeferred<Unit>()

    @Volatile
    private var segurar = false

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        CacheTelas.limpar()
        val falso = object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                if (segurar) liberar.await()
                return SuccessResult(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888).asImage(), chain.request, DataSource.MEMORY)
            }
        }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ctx).components { add(falso) }.coroutineContext(Dispatchers.Unconfined).build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurar() = SingletonImageLoader.reset()

    private fun abrir() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val r = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(r, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        passar(1_200)
        // Com o foco nos botões do destaque o carrossel não gira.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        passar(100)
    }

    private fun passar(ms: Long) { regra.mainClock.advanceTimeBy(ms); regra.waitForIdle() }
    private fun titulo() = regra.onNodeWithTag("destaque:titulo", useUnmergedTree = true)
        .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun arte() = regra.onNodeWithTag("destaque:arte", useUnmergedTree = true)
        .fetchSemanticsNode().config.getOrNull(ChaveArteDestaque).orEmpty()

    @Test
    fun arteDemorando_oCarrosselEsperaETrocaJunto() {
        segurar = true
        abrir()
        val primeiro = titulo()
        passar(9_000)
        assertEquals("sem a arte seguinte o destaque não troca aos 8 s", primeiro, titulo())
        segurar = false
        liberar.complete(Unit)
        passar(1_000)
        assertNotEquals(primeiro, titulo())
        assertNotEquals("a arte veio junto, sem fundo liso", "", arte())
    }

    @Test
    fun arteEterna_oCarrosselNaoTrava() {
        segurar = true
        abrir()
        val primeiro = titulo()
        passar(9_000)
        assertEquals(primeiro, titulo())
        passar(5_000)
        assertNotEquals("depois do limite avança mesmo sem arte", primeiro, titulo())
        assertEquals("", arte())
    }

    @Test
    fun arteProntaAvancaAos8s() {
        abrir()
        val primeiro = titulo()
        passar(9_000)
        assertNotEquals(primeiro, titulo())
    }
}
