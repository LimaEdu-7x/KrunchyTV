package dev.krunchytv.tv.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.ExoMediaDrm
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.HttpMediaDrmCallback
import androidx.media3.exoplayer.drm.MediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.ui.PlayerView
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.SeletorQualidade
import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.dados.nomeIdioma
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.VersaoAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Exceção lançada quando a conta atingiu o limite de telas simultâneas.
 * O controlador também reconhece mensagens/códigos equivalentes vindos da API.
 */
class ErroLimiteTelasException(
    mensagem: String = "Limite de telas simultâneas atingido.",
) : RuntimeException(mensagem)

internal const val MENSAGEM_LIMITE_TELAS = "Muitas telas assistindo ao mesmo tempo."
internal const val DETALHE_LIMITE_TELAS = "Feche o vídeo em outro aparelho e tente de novo."

private val ALTURAS_PADRAO = listOf(1080, 720, 480, 360)

internal const val INTERVALO_SALVAR_PROGRESSO_SEG = 30
internal const val INTERVALO_MIN_KEEP_ALIVE_SEG = 30
internal const val INTERVALO_MAX_KEEP_ALIVE_SEG = 600
internal const val TIMEOUT_ENCERRAR_STREAM_MS = 5_000L

/**
 * Escopo de processo para finalizar sessões de stream (DELETE do token e playhead)
 * mesmo depois que o `rememberCoroutineScope` da tela for cancelado no onDispose/ON_STOP.
 */
internal val EscopoEncerramentoPlayer = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal const val MAX_SALTOS_REDIRECT = 5

private fun cabecalhosSeguroParaUri(fonteStream: FonteStream, uri: Uri): Map<String, String> {
    if (!uri.scheme.equals("https", ignoreCase = true)) return emptyMap()
    val host = uri.host.orEmpty()
    if (host.isBlank()) return emptyMap()
    return fonteStream.cabecalhosParaHost(host)
}

/**
 * Resolve redirects HTTP (301/302/303/307/308) com `instanceFollowRedirects = false`,
 * permitindo que [criarHttpDataSourceFactory] reavalie os cabeçalhos a cada salto
 * e nunca repasse o Bearer de um host Crunchyroll para a CDN.
 */
