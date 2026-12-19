package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalConfiguration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.Canvas as CanvasAndroid
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.composed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.transformations
import coil3.size.Size as TamanhoCoil
import coil3.toBitmap
import coil3.transform.Transformation
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import dev.krunchytv.tv.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class Aba(val rotulo: String) {
    Buscar("Buscar"),
    Inicio("Início"),
    Generos("Gêneros"),
    MinhaArea("Minha área"),
    Ajustes("Ajustes"),
}

@Composable
fun Texto(
    texto: String,
    estilo: TextStyle,
    cor: Color = Cores.texto,
    modifier: Modifier = Modifier,
    maxLinhas: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    aoMedir: ((androidx.compose.ui.text.TextLayoutResult) -> Unit)? = null,
    numerosFixos: Boolean = false,
) {
    // Texto que muda na tela (tempo, contagem): cada dígito numa célula de largura fixa, para não tremer.
    if (numerosFixos && texto.any { it.isDigit() }) {
        TextoNumerico(texto, estilo, cor, modifier)
        return
    }
    Text(
        text = texto,
        modifier = modifier,
        style = estilo,
        color = cor,
        maxLines = maxLinhas,
        overflow = overflow,
        onTextLayout = aoMedir ?: {},
    )
}

/** Cancelamento de verdade (a tela saiu): relança. O tempo esgotado (withTimeout) também é CancellationException, mas é erro. */
internal fun Throwable.cancelamentoDeVerdade(): Boolean =
    this is kotlinx.coroutines.CancellationException && this !is kotlinx.coroutines.TimeoutCancellationException

/** Estado do aro do esqueleto: o contêiner (foco) o liga; o primeiro bloco o desenha. */
class AroCarregando { var visivel by mutableStateOf(false) }

@Composable
fun rememberAroCarregando() = remember { AroCarregando() }

/**
 * Alvo de foco do esqueleto de carregamento (quem não tinha botão fica com o foco aqui, não na pílula de trás).
 * Depois de 500 ms focado e ainda carregando, [aro] liga e o primeiro bloco ([aroNoPrimeiroBloco]) mostra onde
 * está o foco; em carga rápida não pisca.
 */
fun Modifier.alvoDeFocoCarregando(foco: FocusRequester, aro: AroCarregando): Modifier = composed {
    var focado by remember { mutableStateOf(false) }
    LaunchedEffect(focado) {
        aro.visivel = false
        if (focado) { delay(500); aro.visivel = true }
    }
    DisposableEffect(Unit) { onDispose { aro.visivel = false } }
    this.focusRequester(foco)
        .onFocusChanged { focado = it.isFocused }
        .focusable()
        .semantics { if (aro.visivel) stateDescription = "Carregando, foco em destaque" }
}

/** Aro discreto sobre o primeiro bloco do esqueleto, com o mesmo [raio] dele (onde o primeiro item vai surgir). */
fun Modifier.aroNoPrimeiroBloco(aro: AroCarregando, raio: Dp): Modifier = drawWithContent {
    drawContent()
    if (aro.visivel) {
        val tra = 2.dp.toPx()
        drawRoundRect(
            Color.White.copy(alpha = 0.40f),
            topLeft = Offset(tra / 2, tra / 2),
            size = Size(size.width - tra, size.height - tra),
            cornerRadius = CornerRadius((raio.toPx() - tra / 2).coerceAtLeast(0f)),
            style = Stroke(tra),
        )
    }
}

/**
 * R11-2: Esqueleto de carregamento com fundo branco 6% e brilho linear passando da esquerda
 * para a direita em 1,2 s, repetindo. Reaproveitado em todas as telas no lugar dos cartões.
 */
@Composable
fun BlocoEsqueleto(
    modifier: Modifier = Modifier,
    raio: Dp = Formas.cartao,
) {
    // Reduzir movimento: o brilho fica fora do bloco (esqueleto parado).
    val reduzirMovimento = LocalReduzirMovimento.current
    val transicao = rememberInfiniteTransition(label = "shimmerEsqueleto")
    val faseAnimada by transicao.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "faseShimmer",
    )
    val fase = if (reduzirMovimento) -1f else faseAnimada
    val forma = RoundedCornerShape(raio)
    Box(
        modifier
            .clip(forma)
            .background(Color.White.copy(alpha = 0.06f)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inicioX = size.width * (fase - 0.35f)
            val fimX = size.width * (fase + 0.35f)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    startX = inicioX,
                    endX = fimX,
                ),
            )
        }
    }
}

/**
 * R11-2: Componente único de aviso/estado (erro em 2 linhas com botão "Tentar de novo" focado,
 * ou vazio em 1 linha 24 px branco 60%). Sem ícone grande.
 */
@Composable
fun AvisoEstado(
    titulo: String,
    modifier: Modifier = Modifier,
    detalhe: String? = null,
    rotuloBotao: String? = null,
    focoBotao: FocusRequester? = null,
    aoClicarBotao: (() -> Unit)? = null,
    tagBotao: String? = null,
    alinhamento: Alignment = Alignment.Center,
) {
    Box(
        modifier
            .fillMaxSize()
            .padding(horizontal = Formas.margemHorizontal),
        contentAlignment = alinhamento,
    ) {
        Column(
            horizontalAlignment = if (alinhamento == Alignment.Center) Alignment.CenterHorizontally else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (rotuloBotao != null) {
                Texto(
                    texto = titulo,
                    estilo = Textos.tituloFileira.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                    cor = Color.White.copy(alpha = 0.90f),
                )
                if (!detalhe.isNullOrBlank()) {
                    Texto(
                        texto = detalhe,
                        estilo = Textos.metaDestaque.copy(fontSize = 11.sp),
                        cor = Color.White.copy(alpha = 0.60f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                BotaoTV(
                    texto = rotuloBotao,
                    aoClicar = { aoClicarBotao?.invoke() },
                    foco = focoBotao ?: remember { FocusRequester() },
                    testTag = tagBotao,
                )
            } else {
                Texto(
                    texto = titulo,
                    estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                    cor = Color.White.copy(alpha = 0.60f),
                )
            }
        }
    }
}

@Composable
fun Selo(
    texto: String,
    modifier: Modifier = Modifier,
    corFundo: Color = Cores.vidroAtivo,
    corTexto: Color = Cores.texto,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(corFundo)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(texto, Textos.selo, corTexto)
    }
}

@Composable
fun SeloContorno(
    texto: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(texto, Textos.metaDestaque, Color.White.copy(alpha = 0.78f))
    }
}

@Composable
fun BotaoTV(
    texto: String,
    aoClicar: () -> Unit,
    modifier: Modifier = Modifier,
    foco: FocusRequester = remember { FocusRequester() },
    testTag: String? = null,
    aoFocar: (() -> Unit)? = null,
    aoEsquerda: (() -> Unit)? = null,
    larguraMinima: Dp = 190.dp,
    altura: Dp = 33.dp,
) {
    var focado by remember { mutableStateOf(false) }
    val reduzirMovimento = LocalReduzirMovimento.current
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.04f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaBotao",
    )
    Box(
        modifier
            .widthIn(min = larguraMinima)
            .height(altura)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar?.invoke()
            }
            .clip(CircleShape)
            .background(if (focado) Cores.focoFundo else Cores.vidroBotao)
            .then(if (!focado) Modifier.border(1.dp, Cores.bordaVidro, CircleShape) else Modifier)
            .focusable()
            .then(if (aoEsquerda != null) Modifier.aoEsquerda(aoEsquerda) else Modifier)
            .aoConfirmar(aoClicar)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = texto,
            estilo = Textos.botao,
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BotaoCircularTV(
    aoClicar: () -> Unit,
    modifier: Modifier = Modifier,
    foco: FocusRequester = remember { FocusRequester() },
    testTag: String? = null,
    aoFocar: (() -> Unit)? = null,
    tamanho: Dp = 33.dp,
    conteudo: @Composable (cor: Color) -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(
        targetValue = if (focado) 1.04f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaCircular",
    )
    Box(
        modifier
            .size(tamanho)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar?.invoke()
            }
            .clip(CircleShape)
            .background(if (focado) Cores.focoFundo else Cores.vidroBotao)
            .then(if (!focado) Modifier.border(1.dp, Cores.bordaVidro, CircleShape) else Modifier)
            .focusable()
            .aoConfirmar(aoClicar),
        contentAlignment = Alignment.Center,
    ) {
        conteudo(if (focado) Cores.focoTexto else Cores.texto)
    }
}

/**
 * Trata Enter e o OK do controle remoto.
 * R23-2/3: exige um KeyDown novo (repeatCount == 0) neste elemento antes de confirmar no KeyUp,
 * consumindo repetições e soltar órfão vindo de um segurar OK em outra tela ou popup.
 */
