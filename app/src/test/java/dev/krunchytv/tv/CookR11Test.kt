package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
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
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.CompletableDeferred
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
class CookR11Test {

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

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private class RepoStub(
        private val travar: Boolean = false,
        private val falhar: Boolean = false,
    ) : Repositorio {
        private val trava = CompletableDeferred<Unit>()
        override suspend fun continuar(): List<Continuar> {
            if (travar) trava.await()
            if (falhar) throw RuntimeException("falha")
            return emptyList()
        }
        override suspend fun fileirasInicio(): List<Fileira> {
            if (travar) trava.await()
            if (falhar) throw RuntimeException("falha")
            return emptyList()
        }
        override suspend fun generos(): List<Genero> {
            if (travar) trava.await()
            if (falhar) throw RuntimeException("falha")
            return emptyList()
        }
        override suspend fun animesDoGenero(id: String): List<Anime> = emptyList()
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun alternarMinhaLista(animeId: String) {}
        override suspend fun crunchylistas(): List<Fileira> = emptyList()
        override suspend fun anime(id: String): Anime = throw RuntimeException("falha")
        override suspend fun episodios(animeId: String): List<Episodio> = emptyList()
        override suspend fun buscar(texto: String): List<Anime> = emptyList()
    }

    @Test
    fun estadoCarregandoMostraEsqueletoECaptura() {
        val repo = RepoStub(travar = true)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.onNodeWithTag("inicio:focoCarregando").assertIsFocused()
        capturar("S2_carregando")
    }

    @Test
    fun estadoErroMostraDuasLinhasEBotaoFocadoECaptura() {
        val repo = RepoStub(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar o início.").assertIsDisplayed()
        regra.onNodeWithText("Verifique sua conexão e tente novamente.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
        capturar("S2_erro")
    }

    @Test
    fun estadoVazioMostraUmaLinhaNoLugarDaLista() {
        val repo = RepoStub()
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Sua lista está vazia. Adicione animes pela página deles.").assertIsDisplayed()
    }

    @Test
    fun minhaAreaTituloFocadoAbaixoDe220PxECaptura() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Desce para "Minha lista" (fileira de pôsteres) -> título sobe 13,75 dp mas fica abaixo de y = 110 dp (220 px).
        pressionar(Key.DirectionDown)
        regra.mainClock.advanceTimeBy(700)
        regra.waitForIdle()

        val titulo = regra.onNodeWithTag("titulo:minha_lista").getBoundsInRoot()
        assertTrue(
            "Título 'Minha lista' subido (${titulo.top.value} dp) deve ficar abaixo de 110 dp (220 px)",
            titulo.top.value >= 110f,
        )
        capturar("S6_minha_area")
    }

    @Test
    fun playerControlesAbasESomemApos5sECapturas() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e2",
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.onNodeWithTag("player:controles").assertIsDisplayed()
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // 1. S7_player.png: barra focada no estilo Apple TV.
        capturar("S7_player")

        // 2. S7_player_abas.png: Cima abre abas Info / Legendas / Áudio com painel de vidro.
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionUp)
            keyUp(Key.DirectionUp)
        }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
        // R23-3: painel de Info só abre com OK.
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(160L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:painelAba").assertIsDisplayed()
        capturar("S7_player_abas")

        // Volta para a barra (Baixo) e aguarda 5,5 s sem tecla -> controles somem.
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.onNodeWithTag("player:barra").assertIsFocused()

        regra.mainClock.advanceTimeBy(5_500L)
        regra.onNodeWithTag("player:controles").assertDoesNotExist()
    }
}