internal fun resolverRedirectHttpPadrao(uri: Uri, cabecalhos: Map<String, String>): Uri? {
    val alvo = URL(uri.toString())
    val conn = (alvo.openConnection() as? HttpURLConnection) ?: return null
    return try {
        conn.requestMethod = "HEAD"
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.instanceFollowRedirects = false
        cabecalhos.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        val codigo = conn.responseCode
        if (codigo in setOf(301, 302, 303, 307, 308)) {
            val location = conn.getHeaderField("Location")?.takeIf { it.isNotBlank() } ?: return null
            Uri.parse(URL(alvo, location).toString())
        } else {
            null
        }
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

/**
 * Fabrica o DataSource HTTP com ResolvingDataSource: só injeta cabeçalhos devolvidos
 * por [FonteStream.cabecalhosParaHost] e resolve redirects salto a salto quando há
 * cabeçalhos sensíveis, impedindo que o DefaultHttpDataSource repasse o Bearer à CDN.
 */
@OptIn(UnstableApi::class)
internal fun criarHttpDataSourceFactory(
    fonteStream: FonteStream,
    fabricaBase: DataSource.Factory = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(false),
    resolvedorRedirect: (Uri, Map<String, String>) -> Uri? = ::resolverRedirectHttpPadrao,
): DataSource.Factory {
    val resolvida = ResolvingDataSource.Factory(fabricaBase) { spec ->
        var uriAtual = spec.uri
        var cabecalhosAtuais = cabecalhosSeguroParaUri(fonteStream, uriAtual)

        var saltos = 0
        while (cabecalhosAtuais.isNotEmpty() && saltos < MAX_SALTOS_REDIRECT) {
            val proximo = resolvedorRedirect(uriAtual, cabecalhosAtuais) ?: break
            uriAtual = proximo
            cabecalhosAtuais = cabecalhosSeguroParaUri(fonteStream, uriAtual)
            saltos++
        }

        when {
            uriAtual != spec.uri -> spec.buildUpon()
                .setUri(uriAtual)
                .setHttpRequestHeaders(cabecalhosAtuais)
                .build()
            cabecalhosAtuais.isNotEmpty() -> spec.withAdditionalHeaders(cabecalhosAtuais)
            else -> spec
        }
    }
    // Diagnóstico P1: prova que o arquivo de legenda foi baixado (sem URL completa nem ids).
    return DataSource.Factory { DataSourceLegendaLog(resolvida.createDataSource()) }
}

/** Loga só o download de legendas (extensão, host e tamanho); nada de URL ou token. */
@OptIn(UnstableApi::class)
internal class DataSourceLegendaLog(
    private val base: DataSource,
) : androidx.media3.datasource.BaseDataSource(true) {
    override fun open(dataSpec: DataSpec): Long {
        val tamanho = base.open(dataSpec)
        runCatching {
            val caminho = dataSpec.uri.path.orEmpty().lowercase()
            if (caminho.endsWith(".ass") || caminho.endsWith(".vtt") || caminho.endsWith(".ssa")) {
                Log.i(
                    "KrunchyTVLegenda",
                    "download host=${dataSpec.uri.host} extensao=${caminho.substringAfterLast('.')} bytes=$tamanho",
                )
            }
        }
        return tamanho
    }

    override fun getUri(): Uri? = base.uri

    override fun close() = base.close()

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        base.read(buffer, offset, length)

    override fun getResponseHeaders(): Map<String, List<String>> = base.responseHeaders
}

/**
 * Callback Widevine que delega a requisição de licença ao [FonteStream.obterLicenca]
 * e mantém o provisionamento padrão do aparelho via [HttpMediaDrmCallback].
 */
@OptIn(UnstableApi::class)
internal class CallbackLicencaWidevine(
    private val fonteStream: FonteStream,
    private val stream: StreamReproducao,
    private val provisionamento: MediaDrmCallback = HttpMediaDrmCallback(null, DefaultHttpDataSource.Factory()),
) : MediaDrmCallback {

    override fun executeProvisionRequest(
        uuid: UUID,
        request: ExoMediaDrm.ProvisionRequest,
    ): MediaDrmCallback.Response = provisionamento.executeProvisionRequest(uuid, request)

    override fun executeKeyRequest(
        uuid: UUID,
        request: ExoMediaDrm.KeyRequest,
    ): MediaDrmCallback.Response {
        val licenca = runBlocking { fonteStream.obterLicenca(stream, request.data) }
        return MediaDrmCallback.Response(licenca)
    }
}

/**
 * Cria o gerenciador DRM Widevine no nível padrão do dispositivo (nunca força L3 nem
 * modifica propriedades de segurança; apenas lê securityLevel/hdcpLevel para diagnóstico).
 */
@OptIn(UnstableApi::class)
internal fun criarDrmSessionManager(
    fonteStream: FonteStream,
    stream: StreamReproducao,
    aoLerInfoDrm: (String) -> Unit = {},
): DefaultDrmSessionManager {
    val callback = CallbackLicencaWidevine(fonteStream, stream)
    return DefaultDrmSessionManager.Builder()
        .setUuidAndExoMediaDrmProvider(C.WIDEVINE_UUID) { uuid ->
            FrameworkMediaDrm.newInstance(uuid).also { drm ->
                val info = listOf("securityLevel", "hdcpLevel").joinToString(" / ") { prop ->
                    runCatching { drm.getPropertyString(prop) }.getOrDefault("?")
                }
                aoLerInfoDrm(info)
            }
        }
        .build(callback)
}

/**
 * Converte o formato da legenda ("vtt", "ass", "ssa") para o MIME type do Media3.
 * Nota: legendas ASS usam o decodificador SSA básico do Media3; estilos avançados de ASS
 * (fontes embutidas, karaoke, posicionamento complexo) ficam pendentes para evolução futura.
 */
internal fun mimeTypeLegenda(formato: String): String = when (formato.trim().lowercase()) {
    "vtt", "webvtt" -> MimeTypes.TEXT_VTT
    "ass", "ssa" -> MimeTypes.TEXT_SSA
    "srt" -> MimeTypes.APPLICATION_SUBRIP
    else -> MimeTypes.TEXT_VTT
}

/** Legenda que se quer ver: a dos Ajustes ou a escolhida no menu. [idioma] nulo = desligada. */
internal data class LegendaPedida(
    val idioma: String?,
    val tipo: String = "legenda",
    val soLetreiros: Boolean = false,
    /** Escolhida no menu: vale como está, sem a regra do áudio no mesmo idioma. */
    val manual: Boolean = false,
)

/** Versão que está tocando: a marcada pelo play; sem marca, a do audioLocale dele. */
internal fun versaoEmUso(stream: StreamReproducao): VersaoAudio? =
    stream.versoesAudio.firstOrNull { it.emUso }
        ?: stream.versoesAudio.firstOrNull { it.idioma.equals(stream.audioLocale, ignoreCase = true) }

/** Log de prova de que o áudio trocou: só o idioma da faixa ativa (nunca URL, guid, token ou título). */
internal fun descricaoAudioAtivo(tracks: Tracks): String {
    val grupos = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val ativos = grupos.filter { it.isSelected }.map { it.getTrackFormat(0).language?.takeIf(String::isNotBlank) ?: "und" }
    return if (ativos.isEmpty()) "audio ativo=nenhum faixas=${grupos.size}" else "audio ativo=${ativos.joinToString(",")}"
}

/** Locale do áudio em uso; versão marcada sem idioma também cai no audioLocale. */
internal fun audioEmUso(stream: StreamReproducao): String? =
    versaoEmUso(stream)?.idioma?.ifBlank { null } ?: stream.audioLocale

/**
 * Faixa do stream que atende o pedido; o tipo (legenda ou CC) só desempata. Como na Crunchyroll,
 * áudio no mesmo idioma da legenda preferida liga só os letreiros (ou nada).
 */
internal fun legendaDe(legendas: List<LegendaStream>, pedida: LegendaPedida, audio: String? = null): LegendaStream? {
    val letreiros = if (pedida.manual) pedida.soLetreiros else audio != null && mesmoIdioma(audio, pedida.idioma)
    return legendas
        .filter { mesmoIdioma(it.idioma, pedida.idioma) && it.soLetreiros == letreiros }
        .sortedWith(compareByDescending<LegendaStream> { it.idioma.equals(pedida.idioma, ignoreCase = true) }
            .thenByDescending { it.tipo == pedida.tipo })
        .firstOrNull()
}

/**
 * [pedido] é um locale ou, na escolha feita antes de o stream chegar, o nome que o menu mostrava.
 * Espanhol vale nas duas variantes (es-419 e es-ES).
 */
internal fun mesmoIdioma(locale: String, pedido: String?): Boolean =
    pedido != null && (
        locale.equals(pedido, ignoreCase = true) ||
            nomeIdioma(locale) == pedido ||
            (locale.startsWith("es-") && pedido.startsWith("es-"))
        )

/**
 * Monta o [MediaItem] DASH com as legendas externas do [StreamReproducao].
 */
internal fun criarMediaItemDash(
    stream: StreamReproducao,
    idiomaLegendaInicial: String? = null,
): MediaItem {
    val configuracoesLegenda = stream.legendas
        .filter { it.url.isNotBlank() }
        .map { legenda ->
            val ehPadrao = idiomaLegendaInicial != null &&
                legenda.idioma.equals(idiomaLegendaInicial, ignoreCase = true)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(legenda.url))
                .setMimeType(mimeTypeLegenda(legenda.formato))
                .setLanguage(legenda.idioma)
                .setLabel(rotuloLegenda(legenda))
                .setSelectionFlags(if (ehPadrao) C.SELECTION_FLAG_DEFAULT else 0)
                .setRoleFlags(if (legenda.tipo == "cc") C.ROLE_FLAG_CAPTION else 0)
                .build()
        }

    // Configuração das legendas laterais no MediaItem (o DefaultMediaSourceFactory as liga).
    runCatching {
        Log.i(
            "KrunchyTVLegenda",
            "mediaItem legendas=${configuracoesLegenda.size} " +
                configuracoesLegenda.joinToString { "${it.label}/${it.language}/${it.mimeType}" },
        )
    }
    return MediaItem.Builder()
        .setUri(stream.urlManifesto)
        .setMimeType(MimeTypes.APPLICATION_MPD)
        .setSubtitleConfigurations(configuracoesLegenda)
        .build()
}

/**
 * Monta a [MediaSource] DASH protegida por Widevine padrão.
 *
 * IMPORTANTE (Ajustes 5, P1): as `SubtitleConfigurations` do MediaItem só são ligadas pelo
 * [DefaultMediaSourceFactory]; criar o DashMediaSource direto ignora as legendas laterais.
 */
@OptIn(UnstableApi::class)
internal fun criarDashMediaSource(
    fonteStream: FonteStream,
    stream: StreamReproducao,
    idiomaLegendaInicial: String? = null,
    aoLerInfoDrm: (String) -> Unit = {},
): MediaSource {
    val dataSourceFactory = criarHttpDataSourceFactory(fonteStream)
    val drmManager = criarDrmSessionManager(fonteStream, stream, aoLerInfoDrm)
    val mediaItem = criarMediaItemDash(stream, idiomaLegendaInicial)
    return DefaultMediaSourceFactory(dataSourceFactory)
        .setDrmSessionManagerProvider { drmManager }
        .createMediaSource(mediaItem)
}

/**
 * Cria o [PlayerView] do Media3 sem controles nativos (a UI Compose fica por cima),
 * mantendo a tela ligada e marcando a [SurfaceView] como segura para Widevine L1.
 */
@OptIn(UnstableApi::class)
fun criarPlayerViewSeguro(
    contexto: Context,
    player: ExoPlayer,
): PlayerView = PlayerView(contexto).apply {
    this.player = player
    useController = false
    keepScreenOn = true
    isFocusable = false
    isFocusableInTouchMode = false
    descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
    (videoSurfaceView as? SurfaceView)?.setSecure(true)
    runCatching {
        Log.i("KrunchyTVLegenda", "playerView subtitleView=${subtitleView != null}")
    }
}

/**
 * Abstração fina do motor de reprodução para permitir testes unitários JVM completos do
 * ciclo de vida (keepAlive, progresso, encerrarStream, faixas e erros) sem depender de
 * codecs de hardware nem da TV.
 */
internal interface MotorPlayer {
    val posicaoAtualSeg: Int
    val duracaoSeg: Int
    val tocando: Boolean
    val faixasVideo: List<FaixaVideo>
    val infoReproducao: InfoReproducaoPlayer
    /** Posição já baixada (buffer) em segundos; 0 quando o motor não informa. */
    val posicaoBufferSeg: Int get() = 0
    /** True quando o vídeo já entregou o primeiro quadro (ou pronto no motor simulado). */
    val primeiroQuadroRenderizado: Boolean get() = true
    /** Avisa quando as faixas (Tracks) mudam; o controlador usa para recompor o menu de Qualidade. */
    var aoMudarFaixas: (() -> Unit)?
        get() = null
        set(_) {}

    fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit)
    fun pausar()
    fun retomar()
    fun buscarPara(posicaoSeg: Int)
    fun aplicarQualidade(qualidade: String)
    fun aplicarLegenda(idioma: String?, rotulo: String? = null)
    fun aplicarAudio(idioma: String)
    fun parar()
    fun liberar()
}