fun Modifier.aoConfirmar(acao: () -> Unit): Modifier = composed {
    var viuKeyDown by remember { mutableStateOf(false) }
    this
        .onFocusChanged { if (!it.isFocused) viuKeyDown = false }
        .onPreviewKeyEvent { evento ->
            val ehConfirmar = evento.key == Key.Enter || evento.key == Key.DirectionCenter
            if (!ehConfirmar) return@onPreviewKeyEvent false
            when (evento.type) {
                KeyEventType.KeyDown -> {
                    if (evento.nativeKeyEvent.repeatCount == 0) {
                        viuKeyDown = true
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    if (viuKeyDown) {
                        viuKeyDown = false
                        acao()
                    }
                    true
                }
                else -> false
            }
        }
}

/**
 * R21 A5 / R23-2: Trata toque curto em OK/Enter (KeyUp antes de [duracaoLongaMs]) e pressão longa
 * (segurar OK/Enter por [duracaoLongaMs], padrão 600 ms). Ignora KeyDown repetido e limpa estado
 * ao perder foco para não disparar ação curta ao soltar o botão após abrir popup/tela.
 */
fun Modifier.aoConfirmarOuSegurar(
    duracaoLongaMs: Long = 600L,
    aoCurto: () -> Unit,
    aoLongo: () -> Unit,
): Modifier = composed {
    val escopo = rememberCoroutineScope()
    var jobLongo by remember { mutableStateOf<Job?>(null) }
    var disparouLongo by remember { mutableStateOf(false) }
    var pressionado by remember { mutableStateOf(false) }

    this
        .onFocusChanged { estado ->
            if (!estado.isFocused) {
                jobLongo?.cancel()
                jobLongo = null
                pressionado = false
                disparouLongo = false
            }
        }
        .onPreviewKeyEvent { evento ->
            val ehConfirmar = evento.key == Key.Enter || evento.key == Key.DirectionCenter
            if (!ehConfirmar) return@onPreviewKeyEvent false
            when (evento.type) {
                KeyEventType.KeyDown -> {
                    if (evento.nativeKeyEvent.repeatCount > 0) {
                        return@onPreviewKeyEvent true
                    }
                    if (!pressionado) {
                        pressionado = true
                        disparouLongo = false
                        jobLongo?.cancel()
                        jobLongo = escopo.launch {
                            delay(duracaoLongaMs)
                            disparouLongo = true
                            aoLongo()
                        }
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    jobLongo?.cancel()
                    jobLongo = null
                    val foiCurto = pressionado && !disparouLongo
                    disparouLongo = false
                    pressionado = false
                    if (foiCurto) {
                        aoCurto()
                    }
                    true
                }
                else -> false
            }
        }
}

/** Intercepta a seta para a esquerda no primeiro item de uma linha para abrir o menu lateral. */
fun Modifier.aoEsquerda(acao: () -> Unit): Modifier = this.then(
    Modifier.onPreviewKeyEvent { evento ->
        if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionLeft) {
            acao()
            true
        } else {
            false
        }
    },
)

/** Intercepta a seta para a direita no menu lateral para fechá-lo. */
fun Modifier.aoDireita(acao: () -> Unit): Modifier = this.then(
    Modifier.onPreviewKeyEvent { evento ->
        if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionRight) {
            acao()
            true
        } else {
            false
        }
    },
)

@Composable
fun IconeLupa(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val raio = size.minDimension * 0.3f
        val centro = Offset(size.width * 0.42f, size.height * 0.42f)
        val traco = size.minDimension * 0.12f
        drawCircle(cor, radius = raio, center = centro, style = Stroke(width = traco))
        drawLine(
            cor,
            start = Offset(centro.x + raio * 0.72f, centro.y + raio * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = traco,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun IconeInicio(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val caminho = Path().apply {
            moveTo(w * 0.5f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.48f)
            lineTo(w * 0.76f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.86f)
            lineTo(w * 0.24f, h * 0.48f)
            lineTo(w * 0.12f, h * 0.48f)
            close()
        }
        drawPath(caminho, cor)
    }
}

@Composable
fun IconeGeneros(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val gap = size.minDimension * 0.14f
        val lado = (size.minDimension - gap * 3f) / 2f
        val r = CornerRadius(lado * 0.28f)
        for (linha in 0..1) {
            for (col in 0..1) {
                drawRoundRect(
                    color = cor,
                    topLeft = Offset(gap + col * (lado + gap), gap + linha * (lado + gap)),
                    size = Size(lado, lado),
                    cornerRadius = r,
                )
            }
        }
    }
}

@Composable
fun IconeMinhaArea(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val caminho = Path().apply {
            moveTo(w * 0.24f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.88f)
            lineTo(w * 0.5f, h * 0.68f)
            lineTo(w * 0.24f, h * 0.88f)
            close()
        }
        drawPath(caminho, cor)
    }
}

