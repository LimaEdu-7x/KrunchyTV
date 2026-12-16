package dev.krunchytv.tv

import org.junit.Assert.assertNotEquals
import kotlinx.coroutines.delay
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.NotaEpisodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorio
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ajustes 9: testes pedidos na revisão da Etapa 2. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9dTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun passar(ms: Long) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key, espera: Long = 600L) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar(espera)
    }

    private fun esperar(tag: String) = regra.waitUntil(10_000) {
        regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun rolagemRapidaConsultaSoOndeParaEUsaOCache() {
        CacheTelas.limpar()
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val chamadas = mutableListOf<String>()
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String): List<Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..8).map { modelo.copy(id = "e$it", temporada = 1, numero = it, curtidas = null, progressoSeg = 0) }
            }

            override suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio {
                chamadas += episodioId
                return NotaEpisodio(10, 0, 10)
            }
        }
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        esperar("botao:episodios")
        regra.onNodeWithTag("botao:episodios").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter, 1_500L)
        val inicial = chamadas.toList()
        assertEquals(1, inicial.size)
        regra.mainClock.autoAdvance = false
        repeat(3) { tecla(Key.DirectionRight, 100L) }
        passar(1_500L)
        assertEquals("só o episódio onde o foco parou", 2, chamadas.size)
        repeat(3) { tecla(Key.DirectionLeft, 100L) }
        passar(1_500L)
        assertEquals("voltar a um já consultado usa o cache", 2, chamadas.size)
    }

    /** Como o PerfisReais: a lista é uma cópia que só muda em recarregar(). */
    private class PerfisComCopia(private val falso: PerfisRepositorioFalso) :
        PerfisRepositorio by falso, PerfisGerenciamento by falso {
        private var copia by mutableStateOf(falso.listar())
        override val limitePerfis: Int get() = falso.limitePerfis
        override fun listar(): List<PerfilUsuario> = copia
        // O tentarDeNovo() real é assíncrono: aqui ele nunca chega a tempo.
        override fun tentarDeNovo() = Unit
        override suspend fun recarregar() {
            delay(500)
            copia = falso.listar()
        }
    }

    @Test
    fun perfilCriadoApareceNaListaSemReabrirOApp() {
        val perfis = PerfisComCopia(PerfisRepositorioFalso())
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(perfisRepositorio = perfis, telaInicial = true, aoEscolherPerfil = {}, aoVoltar = {})
            }
        }
        esperar("perfis:adicionar")
        regra.onNodeWithTag("perfis:adicionar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:nome")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:subtela_nome")
        tecla(Key.DirectionCenter)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar(600L)
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter, 1_000L)
        esperar("perfis:item:perfil_5")
        regra.onNodeWithTag("perfis:item:perfil_5").assertIsDisplayed()
    }

    @Test
    fun depoisDeSalvarOEditorReabreComOValorNovo() {
        val falso = PerfisRepositorioFalso()
        val salvos = mutableListOf<DadosPerfilEdicao>()
        val perfis = PerfisComCopia(falso)
        val gravando = object : PerfisGerenciamento by falso {
            override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao) =
                falso.editarPerfil(perfilId, dados).also { salvos += dados }
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfis,
                    perfisGerenciamento = gravando,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }
        esperar("perfis:item:perfil1")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("perfis:gerenciar:tela")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:tela")
        regra.onNodeWithTag("perfil:editar:fundo").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        esperar("perfil:fundo:grade")
        passar(600L)
        tecla(Key.DirectionRight)
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter, 1_500L)
        esperar("perfis:gerenciar:tela")
        // Reabre e salva sem mexer: tem de ir o fundo novo, não o antigo.
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:tela")
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter, 1_500L)
        assertEquals(2, salvos.size)
        assertNotEquals("file:///android_asset/img/paisagem/101922.webp", salvos[0].fundoUrl)
        assertEquals(salvos[0].fundoUrl, salvos[1].fundoUrl)
    }

    @Test
    fun fadeDaPaginaNovaComecaTransparenteETerminaOpaco() {
        var pagina by mutableStateOf("inicio")
        var alfa: () -> Float = { -1f }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            val fade = lembrarFadeDePagina(pagina, reduzirMovimento = false)
            alfa = { fade.value }
        }
        passar(32L)
        assertEquals("a primeira página não anima", 1f, alfa(), 0.001f)
        regra.runOnUiThread { pagina = "anime" }
        val quadros = (1..10).map {
            regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
            alfa()
        }
        assertTrue("nasce transparente: $quadros", quadros.any { it < 0.3f })
        assertTrue("passa pelo meio do fade: $quadros", quadros.any { it > 0f && it < 1f })
        passar(400L)
        assertEquals(1f, alfa(), 0.001f)
    }
}