/** Mantém no máximo uma sessão ativa e a recria ao voltar ao primeiro plano. */
internal class CicloSessaoMediaPlayer(private val criarSessao: () -> SessaoMediaLiberavel) {
    private var sessao: SessaoMediaLiberavel? = null
    val ativa: Boolean get() = sessao != null

    fun entrarEmPrimeiroPlano() {
        if (sessao == null) sessao = criarSessao()
    }

    fun sairDePrimeiroPlano() {
        sessao?.liberar()
        sessao = null
    }

    fun aoMudarLifecycle(evento: androidx.lifecycle.Lifecycle.Event) {
        when (evento) {
            androidx.lifecycle.Lifecycle.Event.ON_START -> entrarEmPrimeiroPlano()
            androidx.lifecycle.Lifecycle.Event.ON_STOP -> sairDePrimeiroPlano()
            else -> Unit
        }
    }
}

internal fun interface SessaoMediaLiberavel {
    fun liberar()
}

/** Atualiza apenas o estado visual; o callback não envia comandos de volta ao player/sessão. */
internal fun sincronizarPausaComPlayWhenReady(playWhenReady: Boolean, atualizarPausa: (Boolean) -> Unit) {
    atualizarPausa(!playWhenReady)
}

internal fun ativarSessaoSeEmPrimeiroPlano(
    estado: androidx.lifecycle.Lifecycle.State,
    ciclo: CicloSessaoMediaPlayer,
): Boolean {
    if (!estado.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return false
    ciclo.entrarEmPrimeiroPlano()
    return true
}

/**
 * Implementação real do [MotorPlayer] usando Media3 [ExoPlayer] + DASH + Widevine padrão.
 */
@OptIn(UnstableApi::class)
internal class MotorExoPlayerReal(
    private val contexto: Context,
    private val fonteStream: FonteStream,
    private val aoLerInfoDrm: (String) -> Unit = {},
) : MotorPlayer {

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(contexto)
        .setSeekBackIncrementMs((PreferenciasPlayer.lerRetrocederSeg(contexto) * 1000L))
        .setSeekForwardIncrementMs((PreferenciasPlayer.lerAvancarSeg(contexto) * 1000L))
        .build()
        .apply(::configurarFocoDeAudioDeVideo)

    private val ouvintePlayWhenReady = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            aoMudarPlayWhenReady?.invoke(playWhenReady)
        }
    }

    init {
        exoPlayer.addListener(ouvintePlayWhenReady)
    }

    private var listenerAtual: Player.Listener? = null

    override var primeiroQuadroRenderizado by mutableStateOf(false)
        private set

    override val posicaoAtualSeg: Int
        get() = (exoPlayer.currentPosition.coerceAtLeast(0L) / 1000L).toInt()

    override val duracaoSeg: Int
        get() = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.let { (it / 1000L).toInt() } ?: 0

    override val tocando: Boolean
        get() = exoPlayer.isPlaying

    override val faixasVideo: List<FaixaVideo>
        get() = extrairFaixasVideo(exoPlayer.currentTracks)

    override val posicaoBufferSeg: Int
        get() = (exoPlayer.bufferedPosition.coerceAtLeast(0L) / 1000L).toInt()

    override var aoMudarFaixas: (() -> Unit)? = null
    var aoMudarPlayWhenReady: ((Boolean) -> Unit)? = null

    override val infoReproducao: InfoReproducaoPlayer
        get() = extrairInfoReproducao(exoPlayer)

    override fun preparar(
        stream: StreamReproducao,
        posicaoInicialSeg: Int,
        aoErro: (Throwable) -> Unit,
    ) {
        Log.i("KrunchyTVLegenda", "preparar inicio rotulos=${stream.legendas.size}")
        primeiroQuadroRenderizado = false
        listenerAtual?.let { exoPlayer.removeListener(it) }
        val novoListener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                aoErro(error)
            }

            override fun onRenderedFirstFrame() {
                primeiroQuadroRenderizado = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val grupos = exoPlayer.currentTracks.groups
                if (playbackState == Player.STATE_READY &&
                    grupos.isNotEmpty() &&
                    grupos.none { it.type == C.TRACK_TYPE_VIDEO }
                ) {
                    primeiroQuadroRenderizado = true
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                fixarQualidade()
                // A legenda pedida antes de as trilhas chegarem ganha aqui a faixa exata.
                legendaPendente?.let { (idioma, rotulo) ->
                    if (grupoDeTexto(rotulo) != null) aplicarLegenda(idioma, rotulo)
                }
                aoMudarFaixas?.invoke()
                logTrilhasTexto("tracks")
                Log.i("KrunchyTVAudio", descricaoAudioAtivo(tracks))
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                // Prova de renderização: o Media3 entrega os cues ao PlayerView/SubtitleView.
                runCatching {
                    Log.i("KrunchyTVLegenda", "cues=${cueGroup.cues.size}")
                }
            }
        }
        listenerAtual = novoListener
        exoPlayer.addListener(novoListener)

        val source = criarDashMediaSource(
            fonteStream = fonteStream,
            stream = stream,
            aoLerInfoDrm = aoLerInfoDrm,
        )
        exoPlayer.setMediaSource(source, posicaoInicialSeg.coerceAtLeast(0) * 1000L)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun pausar() {
        exoPlayer.pause()
    }

    override fun retomar() {
        exoPlayer.play()
    }

    override fun buscarPara(posicaoSeg: Int) {
        exoPlayer.seekTo(posicaoSeg.coerceAtLeast(0) * 1000L)
    }

    private var qualidadeDesejada = SeletorQualidade.AUTOMATICA

    override fun aplicarQualidade(qualidade: String) {
        qualidadeDesejada = qualidade
        fixarQualidade()
    }

    /** Reaplicada a cada troca de faixas: o override vale só para a mídia em que foi criado. */
    private fun fixarQualidade() {
        val atuais = exoPlayer.trackSelectionParameters
        val novos = parametrosDeQualidade(atuais, exoPlayer.currentTracks, qualidadeDesejada)
        if (novos != atuais) exoPlayer.trackSelectionParameters = novos
    }

    private var legendaPendente: Pair<String, String>? = null

    private fun grupoDeTexto(rotulo: String) = exoPlayer.currentTracks.groups.firstOrNull { g ->
        g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { i -> g.getTrackFormat(i).label == rotulo }
    }

    override fun aplicarLegenda(idioma: String?, rotulo: String?) {
        legendaPendente = null
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (idioma.isNullOrBlank() || idioma.equals("Desativadas", ignoreCase = true)) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setPreferredTextLanguage(idioma)
            // Legenda e CC do mesmo idioma são faixas distintas: escolhe a faixa exata pelo rótulo.
            val grupo = if (rotulo.isNullOrBlank()) null else grupoDeTexto(rotulo)
            if (grupo == null && !rotulo.isNullOrBlank()) legendaPendente = idioma to rotulo
            if (grupo != null) {
                builder.setOverrideForType(TrackSelectionOverride(grupo.mediaTrackGroup, 0))
            } else {
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            }
            runCatching {
                Log.i(
                    "KrunchyTVLegenda",
                    "aplicar idioma=$idioma rotulo=$rotulo grupo=${grupo != null}",
                )
            }
        }
        exoPlayer.trackSelectionParameters = builder.build()
        logTrilhasTexto("depois")
    }

    /** Diagnóstico de legendas (P1): trilhas TEXT carregadas e qual está selecionada. */
    private fun logTrilhasTexto(evento: String) {
        runCatching {
            val grupos = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val descricao = grupos.map { g ->
                val fmt = g.getTrackFormat(0)
                "${fmt.label}/${fmt.language}/${fmt.sampleMimeType}/sel=${g.isSelected}"
            }
            Log.i(
                "KrunchyTVLegenda",
                "$evento grupos=${grupos.size} desativado=${exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)} $descricao",
            )
        }
    }

    override fun aplicarAudio(idioma: String) {
        if (idioma.isBlank()) return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setPreferredAudioLanguage(idioma)
            .build()
    }

    override fun parar() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }

    override fun liberar() {
        exoPlayer.removeListener(ouvintePlayWhenReady)
        listenerAtual?.let { exoPlayer.removeListener(it) }
        listenerAtual = null
        exoPlayer.release()
    }
}

