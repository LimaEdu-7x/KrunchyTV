package dev.krunchytv.tv.ui

import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.rotate
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.PlayerView
import dev.krunchytv.tv.dados.VersaoAudio
import android.content.Context
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.media3.session.MediaSession
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import dev.krunchytv.tv.R
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.dados.nomeIdioma
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.TipoTrecho
import dev.krunchytv.tv.dados.TipoTrechoPular
import dev.krunchytv.tv.dados.TrechoPular
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * R18-7 & R18-8: Metadados técnicos de reprodução fornecidos pelo player real (ou nulos no modo falso).
 */
data class InfoReproducaoPlayer(
    val resolucao: String? = null,
    val taxaBits: String? = null,
    val codec: String? = null,
    val quadrosPerdidos: String? = null,
    val buffer: String? = null,
)

/**
 * R18-7 & R20 C2: Interface clara para o Backend ligar a seleção de faixas/qualidade, telemetria
 * e preferência de reprodução automática da conta.
 */
interface ControleFaixasPlayer {
    val qualidadesDisponiveis: List<String>
    /** Aparecem no menu, mas o episódio não tem. */
    val qualidadesIndisponiveis: Set<String> get() = emptySet()
    val qualidadeAtual: String
    val infoReproducao: InfoReproducaoPlayer
    /** Posição já baixada (buffer) em segundos, quando o player real informa. */
    val posicaoBufferSeg: Int? get() = null
    val reproducaoAutomatica: Boolean get() = true
    fun selecionarQualidade(qualidade: String)
}

class ControleFaixasPlayerFalso(
    override val qualidadesDisponiveis: List<String> = listOf("Automática", "1080p", "720p", "480p", "360p"),
    qualidadeInicial: String = "Automática",
    override val infoReproducao: InfoReproducaoPlayer = InfoReproducaoPlayer(),
    override val reproducaoAutomatica: Boolean = true,
) : ControleFaixasPlayer {
    private var selecionada by mutableStateOf(qualidadeInicial)
    override val qualidadeAtual: String get() = selecionada
    override fun selecionarQualidade(qualidade: String) {
        if (qualidade in qualidadesDisponiveis) {
            selecionada = qualidade
        }
    }
}

/**
 * R18-8: Preferências persistidas do player (avançar e retroceder separados: 10 s, 15 s ou 30 s).
 */
object PreferenciasPlayer {
    private const val ARQUIVO = "krunchytv_player_prefs"
    private const val CHAVE_AVANCAR = "pulo_avancar_seg"
    private const val CHAVE_RETROCEDER = "pulo_retroceder_seg"
    val opcoesPuloSeg: List<Int> = listOf(10, 15, 30)

    fun lerAvancarSeg(contexto: Context): Int {
        val v = contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE).getInt(CHAVE_AVANCAR, 10)
        return if (v in opcoesPuloSeg) v else 10
    }

    fun salvarAvancarSeg(contexto: Context, segundos: Int) {
        val seguro = if (segundos in opcoesPuloSeg) segundos else 10
        contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE).edit().putInt(CHAVE_AVANCAR, seguro).apply()
    }

    fun lerRetrocederSeg(contexto: Context): Int {
        val v = contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE).getInt(CHAVE_RETROCEDER, 10)
        return if (v in opcoesPuloSeg) v else 10
    }

    fun salvarRetrocederSeg(contexto: Context, segundos: Int) {
        val seguro = if (segundos in opcoesPuloSeg) segundos else 10
        contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE).edit().putInt(CHAVE_RETROCEDER, seguro).apply()
    }
}

internal enum class AbaPlayer(val rotulo: String) {
    Info("Info"),
    Legendas("Legendas"),
    Audio("Áudio"),
    Qualidade("Qualidade"),
    Configuracoes("Configurações"),
}

/** Sombra dos títulos e dos tempos sobre o vídeo (soma-se ao degradê inferior para o contraste de 4,5:1). */
private val SombraDoTextoDoPlayer = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.9f), Offset(0f, 1f), 6f)

/** Sonda opcional de teste; null em produção, sem custo de callback por recomposição. */
internal val LocalPlayerConteudoRecompositionProbe = compositionLocalOf<(() -> Unit)?> { null }
internal val LocalBeforeAutoSkipFrameForTest = compositionLocalOf<(((cancelar: () -> Unit) -> Unit)?)> { null }

@Composable
fun TelaPlayer(
    repositorio: Repositorio,
    animeId: String,
    episodioId: String,
    controleFaixas: ControleFaixasPlayer = remember { ControleFaixasPlayerFalso() },
    posicaoInicialSeg: Int? = null,
    aoAbrirAnime: (String) -> Unit = {},
    fonteStream: FonteStream? = null,
    extrasReproducao: ExtrasReproducao? = null,
    /** Só para testes: legendas fixas na tela quando não há motor real (o motor real entrega as suas). */
    legendaDeTeste: List<androidx.media3.common.text.Cue>? = null,
    /** Só para testes: aviso de áudio na tela sem motor real. */
    avisoDeTeste: String? = null,
) {
    TelaPlayerComMotor(
        repositorio = repositorio,
        animeId = animeId,
        episodioId = episodioId,
        controleFaixas = controleFaixas,
        posicaoInicialSeg = posicaoInicialSeg,
        aoAbrirAnime = aoAbrirAnime,
        fonteStream = fonteStream,
        extrasReproducao = extrasReproducao,
        legendaDeTeste = legendaDeTeste,
        avisoDeTeste = avisoDeTeste,
        motorDeTeste = null,
    )
}

@Composable
internal fun TelaPlayerComMotor(
    repositorio: Repositorio,
    animeId: String,
    episodioId: String,
    controleFaixas: ControleFaixasPlayer = remember { ControleFaixasPlayerFalso() },
    posicaoInicialSeg: Int? = null,
    aoAbrirAnime: (String) -> Unit = {},
    fonteStream: FonteStream? = null,
    extrasReproducao: ExtrasReproducao? = null,
    legendaDeTeste: List<androidx.media3.common.text.Cue>? = null,
    avisoDeTeste: String? = null,
    motorDeTeste: MotorPlayer? = null,
) {
    var anime by remember { mutableStateOf<Anime?>(null) }
    // Séries longas: só o episódio tocado e o próximo são lidos, nunca a série inteira.
    var epAtual by remember(animeId, episodioId) { mutableStateOf<Episodio?>(null) }
    var proximoEp by remember(animeId, episodioId) { mutableStateOf<Episodio?>(null) }
    var proximoParaEpId by remember(animeId, episodioId) { mutableStateOf<String?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var tentativa by remember { mutableIntStateOf(0) }
    var legendaManual by remember { mutableStateOf<LegendaPedida?>(null) }
    val focoErro = remember { FocusRequester() }

    LaunchedEffect(animeId, episodioId, tentativa) {
        erro = null
        try {
            coroutineScope {
                val deferredAnime = async { repositorio.anime(animeId) }
                // O id pode ser de outro áudio do mesmo episódio (Continuar, up_next): o repositório resolve.
                val atual = repositorio.episodioPorId(animeId, episodioId)
                    ?: run {
                        val primeira = repositorio.retomada(animeId)?.temporada
                            ?: repositorio.temporadas(animeId).firstOrNull()?.numero ?: 1
                        repositorio.episodiosDaTemporada(animeId, primeira).minByOrNull { it.numero }
                    }
                    ?: error("Episódio $episodioId não encontrado")
                proximoParaEpId = atual.id
                // O próximo sai assim que o episódio atual é conhecido, sem esperar anime(animeId).
                launch {
                    val prox = try {
                        repositorio.proximoEpisodio(animeId, atual)
                    } catch (e: Exception) {
                        if (e.cancelamentoDeVerdade()) throw e
                        null
                    }
                    if (proximoParaEpId == atual.id) {
                        proximoEp = prox
                    }
                }
                anime = deferredAnime.await()
                epAtual = atual
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao abrir episódio $episodioId", e)
            erro = "Não foi possível abrir o episódio."
        }
    }

    // Ao avançar para outro episódio dentro do player, busca o próximo dele.
    LaunchedEffect(epAtual?.id) {
        val atual = epAtual ?: return@LaunchedEffect
        if (atual.id == proximoParaEpId) return@LaunchedEffect
        proximoParaEpId = atual.id
        proximoEp = null
        val prox = try {
            repositorio.proximoEpisodio(animeId, atual)
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            null
        }
        if (epAtual?.id == atual.id) {
            proximoEp = prox
        }
    }

    LaunchedEffect(erro) {
        if (erro != null) {
            tentarFocarRepetindo(tentativas = 4) { focoErro.tentarFocar() }
        }
    }

    val a = anime
    val ep = epAtual

    when {
        erro != null -> Box(Modifier.fillMaxSize().background(Cores.fundo)) {
            ErroTelaComFoco(erro!!, foco = focoErro, aoTentar = { tentativa++ })
        }
        a != null && ep != null -> androidx.compose.runtime.key(ep.id) {
            PlayerConteudo(
                anime = a,
                episodio = ep,
                todosEpisodios = listOf(ep),
                proximoEpisodio = proximoEp,
                controleFaixas = controleFaixas,
                posicaoInicialOverride = posicaoInicialSeg.takeIf { ep.id == episodioId || episodioId in ep.outrosIds },
                aoIrParaProximo = { destino ->
                    if (destino.id != ep.id) epAtual = destino
                },
                aoAbrirAnime = aoAbrirAnime,
                legendaManual = legendaManual,
                aoEscolherLegendaManual = { legendaManual = it },
                fonteStream = fonteStream,
                extrasReproducao = extrasReproducao,
                legendaDeTeste = legendaDeTeste,
                avisoDeTeste = avisoDeTeste,
                motorDeTeste = motorDeTeste,
            )
        }
        else -> CarregandoPlayer()
    }
}

/**
 * Áudio escolhido À MÃO no player, por série, até o app fechar: os próximos episódios da série
 * começam nele. Não mexe na preferência dos Ajustes.
 */
internal object AudioManualPorSerie {
    // A chave leva o perfil: a escolha de um perfil nunca vale para outro. Troca de perfil e saída da conta limpam (CacheTelas.limpar).
    private val mapa = mutableMapOf<String, String>()
    private fun chave(perfilId: String, animeId: String) = "$perfilId|$animeId"
    fun ler(perfilId: String, animeId: String): String? = mapa[chave(perfilId, animeId)]
    fun gravar(perfilId: String, animeId: String, locale: String) { mapa[chave(perfilId, animeId)] = locale }
    fun limpar() = mapa.clear()
}

/** A versão do stream no idioma do áudio manual; null quando este episódio não tem esse áudio. */
internal fun versaoDoAudioManual(stream: StreamReproducao, locale: String): VersaoAudio? =
    stream.versoesAudio.firstOrNull { mesmoIdioma(it.idioma, locale) }

/**
 * Resolve o próximo episódio dentro da lista local [todosEpisodios], sem nunca cair em `firstOrNull()`
 * (o que voltaria ao E1). Se [candidatoExtra] vier com id ausente da lista local (ex.: outra versão
 * de áudio), busca o episódio seguinte por (temporada, número); se não achar, usa o próprio extra:
 * o up_next da Crunchyroll pode apontar para episódio de outra temporada, fora da lista carregada.
 */
internal fun resolverProximoEpisodio(
    todosEpisodios: List<Episodio>,
    atual: Episodio,
    candidatoExtra: Episodio?,
): Episodio? {
    if (todosEpisodios.isEmpty()) return null
    val ordenados = todosEpisodios.sortedWith(compareBy({ it.temporada }, { it.numero }))
    if (candidatoExtra != null) {
        ordenados.firstOrNull { it.id == candidatoExtra.id && it.id != atual.id }?.let { return it }
        ordenados.firstOrNull {
            it.id != atual.id &&
                it.temporada == candidatoExtra.temporada &&
                it.numero == candidatoExtra.numero
        }?.let { return it }
        if (candidatoExtra.id != atual.id) return candidatoExtra
    }
    return ordenados.firstOrNull {
        it.id != atual.id &&
            (it.temporada > atual.temporada || (it.temporada == atual.temporada && it.numero > atual.numero))
    }
}

@Composable
private fun CarregandoPlayer() {
    Box(Modifier.fillMaxSize().background(Cores.fundo).testTag("player:carregando")) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 40.dp, vertical = 32.dp),
        ) {
            BlocoEsqueleto(Modifier.width(160.dp).height(14.dp), raio = 4.dp)
            Spacer(Modifier.height(8.dp))
            BlocoEsqueleto(Modifier.width(280.dp).height(22.dp), raio = 6.dp)
            Spacer(Modifier.height(16.dp))
            BlocoEsqueleto(Modifier.fillMaxWidth().height(6.dp), raio = 999.dp)
        }
    }
}

