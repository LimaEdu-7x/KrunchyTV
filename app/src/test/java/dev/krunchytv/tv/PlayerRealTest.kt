package dev.krunchytv.tv

import dev.krunchytv.tv.dados.VersaoAudio
import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.CrunchyrollReproducao
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.dados.NotaFonte
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SeletorQualidade
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.Trecho
import dev.krunchytv.tv.ui.LegendaPedida
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CallbackLicencaWidevine
import dev.krunchytv.tv.ui.ControladorPlayerReal
import dev.krunchytv.tv.ui.CicloSessaoMediaPlayer
import dev.krunchytv.tv.ui.SessaoMediaLiberavel
import dev.krunchytv.tv.ui.ativarSessaoSeEmPrimeiroPlano
import dev.krunchytv.tv.ui.sincronizarPausaComPlayWhenReady
import dev.krunchytv.tv.ui.ErroLimiteTelasException
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.MotorPlayer
import dev.krunchytv.tv.ui.MotorExoPlayerReal
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.AudioManualPorSerie
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.descricaoAudioAtivo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithTag
import dev.krunchytv.tv.ui.criarDashMediaSource
import dev.krunchytv.tv.ui.criarHttpDataSourceFactory
import dev.krunchytv.tv.ui.criarMediaItemDash
import dev.krunchytv.tv.ui.criarPlayerViewSeguro
import dev.krunchytv.tv.ui.resolverProximoEpisodio
import dev.krunchytv.tv.ui.traduzirErroPlayerReal
import dev.krunchytv.tv.ui.MENSAGEM_LIMITE_TELAS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PlayerRealTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun playWhenReadyDoPlayerSincronizaEstadoVisualSemComandoDeRetorno() {
        val estadosPausado = mutableListOf<Boolean>()
        val motor = MotorExoPlayerReal(ApplicationProvider.getApplicationContext(), FonteStreamFalsa())
        motor.aoMudarPlayWhenReady = { playWhenReady ->
            sincronizarPausaComPlayWhenReady(playWhenReady, estadosPausado::add)
        }

        try {
            // ExoPlayer envia playWhenReady=false ao perder foco e true ao retomar.
            regra.runOnUiThread {
                motor.exoPlayer.playWhenReady = true
                motor.exoPlayer.playWhenReady = false
            }
            assertEquals(listOf(false, true), estadosPausado)
        } finally {
            motor.liberar()
        }
    }

    @Test
    fun sessaoNaoERecriadaPorRecomposicaoEnquantoLifecycleEstaParado() {
        var criacoes = 0
        var liberacoes = 0
        val ciclo = CicloSessaoMediaPlayer {
            criacoes++
            SessaoMediaLiberavel { liberacoes++ }
        }

        assertFalse(ativarSessaoSeEmPrimeiroPlano(Lifecycle.State.CREATED, ciclo))
        assertFalse(ciclo.ativa)
        assertEquals(0, criacoes)

        assertTrue(ativarSessaoSeEmPrimeiroPlano(Lifecycle.State.STARTED, ciclo))
        assertTrue(ciclo.ativa)
        assertEquals(1, criacoes)
        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_STOP)
        assertFalse(ciclo.ativa)
        assertEquals(1, liberacoes)
    }

    @Test
    fun cicloSessaoMediaLiberaAoSairECriaOutraAoVoltar() {
        var criacoes = 0
        var liberacoes = 0
        val ciclo = CicloSessaoMediaPlayer {
            criacoes++
            SessaoMediaLiberavel { liberacoes++ }
        }

        assertFalse(ciclo.ativa)
        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_START)
        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_START)
        assertTrue(ciclo.ativa)
        assertEquals(1, criacoes)

        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_STOP)
        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_STOP)
        assertFalse(ciclo.ativa)
        assertEquals(1, liberacoes)

        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_START)
        assertTrue(ciclo.ativa)
        assertEquals(2, criacoes)
        ciclo.aoMudarLifecycle(Lifecycle.Event.ON_STOP)
        assertEquals(2, liberacoes)
    }

    private class FonteStreamFalsa(
        private val erroAoAbrir: Exception? = null,
        private val atrasoAbrir: CompletableDeferred<Unit>? = null,
        private val legendaEmbutida: String? = null,
        private val versoes: List<VersaoAudio> = emptyList(),
        private val audioLocale: String? = null,
        private val versoesPor: ((String) -> List<VersaoAudio>)? = null,
    ) : FonteStream {
        val abertos = CopyOnWriteArrayList<String>()
        val licencasPedidas = CopyOnWriteArrayList<Pair<String, ByteArray>>()
        val hostsConsultados = CopyOnWriteArrayList<String>()
        val keepAlives = CopyOnWriteArrayList<Pair<String, Int>>()
        val encerrados = CopyOnWriteArrayList<String>()
        val progressosSalvos = CopyOnWriteArrayList<Pair<String, Int>>()

        override suspend fun abrirStream(episodioId: String): StreamReproducao {
            atrasoAbrir?.await()
            erroAoAbrir?.let { throw it }
            abertos += episodioId
            return StreamReproducao(
                episodioId = episodioId,
                urlManifesto = "https://cr-play-service.prd.crunchyrollsvc.com/manifest/$episodioId.mpd",
                renovarSeg = 60,
                legendas = listOf(
                    LegendaStream("pt-BR", "https://static.crunchyroll.com/sub/$episodioId-pt.vtt", "vtt"),
                    LegendaStream("en-US", "https://static.crunchyroll.com/sub/$episodioId-en.ass", "ass"),
                ),
                audios = listOf("ja-JP", "pt-BR"),
                legendaEmbutida = legendaEmbutida,
                versoesAudio = versoesPor?.invoke(episodioId) ?: versoes,
                audioLocale = audioLocale,
            )
        }

        override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray): ByteArray {
            licencasPedidas += stream.episodioId to challenge
            return byteArrayOf(1, 2, 3, 4)
        }

        override fun cabecalhosParaHost(host: String): Map<String, String> {
            hostsConsultados += host
            return if (host.endsWith("crunchyroll.com") || host.endsWith("crunchyrollsvc.com")) {
                mapOf("Authorization" to "Bearer segredo-interno")
            } else {
                emptyMap()
            }
        }

        override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {
            keepAlives += stream.episodioId to posicaoSeg
        }

        override suspend fun encerrarStream(stream: StreamReproducao) {
            encerrados += stream.episodioId
        }

        override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {
            progressosSalvos += episodioId to posicaoSeg
        }
    }

    private class MotorPlayerFalso : MotorPlayer {
        override var posicaoAtualSeg: Int = 0
        override var duracaoSeg: Int = 1440
        override var tocando: Boolean = false
        override var faixasVideo: List<FaixaVideo> = listOf(
            FaixaVideo(1080, 1920, 4_500_000, "avc1"),
            FaixaVideo(720, 1280, 2_200_000, "avc1"),
        )
        override var infoReproducao: InfoReproducaoPlayer = InfoReproducaoPlayer(
            resolucao = "1920x1080",
            taxaBits = "4500 kbps",
            codec = "avc1",
            quadrosPerdidos = "0",
            buffer = "12s",
        )

        var ultimoStream: StreamReproducao? = null
        var ultimaPosicaoInicial: Int = -1
        var ultimaQualidade: String? = null
        var ultimaLegenda: String? = null
        var ultimoAudio: String? = null
        var aplicacoesLegenda: Int = 0
        var pausas: Int = 0
        var paradas: Int = 0
        var liberacoes: Int = 0

        override fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit) {
            ultimoStream = stream
            ultimaPosicaoInicial = posicaoInicialSeg
            posicaoAtualSeg = posicaoInicialSeg
            tocando = true
        }

        override fun pausar() {
            tocando = false
            pausas++
        }

        override fun retomar() {
            tocando = true
        }

        override fun buscarPara(posicaoSeg: Int) {
            posicaoAtualSeg = posicaoSeg
        }

        override fun aplicarQualidade(qualidade: String) {
            ultimaQualidade = qualidade
        }

        override fun aplicarLegenda(idioma: String?, rotulo: String?) {
            aplicacoesLegenda++
            ultimaLegenda = idioma
        }

        override fun aplicarAudio(idioma: String) {
            ultimoAudio = idioma
        }

        override fun parar() {
            tocando = false
            paradas++
        }

        override fun liberar() {
            tocando = false
            liberacoes++
        }
    }

    @Test
    fun dataSourceInjetaCabecalhosSoParaHostsCrunchyrollENuncaParaCdn() {
        val fonte = FonteStreamFalsa()
        var ultimoSpecRecebido: DataSpec? = null
        val base = DataSource.Factory {
            object : DataSource {
                override fun addTransferListener(transferListener: TransferListener) {}
                override fun open(dataSpec: DataSpec): Long {
                    ultimoSpecRecebido = dataSpec
                    return 0L
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
                override fun getUri(): Uri? = ultimoSpecRecebido?.uri
                override fun close() {}
            }
        }
        val factory = criarHttpDataSourceFactory(fonte, base, resolvedorRedirect = { _, _ -> null })

        val dsCr = factory.createDataSource()
        dsCr.open(DataSpec(Uri.parse("https://cr-play-service.prd.crunchyrollsvc.com/v3/ep/play")))
        assertEquals("Bearer segredo-interno", ultimoSpecRecebido?.httpRequestHeaders?.get("Authorization"))
        dsCr.close()

        val dsCdn = factory.createDataSource()
        dsCdn.open(DataSpec(Uri.parse("https://cdn.fastly.net/segmento.m4s")))
        assertTrue(ultimoSpecRecebido?.httpRequestHeaders.isNullOrEmpty())
        dsCdn.close()
    }

    @Test
    fun dataSourceRemoveBearerAoRedirecionarDaCrunchyrollParaCdn() {
        val fonte = FonteStreamFalsa()
        var ultimoSpecRecebido: DataSpec? = null
        val saltosVistos = mutableListOf<Pair<String, Map<String, String>>>()
        val base = DataSource.Factory {
            object : DataSource {
                override fun addTransferListener(transferListener: TransferListener) {}
                override fun open(dataSpec: DataSpec): Long {
                    ultimoSpecRecebido = dataSpec
                    return 0L
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
                override fun getUri(): Uri? = ultimoSpecRecebido?.uri
                override fun close() {}
            }
        }
        val factory = criarHttpDataSourceFactory(
            fonteStream = fonte,
            fabricaBase = base,
            resolvedorRedirect = { uri, headers ->
                saltosVistos += uri.host.orEmpty() to headers
                if (uri.host == "cr-play-service.prd.crunchyrollsvc.com") {
                    Uri.parse("https://cdn.fastly.net/manifest/ep1.mpd")
                } else {
                    null
                }
            },
        )

        val ds = factory.createDataSource()
        ds.open(DataSpec(Uri.parse("https://cr-play-service.prd.crunchyrollsvc.com/v3/ep1/play")))
        // O 1º salto (Crunchyroll) recebeu Bearer; o destino final (CDN) NÃO recebeu Authorization.
        assertEquals(1, saltosVistos.size)
        assertEquals("Bearer segredo-interno", saltosVistos.first().second["Authorization"])
        assertEquals("cdn.fastly.net", ultimoSpecRecebido?.uri?.host)
        assertTrue(
            "Redirect para CDN não pode manter Authorization: ${ultimoSpecRecebido?.httpRequestHeaders}",
            ultimoSpecRecebido?.httpRequestHeaders.isNullOrEmpty(),
        )
        ds.close()
    }

    @Test
    fun callbackWidevineDelegaLicencaParaFonteStream() {
        val fonte = FonteStreamFalsa()
        val stream = StreamReproducao(
            episodioId = "ep-1",
            urlManifesto = "https://cr-play-service.prd.crunchyrollsvc.com/ep-1.mpd",
            renovarSeg = 60,
            legendas = emptyList(),
            audios = emptyList(),
        )
        val callback = CallbackLicencaWidevine(fonte, stream)
        val challenge = byteArrayOf(9, 8, 7)
        val req = ExoMediaDrm.KeyRequest(challenge, "")

        val resp = callback.executeKeyRequest(C.WIDEVINE_UUID, req)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), resp.data)
        assertEquals(1, fonte.licencasPedidas.size)
        assertEquals("ep-1", fonte.licencasPedidas.first().first)
        assertArrayEquals(challenge, fonte.licencasPedidas.first().second)
    }

    @Test
    fun mediaItemDashConfiguraManifestoELegendasVttEAss() {
        val stream = StreamReproducao(
            episodioId = "ep-42",
            urlManifesto = "https://cr-play-service.prd.crunchyrollsvc.com/ep-42.mpd",
            renovarSeg = 60,
            legendas = listOf(
                LegendaStream("pt-BR", "https://static.crunchyroll.com/pt.vtt", "vtt"),
                LegendaStream("en-US", "https://static.crunchyroll.com/en.ass", "ass"),
            ),
            audios = listOf("ja-JP", "pt-BR"),
        )
        val item = criarMediaItemDash(stream, idiomaLegendaInicial = "pt-BR")
        val local = item.localConfiguration
        assertNotNull(local)
        assertEquals(MimeTypes.APPLICATION_MPD, local!!.mimeType)
        assertEquals(2, local.subtitleConfigurations.size)
        assertEquals(MimeTypes.TEXT_VTT, local.subtitleConfigurations[0].mimeType)
        assertEquals(C.SELECTION_FLAG_DEFAULT, local.subtitleConfigurations[0].selectionFlags)
        assertEquals(MimeTypes.TEXT_SSA, local.subtitleConfigurations[1].mimeType)
        assertEquals(0, local.subtitleConfigurations[1].selectionFlags)

        // Confirma montagem da MediaSource (DASH + legendas laterais) + PlayerView seguro no Robolectric.
        val fonte = FonteStreamFalsa()
        val mediaSource = criarDashMediaSource(fonte, stream, "pt-BR")
        assertNotNull(mediaSource)
        // P1 (Ajustes 5): com legendas laterais a fonte é um MergingMediaSource (DASH + textos).
        // Criar o DashMediaSource direto ignorava as SubtitleConfigurations e nada aparecia na TV.
        assertTrue(
            "Legendas laterais precisam virar MergingMediaSource: ${mediaSource.javaClass.name}",
            mediaSource is MergingMediaSource,
        )

        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val exo = ExoPlayer.Builder(contexto).build()
        try {
            val view = criarPlayerViewSeguro(contexto, exo)
            assertFalse(view.useController)
            assertTrue(view.keepScreenOn)
            assertFalse(view.isFocusable)
        } finally {
            exo.release()
        }
    }

    @Test
    fun controladorGerenciaKeepAliveProgressoEncerramentoIdempotenteETrocaDeEpisodio() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val fonte = FonteStreamFalsa()
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(
            fonteStream = fonte,
            motor = motor,
            escopo = escopo,
            dispatcherIo = dispatcher,
            escopoEncerramento = escopo,
            dispatcherMain = dispatcher,
        )

        val stream = controlador.abrir("ep-1", posicaoInicialSeg = 120)
        assertNotNull(stream)
        assertEquals(listOf("ep-1"), fonte.abertos)
        assertEquals(listOf(SeletorQualidade.AUTOMATICA, "1080p", "720p", "480p", "360p"), controlador.qualidadesDisponiveis)
        assertEquals(setOf("480p", "360p"), controlador.qualidadesIndisponiveis)

        // Qualidade, legenda e áudio delegam ao motor.
        controlador.selecionarQualidade("720p")
        controlador.selecionarLegenda("pt-BR")
        controlador.selecionarAudio("ja-JP")
        assertEquals("720p", motor.ultimaQualidade)
        assertEquals("pt-BR", motor.ultimaLegenda)
        assertEquals("ja-JP", motor.ultimoAudio)

        // Avança 30 s -> salva progresso periódico.
        motor.posicaoAtualSeg = 150
        escopo.advanceTimeBy(30_000L)
        escopo.runCurrent()
        assertTrue(fonte.progressosSalvos.contains("ep-1" to 150))

        // Avança mais 30 s (total 60 s = renovarSeg) -> chama keepAlive.
        motor.posicaoAtualSeg = 180
        escopo.advanceTimeBy(30_000L)
        escopo.runCurrent()
        assertEquals(listOf("ep-1" to 180), fonte.keepAlives)

        // Pausa -> salva progresso imediatamente.
        motor.posicaoAtualSeg = 195
        controlador.pausar()
        escopo.runCurrent()
        assertTrue(fonte.progressosSalvos.contains("ep-1" to 195))

        // Trocar de episódio encerra o stream anterior (DELETE do token) antes de abrir o novo.
        controlador.abrir("ep-2", posicaoInicialSeg = 0)
        escopo.runCurrent()
        assertEquals(listOf("ep-1"), fonte.encerrados)
        assertEquals(listOf("ep-1", "ep-2"), fonte.abertos)

        // Encerrar 2x é idempotente (chama encerrarStream só 1 vez para ep-2).
        motor.posicaoAtualSeg = 45
        controlador.encerrar()
        controlador.encerrar()
        assertEquals(listOf("ep-1", "ep-2"), fonte.encerrados)
        assertTrue(fonte.progressosSalvos.contains("ep-2" to 45))
        assertEquals(1, motor.liberacoes)
    }

    @Test
    fun trocarVersaoDeAudioMantemAPosicaoEDescartaOStreamAntigo() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val fonte = FonteStreamFalsa()
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(fonte, motor, escopo, dispatcher, escopo, dispatcher)

        controlador.abrir("ep-1", posicaoInicialSeg = 0)
        // Assiste até 5:00 e escolhe a legenda pt-BR.
        motor.posicaoAtualSeg = 300
        controlador.selecionarLegenda("pt-BR")

        // Contrato: trocarAudio(streamAtual, novoEpisodioId) abre a versão dublada e encerra a antiga.
        val novo = controlador.trocarVersaoAudio("ep-1-dub")
        assertNotNull(novo)
        assertEquals("ep-1-dub", novo!!.episodioId)
        // A posição do vídeo continua exatamente onde estava.
        assertEquals("ep-1-dub", motor.ultimoStream?.episodioId)
        assertEquals(300, motor.ultimaPosicaoInicial)
        assertEquals(300, motor.posicaoAtualSeg)
        // Stream antigo descartado pela fonte e legenda escolhida mantida.
        assertEquals(listOf("ep-1"), fonte.encerrados)
        assertEquals(listOf("ep-1", "ep-1-dub"), fonte.abertos)
        assertEquals("pt-BR", motor.ultimaLegenda)

        // Encerrar depois da troca encerra só a versão nova (a antiga já foi descartada).
        controlador.encerrar()
        escopo.runCurrent()
        assertEquals(listOf("ep-1", "ep-1-dub"), fonte.encerrados)
    }

    @Test
    fun legendaEmbutidaDesligaASoftAoAbrir() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val fonte = FonteStreamFalsa(legendaEmbutida = "pt-BR")
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(fonte, motor, escopo, dispatcher, escopo, dispatcher)

        controlador.abrir("ep-1", posicaoInicialSeg = 0)
        // Com legenda queimada no vídeo, a soft começa desligada (sem sobreposição).
        assertEquals(1, motor.aplicacoesLegenda)
        assertNull(motor.ultimaLegenda)
        controlador.encerrar()
        escopo.runCurrent()
    }

    @Test
    fun audioDoStreamDecideALegendaEORotuloDoMenu() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        suspend fun abrir(fonte: FonteStreamFalsa): String {
            val controlador = ControladorPlayerReal(
                fonte, MotorPlayerFalso(), escopo, dispatcher, escopo, dispatcher,
                legendaPedida = LegendaPedida("pt-BR"),
            )
            controlador.abrir("ep-1", posicaoInicialSeg = 0)
            return controlador.rotuloLegendaEmUso.also { controlador.encerrar() }
        }

        fun versao(locale: String) = VersaoAudio("ep-1", locale, locale, emUso = true, original = false)

        // O fake não tem faixa de letreiros: áudio pt-BR desliga, japonês liga a completa.
        assertEquals("Desativadas", abrir(FonteStreamFalsa(versoes = listOf(versao("pt-BR")))))
        assertEquals("Português (Brasil)", abrir(FonteStreamFalsa(versoes = listOf(versao("ja-JP")))))
        // Sem versão marcada em uso, vale o audioLocale do play.
        assertEquals("Desativadas", abrir(FonteStreamFalsa(audioLocale = "pt-BR")))
        escopo.runCurrent()
    }

    @Test
    fun escolhaFeitaEnquantoCarregaValeQuandoOStreamChega() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val trava = CompletableDeferred<Unit>()
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(
            FonteStreamFalsa(atrasoAbrir = trava), motor, escopo, dispatcher, escopo, dispatcher,
        )

        val abrindo = launch(dispatcher) { controlador.abrir("ep-1", posicaoInicialSeg = 0) }
        runCurrent()
        // Sem stream, o menu só conhece o nome exibido.
        controlador.selecionarLegenda("Inglês (EUA)", "Inglês (EUA)")
        trava.complete(Unit)
        abrindo.join()

        assertEquals("en-US", motor.ultimaLegenda)
        assertEquals("Inglês (EUA)", controlador.rotuloLegendaEmUso)
        controlador.encerrar()
        escopo.runCurrent()
    }

    @Test
    fun legendaPreferidaLigaAoAbrirEValeNaTrocaDeAudio() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(
            FonteStreamFalsa(), motor, escopo, dispatcher, escopo, dispatcher,
            legendaPedida = LegendaPedida("pt-BR"),
        )

        controlador.abrir("ep-1", posicaoInicialSeg = 0)
        assertEquals("pt-BR", motor.ultimaLegenda)
        assertEquals("Português (Brasil)", controlador.rotuloLegendaEmUso)

        // Escolha manual de desligar continua valendo na outra dublagem.
        controlador.selecionarLegenda(null)
        controlador.trocarVersaoAudio("ep-1-dub")
        assertNull(motor.ultimaLegenda)
        assertEquals("Desativadas", controlador.rotuloLegendaEmUso)
        controlador.encerrar()
        escopo.runCurrent()
    }

    @Test
    fun controladorDeduplicaSalvarProgressoNaPausaENoEncerramento() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopo = TestScope(dispatcher)
        val fonte = FonteStreamFalsa()
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(fonte, motor, escopo, dispatcher, escopo, dispatcher)

        controlador.abrir("ep-1", posicaoInicialSeg = 100)
        motor.posicaoAtualSeg = 195
        controlador.pausar()
        escopo.runCurrent()

        // Encerra na mesma posição 195 -> não deve chamar salvarProgresso pela 2ª vez.
        controlador.encerrar()
        escopo.runCurrent()
        assertEquals(1, fonte.progressosSalvos.count { it == ("ep-1" to 195) })
    }

    @Test
    fun controladorOnStopParaMotorOnStartReabreNaPosicaoEOnDisposeLiberaSincrono() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopoTela = TestScope(dispatcher)
        val escopoProcesso = TestScope(dispatcher)
        val fonte = FonteStreamFalsa()
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(fonte, motor, escopoTela, dispatcher, escopoProcesso, dispatcher)

        controlador.abrir("ep-1", posicaoInicialSeg = 50)
        motor.posicaoAtualSeg = 210

        // ON_STOP: para o motor (sem liberar), encerra stream no escopo do processo e guarda posição 210.
        controlador.pararParaSegundoPlano()
        assertEquals("ON_STOP pausa para abandonar o foco antes de parar o motor", 1, motor.pausas)
        assertEquals(1, motor.paradas)
        assertEquals(0, motor.liberacoes)
        escopoProcesso.runCurrent()
        assertEquals(listOf("ep-1"), fonte.encerrados)

        // ON_START: reabre o episódio exatamente na posição salva (210s).
        controlador.reabrirAposSegundoPlano()
        assertEquals(listOf("ep-1", "ep-1"), fonte.abertos)
        assertEquals(210, motor.ultimaPosicaoInicial)

        // onDispose: mesmo com o escopo da tela já cancelado, libera o motor sincronamente
        // e encerra o stream remoto no escopo do processo.
        escopoTela.cancel()
        controlador.encerrarDefinitivoSincrono()
        assertEquals(1, motor.liberacoes)
        escopoProcesso.runCurrent()
        assertEquals(listOf("ep-1", "ep-1"), fonte.encerrados)
    }

    @Test
    fun controladorEncerraStreamQuandoCanceladoDuranteAbrirStream() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val escopoProcesso = TestScope(dispatcher)
        val trava = CompletableDeferred<Unit>()
        val fonte = object : FonteStream {
            val encerrados = CopyOnWriteArrayList<String>()
            override suspend fun abrirStream(episodioId: String): StreamReproducao {
                // Simula abertura não-cooperativa que devolve stream após cancelamento.
                trava.complete(Unit)
                return StreamReproducao(episodioId, "https://cr-play-service.prd.crunchyrollsvc.com/$episodioId.mpd", 60, emptyList(), emptyList())
            }
            override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray) = ByteArray(0)
            override fun cabecalhosParaHost(host: String) = emptyMap<String, String>()
            override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {}
            override suspend fun encerrarStream(stream: StreamReproducao) { encerrados += stream.episodioId }
            override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {}
        }
        val motor = MotorPlayerFalso()
        val escopoTela = TestScope(dispatcher)
        val controlador = ControladorPlayerReal(fonte, motor, escopoTela, dispatcher, escopoProcesso, dispatcher)

        val job = escopoTela.launch {
            controlador.abrir("ep-cancelado")
        }
        job.cancel()
        // Força execução de encerramento caso abrirStream tenha devolvido antes do cancelamento.
        escopoTela.runCurrent()
        escopoProcesso.runCurrent()
        assertEquals(0, motor.liberacoes)
        assertFalse(motor.tocando)
    }

    private fun faixaAudio(idioma: String?, selecionada: Boolean): Tracks.Group {
        val formato = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setLanguage(idioma).build()
        return Tracks.Group(TrackGroup(formato), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(selecionada))
    }

    @Test
    fun logDoAudioAtivoTrazSoOIdiomaDaFaixaSelecionada() {
        // O Media3 normaliza o idioma da faixa para minúsculas.
        assertEquals("audio ativo=ja-jp", descricaoAudioAtivo(Tracks(listOf(faixaAudio("pt-BR", false), faixaAudio("ja-JP", true)))))
        assertEquals("audio ativo=und", descricaoAudioAtivo(Tracks(listOf(faixaAudio(null, true)))))
        assertEquals("audio ativo=nenhum faixas=1", descricaoAudioAtivo(Tracks(listOf(faixaAudio("pt-BR", false)))))
    }

    // Áudio manual da série: sem o idioma no episódio, avisa e segue no padrão; a escolha fica para os seguintes.
    @Test
    fun semAudioEscolhidoNoEpisodioAvisaEAEscolhaFicaParaOsSeguintes() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val episodios = runBlocking { repo.episodios("113415") }.sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = episodios[0]
        val ep2 = episodios[1]
        val perfil = dev.krunchytv.tv.ui.PerfisRepositorioFalso.perfisPadrao().first()
        AudioManualPorSerie.limpar()
        AudioManualPorSerie.gravar(perfil.id, "113415", "ja-JP")
        fun versao(idioma: String, emUso: Boolean) = VersaoAudio("guid-$idioma", idioma, idioma, emUso = emUso)
        val fonte = FonteStreamFalsa(
            versoesPor = { ep -> if (ep == ep1.id) listOf(versao("pt-BR", true)) else listOf(versao("pt-BR", true), versao("ja-JP", false)) },
        )
        var episodioSelecionado by mutableStateOf(ep1.id)
        // Relógio manual: o aviso some após 3,5 s de tempo virtual e não pode passar batido.
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides perfil) {
                    TelaPlayer(repositorio = repo, animeId = "113415", episodioId = episodioSelecionado, fonteStream = fonte)
                }
            }
        }
        // Episódio 1 só tem pt-BR: aviso com o idioma escolhido, sem trocar de stream.
        val limite = System.currentTimeMillis() + 15_000
        while (regra.onAllNodesWithTag("player:avisoAudio").fetchSemanticsNodes().isEmpty() && System.currentTimeMillis() < limite) {
            regra.mainClock.advanceTimeBy(50L)
            regra.waitForIdle()
            Thread.sleep(20)
        }
        regra.onNodeWithText("Sem áudio em ${dev.krunchytv.tv.dados.nomeIdioma("ja-JP")} neste episódio. Usando o padrão.").assertExists()
        assertEquals(listOf(ep1.id), fonte.abertos.toList())
        assertEquals("a escolha continua guardada", "ja-JP", AudioManualPorSerie.ler(perfil.id, "113415"))
        // Episódio 2 tem ja-JP: a escolha guardada troca para a versão japonesa, sem aviso novo.
        regra.runOnUiThread { episodioSelecionado = ep2.id }
        val limite2 = System.currentTimeMillis() + 15_000
        while (!fonte.abertos.contains("guid-ja-JP") && System.currentTimeMillis() < limite2) {
            regra.mainClock.advanceTimeBy(50L)
            regra.waitForIdle()
            Thread.sleep(20)
        }
        assertTrue("trocou para a versão japonesa: ${fonte.abertos}", fonte.abertos.contains("guid-ja-JP"))
        AudioManualPorSerie.limpar()
    }

    @Test
    fun wiringTelaPlayer_autoplayEstavel_onStop_onStart_trocaEpisodio_eOnDispose() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val episodios = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = episodios[0]
        val ep2 = episodios[1]
        val fonte = FonteStreamFalsa()
        val autoplayPronto = CompletableDeferred<Boolean>()
        val extras = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = autoplayPronto.await()
            override suspend fun trechosParaPular(idEp: String): List<Trecho> = emptyList()
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
        }

        val ownerFake = object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
        regra.runOnUiThread {
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        var exibirPlayer by mutableStateOf(true)
        var episodioSelecionado by mutableStateOf(ep1.id)
        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalLifecycleOwner provides ownerFake) {
                    if (exibirPlayer) {
                        TelaPlayer(
                            repositorio = repo,
                            animeId = "113415",
                            episodioId = episodioSelecionado,
                            posicaoInicialSeg = 10,
                            fonteStream = fonte,
                            extrasReproducao = extras,
                        )
                    }
                }
            }
        }

        // 1) Abertura inicial: abre ep1 exatamente 1 vez.
        regra.waitUntil(5_000) { fonte.abertos.size == 1 }
        assertEquals(listOf(ep1.id), fonte.abertos.toList())

        // 2) ALTO 2: chegada tardia de autoplayExtra NÃO recria controlador nem duplica abrirStream.
        autoplayPronto.complete(false)
        regra.waitForIdle()
        assertEquals("autoplayExtra não pode duplicar abrirStream", 1, fonte.abertos.size)
        assertEquals(0, fonte.encerrados.size)

        // 3) ALTO 3: ON_STOP encerra stream; ON_START reabre ep1.
        regra.runOnUiThread {
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        regra.waitUntil(5_000) { fonte.encerrados.contains(ep1.id) }
        regra.runOnUiThread {
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            ownerFake.registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        regra.waitUntil(5_000) { fonte.abertos.size == 2 }
        assertEquals(listOf(ep1.id, ep1.id), fonte.abertos.toList())

        // 4) Troca de episódio: encerra ep1 (onDispose) e abre ep2.
        regra.runOnUiThread { episodioSelecionado = ep2.id }
        regra.waitUntil(5_000) { fonte.abertos.contains(ep2.id) }
        regra.waitUntil(5_000) { fonte.encerrados.count { it == ep1.id } >= 2 }

        // 5) ALTO 1: sair da tela (onDispose) encerra ep2 mesmo com o escopo da tela cancelado.
        regra.runOnUiThread { exibirPlayer = false }
        regra.waitUntil(5_000) { fonte.encerrados.contains(ep2.id) }
        assertTrue(fonte.encerrados.contains(ep2.id))
    }

    @Test
    fun player_dpadUpPelaArvoreDeFocoChegaNasAbasPular90EProximoSemFocarNoDireto() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val ep1 = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Foco inicial natural na barra (sem chamar requestFocus no teste).
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Tecla DPAD_UP real na raiz leva o foco para a aba Info.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()

        // 5x DPAD_RIGHT chega em "Pular 1:30 min" e mais 1x chega no ícone Próximo.
        repeat(5) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(100L)
            regra.waitForIdle()
        }
        regra.onNodeWithTag("player:pular90").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:proximo").assertIsFocused()

        // DPAD_DOWN devolve o foco para a barra.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Mesmo quando o foco está preso na raiz com controles visíveis, DPAD_UP alcança a aba Info.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
    }

    @Test
    fun player_teclasSeguidasSemEsperaSobemNaPrimeiraEChegamEmPularEProximo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val ep1 = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // 1º Up já leva imediatamente da barra para Info (sem precisar de 2 toques).
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionUp)
            // Teclas seguidas sem nenhuma espera entre elas: Info -> Legendas -> Áudio -> Qualidade -> Config -> Pular 1:30 -> Próximo.
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:proximo").assertIsFocused()

        // Volta sem espera: Próximo -> Pular 1:30 -> Config -> Qualidade.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionLeft)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Qualidade").assertIsFocused()
    }

    @Test
    fun limiteDeTelasViraErroLegivelNaUi() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fonte = FonteStreamFalsa(erroAoAbrir = ErroLimiteTelasException())
        val motor = MotorPlayerFalso()
        val controlador = ControladorPlayerReal(fonte, motor, TestScope(dispatcher), dispatcher, dispatcherMain = dispatcher)

        var msgRecebida: String? = null
        val stream = controlador.abrir("ep-1") { msgRecebida = it }
        assertEquals(null, stream)
        assertNotNull(msgRecebida)
        assertEquals(MENSAGEM_LIMITE_TELAS, msgRecebida)
        // O que a fonte real lança no CR-08.
        assertEquals(MENSAGEM_LIMITE_TELAS, traduzirErroPlayerReal(ErroDados(CodigoErro.LIMITE_TELAS)))
        assertEquals(
            MENSAGEM_LIMITE_TELAS,
            traduzirErroPlayerReal(RuntimeException(ErroDados(CodigoErro.LIMITE_TELAS))),
        )

        val traduzidaHttp = traduzirErroPlayerReal(IOException("HTTP 429: too_many_active_streams"))
        assertEquals(MENSAGEM_LIMITE_TELAS, traduzidaHttp)
    }

    @Test
    fun sessaoReal_criaExtrasReproducaoNaoNuloEPlayerBuscaSkipEvents() {
        val armazenamento = object : ArmazenamentoSeguro {
            private val mapa = mutableMapOf<String, String>()
            override fun ler(nome: String): String? = mapa[nome]
            override fun gravar(nome: String, valor: String) { mapa[nome] = valor }
            override fun apagar(nome: String) { mapa.remove(nome) }
        }
        val sessaoSegura = SessaoSegura(
            armazenamento,
            AesGcmCriptografia(javax.crypto.spec.SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        )
        sessaoSegura.guardar("refresh-teste")

        val urlsChamadas = mutableListOf<String>()
        val transporte = TransporteHttp { req: RequisicaoHttp ->
            urlsChamadas += req.url
            when {
                req.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                    200,
                    """{"access_token":"tok-teste","expires_in":300,"account_id":"acc-1"}""".toByteArray(),
                )
                req.url.contains("/skip-events/production/") -> RespostaHttpCrua(
                    200,
                    """{"intro":{"start":5,"end":95}}""".toByteArray(),
                )
                req.url.contains("/accounts/v1/me/profile") -> RespostaHttpCrua(
                    200,
                    """{"data":{"autoplay":true}}""".toByteArray(),
                )
                else -> RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
            }
        }
        val sessao = SessaoCrunchyroll(
            transporte = transporte,
            sessaoSegura = sessaoSegura,
            clientAuth = "Y2xpZW50OnNlY3JldA==",
            deviceId = "dev-teste",
        )

        // Em modo falso (testes/debug), o simulado segue sem extras reais.
        assertEquals(null, criarExtrasReproducao(sessao, usarFalsos = true, transporte = transporte))

        // Com sessão real, MainActivity cria CrunchyrollReproducao não nulo.
        val extras = criarExtrasReproducao(sessao, usarFalsos = false, transporte = transporte)
        assertNotNull(extras)
        assertTrue(extras is CrunchyrollReproducao)

        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val ep1 = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()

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
        regra.waitForIdle()

        assertTrue(
            "Player deve chamar trechosParaPular na Crunchyroll quando extrasReproducao real é passado",
            urlsChamadas.any { it.contains("skip-events/production/${ep1.id}.json") },
        )
        regra.onNodeWithTag("player:pularTrecho").assertExists()
    }

    @Test
    fun extrasChegandoAtrasadosNoMeioDaNavegacao_naoPerdemFocoEChegamEmProximo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val episodios = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = episodios.first()
        val ep2 = episodios[1]

        val liberarTrechos = CompletableDeferred<List<Trecho>>()
        val liberarProximo = CompletableDeferred<Episodio?>()
        val liberarAutoplay = CompletableDeferred<Boolean>()
        val extrasAtrasados = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun proximoEpisodio(idEp: String): Episodio? = liberarProximo.await()
            override suspend fun autoplayAtivo(): Boolean = liberarAutoplay.await()
            override suspend fun trechosParaPular(idEp: String): List<Trecho> = liberarTrechos.await()
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                    extrasReproducao = extrasAtrasados,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Usuário começa a navegar no topo antes de os extras chegarem: Barra -> Info -> Legendas -> Áudio.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Audio").assertIsFocused()

        // Extras chegam atrasados no meio da navegação (inclusive skip-events ativo em 10 s!).
        liberarTrechos.complete(listOf(Trecho(TipoTrecho.ABERTURA, 5, 95)))
        liberarProximo.complete(ep2)
        liberarAutoplay.complete(true)
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()

        // O botão Pular abertura aparece, mas o foco continua estável em Áudio.
        regra.onNodeWithTag("player:pularTrecho").assertExists()
        regra.onNodeWithTag("player:aba:Audio").assertIsFocused()

        // Continuando a navegar sem pausa: Áudio -> Qualidade -> Config -> Pular 1:30 -> Próximo.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:proximo").assertIsFocused()
    }

    @Test
    fun sairDePularAberturaComUp_sobeParaInfoEChegaEmProximoSemRoubarFocoDeVolta() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val ep1 = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val extrasComIntro = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = true
            override suspend fun trechosParaPular(idEp: String): List<Trecho> =
                listOf(Trecho(TipoTrecho.ABERTURA, 5, 95))
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                    extrasReproducao = extrasComIntro,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Mapa de foco: com os controles abertos o Pular não rouba o foco.
        regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()

        // Usuário aperta Up (chega ao Pular visível), Up de novo (abas) e Right x6 até Próximo.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
        }
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:proximo").assertIsFocused()
    }

    @Test
    fun controlesOcultos_upMostraControlesEFocaInfoEChegaEmProximoComOk() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val episodios = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
        val ep1 = episodios.first()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                )
            }
        }
        // Monta o player e depois espera controles esconderem automaticamente (5 s).
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(5_600L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:controles").assertDoesNotExist()

        // Ajustes 3: com controles ocultos, o primeiro Up abre focando a BARRA de progresso.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:barra").assertIsFocused()
        // O segundo Up sobe para as abas.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()

        // 6x Right: Info -> Legendas -> Áudio -> Qualidade -> Config -> Pular 1:30 -> Próximo.
        regra.onRoot().performKeyInput {
            repeat(6) { pressKey(Key.DirectionRight) }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:proximo").assertIsFocused()

        // Down do topo vai para a barra.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("player:barra").assertIsFocused()

        // Da barra: Up vai para Info, 6x Right vai para Próximo, OK abre E2.
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionUp)
            repeat(6) { pressKey(Key.DirectionRight) }
            pressKey(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:barra").assertExists()
    }

    @Test
    fun pularTrecho_leftERightFicamNeleEUpVaiParaInfo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val repo = RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
        val ep1 = runBlocking { repo.episodios("113415") }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .first()
        val extrasComIntro = object : ExtrasReproducao {
            override var fontePadrao: String = "AniList"
            override suspend fun proximoEpisodio(idEp: String): Episodio? = null
            override suspend fun autoplayAtivo(): Boolean = true
            override suspend fun trechosParaPular(idEp: String): List<Trecho> =
                listOf(Trecho(TipoTrecho.ABERTURA, 5, 95))
            override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> = emptyList()
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = ep1.id,
                    posicaoInicialSeg = 10,
                    extrasReproducao = extrasComIntro,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        // Barra focada; Up chega ao Pular visível (controles abertos não puxam o foco sozinhos).
        regra.onNodeWithTag("player:pularTrecho").assertIsNotFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        // Left e Right ficam no botão Pular trecho (não devolvem foco à barra).
        regra.onRoot().performKeyInput {
            pressKey(Key.DirectionLeft)
            pressKey(Key.DirectionRight)
        }
        regra.waitForIdle()
        regra.onNodeWithTag("player:pularTrecho").assertIsFocused()

        // Up vai para Info; Down vai para a barra.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("player:aba:Info").assertIsFocused()
    }

    @Test
    fun resolverProximoEpisodio_nuncaVoltaAoE1QuandoIdAusenteDaListaLocal() {
        val ep1 = Episodio("ep-1", "anime-1", temporada = 1, numero = 1, titulo = "E1", duracaoSeg = 1400, miniatura = "")
        val ep2 = Episodio("ep-2", "anime-1", temporada = 1, numero = 2, titulo = "E2", duracaoSeg = 1400, miniatura = "")
        val lista = listOf(ep1, ep2)

        // Candidato com id de outra versão de áudio (não está na lista local): acha E2 por temporada/número.
        val extraOutraVersao = Episodio("ep-2-dub", "anime-1", temporada = 1, numero = 2, titulo = "E2 dub", duracaoSeg = 1400, miniatura = "")
        assertEquals(ep2, resolverProximoEpisodio(lista, atual = ep1, candidatoExtra = extraOutraVersao))

        // No último episódio (E2), com up_next apontando para um id fora da lista local,
        // usa o próprio extra (o up_next é a fonte) e NUNCA volta ao E1.
        val extraFora = Episodio("ep-99-fora", "anime-1", temporada = 2, numero = 1, titulo = "T2 E1", duracaoSeg = 1400, miniatura = "")
        assertEquals(extraFora, resolverProximoEpisodio(lista, atual = ep2, candidatoExtra = extraFora))
        // Sem extra e sem próximo na lista: null (não repete o atual).
        assertEquals(null, resolverProximoEpisodio(lista, atual = ep2, candidatoExtra = null))
    }
}
