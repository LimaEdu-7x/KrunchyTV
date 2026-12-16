package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.TelaAnime
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR06Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }.comRetomadaPeloProgresso()
    }

    private fun tagFocada(): String {
        val nos = regra.onAllNodes(isFocused()).fetchSemanticsNodes()
        return nos.firstOrNull()?.config?.getOrNull(SemanticsProperties.TestTag).orEmpty()
    }

    private fun esperarArteAnime(urlEsperada: String) {
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("anime:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(ChaveArteDestaque) == urlEsperada
        }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun trocarDeTemporadaSoComOFocoEDetalhesAbreEFechaComVoltar() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        // Abre painel de detalhes via botão Informação (Direita 3x -> OK) e fecha com Voltar devolvendo o foco.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        val epAtual = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .firstOrNull { it.progressoSeg > 0 }
        val sinopseEp = epAtual?.sinopse?.takeIf { it.isNotBlank() }
        if (sinopseEp != null) {
            regra.onNodeWithText(sinopseEp).assertIsDisplayed()
        }
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
        }
        regra.onNodeWithText("MAPPA").assertIsDisplayed()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("anime:detalhes").assertDoesNotExist()
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()

        // Desce para episódio (T2) -> sobe para aba T2 -> Esquerda para T1 (sem OK!) -> Baixo vai para episódio da T1.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        assertTrue("Esperado episódio da T2, veio ${tagFocada()}", tagFocada().startsWith("ep:113415-t2"))

        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()

        // Sem apertar OK, Baixo já leva ao episódio da Temporada 1.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        assertTrue("Esperado episódio da T1, veio ${tagFocada()}", tagFocada().startsWith("ep:113415-t1"))
    }

    @Test
    fun capturasCookR06PaginaDoAnime() {
        val repo = repositorio()
        val anime = kotlinx.coroutines.runBlocking { repo.anime("113415") }
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteAnime(anime.paisagem)
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        // 1. S3_topo.png: foco no botão principal, prévia de episódios na borda inferior.
        capturar("S3_topo")

        // 2. S3_detalhes.png: abrir painel de detalhes pelo botão i.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        capturar("S3_detalhes")

        // Fecha painel de detalhes e volta ao topo.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("anime:detalhes").assertDoesNotExist()

        // 3. S3_episodios.png: desce para episódios, muda para Temporada 1 no foco, foca 2º episódio da T1.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t1e1").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t1e2").assertIsFocused()
        capturar("S3_episodios")
    }
}
