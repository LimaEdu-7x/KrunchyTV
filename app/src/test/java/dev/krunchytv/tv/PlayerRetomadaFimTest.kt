package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.NotaFonte
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.Trecho
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.MotorPlayer
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.TelaPlayerComMotor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class PlayerRetomadaFimTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    @Test
    fun trechosAtrasados2sNaoSeguramProximoEpisodioNemAutoplay() {
        regra.mainClock.autoAdvance = false
        var proximoChamadoEmMs: Long? = null
        var autoplayChamadoEmMs: Long? = null
        val t0 = System.currentTimeMillis()

        val base = repositorio()
        val eps = kotlinx.coroutines.runBlocking { base.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = eps.first()
        val ep2 = eps.getOrNull(1)
        val repoSemProximo = object : Repositorio by base {
            override suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? =
                base.episodioPorId(animeId, episodioId)?.copy(trechosPular = emptyList())
            override suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? = null
        }
        val inicioCreditos = (ep1.duracaoSeg - 60).coerceAtLeast(100)
        val retomada = (ep1.duracaoSeg - 30).coerceAtLeast(inicioCreditos + 5)
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "Crunchyroll"
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()

            override suspend fun trechosParaPular(idEp: String): List<Trecho> {
                delay(2_000L)
                return listOf(Trecho(TipoTrecho.CREDITOS, inicio = inicioCreditos, fim = ep1.duracaoSeg - 5))
            }

            override suspend fun proximoEpisodio(idEp: String): Episodio? {
                delay(50L)
                proximoChamadoEmMs = regra.mainClock.currentTime
                return ep2
            }

            override suspend fun autoplayAtivo(): Boolean {
                delay(50L)
                autoplayChamadoEmMs = regra.mainClock.currentTime
                return true
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repoSemProximo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = retomada,
                    extrasReproducao = extras,
                )
            }
        }
        repeat(4) {
            regra.mainClock.advanceTimeBy(150L)
            regra.waitForIdle()
        }

        // Em 600 ms, trechosParaPular (2 s) ainda não voltou, mas proximoEpisodio e autoplayAtivo já devem ter terminado.
        assertTrue("proximoEpisodio não pode esperar trechosParaPular", proximoChamadoEmMs != null)
        assertTrue("autoplayAtivo não pode esperar trechosParaPular", autoplayChamadoEmMs != null)
        assertTrue(
            "Botão Pular ainda não deve existir antes dos trechos chegarem",
            regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isEmpty(),
        )

        // Após 2 s, os trechos chegam e Pular + Próximo aparecem na hora.
        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:cardProximo").assertExists()
    }

    @Test
    fun retomadaNosUltimos15sSemTrechosMostraProximoNaHora() {
        regra.mainClock.autoAdvance = false
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "Crunchyroll"
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()
            override suspend fun trechosParaPular(idEp: String) = emptyList<Trecho>()
            override suspend fun proximoEpisodio(idEp: String) = null
            override suspend fun autoplayAtivo() = true
        }
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = (ep1.duracaoSeg - 10).coerceAtLeast(0),
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        regra.onNodeWithTag("player:cardProximo").assertExists()
    }

    @Test
    fun falhaEmUmDosTresPedidosNaoImpedeOsOutros() {
        regra.mainClock.autoAdvance = false
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "Crunchyroll"
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()
            override suspend fun trechosParaPular(idEp: String): List<Trecho> {
                error("falha simulada em trechos")
            }
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = false
        }
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = (ep1.duracaoSeg - 10).coerceAtLeast(0),
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        regra.onNodeWithTag("player:cardProximo").assertExists()
    }

    private class MotorRetomadaFake : MotorPlayer {
        override var posicaoAtualSeg: Int by mutableIntStateOf(0)
        override var duracaoSeg: Int by mutableIntStateOf(0)
        override var tocando: Boolean by mutableStateOf(false)
        override var primeiroQuadroRenderizado: Boolean by mutableStateOf(false)
        override val faixasVideo: List<FaixaVideo> = emptyList()
        override val infoReproducao: InfoReproducaoPlayer = InfoReproducaoPlayer()
        override fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit) {}
        override fun pausar() { tocando = false }
        override fun retomar() { tocando = true }
        override fun buscarPara(posicaoSeg: Int) { posicaoAtualSeg = posicaoSeg }
        override fun aplicarQualidade(qualidade: String) {}
        override fun aplicarLegenda(idioma: String?, rotulo: String?) {}
        override fun aplicarAudio(idioma: String) {}
        override fun parar() {}
        override fun liberar() {}
    }

    private fun fonteStreamFake(epId: String) = object : FonteStream {
        override suspend fun abrirStream(episodioId: String) = StreamReproducao(
            episodioId = epId,
            urlManifesto = "https://exemplo.invalid/stream.mpd",
            renovarSeg = 60,
            legendas = emptyList(),
            audios = emptyList(),
        )
        override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray) = ByteArray(0)
        override fun cabecalhosParaHost(host: String) = emptyMap<String, String>()
        override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {}
        override suspend fun encerrarStream(stream: StreamReproducao) {}
        override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {}
    }

    @Test
    fun retomadaNosCreditosPreservaPosicaoENaoContaTempoAntesDoPrimeiroQuadro() {
        regra.mainClock.autoAdvance = false
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val inicioCreditos = (ep1.duracaoSeg - 60).coerceAtLeast(100)
        val retomada = (ep1.duracaoSeg - 30).coerceAtLeast(inicioCreditos + 5)

        val motor = MotorRetomadaFake()
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "Crunchyroll"
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()
            override suspend fun trechosParaPular(idEp: String) = listOf(
                Trecho(TipoTrecho.CREDITOS, inicio = inicioCreditos, fim = ep1.duracaoSeg - 5),
            )
            override suspend fun proximoEpisodio(idEp: String) = null
            override suspend fun autoplayAtivo() = true
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayerComMotor(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = retomada,
                    fonteStream = fonteStreamFake(ep1.id),
                    extrasReproducao = extras,
                    motorDeTeste = motor,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        // Durante o carregamento (antes dos 5 s), o tempo exibido preserva a retomada e não cai para 0:00.
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
        val esperadoRetomada = "${retomada / 60}:${(retomada % 60).toString().padStart(2, '0')}"
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals(esperadoRetomada)

        // Passam mais 5 s de carregamento (controles somem aos 5 s), mas o motor ainda retorna posicao=0 e primeiroQuadro=false.
        regra.mainClock.advanceTimeBy(5_000L)
        regra.waitForIdle()

        // Mesmo após os 5 s de carregamento, ao reabrir controles a posição NÃO caiu para 0:00.
        // E durante o carregamento os botões ainda não apareceram nem gastaram seus 5 s / 12 s.
        assertTrue(regra.onAllNodesWithTag("player:pularTrecho").fetchSemanticsNodes().isEmpty())
        assertTrue(regra.onAllNodesWithTag("player:cardProximo").fetchSemanticsNodes().isEmpty())

        // Primeiro quadro chega com a posição buscada: os botões aparecem NA HORA!
        motor.posicaoAtualSeg = retomada
        motor.duracaoSeg = ep1.duracaoSeg
        motor.tocando = true
        motor.primeiroQuadroRenderizado = true
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()

        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:cardProximo").assertExists()

        // Após 3 s com o vídeo tocando, ambos ainda estão visíveis (a contagem de 5 s / 12 s só começou no 1º quadro).
        regra.mainClock.advanceTimeBy(3_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:cardProximo").assertExists()
    }

    @Test
    fun naoAvancaSozinhoComDuracaoProvisoriaAntesDoPrimeiroQuadro() {
        regra.mainClock.autoAdvance = false
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val motor = MotorRetomadaFake()

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayerComMotor(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = ep1.duracaoSeg,
                    fonteStream = fonteStreamFake(ep1.id),
                    motorDeTeste = motor,
                )
            }
        }
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()

        // Continua no episódio atual (não avançou para o próximo porque o vídeo não apareceu e duracaoSeg == 0).
        regra.onNodeWithTag("player:tituloEpisodio", useUnmergedTree = true)
            .assertTextEquals("T${ep1.temporada} E${ep1.numero} · ${ep1.titulo}")
    }

    @Test
    fun proximoDeE1LentoNaoSobrescreveProximoDeE2() {
        regra.mainClock.autoAdvance = false
        val base = repositorio()
        val eps = kotlinx.coroutines.runBlocking { base.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = eps[0]
        val ep2 = eps[1]
        val ep3 = eps[2]
        val deferredProximoE1 = CompletableDeferred<Episodio?>()

        val repo = object : Repositorio by base {
            override suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? =
                if (atual.id == ep1.id) deferredProximoE1.await() else ep3
        }
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "Crunchyroll"
            override suspend fun avaliacoes(idAnime: String, idEp: String) = emptyList<NotaFonte>()
            override suspend fun trechosParaPular(idEp: String) = emptyList<Trecho>()
            override suspend fun proximoEpisodio(idEp: String): Episodio? =
                if (idEp == ep1.id) ep2 else null
            override suspend fun autoplayAtivo() = false
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                    extrasReproducao = extras,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Vai para E2 pelo botão Próximo enquanto proximoEpisodio(E1) ainda está pendente.
        regra.onNodeWithTag("player:proximo").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tituloEpisodio", useUnmergedTree = true)
            .assertTextEquals("T${ep2.temporada} E${ep2.numero} · ${ep2.titulo}")

        // Resposta atrasada de E1 chega por último; NÃO pode sobrescrever o próximo de E2 (ep3).
        deferredProximoE1.complete(ep2)
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()

        // Clicar em Próximo em E2 deve abrir E3 (não voltar para E2).
        regra.onNodeWithTag("player:proximo").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tituloEpisodio", useUnmergedTree = true)
            .assertTextEquals("T${ep3.temporada} E${ep3.numero} · ${ep3.titulo}")
    }

    @Test
    fun seekInicialAceitaPosicaoPertoDaRetomadaEIgnoraPosicaoLongeLogoNoInicio() {
        regra.mainClock.autoAdvance = false
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val retomada = 600
        val motor = MotorRetomadaFake()

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayerComMotor(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = retomada,
                    fonteStream = fonteStreamFake(ep1.id),
                    motorDeTeste = motor,
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        // Primeiro quadro chega, mas o motor ainda reporta uma posição longe da retomada (50 s).
        motor.duracaoSeg = ep1.duracaoSeg
        motor.posicaoAtualSeg = 50
        motor.tocando = true
        motor.primeiroQuadroRenderizado = true
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals("10:00")

        // Seek completa perto da retomada (595 s, dentro da tolerância): tela acompanha 9:55.
        motor.posicaoAtualSeg = 595
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals("9:55")
    }

    @Test
    fun seekManualParaInicioAposPrimeiroQuadroMostraZeroSemPrender() {
        regra.mainClock.autoAdvance = false
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val motor = MotorRetomadaFake().apply {
            duracaoSeg = ep1.duracaoSeg
            posicaoAtualSeg = 0
            tocando = true
            primeiroQuadroRenderizado = true
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayerComMotor(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                    fonteStream = fonteStreamFake(ep1.id),
                    motorDeTeste = motor,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Usuário retrocede na barra até 0:00: deve mostrar 0:00 e continuar em 0:00 após o laço de 500 ms.
        regra.onNodeWithTag("player:barra").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals("0:00")
    }

    @Test
    fun seSeekInicialFalharDeVerdadePassaAMostrarPosicaoRealEmPoucoTempo() {
        regra.mainClock.autoAdvance = false
        val repo = repositorio()
        val ep1 = kotlinx.coroutines.runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val motor = MotorRetomadaFake().apply {
            duracaoSeg = ep1.duracaoSeg
            posicaoAtualSeg = 0
            tocando = true
            primeiroQuadroRenderizado = true
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaPlayerComMotor(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 600,
                    fonteStream = fonteStreamFake(ep1.id),
                    motorDeTeste = motor,
                )
            }
        }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        // Logo após o primeiro quadro ainda preserva 10:00.
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals("10:00")

        // Depois de ~2,5 s com o seek falhando em 0, passa a mostrar a posição real (0:00).
        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:tempoDecorrido", useUnmergedTree = true).assertTextEquals("0:00")
    }
}