/** Espelha comandos externos pela mesma lógica de UI/progresso do player. */
@UnstableApi
internal class PlayerSessaoEncaminhado(
    player: Player,
    private val aoMudarPlay: (Boolean) -> Unit,
    private val aoBuscar: (Long) -> Unit,
    private val temProximo: Boolean,
    private val aoProximo: () -> Unit,
) : ForwardingSimpleBasePlayer(player) {
    override fun getState(): SimpleBasePlayer.State {
        val state = super.getState()
        if (!temProximo) return state
        val comandos = state.availableCommands.buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .build()
        return state.buildUpon().setAvailableCommands(comandos).build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        aoMudarPlay(playWhenReady)
        return super.handleSetPlayWhenReady(playWhenReady)
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (seekCommand == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM && temProximo) {
            aoProximo()
            return Futures.immediateVoidFuture()
        }
        return executarSeekEncaminhado(positionMs) { millis ->
            if (mediaItemIndex == player.currentMediaItemIndex && millis >= 0L) aoBuscar(millis)
        }
    }
}

/** O callback do app executa o seek real; a sessão não deve encaminhá-lo uma segunda vez. */
internal fun executarSeekEncaminhado(positionMs: Long, aoBuscar: (Long) -> Unit): ListenableFuture<*> {
    aoBuscar(positionMs)
    return Futures.immediateVoidFuture()
}