@Composable
private fun PlayerConteudo(
    anime: Anime,
    episodio: Episodio,
    todosEpisodios: List<Episodio>,
    proximoEpisodio: Episodio?,
    controleFaixas: ControleFaixasPlayer,
    posicaoInicialOverride: Int?,
    aoIrParaProximo: (Episodio) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    legendaManual: LegendaPedida?,
    aoEscolherLegendaManual: (LegendaPedida) -> Unit,
    fonteStream: FonteStream? = null,
    extrasReproducao: ExtrasReproducao? = null,
    legendaDeTeste: List<androidx.media3.common.text.Cue>? = null,
    avisoDeTeste: String? = null,
    motorDeTeste: MotorPlayer? = null,
) {
    val recompositionProbe = LocalPlayerConteudoRecompositionProbe.current
    val beforeAutoSkipFrameForTest = LocalBeforeAutoSkipFrameForTest.current
    SideEffect { recompositionProbe?.invoke() }
    val perfilDoPlayer = LocalPerfilAtual.current
    val contexto = LocalContext.current
    val gerenciadorFoco = LocalFocusManager.current
    val escopo = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var trechosExtras by remember(episodio.id) { mutableStateOf<List<TrechoPular>>(emptyList()) }
    var proximoExtra by remember(episodio.id) { mutableStateOf<Episodio?>(null) }
    var autoplayExtra by remember(episodio.id) { mutableStateOf<Boolean?>(null) }
    var ultimoTrechoFocadoAuto by remember(episodio.id) { mutableStateOf<TrechoPular?>(null) }

    val trechosEfetivos = if (trechosExtras.isNotEmpty()) trechosExtras else episodio.trechosPular
    val proximoEfetivo = remember(todosEpisodios, episodio, proximoEpisodio, proximoExtra) {
        proximoEpisodio ?: resolverProximoEpisodio(todosEpisodios, episodio, proximoExtra)
    }

    val motorReal = remember(episodio.id, fonteStream, motorDeTeste) {
        motorDeTeste ?: if (fonteStream != null) MotorExoPlayerReal(contexto, fonteStream) else null
    }
    // ALTO 2: chaves estáveis (um controlador por episódio; autoplayExtra atualiza a propriedade sem recriar).
    val controladorReal = remember(motorReal, fonteStream) {
        if (fonteStream != null && motorReal != null) {
            ControladorPlayerReal(
                fonteStream = fonteStream,
                motor = motorReal,
                escopo = escopo,
                reproducaoAutomaticaInicial = controleFaixas.reproducaoAutomatica,
                legendaPedida = legendaManual ?: LegendaPedida(PreferenciasApp.localeLegendaSalva(contexto)),
            )
                // O padrão dos Ajustes vale desde a primeira faixa que chegar.
                .apply { selecionarQualidade(PreferenciasApp.lerQualidadePadrao(contexto)) }
        } else {
            null
        }
    }
    LaunchedEffect(controladorReal, autoplayExtra) {
        if (controladorReal != null && autoplayExtra != null) {
            controladorReal.reproducaoAutomatica = autoplayExtra!!
        }
    }
    val controleFaixasEfetivo: ControleFaixasPlayer = controladorReal ?: controleFaixas

    var streamAberto by remember(episodio.id) { mutableStateOf<StreamReproducao?>(null) }
    var erroStream by remember(episodio.id) { mutableStateOf<String?>(null) }
    var tentativaStream by remember(episodio.id) { mutableIntStateOf(0) }
    val focoErroStream = remember { FocusRequester() }

    var temDuracaoReal by remember(episodio.id, motorReal) {
        mutableStateOf(episodio.duracaoSeg > 0 || (motorReal != null && motorReal.duracaoSeg > 0))
    }
    var duracaoReal by remember(episodio.id) { mutableIntStateOf(episodio.duracaoSeg.coerceAtLeast(1)) }
    val duracao = duracaoReal.coerceAtLeast(1)
    val inicioReal = (posicaoInicialOverride ?: episodio.progressoSeg).let { p ->
        if (temDuracaoReal) p.coerceIn(0, duracao) else p.coerceAtLeast(0)
    }
    var posicao by remember { mutableIntStateOf(inicioReal) }
    var pausado by remember { mutableStateOf(false) }
    var controles by remember { mutableStateOf(true) }
    // Topo do bloco de títulos (px na tela): a legenda sobe acima dele enquanto os controles aparecem.
    var topoBlocoPx by remember { mutableFloatStateOf(0f) }
    var cuesLegenda by remember { mutableStateOf(legendaDeTeste.orEmpty()) }
    var interacao by remember { mutableIntStateOf(0) }
    var retomando by remember { mutableStateOf(posicaoInicialOverride == null && episodio.progressoSeg > 0) }
    var barraFocada by remember { mutableStateOf(false) }
    var previewSeekSeg by remember(episodio.id) { mutableStateOf<Int?>(null) }
    var miniaturaSeek by remember { mutableStateOf<ImageBitmap?>(null) }
    var jobMiniaturaSeek by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var raizFocada by remember { mutableStateOf(false) }
    var topoFocado by remember { mutableStateOf(false) }
    var destinoAoMostrarControles by remember { mutableStateOf<FocusRequester?>(null) }
    var jobFocoManual by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var abaAberta by remember { mutableStateOf<AbaPlayer?>(null) }
    var pedidoFocoPainelSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(episodio.id, extrasReproducao) {
        val extras = extrasReproducao ?: return@LaunchedEffect
        launch {
            runCatching {
                extras.trechosParaPular(episodio.id).map { t ->
                    val tipo = when (t.tipo) {
                        TipoTrecho.ABERTURA -> TipoTrechoPular.Abertura
                        TipoTrecho.RECAP -> TipoTrechoPular.Recapitulacao
                        TipoTrecho.CREDITOS -> TipoTrechoPular.Creditos
                        TipoTrecho.PREVIA -> TipoTrechoPular.Previa
                    }
                    TrechoPular(tipo, t.inicio, t.fim)
                }
            }.onSuccess { carregados ->
                if (carregados.isNotEmpty()) {
                    if (topoFocado) {
                        // Extras chegaram atrasados enquanto o usuário já navega nas abas/botões do topo:
                        // marca o trecho atual como já tratado para não roubar o foco da navegação.
                        ultimoTrechoFocadoAuto = carregados.firstOrNull { posicao in it.inicioSeg until it.fimSeg }
                    }
                    trechosExtras = carregados
                }
            }.onFailure { if (it.cancelamentoDeVerdade()) throw it }
        }
        if (proximoEpisodio == null) {
            launch {
                runCatching { extras.proximoEpisodio(episodio.id) }
                    .onSuccess { proximoExtra = it }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
            }
        }
        launch {
            runCatching { extras.autoplayAtivo() }
                .onSuccess { autoplayExtra = it }
                .onFailure { if (it.cancelamentoDeVerdade()) throw it }
        }
    }

    LaunchedEffect(episodio.id, controladorReal, tentativaStream) {
        val ctrl = controladorReal ?: return@LaunchedEffect
        erroStream = null
        streamAberto = ctrl.abrir(episodio.id, inicioReal) { msg ->
            erroStream = msg
        }
    }

    LaunchedEffect(erroStream) {
        if (erroStream != null) {
            tentarFocarRepetindo(tentativas = 6) { focoErroStream.tentarFocar() }
        }
    }

    // ALTO 1 + ALTO 3:
    // - ON_STOP para o motor sincronamente e encerra o stream remoto no escopo do processo.
    // - ON_START reabre o stream na última posição salva ao voltar do segundo plano.
    // - onDispose libera o ExoPlayer sincronamente e encerra o stream no escopo que sobrevive à tela.
    DisposableEffect(controladorReal, lifecycleOwner) {
        if (controladorReal == null) return@DisposableEffect onDispose {}
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controladorReal.pararParaSegundoPlano()
                Lifecycle.Event.ON_START -> {
                    escopo.launch {
                        val reaberto = controladorReal.reabrirAposSegundoPlano()
                        if (reaberto != null) {
                            streamAberto = reaberto
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            controladorReal.encerrarDefinitivoSincrono()
        }
    }

    // v0.9.6: o idioma preferido vai primeiro nos menus. Áudio: o dos Ajustes ou, em "Seguir o perfil",
    // o que o app já resolveu ao abrir o episódio (progresso > Ajuste > perfil > pt-BR).
    var audioResolvidoAoAbrir by remember(episodio.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(streamAberto) {
        if (audioResolvidoAoAbrir == null) audioResolvidoAoAbrir = streamAberto?.let(::audioEmUso)
    }
    val legendaPreferida = remember(PreferenciasApp.versaoLegenda) { PreferenciasApp.localeLegendaSalva(contexto) }
    val audioPreferido = remember(audioResolvidoAoAbrir) {
        PreferenciasApp.localeAudioSalvo(contexto) ?: audioResolvidoAoAbrir
    }
    val opcoesLegendas = remember(anime.legendas, streamAberto, legendaPreferida) {
        opcoesLegendasDe(streamAberto, anime.legendas, legendaPreferida)
    }
    val opcoesAudio = remember(anime.audios, streamAberto, audioPreferido) {
        opcoesAudioDe(streamAberto, anime.audios, audioPreferido)
    }
    // Rótulo exibido -> legenda/versão de áudio real.
    val legendaPorRotulo = remember(streamAberto) {
        streamAberto?.legendas?.associateBy { rotuloLegenda(it) }.orEmpty()
    }
    val versaoAudioPorRotulo = remember(streamAberto) {
        streamAberto?.versoesAudio?.associate { rotuloAudio(it) to it }.orEmpty()
    }
    // Rótulo bonito -> locale que o ExoPlayer entende na seleção de faixa.
    val localePorRotuloLegenda = remember(streamAberto) {
        streamAberto?.legendas?.associate { nomeIdioma(it.idioma) to it.idioma }.orEmpty()
    }
    val localePorRotuloAudio = remember(streamAberto) {
        streamAberto?.audios?.associate { nomeIdioma(it) to it }.orEmpty()
    }
    var legendaSelecionada by remember { mutableStateOf(opcoesLegendas.firstOrNull().orEmpty()) }
    var audioSelecionado by remember { mutableStateOf(opcoesAudio.firstOrNull().orEmpty()) }
    // O stream chega depois: mantém a seleção válida quando a lista muda e marca a versão EM USO.
    LaunchedEffect(opcoesLegendas) {
        if (legendaSelecionada !in opcoesLegendas) {
            legendaSelecionada = opcoesLegendas.firstOrNull().orEmpty()
        }
    }
    // Dublado no idioma da legenda só liga letreiros; sem essa faixa, o menu diz por que está desligada.
    val faltaFaixaDeLetreiros = remember(streamAberto, PreferenciasApp.versaoLegenda) {
        streamAberto?.let { faltaLetreiros(it, PreferenciasApp.localeLegendaSalva(contexto)) } == true
    }
    val semLetreiros = avisarSemLetreiros(legendaSelecionada, legendaManual, faltaFaixaDeLetreiros)
    val mensagemLegendasVazia =
        mensagemLegendasVaziaDe(opcoesLegendas, streamAberto?.legendaEmbutida, semLetreiros)
    // O menu marca a legenda que o controlador ligou neste stream.
    LaunchedEffect(streamAberto) {
        if (streamAberto != null) controladorReal?.let { legendaSelecionada = it.rotuloLegendaEmUso }
    }
    LaunchedEffect(opcoesAudio, streamAberto) {
        val emUso = streamAberto?.let(::versaoEmUso)?.let(::rotuloAudio)
        // Sem versões de áudio (stream.audios são nomes), marca a opção que o stream de fato toca;
        // sem confirmação, não marca nenhuma.
        val stream = streamAberto
        val semVersoes = stream != null && stream.versoesAudio.isEmpty()
        val doStream = if (semVersoes) audioEmUsoPorNome(stream!!, opcoesAudio) else null
        if (emUso != null) {
            audioSelecionado = emUso
        } else if (semVersoes) {
            audioSelecionado = doStream.orEmpty()
        } else if (audioSelecionado !in opcoesAudio) {
            audioSelecionado = opcoesAudio.firstOrNull().orEmpty()
        }
    }
    // Áudio manual da série: no episódio novo, troca para ele se existir; senão fica o padrão e avisa.
    var avisoAudio by remember(episodio.id) { mutableStateOf(avisoDeTeste) }
    var audioManualTratado by remember(episodio.id) { mutableStateOf(false) }
    LaunchedEffect(streamAberto) {
        val stream = streamAberto ?: return@LaunchedEffect
        val manual = AudioManualPorSerie.ler(perfilDoPlayer.id, anime.id) ?: return@LaunchedEffect
        if (audioManualTratado || stream.versoesAudio.isEmpty()) return@LaunchedEffect
        audioManualTratado = true
        if (mesmoIdioma(audioEmUso(stream).orEmpty(), manual)) return@LaunchedEffect
        val alvo = versaoDoAudioManual(stream, manual)
        if (alvo == null) {
            avisoAudio = "Sem áudio em ${nomeIdioma(manual)} neste episódio. Usando o padrão."
        } else {
            controladorReal?.trocarVersaoAudio(alvo.episodioId)?.let { streamAberto = it }
        }
    }
    // Efeito próprio: o stream pode ser reaberto durante o aviso sem prendê-lo na tela.
    LaunchedEffect(avisoAudio) {
        if (avisoAudio != null) {
            delay(3500L)
            avisoAudio = null
        }
    }
    var puloAvancarSeg by remember { mutableIntStateOf(PreferenciasPlayer.lerAvancarSeg(contexto)) }
    var puloRetrocederSeg by remember { mutableIntStateOf(PreferenciasPlayer.lerRetrocederSeg(contexto)) }

    var seekInicialConfirmado by remember(episodio.id, motorReal) { mutableStateOf(inicioReal == 0) }
    var tentativasAposPrimeiroQuadro by remember(episodio.id, motorReal) { mutableIntStateOf(0) }

    var puloAutoCanceladoTrecho by remember(episodio.id) { mutableStateOf<Pair<TipoTrechoPular, Int>?>(null) }
    var geracaoSeekManual by remember(episodio.id) { mutableIntStateOf(0) }
    var ultimoSeekManualAlvo by remember(episodio.id) { mutableStateOf<Pair<Int, Long>?>(null) }
    val retomadaPertoDoFim = temDuracaoReal && inicioReal > 0 && (duracao - inicioReal) <= 15
    var proximoAutoCancelado by remember(episodio.id) { mutableStateOf(false) }

    fun alterarPosicao(novaPosicaoSeg: Int, manual: Boolean = false) {
        val segura = novaPosicaoSeg.coerceIn(0, duracao)
        seekInicialConfirmado = true
        if (manual) {
            if (retomadaPertoDoFim) {
                proximoAutoCancelado = true
            }
            ultimoSeekManualAlvo = segura to android.os.SystemClock.uptimeMillis()
            geracaoSeekManual++
        }
        posicao = segura
        controladorReal?.buscarPara(segura)
    }

    LaunchedEffect(ultimoSeekManualAlvo) {
        val seek = ultimoSeekManualAlvo ?: return@LaunchedEffect
        delay(1_200L)
        if (ultimoSeekManualAlvo == seek) ultimoSeekManualAlvo = null
    }
    LaunchedEffect(previewSeekSeg) {
        if (previewSeekSeg != null) {
            delay(1200L)
            previewSeekSeg = null
        }
    }

    /** Trickplay: mostra a miniatura (quando existe) e o tempo da posição do seek na barra. */
    fun mostrarPreview(seg: Int) {
        previewSeekSeg = seg
        miniaturaSeek = null
        jobMiniaturaSeek?.cancel()
        val fonte = fonteStream ?: return
        jobMiniaturaSeek = escopo.launch {
            val bytes = runCatching { fonte.miniaturaEm(seg * 1000L) }.getOrNull()
            if (previewSeekSeg == seg && bytes != null) {
                miniaturaSeek = runCatching {
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
                }.getOrNull()
            }
        }
    }

    fun alternarPausa() {
        val novoPausado = !pausado
        pausado = novoPausado
        if (novoPausado) controladorReal?.pausar() else controladorReal?.retomar()
    }

    DisposableEffect(motorReal) {
        val motor = motorReal as? MotorExoPlayerReal ?: return@DisposableEffect onDispose {}
        motor.aoMudarPlayWhenReady = { playWhenReady ->
            val novoPausado = !playWhenReady
            if (novoPausado != pausado) {
                sincronizarPausaComPlayWhenReady(playWhenReady) { pausado = it }
                controles = true
                interacao++
            }
        }
        onDispose { motor.aoMudarPlayWhenReady = null }
    }

    DisposableEffect(motorReal, controladorReal, episodio.id, proximoEfetivo?.id) {
        val motor = motorReal as? MotorExoPlayerReal ?: return@DisposableEffect onDispose {}
        val encaminhado = PlayerSessaoEncaminhado(
            motor.exoPlayer,
            aoMudarPlay = { tocando ->
                pausado = !tocando
                if (tocando) controladorReal?.retomar() else controladorReal?.pausar()
                controles = true
                interacao++
            },
            aoBuscar = { millis ->
                alterarPosicao((millis / 1000L).toInt(), manual = true)
                controles = true
                interacao++
            },
            temProximo = proximoEfetivo != null,
            aoProximo = { proximoEfetivo?.let(aoIrParaProximo) },
        )
        val cicloSessao = CicloSessaoMediaPlayer {
            val sessao = MediaSession.Builder(contexto, encaminhado).build()
            SessaoMediaLiberavel(sessao::release)
        }
        val observador = LifecycleEventObserver { _, evento ->
            cicloSessao.aoMudarLifecycle(evento)
        }
        lifecycleOwner.lifecycle.addObserver(observador)
        ativarSessaoSeEmPrimeiroPlano(lifecycleOwner.lifecycle.currentState, cicloSessao)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observador)
            cicloSessao.sairDePrimeiroPlano()
        }
    }

    val perfilAtual = LocalPerfilAtual.current
    // Ajustes 6: estilo salvo por perfil; o ajuste do player é temporário (não grava).
    var estiloLegendaSalvo by remember(perfilAtual.id) {
        mutableStateOf(PreferenciasApp.lerEstiloLegenda(contexto, perfilAtual.id))
    }
    DisposableEffect(perfilAtual.id) {
        val parar = PreferenciasApp.observar(contexto) {
            estiloLegendaSalvo = PreferenciasApp.lerEstiloLegenda(contexto, perfilAtual.id)
        }
        onDispose { parar() }
    }
    var estiloLegendaTemp by remember(episodio.id) { mutableStateOf<EstiloLegendaConfig?>(null) }
    val estiloLegendaEfetivo = estiloLegendaTemp ?: estiloLegendaSalvo
    val configTela = androidx.compose.ui.platform.LocalConfiguration.current
    val alturaTelaDp = configTela.screenHeightDp.toFloat()
    val metricasTela = LocalContext.current.resources.displayMetrics
    // A fala que quebra sozinha pela largura também conta linhas (o texto da legenda usa a largura inteira da tela, menos uma margem).
    val larguraTextoPx = (configTela.screenWidthDp * metricasTela.density * LARGURA_UTIL_LEGENDA).toInt()
    val linhasDaLegenda: (CharSequence) -> Int = { t -> linhasDoTexto(t, estiloLegendaEfetivo.tamanho.tamanhoSp, larguraTextoPx, metricasTela) }

    val focoBarra = remember { FocusRequester() }
    val focosAbas = remember { AbaPlayer.entries.associateWith { FocusRequester() } }
    val focoPular90 = remember { FocusRequester() }
    val focoProximoBtn = remember { FocusRequester() }
    val focoPularTrecho = remember { FocusRequester() }
    val focoCardProximo = remember { FocusRequester() }
    val focosPainelPorAba = remember { AbaPlayer.entries.associateWith { FocusRequester() } }
    fun focoPainel(aba: AbaPlayer): FocusRequester = focosPainelPorAba.getValue(aba)
    val focoRaiz = remember { FocusRequester() }

    val reduzirMovimento = LocalReduzirMovimento.current
    val reproduzirProximoAuto = remember(contexto, controleFaixasEfetivo.reproducaoAutomatica) {
        controleFaixasEfetivo.reproducaoAutomatica && PreferenciasApp.lerReproduzirProximoAuto(contexto)
    }
    val pularAberturaAuto = remember(contexto) {
        PreferenciasApp.lerPularAberturaAuto(contexto)
    }

    // R21 A2: Entrada leve do player (fade 200 ms + escala 0.98 -> 1.0, sem atrasar foco).
    val entradaPlayer = remember(episodio.id) { Animatable(if (reduzirMovimento) 1f else 0f) }
    LaunchedEffect(episodio.id, reduzirMovimento) {
        if (reduzirMovimento) {
            entradaPlayer.snapTo(1f)
        } else {
            entradaPlayer.snapTo(0f)
            entradaPlayer.animateTo(1f, tweenMov(200, reduzirMovimento))
        }
    }

    // R20 C4: trecho ativo de pular (abertura, recapitulação, créditos, prévia).
    val trechoAtivo: TrechoPular? = remember(trechosEfetivos, posicao) {
        trechosEfetivos.firstOrNull { posicao in it.inicioSeg until it.fimSeg }
    }
    val trechoAtivoAtual by rememberUpdatedState(trechoAtivo)
    val trechoAtivoId = trechoAtivo?.let { it.tipo to it.inicioSeg }
    val ehTrechoAuto = trechoAtivo != null &&
        (trechoAtivo.tipo == TipoTrechoPular.Abertura || trechoAtivo.tipo == TipoTrechoPular.Creditos)
    val puloAutoAtivo = pularAberturaAuto && ehTrechoAuto && puloAutoCanceladoTrecho != trechoAtivoId

    val videoApareceu = motorReal?.primeiroQuadroRenderizado ?: true

    // R20 C2: cartão de próximo episódio aparece nos créditos finais ou nos últimos 15 s.
    val inicioCreditos = remember(trechosEfetivos, duracao) {
        trechosEfetivos.firstOrNull { it.tipo == TipoTrechoPular.Creditos }?.inicioSeg
            ?: (duracao - 15).coerceAtLeast(0)
    }
    // O Próximo conta desde que o momento chega, mesmo com menu aberto (aí só fica escondido).
    val cardProximoAtivo = temDuracaoReal && videoApareceu && proximoEfetivo != null && posicao >= inicioCreditos && !proximoAutoCancelado
    val mostrarCardProximo = cardProximoAtivo && abaAberta == null
    val mostrarBotaoPularTrecho = videoApareceu && trechoAtivo != null && abaAberta == null
    var pularTrechoFocado by remember { mutableStateOf(false) }
    var proximoFocado by remember { mutableStateOf(false) }

    // Pular (5 s), Próximo (12 s) e o prazo de 4 s após pular créditos só correm com o
    // player limpo (controles ocultos e nenhum menu); com interface aberta congelam e continuam depois.
    // Esgotado, o botão só reaparece enquanto a interface está aberta, sem nova contagem.
    var contagemPular by remember { mutableStateOf(ContagemBotao(5_000L)) }
    var contagemProximo by remember { mutableStateOf(ContagemBotao(12_000L)) }
    val segundosRestantesProximo = (duracao - posicao).coerceAtLeast(0)
    var prazoPosPular by remember { mutableStateOf<ContagemBotao?>(null) }
    var cliquesPular by remember { mutableIntStateOf(0) }
    val interfaceAberta = controles || abaAberta != null
    // Player limpo = controles ocultos, nenhum menu, não pausado e primeiro quadro já exibido.
    fun playerLimpo() = !controles && abaAberta == null && !pausado && videoApareceu
    // O botão manual acompanha todo o trecho; a contagem só governa o pulo automático.
    val pularVisivel = trechoAtivo != null
    val proximoVisivel = !proximoAutoCancelado && contagemProximo.visivel(interfaceAberta) &&
        prazoPosPular?.visivel(interfaceAberta) != false
    // Progresso dentro da pílula apenas enquanto o pulo automático está contando.
    val pularMostraProgresso = puloAutoAtivo && !contagemPular.esgotada
    // O progresso é lido só na fase de desenho do botão (lambda), sem recompor o player a cada 32 ms.
    val pularProgresso: () -> Float = { contagemPular.progresso }
    var ultimoTrechoDoBotao by remember { mutableStateOf<TrechoPular?>(null) }
    var trechoAtivoAnterior by remember(episodio.id) { mutableStateOf<TrechoPular?>(null) }
    var trechosEfetivosAnteriores by remember(episodio.id) { mutableStateOf(trechosEfetivos) }
    var botaoPularEstavaVisivel by remember(episodio.id) { mutableStateOf(false) }

    fun logPlayerPulo(evento: String, motivo: String) {
        Log.i("KrunchyTV", "PlayerPulo evento=$evento motivo=$motivo")
    }

    LaunchedEffect(trechoAtivo?.tipo, trechoAtivo?.inicioSeg, geracaoSeekManual, puloAutoAtivo) {
        val geracao = geracaoSeekManual
        while (geracao == geracaoSeekManual && ultimoSeekManualAlvo != null) delay(32L)
        if (geracao != geracaoSeekManual) return@LaunchedEffect
        if (!puloAutoAtivo) return@LaunchedEffect
        val nova = ContagemBotao(5_000L)
        contagemPular = nova
        val trecho = trechoAtivo ?: return@LaunchedEffect
        while (!nova.esgotada) {
            delay(32L)
            nova.avancar(32L, playerLimpo() && ultimoSeekManualAlvo == null)
        }
        val ehAuto = trecho.tipo == TipoTrechoPular.Abertura || trecho.tipo == TipoTrechoPular.Creditos
        withFrameNanos {
            val idAntesDoPulo = trechoAtivoAtual?.let { it.tipo to it.inicioSeg }
            beforeAutoSkipFrameForTest?.invoke { puloAutoCanceladoTrecho = idAntesDoPulo }
        }
        val trechoAtual = trechoAtivoAtual
        val idAtual = trechoAtual?.let { it.tipo to it.inicioSeg }
        if (trechoAtual != null && pularAberturaAuto && ehAuto && puloAutoCanceladoTrecho != idAtual &&
            idAtual == (trecho.tipo to trecho.inicioSeg)) {
            logPlayerPulo("auto-executado", "contagem-esgotada")
            alterarPosicao(trechoAtual.fimSeg)
        }
    }
    LaunchedEffect(cardProximoAtivo, proximoEfetivo?.id) {
        val nova = ContagemBotao(12_000L)
        contagemProximo = nova
        prazoPosPular = null
        if (!cardProximoAtivo) return@LaunchedEffect
        while (!nova.esgotada) {
            delay(32L)
            nova.avancar(32L, playerLimpo())
        }
    }
    LaunchedEffect(cliquesPular) {
        if (cliquesPular > 0) {
            val prazo = ContagemBotao(4_000L)
            prazoPosPular = prazo
            while (!prazo.esgotada) {
                delay(32L)
                prazo.avancar(32L, playerLimpo())
            }
        }
    }
    LaunchedEffect(trechosEfetivos, trechoAtivo?.tipo, trechoAtivo?.inicioSeg) {
        val anterior = trechoAtivoAnterior
        val identidadeAnterior = anterior?.let { it.tipo to it.inicioSeg }
        val identidadeAtual = trechoAtivo?.let { it.tipo to it.inicioSeg }
        val cancelamentoAnterior = puloAutoCanceladoTrecho
        val listaCorrigida = trechosEfetivos != trechosEfetivosAnteriores
        val mesmaAberturaCorrigida = listaCorrigida && anterior != null && trechoAtivo != null &&
            cancelamentoAnterior == identidadeAnterior && anterior.tipo == trechoAtivo.tipo &&
            posicao in anterior.inicioSeg until anterior.fimSeg &&
            posicao in trechoAtivo.inicioSeg until trechoAtivo.fimSeg
        if (cancelamentoAnterior != null && cancelamentoAnterior != identidadeAtual) {
            if (mesmaAberturaCorrigida) {
                puloAutoCanceladoTrecho = identidadeAtual
            } else {
                puloAutoCanceladoTrecho = null
                logPlayerPulo(
                    "cancelamento-zerado",
                    if (trechoAtivo == null) "fora-do-trecho" else "trecho-ativo-mudou",
                )
            }
        }
        if (trechoAtivo != null) {
            ultimoTrechoDoBotao = trechoAtivo
        }
        trechoAtivoAnterior = trechoAtivo
        trechosEfetivosAnteriores = trechosEfetivos
    }
    LaunchedEffect(mostrarBotaoPularTrecho) {
        if (botaoPularEstavaVisivel && !mostrarBotaoPularTrecho) {
            val motivo = when {
                !videoApareceu -> "video-ainda-nao-apareceu"
                abaAberta != null -> "aba-aberta"
                trechoAtivo == null -> "fora-do-trecho"
                else -> "condicao-de-renderizacao"
            }
            logPlayerPulo("botao-some", motivo)
        }
        botaoPularEstavaVisivel = mostrarBotaoPularTrecho
    }

    fun nomeAlvo(alvo: FocusRequester): String = when (alvo) {
        focoBarra -> "barra"
        focoRaiz -> "raiz"
        focoPularTrecho -> "pular"
        focoProximoBtn -> "proximo"
        focoCardProximo -> "cardProximo"
        focoPular90 -> "pular90"
        in focosPainelPorAba.values -> "painel"
        focosAbas[AbaPlayer.Info] -> "info"
        focosAbas[AbaPlayer.Legendas] -> "legendas"
        focosAbas[AbaPlayer.Audio] -> "audio"
        focosAbas[AbaPlayer.Qualidade] -> "qualidade"
        focosAbas[AbaPlayer.Configuracoes] -> "config"
        else -> "outro"
    }

    fun logFoco(evento: String) {
        runCatching {
            Log.i(
                "KrunchyTVFoco",
                "$evento | topoFocado=$topoFocado barraFocada=$barraFocada controles=$controles",
            )
        }
    }

    fun focarComRetry(alvo: FocusRequester, continuar: () -> Boolean = { true }) {
        val nome = nomeAlvo(alvo)
        jobFocoManual?.cancel()
        if (alvo.tentarFocar()) {
            logFoco("focarComRetry alvo=$nome ok=true tentativa=0")
        } else {
            jobFocoManual = escopo.launch {
                var tentativa = 0
                var ok = false
                tentarFocarRepetindo(tentativas = 20, continuar = continuar) {
                    tentativa++
                    val conseguiu = alvo.tentarFocar()
                    if (conseguiu) ok = true
                    conseguiu
                }
                logFoco("focarComRetry alvo=$nome ok=$ok tentativa=$tentativa")
            }
        }
    }

    fun focoAcimaDaBarra(): FocusRequester = when {
        mostrarCardProximo -> focoCardProximo
        trechoAtivo != null && abaAberta == null -> focoPularTrecho
        else -> focosAbas.getValue(abaAberta ?: AbaPlayer.Info)
    }

    // O foco acompanha a pílula quando ela surge ou quando os controles fecham.
    LaunchedEffect(mostrarBotaoPularTrecho, pularVisivel, trechoAtivo, mostrarCardProximo, controles) {
        if (!mostrarBotaoPularTrecho || !pularVisivel) {
            val estavaNoBotao = pularTrechoFocado
            pularTrechoFocado = false
            if (trechoAtivo == null || !pularVisivel) {
                ultimoTrechoFocadoAuto = null
            }
            if (estavaNoBotao && !topoFocado) {
                if (controles && abaAberta == null) {
                    focarComRetry(focoBarra, continuar = { controles && abaAberta == null && !topoFocado })
                } else if (!controles) {
                    focarComRetry(focoRaiz, continuar = { !controles && !raizFocada })
                }
            }
            return@LaunchedEffect
        }
        val trecho = trechoAtivo ?: return@LaunchedEffect
        // Controles abertos: nada puxa o foco sozinho (o seek passando pela abertura não leva ao Pular).
        if (controles) return@LaunchedEffect
        // Em créditos COM próximo, o foco automático é do Próximo;
        // o Pular só pega o foco em abertura/recap ou quando não há próximo.
        val focoNoPular = trecho.tipo == TipoTrechoPular.Abertura ||
            trecho.tipo == TipoTrechoPular.Recapitulacao ||
            !mostrarCardProximo
        if (focoNoPular && (trecho != ultimoTrechoFocadoAuto || !pularTrechoFocado) && !(pausado && barraFocada)) {
            ultimoTrechoFocadoAuto = trecho
            focarComRetry(
                focoPularTrecho,
                continuar = { mostrarBotaoPularTrecho && trechoAtivo == trecho },
            )
        }
    }

    // O Próximo recebe o foco automático quando aparece (uma vez por episódio).
    var ultimoProximoFocadoAuto by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(mostrarCardProximo, proximoVisivel, proximoEfetivo?.id, controles) {
        val alvo = proximoEfetivo?.id
        // Controles abertos: nada puxa o foco sozinho.
        if (controles) return@LaunchedEffect
        if (mostrarCardProximo && proximoVisivel && alvo != null && alvo != ultimoProximoFocadoAuto) {
            ultimoProximoFocadoAuto = alvo
            focarComRetry(focoCardProximo, continuar = { proximoVisivel && abaAberta == null })
        }
    }

    // E5l: foco automático ao mostrar controles (abertura do player ou tecla com controles ocultos).
    // Nunca sobrescreve destinoAoMostrarControles (ex.: Up com controles ocultos -> Info).
    LaunchedEffect(controles) {
        if (controles && abaAberta == null) {
            val destinoExplicito = destinoAoMostrarControles
            if (destinoExplicito != null) {
                destinoAoMostrarControles = null
                focarComRetry(destinoExplicito, continuar = { controles && abaAberta == null })
            } else if (!topoFocado && !pularTrechoFocado && !barraFocada) {
                focarComRetry(
                    focoBarra,
                    continuar = { controles && abaAberta == null && !barraFocada && !topoFocado && !pularTrechoFocado },
                )
            }
        } else if (!controles) {
            destinoAoMostrarControles = null
        }
    }

    // Se nenhum botão flutuante visível ficou com o foco, devolve o foco à raiz.
    val pularReal = mostrarBotaoPularTrecho
    val proximoReal = mostrarCardProximo && proximoVisivel
    fun logPlayerTecla(tecla: Key, foco: String, acao: String) {
        Log.i(
            "KrunchyTV",
            "PlayerTecla tecla=$tecla foco=$foco controles=$controles " +
                "pularVisivel=$pularVisivel pularReal=$pularReal puloAuto=$puloAutoAtivo acao=$acao",
        )
    }
    LaunchedEffect(controles, raizFocada, pularReal, proximoReal, pularTrechoFocado, proximoFocado) {
        fun botaoFocado() = (pularReal && pularTrechoFocado) || (proximoReal && proximoFocado)
        if (!controles && !raizFocada && !botaoFocado()) {
            topoFocado = false
            tentarFocarRepetindo(tentativas = 10, continuar = { !controles && !raizFocada && !botaoFocado() }) {
                focoRaiz.tentarFocar()
                raizFocada
            }
        }
    }

    // R23-3: ao abrir um painel com opções via OK, foca a 1ª opção assim que o painel entrar em cena
    // (Legendas, Áudio e Qualidade focam a opção atual dentro de ListaOpcoesFocaveisPlayer).
    LaunchedEffect(pedidoFocoPainelSeq) {
        val aberta = abaAberta
        if (pedidoFocoPainelSeq > 0 && aberta == AbaPlayer.Configuracoes) {
            tentarFocarRepetindo(tentativas = 6, continuar = { abaAberta == aberta }) {
                focoPainel(aberta).tentarFocar()
            }
        }
    }

    // Posição real vinda do ExoPlayer quando fonteStream != null; relógio simulado só quando fonteStream == null.
    LaunchedEffect(pausado, motorReal) {
        if (motorReal != null) {
            while (true) {
                delay(500L)
                if (!motorReal.primeiroQuadroRenderizado) continue
                val posReal = motorReal.posicaoAtualSeg
                val durExo = motorReal.duracaoSeg
                if (durExo > 0) {
                    temDuracaoReal = true
                    if (durExo != duracaoReal) duracaoReal = durExo
                }
                if (!seekInicialConfirmado) {
                    tentativasAposPrimeiroQuadro++
                    val pertoDaRetomada = kotlin.math.abs(posReal - inicioReal) <= 15
                    // Preserva inicioReal até o seek chegar perto da retomada ou esgotar o prazo curto (~2 s).
                    if (!pertoDaRetomada && tentativasAposPrimeiroQuadro < 4) continue
                    seekInicialConfirmado = true
                }
                val pendente = ultimoSeekManualAlvo
                if (pendente != null) {
                    val (alvoSeek, instanteSeek) = pendente
                    val agora = android.os.SystemClock.uptimeMillis()
                    val chegouPerto = kotlin.math.abs(posReal - alvoSeek) <= 2
                    if (!chegouPerto && (agora - instanteSeek) < 1200L) {
                        continue
                    }
                    ultimoSeekManualAlvo = null
                }
                if (posReal != posicao) posicao = posReal
            }
        } else {
            while (!pausado && posicao < duracao) {
                delay(1000L)
                posicao = (posicao + 1).coerceAtMost(duracao)
            }
        }
    }

    // R20 C2: Ao acabar o episódio, segue automaticamente para o próximo se reproducaoAutomatica estiver ativa.
    // T1 (B3): Ao retomar nos últimos 15 s, espera a contagem inteira de Próximo (12 s) antes de trocar.
    LaunchedEffect(
        videoApareceu,
        temDuracaoReal,
        posicao,
        duracao,
        proximoEfetivo,
        reproduzirProximoAuto,
        retomadaPertoDoFim,
        contagemProximo.esgotada,
        proximoAutoCancelado,
    ) {
        if (!videoApareceu || !temDuracaoReal || proximoAutoCancelado) return@LaunchedEffect
        if (motorReal != null && motorReal.duracaoSeg <= 0) return@LaunchedEffect
        val proximo = proximoEfetivo ?: return@LaunchedEffect
        if (!reproduzirProximoAuto) return@LaunchedEffect
        val podeAvancar = if (retomadaPertoDoFim) {
            contagemProximo.esgotada
        } else {
            posicao >= duracao
        }
        if (podeAvancar) {
            aoIrParaProximo(proximo)
        }
    }

    LaunchedEffect(retomando) {
        if (retomando) {
            delay(2000)
            retomando = false
        }
    }

    // R11-3: controles somem após 5 s sem tecla (quando tocando e sem aba aberta).
    LaunchedEffect(controles, interacao, pausado, abaAberta) {
        if (controles && !pausado && abaAberta == null) {
            delay(5_000L)
            controles = false
        }
    }

    // R18-6: Voltar com aba aberta fecha a aba e foca a pílula dela; com controles visíveis esconde tudo;
    // com tudo escondido deixa o BackHandler do App sair do player.
    BackHandler(enabled = abaAberta != null) {
        val aba = abaAberta ?: return@BackHandler
        abaAberta = null
        topoFocado = true
        focarComRetry(focosAbas.getValue(aba), continuar = { controles })
    }

    BackHandler(enabled = abaAberta == null && controles) {
        if (retomadaPertoDoFim && cardProximoAtivo && !proximoAutoCancelado) {
            proximoAutoCancelado = true
        }
        controles = false
        retomando = false
        topoFocado = false
        focarComRetry(focoRaiz, continuar = { !controles })
    }

    BackHandler(enabled = abaAberta == null && !controles && retomadaPertoDoFim && cardProximoAtivo && proximoVisivel && !proximoAutoCancelado) {
        proximoAutoCancelado = true
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("player:raiz")
            .graphicsLayer {
                val p = entradaPlayer.value
                alpha = p
                val s = 0.98f + 0.02f * p
                scaleX = s
                scaleY = s
            }
            .focusRequester(focoRaiz)
            .onFocusChanged {
                raizFocada = it.isFocused
                logFoco("foco=raiz ativo=${it.isFocused}")
            }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (dev.krunchytv.tv.comandoTeclaMidia(evento.nativeKeyEvent.keyCode)) {
                        dev.krunchytv.tv.ComandoTeclaMidia.PLAY_PAUSE -> {
                            alternarPausa(); controles = true; interacao++; return@onPreviewKeyEvent true
                        }
                        dev.krunchytv.tv.ComandoTeclaMidia.PLAY -> {
                            pausado = false; controladorReal?.retomar(); controles = true; interacao++; return@onPreviewKeyEvent true
                        }
                        dev.krunchytv.tv.ComandoTeclaMidia.PAUSE -> {
                            pausado = true; controladorReal?.pausar(); controles = true; interacao++; return@onPreviewKeyEvent true
                        }
                        dev.krunchytv.tv.ComandoTeclaMidia.AVANCAR -> {
                            alterarPosicao(posicao + puloAvancarSeg, manual = true); controles = true; interacao++; return@onPreviewKeyEvent true
                        }
                        dev.krunchytv.tv.ComandoTeclaMidia.VOLTAR -> {
                            alterarPosicao(posicao - puloRetrocederSeg, manual = true); controles = true; interacao++; return@onPreviewKeyEvent true
                        }
                        dev.krunchytv.tv.ComandoTeclaMidia.PROXIMO -> {
                            val proximo = proximoEfetivo ?: return@onPreviewKeyEvent false
                            aoIrParaProximo(proximo); return@onPreviewKeyEvent true
                        }
                        null -> Unit
                    }
                    val ehOk = evento.key == Key.DirectionCenter || evento.key == Key.Enter
                    val focoAtual = when {
                        pularTrechoFocado -> "botao"
                        barraFocada -> "barra"
                        proximoFocado -> "botao"
                        raizFocada -> "raiz"
                        else -> "outro"
                    }
                    val acaoLog = when {
                        ehOk && !controles && pularReal && !proximoFocado ->
                            if (puloAutoAtivo && !contagemPular.esgotada) "cancelar-pulo" else "pular-manual"
                        ehOk && !controles && trechoAtivo != null -> "abrir-controles"
                        ehOk && barraFocada -> "pausar"
                        evento.key == Key.DirectionUp && barraFocada && mostrarBotaoPularTrecho && pularVisivel -> "foco-botao"
                        evento.key == Key.DirectionUp && barraFocada -> "foco-abas"
                        evento.key == Key.DirectionUp && pularTrechoFocado -> if (controles) "foco-abas" else "abrir-controles"
                        evento.key == Key.DirectionDown && pularTrechoFocado -> if (controles) "foco-barra" else "abrir-controles"
                        evento.key == Key.DirectionLeft || evento.key == Key.DirectionRight -> "seta"
                        else -> "delegar"
                    }
                    if (!(controles && barraFocada && evento.key == Key.DirectionUp)) {
                        logPlayerTecla(evento.key, focoAtual, acaoLog)
                    }
                    if (!controles && pularReal && ehOk && evento.nativeKeyEvent.repeatCount == 0 &&
                        !proximoFocado
                    ) {
                        val trechoParaPular = checkNotNull(trechoAtivo)
                        interacao++
                        if (puloAutoAtivo && !contagemPular.esgotada) {
                            logPlayerPulo("cancelado", "ok-durante-contagem")
                            puloAutoCanceladoTrecho = trechoParaPular.tipo to trechoParaPular.inicioSeg
                            focoPularTrecho.tentarFocar()
                        } else {
                            cliquesPular++
                            alterarPosicao(trechoParaPular.fimSeg)
                        }
                        return@onPreviewKeyEvent true
                    }
                    nomeTeclaDpadOuOk(evento.key)?.let { logFoco("tecla=$it") }
                    interacao++
                    if (!controles && raizFocada && !pularTrechoFocado && !proximoFocado) {
                        when (evento.key) {
                            Key.DirectionUp -> {
                                // O primeiro Up foca a BARRA de progresso, não a aba Info.
                                destinoAoMostrarControles = focoBarra
                                topoFocado = false
                                controles = true
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                destinoAoMostrarControles = focoBarra
                                topoFocado = false
                                controles = true
                                true
                            }
                            Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
                                destinoAoMostrarControles = focoBarra
                                topoFocado = false
                                controles = true
                                true
                            }
                            else -> false
                        }
                    } else if (controles && raizFocada) {
                        when (evento.key) {
                            Key.DirectionUp -> {
                                topoFocado = true
                                focarComRetry(focosAbas.getValue(AbaPlayer.Info), continuar = { controles })
                                true
                            }
                            Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> {
                                focarComRetry(focoBarra, continuar = { controles })
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            .focusable(),
    ) {
        if (motorReal is MotorExoPlayerReal) {
            // As falas vão para a camada de legenda própria (acima do degradê); no Personalizado, ASS traz a
            // própria linha em cada fala e ela é trocada pela escolhida.
            DisposableEffect(motorReal, estiloLegendaEfetivo, alturaTelaDp, larguraTextoPx) {
                val player = motorReal.exoPlayer
                val ouvinte = object : androidx.media3.common.Player.Listener {
                    override fun onCues(cueGroup: CueGroup) {
                        cuesLegenda = reposicionarCues(cueGroup.cues, estiloLegendaEfetivo, alturaTelaDp, linhasDaLegenda)
                    }
                }
                player.addListener(ouvinte)
                cuesLegenda = reposicionarCues(player.currentCues.cues, estiloLegendaEfetivo, alturaTelaDp, linhasDaLegenda)
                onDispose { player.removeListener(ouvinte) }
            }
            AndroidView(
                factory = { ctx -> criarPlayerViewSeguro(ctx, motorReal.exoPlayer) },
                // A legenda do PlayerView fica escondida: a camada própria (CamadaLegenda) a desenha acima do degradê.
                update = { view -> view.subtitleView?.visibility = View.GONE },
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = false }
                    .testTag("player:videoReal"),
            )
        } else {
            AsyncImage(
                model = episodio.miniatura,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (erroStream != null) {
            Box(Modifier.fillMaxSize().background(Cores.fundo.copy(alpha = 0.92f))) {
                val aoTentar = { tentativaStream++; Unit }
                if (erroStream == MENSAGEM_LIMITE_TELAS) {
                    ErroTelaComFoco(erroStream!!, focoErroStream, aoTentar, detalhe = DETALHE_LIMITE_TELAS)
                } else {
                    ErroTelaComFoco(erroStream!!, focoErroStream, aoTentar)
                }
            }
            return@Box
        }

        if (retomando && controles) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .testTag("player:retomando")
                    .clip(RoundedCornerShape(Formas.painel))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Texto("Retomando em ${formatarTempo(posicao)}", Textos.tituloFileira, numerosFixos = true)
            }
        }

        // Degradê inferior (camada própria, mesmo fade dos controles): o mínimo que dá 4,5:1 aos títulos e tempos sem caixa.
        // Fica ABAIXO da legenda, que é desenhada logo depois dele, e acima do vídeo.
        AnimatedVisibility(
            visible = controles,
            enter = fadeIn(tweenMov(250)),
            exit = fadeOut(tweenMov(250)),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(ALTURA_DEGRADE_PLAYER),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("player:degrade")
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            PONTO_DEGRADE_PLAYER to Color.Black.copy(alpha = OPACIDADE_MEIO_DEGRADE_PLAYER),
                            1f to Color.Black.copy(alpha = OPACIDADE_BASE_DEGRADE_PLAYER),
                        ),
                    ),
            )
        }

        // Legenda: acima do degradê e abaixo dos controles; sobe para não encostar nos títulos enquanto eles aparecem.
        CamadaLegenda(
            cues = if (motorReal == null) reposicionarCues(cuesLegenda, estiloLegendaEfetivo, alturaTelaDp, linhasDaLegenda) else cuesLegenda,
            estilo = estiloLegendaEfetivo,
            controles = controles,
            topoBlocoPx = topoBlocoPx,
            modifier = Modifier.testTag("player:legenda"),
        )

        // Controles do player no estilo Apple TV (fade 250 ms).
        AnimatedVisibility(
            visible = controles,
            enter = fadeIn(tweenMov(250)),
            exit = fadeOut(tweenMov(250)),
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { canFocus = controles },
        ) {
            Box(Modifier.fillMaxSize().testTag("player:controles")) {
                // Topo: abas à esquerda + "Pular 1:30 min" (C3) e "Próximo episódio" (C2) no canto superior direito.
                Column(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = if (abaAberta != null) 0.72f else 0.35f),
                                1f to Color.Transparent,
                            ),
                        )
                        .padding(start = 40.dp, end = 40.dp, top = 24.dp, bottom = 28.dp),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .onFocusChanged {
                                topoFocado = it.hasFocus
                                logFoco("foco=topo ativo=${it.hasFocus}")
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AbaPlayer.entries.forEachIndexed { idx, aba ->
                            val estaAberta = abaAberta == aba
                            val temListaOpcoes = aba != AbaPlayer.Info
                            AbaPlayerPilula(
                                rotulo = aba.rotulo,
                                somenteIconeEngrenagem = aba == AbaPlayer.Configuracoes,
                                ativa = estaAberta,
                                foco = focosAbas.getValue(aba),
                                tag = "player:aba:${aba.name}",
                                aoFocar = {
                                    interacao++
                                    logFoco("foco=${nomeAlvo(focosAbas.getValue(aba))} ativo=true")
                                    // R23-3: painel de info/ajustes só abre com OK (não ao focar).
                                    if (abaAberta != null && abaAberta != aba) {
                                        abaAberta = null
                                    }
                                },
                                esquerda = if (idx > 0) focosAbas.getValue(AbaPlayer.entries[idx - 1]) else null,
                                direita = if (idx < AbaPlayer.entries.lastIndex) {
                                    focosAbas.getValue(AbaPlayer.entries[idx + 1])
                                } else {
                                    focoPular90
                                },
                                baixo = when {
                                    estaAberta && temListaOpcoes -> focoPainel(aba)
                                    mostrarCardProximo && proximoVisivel -> focoCardProximo
                                    mostrarBotaoPularTrecho && pularVisivel -> focoPularTrecho
                                    else -> focoBarra
                                },
                                aoClicar = {
                                    interacao++
                                    if (aba == AbaPlayer.Info) {
                                        abaAberta = if (abaAberta == AbaPlayer.Info) null else AbaPlayer.Info
                                    } else {
                                        abaAberta = aba
                                        pedidoFocoPainelSeq++
                                    }
                                },
                                aoSegurar = if (aba == AbaPlayer.Info) {
                                    {
                                        interacao++
                                        aoAbrirAnime(anime.id)
                                    }
                                } else null,
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        // R20 C3: À esquerda do Próximo episódio, botão "Pular 1:30 min" que avança 90 s.
                        AbaPlayerPilula(
                            rotulo = "Pular 1:30 min",
                            somenteIconeEngrenagem = false,
                            ativa = false,
                            foco = focoPular90,
                            tag = "player:pular90",
                            aoFocar = {
                                interacao++
                                logFoco("foco=pular90 ativo=true")
                                abaAberta = null
                            },
                            esquerda = focosAbas.getValue(AbaPlayer.Configuracoes),
                            direita = if (proximoEfetivo != null) focoProximoBtn else null,
                            baixo = focoBarra,
                            aoClicar = {
                                interacao++
                                alterarPosicao(posicao + 90)
                            },
                        )

                        // R20 C2 / E5l: Botão "Próximo episódio" como ícone SVG (vector drawable), sem texto,
                        // oculto quando não houver próximo episódio.
                        if (proximoEfetivo != null) {
                            AbaPlayerPilula(
                                rotulo = "Próximo episódio",
                                somenteIconeEngrenagem = false,
                                iconeDrawableRes = R.drawable.ic_proximo_episodio,
                                ativa = false,
                                foco = focoProximoBtn,
                                tag = "player:proximo",
                                aoFocar = {
                                    interacao++
                                    logFoco("foco=proximo ativo=true")
                                    abaAberta = null
                                },
                                esquerda = focoPular90,
                                direita = null,
                                baixo = focoBarra,
                                aoClicar = {
                                    interacao++
                                    aoIrParaProximo(proximoEfetivo)
                                },
                            )
                        }
                    }

                    val aberta = abaAberta
                    // Ajustes 5 (P2): menus entram e saem com fade curto.
                    AnimatedVisibility(
                        visible = aberta != null,
                        modifier = Modifier.padding(top = 20.dp),
                        enter = fadeIn(tweenMov(160)),
                        exit = fadeOut(tweenMov(140)),
                    ) {
                    if (aberta != null) {
                        val idxAberta = AbaPlayer.entries.indexOf(aberta)
                        PainelAbaPlayer(
                            aba = aberta,
                            anime = anime,
                            episodio = episodio,
                            opcoesLegendas = opcoesLegendas,
                            legendaSelecionada = legendaSelecionada,
                            aoEscolherLegenda = { rotulo ->
                                interacao++
                                legendaSelecionada = rotulo
                                val legenda = legendaPorRotulo[rotulo]
                                aoEscolherLegendaManual(
                                    LegendaPedida(
                                        if (rotulo == "Desativadas") null else legenda?.idioma ?: rotulo,
                                        legenda?.tipo ?: "legenda",
                                        legenda?.soLetreiros == true,
                                        manual = true,
                                    ),
                                )
                                controladorReal?.selecionarLegenda(
                                    if (rotulo == "Desativadas") null else legenda?.idioma ?: rotulo,
                                    if (rotulo == "Desativadas") null else rotulo,
                                )
                            },
                            estiloLegenda = estiloLegendaEfetivo,
                            aoMudarEstiloTemporario = { novo -> estiloLegendaTemp = novo },
                            mensagemLegendasVazia = mensagemLegendasVazia,
                            opcoesAudio = opcoesAudio,
                            audioSelecionado = audioSelecionado,
                            aoEscolherAudio = { rotulo ->
                                interacao++
                                audioSelecionado = rotulo
                                val versao = versaoAudioPorRotulo[rotulo]
                                val controlador = controladorReal
                                when {
                                    versao != null && controlador != null -> {
                                        // Escolha à mão: vale para os próximos episódios desta série.
                                        if (versao.idioma.isNotBlank()) AudioManualPorSerie.gravar(perfilDoPlayer.id, anime.id, versao.idioma)
                                        // Contrato: troca a dublagem por trocarAudio, mantendo a posição.
                                        escopo.launch {
                                            val novo = controlador.trocarVersaoAudio(versao.episodioId)
                                            if (novo != null) {
                                                streamAberto = novo
                                            } else {
                                                // Falhou: volta o rótulo para a versão em uso.
                                                audioSelecionado =
                                                    streamAberto?.let(::versaoEmUso)?.let(::rotuloAudio)
                                                        ?: opcoesAudio.firstOrNull().orEmpty()
                                            }
                                        }
                                    }
                                    controlador != null ->
                                        controlador.selecionarAudio(localePorRotuloAudio[rotulo] ?: rotulo)
                                }
                            },
                            controleFaixas = controleFaixasEfetivo,
                            puloAvancarSeg = puloAvancarSeg,
                            aoEscolherAvancarSeg = { seg ->
                                interacao++
                                puloAvancarSeg = seg
                                PreferenciasPlayer.salvarAvancarSeg(contexto, seg)
                            },
                            puloRetrocederSeg = puloRetrocederSeg,
                            aoEscolherRetrocederSeg = { seg ->
                                interacao++
                                puloRetrocederSeg = seg
                                PreferenciasPlayer.salvarRetrocederSeg(contexto, seg)
                            },
                            aoAbrirQualidade = {
                                interacao++
                                abaAberta = AbaPlayer.Qualidade
                                pedidoFocoPainelSeq++
                            },
                            focoPrimeiraOpcaoPorAba = focosPainelPorAba,
                            pedidoFocoSeq = pedidoFocoPainelSeq,
                            aoVoltarParaAba = {
                                // Subir do menu para a aba fecha o menu (não deixa o painel aberto atrás).
                                abaAberta = null
                                focarComRetry(focosAbas.getValue(aberta), continuar = { controles })
                            },
                            // R20 C1: dentro do painel, Esquerda vai à aba anterior e Direita à seguinte.
                            aoIrAbaAnterior = if (idxAberta > 0) {
                                {
                                    val ant = AbaPlayer.entries[idxAberta - 1]
                                    abaAberta = ant
                                    focarComRetry(focosAbas.getValue(ant), continuar = { controles })
                                }
                            } else null,
                            aoIrAbaSeguinte = if (idxAberta < AbaPlayer.entries.lastIndex) {
                                {
                                    val prox = AbaPlayer.entries[idxAberta + 1]
                                    abaAberta = prox
                                    focarComRetry(focosAbas.getValue(prox), continuar = { controles })
                                }
                            } else null,
                            aoFecharPainel = {
                                abaAberta = null
                                topoFocado = true
                                focarComRetry(focosAbas.getValue(aberta), continuar = { controles })
                            },
                            focarAlvo = { focarComRetry(it, continuar = { controles }) },
                        )
                    }
                    }
                }

                // Bloco inferior: títulos + ícone de pausa à direita, barra em pílula (margem 80 px = 40 dp) e tempos tabulares.
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .onGloballyPositioned { topoBlocoPx = it.boundsInRoot().top }
                        .padding(start = 40.dp, end = 40.dp, bottom = 30.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 16.dp)) {
                            // Nome do anime: 14 sp branco 92% com sombra; o degradê inferior dá o contraste.
                            Texto(
                                texto = anime.titulo,
                                estilo = Textos.metaDestaque.copy(fontSize = 14.sp, lineHeight = 18.sp, shadow = SombraDoTextoDoPlayer),
                                cor = Color.White.copy(alpha = 0.92f),
                                maxLinhas = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("player:tituloAnime"),
                            )
                            Spacer(Modifier.height(2.dp))
                            // "T1 E2 · Título": 34 px (17 sp) semibold branco.
                            Texto(
                                texto = "T${episodio.temporada} E${episodio.numero} · ${episodio.titulo}",
                                estilo = Textos.tituloFileira.copy(fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, shadow = SombraDoTextoDoPlayer),
                                cor = Cores.texto,
                                maxLinhas = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("player:tituloEpisodio"),
                            )
                        }
                        // R18-6: quando pausado, símbolo de pausa grande (48 dp, branco 90%) acima da barra, no canto direito.
                        if (pausado) {
                            IconePausaGrande(
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("player:pausa"),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    // Barra de progresso em pílula: fina (4 dp) sem foco; com foco fica grossa e ganha o thumb.
                    val alturaBarra by animateDpAsState(
                        targetValue = if (barraFocada) 6.dp else 4.dp,
                        animationSpec = tweenMov(180),
                        label = "alturaBarraPlayer",
                    )
                    val tempoExibido = previewSeekSeg ?: posicao
                    val fracaoAssistido = (tempoExibido.toFloat() / duracao).coerceIn(0f, 1f)
                    val bufferSeg = controleFaixasEfetivo.posicaoBufferSeg
                    val fracaoBuffer = if (bufferSeg != null) {
                        (bufferSeg.toFloat() / duracao).coerceIn(fracaoAssistido, 1f)
                    } else {
                        (fracaoAssistido + 0.18f).coerceIn(fracaoAssistido, 1f)
                    }

                    BoxWithConstraints(
                        Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                    ) {
                        val larguraBarraPx = constraints.maxWidth
                        val segPreview = previewSeekSeg
                        // Ajustes 4 (P2, revisão): sem BIF não há quadro nem tempo flutuante; o tempo
                        // da esquerda embaixo da barra mostra a posição do seek. Com BIF, fica como antes.
                        if (segPreview != null && miniaturaSeek != null) {
                            val densidadePreview = LocalDensity.current
                            val larguraPreviewDp = 180.dp
                            val larguraPreviewPx = with(densidadePreview) { larguraPreviewDp.toPx() }
                            val fracaoPreview = (segPreview.toFloat() / duracao).coerceIn(0f, 1f)
                            val xPx = (constraints.maxWidth * fracaoPreview - larguraPreviewPx / 2f)
                                .coerceIn(0f, (constraints.maxWidth - larguraPreviewPx).coerceAtLeast(0f))
                            PreviewSeek(
                                posicaoSeg = segPreview,
                                miniatura = miniaturaSeek,
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            xPx.roundToInt(),
                                            -with(densidadePreview) { 118.dp.toPx() }.roundToInt(),
                                        )
                                    }
                                    .width(larguraPreviewDp)
                                    .zIndex(5f),
                            )
                        }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .requiredHeight(20.dp)
                                .align(Alignment.Center)
                                .testTag("player:barra")
                                .focusRequester(focoBarra)
                                .focusProperties {
                                    // Prioridade do mapa: Próximo > Pular > barra > abas.
                                    up = when {
                                        mostrarCardProximo -> focoCardProximo
                                        mostrarBotaoPularTrecho && pularVisivel -> focoPularTrecho
                                        else -> focosAbas.getValue(abaAberta ?: AbaPlayer.Info)
                                    }
                                    down = FocusRequester.Cancel
                                    left = FocusRequester.Cancel
                                    right = FocusRequester.Cancel
                                }
                                .onFocusChanged {
                                    barraFocada = it.isFocused
                                    if (it.isFocused && abaAberta != null) {
                                        abaAberta = null
                                    }
                                    if (!it.isFocused) {
                                        previewSeekSeg = null
                                        jobMiniaturaSeek?.cancel()
                                    }
                                    logFoco("foco=barra ativo=${it.isFocused}")
                                }
                                .onPreviewKeyEvent { evento ->
                                    if (evento.type == KeyEventType.KeyDown) {
                                        interacao++
                                        when (evento.key) {
                                            Key.DirectionUp -> {
                                                val (destino, acao) = when {
                                                    mostrarCardProximo -> focoCardProximo to "foco-proximo"
                                                    pularReal -> focoPularTrecho to "foco-botao"
                                                    else -> focosAbas.getValue(abaAberta ?: AbaPlayer.Info) to "foco-abas"
                                                }
                                                logPlayerTecla(Key.DirectionUp, "barra", acao)
                                                if (!destino.tentarFocar()) {
                                                    focarComRetry(destino, continuar = { controles && barraFocada })
                                                }
                                                true
                                            }
                                            Key.DirectionLeft -> {
                                                val alvo = (posicao - puloRetrocederSeg).coerceIn(0, duracao)
                                                alterarPosicao(alvo, manual = true)
                                                mostrarPreview(alvo)
                                                true
                                            }
                                            Key.DirectionRight -> {
                                                val alvo = (posicao + puloAvancarSeg).coerceIn(0, duracao)
                                                alterarPosicao(alvo, manual = true)
                                                mostrarPreview(alvo)
                                                true
                                            }
                                            Key.DirectionCenter, Key.Enter -> {
                                                alternarPausa()
                                                true
                                            }
                                            else -> false
                                        }
                                    } else {
                                        false
                                    }
                                }
                                .focusable(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(alturaBarra)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.18f))
                                    .testTag("player:barra:trilho"),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(fracaoBuffer)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.54f)),
                                )
                                Box(
                                    Modifier
                                        .fillMaxWidth(fracaoAssistido)
                                        .fillMaxHeight()
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.98f))
                                        .testTag("player:barra:assistido"),
                                )
                            }
                            // Thumb branco na posição atual, só com a barra focada.
                            if (barraFocada) {
                                val thumbLarguraPx = with(LocalDensity.current) { 20.dp.roundToPx() }
                                val fracaoThumb = ((previewSeekSeg?.toFloat() ?: posicao.toFloat()) / duracao)
                                    .coerceIn(0f, 1f)
                                val deslocamentoThumbPx = (larguraBarraPx * fracaoThumb).roundToInt()
                                    .minus(thumbLarguraPx / 2)
                                    .coerceIn(0, (larguraBarraPx - thumbLarguraPx).coerceAtLeast(0))
                                Box(
                                    Modifier
                                        .align(Alignment.CenterStart)
                                        .offset { IntOffset(deslocamentoThumbPx, 0) }
                                        .size(width = 20.dp, height = 10.dp)
                                        .shadow(3.dp, CircleShape, clip = false)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                        .testTag("player:barra:thumb"),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // Tempos: 14 sp (mínimo do DESIGN) branco 96%, números tabulares.
                    // Sem caixa atrás: o degradê inferior e a sombra dão o contraste.
                    val estiloTempo = Textos.metaDestaque.copy(fontSize = 14.sp, shadow = SombraDoTextoDoPlayer)
                    Row(Modifier.fillMaxWidth()) {
                        Texto(
                            // Durante o seek sem BIF, o tempo da esquerda acompanha a posição do seek.
                            formatarTempo(tempoExibido),
                            estiloTempo,
                            Color.White.copy(alpha = 0.96f),
                            modifier = Modifier.testTag("player:tempoDecorrido"),
                            numerosFixos = true,
                        )
                        Spacer(Modifier.weight(1f))
                        Texto("-${formatarTempo((duracao - tempoExibido).coerceAtLeast(0))}", estiloTempo, Color.White.copy(alpha = 0.96f), modifier = Modifier.testTag("player:tempoRestante"), numerosFixos = true)
                    }
                }
            }
        }

        // Ajustes 5 (P3): quando o Pular créditos some, o Próximo desce para o lugar dele (animado).
        val baseInferior = if (controles) (if (pausado) 142.dp else 98.dp) else 44.dp
        val deslocamentoProximo by animateDpAsState(
            targetValue = if (mostrarBotaoPularTrecho && pularVisivel) 64.dp else 0.dp,
            animationSpec = tweenMov(220),
            label = "proximoDesce",
        )

        // R20 C4 / E5l: Botão de pular (abertura/recapitulação/créditos/prévia) no canto inferior direito,
        // visível só durante o trecho (estilo Crunchyroll) e com foco automático ao aparecer.
        // Ajustes 3: sai com fade-out, com sombra e progresso do tempo até sumir.
        AnimatedVisibility(
            visible = mostrarBotaoPularTrecho && pularVisivel,
            enter = fadeIn(tweenMov(160)),
            exit = fadeOut(tweenMov(250)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = baseInferior),
        ) {
            val trechoAtual = trechoAtivo ?: ultimoTrechoDoBotao
            if (trechoAtual != null) {
                BotaoPularTrecho(
                    rotulo = if (puloAutoAtivo && !contagemPular.esgotada) "Cancelar pulo" else trechoAtual.tipo.rotulo,
                    mostrarContagem = puloAutoAtivo && !contagemPular.esgotada,
                    contagem = contagemPular,
                    progresso = if (pularMostraProgresso && puloAutoCanceladoTrecho != trechoAtual.let { it.tipo to it.inicioSeg }) {
                        pularProgresso
                    } else null,
                    foco = focoPularTrecho,
                    focoCima = when {
                        mostrarCardProximo && proximoVisivel -> focoCardProximo
                        controles -> focosAbas.getValue(AbaPlayer.Info)
                        else -> null
                    },
                    focoBaixo = when {
                        controles -> focoBarra
                        mostrarCardProximo && proximoVisivel -> focoCardProximo
                        else -> null
                    },
                    aoMudarFoco = {
                        pularTrechoFocado = it
                        logFoco("foco=pular ativo=$it")
                    },
                    aoSubirSemControles = {
                        destinoAoMostrarControles = focosAbas.getValue(AbaPlayer.Info)
                        topoFocado = true
                        controles = true
                    },
                    aoDescerSemControles = {
                        destinoAoMostrarControles = focoBarra
                        topoFocado = false
                        controles = true
                    },
                    aoClicar = {
                        interacao++
                        if (puloAutoAtivo && !contagemPular.esgotada) {
                            logPlayerPulo("cancelado", "ok-durante-contagem")
                            puloAutoCanceladoTrecho = trechoAtual.tipo to trechoAtual.inicioSeg
                            focoPularTrecho.tentarFocar()
                        } else {
                            cliquesPular++
                            alterarPosicao(trechoAtual.fimSeg)
                            topoFocado = false
                            if (controles) focarComRetry(focoBarra, continuar = { controles })
                            else focarComRetry(focoRaiz, continuar = { !controles })
                        }
                    },
                )
            }
        }

        // Cartão de próximo episódio EMPILHADO acima do Pular créditos; desce ao lugar
        // dele quando o Pular some (Ajustes 5, P3) e sai com fade-out.
        AnimatedVisibility(
            visible = mostrarCardProximo && proximoVisivel,
            enter = fadeIn(tweenMov(160)),
            exit = fadeOut(tweenMov(250)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = baseInferior + deslocamentoProximo),
        ) {
            val proximo = proximoEfetivo
            if (proximo != null) {
                CardProximoEpisodio(
                    proximo = proximo,
                    segundosRestantes = segundosRestantesProximo,
                    retomadaPertoDoFim = retomadaPertoDoFim,
                    contagem = contagemProximo,
                    reproducaoAutomatica = controleFaixasEfetivo.reproducaoAutomatica,
                    foco = focoCardProximo,
                    focoCima = when {
                        controles -> focosAbas.getValue(AbaPlayer.Info)
                        mostrarBotaoPularTrecho && pularVisivel -> focoPularTrecho
                        else -> null
                    },
                    focoBaixo = when {
                        mostrarBotaoPularTrecho && pularVisivel -> focoPularTrecho
                        controles -> focoBarra
                        else -> null
                    },
                    aoMudarFoco = {
                        proximoFocado = it
                        logFoco("foco=cardProximo ativo=$it")
                    },
                    aoSubirSemControles = {
                        destinoAoMostrarControles = focosAbas.getValue(AbaPlayer.Info)
                        topoFocado = true
                        controles = true
                    },
                    aoDescerSemControles = {
                        destinoAoMostrarControles = focoBarra
                        topoFocado = false
                        controles = true
                    },
                    aoAssistirAgora = {
                        interacao++
                        aoIrParaProximo(proximo)
                    },
                )
            }
        }

        // Desenhado por último e no alto: fora do degradê, do bloco de títulos e da legenda de rodapé.
        // Com um painel aberto some, para não cobrir as opções.
        AvisoToastTV(
            mensagem = if (abaAberta == null) avisoAudio else null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 80.dp).testTag("player:avisoAudio"),
        )
    }
}

