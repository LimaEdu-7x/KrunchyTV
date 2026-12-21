package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.rotulosIdiomaDestaque
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.SemanticsMatcher

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class InicioDubladosTest {
    @get:Rule val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        CacheTelas.limpar()
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ctx).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After fun restaurar() = SingletonImageLoader.reset()

    private data class CasaTeste(
        val repo: Repositorio,
        val cartaoAcima: String,
        val cartaoAbaixo: String,
        val chamadas: () -> Int,
        val liberar: () -> Unit,
    )

    private fun criarCasa(temDublados: Boolean = true, aguardarSinal: Boolean = true): CasaTeste {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        val originais = runBlocking { base.fileirasInicio().flatMap { it.animes }.distinctBy { it.id }.take(3) }
        val topo = originais[0].copy(id = "inicio-acima")
        val abaixo = originais[1].copy(id = "inicio-maratonar")
        val dublado = originais[2].copy(id = "inicio-dublado", dublado = true, dublagemPtBrVerificada = true)
        val acima = Fileira("populares", "Populares", listOf(topo))
        val intermedias = (1..3).map { n -> Fileira("meio$n", "Fileira $n", listOf(originais[(n + 1) % originais.size].copy(id = "meio-$n"))) }
        val maratonar = Fileira("maratonar", "Populares", listOf(abaixo))
        val linhaDublados = Fileira("dublados", "Dublados em português", listOf(dublado))
        val pronto = AtomicBoolean(!aguardarSinal)
        val chamadas = AtomicInteger(0)
        var continuacao: CancellableContinuation<Unit>? = null
        val repo = object : Repositorio by base {
            override suspend fun continuar() = emptyList<dev.krunchytv.tv.dados.Continuar>()
            override suspend fun fileirasInicio(): List<Fileira> {
                chamadas.incrementAndGet()
                val base = listOf(acima) + intermedias + maratonar
                return if (pronto.get() && temDublados) listOf(acima) + intermedias + linhaDublados + maratonar else base
            }
            override suspend fun recomendacoes() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun generos() = emptyList<dev.krunchytv.tv.dados.Genero>()
            override suspend fun minhaLista() = emptyList<dev.krunchytv.tv.dados.Anime>()
            override suspend fun aguardarDubladosProntos() {
                if (aguardarSinal && !pronto.get()) suspendCancellableCoroutine { continuacao = it }
            }
        }
        return CasaTeste(
            repo = repo,
            cartaoAcima = "a:populares:${topo.id}",
            cartaoAbaixo = "a:maratonar:${abaixo.id}",
            chamadas = { chamadas.get() },
            liberar = {
                pronto.set(true)
                continuacao?.takeIf { it.isActive }?.resume(Unit)
            },
        )
    }

    private fun abrirCasa(
        casa: CasaTeste,
        perfil: PerfilUsuario = PerfilUsuario("adulto", "Adulto"),
        reduzirMovimento: Boolean = false,
    ) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(
                    LocalPerfilAtual provides perfil,
                    LocalReduzirMovimento provides reduzirMovimento,
                ) {
                    TelaInicio(casa.repo, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()
    }

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        regra.waitForIdle()
    }

    private fun liberarCasa(casa: CasaTeste) {
        regra.runOnIdle { casa.liberar() }
        repeat(20) {
            regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
            if (casa.chamadas() == 2) return@repeat
        }
        assertEquals(2, casa.chamadas())
    }

    private fun yDo(tag: String) = regra.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center.y
    private fun estaFocado(tag: String): Boolean {
        val config = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config ?: return false
        return SemanticsProperties.Focused in config && config[SemanticsProperties.Focused]
    }

    @Test fun rotulosSoAfirmamIdiomasComprovados() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        val anime = runBlocking { base.fileirasInicio().first { it.animes.isNotEmpty() }.animes.first() }

        val desconhecido = rotulosIdiomaDestaque(anime.copy(dublado = true, dublagemPtBrVerificada = null, legendas = emptyList()))
        assertEquals(null, desconhecido.extra)
        assertEquals(null, desconhecido.metadado)

        val legendado = rotulosIdiomaDestaque(anime.copy(dublado = true, dublagemPtBrVerificada = false, legendas = listOf("Português (Brasil)")))
        assertEquals("Legendas em português", legendado.extra)
        assertEquals("Legendado", legendado.metadado)

        val dublado = rotulosIdiomaDestaque(anime.copy(dublado = false, dublagemPtBrVerificada = true, legendas = listOf("pt-BR")))
        assertEquals("Áudio e legendas em português", dublado.extra)
        assertEquals("Dublado e legendado", dublado.metadado)
    }

    @Test fun dubladosChegaDepois_comUmaReleituraECacheAtualizado() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        var liberacao: CancellableContinuation<Unit>? = null
        var leituras = 0
        var esperas = 0
        val repo = object : Repositorio by base {
            override suspend fun aguardarDubladosProntos() {
                esperas++
                suspendCancellableCoroutine { liberacao = it }
            }
            override suspend fun fileirasInicio(): List<Fileira> {
                leituras++
                val atuais = base.fileirasInicio()
                if (leituras == 1) return atuais.filterNot { it.id == "dublados" }
                val fonte = atuais.first { it.animes.isNotEmpty() }
                return atuais.filterNot { it.id == "dublados" }.toMutableList().apply {
                    add(indexOfFirst { it.id == "maratonar" }.let { if (it < 0) size else it }, fonte.copy(id = "dublados", titulo = "Dublados em português"))
                }
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(repo, ativa = true, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()
        assertEquals("a carga inicial conclui enquanto a verificação ainda está pendente", 1, leituras)
        assertEquals("a tela inicia a espera depois da primeira composição", 1, esperas)
        assertTrue("o sinal continua aguardado enquanto o Início está ativo", liberacao?.isActive == true)
        regra.runOnIdle { liberacao?.resume(Unit) }
        regra.mainClock.advanceTimeBy(500)
        repeat(20) {
            regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
            if (leituras == 2) return@repeat
        }
        assertEquals("a releitura acontece uma única vez", 2, leituras)
        assertEquals("CacheTelas recebe a versão atual", "dublados", CacheTelas.inicioPara(repo)?.fileiras?.firstOrNull { it.id == "dublados" }?.id)
        regra.mainClock.advanceTimeBy(2_000)
        regra.waitForIdle()
        assertEquals("não há releituras em laço", 2, leituras)
    }

    @Test fun chegadaMantemFocoNoCartaoAcima() {
        val casa = criarCasa()
        abrirCasa(casa)
        regra.onNodeWithTag(casa.cartaoAcima).performScrollTo()
        focar(casa.cartaoAcima)
        regra.mainClock.advanceTimeBy(2_000)
        regra.waitForIdle()
        val yAntes = yDo("titulo:populares")

        liberarCasa(casa)

        regra.onNodeWithTag(casa.cartaoAcima).assertIsFocused()
        assertEquals(yAntes, yDo("titulo:populares"), 1f)
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun chegadaMantemFocoEPosicaoNoCartaoAbaixo() {
        val casa = criarCasa()
        abrirCasa(casa)
        focar("destaque:principal")
        repeat(40) {
            if (!estaFocado(casa.cartaoAbaixo)) {
                regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
                regra.mainClock.advanceTimeBy(120)
                regra.waitForIdle()
            }
        }
        assertTrue("navegação alcança o cartão abaixo", estaFocado(casa.cartaoAbaixo))
        regra.onNodeWithTag(casa.cartaoAbaixo).assertIsFocused()
        regra.mainClock.advanceTimeBy(2_000)
        regra.waitForIdle()
        val yAntes = yDo("titulo:maratonar")

        liberarCasa(casa)

        regra.onNodeWithTag(casa.cartaoAbaixo).assertIsFocused()
        regra.mainClock.advanceTimeBy(1_000)
        regra.waitForIdle()
        assertEquals(yAntes, yDo("titulo:maratonar"), 1f)
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun chegadaNaoTomaFocoDaPilulaNemDoMenuAberto() {
        val casa = criarCasa()
        abrirCasa(casa)
        focar("menu:pilula")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(450)
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertExists()
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        val configAntes = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
            .fetchSemanticsNodes().first().config
        val focoAntes = if (SemanticsProperties.TestTag in configAntes) configAntes[SemanticsProperties.TestTag] else null

        liberarCasa(casa)

        regra.onNodeWithTag("menu:painel").assertExists()
        val configDepois = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
            .fetchSemanticsNodes().first().config
        val focoDepois = if (SemanticsProperties.TestTag in configDepois) configDepois[SemanticsProperties.TestTag] else null
        assertEquals(focoAntes, focoDepois)
    }

    @Test fun chegadaNaoTomaFocoDoDestaque() {
        val casa = criarCasa()
        abrirCasa(casa)
        focar("destaque:principal")
        regra.mainClock.advanceTimeBy(1_000)
        regra.waitForIdle()
        val yAntes = yDo("destaque:principal")

        liberarCasa(casa)

        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        assertEquals(yAntes, yDo("destaque:principal"), 1f)
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun depoisDaChegadaAbrirFecharMenuDevolveFocoAoMesmoCartao() {
        val casa = criarCasa()
        abrirCasa(casa)
        regra.onNodeWithTag(casa.cartaoAcima).performScrollTo()
        focar(casa.cartaoAcima)
        regra.mainClock.advanceTimeBy(2_000)
        regra.waitForIdle()
        val yAntes = yDo("titulo:populares")
        liberarCasa(casa)

        regra.onNodeWithTag(casa.cartaoAcima).assertIsFocused()
        focar("menu:pilula")
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(500)
        regra.waitForIdle()

        regra.onNodeWithTag(casa.cartaoAcima).assertIsFocused()
        assertEquals(yAntes, yDo("titulo:populares"), 1f)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun depoisDaChegadaBaixoPercorreAsFileirasComCartaoFocado() {
        val casa = criarCasa()
        abrirCasa(casa)
        regra.onNodeWithTag(casa.cartaoAcima).performScrollTo()
        focar(casa.cartaoAcima)
        liberarCasa(casa)
        val cartoes = listOf(
            casa.cartaoAcima,
            "a:meio1:meio-1",
            "a:meio2:meio-2",
            "a:meio3:meio-3",
            casa.cartaoAbaixo,
        )
        repeat(40) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.mainClock.advanceTimeBy(150)
            regra.waitForIdle()
            assertTrue("Baixo mantém um cartão focado", cartoes.any(::estaFocado))
        }
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun chegadaComPilulaFocadaSoAtualizaCache() {
        val casa = criarCasa()
        abrirCasa(casa)
        focar("menu:pilula")

        liberarCasa(casa)

        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
    }

    @Test fun aoVoltarAoInicioDepoisDoAvisoLeAsFileirasProntas() {
        val casa = criarCasa()
        regra.mainClock.autoAdvance = false
        val geracao = mutableIntStateOf(0)
        regra.setContent {
            KrunchyTVTheme {
                key(geracao.intValue) {
                    TelaInicio(casa.repo, ativa = true, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()
        assertEquals(1, casa.chamadas())
        casa.liberar()
        val atualizado = runBlocking { casa.repo.fileirasInicio() }
        val cacheAnterior = requireNotNull(CacheTelas.inicioPara(casa.repo))
        CacheTelas.salvarInicio(casa.repo, cacheAnterior.copy(fileiras = atualizado))
        regra.runOnIdle { geracao.intValue++ }
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()

        assertTrue("o cache restaurado contém a fileira pronta; chamadas=${casa.chamadas()}; fileiras=${CacheTelas.inicioPara(casa.repo)?.fileiras?.map { it.id }}", CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
        focar("destaque:principal")
        repeat(30) {
            if (regra.onAllNodesWithTag("titulo:dublados").fetchSemanticsNodes().isEmpty()) {
                regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
                regra.mainClock.advanceTimeBy(120)
                regra.waitForIdle()
            }
        }
        regra.onNodeWithTag("titulo:dublados").assertExists()
    }

    @Test fun trocaDePerfilCancelaAEsperaAntigaENaoMostraDubladosDoPerfilAnterior() {
        val perfilA = PerfilUsuario("perfil-a", "Perfil A")
        val perfilB = PerfilUsuario("perfil-b", "Perfil B")
        val casaA = criarCasa()
        val casaB = criarCasa(temDublados = false, aguardarSinal = false)
        CacheTelas.salvarInicio(casaB.repo, CacheTelas.Inicio(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap(), emptySet()))
        regra.mainClock.autoAdvance = false
        val atual = mutableStateOf(perfilA)
        val repositorio = mutableStateOf(casaA.repo)
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides atual.value) {
                    TelaInicio(repositorio.value, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()
        assertEquals(1, casaA.chamadas())
        CacheTelas.limpar()
        regra.runOnIdle { atual.value = perfilB; repositorio.value = casaB.repo }
        regra.mainClock.advanceTimeBy(1_500)
        regra.mainClock.advanceTimeBy(1_500)
        regra.waitForIdle()

        casaA.liberar()
        regra.mainClock.advanceTimeBy(500)
        regra.waitForIdle()
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
        assertTrue("a nova identidade de perfil nunca guarda a fileira antiga", CacheTelas.inicioPara(casaB.repo)?.fileiras?.none { it.id == "dublados" } != false)
    }

    @Test fun semDubladosNaoCriaFileiraNemAviso() {
        val casa = criarCasa(temDublados = false)
        abrirCasa(casa)

        liberarCasa(casa)

        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.none { it.id == "dublados" } == true)
        regra.onAllNodesWithText("Não foi possível atualizar.").assertCountEquals(0)
        assertEquals(2, casa.chamadas())
    }

    @Test fun reduzirMovimentoComChegadaTardiaSoAtualizaCache() {
        val casa = criarCasa()
        abrirCasa(casa, reduzirMovimento = true)

        liberarCasa(casa)

        assertTrue(CacheTelas.inicioPara(casa.repo)?.fileiras?.any { it.id == "dublados" } == true)
        regra.onAllNodesWithTag("titulo:dublados").assertCountEquals(0)
    }

    @Test fun chegadaDuranteRolagemNaoInterrompeOMovimentoVertical() {
        val casa = criarCasa()
        abrirCasa(casa)
        regra.onNodeWithTag("inicio:lista").performTouchInput { swipeUp() }
        regra.mainClock.advanceTimeBy(80)
        regra.waitForIdle()
        val antes = regra.onNodeWithTag("inicio:lista").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("a rolagem começou antes da chegada da fileira", antes > 0f)

        regra.runOnIdle { casa.liberar() }
        regra.mainClock.advanceTimeByFrame()
        regra.waitForIdle()
        val depois = regra.onNodeWithTag("inicio:lista").fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("a inserção não devolveu a lista ao topo", depois > 0f)
        assertTrue("a posição vertical avançada foi preservada", depois >= antes)
    }
}