@OptIn(UnstableApi::class)
internal fun extrairFaixasVideo(tracks: Tracks): List<FaixaVideo> =
    tracks.groups
        .filter { it.type == C.TRACK_TYPE_VIDEO }
        .flatMap { grupo ->
            (0 until grupo.length).mapNotNull { i ->
                val fmt = grupo.getTrackFormat(i)
                if (fmt.height <= 0 || !grupo.isTrackSupported(i)) null
                else FaixaVideo(
                    altura = fmt.height,
                    largura = fmt.width.takeIf { it > 0 },
                    bitrate = fmt.bitrate.takeIf { it > 0 },
                    codec = fmt.codecs,
                )
            }
        }
        .distinctBy { it.altura }
        .sortedByDescending { it.altura }

/**
 * Fixa a altura escolhida por override (teto de tamanho deixava o ABR cair para menos);
 * "Automática" tira o override e devolve a escolha ao ABR.
 */
@OptIn(UnstableApi::class)
internal fun parametrosDeQualidade(
    atuais: TrackSelectionParameters,
    tracks: Tracks,
    qualidade: String,
): TrackSelectionParameters {
    val builder = atuais.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
    if (!qualidade.equals(SeletorQualidade.AUTOMATICA, ignoreCase = true)) {
        val altura = SeletorQualidade.escolher(extrairFaixasVideo(tracks), qualidade)?.altura
        for (grupo in tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }) {
            val indices = (0 until grupo.length).filter {
                grupo.isTrackSupported(it) && grupo.getTrackFormat(it).height == altura
            }
            if (indices.isNotEmpty()) {
                builder.setOverrideForType(TrackSelectionOverride(grupo.mediaTrackGroup, indices))
                break
            }
        }
    }
    return builder.build()
}

@OptIn(UnstableApi::class)
internal fun extrairInfoReproducao(player: ExoPlayer): InfoReproducaoPlayer {
    val fmt = player.videoFormat
    val w = player.videoSize.width.takeIf { it > 0 } ?: fmt?.width?.takeIf { it > 0 }
    val h = player.videoSize.height.takeIf { it > 0 } ?: fmt?.height?.takeIf { it > 0 }
    val resolucao = if (w != null && h != null) "${w}x$h" else null
    val taxaBits = fmt?.bitrate?.takeIf { it > 0 }?.let { "${it / 1000} kbps" }
    val codec = fmt?.codecs?.takeIf { it.isNotBlank() }
    val perdidos = player.videoDecoderCounters?.droppedBufferCount?.toString()
    val bufferSeg = ((player.bufferedPosition - player.currentPosition).coerceAtLeast(0L) / 1000L)
        .takeIf { player.bufferedPosition > 0L }
        ?.let { "${it}s" }
    return InfoReproducaoPlayer(
        resolucao = resolucao,
        taxaBits = taxaBits,
        codec = codec,
        quadrosPerdidos = perdidos,
        buffer = bufferSeg,
    )
}

/** Pede foco permanente de mídia; uma pausa explícita não autoriza outro app a retomar sozinho. */
internal fun configurarFocoDeAudioDeVideo(player: ExoPlayer) {
    val config = configuracaoFocoDeAudioDeVideo()
    player.setAudioAttributes(config.atributos, config.tratarFocoAutomaticamente)
}