@Composable
private fun BotaoPularTrecho(
    rotulo: String,
    mostrarContagem: Boolean,
    contagem: ContagemBotao,
    foco: FocusRequester,
    focoCima: FocusRequester?,
    focoBaixo: FocusRequester?,
    aoMudarFoco: (Boolean) -> Unit,
    aoSubirSemControles: () -> Unit,
    aoDescerSemControles: () -> Unit,
    aoClicar: () -> Unit,
    modifier: Modifier = Modifier,
    progresso: (() -> Float)? = null,
) {
    var focado by remember { mutableStateOf(false) }
    val segundosRestantes by remember(contagem) {
        derivedStateOf { ((contagem.totalMs - contagem.decorridoMs + 999L) / 1000L).toInt() }
    }
    val corFundo by animateColorAsState(
        if (focado) Cores.focoFundo else Color(0xFF14151A).copy(alpha = 0.88f),
        animationSpec = tweenMov(180), label = "fundoPularPlayer",
    )
    val corTexto by animateColorAsState(
        if (focado) Cores.focoTexto else Cores.texto,
        animationSpec = tweenMov(180), label = "textoPularPlayer",
    )
    val escala by androidx.compose.animation.core.animateFloatAsState(
        if (focado) 1.04f else 1f, animationSpec = tweenMov(180), label = "escalaPularPlayer",
    )
    val forma = RoundedCornerShape(10.dp)
    Box(
        modifier
            .testTag("player:pularTrecho")
            .focusRequester(foco)
            .focusProperties {
                up = focoCima ?: FocusRequester.Cancel
                down = focoBaixo ?: FocusRequester.Cancel
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionUp && focoCima == null -> { aoSubirSemControles(); true }
                        evento.key == Key.DirectionDown && focoBaixo == null -> { aoDescerSemControles(); true }
                        evento.key == Key.DirectionLeft || evento.key == Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoClicar)
            .onFocusChanged {
                focado = it.isFocused
                aoMudarFoco(it.isFocused)
            }
            .graphicsLayer { scaleX = escala; scaleY = escala }
            // Sombra suave (bitmap pré-renderizado em cache, como nos cartões).
            .drawBehind {
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                if (w > 0 && h > 0) {
                    val sombra = CacheSombraCartao.obter(
                        larguraPx = w,
                        alturaPx = h,
                        raioPx = 10.dp.toPx().roundToInt(),
                        blurPx = 18.dp.toPx().roundToInt(),
                    )
                    drawImage(
                        image = sombra.bitmap,
                        dstOffset = IntOffset(-sombra.margemPx, -sombra.margemPx + 5.dp.toPx().roundToInt()),
                        dstSize = IntSize(sombra.dstLarguraPx, sombra.dstAlturaPx),
                        alpha = 0.55f,
                    )
                }
            }
            .clip(forma)
            .background(corFundo)
            // Progresso do tempo até sumir: preenche o botão INTEIRO, atrás do texto, discreto.
            .drawBehind {
                val p = progresso?.invoke()
                if (p != null) {
                    drawRect(
                        color = if (focado) Cores.focoTexto.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.20f),
                        size = Size(size.width * p.coerceIn(0f, 1f), size.height),
                    )
                }
            }
            .border(1.5.dp, if (focado) Color.White else Color.White.copy(alpha = 0.55f), forma)
            .focusable()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (progresso != null) {
            // Marcador de teste; o preenchimento é o drawBehind acima (no botão inteiro).
            Box(Modifier.matchParentSize().testTag("player:pularTrecho:progresso"))
        }
        Texto(
            texto = if (mostrarContagem) "$rotulo · $segundosRestantes" else rotulo,
            estilo = Textos.botao.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            cor = corTexto,
        )
    }
}

