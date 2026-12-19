package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.NotaFonte
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.Trecho
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912CorrecoesTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(260L)
            regra.waitForIdle()
        }
    }

    private fun passarFrames(ms: Long = 450L) {
        var t = 0L
        while (t < ms) {
            regra.mainClock.advanceTimeBy(16L)
            regra.waitForIdle()
            t += 16L
        }
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        passarFrames(450L)
    }

    // M1a: abrir anime com progresso no meio da temporada mantém a fileira no episódio atual (não volta ao E1).
    @Test
    fun m1_abrirAnimeComProgressoNoMeioMantemFileiraNoEpisodioAtual() {
        val base = repositorio()
        val eps = (1..10).map { n ->
            Episodio(
                id = "ep-$n",
                animeId = "113415",
                temporada = 1,
                numero = n,
                titulo = "Episódio $n",
                duracaoSeg = 1440,
                miniatura = "",
                progressoSeg = if (n == 8) 300 else 0,
            )
        }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 10))
            override suspend fun episodios(animeId: String) = eps
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = eps
            override suspend fun retomada(animeId: String) = Retomada("ep-8", 1, 8, false)
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(900L)
        regra.waitForIdle()

        // Já ao abrir (antes de qualquer navegação), o ep-8 deve estar visível na fileira (não rolado ao E1).
        regra.onNodeWithTag("ep:ep-8").assertIsDisplayed()
        pressionar(Key.DirectionDown)
        passarFrames(750L)
        regra.onNodeWithTag("ep:ep-8").assertIsDisplayed()
    }

    // M1b: rolar da temporada 1 até a 31 carrega T31 e acompanha na lista de episódios.
    @Test
    fun m1_puloTemporada1Ate31AcompanhaNaListaDeEpisodios() {
        val base = repositorio()
        val temps = (1..31).map { Temporada(it, "Temporada $it", 3) }
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = temps
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
                if (temporada == 31) delay(50L)
                return (1..3).map { n ->
                    Episodio("t${temporada}-e$n", animeId, temporada, n, "T$temporada E$n", 1440, "")
                }
            }
            override suspend fun episodios(animeId: String) = episodiosDaTemporada(animeId, 1)
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Desce do botão principal para o episódio e sobe para a aba Temporada 1.
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight, vezes = 30)
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        // Episódio 1 da temporada 31 deve estar visível na fileira.
        regra.onNodeWithTag("ep:t31-e1").assertIsDisplayed()
    }

    // M3 item 5: botão principal com COMPLETO e sem selo.
    @Test
    fun m3_item5_botaoPrincipalCompletoESemSelo() {
        val base = repositorio()
        val repoCompleto = object : Repositorio by base {
            override suspend fun anime(id: String): Anime = base.anime(id).copy(visto = Visto.COMPLETO)
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repoCompleto, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        assertTrue(regra.onAllNodesWithText("Completo").fetchSemanticsNodes().size >= 2)
    }

    @Test
    fun m3_item5_botaoPrincipalSemSeloMostraAssistirOuContinuar() {
        val base = repositorio()
        val epUnico = listOf(Episodio("sem-selo-e1", "113415", 1, 1, "Ep 1", 1400, "", progressoSeg = 120))
        val repoSemSelo = object : Repositorio by base {
            override suspend fun anime(id: String): Anime = base.anime(id).copy(visto = null)
            override suspend fun temporadas(animeId: String) = listOf(Temporada(1, "Temporada 1", 1))
            override suspend fun episodios(animeId: String) = epUnico
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = epUnico
            override suspend fun retomada(animeId: String) = Retomada("sem-selo-e1", 1, 1, false)
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repoSemSelo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        assertTrue(regra.onAllNodesWithText("Continuar T1 E1").fetchSemanticsNodes().isNotEmpty())
    }

    // M3 item 7: apagar uma lista de fato em Minha área e fechar -> foco volta a Minhas listas (nunca pílula).
    @Test
    fun m3_item7_apagarListaDeFatoEFecharDevolveFocoAoBotaoMinhasListas() {
        val base = repositorio()
        val animeExemplo = kotlinx.coroutines.runBlocking { base.anime("113415") }
        val listas = mutableListOf(
            Fileira("l1", "Assistir depois", listOf(animeExemplo)),
            Fileira("l2", "Para Apagar", listOf(animeExemplo)),
        )
        var apagada = false
        val repo = object : Repositorio by base {
            override suspend fun crunchylistas(): List<Fileira> = listas.toList()
            override suspend fun apagarLista(listaId: String) {
                listas.removeAll { it.id == listaId }
                apagada = true
            }
        }

        regra.mainClock.autoAdvance = false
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
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        repeat(6) {
            val focado = runCatching {
                regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsFocused()
                true
            }.getOrDefault(false)
            if (!focado) pressionar(Key.DirectionDown)
        }
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("listas:tela").assertIsDisplayed()

        // Entra na lista "Para Apagar", vai em Editar -> Apagar lista -> Confirmar.
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        pressionar(Key.DirectionRight, vezes = 2) // minha_lista -> l1 -> l2
        pressionar(Key.DirectionCenter) // abre lista l2
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        pressionar(Key.DirectionUp) // sobe do primeiro pôster para barra (Ordenar)
        pressionar(Key.DirectionRight, vezes = 2) // Ordenar -> Filtrar -> Editar
        pressionar(Key.DirectionCenter)
        pressionar(Key.DirectionDown) // Apagar lista
        pressionar(Key.DirectionCenter)
        pressionar(Key.DirectionRight) // Confirmar Apagar
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        assertTrue("Lista deveria ter sido apagada de fato", apagada)

        // Fecha Minhas listas -> foco deve voltar para "Minhas listas", nunca para a pílula.
        voltar()
        passarFrames(1000L)
        regra.onNodeWithTag("listas:tela").assertDoesNotExist()
        regra.onNodeWithTag("acao:minhaArea:acoes:listas").assertIsDisplayed()
        val focado = regra.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
            .mapNotNull { node ->
                if (androidx.compose.ui.semantics.SemanticsProperties.TestTag in node.config) {
                    node.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
                } else null
            }
        assertTrue("Foco deveria estar em acao:minhaArea:acoes:listas, mas estava em $focado", focado.contains("acao:minhaArea:acoes:listas"))
    }

    // M3 item 9: Ajustes lista principal Esquerda abre menu; entrar em Geral/Legenda com OK e sair com Voltar.
    @Test
    fun m3_item9_ajustesListaPrincipalEsquerdaAbreMenuESecoesGeralLegendaMantemFoco() {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(aoEscolherAba = {})
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()
        // Esquerda na lista principal abre o menu lateral.
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("menu:Ajustes").assertIsFocused()
        voltar()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        // Entra em Geral (Reproducao) com OK e sai com Voltar.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:reproducao:qualidade").assertIsFocused()
        voltar()
        regra.onNodeWithTag("ajustes:secao:Reproducao").assertIsFocused()

        // Entra em Legenda (AudioELegendas) com OK, aperta Esquerda sem perder foco e sai com Voltar.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        pressionar(Key.DirectionLeft)
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
        voltar()
        regra.onNodeWithTag("ajustes:secao:AudioELegendas").assertIsFocused()
    }

    // M3 item 10: pulo automático no fim da contagem de 5 s + posição real sem preview.
    @Test
    fun m3_item10_puloAutomaticoPulaSozinhoNoFimDaContagem() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarPularAberturaAuto(contexto, true)
        val repo = repositorio()
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun trechosParaPular(idEp: String) = listOf(
                Trecho(TipoTrecho.ABERTURA, inicio = 30, fim = 120),
            )
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 29,
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        voltar() // player limpo

        // Entra na abertura em 30 s -> mostra contagem; após 5,5 s pula sozinho para 120 s (2:00).
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertIsDisplayed()

        regra.mainClock.advanceTimeBy(5_500L)
        regra.waitForIdle()
        pressionar(Key.DirectionUp) // abre controles para ler tempo real
        val tempo = regra.onNodeWithTag("player:tempoDecorrido")
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue("Esperava pulo automático para >= 2:00 (tempo=$tempo)", tempo.startsWith("2:"))

        PreferenciasApp.salvarPularAberturaAuto(contexto, false)
    }
}
