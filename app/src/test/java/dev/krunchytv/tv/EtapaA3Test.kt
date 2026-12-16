package dev.krunchytv.tv

import android.content.Context
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class EtapaA3Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun esperarArteDestaque(urlEsperada: String) {
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("destaque:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(ChaveArteDestaque) == urlEsperada
        }
        regra.waitForIdle()
    }

    private fun avancarRelogioMs(ms: Long) {
        val passo = 100L
        var restante = ms
        while (restante > 0L) {
            val agora = minOf(passo, restante)
            ShadowLooper.idleMainLooper(agora, TimeUnit.MILLISECONDS)
            regra.mainClock.advanceTimeBy(agora)
            restante -= agora
        }
        regra.waitForIdle()
    }

    @Test
    fun pontosDestaqueTransicao400msECapturas() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        // Captura a3_pontos_meio: barra a 50% (4s de 8s), preenchimento recortado dentro da pílula.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        // Só gira com o foco fora dos botões do destaque: pílula do menu durante os 4 s.
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        avancarRelogioMs(4_000L)
        capturar("a3_pontos_meio")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()

        // Vai ao botão ">" para disparar troca de anime e capturar o meio da transição de 400 ms.
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("destaque:proximo").assertIsFocused()

        regra.mainClock.autoAdvance = false
        try {
            regra.onRoot().performKeyInput {
                keyDown(Key.DirectionCenter)
                keyUp(Key.DirectionCenter)
            }
            // O clique chega no próximo quadro: espera o 1º ponto virar ponto comum e conta os 120 ms daí.
            var espera = 0
            while (regra.onAllNodesWithTag("destaque:ponto:0").fetchSemanticsNodes().isEmpty() && espera++ < 60) {
                regra.mainClock.advanceTimeBy(16L)
            }
            // Avança 120 ms (meio visual da curva de 400 ms): anterior encolhendo e nova crescendo juntas.
            var t = 0L
            while (t < 120L) {
                regra.mainClock.advanceTimeBy(16L)
                t += 16L
            }
            val anterior = regra.onNodeWithTag("destaque:ponto:0").getBoundsInRoot()
            val nova = regra.onNodeWithTag("destaque:progresso").getBoundsInRoot()
            val larguraAnterior = anterior.right.value - anterior.left.value
            val larguraNova = nova.right.value - nova.left.value
            assertTrue("Anterior deveria estar encolhendo (entre 5 e 23 dp), foi $larguraAnterior", larguraAnterior in 5f..23f)
            assertTrue("Nova deveria estar crescendo (entre 5 e 23 dp), foi $larguraNova", larguraNova in 5f..23f)
            capturar("a3_pontos_troca")

            // Termina os 400 ms da transição: anterior volta a 4 dp e nova chega a 24 dp.
            while (t < 450L) {
                regra.mainClock.advanceTimeBy(16L)
                t += 16L
            }
            val anteriorFim = regra.onNodeWithTag("destaque:ponto:0").getBoundsInRoot()
            val novaFim = regra.onNodeWithTag("destaque:progresso").getBoundsInRoot()
            assertTrue("Anterior deveria voltar a ~4 dp", (anteriorFim.right.value - anteriorFim.left.value) <= 4.5f)
            assertTrue("Nova deveria chegar a ~24 dp", (novaFim.right.value - novaFim.left.value) >= 23.5f)
        } finally {
            regra.mainClock.autoAdvance = true
        }
    }

    private fun medirSubidaMs(tagSecaoOrigem: String, tagSecaoDestino: String): Long {
        val yInicial = regra.onNodeWithTag(tagSecaoOrigem).getBoundsInRoot().top.value
        regra.mainClock.autoAdvance = false
        try {
            regra.onRoot().performKeyInput {
                keyDown(Key.DirectionUp)
                keyUp(Key.DirectionUp)
            }
            var t = 0L
            var ultimoY = yInicial
            var ultimoMovimentoMs = 0L
            var primeiroMovimentoMs = -1L
            while (t < 1_000L) {
                regra.mainClock.advanceTimeBy(16L)
                t += 16L
                val y = regra.onNodeWithTag(tagSecaoOrigem).getBoundsInRoot().top.value
                val delta = kotlin.math.abs(y - ultimoY)
                if (delta > 0.25f) {
                    if (primeiroMovimentoMs < 0L) primeiroMovimentoMs = t
                    ultimoMovimentoMs = t
                }
                ultimoY = y
            }
            assertTrue(
                "Subida para $tagSecaoDestino deveria começar logo após a tecla (primeiro=$primeiroMovimentoMs ms, ultimo=$ultimoMovimentoMs ms)",
                primeiroMovimentoMs in 1L..48L,
            )
            return ultimoMovimentoMs
        } finally {
            regra.mainClock.autoAdvance = true
            regra.waitForIdle()
        }
    }

    @Test
    fun subirParaContinuarAssistindoDuraOMesmoTempoQueSubidaEntreFileirasEMantemArtePronta() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        // Desce: destaque -> Continuar (secao:0) -> Em alta (secao:1) -> Novos episódios (secao:2)
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
        }

        // Arte do destaque continua montada e lembrada (não é desmontada ao descer para as fileiras).
        val arteUrlAntes = regra.onAllNodesWithTag("destaque:arte")
            .fetchSemanticsNodes()
            .firstOrNull()
            ?.config
            ?.getOrNull(ChaveArteDestaque)
        assertTrue("Arte do destaque deveria continuar pronta em memória", arteUrlAntes == primeiro.anime.paisagem)

        // 1) Mede subida entre fileiras comuns: secao:2 -> secao:1
        val tempoFileiraComum = medirSubidaMs("secao:2", "secao:1")

        // 2) Mede subida para Continuar assistindo: secao:1 -> secao:0
        dev.krunchytv.tv.ui.contadorComposicaoBlocoDestaque = 0
        dev.krunchytv.tv.ui.contadorDesenhoArteDestaque = 0
        val tempoContinuar = medirSubidaMs("secao:1", "secao:0")
        val composicoesNaSubida = dev.krunchytv.tv.ui.contadorComposicaoBlocoDestaque
        val desenhosArteNaSubida = dev.krunchytv.tv.ui.contadorDesenhoArteDestaque

        val diferenca = kotlin.math.abs(tempoContinuar - tempoFileiraComum)
        assertTrue(
            "Subida para Continuar ($tempoContinuar ms) divergiu mais de 50 ms da subida comum ($tempoFileiraComum ms)",
            diferenca <= 50L,
        )
        assertTrue(
            "Subida para Continuar ($tempoContinuar ms) deveria ficar perto de 650 ms",
            tempoContinuar in 500L..700L,
        )
        assertTrue(
            "Subida para Continuar nao deve recompor BlocoDestaque nem redesenhar Canvas da arte a cada quadro (composicoes=$composicoesNaSubida, desenhosArte=$desenhosArteNaSubida)",
            composicoesNaSubida == 0 && desenhosArteNaSubida <= 1,
        )
    }
}