@Composable
private fun CardProximoEpisodio(
    proximo: Episodio,
    segundosRestantes: Int,
    retomadaPertoDoFim: Boolean,
    contagem: ContagemBotao,
    reproducaoAutomatica: Boolean,
    foco: FocusRequester,
    focoCima: FocusRequester?,
    focoBaixo: FocusRequester?,
    aoSubirSemControles: () -> Unit,
    aoDescerSemControles: () -> Unit,
    aoAssistirAgora: () -> Unit,
    modifier: Modifier = Modifier,
    aoMudarFoco: (Boolean) -> Unit = {},
) {
    var focado by remember { mutableStateOf(false) }
    val segundosCabecalho by remember(retomadaPertoDoFim, contagem, segundosRestantes) {
        derivedStateOf {
            if (retomadaPertoDoFim) {
                ((contagem.totalMs - contagem.decorridoMs + 999L) / 1000L).toInt().coerceAtLeast(0)
            } else segundosRestantes
        }
    }
    val forma = RoundedCornerShape(14.dp)
    Row(
        modifier
            // Ajustes 5 (P3): 25% menor que antes (340 dp -> 255 dp), mesma proporção interna.
            .width(255.dp)
            .testTag("player:cardProximo")
            .focusRequester(foco)
            .focusProperties {
                up = focoCima ?: FocusRequester.Cancel
                down = focoBaixo ?: FocusRequester.Cancel
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionUp && focoCima == null -> { aoSubirSemControles(); true }
                        evento.key == Key.DirectionDown && focoBaixo == null -> { aoDescerSemControles(); true }
                        evento.key == Key.DirectionLeft || evento.key == Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoAssistirAgora)
            .onFocusChanged {
                focado = it.isFocused
                aoMudarFoco(it.isFocused)
            }
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color(0xFF14151A).copy(alpha = 0.92f))
            .border(
                width = if (focado) 2.dp else 1.dp,
                color = if (focado) Color.White else Cores.bordaVidro,
                shape = forma,
            )
            .focusable()
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        AsyncImage(
            model = proximo.miniatura,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(78.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Cores.superficie),
        )
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val cabecalho = if (reproducaoAutomatica) {
                "PRÓXIMO EPISÓDIO · EM ${segundosCabecalho / 60}:${(segundosCabecalho % 60).toString().padStart(2, '0')}"
            } else {
                "PRÓXIMO EPISÓDIO"
            }
            Texto(
                texto = cabecalho,
                estilo = Textos.metaDestaque.copy(fontSize = 8.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.06.em),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.65f),
                maxLinhas = 1,
                numerosFixos = reproducaoAutomatica,
            )
            Texto(
                texto = "T${proximo.temporada} E${proximo.numero} · ${proximo.titulo}",
                estilo = Textos.botao.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado) Cores.focoTexto else Cores.texto,
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Texto(
                texto = "OK para assistir agora",
                estilo = Textos.metaDestaque.copy(fontSize = 8.5.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
internal fun PreviewSeek(
    posicaoSeg: Int,
    miniatura: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.testTag("player:previewSeek"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val imagem = miniatura
        // Ajustes 4 (P2): sem BIF (miniatura null), esconde o quadro; fica só o tempo.
        if (imagem != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black)
                    .testTag("player:previewSeek:quadro"),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = imagem,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().testTag("player:previewSeek:miniatura"),
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        Texto(
            formatarTempo(posicaoSeg),
            Textos.metaDestaque.copy(fontSize = 11.sp),
            Cores.texto,
            modifier = Modifier.testTag("player:previewSeek:tempo"),
            numerosFixos = true,
        )
    }
}

@Composable
private fun IconePausaGrande(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cor = Color.White.copy(alpha = 0.90f)
        val larguraBarra = size.width * 0.22f
        val alturaBarra = size.height * 0.68f
        val topY = (size.height - alturaBarra) / 2f
        val raio = CornerRadius(larguraBarra * 0.35f, larguraBarra * 0.35f)
        drawRoundRect(
            color = cor,
            topLeft = Offset(size.width * 0.22f, topY),
            size = Size(larguraBarra, alturaBarra),
            cornerRadius = raio,
        )
        drawRoundRect(
            color = cor,
            topLeft = Offset(size.width * 0.56f, topY),
            size = Size(larguraBarra, alturaBarra),
            cornerRadius = raio,
        )
    }
}

@Composable
private fun IconeEngrenagem(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val raioExterno = size.minDimension * 0.34f
        val raioInterno = size.minDimension * 0.16f
        val raioDente = size.minDimension * 0.44f
        val traco = size.minDimension * 0.12f
        for (i in 0 until 8) {
            val ang = Math.toRadians(i * 45.0)
            val cosA = cos(ang).toFloat()
            val sinA = sin(ang).toFloat()
            drawLine(
                color = cor,
                start = Offset(cx + cosA * raioExterno * 0.85f, cy + sinA * raioExterno * 0.85f),
                end = Offset(cx + cosA * raioDente, cy + sinA * raioDente),
                strokeWidth = traco,
                cap = StrokeCap.Round,
            )
        }
        drawCircle(
            color = cor,
            radius = raioExterno * 0.86f,
            center = Offset(cx, cy),
            style = Stroke(width = traco),
        )
        drawCircle(
            color = cor,
            radius = raioInterno * 0.45f,
            center = Offset(cx, cy),
        )
    }
}