internal data class ConfiguracaoFocoAudioPlayer(
    val atributos: androidx.media3.common.AudioAttributes,
    val tratarFocoAutomaticamente: Boolean,
)

internal fun configuracaoFocoDeAudioDeVideo() = ConfiguracaoFocoAudioPlayer(
    atributos = androidx.media3.common.AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build(),
    tratarFocoAutomaticamente = true,
)

/**
 * Traduz falhas de abertura/reprodução em mensagens legíveis para a UI,
 * destacando limite de telas simultâneas e sem expor tokens ou URLs sensíveis.
 */
internal fun traduzirErroPlayerReal(erro: Throwable): String {
    // Na licença, o CR-08 chega embrulhado (PlaybackException): vale a cadeia de causas.
    val cadeia = generateSequence(erro) { it.cause }
    if (cadeia.any { it is ErroLimiteTelasException || (it as? ErroDados)?.codigo == CodigoErro.LIMITE_TELAS }) {
        return MENSAGEM_LIMITE_TELAS
    }
    val mensagem = cadeia
        .mapNotNull { it.message }
        .joinToString(" ")
        .lowercase()
    return when {
        "too_many_active_streams" in mensagem ||
            "too many active streams" in mensagem ||
            "stream_limit" in mensagem ||
            "limite de telas" in mensagem ||
            "429" in mensagem ->
            MENSAGEM_LIMITE_TELAS
        "drm" in mensagem || "widevine" in mensagem || "license" in mensagem || "licen" in mensagem ->
            "Não foi possível validar a proteção do vídeo (DRM)."
        "401" in mensagem || "403" in mensagem || "unauthorized" in mensagem ->
            "Sua sessão expirou. Entre novamente na conta."
        else ->
            "Não foi possível reproduzir este episódio. Tente de novo."
    }
}

/**
 * Controlador de ciclo de vida do player real:
 * - Abre stream via [FonteStream.abrirStream] e prepara o [MotorPlayer] (se cancelado durante
 *   abrirStream, encerra o stream remoto no [escopoEncerramento]).
 * - Executa `manterVivo` no intervalo `renovarSeg` (limitado entre 30 s e 600 s).
 * - Salva progresso via `salvarProgresso` na pausa, a cada 30 s e ao encerrar, sem duplicar.
 * - No ON_STOP para o motor e encerra o stream remoto mantendo a posição; no ON_START reabre.
 * - No onDispose libera o ExoPlayer sincronamente e encerra o stream num escopo que sobrevive à tela.
 * - Implementa [ControleFaixasPlayer] ligado a [SeletorQualidade].
 */
