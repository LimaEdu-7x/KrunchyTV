package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.ui.rotuloAudio
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.AbaPlayer
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.ControladorPlayerReal
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.MotorPlayer
import dev.krunchytv.tv.ui.PainelAbaPlayer
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.opcoesAudioDe
import dev.krunchytv.tv.ui.opcoesLegendasDe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.crypto.spec.SecretKeySpec

/**
 * Ajustes 4: P1 menus de legenda/áudio sem quadro vazio,
 * P2 trickplay sem quadro preto, P3 qualidade marcada na hora, P4 pílula fosca,
 * P5 pílula inteira na Minha área e P6 esqueletos no layout atual.
 * Capturas em build/stills/aj4/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj4Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }.comRetomadaPeloProgresso()
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj4").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(220L)
            regra.waitForIdle()
        }
    }

    private fun comporPlayer(repo: Repositorio, posicaoInicialSeg: Int = 0) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = posicaoInicialSeg,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    // P1: sem dados de áudio, o menu mostra um texto em vez de quadro vazio.
    @Test
    fun menuAudioSemDadosMostraTexto() {
        val base = repoFalso()
        val semFaixas = object : Repositorio by base {
            override suspend fun anime(id: String): Anime {
                val a = base.anime(id)
                return a.copy(audios = emptyList(), legendas = emptyList())
            }
        }
        comporPlayer(semFaixas)
        // Barra -> Up -> Info -> Direita -> Legendas -> Direita -> Áudio -> OK.
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight, 2)
        regra.onNodeWithTag("player:aba:Audio").assertIsDisplayed()
        pressionar(Key.DirectionCenter)
        val vazio = regra.onNodeWithTag("player:audio:vazio")
        vazio.assertIsDisplayed()
        vazio.assertTextEquals("Nenhuma faixa de áudio disponível para este episódio.")
        capturar("menu_audio_vazio_texto")
    }

    // P2: sem BIF, o seek não mostra quadro nem tempo flutuante; o tempo da barra acompanha o seek.
    @Test
    fun trickplaySemBifNaoMostraQuadroPreto() {
        comporPlayer(repoFalso())
        regra.onNodeWithTag("player:barra").assertExists()
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:00")
        // Direita na barra avança 10 s e pede a prévia; sem BIF, nada flutua sobre o episódio.
        pressionar(Key.DirectionRight)
        assertTrue(
            "Sem BIF não pode haver quadro preto nem tempo flutuante",
            regra.onAllNodesWithTag("player:previewSeek").fetchSemanticsNodes().isEmpty(),
        )
        // O tempo da esquerda, embaixo da barra, mostra a posição do seek.
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("0:10")
        capturar("trickplay_sem_quadro_v3")
    }

    // P3: a escolha de qualidade fica marcada na hora (estado observável, sem esperar as faixas).
    @Test
    fun qualidadeMarcaNaHora() {
        val motor = MotorFalso()
        val controlador = ControladorPlayerReal(
            fonteStream = FonteFalsa(),
            motor = motor,
            escopo = TestScope(UnconfinedTestDispatcher()),
            dispatcherIo = UnconfinedTestDispatcher(),
            escopoEncerramento = TestScope(UnconfinedTestDispatcher()),
            dispatcherMain = UnconfinedTestDispatcher(),
        )
        regra.setContent {
            KrunchyTVTheme {
                androidx.tv.material3.Text(
                    text = controlador.qualidadeAtual,
                    modifier = Modifier.testTag("aj4:qualidadeAtual"),
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("aj4:qualidadeAtual").assertTextEquals("Automática")
        controlador.selecionarQualidade("720p")
        regra.waitForIdle()
        regra.onNodeWithTag("aj4:qualidadeAtual").assertTextEquals("720p")
    }

    // P4: pílula com fundo fosco sobre a arte do destaque (borrado visível atrás do vidro).
    @Test
    fun pilulaComCorFixaNoInicio() {
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repoFalso(),
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        // Ajustes 5 (P4): o fosco saiu; a pílula volta a ter cor de fundo fixa.
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertExists()
        assertTrue(
            "A camada de vidro fosco não pode existir mais",
            regra.onAllNodesWithTag("menu:pilula:fosco").fetchSemanticsNodes().isEmpty(),
        )
        capturar("pilula_cor_fixa")
    }

    // P5: na Minha área a pílula é a inteira (rótulo + perfil), não a compacta.
    @Test
    fun pilulaNaoEncolheNaMinhaArea() {
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repoFalso(),
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(10_000) {
            regra.onAllNodesWithTag("minhaArea:secao:0").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertExists()
        regra.onNodeWithTag("menu:pilula:perfil").assertExists()
        capturar("pilula_minha_area")
    }

    // P6: esqueletos no layout atual (destaque + fileiras no Início; fileiras na Minha área).
    @Test
    fun esqueletosNoLayoutAtual() {
        val carregandoParaSempre = object : Repositorio by repoFalso() {
            override suspend fun continuar(): List<Continuar> = awaitCancellation()
            override suspend fun fileirasInicio(): List<dev.krunchytv.tv.dados.Fileira> = awaitCancellation()
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = carregandoParaSempre,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("inicio:esqueleto").assertExists()
        // As mesmas posições do Início carregado: botões em ~360 dp e a fileira Continuar logo abaixo,
        // sem sobreposição (o defeito anterior era botões do destaque por cima dos cards).
        val botoes = regra.onNodeWithTag("esqueleto:destaque:botoes").getBoundsInRoot()
        val fileira = regra.onNodeWithTag("esqueleto:fileira:continuar").getBoundsInRoot()
        assertTrue(
            "Botões em top=${botoes.top.value} dp deviam ficar perto de 360 dp",
            botoes.top.value >= 320f && botoes.top.value <= 410f,
        )
        assertTrue(
            "Botões (bottom=${botoes.bottom.value}) não podem invadir a fileira (top=${fileira.top.value})",
            botoes.bottom.value <= fileira.top.value,
        )
        capturar("esqueleto_inicio_v2")
    }

    @Test
    fun esqueletoDaMinhaAreaNoLayoutAtual() {
        val carregandoParaSempre = object : Repositorio by repoFalso() {
            override suspend fun continuar(): List<Continuar> = awaitCancellation()
            override suspend fun minhaLista(): List<Anime> = awaitCancellation()
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = carregandoParaSempre,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("minhaArea:esqueleto").assertExists()
        capturar("esqueleto_minha_area")
    }

    // Menus com o play REAL (fixture do resposta gravada): versões de áudio e legendas em mapa,
    // marcando o áudio em uso. Capturas menu_audio_real e menu_legendas_real.
    @Test
    fun menusComPlayRealMostramAudiosELegendas() {
        val stream = runBlocking { abrirPlayReal() }
        val base = repoFalso()
        val anime = runBlocking { base.anime("113415") }
        val episodio = runBlocking { base.episodios("113415") }.first()
        val legendas = opcoesLegendasDe(stream, anime.legendas)
        val audios = opcoesAudioDe(stream, anime.audios)

        // O fixture tem subtitles pt-BR/en-US (ass) e captions pt-BR (vtt, cc): a CC
        // aparece separada como uma faixa própria, com o sufixo (CC).
        assertEquals(
            listOf("Desativadas", "Português (Brasil)", "Inglês (EUA)", "Português (Brasil) (CC)"),
            legendas,
        )
        // versions com audio_locale: japonês em uso + dublagem portuguesa.
        assertEquals(listOf("Japonês (original)", "Português (Brasil)"), audios)

        var aba by mutableStateOf(AbaPlayer.Audio)
        regra.setContent {
            KrunchyTVTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0B0C10))
                        .padding(40.dp),
                ) {
                    PainelAbaPlayer(
                        aba = aba,
                        anime = anime,
                        episodio = episodio,
                        opcoesLegendas = legendas,
                        legendaSelecionada = "Desativadas",
                        aoEscolherLegenda = {},
                        opcoesAudio = audios,
                        audioSelecionado = stream.versoesAudio.firstOrNull { it.emUso }?.let(::rotuloAudio).orEmpty(),
                        aoEscolherAudio = {},
                        controleFaixas = ControleFaixasPlayerFalso(),
                        puloAvancarSeg = 10,
                        aoEscolherAvancarSeg = {},
                        puloRetrocederSeg = 10,
                        aoEscolherRetrocederSeg = {},
                        aoAbrirQualidade = {},
                        focoPrimeiraOpcao = FocusRequester(),
                        aoVoltarParaAba = {},
                        aoIrAbaAnterior = null,
                        aoIrAbaSeguinte = null,
                        aoFecharPainel = {},
                        focarAlvo = {},
                    )
                }
            }
        }
        regra.waitForIdle()
        // O idioma em uso (japonês, pelo guid igual ao episódio) aparece marcado.
        regra.onNodeWithTag("player:audio:0:check").assertExists()
        capturar("menu_audio_real")

        regra.runOnIdle { aba = AbaPlayer.Legendas }
        regra.waitForIdle()
        regra.onNodeWithTag("player:legenda:0").assertExists()
        capturar("menu_legendas_real")
    }

    // R4: o card do episódio focado mostra sinopse, curtidas e nota.
    @Test
    fun cardDoEpisodioFocadoMostraSinopseCurtidasENota() {
        val repo = repoFalso()
        val todos = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val episodio = todos.firstOrNull { it.temporada == 1 && !it.sinopse.isNullOrBlank() && it.curtidas != null }
            ?: todos.first { it.temporada == 1 }
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 10_000) {
            regra.onAllNodesWithText("EPISÓDIO", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // Garante que a fileira esteja na temporada 1 e foque o primeiro episódio.
        regra.onNodeWithTag("temporada:Temporada 1").requestFocus()
        regra.onNodeWithTag("temporada:Temporada 1").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        assertTrue(
            "T1: ${todos.filter { it.temporada == 1 }.take(3).map { it.id }} / alvo ${episodio.id}",
            regra.onAllNodesWithTag("ep:${episodio.id}").fetchSemanticsNodes().isNotEmpty(),
        )
        regra.onNodeWithTag("ep:${episodio.id}").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("ep:${episodio.id}").assertIsFocused()
        capturar("card_episodio_focado")

        val temSinopse = episodio.sinopse?.let {
            regra.onAllNodesWithText(it.take(20), substring = true).fetchSemanticsNodes().isNotEmpty()
        } ?: false
        val temNota = regra.onAllNodesWithText("★", substring = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue("sinopse do episódio no card focado", temSinopse)
        assertTrue("nota do episódio no card focado", temNota)
    }

    private fun comporInicio(): List<dev.krunchytv.tv.dados.Continuar> {
        val repo = repoFalso()
        val lista = runBlocking { repo.continuar() }.toList()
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
        if (!regra.mainClock.autoAdvance) regra.mainClock.advanceTimeBy(400L)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("c:${lista.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        return lista
    }

    // R1: segurar OK no card abre o menu, sem a pílula receber foco e sem a lista rolar.
    @Test
    fun segurarOkNoContinuarNaoFocaAPilulaNemRolaALista() {
        regra.mainClock.autoAdvance = false
        val itens = comporInicio()
        val id = itens.first().anime.id
        regra.onNodeWithTag("c:$id").requestFocus()
        regra.mainClock.advanceTimeBy(1_200)
        regra.waitForIdle()
        val rolagem: () -> Float = {
            regra.onNodeWithTag("inicio:lista").fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
        }
        val antes = rolagem()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(700)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()

        regra.onNodeWithTag("c:menu:marcar:$id").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsNotFocused()
        val depois = rolagem()
        assertEquals("a lista vertical não pode rolar", antes, depois, 0.5f)
        capturar("continuar_menu_aberto")
    }

    // R2: fim do Continuar -> sobe ao destaque -> Down volta ao Continuar.
    @Test
    fun descerDoDestaqueVoltaAoContinuar() {
        val itens = comporInicio()
        regra.onNodeWithTag("c:${itens.first().anime.id}").requestFocus()
        regra.waitForIdle()
        repeat(itens.size + 2) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:${itens.last().anime.id}").assertIsFocused()
        capturar("continuar_volta_do_destaque")
    }

    // R3: Início sem a fileira de gêneros no fim (captura).
    @Test
    fun capturaGenerosReaisNoFimDoInicio() {
        val repo = repoFalso()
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
        repeat(14) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
        }
        capturar("generos_reais")
    }

    // R5: um quadro no meio da transição de temporada.
    @Test
    fun capturaTransicaoTemporada() {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 2").requestFocus()
        regra.onNodeWithTag("temporada:Temporada 2").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(120L)
        capturar("temporada_transicao")
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
    }

    // R3: a aba Gêneros com os gêneros reais (captura).
    @Test
    fun capturaAbaGeneros() {
        val repo = repoFalso()
        val generos = runBlocking { repo.generos() }
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(
                    repositorio = repo,
                    abaAtiva = Aba.Generos,
                    aoEscolherAba = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        // Ajustes 9: sem grade de gêneros; a fileira e os pôsteres vêm direto.
        regra.onNodeWithTag("gp:${runBlocking { repo.animesDoGenero(generos.first().id) }.first().id}").assertExists()
        regra.onNodeWithTag("g:${generos.first().id}").assertIsFocused()
        capturar("aba_generos")
    }

    // R6: muitas temporadas com o indicador +N >.
    @Test
    fun capturaTemporadasMuitas() {
        val base = repoFalso()
        val muitos = object : dev.krunchytv.tv.dados.Repositorio by base {
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String): List<dev.krunchytv.tv.dados.Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..12).flatMap { temp ->
                    (1..4).map { num ->
                        modelo.copy(
                            id = "$animeId-t${temp}e$num",
                            temporada = temp,
                            numero = num,
                            titulo = "Episódio $num da temporada $temp",
                        )
                    }
                }
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = muitos, animeId = "113415", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        // Com 12 temporadas nem todas cabem: o indicador +N > aparece na borda.
        regra.onNodeWithTag("temporadas:mais").assertExists()
        capturar("temporadas_10")
    }

    // R8: cards da Busca inteiros.
    @Test
    fun capturaBuscaCards() {
        val repo = repoFalso()
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        capturar("busca_cards")
    }

    private suspend fun abrirPlayReal(): StreamReproducao {
        val resposta = javaClass.classLoader!!
            .getResourceAsStream("respostas/player/play_real.json")!!
            .bufferedReader().readText()
        val transporte = TransportePlayFalso()
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(
                ArmazenamentoMemoria(),
                AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
            ),
            "credencial-ficticia",
            "aparelho-ficticio",
            { 1_000_000L },
            userAgent = "Teste/1.0",
        )
        transporte.respostas += RespostaHttpCrua(200, tokenFixture().toByteArray())
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
        transporte.respostas += RespostaHttpCrua(200, resposta.toByteArray())
        return FonteStreamCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).abrirStream("ep-ja")
    }

    private fun tokenFixture(): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/auth/token.json")!!
            .bufferedReader().readText()

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        private val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private class TransportePlayFalso : TransporteHttp {
        val respostas = ArrayDeque<RespostaHttpCrua>()
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            check(respostas.isNotEmpty()) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.removeFirst()
        }
    }

    private class FonteFalsa : FonteStream {
        override suspend fun abrirStream(episodioId: String): StreamReproducao = StreamReproducao(
            episodioId = episodioId,
            urlManifesto = "https://cr-play-service.prd.crunchyrollsvc.com/manifest/$episodioId.mpd",
            renovarSeg = 60,
            legendas = emptyList(),
            audios = emptyList(),
        )

        override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray): ByteArray = ByteArray(0)
        override fun cabecalhosParaHost(host: String): Map<String, String> = emptyMap()
        override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {}
        override suspend fun encerrarStream(stream: StreamReproducao) {}
        override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {}
    }

    private class MotorFalso : MotorPlayer {
        override val posicaoAtualSeg: Int = 0
        override val duracaoSeg: Int = 1440
        override val tocando: Boolean = false
        override val faixasVideo: List<FaixaVideo> =
            listOf(FaixaVideo(1080, 1920, 4_500_000, "avc1"), FaixaVideo(720, 1280, 2_200_000, "avc1"))
        override val infoReproducao: InfoReproducaoPlayer = InfoReproducaoPlayer()
        override fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit) {}
        override fun pausar() {}
        override fun retomar() {}
        override fun buscarPara(posicaoSeg: Int) {}
        override fun aplicarQualidade(qualidade: String) {}
        override fun aplicarLegenda(idioma: String?, rotulo: String?) {}
        override fun aplicarAudio(idioma: String) {}
        override fun parar() {}
        override fun liberar() {}
    }
}