@Composable
private fun AbaPlayerPilula(
    rotulo: String,
    somenteIconeEngrenagem: Boolean,
    ativa: Boolean,
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    esquerda: FocusRequester?,
    direita: FocusRequester?,
    baixo: FocusRequester?,
    aoClicar: () -> Unit,
    aoSegurar: (() -> Unit)? = null,
    iconeDrawableRes: Int? = null,
) {
    val somenteIcone = somenteIconeEngrenagem || iconeDrawableRes != null
    var focado by remember { mutableStateOf(false) }
    val corFundo by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoFundo
            ativa -> Color.White.copy(alpha = 0.85f)
            else -> Color.Black.copy(alpha = 0.48f)
        },
        animationSpec = tweenMov(160),
        label = "fundoAbaPlayer",
    )
    val corConteudo by animateColorAsState(
        targetValue = when {
            focado || ativa -> Cores.focoTexto
            else -> Color.White.copy(alpha = 0.85f)
        },
        animationSpec = tweenMov(160),
        label = "textoAbaPlayer",
    )
    Box(
        Modifier
            .height(30.dp)
            .then(if (somenteIcone) Modifier.width(36.dp) else Modifier)
            .testTag(tag)
            .focusRequester(foco)
            .focusProperties {
                left = esquerda ?: FocusRequester.Cancel
                right = direita ?: FocusRequester.Cancel
                down = baixo ?: FocusRequester.Cancel
                up = FocusRequester.Cancel
            }
            .then(
                if (aoSegurar != null) {
                    Modifier.aoConfirmarOuSegurar(aoCurto = aoClicar, aoLongo = aoSegurar)
                } else {
                    Modifier.aoConfirmar(aoClicar)
                },
            )
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(CircleShape)
            .background(corFundo)
            .then(if (!focado && !ativa) Modifier.border(1.dp, Cores.bordaVidro, CircleShape) else Modifier)
            .focusable()
            .padding(horizontal = if (somenteIcone) 0.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            somenteIconeEngrenagem -> IconeEngrenagem(corConteudo, Modifier.size(16.dp))
            iconeDrawableRes != null -> Image(
                painter = painterResource(iconeDrawableRes),
                contentDescription = rotulo,
                colorFilter = ColorFilter.tint(corConteudo),
                modifier = Modifier.size(16.dp),
            )
            else -> Texto(
                texto = rotulo,
                estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                cor = corConteudo,
            )
        }
    }
}