internal class ControladorPlayerReal(
    private val fonteStream: FonteStream,
    private val motor: MotorPlayer,
    private val escopo: CoroutineScope,
    private val dispatcherIo: CoroutineDispatcher = Dispatchers.IO,
    private val escopoEncerramento: CoroutineScope = EscopoEncerramentoPlayer,
    private val dispatcherMain: CoroutineDispatcher = Dispatchers.Main.immediate,
    reproducaoAutomaticaInicial: Boolean = true,
    private var legendaPedida: LegendaPedida = LegendaPedida(null),
) : ControleFaixasPlayer {

    /** Rótulo que o menu deve marcar para o stream atual. */
    var rotuloLegendaEmUso = "Desativadas"
        private set

    private var streamAtual: StreamReproducao? = null
    private var episodioUltimo: String? = null
    private var posicaoParaRetomarSeg: Int = 0
    private var encerradoParaBackground: Boolean = false
    private var aoErroUltimo: (String) -> Unit = {}
    private var jobKeepAlive: Job? = null
    private var jobProgresso: Job? = null
    private val streamEncerrado = AtomicBoolean(false)
    private val motorLiberado = AtomicBoolean(false)
    private val ultimoProgressoSalvo = AtomicReference<Pair<String, Int>?>(null)
    // Estado observável: o check do menu de Qualidade muda NA HORA em que a escolha é feita.
    private var qualidadeSelecionada by androidx.compose.runtime.mutableStateOf(SeletorQualidade.AUTOMATICA)

    // Estado observável: muda quando as Tracks do ExoPlayer chegam/atualizam, para o menu de
    // Qualidade recompor com as alturas que existem de verdade.
    private val versaoFaixas = mutableIntStateOf(0)

    init {
        motor.aoMudarFaixas = { versaoFaixas.intValue++ }
    }

    override var reproducaoAutomatica: Boolean = reproducaoAutomaticaInicial

    var erroLegivel: String? = null
        private set

    override val qualidadesDisponiveis: List<String>
        get() {
            // Lê o estado antes das faixas: recomPõe quando o Tracks muda.
            versaoFaixas.intValue
            val alturas = motor.faixasVideo.map { it.altura }
            if (alturas.isEmpty()) return listOf(SeletorQualidade.AUTOMATICA)
            val todas = (alturas + ALTURAS_PADRAO).distinct().sortedDescending()
            return listOf(SeletorQualidade.AUTOMATICA) + todas.map { "${it}p" }
        }

    override val qualidadesIndisponiveis: Set<String>
        get() {
            val doEpisodio = motor.faixasVideo.map { SeletorQualidade.rotulo(it) }.toSet()
            return qualidadesDisponiveis.toSet() - doEpisodio - SeletorQualidade.AUTOMATICA
        }

    // O padrão dos Ajustes pode não existir neste episódio: marca a altura que está valendo.
    override val qualidadeAtual: String
        get() {
            if (qualidadeSelecionada !in qualidadesIndisponiveis) return qualidadeSelecionada
            return SeletorQualidade.escolher(motor.faixasVideo, qualidadeSelecionada)
                ?.let { SeletorQualidade.rotulo(it) } ?: qualidadeSelecionada
        }

    override val infoReproducao: InfoReproducaoPlayer
        get() = motor.infoReproducao

    override val posicaoBufferSeg: Int?
        get() = motor.posicaoBufferSeg.takeIf { it > 0 }

    override fun selecionarQualidade(qualidade: String) {
        qualidadeSelecionada = qualidade
        motor.aplicarQualidade(qualidade)
    }

    suspend fun abrir(
        episodioId: String,
        posicaoInicialSeg: Int = 0,
        aoErroPlayback: (String) -> Unit = {},
    ): StreamReproducao? {
        if (motorLiberado.get()) return null
        encerrarSessaoSincrono(liberarMotor = false)
        streamEncerrado.set(false)
        encerradoParaBackground = false
        episodioUltimo = episodioId
        posicaoParaRetomarSeg = posicaoInicialSeg.coerceAtLeast(0)
        aoErroUltimo = aoErroPlayback
        erroLegivel = null

        val stream = try {
            withContext(dispatcherIo) {
                var aberto: StreamReproducao? = null
                try {
                    aberto = fonteStream.abrirStream(episodioId)
                    ensureActive()
                    aberto
                } catch (e: CancellationException) {
                    aberto?.let { s ->
                        escopoEncerramento.launch {
                            withTimeoutOrNull(TIMEOUT_ENCERRAR_STREAM_MS) {
                                runCatching { fonteStream.encerrarStream(s) }
                            }
                        }
                    }
                    throw e
                }
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            val msg = traduzirErroPlayerReal(e)
            erroLegivel = msg
            aoErroPlayback(msg)
            return null
        }

        if (motorLiberado.get()) {
            escopoEncerramento.launch {
                withTimeoutOrNull(TIMEOUT_ENCERRAR_STREAM_MS) {
                    runCatching { fonteStream.encerrarStream(stream) }
                }
            }
            return null
        }

        streamAtual = stream
        withContext(dispatcherMain) {
            if (motorLiberado.get()) return@withContext
            motor.preparar(stream, posicaoParaRetomarSeg) { erro ->
                val msg = traduzirErroPlayerReal(erro)
                erroLegivel = msg
                aoErroPlayback(msg)
            }
            aplicarLegendaPedida(stream)
            runCatching {
                Log.i(
                    "KrunchyTVLegenda",
                    "stream legendas=${stream.legendas.size} embutida=${stream.legendaEmbutida} " +
                        "idiomas=${stream.legendas.map { it.idioma }} " +
                        "audio=${audioEmUso(stream)}",
                )
            }
        }
        iniciarKeepAlive(stream)
        iniciarSalvamentoPeriodico(stream)
        return stream
    }

    /**
     * Reabre o episódio na última posição salva ao voltar do segundo plano (ON_START após ON_STOP).
     */
    suspend fun reabrirAposSegundoPlano(): StreamReproducao? {
        if (!encerradoParaBackground || motorLiberado.get()) return null
        val ep = episodioUltimo ?: return null
        return abrir(ep, posicaoParaRetomarSeg, aoErroUltimo)
    }

    fun pausar() {
        motor.pausar()
        val s = streamAtual ?: return
        val pos = motor.posicaoAtualSeg
        posicaoParaRetomarSeg = pos
        escopo.launch(dispatcherIo) {
            salvarProgressoSeMudou(s.episodioId, pos)
        }
    }

    fun retomar() {
        motor.retomar()
    }

    fun buscarPara(posicaoSeg: Int) {
        val segura = posicaoSeg.coerceAtLeast(0)
        posicaoParaRetomarSeg = segura
        motor.buscarPara(segura)
        val stream = streamAtual ?: return
        escopo.launch(dispatcherIo) { salvarProgressoSeMudou(stream.episodioId, segura) }
    }

    fun selecionarLegenda(idioma: String?, rotulo: String? = null) {
        val faixa = streamAtual?.legendas?.firstOrNull { rotuloLegenda(it) == rotulo }
        legendaPedida = LegendaPedida(idioma, faixa?.tipo ?: "legenda", faixa?.soLetreiros == true, manual = true)
        rotuloLegendaEmUso = rotulo ?: "Desativadas"
        motor.aplicarLegenda(idioma, rotulo)
    }

    /** Ajustes 6: com legenda queimada no vídeo, a soft começa desligada. */
    private fun aplicarLegendaPedida(stream: StreamReproducao) {
        val faixa = if (stream.legendaEmbutida != null) {
            null
        } else {
            legendaDe(stream.legendas, legendaPedida, audioEmUso(stream))
        }
        val rotulo = faixa?.let(::rotuloLegenda)
        rotuloLegendaEmUso = rotulo ?: "Desativadas"
        motor.aplicarLegenda(faixa?.idioma, rotulo)
    }

    fun selecionarAudio(idioma: String) {
        motor.aplicarAudio(idioma)
    }

    /**
     * Troca de dublagem pelo contrato [FonteStream.trocarAudio]: guarda a posição, abre a
     * versão [novoEpisodioId] (guid), prepara o motor nela e dá seek na mesma posição.
     * O stream antigo é descartado (a fonte encerra o token). A legenda escolhida continua
     * quando o idioma existe no novo stream. Se abrir falhar, o stream atual fica.
     */
    suspend fun trocarVersaoAudio(novoEpisodioId: String): StreamReproducao? {
        if (motorLiberado.get()) return null
        val atual = streamAtual ?: return null
        if (novoEpisodioId == atual.episodioId) return atual
        val posicao = motor.posicaoAtualSeg
        posicaoParaRetomarSeg = posicao
        jobKeepAlive?.cancel()
        jobKeepAlive = null
        jobProgresso?.cancel()
        jobProgresso = null

        val novo = try {
            withContext(dispatcherIo) { fonteStream.trocarAudio(atual, novoEpisodioId) }
        } catch (e: CancellationException) {
            iniciarKeepAlive(atual)
            iniciarSalvamentoPeriodico(atual)
            throw e
        } catch (e: Exception) {
            // Falhou: o stream atual continua valendo; retoma o ciclo dele.
            iniciarKeepAlive(atual)
            iniciarSalvamentoPeriodico(atual)
            val msg = traduzirErroPlayerReal(e)
            erroLegivel = msg
            aoErroUltimo(msg)
            return null
        }

        if (motorLiberado.get()) {
            escopoEncerramento.launch {
                withTimeoutOrNull(TIMEOUT_ENCERRAR_STREAM_MS) {
                    runCatching { fonteStream.encerrarStream(novo) }
                }
            }
            return null
        }

        streamAtual = novo
        episodioUltimo = novo.episodioId
        streamEncerrado.set(false)
        withContext(dispatcherMain) {
            if (motorLiberado.get()) return@withContext
            motor.preparar(novo, posicao) { erro ->
                val msg = traduzirErroPlayerReal(erro)
                erroLegivel = msg
                aoErroUltimo(msg)
            }
            aplicarLegendaPedida(novo)
        }
        iniciarKeepAlive(novo)
        iniciarSalvamentoPeriodico(novo)
        return novo
    }

    /** Chamado no ON_STOP: para o motor (sem destruir), salva progresso e encerra o stream remoto. */
    fun pararParaSegundoPlano() {
        if (streamAtual != null) {
            encerradoParaBackground = true
        }
        if (!motorLiberado.get()) motor.pausar()
        encerrarSessaoSincrono(liberarMotor = false)
    }

    /**
     * Chamado no onDispose: libera o ExoPlayer sincronamente e dispara salvarProgresso +
     * encerrarStream no [escopoEncerramento], que sobrevive ao cancelamento da tela.
     */
    fun encerrarDefinitivoSincrono() {
        encerradoParaBackground = false
        encerrarSessaoSincrono(liberarMotor = true)
    }

    /** Versão suspend para testes e trocas controladas de episódio. */
    suspend fun encerrar() {
        encerradoParaBackground = false
        val stream = streamAtual
        val posFinal = motor.posicaoAtualSeg
        posicaoParaRetomarSeg = posFinal
        jobKeepAlive?.cancel()
        jobKeepAlive = null
        jobProgresso?.cancel()
        jobProgresso = null
        if (motorLiberado.compareAndSet(false, true)) {
            motor.liberar()
        }
        if (stream != null && streamEncerrado.compareAndSet(false, true)) {
            streamAtual = null
            withContext(dispatcherIo) {
                withTimeoutOrNull(TIMEOUT_ENCERRAR_STREAM_MS) {
                    salvarProgressoSeMudou(stream.episodioId, posFinal)
                    runCatching { fonteStream.encerrarStream(stream) }
                }
            }
        }
    }

    private fun encerrarSessaoSincrono(liberarMotor: Boolean) {
        jobKeepAlive?.cancel()
        jobKeepAlive = null
        jobProgresso?.cancel()
        jobProgresso = null

        val posFinal = if (!motorLiberado.get()) motor.posicaoAtualSeg else posicaoParaRetomarSeg
        posicaoParaRetomarSeg = posFinal

        if (liberarMotor) {
            if (motorLiberado.compareAndSet(false, true)) {
                motor.liberar()
            }
        } else if (!motorLiberado.get() && streamAtual != null) {
            motor.parar()
        }

        val stream = streamAtual
        if (stream != null && streamEncerrado.compareAndSet(false, true)) {
            streamAtual = null
            escopoEncerramento.launch {
                withTimeoutOrNull(TIMEOUT_ENCERRAR_STREAM_MS) {
                    salvarProgressoSeMudou(stream.episodioId, posFinal)
                    runCatching { fonteStream.encerrarStream(stream) }
                }
            }
        }
    }

    private suspend fun salvarProgressoSeMudou(episodioId: String, posicaoSeg: Int) {
        val chave = episodioId to posicaoSeg.coerceAtLeast(0)
        val anterior = ultimoProgressoSalvo.getAndSet(chave)
        if (anterior == chave) return
        runCatching { fonteStream.salvarProgresso(chave.first, chave.second) }
            .onFailure { ultimoProgressoSalvo.compareAndSet(chave, anterior) }
    }

    private fun iniciarKeepAlive(stream: StreamReproducao) {
        jobKeepAlive?.cancel()
        val intervaloMs = stream.renovarSeg
            .coerceIn(INTERVALO_MIN_KEEP_ALIVE_SEG, INTERVALO_MAX_KEEP_ALIVE_SEG) * 1000L
        jobKeepAlive = escopo.launch(dispatcherMain) {
            while (isActive) {
                delay(intervaloMs)
                val pos = if (!motorLiberado.get()) motor.posicaoAtualSeg else posicaoParaRetomarSeg
                posicaoParaRetomarSeg = pos
                withContext(dispatcherIo) {
                    runCatching { fonteStream.manterVivo(stream, pos) }
                }
            }
        }
    }

    private fun iniciarSalvamentoPeriodico(stream: StreamReproducao) {
        jobProgresso?.cancel()
        val intervaloMs = INTERVALO_SALVAR_PROGRESSO_SEG * 1000L
        jobProgresso = escopo.launch(dispatcherMain) {
            while (isActive) {
                delay(intervaloMs)
                if (!motorLiberado.get() && motor.tocando) {
                    val pos = motor.posicaoAtualSeg
                    posicaoParaRetomarSeg = pos
                    withContext(dispatcherIo) {
                        salvarProgressoSeMudou(stream.episodioId, pos)
                    }
                }
            }
        }
    }
}
