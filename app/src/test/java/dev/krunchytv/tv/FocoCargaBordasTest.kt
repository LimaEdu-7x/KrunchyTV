package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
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
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.ResultadoAniList
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PainelAdicionarALista
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaBuscar
import kotlinx.coroutines.CompletableDeferred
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

/** Cenários de borda do foco durante carregamento: tecla consumida na busca AniList e retry do painel +. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class FocoCargaBordasTest {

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

    private fun tecla(k: Key) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else "(sem tag)"
        }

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
        tecla(Key.DirectionDown)
        regra.waitUntil(5_000) { tagsFocadas().contains("buscar:anilist:botao") }
    }

    private fun resultadoComTeclaNaCarga(tecla: Key?, saiParaOTeclado: Boolean = false): List<String> {
        val portao = CompletableDeferred<Unit>()
        val r = repoAniList { _, _ ->
            portao.await()
            listOf(ResultadoAniList("Monkey D. Luffy", null, listOf(AnimeLigado("One Piece", 1999, "GRMG8ZQZR"))))
        }
        abrirCategoriaAniList(r, "Personagens")
        assertEquals(listOf("buscar:anilist:botao"), tagsFocadas())
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        quadros(20)
        regra.waitUntil(5_000) { existe("buscar:anilist:carregando") }
        if (tecla != null) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            quadros(5)
            assertEquals("o botão consome a tecla e segue focado", listOf("buscar:anilist:botao"), tagsFocadas())
        }
        if (saiParaOTeclado) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            quadros(10)
        }
        val antes = tagsFocadas()
        portao.complete(Unit)
        regra.waitUntil(10_000) { existe("bal:0") }
        passar(1200)
        println("PROBE_ANILIST tecla=$tecla saiu=$saiParaOTeclado antes=$antes depois=${tagsFocadas()}")
        return tagsFocadas()
    }

    @Test
    fun buscar_personagensBaixoNaCargaLevaOFocoAoPrimeiroCartao() =
        assertEquals(listOf("bal:0"), resultadoComTeclaNaCarga(Key.DirectionDown))

    @Test
    fun buscar_personagensDireitaNaCargaLevaOFocoAoPrimeiroCartao() =
        assertEquals(listOf("bal:0"), resultadoComTeclaNaCarga(Key.DirectionRight))

    @Test
    fun buscar_personagensOkNaCargaLevaOFocoAoPrimeiroCartao() =
        assertEquals(listOf("bal:0"), resultadoComTeclaNaCarga(Key.DirectionCenter))

    @Test
    fun buscar_personagensSemTeclaNaCargaLevaOFocoAoPrimeiroCartao() =
        assertEquals(listOf("bal:0"), resultadoComTeclaNaCarga(null))

    @Test
    fun buscar_personagensQuemSaiuParaOTecladoNaoTemOFocoRoubado() {
        val foco = resultadoComTeclaNaCarga(null, saiParaOTeclado = true)
        assertTrue("o foco não pode ir ao cartão se o usuário saiu do botão: $foco", foco.isNotEmpty() && "bal:0" !in foco)
    }

    @Test
    fun painelMais_retryDeErroMantemFocoDuranteOCarregamento() {
        val b = base()
        val portao = CompletableDeferred<Unit>()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun crunchylistas(): List<Fileira> {
                chamadas++
                if (chamadas == 1) throw ErroDados(CodigoErro.FALHA_REDE)
                portao.await()
                return listOf(Fileira("l1", "Lista 1", emptyList()))
            }
            override suspend fun listasDoAnime(animeId: String): List<String> = emptyList()
        }
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(
                    repositorio = r, animeId = "113415", tituloAnime = "Teste",
                    aoFechar = {}, aoMudou = {}, aoAviso = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("listas:tentar") }
        passar(800)
        assertEquals("erro inicial foca Tentar de novo", listOf("listas:tentar"), tagsFocadas())
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        quadros(20)
        // O botão fica na tela, focado e com "Carregando…"; Baixo não leva o foco a lugar nenhum.
        assertTrue(regra.onAllNodesWithText("Carregando…").fetchSemanticsNodes().isNotEmpty())
        assertEquals("foco durante o retry", listOf("listas:tentar"), tagsFocadas())
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        quadros(10)
        assertEquals("foco após Baixo durante o retry", listOf("listas:tentar"), tagsFocadas())
        portao.complete(Unit)
        passar(1200)
        val depois = tagsFocadas()
        assertTrue("o foco vai a uma linha da lista quando ela chega: $depois", depois.size == 1 && depois[0].startsWith("listas:"))
        assertTrue("o botão de erro saiu: $depois", "listas:tentar" !in depois)
    }
}