/**
 * Rótulo do menu de legendas. A legenda e a CC do mesmo idioma são faixas diferentes no
 * Media3: a CC aparece separada com o sufixo (CC), nunca fundida com a legenda comum.
 */
internal fun rotuloLegenda(legenda: LegendaStream): String =
    if (legenda.tipo == "cc") "${legenda.nome} (CC)" else legenda.nome

internal fun rotuloAudio(versao: VersaoAudio): String =
    if (versao.original) "${versao.nome} (original)" else versao.nome

/**
 * Opções do menu Legendas a partir do stream real (nomes do contrato) e, sem stream,
 * do que o repositório trouxe. Nunca devolve lista vazia: "Desativadas" sempre existe.
 */
internal fun opcoesLegendasDe(
    stream: StreamReproducao?,
    doAnime: List<String>,
    preferida: String? = null,
): List<String> {
    // Só reordena: o idioma preferido logo abaixo de "Desativadas" (legenda antes da CC), o resto como veio.
    val doStream = stream?.legendas.orEmpty()
        .sortedWith(
            compareBy<LegendaStream>(
                { if (mesmoIdioma(it.idioma, preferida)) 0 else 1 },
                { if (mesmoIdioma(it.idioma, preferida) && it.tipo == "cc") 1 else 0 },
            ),
        )
        .map { rotuloLegenda(it) }.distinct()
    return when {
        doStream.isNotEmpty() -> listOf("Desativadas") + doStream
        stream != null -> listOf("Desativadas")
        doAnime.isNotEmpty() -> listOf("Desativadas") + doAnime.preferidoPrimeiro(preferida)
        else -> listOf("Desativadas")
    }
}