@Composable
fun IconeAjustes(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val centro = Offset(size.width / 2f, size.height / 2f)
        val raioExterno = size.minDimension * 0.36f
        val raioInterno = size.minDimension * 0.16f
        val traco = size.minDimension * 0.11f
        drawCircle(cor, radius = raioExterno, center = centro, style = Stroke(width = traco))
        drawCircle(cor, radius = raioInterno, center = centro, style = Stroke(width = traco * 0.85f))
        val dentes = 8
        for (i in 0 until dentes) {
            val ang = Math.toRadians(i * 360.0 / dentes)
            val cos = kotlin.math.cos(ang).toFloat()
            val sin = kotlin.math.sin(ang).toFloat()
            drawLine(
                color = cor,
                start = Offset(centro.x + cos * (raioExterno * 0.9f), centro.y + sin * (raioExterno * 0.9f)),
                end = Offset(centro.x + cos * (size.minDimension * 0.47f), centro.y + sin * (size.minDimension * 0.47f)),
                strokeWidth = traco,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
fun IconeAba(aba: Aba, cor: Color, modifier: Modifier = Modifier) {
    when (aba) {
        Aba.Buscar -> IconeLupa(cor, modifier)
        Aba.Inicio -> IconeInicio(cor, modifier)
        Aba.Generos -> IconeGeneros(cor, modifier)
        Aba.MinhaArea -> IconeMinhaArea(cor, modifier)
        Aba.Ajustes -> IconeAjustes(cor, modifier)
    }
}

@Composable
fun IconeMais(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val traco = size.minDimension * 0.12f
        val m = size.minDimension * 0.2f
        drawLine(cor, Offset(size.width / 2f, m), Offset(size.width / 2f, size.height - m), traco, StrokeCap.Round)
        drawLine(cor, Offset(m, size.height / 2f), Offset(size.width - m, size.height / 2f), traco, StrokeCap.Round)
    }
}

@Composable
fun IconeConfirmado(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val traco = size.minDimension * 0.13f
        val caminho = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.52f)
            lineTo(size.width * 0.42f, size.height * 0.74f)
            lineTo(size.width * 0.82f, size.height * 0.28f)
        }
        drawPath(caminho, cor, style = Stroke(traco, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * R21 A6 (pick-ui-library: motion -> updateTransition): morph suave de "+" para "✓"
 * com rotação + crossfade em 250 ms ao adicionar à Minha lista, e o inverso ao remover.
 */
@Composable
fun IconeMinhaListaAnimado(
    naLista: Boolean,
    cor: Color,
    modifier: Modifier = Modifier,
) {
    val reduzirMov = LocalReduzirMovimento.current
    val transicao = updateTransition(targetState = naLista, label = "morphMinhaLista")
    val progresso by transicao.animateFloat(
        transitionSpec = { tweenMov(250, reduzirMov) },
        label = "progressoMorphLista",
    ) { confirmado -> if (confirmado) 1f else 0f }

    Box(
        modifier
            .size(18.dp)
            .testTag(if (naLista) "icone:minhaLista:confirmado" else "icone:minhaLista:mais"),
        contentAlignment = Alignment.Center,
    ) {
        if (progresso < 0.99f) {
            IconeMais(
                cor = cor,
                modifier = Modifier.graphicsLayer {
                    alpha = (1f - progresso).coerceIn(0f, 1f)
                    rotationZ = progresso * 90f
                    val s = 1f - 0.18f * progresso
                    scaleX = s
                    scaleY = s
                },
            )
        }
        if (progresso > 0.01f) {
            IconeConfirmado(
                cor = cor,
                modifier = Modifier.graphicsLayer {
                    alpha = progresso.coerceIn(0f, 1f)
                    rotationZ = -90f * (1f - progresso)
                    val s = 0.82f + 0.18f * progresso
                    scaleX = s
                    scaleY = s
                },
            )
        }
    }
}

/**
 * R21 A6/A5/F1 (pick-ui-library: Sonner -> componente único de aviso):
 * Toast discreto em vidro no canto inferior central, com animação suave de entrada/saída
 * e texto animado (ideia torph -> AnimatedContent).
 */
@Composable
fun AvisoToastTV(
    mensagem: String?,
    modifier: Modifier = Modifier,
) {
    val forma = RoundedCornerShape(999.dp)
    AnimatedVisibility(
        visible = !mensagem.isNullOrBlank(),
        enter = fadeIn(tweenMov(220)) +
            slideInVertically(tweenMov(220)) { it / 2 },
        exit = fadeOut(tweenMov(180)) +
            slideOutVertically(tweenMov(180)) { it / 2 },
        modifier = modifier,
    ) {
        val textoAtual = mensagem.orEmpty()
        Row(
            Modifier
                .testTag("aviso:toast")
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Color.White.copy(alpha = 0.18f), forma)
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconeConfirmado(Cores.texto, Modifier.size(14.dp))
            val reduzirMov = LocalReduzirMovimento.current
            AnimatedContent(
                targetState = textoAtual,
                transitionSpec = {
                    fadeIn(tweenMov(180, reduzirMov)) togetherWith
                        fadeOut(tweenMov(140, reduzirMov))
                },
                label = "textoAvisoToast",
            ) { txt ->
                Texto(
                    texto = txt,
                    estilo = Textos.botao.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    cor = Cores.texto,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * R21 A5: Contrato em memória para estado de episódio/temporada assistido; o Backend liga
 * na etapa 5 sem alterar as telas.
 */
interface RepositorioAssistido {
    fun estaAssistido(episodioId: String): Boolean
    fun marcarEpisodioAssistido(episodioId: String, assistido: Boolean)
    fun temporadaAssistida(episodiosDaTemporada: List<dev.krunchytv.tv.dados.Episodio>): Boolean
    fun marcarTemporadaAssistida(episodiosDaTemporada: List<dev.krunchytv.tv.dados.Episodio>, assistido: Boolean)
}

class RepositorioAssistidoMemoria : RepositorioAssistido {
    private val assistidos = mutableStateMapOf<String, Boolean>()

    override fun estaAssistido(episodioId: String): Boolean = assistidos[episodioId] == true

    override fun marcarEpisodioAssistido(episodioId: String, assistido: Boolean) {
        assistidos[episodioId] = assistido
    }

    override fun temporadaAssistida(episodiosDaTemporada: List<dev.krunchytv.tv.dados.Episodio>): Boolean =
        episodiosDaTemporada.isNotEmpty() && episodiosDaTemporada.all { estaAssistido(it.id) }

    override fun marcarTemporadaAssistida(
        episodiosDaTemporada: List<dev.krunchytv.tv.dados.Episodio>,
        assistido: Boolean,
    ) {
        episodiosDaTemporada.forEach { assistidos[it.id] = assistido }
    }

    fun limpar() {
        assistidos.clear()
    }
}

val LocalRepositorioAssistido = staticCompositionLocalOf<RepositorioAssistido> {
    RepositorioAssistidoMemoria()
}

data class OpcaoPopupVidro(
    val id: String,
    val rotulo: String,
    val aoSelecionar: () -> Unit,
)

/**
 * R21 A5 (pick-ui-library: base-ui -> popover/menu de vidro com lista focável):
 * Popup de vidro translúcido centrado, navegável por Cima/Baixo/OK, fechando com Voltar.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PopupOpcoesVidro(
    titulo: String,
    opcoes: List<OpcaoPopupVidro>,
    focoInicial: FocusRequester,
    aoFechar: () -> Unit,
    subtitulo: String? = null,
    tagPopup: String = "popup:opcoes",
) {
    val progresso = remember { Animatable(0f) }
    val reduzirMov = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    var fechando by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        progresso.animateTo(1f, tweenMov(220, reduzirMov))
    }

    fun sairAnimado(acao: () -> Unit) {
        if (fechando) return
        fechando = true
        escopo.launch {
            progresso.animateTo(0f, tweenMov(160, reduzirMov))
            acao()
        }
    }

    BackHandler(enabled = !fechando) {
        sairAnimado(aoFechar)
    }

    val focos = remember(opcoes) {
        opcoes.mapIndexed { idx, _ -> if (idx == 0) focoInicial else FocusRequester() }
    }
    val forma = RoundedCornerShape(Formas.painel)
    val alturaMaxPopup = (LocalConfiguration.current.screenHeightDp * 0.70f).dp
    val scroll = rememberScrollState()

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f * progresso.value)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = 420.dp, max = 480.dp)
                .heightIn(max = alturaMaxPopup)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    val s = 0.98f + 0.02f * p
                    scaleX = s
                    scaleY = s
                }
                .testTag(tagPopup)
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Color.White.copy(alpha = 0.18f), forma)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Texto(
                texto = titulo,
                estilo = Textos.tituloFileira.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                cor = Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitulo.isNullOrBlank()) {
                Texto(
                    texto = subtitulo,
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                    cor = Cores.texto72,
                    maxLinhas = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = if (scroll.maxValue > 0) 10.dp else 0.dp)
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    opcoes.forEachIndexed { idx, opcao ->
                        var focado by remember { mutableStateOf(false) }
                        var viuKeyDownConfirmar by remember { mutableStateOf(false) }
                        val escala by animateFloatAsState(
                            targetValue = if (focado) 1.03f else 1f,
                            animationSpec = tweenMov(180),
                            label = "escalaOpcaoPopup",
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .graphicsLayer {
                                    scaleX = escala
                                    scaleY = escala
                                }
                                .testTag("$tagPopup:item:${opcao.id}")
                                .focusRequester(focos[idx])
                                .onPreviewKeyEvent { evento ->
                                    if (fechando) return@onPreviewKeyEvent true
                                    val ehConfirmar = evento.key == Key.Enter || evento.key == Key.DirectionCenter
                                    when {
                                        ehConfirmar && evento.type == KeyEventType.KeyDown -> {
                                            // R23-2: ignora repetições (repeatCount > 0) de quem ainda está
                                            // segurando o OK que abriu o popup; só arma com um NOVO toque.
                                            if (evento.nativeKeyEvent.repeatCount == 0) {
                                                viuKeyDownConfirmar = true
                                            }
                                            true
                                        }
                                        ehConfirmar && evento.type == KeyEventType.KeyUp -> {
                                            // Ignora KeyUp órfão de quem estava segurando OK para abrir o popup.
                                            if (viuKeyDownConfirmar) {
                                                viuKeyDownConfirmar = false
                                                sairAnimado { opcao.aoSelecionar() }
                                            }
                                            true
                                        }
                                        evento.type == KeyEventType.KeyDown -> {
                                            when (evento.key) {
                                                Key.DirectionUp -> {
                                                    if (idx > 0) focos[idx - 1].tentarFocar()
                                                    true
                                                }
                                                Key.DirectionDown -> {
                                                    if (idx < focos.lastIndex) focos[idx + 1].tentarFocar()
                                                    true
                                                }
                                                Key.DirectionLeft, Key.DirectionRight -> true
                                                else -> false
                                            }
                                        }
                                        else -> false
                                    }
                                }
                                .onFocusChanged {
                                    focado = it.isFocused
                                    if (!it.isFocused) viuKeyDownConfirmar = false
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.08f))
                                .focusable()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Texto(
                                texto = opcao.rotulo,
                                estilo = Textos.botao.copy(
                                    fontSize = 16.sp,
                                    fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                cor = if (focado) Cores.focoTexto else Cores.texto,
                                maxLinhas = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                BarraRolagemFina(
                    scroll = scroll,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

const val URL_GITHUB_MANTENEDOR = "https://github.com/LimaEdu-7x"

/**
 * R23-5: Ícone monocromático genérico de código/repositório ("</>") para link do GitHub,
 * sem depender de asset proprietário nem biblioteca externa de ícones.
 */
@Composable
fun IconeCodigoGitHub(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val traco = size.minDimension * 0.13f
        val esq = Path().apply {
            moveTo(w * 0.34f, h * 0.24f)
            lineTo(w * 0.12f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.76f)
        }
        val dir = Path().apply {
            moveTo(w * 0.66f, h * 0.24f)
            lineTo(w * 0.88f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.76f)
        }
        val estilo = Stroke(width = traco, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(esq, cor, style = estilo)
        drawPath(dir, cor, style = estilo)
        drawLine(
            color = cor,
            start = Offset(w * 0.56f, h * 0.18f),
            end = Offset(w * 0.44f, h * 0.82f),
            strokeWidth = traco,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * R23-5: Gera um bitmap de QR code localmente no app usando ZXing Core (Apache License 2.0).
 * Sem rede nem imagem baixada.
 */
internal fun gerarBitmapQrCode(conteudo: String, tamanhoPx: Int = 240): ImageBitmap {
    val hints = mapOf(
        EncodeHintType.MARGIN to 1,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    )
    val matriz = QRCodeWriter().encode(conteudo, BarcodeFormat.QR_CODE, tamanhoPx, tamanhoPx, hints)
    val w = matriz.width
    val h = matriz.height
    val pixels = IntArray(w * h)
    val preto = android.graphics.Color.BLACK
    val branco = android.graphics.Color.WHITE
    for (y in 0 until h) {
        val linha = y * w
        for (x in 0 until w) {
            pixels[linha + x] = if (matriz.get(x, y)) preto else branco
        }
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    return bmp.asImageBitmap()
}

/**
 * R23-5: Botão em pílula com ícone de código + "GitHub" para abrir o popup com link e QR code.
 */
@Composable
fun BotaoGitHubMantenedor(
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoClicar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focado by remember { mutableStateOf(false) }
    val reduzirMovimento = LocalReduzirMovimento.current
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.04f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 160, easing = CurvaMovimento),
        label = "escalaBotaoGithub",
    )
    Row(
        modifier
            .height(32.dp)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionLeft -> { aoEsquerda(); true }
                        Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoClicar)
            .clip(CircleShape)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.10f))
            .then(
                if (focado) Modifier.border(2.dp, Color.White, CircleShape)
                else Modifier.border(1.dp, Cores.bordaVidro, CircleShape),
            )
            .focusable()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        IconeCodigoGitHub(
            cor = if (focado) Cores.focoTexto else Cores.texto,
            modifier = Modifier.size(14.dp),
        )
        Texto(
            texto = "GitHub",
            estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
        )
    }
}

/**
 * R23-5: Popup de vidro com o link do mantenedor (https://github.com/LimaEdu-7x) e QR code gerado
 * localmente com ZXing Core (Apache 2.0). Focus trap completo; Voltar ou OK em Fechar devolve foco.
 */
@Composable
fun PopupGitHubMantenedor(
    focoInicial: FocusRequester,
    aoFechar: () -> Unit,
    url: String = URL_GITHUB_MANTENEDOR,
) {
    val reduzirMovimento = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val progresso = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }
    LaunchedEffect(reduzirMovimento) {
        if (reduzirMovimento) {
            progresso.snapTo(1f)
        } else {
            progresso.animateTo(1f, tween(200, easing = CurvaMovimento))
        }
    }
    fun sair() {
        if (fechando) return
        fechando = true
        escopo.launch {
            if (!reduzirMovimento) {
                progresso.animateTo(0f, tween(160, easing = CurvaMovimento))
            }
            aoFechar()
        }
    }
    BackHandler(enabled = !fechando) { sair() }
    val qrBitmap = remember(url) { gerarBitmapQrCode(url, tamanhoPx = 220) }
    val forma = RoundedCornerShape(Formas.painel)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * progresso.value)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(380.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    val s = if (reduzirMovimento) 1f else if (fechando) 0.98f + 0.02f * p else 0.96f + 0.04f * p
                    scaleX = s
                    scaleY = s
                }
                .testTag("popup:github")
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Color.White.copy(alpha = 0.18f), forma)
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconeCodigoGitHub(Cores.texto, Modifier.size(18.dp))
                Texto(
                    texto = "Mantido por LimaEdu-7x",
                    estilo = Textos.tituloFileira.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    cor = Cores.texto,
                )
            }
            Texto(
                texto = url,
                estilo = Textos.botao.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                cor = Color(0xFF9AC8FF),
                modifier = Modifier.testTag("popup:github:link"),
            )
            Box(
                Modifier
                    .size(168.dp)
                    .testTag("popup:github:qrcode")
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        image = qrBitmap,
                        dstSize = IntSize(
                            size.width.roundToInt().coerceAtLeast(1),
                            size.height.roundToInt().coerceAtLeast(1),
                        ),
                        filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
                    )
                }
            }
            Texto(
                texto = "Escaneie o QR code para acessar o perfil no GitHub",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = Cores.texto72,
            )
            BotaoTV(
                texto = "Fechar",
                aoClicar = { sair() },
                foco = focoInicial,
                testTag = "popup:github:fechar",
                larguraMinima = 148.dp,
                altura = 34.dp,
                modifier = Modifier.onPreviewKeyEvent { evento ->
                    if (fechando) return@onPreviewKeyEvent true
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp, Key.DirectionDown,
                            Key.DirectionLeft, Key.DirectionRight,
                            -> true
                            Key.Back, Key.Escape -> { sair(); true }
                            else -> false
                        }
                    } else false
                },
            )
        }
    }
}

