package dev.krunchytv.tv

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaGenero
import dev.krunchytv.tv.ui.TelaGeneros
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

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EstadosTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private class RepoControlado(
        var falhar: Boolean = false,
        var mensagemErro: String = "Internal HTTP 503 technical error",
        val travar: Boolean = false,
        var continuarLista: List<Continuar> = emptyList(),
        var fileirasLista: List<Fileira> = emptyList(),
        var crunchylistasLista: List<Fileira> = emptyList(),
    ) : Repositorio {
        val porta = CompletableDeferred<Unit>()
        val animeExemplo = Anime(
            id = "1",
            titulo = "Anime Teste",
            sinopse = "Sinopse",
            ano = 2024,
            generos = listOf("acao"),
            classificacao = "14",
            dublado = true,
            episodioNovo = false,
            poster = "",
            paisagem = "",
        )
        val epExemplo = Episodio("e1", "1", 1, 1, "Episódio 1", 1200, "", 100)

        private suspend fun checar() {
            if (travar) porta.await()
            if (falhar) throw IllegalStateException(mensagemErro)
        }

        override suspend fun continuar(): List<Continuar> {
            checar()
            return continuarLista
        }

        override suspend fun fileirasInicio(): List<Fileira> {
            checar()
            return fileirasLista
        }

        override suspend fun generos(): List<Genero> {
            checar()
            return emptyList()
        }

        override suspend fun animesDoGenero(id: String): List<Anime> {
            checar()
            return emptyList()
        }

        override suspend fun minhaLista(): List<Anime> {
            checar()
            return emptyList()
        }

        override suspend fun alternarMinhaLista(animeId: String) {}

        override suspend fun crunchylistas(): List<Fileira> {
            checar()
            return crunchylistasLista
        }

        override suspend fun anime(id: String): Anime {
            checar()
            return animeExemplo
        }

        override suspend fun episodios(animeId: String): List<Episodio> {
            checar()
            return listOf(epExemplo)
        }

        override suspend fun buscar(texto: String): List<Anime> {
            checar()
            return emptyList()
        }
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun estadoVazioMinhaAreaMostraMensagemEFocaMenu() {
        val repo = RepoControlado()
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(repo, abaAtiva = Aba.MinhaArea, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Sua lista está vazia. Adicione animes pela página deles.").assertIsDisplayed()
        regra.onNodeWithTag("menu:MinhaArea").assertIsFocused()
        capturar("jvm_estado_minha_area_vazia")
    }

    @Test
    fun soMinhaListaVaziaMostraOutrasFileirasETituloMinhaLista() {
        val repo = RepoControlado()
        repo.continuarLista = listOf(Continuar(repo.animeExemplo, repo.epExemplo))
        repo.crunchylistasLista = listOf(Fileira("cl1", "Favoritos", listOf(repo.animeExemplo)))

        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(repo, abaAtiva = Aba.MinhaArea, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()

        regra.onNodeWithText("Continuar assistindo").assertIsDisplayed()
        regra.onNodeWithText("Minha lista").assertIsDisplayed()
        regra.onNodeWithText("Sua lista está vazia. Adicione animes pela página deles.").assertIsDisplayed()
        regra.onNodeWithText("Favoritos").assertIsDisplayed()
        regra.onNodeWithTag("c:${repo.animeExemplo.id}").assertIsFocused()
    }

    @Test
    fun estadoVazioGenerosFocaMenu() {
        val repo = RepoControlado()
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(repo, abaAtiva = Aba.Generos, aoEscolherAba = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Nenhum gênero disponível.").assertIsDisplayed()
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
    }

    @Test
    fun estadoVazioGenero() {
        val repo = RepoControlado()
        regra.setContent {
            KrunchyTVTheme {
                TelaGenero("acao", repo, aoAbrirAnime = {}, aoVoltar = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Nenhum anime neste gênero.").assertIsDisplayed()
    }

    @Test
    fun estadoErroInicioMostraFraseFixaSemTituloRepetidoERecupera() {
        val repo = RepoControlado(falhar = true, mensagemErro = "HTTP 503 Service Unavailable")
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(repo, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar o início.").assertIsDisplayed()
        regra.onNodeWithText("HTTP 503 Service Unavailable").assertDoesNotExist()
        regra.onNodeWithText("Não foi possível carregar").assertDoesNotExist()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
        capturar("jvm_estado_erro")

        repo.falhar = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithText("Nada por aqui ainda.").assertIsDisplayed()
    }

    @Test
    fun estadoErroGenerosFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(repo, abaAtiva = Aba.Generos, aoEscolherAba = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        // R21 D1: Gêneros exibe o popup de erro com ID estável e foco inicial em "Tentar de novo".
        regra.onNodeWithTag("erro:popup").assertIsDisplayed()
        regra.onNodeWithTag("erro:id").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoErroGeneroFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaGenero("acao", repo, aoAbrirAnime = {}, aoVoltar = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar o gênero.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoErroMinhaAreaFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(repo, abaAtiva = Aba.MinhaArea, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar sua área.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoErroBuscarFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(repo, abaAtiva = Aba.Buscar, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível carregar os gêneros.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoErroAnimeFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repo, "1", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível abrir o anime.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoErroPlayerFocaTentar() {
        val repo = RepoControlado(falhar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repo, "1", "e1")
            }
        }
        regra.waitForIdle()
        regra.onNodeWithText("Não foi possível abrir o episódio.").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }

    @Test
    fun estadoCarregandoInicioFocaConteudoECapturaEsqueletos() {
        val repo = RepoControlado(travar = true)
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(repo, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("inicio:focoCarregando").assertIsFocused()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        capturar("jvm_estado_carregando")
    }

    @Test
    fun seMudarDeItemNoMenuDuranteCarregamentoNaoRoubaFoco() {
        val repo = RepoControlado(travar = true)
        repo.continuarLista = listOf(Continuar(repo.animeExemplo, repo.epExemplo))
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(repo, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("inicio:focoCarregando").assertIsFocused()
        // A pílula só ganha foco por Up, e o menu só abre por ação do usuário.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").assertIsFocused()

        repo.porta.complete(Unit)
        regra.waitForIdle()

        regra.onNodeWithTag("menu:Generos").assertIsFocused()
    }

    @Test
    fun voltarFuncionaDuranteCarregamentoEmGenero() {
        val repo = RepoControlado(travar = true)
        var voltou = false
        regra.setContent {
            KrunchyTVTheme {
                TelaGenero("acao", repo, aoAbrirAnime = {}, aoVoltar = { voltou = true })
            }
        }
        regra.waitForIdle()
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        assertTrue(voltou)
    }

    @Test
    fun estadoCarregandoAnimeEPlayer() {
        val repo = RepoControlado(travar = true)
        var mostrarPlayer by mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                if (mostrarPlayer) {
                    TelaPlayer(repo, "1", "e1")
                } else {
                    TelaAnime(repo, "1", aoAbrirPlayer = { _, _ -> })
                }
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:carregando").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertDoesNotExist()

        mostrarPlayer = true
        regra.waitForIdle()
        regra.onNodeWithTag("player:carregando").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertDoesNotExist()
    }

    @Test
    fun voltarParaAbaAtivaZeraMudouNoMenuEFocaPrimeiroCartao() {
        val repo = RepoControlado(travar = true)
        repo.continuarLista = listOf(Continuar(repo.animeExemplo, repo.epExemplo))
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(repo, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("inicio:focoCarregando").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        regra.onNodeWithTag("menu:pilula").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").assertIsFocused()

        regra.onNodeWithTag("menu:Inicio").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        repo.porta.complete(Unit)
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }

    @Test
    fun digitarEApagarDuranteBuscaNaoDeixaErroPreso() {
        val buscaIniciou = CompletableDeferred<Unit>()
        val buscaTravada = CompletableDeferred<Unit>()
        val repo = object : Repositorio {
            val genero = Genero("acao", "Ação", "")
            override suspend fun continuar(): List<Continuar> = emptyList()
            override suspend fun fileirasInicio(): List<Fileira> = emptyList()
            override suspend fun generos(): List<Genero> = listOf(genero)
            override suspend fun animesDoGenero(id: String): List<Anime> = emptyList()
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas(): List<Fileira> = emptyList()
            override suspend fun anime(id: String): Anime = throw UnsupportedOperationException()
            override suspend fun episodios(animeId: String): List<Episodio> = emptyList()
            override suspend fun buscar(texto: String): List<Anime> {
                buscaIniciou.complete(Unit)
                buscaTravada.await()
                return emptyList()
            }
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(repo, abaAtiva = Aba.Buscar, aoEscolherAba = {}, aoAbrirAnime = {}, aoAbrirGenero = {})
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("solo")
        regra.waitUntil(timeoutMillis = 3_000) { buscaIniciou.isCompleted }
        regra.onNodeWithTag("buscar:campo").performTextClearance()
        regra.waitForIdle()

        regra.onNodeWithText("Não foi possível buscar.").assertDoesNotExist()
        regra.onNodeWithTag("erro:tentar").assertDoesNotExist()
        regra.onNodeWithTag("g:acao").assertIsDisplayed()
    }
}