/** Lista de nomes de idioma com o preferido (locale dos Ajustes) na frente; sem ele, a lista como veio. */
private fun List<String>.preferidoPrimeiro(preferido: String?): List<String> =
    sortedBy { if (preferido != null && it == nomeIdioma(preferido)) 0 else 1 }

/** [nome] (de stream.audios) é o idioma [idioma] (locale ou nome)? */
internal fun nomeDeAudioCasa(nome: String, idioma: String?): Boolean =
    idioma != null && (nome.equals(idioma, ignoreCase = true) || nome == nomeIdioma(idioma) || mesmoIdioma(nome, idioma))

/** Opção de [opcoes] que o stream sem versoesAudio toca: audioPadrao, senão o audioLocale; null se não confirmado. */
internal fun audioEmUsoPorNome(stream: StreamReproducao, opcoes: List<String>): String? =
    stream.audioPadrao?.let { p -> opcoes.firstOrNull { nomeDeAudioCasa(it, p) } }
        ?: stream.audioLocale?.let { loc -> opcoes.firstOrNull { nomeDeAudioCasa(it, loc) } }

/** Texto do menu Legendas sem nenhuma faixa; com hardsub, avisa que ela já está no vídeo. */
/** Áudio já no idioma da legenda preferida e sem faixa só de letreiros nesse idioma. */
internal fun faltaLetreiros(stream: StreamReproducao, preferida: String?): Boolean {
    val audio = audioEmUso(stream)
    return audio != null && preferida != null && mesmoIdioma(audio, preferida) &&
        legendaDe(stream.legendas, LegendaPedida(preferida), audio) == null
}

/** Desligada pelo menu é escolha de quem assiste: não precisa de explicação. */
internal fun avisarSemLetreiros(selecionada: String, manual: LegendaPedida?, faltaFaixa: Boolean): Boolean =
    selecionada == "Desativadas" && manual == null && faltaFaixa

internal fun mensagemLegendasVaziaDe(
    opcoes: List<String>,
    embutida: String?,
    semLetreiros: Boolean = false,
): String? = when {
    opcoes.size > 1 && semLetreiros && embutida == null ->
        "Este episódio não tem faixa só de letreiros: legenda desligada."
    opcoes.size > 1 -> null
    embutida != null -> "Legenda embutida no vídeo (${nomeIdioma(embutida)})."
    else -> "Nenhuma legenda disponível para este episódio."
}

/**
 * Opções do menu Áudio: as versões (dublagens) reais do stream; sem dados reais,
 * fica vazio para a interface mostrar um texto em vez de inventar nomes.
 */
internal fun opcoesAudioDe(
    stream: StreamReproducao?,
    doAnime: List<String>,
    preferido: String? = null,
): List<String> {
    // Só reordena: o áudio preferido primeiro, o resto na ordem do stream.
    val versoes = stream?.versoesAudio.orEmpty()
        .sortedBy { if (mesmoIdioma(it.idioma, preferido)) 0 else 1 }
        .map(::rotuloAudio).distinct()
    val doStream = stream?.audios?.distinct().orEmpty()
    return when {
        versoes.isNotEmpty() -> versoes
        doStream.isNotEmpty() -> doStream.sortedBy { if (nomeDeAudioCasa(it, preferido)) 0 else 1 }
        stream != null -> emptyList()
        doAnime.isNotEmpty() -> doAnime.preferidoPrimeiro(preferido)
        else -> emptyList()
    }
}

@Composable
internal fun PainelAbaPlayer(
    aba: AbaPlayer,
    anime: Anime,
    episodio: Episodio,
    opcoesLegendas: List<String>,
    legendaSelecionada: String,
    aoEscolherLegenda: (String) -> Unit,
    estiloLegenda: EstiloLegendaConfig = EstiloLegendaConfig(),
    aoMudarEstiloTemporario: (EstiloLegendaConfig) -> Unit = {},
    mensagemLegendasVazia: String? = null,
    opcoesAudio: List<String>,
    audioSelecionado: String,
    aoEscolherAudio: (String) -> Unit,
    controleFaixas: ControleFaixasPlayer,
    puloAvancarSeg: Int,
    aoEscolherAvancarSeg: (Int) -> Unit,
    puloRetrocederSeg: Int,
    aoEscolherRetrocederSeg: (Int) -> Unit,
    aoAbrirQualidade: () -> Unit,
    focoPrimeiraOpcaoPorAba: Map<AbaPlayer, FocusRequester> = emptyMap(),
    focoPrimeiraOpcao: FocusRequester = remember { FocusRequester() },
    pedidoFocoSeq: Int = 0,
    aoVoltarParaAba: () -> Unit,
    aoIrAbaAnterior: (() -> Unit)?,
    aoIrAbaSeguinte: (() -> Unit)?,
    aoFecharPainel: () -> Unit,
    focarAlvo: (FocusRequester) -> Unit,
) {
    val forma = RoundedCornerShape(16.dp)
    val larguraPainel = if (aba == AbaPlayer.Configuracoes) 460.dp else 400.dp
    Column(
        Modifier
            .width(larguraPainel)
            .testTag("player:painelAba")
            .clip(forma)
            .background(Color(0xFF14151A).copy(alpha = 0.90f))
            .border(1.dp, Cores.bordaVidro, forma)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        androidx.compose.animation.Crossfade(
            targetState = aba,
            animationSpec = tweenMov(120),
            label = "crossfadePainelPlayer",
        ) { abaAtual ->
        val focoPrimeiraDoPainel = focoPrimeiraOpcaoPorAba[abaAtual] ?: focoPrimeiraOpcao
        Box(Modifier.focusProperties { canFocus = abaAtual == aba }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (abaAtual) {
            AbaPlayer.Info -> {
                Texto(
                    texto = anime.titulo,
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    cor = Color.White.copy(alpha = 0.60f),
                )
                Texto(
                    texto = "Temporada ${episodio.temporada}, Episódio ${episodio.numero} · ${episodio.titulo}",
                    estilo = Textos.tituloFileira.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    cor = Cores.texto,
                )
                val descricaoEp = episodio.sinopse?.takeIf { it.isNotBlank() }
                    ?: "Este episódio não tem descrição."
                Texto(
                    texto = descricaoEp,
                    estilo = Textos.sinopseDestaque.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    cor = Color.White.copy(alpha = 0.80f),
                    maxLinhas = 5,
                    overflow = TextOverflow.Ellipsis,
                )
                val duracaoMin = (episodio.duracaoSeg / 60).coerceAtLeast(1)
                val dataEp = formatarDataBR(episodio.lancamento)
                val metaExtra = listOfNotNull(
                    "$duracaoMin min",
                    dataEp?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Texto(
                    texto = metaExtra,
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                    cor = Color.White.copy(alpha = 0.55f),
                )
            }

            AbaPlayer.Legendas -> {
                ListaOpcoesFocaveisPlayer(
                    titulo = "Legendas",
                    opcoes = opcoesLegendas,
                    selecionada = legendaSelecionada,
                    prefixoTag = "player:legenda",
                    focoPrimeiro = focoPrimeiraDoPainel,
                    pedidoFocoSeq = pedidoFocoSeq,
                    aoSubirTopo = aoVoltarParaAba,
                    maxRolaveis = 5,
                    aoFechar = aoFecharPainel,
                    aoEscolher = aoEscolherLegenda,
                    focarAlvo = focarAlvo,
                    mensagemVazia = mensagemLegendasVazia,
                )
            }

            AbaPlayer.Audio -> {
                ListaOpcoesFocaveisPlayer(
                    titulo = "Áudio",
                    opcoes = opcoesAudio,
                    selecionada = audioSelecionado,
                    prefixoTag = "player:audio",
                    maxRolaveis = 5,
                    primeiroFixo = false,
                    focoPrimeiro = focoPrimeiraDoPainel,
                    pedidoFocoSeq = pedidoFocoSeq,
                    aoSubirTopo = aoVoltarParaAba,
                    aoFechar = aoFecharPainel,
                    aoEscolher = aoEscolherAudio,
                    focarAlvo = focarAlvo,
                    mensagemVazia = if (opcoesAudio.isEmpty()) {
                        "Nenhuma faixa de áudio disponível para este episódio."
                    } else {
                        null
                    },
                )
            }

            AbaPlayer.Qualidade -> {
                ListaOpcoesFocaveisPlayer(
                    titulo = "Qualidade",
                    opcoes = controleFaixas.qualidadesDisponiveis,
                    indisponiveis = controleFaixas.qualidadesIndisponiveis,
                    selecionada = controleFaixas.qualidadeAtual,
                    prefixoTag = "player:qualidade",
                    focoPrimeiro = focoPrimeiraDoPainel,
                    pedidoFocoSeq = pedidoFocoSeq,
                    aoSubirTopo = aoVoltarParaAba,
                    aoFechar = aoFecharPainel,
                    aoEscolher = { controleFaixas.selecionarQualidade(it) },
                    focarAlvo = focarAlvo,
                )
            }

            AbaPlayer.Configuracoes -> {
                PainelConfiguracoesPlayer(
                    controleFaixas = controleFaixas,
                    puloAvancarSeg = puloAvancarSeg,
                    aoEscolherAvancarSeg = aoEscolherAvancarSeg,
                    puloRetrocederSeg = puloRetrocederSeg,
                    aoEscolherRetrocederSeg = aoEscolherRetrocederSeg,
                    aoAbrirQualidade = aoAbrirQualidade,
                    focoPrimeiro = focoPrimeiraDoPainel,
                    aoSubirTopo = aoVoltarParaAba,
                    aoEsquerdaAba = aoIrAbaAnterior,
                    aoFechar = aoFecharPainel,
                    focarAlvo = focarAlvo,
                    estiloLegenda = estiloLegenda,
                    aoMudarEstiloTemporario = aoMudarEstiloTemporario,
                )
            }
        }
        }
        }
        }
    }
}