@Composable
fun IconeInfo(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val traco = size.minDimension * 0.11f
        drawCircle(cor, radius = size.minDimension * 0.42f, style = Stroke(traco))
        drawCircle(cor, radius = traco * 0.65f, center = Offset(size.width / 2f, size.height * 0.31f))
        drawLine(
            cor,
            start = Offset(size.width / 2f, size.height * 0.46f),
            end = Offset(size.width / 2f, size.height * 0.72f),
            strokeWidth = traco,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
fun IconeSetaDireita(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(16.dp)) {
        val traco = size.minDimension * 0.14f
        val caminho = Path().apply {
            moveTo(size.width * 0.36f, size.height * 0.22f)
            lineTo(size.width * 0.68f, size.height * 0.5f)
            lineTo(size.width * 0.36f, size.height * 0.78f)
        }
        drawPath(caminho, cor, style = Stroke(traco, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun IconeSetaEsquerda(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp)) {
        val traco = size.minDimension * 0.14f
        val caminho = Path().apply {
            moveTo(size.width * 0.64f, size.height * 0.22f)
            lineTo(size.width * 0.32f, size.height * 0.5f)
            lineTo(size.width * 0.64f, size.height * 0.78f)
        }
        drawPath(caminho, cor, style = Stroke(traco, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun IconeReproduzir(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(10.dp)) {
        val caminho = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.12f)
            lineTo(size.width * 0.90f, size.height * 0.5f)
            lineTo(size.width * 0.18f, size.height * 0.88f)
            close()
        }
        drawPath(caminho, cor)
    }
}

@Composable
fun PilulaMenuLateral(
    abaAtiva: Aba,
    modifier: Modifier = Modifier,
    foco: FocusRequester = remember { FocusRequester() },
    aoFocar: () -> Unit = {},
    aoAbrirMenu: () -> Unit = {},
    aoSair: () -> Unit = {},
    compacta: Boolean = false,
) {
    var focado by remember { mutableStateOf(false) }
    val reduzirMovimento = LocalReduzirMovimento.current
    val perfilAtual = LocalPerfilAtual.current
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.04f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaPilula",
    )
    // Ajustes 5 (P4): cor de fundo FIXA (o fosco do Ajustes 4 saiu); só o foco a deixa branca.
    val corFundo = if (focado) Cores.focoFundo else Cores.pilulaNeutra
    val corConteudo = if (focado) Cores.focoTexto else Cores.texto
    val corSeta = if (focado) Cores.focoTexto else Cores.texto72
    Row(
        modifier
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .testTag("menu:pilula")
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(CircleShape)
            .background(corFundo)
            .then(if (!focado) Modifier.border(1.dp, Cores.bordaVidro, CircleShape) else Modifier)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionLeft -> {
                            aoAbrirMenu()
                            true
                        }
                        Key.DirectionDown, Key.DirectionRight -> {
                            aoSair()
                            true
                        }
                        Key.DirectionUp -> true
                        else -> false
                    }
                } else {
                    false
                }
            }
            .aoConfirmar(aoAbrirMenu)
            .focusable()
            .padding(start = 10.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconeSetaEsquerda(corSeta)
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (focado) Cores.focoTexto.copy(alpha = 0.12f) else Cores.vidroAtivo),
            contentAlignment = Alignment.Center,
        ) {
            IconeAba(abaAtiva, corConteudo, Modifier.size(14.dp))
        }
        if (!compacta) {
            Texto(abaAtiva.rotulo, Textos.botao, corConteudo)
            Box(
                Modifier
                    .width(1.dp)
                    .height(14.dp)
                    .background(if (focado) Cores.focoTexto.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.18f)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("menu:pilula:perfil"),
            ) {
                AvatarPerfil(perfil = perfilAtual, tamanho = 20.dp)
                Texto(
                    texto = perfilAtual.nome,
                    estilo = Textos.metaDestaque.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    cor = if (focado) Cores.focoTexto else Cores.texto72,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun PainelMenuLateral(
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoFechar: () -> Unit,
    focoAbaAtiva: FocusRequester,
    aoMudarFocoAba: (Aba) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formatoHora = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    var hora by remember { mutableStateOf(formatoHora.format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            val agora = System.currentTimeMillis()
            delay(60_000L - (agora % 60_000L))
            hora = formatoHora.format(Date())
        }
    }
    val forma = RoundedCornerShape(16.dp)
    Box(
        modifier
            .width(193.dp)
            .testTag("menu:painel")
            .clip(forma),
    ) {
        // Cor fixa, a mesma da pílula; nada da arte de trás.
        Box(Modifier.matchParentSize().background(Cores.pilulaNeutra))
        Column(
            Modifier
                .fillMaxWidth()
                .border(1.dp, Color.White.copy(alpha = 0.14f), forma)
                .padding(start = 15.dp, end = 15.dp, top = 6.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        val perfilAtual = LocalPerfilAtual.current
        val aoAbrirPerfil = LocalAbrirEscolherPerfil.current
        val focoPerfilMenu = remember { FocusRequester() }
        val focosAbasMenu = remember(focoAbaAtiva, abaAtiva) {
            Aba.entries.associateWith { aba ->
                if (aba == abaAtiva) focoAbaAtiva else FocusRequester()
            }
        }
        var perfilMenuFocado by remember { mutableStateOf(false) }

        // Topo: avatar redondo + nome do perfil (focável para trocar perfil) + hora à direita.
        Row(
            Modifier
                .fillMaxWidth()
                .height(46.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .testTag("menu:perfil")
                    .focusRequester(focoPerfilMenu)
                    .onFocusChanged { perfilMenuFocado = it.isFocused }
                    .onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionDown -> {
                                    focosAbasMenu.getValue(Aba.entries.first()).tentarFocar()
                                    true
                                }
                                Key.DirectionUp -> true
                                Key.DirectionRight -> {
                                    aoFechar()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
                    .aoConfirmar {
                        aoFechar()
                        aoAbrirPerfil()
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (perfilMenuFocado) Cores.focoFundo else Color.Transparent)
                    .focusable()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AvatarPerfil(perfil = perfilAtual, tamanho = 30.dp)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Texto(
                        texto = perfilAtual.nome,
                        estilo = Textos.botao.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
                        cor = if (perfilMenuFocado) Cores.focoTexto else Cores.texto,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Texto(
                        texto = "Trocar perfil",
                        estilo = Textos.metaDestaque.copy(fontSize = 9.5.sp),
                        cor = if (perfilMenuFocado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto60,
                        maxLinhas = 1,
                    )
                }
            }
            Texto(hora, Textos.metaDestaque.copy(fontSize = 12.sp), Cores.texto72)
        }

        Spacer(Modifier.height(22.dp))

        // Itens: 320x66 px (160x33 dp), passo 76 px (38 dp -> vão 5 dp).
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Aba.entries.forEachIndexed { idx, aba ->
                ItemMenuLateral(
                    aba = aba,
                    ativo = aba == abaAtiva,
                    foco = focosAbasMenu.getValue(aba),
                    aoFocar = { aoMudarFocoAba(aba) },
                    aoFechar = aoFechar,
                    aoSubirDoPrimeiro = if (idx == 0) {
                        { focoPerfilMenu.tentarFocar() }
                    } else {
                        null
                    },
                    aoClicar = {
                        // R21 B2: escolher a aba em que já se está também chama aoEscolherAba
                        // para voltar ao topo dela (rolagem ao início + foco no banner/1º item).
                        aoEscolherAba(aba)
                    },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Texto(
            "v${BuildConfig.VERSION_NAME}",
            Textos.metaDestaque.copy(fontSize = 9.sp),
            Color.White.copy(alpha = 0.40f),
            modifier = Modifier
                .align(Alignment.Start)
                .padding(horizontal = 6.dp),
        )
        }
    }
}

@Composable
private fun ItemMenuLateral(
    aba: Aba,
    ativo: Boolean,
    foco: FocusRequester,
    aoFocar: () -> Unit,
    aoFechar: () -> Unit,
    aoClicar: () -> Unit,
    aoSubirDoPrimeiro: (() -> Unit)? = null,
) {
    var focado by remember { mutableStateOf(false) }
    val reduzirMovimento = LocalReduzirMovimento.current
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.03f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaItemMenu",
    )
    val corFundo = when {
        focado -> Cores.focoFundo
        ativo -> Color.White.copy(alpha = 0.15f)
        else -> Color.Transparent
    }
    val corConteudo = when {
        focado -> Cores.focoTexto
        ativo -> Cores.texto
        else -> Color.White.copy(alpha = 0.78f)
    }
    Row(
        Modifier
            .width(160.dp)
            .height(33.dp)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .testTag("menu:${aba.name}")
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(CircleShape)
            .background(corFundo)
            .then(
                if (aoSubirDoPrimeiro != null) {
                    Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionUp) {
                            aoSubirDoPrimeiro()
                            true
                        } else false
                    }
                } else {
                    Modifier
                },
            )
            .aoDireita(aoFechar)
            .aoConfirmar(aoClicar)
            .focusable()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IconeAba(aba, corConteudo, Modifier.size(16.dp))
        Texto(
            aba.rotulo,
            Textos.botao.copy(
                fontSize = 13.sp,
                fontWeight = if (focado || ativo) FontWeight.SemiBold else FontWeight.Medium,
            ),
            corConteudo,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Chassi(
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    menuAberto: Boolean,
    aoFecharMenu: () -> Unit,
    focoAbaAtiva: FocusRequester,
    modifier: Modifier = Modifier,
    focoPilula: FocusRequester = remember { FocusRequester() },
    aoFocarPilula: () -> Unit = {},
    aoAbrirMenu: () -> Unit = {},
    aoSairPilula: () -> Unit = {},
    pilulaVisivel: () -> Boolean = { true },
    pilulaFocavel: () -> Boolean = { true },
    veuTopoVisivel: () -> Boolean = { false },
    aoMudarFocoAba: (Aba) -> Unit = {},
    pilulaCompacta: Boolean = abaAtiva != Aba.Inicio,
    tituloTopoSobreVeu: (@Composable BoxScope.() -> Unit)? = null,
    conteudo: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(Cores.fundo)) {
        Box(
            Modifier
                .fillMaxSize()
                // Com o menu aberto, nada da tela recebe foco (nem descendentes): o foco que escapa
                // quando a pílula some rolaria o conteúdo por baixo.
                .focusProperties { canFocus = !menuAberto }
                // O grupo só existe com o menu aberto: fixo, ele atrapalhava a volta do foco dos popups.
                .then(
                    if (menuAberto) {
                        Modifier.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()
                    } else {
                        Modifier
                    },
                ),
        ) {
            conteudo()
        }
        // R20 A2: mantém o véu montado com alpha em graphicsLayer (sem entrar/sair da composição
        // no 1º quadro da descida banner -> Continuar assistindo).
        val veuVisivel = veuTopoVisivel()
        val alfaVeuState = animateFloatAsState(
            targetValue = if (veuVisivel) 1f else 0f,
            animationSpec = tweenMov(240),
            label = "alfaVeuTopo",
        )
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(110.dp)
                .graphicsLayer { alpha = alfaVeuState.value }
                .then(if (veuVisivel) Modifier.testTag("menu:veuTopo") else Modifier)
                .background(
                    Brush.verticalGradient(
                        0f to Cores.fundo,
                        0.64f to Cores.fundo,
                        1f to Color.Transparent,
                    ),
                ),
        )
        // R20 B1: título do topo (ex.: Página do Anime) desenhado ACIMA do degradê de topo.
        tituloTopoSobreVeu?.invoke(this)
        // R23-7: animação suave (escala a partir do canto superior esquerdo + fade ~300 ms
        // com CurvaMovimento) ao abrir e fechar a pílula/menu, sem salto de layout;
        // Reduzir movimento (Ajustes) encurta a duração.
        val reduzirMovimento = LocalReduzirMovimento.current
        val duracaoAbrirMenu = if (reduzirMovimento) 90 else 300
        val duracaoFecharMenu = if (reduzirMovimento) 80 else 260
        AnimatedVisibility(
            visible = !menuAberto && pilulaVisivel(),
            enter = fadeIn(tween(duracaoAbrirMenu, easing = CurvaMovimento)) +
                scaleIn(
                    animationSpec = tween(duracaoAbrirMenu, easing = CurvaMovimento),
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(0f, 0f),
                ),
            exit = fadeOut(tween(duracaoFecharMenu, easing = CurvaMovimento)) +
                scaleOut(
                    animationSpec = tween(duracaoFecharMenu, easing = CurvaMovimento),
                    targetScale = 0.92f,
                    transformOrigin = TransformOrigin(0f, 0f),
                ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = 24.dp)
                .focusProperties { canFocus = !menuAberto && pilulaVisivel() && pilulaFocavel() },
        ) {
            PilulaMenuLateral(
                abaAtiva = abaAtiva,
                foco = focoPilula,
                aoFocar = aoFocarPilula,
                aoAbrirMenu = aoAbrirMenu,
                aoSair = aoSairPilula,
                compacta = pilulaCompacta,
            )
        }
        AnimatedVisibility(
            visible = menuAberto,
            enter = fadeIn(tween(duracaoAbrirMenu, easing = CurvaMovimento)),
            exit = fadeOut(tween(duracaoFecharMenu, easing = CurvaMovimento)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
        }
        AnimatedVisibility(
            visible = menuAberto,
            enter = fadeIn(tween(duracaoAbrirMenu, easing = CurvaMovimento)) +
                scaleIn(
                    animationSpec = tween(duracaoAbrirMenu, easing = CurvaMovimento),
                    initialScale = 0.86f,
                    transformOrigin = TransformOrigin(0f, 0f),
                ),
            exit = fadeOut(tween(duracaoFecharMenu, easing = CurvaMovimento)) +
                scaleOut(
                    animationSpec = tween(duracaoFecharMenu, easing = CurvaMovimento),
                    targetScale = 0.86f,
                    transformOrigin = TransformOrigin(0f, 0f),
                ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 12.dp)
                .focusProperties { canFocus = menuAberto },
        ) {
            PainelMenuLateral(
                abaAtiva = abaAtiva,
                aoEscolherAba = aoEscolherAba,
                aoFechar = aoFecharMenu,
                focoAbaAtiva = focoAbaAtiva,
                aoMudarFocoAba = aoMudarFocoAba,
            )
        }
    }
}

/** Chave interna de teste para confirmar qual arte foi desenhada, sem expor ao leitor de tela. */
val ChaveArteDestaque = SemanticsPropertyKey<String>("ArteDestaqueUrl")

/** Folga para o cache responder antes de a arte antiga começar a sair. */
private const val FOLGA_CACHE_ARTE_MS = 100L

private class ArtePronta(val pedida: String, val usada: String, val imagem: ImageBitmap?)

/**
 * Arte em tela cheia do destaque: um único desenho opaco por quadro, com os degradês
 * de legibilidade (base e canto inferior esquerdo) já misturados no bitmap via Coil
 * Transformation. Durante a troca de destaque, no máximo duas camadas (450 ms).
 */
@Composable
fun ArteDestaque(
    url: String?,
    urlProximo: String?,
    altura: Dp,
    /** Arte a usar se [url] (sem logo, montada sem conferir) der 404; o título é texto, então só vale sem logo. */
    urlReserva: String? = null,
    urlReservaProximo: String? = null,
    modifier: Modifier = Modifier,
    deslocamentoY: () -> Int = { 0 },
    alturaVisivelPx: () -> Int = { Int.MAX_VALUE },
    aoProximaPronta: (String) -> Unit = {},
) {
    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current
    val larguraPx = with(densidade) { configuracao.screenWidthDp.dp.roundToPx().coerceAtLeast(1) }
    val alturaPx = with(densidade) { altura.roundToPx().coerceAtLeast(1) }

    val contexto = LocalContext.current
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }

    // Duas camadas no máximo: A (o que está na tela) e B (a que entra por cima).
    var camadaA by remember { mutableStateOf<ImageBitmap?>(null) }
    var camadaB by remember { mutableStateOf<ImageBitmap?>(null) }
    var urlExibida by remember { mutableStateOf<String?>(null) }
    // Url pedida (não a reserva) de cada camada.
    var donaA by remember { mutableStateOf<String?>(null) }
    var donaB by remember { mutableStateOf<String?>(null) }
    var usadaB by remember { mutableStateOf<String?>(null) }
    var jaMostrou by remember { mutableStateOf(false) }
    val alfaA = remember { Animatable(1f) }
    val alfa = remember { Animatable(0f) }
    val reduzirMov = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val saida = remember { arrayOfNulls<Job>(1) }
    // Arte do vizinho já pronta: texto e arte trocam juntos (1 bitmap de tela cheia, ~8 MB).
    val proxima = remember { arrayOfNulls<ArtePronta>(1) }
    // Arte sem logo que não existe: não pede o 404 de novo a cada volta.
    val semArte = remember { mutableSetOf<String>() }
    val aoPronta by rememberUpdatedState(aoProximaPronta)

    suspend fun carregar(endereco: String, reserva: String?): ArtePronta {
        suspend fun tentar(u: String, semLogo: Boolean): ImageBitmap? = try {
            val res = carregador.execute(pedidoArteDestaque(contexto, u, larguraPx, alturaPx, semLogo))
            (res as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            null
        }
        if (endereco !in semArte) {
            tentar(endereco, semLogo = reserva != null)?.let { return ArtePronta(endereco, endereco, it) }
        }
        // 404 na arte sem logo: cai na arte atual na mesma carga.
        val daReserva = reserva?.let { tentar(it, semLogo = false) }
        if (daReserva != null) semArte += endereco
        return ArtePronta(endereco, reserva ?: endereco, daReserva)
    }

    // A antiga sai para o fundo liso. Uma saída só: toques seguidos não a reiniciam.
    fun tirarAntiga(espera: Long) {
        if (camadaA == null || saida[0]?.isActive == true) return
        saida[0] = escopo.launch {
            delay(espera)
            alfaA.animateTo(0f, tweenMov(150, reduzirMov))
            camadaA = null
            donaA = null
            urlExibida = null
        }
    }

    // Declarado antes do pré-carregamento: lê a arte pronta antes de ela ser trocada pela do próximo.
    LaunchedEffect(url, urlReserva, larguraPx, alturaPx) {
        // Cruzamento interrompido: a que entrava continua do mesmo ponto como camada de baixo.
        camadaB?.let {
            camadaA = it
            donaA = donaB
            urlExibida = usadaB
            alfaA.snapTo(alfa.value)
            camadaB = null
        }
        val pronta = proxima[0]?.takeIf { it.pedida == url }
        val carga = pronta ?: url?.let {
            if (it != donaA) tirarAntiga(FOLGA_CACHE_ARTE_MS)
            carregar(it, urlReserva)
        }
        saida[0]?.cancel()
        val novo = carga?.imagem
        when {
            // Sem arte (ou as duas falharam): fundo liso, nunca a arte do destaque anterior.
            novo == null -> if (donaA != url || url == null) tirarAntiga(0L)
            !jaMostrou || donaA == url -> {
                camadaA = novo
                alfaA.snapTo(1f)
                donaA = url
                urlExibida = carga.usada
                jaMostrou = true
            }
            else -> {
                alfa.snapTo(0f)
                camadaB = novo
                donaB = url
                usadaB = carga.usada
                alfa.animateTo(1f, tweenMov(600, reduzirMov))
                camadaA = novo
                alfaA.snapTo(1f)
                camadaB = null
                donaA = url
                urlExibida = carga.usada
            }
        }
    }

    // Pré-carrega somente a arte do destaque vizinho e avisa quando decidida (pronta ou falhou).
    LaunchedEffect(urlProximo, larguraPx, alturaPx) {
        if (urlProximo == null) return@LaunchedEffect
        if (urlProximo != url) proxima[0] = carregar(urlProximo, urlReservaProximo)
        aoPronta(urlProximo)
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(altura)
            .graphicsLayer {
                val alturaTotal = size.height.roundToInt()
                val scrollY = deslocamentoY().coerceIn(0, alturaTotal)
                val visivel = alturaVisivelPx().coerceIn(0, alturaTotal - scrollY)
                translationY = -scrollY.toFloat()
                alpha = if (visivel <= 0) 0f else 1f
            }
            .testTag("destaque:arte")
            .semantics { this[ChaveArteDestaque] = urlExibida ?: "" },
    ) {
        val larguraDst = size.width.roundToInt()
        val alturaDstTotal = size.height.roundToInt()
        if (larguraDst <= 0 || alturaDstTotal <= 0) return@Canvas
        // R15-1: não desenha a arte do destaque quando o banner estiver fora da tela,
        // e desenha apenas a faixa visível quando parcialmente rolado.
        val scrollY = deslocamentoY().coerceIn(0, alturaDstTotal)
        val visivel = alturaVisivelPx().coerceIn(0, alturaDstTotal - scrollY)
        if (visivel <= 0) return@Canvas
        contadorDesenhoArteDestaque++
        val a = camadaA
        val b = camadaB
        if (a == null || alfaA.value < 1f) {
            drawRect(Cores.fundo, topLeft = Offset(0f, scrollY.toFloat()), size = Size(size.width, visivel.toFloat()))
        }
        if (a != null || b != null) {
            fun desenharFaixaVisivel(img: ImageBitmap, opacidade: Float) {
                val srcY = ((scrollY.toFloat() / alturaDstTotal) * img.height).roundToInt()
                    .coerceIn(0, (img.height - 1).coerceAtLeast(0))
                val srcH = ((visivel.toFloat() / alturaDstTotal) * img.height).roundToInt()
                    .coerceIn(1, (img.height - srcY).coerceAtLeast(1))
                drawImage(
                    image = img,
                    srcOffset = IntOffset(0, srcY),
                    srcSize = IntSize(img.width, srcH),
                    dstOffset = IntOffset(0, scrollY),
                    dstSize = IntSize(larguraDst, visivel),
                    alpha = opacidade,
                )
            }
            a?.let { desenharFaixaVisivel(it, alfaA.value) }
            b?.let { desenharFaixaVisivel(it, alfa.value) }
        }
    }
}

private fun pedidoArteDestaque(
    contexto: android.content.Context,
    endereco: String,
    largura: Int,
    altura: Int,
    semLogo: Boolean = false,
): ImageRequest = ImageRequest.Builder(contexto)
    .data(endereco)
    .size(largura, altura)
    // Sem allowHardware(false): a saída é HARDWARE e o Coil recusaria o próprio cache de memória.
    .bitmapConfig(Bitmap.Config.ARGB_8888)
    .transformations(ArteDestaqueTransformation(Cores.fundo, largura, altura, semLogo))
    .build()

/**
 * Arte sem logo: os personagens ficam no centro da imagem e o título (texto) vai à esquerda. Amplia
 * 10% e ancora à esquerda, o que empurra o centro da cena para a direita, longe do texto.
 */
internal const val AMPLIACAO_ARTE_SEM_LOGO = 1.10f

/**
 * Mistura pronta da arte do destaque em um bitmap opaco de tela cheia: arte 16:9 em Crop
 * mantendo metade superior e lado direito nas cores originais, com escurecimento apenas no
 * canto inferior esquerdo (atrás do bloco de texto até 340 dp) e na base.
 */
internal class ArteDestaqueTransformation(
    private val corFundo: Color,
    private val largura: Int,
    private val altura: Int,
    private val semLogo: Boolean = false,
) : Transformation() {
    override val cacheKey: String = "arteDestaqueV11:${corFundo.value}:$largura:$altura:$semLogo"

    override suspend fun transform(input: Bitmap, size: TamanhoCoil): Bitmap {
        val saida = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val tela = CanvasAndroid(saida)
        val fundoArgb = corFundo.toArgb()
        tela.drawColor(fundoArgb)

        val escala = max(largura / input.width.toFloat(), altura / input.height.toFloat()) *
            (if (semLogo) AMPLIACAO_ARTE_SEM_LOGO else 1f)
        val matriz = Matrix()
        matriz.setScale(escala, escala)
        matriz.postTranslate(
            if (semLogo) 0f else (largura - input.width * escala) / 2f,
            (altura - input.height * escala) * 0.25f,
        )
        tela.drawBitmap(input, matriz, Paint(Paint.FILTER_BITMAP_FLAG))

        val escuro = Color(0xFF101116)

        // Degradê linear vindo da borda esquerda em curva suave (sem forma oval nem degraus),
        // garantindo contraste mesmo quando a arte wide traz logo embutido à esquerda e
        // preservando o lado direito com as cores originais.
        val lateralEsquerda = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, largura * 0.64f, 0f,
                intArrayOf(
                    escuro.copy(alpha = 0.92f).toArgb(),
                    escuro.copy(alpha = 0.89f).toArgb(),
                    escuro.copy(alpha = 0.84f).toArgb(),
                    escuro.copy(alpha = 0.76f).toArgb(),
                    escuro.copy(alpha = 0.58f).toArgb(),
                    escuro.copy(alpha = 0.34f).toArgb(),
                    escuro.copy(alpha = 0.14f).toArgb(),
                    Color.Transparent.toArgb(),
                ),
                floatArrayOf(0f, 0.22f, 0.42f, 0.62f, 0.74f, 0.84f, 0.92f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        tela.drawRect(0f, 0f, largura.toFloat(), altura.toFloat(), lateralEsquerda)

        // Degradê linear subindo da base em curva suave, deixando a arte ir até a borda inferior
        // por trás da 1ª fileira com contraste para os pontos e o título da fileira.
        val base = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, altura * 0.50f, 0f, altura.toFloat(),
                intArrayOf(
                    Color.Transparent.toArgb(),
                    escuro.copy(alpha = 0.08f).toArgb(),
                    escuro.copy(alpha = 0.20f).toArgb(),
                    escuro.copy(alpha = 0.38f).toArgb(),
                    escuro.copy(alpha = 0.58f).toArgb(),
                    escuro.copy(alpha = 0.74f).toArgb(),
                    escuro.copy(alpha = 0.84f).toArgb(),
                ),
                floatArrayOf(0f, 0.18f, 0.36f, 0.54f, 0.72f, 0.88f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        tela.drawRect(0f, altura * 0.50f, largura.toFloat(), altura.toFloat(), base)

        // Desfoque pronto no bitmap nos últimos ~140 dp (26% da altura de 540 dp) e dissolução
        // suave até #16171C, eliminando qualquer corte seco sem desfoque em tempo real.
        val faixaDesfoque = (altura * (140f / 540f)).roundToInt().coerceIn(1, altura)
        val inicioFaixa = altura - faixaDesfoque
        val recorte = Bitmap.createBitmap(saida, 0, inicioFaixa, largura, faixaDesfoque)
        val pequenoW = (largura / 14).coerceAtLeast(8)
        val pequenoH = (faixaDesfoque / 14).coerceAtLeast(4)
        val reduzido = Bitmap.createScaledBitmap(recorte, pequenoW, pequenoH, true)
        val desfocado = Bitmap.createScaledBitmap(reduzido, largura, faixaDesfoque, true)
        recorte.recycle()
        reduzido.recycle()

        // Aplica máscara de alpha progressiva no bitmap desfocado para fundir sem linha visível.
        val camadaDesfoque = Bitmap.createBitmap(largura, faixaDesfoque, Bitmap.Config.ARGB_8888)
        val cDesf = CanvasAndroid(camadaDesfoque)
        cDesf.drawBitmap(desfocado, 0f, 0f, null)
        desfocado.recycle()
        val mascara = Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            shader = LinearGradient(
                0f, 0f, 0f, faixaDesfoque.toFloat(),
                intArrayOf(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.argb(180, 0, 0, 0),
                    android.graphics.Color.BLACK,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        cDesf.drawRect(0f, 0f, largura.toFloat(), faixaDesfoque.toFloat(), mascara)
        tela.drawBitmap(camadaDesfoque, 0f, inicioFaixa.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
        camadaDesfoque.recycle()

        // Dissolução final até a cor exata do fundo (#16171C) nos últimos 140 dp.
        val dissolucaoFundo = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, inicioFaixa.toFloat(), 0f, altura.toFloat(),
                intArrayOf(
                    Color.Transparent.toArgb(),
                    corFundo.copy(alpha = 0.42f).toArgb(),
                    corFundo.copy(alpha = 0.82f).toArgb(),
                    fundoArgb,
                ),
                floatArrayOf(0f, 0.45f, 0.80f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        tela.drawRect(0f, inicioFaixa.toFloat(), largura.toFloat(), altura.toFloat(), dissolucaoFundo)

        // Converte para HARDWARE fora da thread principal para evitar upload de ~8 MB na GPU
        // no 1º quadro da transição; recicla a cópia de CPU imediatamente. Volta ao bitmap comum
        // no Robolectric ou se o dispositivo rejeitar HARDWARE.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !"robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
        ) {
            val hardware = runCatching { saida.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
            if (hardware != null) {
                saida.recycle()
                return hardware
            }
        }
        return saida
    }
}

/**
 * Arte em tela cheia para o topo da página do anime: mantém a metade superior e o lado
 * direito nítidos nas cores originais, com degradê suave à esquerda e na base para leitura
 * da sinopse, linha de dados, botões e prévia da fileira de episódios.
 */
internal class ArteTopoAnimeTransformation(
    private val corFundo: Color,
    private val largura: Int,
    private val altura: Int,
    private val semLogo: Boolean = false,
) : Transformation() {
    override val cacheKey: String = "arteTopoAnimeV4:${corFundo.value}:$largura:$altura:$semLogo"

    override suspend fun transform(input: Bitmap, size: TamanhoCoil): Bitmap {
        val saida = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val tela = CanvasAndroid(saida)
        tela.drawColor(corFundo.toArgb())

        val escala = max(largura / input.width.toFloat(), altura / input.height.toFloat()) *
            (if (semLogo) AMPLIACAO_ARTE_SEM_LOGO else 1f)
        val matriz = Matrix()
        matriz.setScale(escala, escala)
        matriz.postTranslate(
            if (semLogo) 0f else (largura - input.width * escala) / 2f,
            (altura - input.height * escala) * 0.25f,
        )
        tela.drawBitmap(input, matriz, Paint(Paint.FILTER_BITMAP_FLAG))

        val escuro = Color(0xFF101116)

        val lateralEsquerda = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, largura * 0.64f, 0f,
                intArrayOf(
                    escuro.copy(alpha = 0.92f).toArgb(),
                    escuro.copy(alpha = 0.88f).toArgb(),
                    escuro.copy(alpha = 0.83f).toArgb(),
                    escuro.copy(alpha = 0.75f).toArgb(),
                    escuro.copy(alpha = 0.56f).toArgb(),
                    escuro.copy(alpha = 0.32f).toArgb(),
                    escuro.copy(alpha = 0.12f).toArgb(),
                    Color.Transparent.toArgb(),
                ),
                floatArrayOf(0f, 0.22f, 0.42f, 0.62f, 0.74f, 0.84f, 0.92f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        tela.drawRect(0f, 0f, largura.toFloat(), altura.toFloat(), lateralEsquerda)

        val base = Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(
                0f, altura * 0.42f, 0f, altura.toFloat(),
                intArrayOf(
                    Color.Transparent.toArgb(),
                    escuro.copy(alpha = 0.16f).toArgb(),
                    escuro.copy(alpha = 0.48f).toArgb(),
                    escuro.copy(alpha = 0.78f).toArgb(),
                    escuro.copy(alpha = 0.90f).toArgb(),
                ),
                floatArrayOf(0f, 0.25f, 0.55f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        tela.drawRect(0f, altura * 0.42f, largura.toFloat(), altura.toFloat(), base)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !"robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
        ) {
            val hardware = runCatching { saida.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
            if (hardware != null) {
                saida.recycle()
                return hardware
            }
        }
        return saida
    }
}

/**
 * Versão fortemente desfocada e escurecida da arte do anime, pré-calculada fora da thread
 * principal (sem desfoque em tempo real). Preserva o tom de cor da arte como fundo dos
 * episódios e base de vidro do painel de detalhes.
 */
internal class ArteDesfocadaTransformation(
    private val corFundo: Color,
    private val largura: Int,
    private val altura: Int,
) : Transformation() {
    override val cacheKey: String = "arteDesfocadaV3:${corFundo.value}"

    override suspend fun transform(input: Bitmap, size: TamanhoCoil): Bitmap {
        // R20 B6: bitmap pequeno (48x27 = ~5 KB) com 3 passagens de suavização 3x3 em CPU,
        // mantendo as cores (saturação 1,3x) e ampliado pela GPU com filtro bilinear suave.
        // Elimina pixelação em blocos e reduz drasticamente o consumo de memória/GPU.
        val w = 48
        val h = 27
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cBase = CanvasAndroid(base)
        cBase.drawColor(corFundo.toArgb())

        val escala = max(w / input.width.toFloat(), h / input.height.toFloat())
        val matriz = Matrix()
        matriz.setScale(escala, escala)
        matriz.postTranslate(
            (w - input.width * escala) / 2f,
            (h - input.height * escala) * 0.25f,
        )
        cBase.drawBitmap(input, matriz, Paint(Paint.FILTER_BITMAP_FLAG))

        // 3 passagens de box-blur 3x3 sobre 48x27 para dispersão suave sem blocos.
        val pixels = IntArray(w * h)
        val tmp = IntArray(w * h)
        base.getPixels(pixels, 0, w, 0, 0, w, h)
        repeat(3) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    var n = 0
                    for (dy in -1..1) {
                        val yy = (y + dy).coerceIn(0, h - 1)
                        val row = yy * w
                        for (dx in -1..1) {
                            val xx = (x + dx).coerceIn(0, w - 1)
                            val c = pixels[row + xx]
                            r += (c shr 16) and 0xFF
                            g += (c shr 8) and 0xFF
                            b += c and 0xFF
                            n++
                        }
                    }
                    tmp[y * w + x] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                }
            }
            System.arraycopy(tmp, 0, pixels, 0, pixels.size)
        }
        base.setPixels(pixels, 0, w, 0, 0, w, h)

        val saida = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val tela = CanvasAndroid(saida)
        val matrizCor = android.graphics.ColorMatrix().apply { setSaturation(1.3f) }
        val pincelSaturado = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(matrizCor)
        }
        tela.drawBitmap(base, 0f, 0f, pincelSaturado)
        base.recycle()

        tela.drawColor(Color.Black.copy(alpha = 0.25f).toArgb())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !"robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
        ) {
            val hardware = runCatching { saida.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
            if (hardware != null) {
                saida.recycle()
                return hardware
            }
        }
        return saida
    }
}

internal fun pedidoArteTopoAnime(
    contexto: android.content.Context,
    endereco: String,
    largura: Int,
    altura: Int,
    semLogo: Boolean = false,
): ImageRequest = ImageRequest.Builder(contexto)
    .data(endereco)
    .size(largura, altura)
    .allowHardware(false)
    .bitmapConfig(Bitmap.Config.ARGB_8888)
    .transformations(ArteTopoAnimeTransformation(Cores.fundo, largura, altura, semLogo))
    .build()

internal fun pedidoArteDesfocada(
    contexto: android.content.Context,
    endereco: String,
    largura: Int,
    altura: Int,
): ImageRequest = ImageRequest.Builder(contexto)
    .data(endereco)
    .size(largura, altura)
    .allowHardware(false)
    .bitmapConfig(Bitmap.Config.ARGB_8888)
    .transformations(ArteDesfocadaTransformation(Cores.fundo, largura, altura))
    .build()

/**
 * A Open Runde não tem números de largura fixa. Cada dígito fica numa célula com a largura do
 * maior dígito do estilo; o resto do texto (":", "-", letras) segue com a largura normal.
 * Só para texto de uma linha.
 */
@Composable
fun TextoNumerico(
    texto: String,
    estilo: TextStyle,
    cor: Color = Cores.texto,
    modifier: Modifier = Modifier,
) {
    val medidor = androidx.compose.ui.text.rememberTextMeasurer()
    val densidade = androidx.compose.ui.platform.LocalDensity.current
    val largura = remember(estilo, densidade) {
        val px = ('0'..'9').maxOf { medidor.measure(androidx.compose.ui.text.AnnotatedString(it.toString()), estilo).size.width }
        with(densidade) { px.toDp() }
    }
    Row(
        modifier.clearAndSetSemantics { text = androidx.compose.ui.text.AnnotatedString(texto) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        texto.forEach { c ->
            if (c.isDigit()) {
                Box(Modifier.width(largura), contentAlignment = Alignment.Center) {
                    Text(c.toString(), style = estilo, color = cor, maxLines = 1, softWrap = false)
                }
            } else {
                Text(c.toString(), style = estilo, color = cor, maxLines = 1, softWrap = false)
            }
        }
    }
}

/**
 * Selo "Completo" / "Em dia". A consulta vem do App ([dev.krunchytv.tv.dados.Repositorio.visto]) e só é
 * feita quando o cartão entra na tela; o repositório guarda o resultado. Sem consulta, ou com resposta
 * null, não aparece nada.
 */
val LocalConsultaVisto = staticCompositionLocalOf<(suspend (String) -> dev.krunchytv.tv.dados.Visto?)?> { null }

@Composable
fun lembrarVisto(anime: dev.krunchytv.tv.dados.Anime): dev.krunchytv.tv.dados.Visto? {
    val consulta = LocalConsultaVisto.current
    val estado = produceState(anime.visto, anime.id, consulta) {
        if (value == null && consulta != null) {
            // Só quem fica na tela: passar rápido por um cartão cancela aqui, antes de gastar uma das
            // 15 confirmações por hora. Sair da tela cancela a consulta em andamento.
            kotlinx.coroutines.delay(300)
            value = try {
                consulta(anime.id)
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                null
            }
        }
    }
    return estado.value
}

/** Pílula discreta, legível de longe, que entra em fade. [compacto] para o canto do pôster. */
@Composable
fun SeloVisto(visto: dev.krunchytv.tv.dados.Visto?, modifier: Modifier = Modifier, compacto: Boolean = true) {
    val reduzir = LocalReduzirMovimento.current
    AnimatedVisibility(
        visible = visto != null,
        enter = if (reduzir) EnterTransition.None else fadeIn(tween(220, easing = CurvaMovimento)),
        exit = ExitTransition.None,
        modifier = modifier,
    ) {
        val completo = visto == dev.krunchytv.tv.dados.Visto.COMPLETO
        Row(
            Modifier
                .clip(RoundedCornerShape(if (compacto) 4.dp else 5.dp))
                .background(Color.Black.copy(alpha = 0.66f))
                .padding(horizontal = if (compacto) 6.dp else 8.dp, vertical = if (compacto) 3.dp else 4.dp)
                .testTag(if (completo) "selo:completo" else "selo:emdia"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (completo) IconeConfirmado(Cores.texto, Modifier.size(if (compacto) 10.dp else 12.dp))
            Texto(
                texto = if (completo) "Completo" else "Em dia",
                estilo = Textos.selo.copy(fontSize = if (compacto) 11.sp else 12.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto,
                maxLinhas = 1,
            )
        }
    }
}

/**
 * Esmaece o conteúdo que rola para baixo de uma borda (o mesmo degradê curto da barra de temporadas),
 * em vez de um corte reto no meio do texto. Cada lado só esmaece quando há mais conteúdo além dele.
 * Sem camada offscreen (cara na rolagem da TV): é um degradê da cor do fundo, [fundo], sobre as bordas;
 * serve onde o fundo atrás da lista é uma cor lisa.
 */
internal fun Modifier.esmaecerBordasVerticais(
    haAcima: () -> Boolean,
    haAbaixo: () -> Boolean,
    topo: androidx.compose.ui.unit.Dp = 28.dp,
    base: androidx.compose.ui.unit.Dp = 28.dp,
    fundo: Color = Cores.fundo,
): Modifier = this.drawWithContent {
    drawContent()
    val fT = topo.toPx().coerceAtMost(size.height / 2f)
    val fB = base.toPx().coerceAtMost(size.height / 2f)
    if (haAcima()) {
        drawRect(
            brush = Brush.verticalGradient(0f to fundo, 1f to Color.Transparent, startY = 0f, endY = fT),
            size = Size(size.width, fT),
        )
    }
    if (haAbaixo()) {
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Transparent, 1f to fundo, startY = size.height - fB, endY = size.height),
            topLeft = Offset(0f, size.height - fB),
            size = Size(size.width, fB),
        )
    }
}

/**
 * Rolagem até o foco com margem nas duas bordas: o item em foco para fora da faixa esmaecida
 * (e do crescimento do aro), nunca colado na borda nem coberto pelo degradê.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ComMargemDeRolagem(topo: androidx.compose.ui.unit.Dp, base: androidx.compose.ui.unit.Dp, conteudo: @Composable () -> Unit) {
    val densidade = androidx.compose.ui.platform.LocalDensity.current
    val reduzir = LocalReduzirMovimento.current
    val regra = remember(topo, base, densidade, reduzir) {
        val ini = with(densidade) { topo.toPx() }
        val fimMargem = with(densidade) { base.toPx() }
        object : androidx.compose.foundation.gestures.BringIntoViewSpec {
            // A curva do projeto (como nas fileiras), não a mola padrão; imediato com Reduzir movimento.
            override val scrollAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = tweenMov(360, reduzir)
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val fim = containerSize - fimMargem
                return when {
                    size > fim - ini -> offset - ini
                    offset < ini -> offset - ini
                    offset + size > fim -> offset + size - fim
                    else -> 0f
                }
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides regra,
        content = conteudo,
    )
}

/** Transição da curva do app; com Reduzir movimento, o valor muda de uma vez (sem animar). */
@Composable
internal fun <T> tweenMov(ms: Int): androidx.compose.animation.core.FiniteAnimationSpec<T> =
    tweenMov(ms, LocalReduzirMovimento.current)

internal fun <T> tweenMov(ms: Int, reduzir: Boolean): androidx.compose.animation.core.FiniteAnimationSpec<T> =
    if (reduzir) androidx.compose.animation.core.snap() else tween(ms, easing = CurvaMovimento)

/**
 * Barra fina de rolagem (3 dp) com alça proporcional ao conteúdo (mínimo 24 dp)
 * na posição real, com fade-out em 180 ms após 700 ms sem rolagem.
 */
@Composable
internal fun BarraRolagemFina(
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    visivelSempre: Boolean = false,
) {
    if (scroll.maxValue <= 0) return
    val reduzir = LocalReduzirMovimento.current
    var ativa by remember { mutableStateOf(false) }
    LaunchedEffect(scroll) {
        var primeiro = true
        snapshotFlow { scroll.value to scroll.isScrollInProgress }
            .collectLatest { (_, emProgresso) ->
                if (primeiro) {
                    primeiro = false
                    if (!emProgresso) return@collectLatest
                }
                ativa = true
                if (!emProgresso && !visivelSempre) {
                    delay(700L)
                    ativa = false
                }
            }
    }
    val alfa by animateFloatAsState(
        targetValue = if (ativa || visivelSempre) 1f else 0f,
        animationSpec = tweenMov(180, reduzir),
        label = "alfaBarraRolagemFina",
    )
    val densidade = androidx.compose.ui.platform.LocalDensity.current
    val minAlcaPx = with(densidade) { 24.dp.toPx() }
    Box(
        modifier
            .width(3.dp)
            .fillMaxHeight()
            .graphicsLayer { alpha = alfa }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trilhoPx = size.height
            if (trilhoPx <= 0f) return@Canvas
            val maxVal = scroll.maxValue.toFloat().coerceAtLeast(1f)
            val viewportPx = scroll.viewportSize.toFloat().coerceAtLeast(1f)
            val conteudoPx = (viewportPx + maxVal).coerceAtLeast(1f)
            val alturaAlcaPx = (trilhoPx * (viewportPx / conteudoPx))
                .coerceAtLeast(minAlcaPx)
                .coerceAtMost(trilhoPx)
            val fracao = (scroll.value.toFloat() / maxVal).coerceIn(0f, 1f)
            val offsetY = fracao * (trilhoPx - alturaAlcaPx)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.58f),
                topLeft = androidx.compose.ui.geometry.Offset(0f, offsetY),
                size = androidx.compose.ui.geometry.Size(size.width, alturaAlcaPx),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width / 2f, size.width / 2f),
            )
        }
    }
}

/** Sobrecarga de [BarraRolagemFina] para listas com [LazyListState]. */
@Composable
internal fun BarraRolagemFina(
    lista: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier,
) {
    if (!lista.canScrollForward && !lista.canScrollBackward) return
    val reduzir = LocalReduzirMovimento.current
    var ativa by remember { mutableStateOf(false) }
    LaunchedEffect(lista) {
        var primeiro = true
        snapshotFlow {
            Triple(lista.firstVisibleItemIndex, lista.firstVisibleItemScrollOffset, lista.isScrollInProgress)
        }.collectLatest { (_, _, emProgresso) ->
            if (primeiro) {
                primeiro = false
                if (!emProgresso) return@collectLatest
            }
            ativa = true
            if (!emProgresso) {
                delay(700L)
                ativa = false
            }
        }
    }
    val alfa by animateFloatAsState(
        targetValue = if (ativa) 1f else 0f,
        animationSpec = tweenMov(180, reduzir),
        label = "alfaBarraRolagemLazy",
    )
    val densidade = androidx.compose.ui.platform.LocalDensity.current
    val minAlcaPx = with(densidade) { 24.dp.toPx() }
    Box(
        modifier
            .width(3.dp)
            .fillMaxHeight()
            .graphicsLayer { alpha = alfa }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trilhoPx = size.height
            if (trilhoPx <= 0f) return@Canvas
            val info = lista.layoutInfo
            val totalItens = info.totalItemsCount
            if (totalItens <= 0) return@Canvas
            val visiveis = info.visibleItemsInfo.size.coerceAtLeast(1)
            val alturaAlcaPx = (trilhoPx * (visiveis.toFloat() / totalItens.toFloat()))
                .coerceAtLeast(minAlcaPx)
                .coerceAtMost(trilhoPx)
            val primeiroTam = info.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
            val fracaoItem = lista.firstVisibleItemScrollOffset.toFloat() / primeiroTam.toFloat()
            val maxIdx = (totalItens - visiveis).coerceAtLeast(1).toFloat()
            val fracao = ((lista.firstVisibleItemIndex.toFloat() + fracaoItem) / maxIdx).coerceIn(0f, 1f)
            val offsetY = fracao * (trilhoPx - alturaAlcaPx)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.58f),
                topLeft = androidx.compose.ui.geometry.Offset(0f, offsetY),
                size = androidx.compose.ui.geometry.Size(size.width, alturaAlcaPx),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width / 2f, size.width / 2f),
            )
        }
    }
}