@Composable
private fun ListaOpcoesFocaveisPlayer(
    titulo: String,
    opcoes: List<String>,
    selecionada: String,
    prefixoTag: String,
    focoPrimeiro: FocusRequester,
    pedidoFocoSeq: Int = 0,
    aoSubirTopo: () -> Unit,
    aoFechar: () -> Unit,
    aoEscolher: (String) -> Unit,
    focarAlvo: (FocusRequester) -> Unit,
    mensagemVazia: String? = null,
    indisponiveis: Set<String> = emptySet(),
    /** O primeiro item fica fixo e, dos demais, no máximo este número aparece; o resto rola. */
    maxRolaveis: Int? = null,
    /** "Desativadas" fica fixo acima da lista que rola; no Áudio tudo rola. */
    primeiroFixo: Boolean = true,
) {
    val focos = remember(opcoes) {
        opcoes.indices.map { i -> if (i == 0) focoPrimeiro else FocusRequester() }
    }
    LaunchedEffect(pedidoFocoSeq, opcoes) {
        if (pedidoFocoSeq > 0 && opcoes.isNotEmpty()) {
            val idxAtual = opcoes.indexOf(selecionada).coerceAtLeast(0)
            withFrameNanos { }
            tentarFocarRepetindo(tentativas = 16, intervaloMs = 16L) { focos[idxAtual].tentarFocar() }
        }
    }
    Texto(titulo, Textos.botao.copy(fontSize = 14.sp), Cores.texto72)
    val item: @Composable (Int, String) -> Unit = { idx, opcao ->
        val marcada = opcao == selecionada
        ItemOpcaoPlayer(
            rotulo = opcao,
            marcada = marcada,
            foco = focos[idx],
            tag = "$prefixoTag:$idx",
            aoSubir = { if (idx == 0) aoSubirTopo() else focarAlvo(focos[idx - 1]) },
            aoDescer = {
                if (idx < focos.lastIndex) focarAlvo(focos[idx + 1])
            },
            aoFechar = aoFechar,
            aoClicar = { if (opcao !in indisponiveis) aoEscolher(opcao) },
            detalheDireita = if (opcao in indisponiveis) "Indisponível" else null,
        )
    }
    val fixos = if (primeiroFixo) 1 else 0
    if (maxRolaveis == null || opcoes.size <= maxRolaveis + fixos) {
        opcoes.forEachIndexed { idx, opcao -> item(idx, opcao) }
    } else {
        if (primeiroFixo) item(0, opcoes.first())
        val rolagem = rememberScrollState()
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides RolagemMinima) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(AlturaItemOpcao * maxRolaveis + 8.dp * (maxRolaveis - 1))
                    .testTag("$prefixoTag:lista")
                    .verticalScroll(rolagem),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                opcoes.drop(fixos).forEachIndexed { idx, opcao -> item(idx + fixos, opcao) }
            }
        }
        // O espaço da seta é fixo: o painel não muda de altura ao chegar ao fim.
        Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.Center) {
            if (rolagem.canScrollForward) {
                IconeChevronDireita(Cores.texto72, Modifier.size(16.dp).rotate(90f).testTag("$prefixoTag:mais"))
            }
        }
    }
    // Ajustes 4 (P1): nunca deixar o quadro do menu vazio; sem dados, mostra um texto.
    if (mensagemVazia != null) {
        Texto(
            texto = mensagemVazia,
            estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
            cor = Cores.texto72,
            modifier = Modifier.testTag("$prefixoTag:vazio"),
        )
    }
}

internal val AlturaItemOpcao = 56.dp

/** Rola só o necessário para o item focado aparecer (a animação é a padrão do Compose). */
@OptIn(ExperimentalFoundationApi::class)
private object RolagemMinima : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < 0f -> offset
        offset + size > containerSize -> offset + size - containerSize
        else -> 0f
    }
}

@Composable
internal fun ItemOpcaoPlayer(
    rotulo: String,
    marcada: Boolean,
    foco: FocusRequester,
    tag: String,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoFechar: () -> Unit,
    aoClicar: () -> Unit,
    detalheDireita: String? = null,
) {
    var focado by remember { mutableStateOf(false) }
    val corFundo = if (focado) Cores.focoFundo else Color.White.copy(alpha = if (marcada) 0.10f else 0.03f)
    val corTexto = if (focado) Cores.focoTexto else if (marcada) Cores.texto else Cores.texto72
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        // Dentro do menu, Esquerda/Direita não fazem nada;
                        // o usuário sai subindo além do topo ou com Voltar.
                        Key.DirectionLeft, Key.DirectionRight -> true
                        Key.Escape -> { aoFechar(); true }
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoClicar)
            .onFocusChanged { focado = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .background(corFundo)
            .focusable()
            .height(AlturaItemOpcao)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Texto(
            texto = rotulo,
            estilo = Textos.metaDestaque.copy(
                fontSize = 16.sp,
                fontWeight = if (marcada || focado) FontWeight.SemiBold else FontWeight.Normal,
            ),
            cor = corTexto,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!detalheDireita.isNullOrBlank()) {
                Texto(
                    texto = detalheDireita,
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                    cor = if (focado) Cores.focoTexto.copy(alpha = 0.78f) else Cores.texto72,
                )
            }
            if (marcada) {
                IconeConfirmado(
                    cor = if (focado) Cores.focoTexto else Cores.texto,
                    modifier = Modifier.size(14.dp).testTag("$tag:check"),
                )
            }
        }
    }
}

@Composable
private fun PainelConfiguracoesPlayer(
    controleFaixas: ControleFaixasPlayer,
    puloAvancarSeg: Int,
    aoEscolherAvancarSeg: (Int) -> Unit,
    puloRetrocederSeg: Int,
    aoEscolherRetrocederSeg: (Int) -> Unit,
    aoAbrirQualidade: () -> Unit,
    focoPrimeiro: FocusRequester,
    aoSubirTopo: () -> Unit,
    aoEsquerdaAba: (() -> Unit)?,
    aoFechar: () -> Unit,
    focarAlvo: (FocusRequester) -> Unit,
    estiloLegenda: EstiloLegendaConfig,
    aoMudarEstiloTemporario: (EstiloLegendaConfig) -> Unit,
) {
    val focoLegendaTemp = remember { FocusRequester() }
    val opcoesTemp = estilosTemporariosLegenda(estiloLegenda)
    val indiceTemp = opcoesTemp.indexOfFirst {
        it.estilo == estiloLegenda.estilo && it.tamanho == estiloLegenda.tamanho
    }.coerceAtLeast(0)
    val opcoesPulo = PreferenciasPlayer.opcoesPuloSeg
    val focosAvancar = remember { opcoesPulo.map { FocusRequester() } }
    val focosRetroceder = remember { opcoesPulo.map { FocusRequester() } }
    val info = controleFaixas.infoReproducao

    ItemOpcaoPlayer(
        rotulo = "Qualidade",
        detalheDireita = controleFaixas.qualidadeAtual,
        marcada = false,
        foco = focoPrimeiro,
        tag = "player:config:qualidade",
        aoSubir = aoSubirTopo,
        aoDescer = { focarAlvo(focoLegendaTemp) },
        aoFechar = aoFechar,
        aoClicar = aoAbrirQualidade,
    )

    ItemOpcaoPlayer(
        rotulo = "Legenda só neste episódio",
        detalheDireita = rotuloEstiloLegenda(estiloLegenda),
        marcada = false,
        foco = focoLegendaTemp,
        tag = "player:config:legendaTemp",
        aoSubir = { focarAlvo(focoPrimeiro) },
        aoDescer = { focarAlvo(focosAvancar.first()) },
        aoFechar = aoFechar,
        aoClicar = { aoMudarEstiloTemporario(opcoesTemp[(indiceTemp + 1) % opcoesTemp.size]) },
    )

    Spacer(Modifier.height(4.dp))
    Texto("Pular", Textos.botao.copy(fontSize = 14.sp), Cores.texto72)
    LinhaChipsPulo(
        rotulo = "Avançar",
        opcoes = opcoesPulo,
        selecionado = puloAvancarSeg,
        focos = focosAvancar,
        prefixoTag = "player:config:avancar",
        aoSubir = { focarAlvo(focoLegendaTemp) },
        aoDescer = { focarAlvo(focosRetroceder.first()) },
        aoEsquerdaInicio = aoEsquerdaAba,
        aoFechar = aoFechar,
        aoEscolher = aoEscolherAvancarSeg,
        focarAlvo = focarAlvo,
    )
    LinhaChipsPulo(
        rotulo = "Retroceder",
        opcoes = opcoesPulo,
        selecionado = puloRetrocederSeg,
        focos = focosRetroceder,
        prefixoTag = "player:config:retroceder",
        aoSubir = { focarAlvo(focosAvancar.first()) },
        aoDescer = {},
        aoEsquerdaInicio = aoEsquerdaAba,
        aoFechar = aoFechar,
        aoEscolher = aoEscolherRetrocederSeg,
        focarAlvo = focarAlvo,
    )

    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
    Texto("Informações da reprodução", Textos.botao.copy(fontSize = 14.sp), Cores.texto72)
    LinhaStatPlayer("Resolução", info.resolucao)
    LinhaStatPlayer("Taxa de bits", info.taxaBits)
    LinhaStatPlayer("Codec", info.codec)
    LinhaStatPlayer("Quadros perdidos", info.quadrosPerdidos)
    LinhaStatPlayer("Buffer", info.buffer)
}

@Composable
private fun LinhaChipsPulo(
    rotulo: String,
    opcoes: List<Int>,
    selecionado: Int,
    focos: List<FocusRequester>,
    prefixoTag: String,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerdaInicio: (() -> Unit)?,
    aoFechar: () -> Unit,
    aoEscolher: (Int) -> Unit,
    focarAlvo: (FocusRequester) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(rotulo, Textos.metaDestaque.copy(fontSize = 14.sp), Cores.texto)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            opcoes.forEachIndexed { idx, seg ->
                val ativo = seg == selecionado
                var focado by remember { mutableStateOf(false) }
                val corFundo = when {
                    focado -> Cores.focoFundo
                    ativo -> Color.White.copy(alpha = 0.22f)
                    else -> Color.White.copy(alpha = 0.06f)
                }
                val corTexto = if (focado) Cores.focoTexto else Cores.texto
                Row(
                    Modifier
                        .testTag("$prefixoTag:$seg")
                        .focusRequester(focos[idx])
                        .onPreviewKeyEvent { evento ->
                            if (evento.type == KeyEventType.KeyDown) {
                                when (evento.key) {
                                    Key.DirectionLeft -> {
                                        if (idx > 0) focarAlvo(focos[idx - 1]) else aoEsquerdaInicio?.invoke()
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        if (idx < focos.lastIndex) focarAlvo(focos[idx + 1])
                                        true
                                    }
                                    Key.DirectionUp -> { aoSubir(); true }
                                    Key.DirectionDown -> { aoDescer(); true }
                                    Key.Escape -> { aoFechar(); true }
                                    else -> false
                                }
                            } else false
                        }
                        .aoConfirmar { aoEscolher(seg) }
                        .onFocusChanged { focado = it.isFocused }
                        .clip(CircleShape)
                        .background(corFundo)
                        .focusable()
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Texto(
                        texto = "${seg}s",
                        estilo = Textos.metaDestaque.copy(
                            fontSize = 14.sp,
                            fontWeight = if (ativo || focado) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        cor = corTexto,
                    )
                    if (ativo) {
                        IconeConfirmado(
                            cor = corTexto,
                            modifier = Modifier.size(11.dp).testTag("$prefixoTag:$seg:check"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinhaStatPlayer(rotulo: String, valor: String?) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(rotulo, Textos.metaDestaque.copy(fontSize = 14.sp), Color.White.copy(alpha = 0.60f))
        Texto(
            texto = valor?.takeIf { it.isNotBlank() } ?: "—",
            estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
            cor = Color.White.copy(alpha = 0.88f),
            numerosFixos = true,
        )
    }
}

private fun formatarTempo(segundos: Int): String {
    val s = segundos.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun nomeTeclaDpadOuOk(key: Key): String? = when (key) {
    Key.DirectionUp -> "DPAD_UP"
    Key.DirectionDown -> "DPAD_DOWN"
    Key.DirectionLeft -> "DPAD_LEFT"
    Key.DirectionRight -> "DPAD_RIGHT"
    Key.DirectionCenter -> "DPAD_CENTER"
    Key.Enter -> "ENTER"
    else -> null
}

/** Parte da largura da tela que o texto da legenda usa antes de quebrar (medida contra a captura em PlayerLegendaTest). */
internal const val LARGURA_UTIL_LEGENDA = 0.9f

/** Altura e opacidade do degradê inferior do player (fração da tela; preto). */
internal const val ALTURA_DEGRADE_PLAYER = 0.32f
internal const val PONTO_DEGRADE_PLAYER = 0.35f
internal const val OPACIDADE_MEIO_DEGRADE_PLAYER = 0.66f
internal const val OPACIDADE_BASE_DEGRADE_PLAYER = 0.84f

/**
 * Camada de legenda do player: um SubtitleView próprio, desenhado depois do degradê (a legenda do PlayerView
 * ficaria sob ele e cinza). Com os controles visíveis sobe, em transição curta (imediata com Reduzir movimento),
 * até ficar acima do bloco de títulos. Não mexe na preferência de legenda nem no estilo: só na posição.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CamadaLegenda(
    cues: List<androidx.media3.common.text.Cue>,
    estilo: EstiloLegendaConfig,
    controles: Boolean,
    topoBlocoPx: Float,
    modifier: Modifier = Modifier,
) {
    val contexto = LocalContext.current
    val densidade = androidx.compose.ui.platform.LocalDensity.current
    var alturaPx by remember { mutableIntStateOf(0) }
    val fracaoBase = if (estilo.estilo == EstiloLegenda.Personalizado) estilo.posicao.fracaoBase
    else androidx.media3.ui.SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION
    val folgaPx = with(densidade) { 12.dp.toPx() }
    val alvo = if (controles && topoBlocoPx > 0f && alturaPx > 0) {
        subidaDaLegenda(cues, alturaPx.toFloat(), topoBlocoPx, folgaPx, fracaoBase)
    } else 0f
    val subida by androidx.compose.animation.core.animateFloatAsState(alvo, tweenMov(200), label = "subidaLegenda")
    // Duas views sobrepostas: só a do rodapé sobe; a do topo e do meio (placas, letreiros) fica no lugar.
    val (rodape, fora) = cues.partition { it.noRodape() }
    Box(modifier.fillMaxSize().onSizeChanged { alturaPx = it.height }) {
        AndroidView(
            factory = { ctx -> androidx.media3.ui.SubtitleView(ctx) },
            update = { v ->
                v.aplicarEstiloLegenda(estilo, contexto)
                v.setCues(rodape)
                v.translationY = -subida
            },
            modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
        )
        AndroidView(
            factory = { ctx -> androidx.media3.ui.SubtitleView(ctx) },
            update = { v ->
                v.aplicarEstiloLegenda(estilo, contexto)
                v.setCues(fora)
            },
            modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
        )
    }
}
