package dev.krunchytv.tv.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Path
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas as CanvasAndroid
import android.graphics.Paint as PaintAndroid
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Genero
import kotlinx.coroutines.launch
import kotlin.math.ceil

/** Card do Continuar assistindo: base 205x115 dp; Início +25%, Minha área +45%. */
val LARGURA_CONTINUAR = 205.dp
val ALTURA_CONTINUAR = 115.dp
const val ESCALA_CONTINUAR_INICIO = 1.25f
const val ESCALA_CONTINUAR_MINHA_AREA = 1.45f
const val AFASTAMENTO_VIZINHO_CONTINUAR_DP = 6

data class ItemFoco(val anime: Anime, val episodio: Episodio? = null)

/**
 * Lembra qual cartão da fileira estava em foco. Ao entrar no grupo (inclusive ao
 * voltar de outra tela), o foco é devolvido a ele; na primeira vez, ao primeiro.
 */
@Stable
class MemoriaFocoDoGrupo {
    var indice by mutableIntStateOf(0)
        private set
    var dentro by mutableStateOf(false)
        private set
    var ajuste by mutableIntStateOf(0)
        private set
    var pedido by mutableIntStateOf(-1)
        private set

    fun aoFocarItem(indice: Int) {
        this.indice = indice
    }

    fun aoMudarFocoDoGrupo(
        comFoco: Boolean,
        indiceLembrado: Int,
        ajustar: Boolean,
        aoPerderFoco: () -> Unit,
    ) {
        if (comFoco && !dentro) {
            dentro = true
            if (ajustar) {
                pedido = indiceLembrado
                ajuste++
            }
        } else if (!comFoco && dentro) {
            dentro = false
            aoPerderFoco()
        }
    }
}

@Composable
fun EfeitoDeAjuste(
    memoria: MemoriaFocoDoGrupo,
    quantidade: Int,
    idDoIndice: (Int) -> String,
    registro: RegistroFoco,
) {
    LaunchedEffect(memoria.ajuste, quantidade) {
        if (memoria.ajuste > 0 && quantidade > 0) {
            val alvo = memoria.pedido.coerceIn(0, quantidade - 1)
            val focouAlvo = tentarFocarRepetindo(
                tentativas = 3,
                continuar = { memoria.dentro && memoria.indice != alvo },
            ) {
                registro.focar(idDoIndice(alvo))
            }
            if (!focouAlvo && memoria.dentro && memoria.indice != alvo) {
                registro.focar(idDoIndice(0))
            }
        }
    }
}

/**
 * Tenta levar o foco a este FocusRequester usando requestFocus(FocusDirection.Enter),
 * que devolve Boolean no Compose 1.13+. Devolve true somente quando o foco foi
 * efetivamente obtido (e false se não anexado ou rejeitado, ex.: canFocus = false).
 */
fun FocusRequester.tentarFocar(): Boolean =
    runCatching { requestFocus(FocusDirection.Enter) }.getOrDefault(false)

/**
 * Tenta focar por até [tentativas] quadros, parando assim que conseguir ou quando
 * [continuar] devolver false (ex.: o usuário já moveu o foco para outro item).
 */
suspend fun tentarFocarRepetindo(
    tentativas: Int = 6,
    intervaloMs: Long = 0L,
    continuar: () -> Boolean = { true },
    acao: () -> Boolean,
): Boolean {
    repeat(tentativas) {
        if (!continuar()) return false
        withFrameNanos { }
        if (!continuar()) return false
        if (acao()) return true
        if (intervaloMs > 0L) kotlinx.coroutines.delay(intervaloMs)
    }
    return false
}

@Stable
class RegistroFoco {
    private val mapa = mutableMapOf<String, FocusRequester>()
    fun registrar(id: String, requester: FocusRequester) { mapa[id] = requester }
    fun remover(id: String, requester: FocusRequester? = null) {
        if (requester == null || mapa[id] === requester) {
            mapa.remove(id)
        }
    }
    fun focar(id: String): Boolean {
        val requester = mapa[id] ?: return false
        return requester.tentarFocar()
    }
}

internal var contadorComposicaoFileiraAnime: Int = 0
internal var contadorComposicaoCartaoAnime: Int = 0
internal var contadorGeracaoSombraCache: Int = 0

private data class ChaveSombra(
    val larguraPx: Int,
    val alturaPx: Int,
    val raioPx: Int,
    val blurPx: Int,
)

internal class SombraPreRenderizada(
    val bitmap: ImageBitmap,
    val margemPx: Int,
    val dstLarguraPx: Int,
    val dstAlturaPx: Int,
)

/**
 * R12 + R15-2: Cache global de sombras pré-renderizadas em 1/4 da resolução (16x menos memória
 * de textura na GPU) e convertidas para HARDWARE fora do Robolectric. Desenhada ampliada com
 * filtro bilinear gratuito na GPU; zero BlurMaskFilter por quadro.
 */
internal object CacheSombraCartao {
    private val cache = ConcurrentHashMap<ChaveSombra, SombraPreRenderizada>()

    fun obter(larguraPx: Int, alturaPx: Int, raioPx: Int, blurPx: Int): SombraPreRenderizada {
        val w = larguraPx.coerceAtLeast(1)
        val h = alturaPx.coerceAtLeast(1)
        val r = raioPx.coerceAtLeast(0)
        val b = blurPx.coerceAtLeast(1)
        val chave = ChaveSombra(w, h, r, b)
        return cache.getOrPut(chave) {
            contadorGeracaoSombraCache++
            val fator = 4
            val margem = (b * 1.5f).roundToInt().coerceAtLeast(4)
            val dstW = w + margem * 2
            val dstH = h + margem * 2

            val sw = (w / fator).coerceAtLeast(4)
            val sh = (h / fator).coerceAtLeast(4)
            val sm = (margem / fator).coerceAtLeast(2)
            val sr = (r / fator.toFloat()).coerceAtLeast(1f)
            val sb = (b / fator.toFloat()).coerceAtLeast(1f)

            val bmp = Bitmap.createBitmap(sw + sm * 2, sh + sm * 2, Bitmap.Config.ARGB_8888)
            val canvas = CanvasAndroid(bmp)
            val paint = PaintAndroid(PaintAndroid.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                maskFilter = BlurMaskFilter(sb, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawRoundRect(
                sm.toFloat(),
                sm.toFloat(),
                (sm + sw).toFloat(),
                (sm + sh).toFloat(),
                sr,
                sr,
                paint,
            )
            val finalBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !"robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
            ) {
                val hw = runCatching { bmp.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
                if (hw != null) {
                    bmp.recycle()
                    hw
                } else {
                    bmp
                }
            } else {
                bmp
            }
            SombraPreRenderizada(finalBmp.asImageBitmap(), margem, dstW, dstH)
        }
    }
}

private val DegradeBaseCartao = Brush.verticalGradient(
    0f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.70f),
)

private val DegradeBaseContinuar = Brush.verticalGradient(
    0f to Color.Transparent,
    0.38f to Color(0xFF101116).copy(alpha = 0.72f),
    1f to Color(0xFF101116).copy(alpha = 0.94f),
)

private val DegradeBaseGenero = Brush.verticalGradient(
    0f to Color.Transparent,
    0.4f to Color(0xFF101116).copy(alpha = 0.65f),
    1f to Color(0xFF101116).copy(alpha = 0.92f),
)

private val FormaCartao = RoundedCornerShape(Formas.cartao)

/**
 * R18-2: Contorno branco de seleção (3 dp de largura, 3 dp de folga externa, raio + 3 dp).
 * Desenhado em drawBehind/drawWithCache sem camada nova.
 */
internal fun DrawScope.desenharContornoSelecao(alfa: Float, raioPx: Float) {
    if (alfa <= 0.005f) return
    val espessura = 3.dp.toPx()
    val folga = 3.dp.toPx()
    val desloc = folga + espessura / 2f
    val raioExterno = raioPx + folga + espessura / 2f
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(-desloc, -desloc),
        size = Size(size.width + desloc * 2f, size.height + desloc * 2f),
        cornerRadius = CornerRadius(raioExterno, raioExterno),
        alpha = alfa,
        style = Stroke(width = espessura),
    )
}

/**
 * R12 + R18-2: Foco de cartão com escala, alpha, offsetY e contorno branco 3 dp lidos apenas
 * em graphicsLayer/drawBehind (sem recompor durante a animação) e sombra pré-renderizada em cache.
 */
fun Modifier.focoCartao(focado: Boolean, escalaFoco: Float = 1.1f): Modifier = composed {
    val escalaState = animateFloatAsState(
        targetValue = if (focado) escalaFoco else 1f,
        animationSpec = tweenMov(180),
        label = "escalaCartao",
    )
    val alfaContornoState = animateFloatAsState(
        targetValue = if (focado) 1f else 0f,
        animationSpec = tweenMov(150),
        label = "contornoCartao",
    )
    val opacidadeSombraState = animateFloatAsState(
        targetValue = if (focado) 0.65f else 0.55f,
        animationSpec = tweenMov(180),
        label = "opacidadeSombraCartao",
    )
    val offsetYSombraState = animateDpAsState(
        targetValue = if (focado) 14.dp else 8.dp,
        animationSpec = tweenMov(180),
        label = "offsetYSombraCartao",
    )
    this
        .zIndex(if (focado) 1f else 0f)
        .graphicsLayer {
            val s = escalaState.value
            scaleX = s
            scaleY = s
        }
        .drawBehind {
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w > 0 && h > 0) {
                val sombra = CacheSombraCartao.obter(
                    larguraPx = w,
                    alturaPx = h,
                    raioPx = Formas.cartao.toPx().roundToInt(),
                    blurPx = 22.dp.toPx().roundToInt(),
                )
                val offsetYPx = offsetYSombraState.value.toPx().roundToInt()
                drawImage(
                    image = sombra.bitmap,
                    dstOffset = IntOffset(-sombra.margemPx, -sombra.margemPx + offsetYPx),
                    dstSize = IntSize(sombra.dstLarguraPx, sombra.dstAlturaPx),
                    alpha = opacidadeSombraState.value,
                )
            }
            desenharContornoSelecao(alfaContornoState.value, Formas.cartao.toPx())
        }
        .clip(FormaCartao)
        .drawWithContent {
            drawContent()
            // R13-3: filete de 1 px no topo só no repouso; no foco é só escala + sombra.
            if (!focado) {
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(0f, 0.5f),
                    end = Offset(size.width, 0.5f),
                    strokeWidth = 1f,
                )
            }
        }
}

@Composable
fun CartaoAnime(
    id: String,
    anime: Anime,
    generoPrincipal: String?,
    foco: FocusRequester,
    registro: RegistroFoco,
    aoFocar: () -> Unit,
    aoClicar: () -> Unit,
    aoEsquerda: (() -> Unit)? = null,
) {
    var focado by remember { mutableStateOf(false) }
    contadorComposicaoCartaoAnime++
    DisposableEffect(id, foco) {
        registro.registrar(id, foco)
        onDispose { registro.remover(id, foco) }
    }
    Box(
        Modifier
            .width(130.dp)
            .height(195.dp)
            .focoCartao(focado)
            .background(Cores.superficie)
            .testTag(id)
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .then(if (aoEsquerda != null) Modifier.aoEsquerda(aoEsquerda) else Modifier)
            .aoConfirmar(aoClicar)
            .focusable(),
    ) {
        AsyncImage(
            model = anime.poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // "Completo" / "Em dia": canto superior esquerdo, fora do rosto e do título.
        SeloVisto(lembrarVisto(anime), Modifier.align(Alignment.TopStart).padding(top = 6.dp, start = 6.dp))
        // Selo "Novo" discreto: fundo preto alpha 0,5, raio 6 px (3 dp), texto 20 px (10 sp) branco (R5-3).
        if (anime.episodioNovo) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black.copy(alpha = 0.50f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Texto(
                    "Novo",
                    Textos.selo.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    Cores.texto,
                )
            }
        }
        // R17-1: volta à estrutura da r14 (Box nos 34% inferiores com DegradeBaseCartao singleton, base 70%),
        // evitando drawRect de gradiente em 100% da área do pôster via drawWithCache.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.34f)
                .background(DegradeBaseCartao),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            androidx.tv.material3.Text(
                text = anime.titulo,
                style = Textos.tituloCartao.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.40f),
                        offset = Offset(0f, 2f),
                        blurRadius = 8f,
                    ),
                ),
                color = Cores.texto,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!generoPrincipal.isNullOrEmpty()) {
                androidx.tv.material3.Text(
                    text = generoPrincipal,
                    style = Textos.apoio.copy(
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Medium,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.40f),
                            offset = Offset(0f, 2f),
                            blurRadius = 6f,
                        ),
                    ),
                    color = Color.White.copy(alpha = if (focado) 0.85f else 0.60f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Card do "Continuar assistindo" (E5): miniatura do episódio com barra de progresso larga na base,
 * nome da série, "T E · título do episódio" e tempo restante.
 * OK curto toca; segurar OK ou a tecla Menu abre o menu de ações (marcar como assistido / ir para o anime).
 * O menu é irmão do card (não filho), para as teclas dos botões não passarem pelo handler do card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CartaoContinuar(
    continuar: Continuar,
    foco: FocusRequester,
    largura: Dp = LARGURA_CONTINUAR,
    altura: Dp = ALTURA_CONTINUAR,
    registro: RegistroFoco,
    aoFocar: () -> Unit,
    aoClicar: () -> Unit,
    aoEsquerda: (() -> Unit)? = null,
    aoMarcarAssistido: () -> Unit = {},
    aoIrParaAnime: () -> Unit = {},
    aoMenuMudou: (Boolean) -> Unit = {},
    afastar: Int = 0,
) {
    val id = "c:${continuar.anime.id}"
    // Vizinho do cartão focado (-1 esquerda, 1 direita): sai alguns dp para o contorno não encostar nele.
    val afastamentoX by animateDpAsState(
        targetValue = (afastar * AFASTAMENTO_VIZINHO_CONTINUAR_DP).dp,
        animationSpec = if (LocalReduzirMovimento.current) snap() else tween(180, easing = CurvaMovimento),
        label = "afastamentoContinuar",
    )
    var focado by remember { mutableStateOf(false) }
    var menuAberto by remember { mutableStateOf(false) }
    var devolverFoco by remember { mutableIntStateOf(0) }
    val focoMarcar = remember { FocusRequester() }
    val focoIr = remember { FocusRequester() }
    contadorComposicaoCartaoAnime++
    DisposableEffect(id, foco) {
        registro.registrar(id, foco)
        onDispose { registro.remover(id, foco) }
    }
    DisposableEffect(menuAberto) {
        aoMenuMudou(menuAberto)
        onDispose { }
    }
    DisposableEffect(Unit) { onDispose { aoMenuMudou(false) } }
    LaunchedEffect(menuAberto) {
        if (menuAberto) {
            tentarFocarRepetindo(tentativas = 10, continuar = { menuAberto }) { focoMarcar.tentarFocar() }
        }
    }
    LaunchedEffect(devolverFoco) {
        if (devolverFoco > 0) {
            tentarFocarRepetindo(tentativas = 10, continuar = { !menuAberto }) { foco.tentarFocar() }
        }
    }
    BackHandler(enabled = menuAberto) {
        menuAberto = false
        devolverFoco++
    }
    val episodio = continuar.episodio
    val fracao = if (episodio.duracaoSeg > 0) {
        (episodio.progressoSeg.toFloat() / episodio.duracaoSeg).coerceIn(0f, 1f)
    } else 0f
    val faltam = ceil((episodio.duracaoSeg - episodio.progressoSeg).coerceAtLeast(0) / 60.0).toInt()
    Box(
        Modifier
            .width(largura)
            .height(altura)
            .graphicsLayer { translationX = afastamentoX.toPx() }
            // Com o menu aberto, o card não pode transbordar (escala de foco 1,1x) por cima/atrás do menu.
            .then(if (menuAberto) Modifier.clipToBounds() else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .focoCartao(focado)
                .background(Cores.superficie)
                .testTag(id)
                .focusRequester(foco)
                .onFocusChanged {
                    focado = it.isFocused
                    if (it.isFocused) aoFocar()
                }
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown && evento.key == Key.Menu) {
                        menuAberto = true
                        true
                    } else false
                }
                .then(if (aoEsquerda != null) Modifier.aoEsquerda(aoEsquerda) else Modifier)
                .aoConfirmarOuSegurar(aoCurto = aoClicar, aoLongo = { menuAberto = true })
                .focusable(),
        ) {
            AsyncImage(
                model = episodio.miniatura,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(DegradeBaseContinuar),
            )
            val estiloTextoContinuar = Textos.apoio.copy(fontSize = 10.08.sp)
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Texto(
                    continuar.anime.titulo,
                    estiloTextoContinuar.copy(fontWeight = FontWeight.Bold),
                    Cores.texto,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Texto(
                    "T${episodio.temporada} E${episodio.numero} · ${episodio.titulo}",
                    estiloTextoContinuar,
                    Cores.texto,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Texto(
                    "$faltam min restantes",
                    estiloTextoContinuar,
                    Cores.texto72,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Barra de progresso larga, colada na base da miniatura.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .testTag("c:barra:${continuar.anime.id}")
                    .background(Color.White.copy(alpha = 0.30f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fracao)
                        .fillMaxHeight()
                        .background(Cores.destaque),
                )
            }
        }
        if (menuAberto) {
            val forma = RoundedCornerShape(10.dp)
            // O foco dos itens do menu não pode rolar a lista vertical nem tirar o card da tela.
            CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica) {
            Column(
                Modifier
                    .matchParentSize()
                    .zIndex(2f)
                    .clip(forma)
                    .background(Color(0xFF1C1D22))
                    .border(1.dp, Cores.bordaVidro, forma)
                    .testTag("c:menu:${continuar.anime.id}")
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                ItemMenuContinuar(
                    rotulo = "Marcar como assistido",
                    tag = "c:menu:marcar:${continuar.anime.id}",
                    foco = focoMarcar,
                    cima = null,
                    baixo = focoIr,
                    aoConfirmarItem = {
                        menuAberto = false
                        aoMarcarAssistido()
                    },
                )
                ItemMenuContinuar(
                    rotulo = "Ir para o anime",
                    tag = "c:menu:anime:${continuar.anime.id}",
                    foco = focoIr,
                    cima = focoMarcar,
                    baixo = null,
                    aoConfirmarItem = {
                        menuAberto = false
                        aoIrParaAnime()
                    },
                )
            }
            }
        }
    }
}

@Composable
private fun ItemMenuContinuar(
    rotulo: String,
    tag: String,
    foco: FocusRequester,
    cima: FocusRequester?,
    baixo: FocusRequester?,
    aoConfirmarItem: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.08f))
            .testTag(tag)
            .focusRequester(foco)
            .focusProperties {
                up = cima ?: FocusRequester.Cancel
                down = baixo ?: FocusRequester.Cancel
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .onFocusChanged { focado = it.isFocused }
            .aoConfirmar(aoConfirmarItem)
            .focusable()
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Texto(
            rotulo,
            Textos.apoio.copy(fontWeight = FontWeight.Bold),
            if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Primeiro item da janela de [visiveis] itens que mostra [alvo], andando o mínimo a partir de [atual]. */
internal fun primeiroDaJanela(atual: Int, alvo: Int, visiveis: Int): Int =
    atual.coerceIn((alvo - visiveis + 1).coerceAtLeast(0), alvo)

/**
 * "<" e ">" nas bordas quando há itens fora da fileira, no desenho da fileira de temporadas.
 * Só nas fileiras de foto de perfil e de fundo. [margem] é a distância do centro da seta à borda.
 */
internal fun Modifier.setasDeMais(estado: LazyListState, margem: Dp): Modifier =
    drawWithContent {
        drawContent()
        val s = 18.dp.toPx() / 24f
        val y = size.height / 2f
        fun seta(x: Float, lado: Float) {
            // Chevron do Material Symbols "chevron_right" (Apache 2.0), centrado em (x, y).
            val caminho = Path().apply {
                moveTo(x - lado * 2f * s, y - 6f * s)
                lineTo(x - lado * 3.41f * s, y - 4.59f * s)
                lineTo(x + lado * 1.17f * s, y)
                lineTo(x - lado * 3.41f * s, y + 4.59f * s)
                lineTo(x - lado * 2f * s, y + 6f * s)
                lineTo(x + lado * 4f * s, y)
                close()
            }
            drawPath(caminho, Color.White.copy(alpha = 0.85f))
        }
        if (estado.canScrollBackward) seta(margem.toPx(), -1f)
        if (estado.canScrollForward) seta(size.width - margem.toPx(), 1f)
    }

/**
 * Regra própria de rolagem horizontal para todas as fileiras: 400 ms com a curva do projeto,
 * mantendo o cartão em foco (já ampliado em 1,08) inteiro dentro da margem de 40 dp.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun lembrarRegraRolagemFileira(): BringIntoViewSpec {
    val densidade = LocalDensity.current
    val reduzir = LocalReduzirMovimento.current
    return remember(densidade, reduzir) {
        val margemPx = with(densidade) { (Formas.margemHorizontal + 12.dp).toPx() }
        object : BringIntoViewSpec {
            override val scrollAnimationSpec: AnimationSpec<Float> =
                tweenMov(400, reduzir)

            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float,
            ): Float {
                val limiteEsquerdo = margemPx
                val limiteDireito = containerSize - margemPx
                return when {
                    offset < limiteEsquerdo -> offset - limiteEsquerdo
                    offset + size > limiteDireito -> (offset + size) - limiteDireito
                    else -> 0f
                }
            }
        }
    }
}

/**
 * R21 C3: Regra própria de rolagem vertical para grades (Gêneros, Buscar): só rola quando
 * o cartão sai da área segura, com folga suficiente para que a escala de foco (1,1x) e o
 * contorno de 3 dp nunca disparem micro-rolagens ("tremedinha") ao navegar para o lado.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun lembrarRegraRolagemGrade(): BringIntoViewSpec {
    val densidade = LocalDensity.current
    val reduzir = LocalReduzirMovimento.current
    return remember(densidade, reduzir) {
        val margemTopoPx = with(densidade) { 24.dp.toPx() }
        val margemBasePx = with(densidade) { 28.dp.toPx() }
        val toleranciaPx = with(densidade) { 14.dp.toPx() }
        object : BringIntoViewSpec {
            override val scrollAnimationSpec: AnimationSpec<Float> =
                tweenMov(360, reduzir)

            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float,
            ): Float {
                val limiteTopo = margemTopoPx
                val limiteBase = containerSize - margemBasePx
                return when {
                    offset < limiteTopo - toleranciaPx -> offset - limiteTopo
                    offset + size > limiteBase + toleranciaPx -> (offset + size) - limiteBase
                    else -> 0f
                }
            }
        }
    }
}

/**
 * Garante que Direita e Esquerda sempre alcancem o próximo/anterior cartão da fileira,
 * mesmo quando o item ainda não foi composto além da borda (beyondBounds) durante uma
 * rolagem em andamento ou com o item cortado na borda da tela.
 */
@Composable
fun Modifier.navegacaoHorizontalFileira(
    estadoLista: LazyListState,
    quantidade: Int,
    indiceAtual: () -> Int,
    idDoIndice: (Int) -> String,
    registro: RegistroFoco,
): Modifier {
    val escopo = rememberCoroutineScope()
    return this.onPreviewKeyEvent { evento ->
        if (evento.type != KeyEventType.KeyDown || quantidade <= 1) return@onPreviewKeyEvent false
        val passo = when (evento.key) {
            Key.DirectionRight -> 1
            Key.DirectionLeft -> -1
            else -> return@onPreviewKeyEvent false
        }
        val atual = indiceAtual().coerceIn(0, quantidade - 1)
        val proximo = atual + passo
        if (proximo !in 0 until quantidade) {
            return@onPreviewKeyEvent passo > 0
        }
        val proximoId = idDoIndice(proximo)
        if (registro.focar(proximoId)) {
            true
        } else {
            escopo.launch {
                val passoPx = estadoLista.layoutInfo.visibleItemsInfo
                    .firstOrNull()
                    ?.let { (it.size + estadoLista.layoutInfo.mainAxisItemSpacing).toFloat() }
                    ?: 300f
                estadoLista.scrollBy(passo * passoPx)
                val focou = tentarFocarRepetindo(tentativas = 4) { registro.focar(proximoId) }
                if (!focou) {
                    estadoLista.scrollToItem(proximo)
                    tentarFocarRepetindo(tentativas = 4) { registro.focar(proximoId) }
                }
            }
            true
        }
    }
}

/** Deslocamento vertical do título quando a fileira ganha foco, mantendo >= 4 dp de folga acima do cartão escalado. */
internal fun deslocamentoTituloFileiraDp(alturaCartaoDp: Float, escalaFoco: Float): Float =
    (alturaCartaoDp * (escalaFoco - 1f) / 2f) + 4f

@Composable
private fun TituloFileiraAnimado(
    texto: String,
    ativo: () -> Boolean,
    alturaCartaoDp: Float,
    escalaFoco: Float,
    tag: String,
) {
    val dentro = ativo()
    val corTitulo by animateColorAsState(
        targetValue = if (dentro) Cores.tituloFileiraAtiva else Cores.tituloFileiraInativa,
        animationSpec = tweenMov(180),
        label = "corTituloFileira",
    )
    val subidaState = animateDpAsState(
        targetValue = if (dentro) deslocamentoTituloFileiraDp(alturaCartaoDp, escalaFoco).dp else 0.dp,
        animationSpec = tweenMov(180),
        label = "subidaTituloFileira",
    )
    Texto(
        texto,
        Textos.tituloFileira,
        cor = corTitulo,
        modifier = Modifier
            .padding(start = Formas.margemHorizontal)
            .graphicsLayer { translationY = -subidaState.value.toPx() }
            .testTag(tag),
    )
}

@Composable
private fun TituloFileiraClicavel(
    texto: String,
    ativo: () -> Boolean,
    focado: Boolean,
    focavel: Boolean,
    foco: FocusRequester,
    alturaCartaoDp: Float,
    escalaFoco: Float,
    tag: String,
    aoMudarFoco: (Boolean) -> Unit,
    aoClicar: () -> Unit,
) {
    val dentro = ativo()
    val corTitulo by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoTexto
            dentro -> Cores.tituloFileiraAtiva
            else -> Cores.tituloFileiraInativa
        },
        animationSpec = tweenMov(180),
        label = "corTituloClicavel",
    )
    val subidaState = animateDpAsState(
        targetValue = if (dentro && !focado) deslocamentoTituloFileiraDp(alturaCartaoDp, escalaFoco).dp else 0.dp,
        animationSpec = tweenMov(180),
        label = "subidaTituloClicavel",
    )
    val escala by animateFloatAsState(
        targetValue = if (focado) 1.03f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaTituloClicavel",
    )
    Row(
        Modifier
            .padding(start = Formas.margemHorizontal, bottom = 4.dp)
            .graphicsLayer {
                translationY = -subidaState.value.toPx()
                scaleX = escala
                scaleY = escala
            }
            .testTag(tag)
            .focusRequester(foco)
            .focusProperties {
                canFocus = focavel
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
            }
            .onFocusChanged { aoMudarFoco(it.isFocused) }
            .clip(CircleShape)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = if (dentro) 0.08f else 0.04f))
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Texto(texto, Textos.tituloFileira, cor = corTitulo)
        IconeChevronDireita(corTitulo, Modifier.padding(top = 1.dp).width(14.dp).height(14.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileiraAnime(
    fileiraId: String,
    titulo: String,
    animes: List<Anime>,
    nomesGeneros: Map<String, String>,
    registro: RegistroFoco,
    navegouPorTecla: () -> Boolean,
    estadoLista: LazyListState,
    aoFocar: (String, ItemFoco) -> Unit,
    aoFocarNaFileira: () -> Unit,
    aoClicar: (Anime) -> Unit,
    aoAbrirMenu: () -> Unit = {},
    aoClicarTitulo: (() -> Unit)? = null,
    aoFocarTitulo: (() -> Unit)? = null,
    tituloFocavel: Boolean = false,
) {
    contadorComposicaoFileiraAnime++
    var indiceLembrado by rememberSaveable { mutableIntStateOf(0) }
    val memoria = remember { MemoriaFocoDoGrupo() }
    val focoTitulo = remember(fileiraId) { FocusRequester() }
    var tituloFocado by remember { mutableStateOf(false) }

    EfeitoDeAjuste(memoria, animes.size, { "a:$fileiraId:${animes[it].id}" }, registro)
    if (aoClicarTitulo != null) {
        DisposableEffect(fileiraId, focoTitulo) {
            registro.registrar("titulo:$fileiraId", focoTitulo)
            onDispose { registro.remover("titulo:$fileiraId", focoTitulo) }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { estado ->
                memoria.aoMudarFocoDoGrupo(
                    comFoco = estado.hasFocus,
                    indiceLembrado = indiceLembrado,
                    ajustar = navegouPorTecla(),
                    aoPerderFoco = {},
                )
            },
    ) {
        if (aoClicarTitulo != null) {
            TituloFileiraClicavel(
                texto = titulo,
                ativo = { memoria.dentro || tituloFocado },
                focado = tituloFocado,
                focavel = tituloFocavel || tituloFocado,
                foco = focoTitulo,
                alturaCartaoDp = 195f,
                escalaFoco = 1.1f,
                tag = "titulo:$fileiraId",
                aoMudarFoco = {
                    tituloFocado = it
                    if (it) {
                        aoFocarTitulo?.invoke()
                        aoFocarNaFileira()
                    }
                },
                aoClicar = aoClicarTitulo,
            )
        } else {
            TituloFileiraAnimado(
                texto = titulo,
                ativo = { memoria.dentro },
                alturaCartaoDp = 195f,
                escalaFoco = 1.1f,
                tag = "titulo:$fileiraId",
            )
        }
        val regraFileira = lembrarRegraRolagemFileira()
        CompositionLocalProvider(LocalBringIntoViewSpec provides regraFileira) {
            LazyRow(
                state = estadoLista,
                modifier = Modifier.navegacaoHorizontalFileira(
                    estadoLista = estadoLista,
                    quantidade = animes.size,
                    indiceAtual = { indiceLembrado },
                    idDoIndice = { "a:$fileiraId:${animes[it].id}" },
                    registro = registro,
                ),
                contentPadding = PaddingValues(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal,
                    top = 3.dp,
                    bottom = 10.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
            ) {
                itemsIndexed(animes, key = { _, a -> a.id }) { indice, anime ->
                    val id = "a:$fileiraId:${anime.id}"
                    val foco = remember(id) { FocusRequester() }
                    val generoPrincipal = anime.generos.firstOrNull()?.let { nomesGeneros[it] }
                    CartaoAnime(
                        id = id,
                        anime = anime,
                        generoPrincipal = generoPrincipal,
                        foco = foco,
                        registro = registro,
                        aoFocar = {
                            memoria.aoFocarItem(indice)
                            indiceLembrado = indice
                            aoFocar(id, ItemFoco(anime))
                            aoFocarNaFileira()
                        },
                        aoClicar = { aoClicar(anime) },
                        aoEsquerda = if (indice == 0) aoAbrirMenu else null,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileiraContinuar(
    itens: List<Continuar>,
    registro: RegistroFoco,
    navegouPorTecla: () -> Boolean,
    estadoLista: LazyListState,
    aoFocar: (String, ItemFoco) -> Unit,
    aoFocarNaFileira: () -> Unit,
    aoClicar: (Continuar) -> Unit,
    aoAbrirMenu: () -> Unit = {},
    aoMarcarAssistido: suspend (Continuar) -> Unit = {},
    aoIrParaAnime: (Continuar) -> Unit = {},
    aoMenuMudou: (Boolean) -> Unit = {},
    escala: Float = ESCALA_CONTINUAR_INICIO,
) {
    val largura = LARGURA_CONTINUAR * escala
    val altura = ALTURA_CONTINUAR * escala
    var indiceLembrado by rememberSaveable { mutableIntStateOf(0) }
    val memoria = remember { MemoriaFocoDoGrupo() }
    var menuAbertoNaFileira by remember { mutableStateOf(false) }
    val itensAtuais by rememberUpdatedState(itens)
    val escopo = rememberCoroutineScope()

    EfeitoDeAjuste(memoria, itens.size, { "c:${itens[it].anime.id}" }, registro)

    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { estado ->
                memoria.aoMudarFocoDoGrupo(
                    comFoco = estado.hasFocus,
                    indiceLembrado = indiceLembrado,
                    ajustar = navegouPorTecla(),
                    aoPerderFoco = {},
                )
            },
    ) {
        TituloFileiraAnimado(
            texto = "Continuar assistindo",
            ativo = { memoria.dentro },
            alturaCartaoDp = altura.value,
            escalaFoco = 1.1f,
            tag = "titulo:continuar",
        )
        val regraFileira = lembrarRegraRolagemFileira()
        CompositionLocalProvider(LocalBringIntoViewSpec provides regraFileira) {
            LazyRow(
                state = estadoLista,
                modifier = Modifier
                    // Com o menu do card aberto, Esquerda/Direita ficam no menu (não trocam de card).
                    .onPreviewKeyEvent { evento ->
                        menuAbertoNaFileira && evento.type == KeyEventType.KeyDown &&
                            (evento.key == Key.DirectionLeft || evento.key == Key.DirectionRight)
                    }
                    .navegacaoHorizontalFileira(
                        estadoLista = estadoLista,
                        quantidade = itens.size,
                        indiceAtual = { indiceLembrado },
                        idDoIndice = { "c:${itens[it].anime.id}" },
                        registro = registro,
                    ),
                contentPadding = PaddingValues(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal,
                    // Folga para a escala de foco (1,1x) e o contorno: o card maior não pode ser cortado.
                    top = 16.dp + altura * 0.05f,
                    bottom = 12.dp + altura * 0.05f,
                ),
                horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
            ) {
                itemsIndexed(itens, key = { _, c -> "${c.anime.id}:${c.episodio.id}" }) { indice, item ->
                    val foco = remember(item.anime.id) { FocusRequester() }
                    CartaoContinuar(
                        continuar = item,
                        foco = foco,
                        largura = largura,
                        altura = altura,
                        registro = registro,
                        aoFocar = {
                            memoria.aoFocarItem(indice)
                            indiceLembrado = indice
                            aoFocar("c:${item.anime.id}", ItemFoco(item.anime, item.episodio))
                            aoFocarNaFileira()
                        },
                        aoClicar = { aoClicar(item) },
                        aoEsquerda = if (indice == 0) aoAbrirMenu else null,
                        aoIrParaAnime = { aoIrParaAnime(item) },
                        aoMenuMudou = {
                            menuAbertoNaFileira = it
                            aoMenuMudou(it)
                        },
                        afastar = (indice - indiceLembrado).takeIf { memoria.dentro && it in -1..1 } ?: 0,
                        aoMarcarAssistido = {
                            escopo.launch {
                                aoMarcarAssistido(item)
                                // Aguarda a lista nova compor e devolve o foco (o card saiu ou passou ao próximo).
                                repeat(2) { withFrameNanos { } }
                                val atuais = itensAtuais
                                if (atuais.isNotEmpty()) {
                                    val alvo = "c:${atuais[indice.coerceIn(0, atuais.size - 1)].anime.id}"
                                    tentarFocarRepetindo(tentativas = 10) { registro.focar(alvo) }
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileiraGeneros(
    generos: List<Genero>,
    registro: RegistroFoco,
    navegouPorTecla: () -> Boolean,
    estadoLista: LazyListState,
    aoFocar: (Genero) -> Unit,
    aoFocarNaFileira: () -> Unit,
    aoClicar: (Genero) -> Unit,
    aoAbrirMenu: () -> Unit = {},
) {
    var indiceLembrado by rememberSaveable { mutableIntStateOf(0) }
    val memoria = remember { MemoriaFocoDoGrupo() }

    EfeitoDeAjuste(memoria, generos.size, { "g:${generos[it].id}" }, registro)

    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { estado ->
                memoria.aoMudarFocoDoGrupo(
                    comFoco = estado.hasFocus,
                    indiceLembrado = indiceLembrado,
                    ajustar = navegouPorTecla(),
                    aoPerderFoco = {},
                )
            },
    ) {
        TituloFileiraAnimado(
            texto = "Gêneros",
            ativo = { memoria.dentro },
            alturaCartaoDp = 115f,
            escalaFoco = 1.1f,
            tag = "titulo:generos",
        )
        val regraFileira = lembrarRegraRolagemFileira()
        CompositionLocalProvider(LocalBringIntoViewSpec provides regraFileira) {
            LazyRow(
                state = estadoLista,
                modifier = Modifier.navegacaoHorizontalFileira(
                    estadoLista = estadoLista,
                    quantidade = generos.size,
                    indiceAtual = { indiceLembrado },
                    idDoIndice = { "g:${generos[it].id}" },
                    registro = registro,
                ),
                contentPadding = PaddingValues(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal,
                    top = 16.dp,
                    bottom = 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
            ) {
                itemsIndexed(generos, key = { _, g -> g.id }) { indice, genero ->
                    val id = "g:${genero.id}"
                    val foco = remember(id) { FocusRequester() }
                    var focado by remember { mutableStateOf(false) }
                    DisposableEffect(id) {
                        registro.registrar(id, foco)
                        onDispose { registro.remover(id, foco) }
                    }
                    Box(
                        Modifier
                            .width(205.dp)
                            .height(115.dp)
                            .focoCartao(focado)
                            .background(Cores.superficie)
                            .testTag(id)
                            .focusRequester(foco)
                            .onFocusChanged {
                                focado = it.isFocused
                                if (it.isFocused) {
                                    memoria.aoFocarItem(indice)
                                    indiceLembrado = indice
                                    aoFocar(genero)
                                    aoFocarNaFileira()
                                }
                            }
                            .focusable()
                            .then(if (indice == 0) Modifier.aoEsquerda(aoAbrirMenu) else Modifier)
                            .aoConfirmar { aoClicar(genero) },
                    ) {
                        AsyncImage(
                            model = genero.imagem,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(64.dp)
                                .background(DegradeBaseGenero),
                        )
                        Texto(
                            genero.nome,
                            Textos.tituloCartao,
                            Cores.texto,
                            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                            maxLinhas = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * F4: fileira de ações focáveis (botões em pílula) usada na Minha área.
 * Cada ação é registrada no [registro] com o id "acao:[secaoId]:[acaoId]".
 */
@Composable
fun FileiraAcoes(
    secaoId: String,
    acoes: List<AcaoFileira>,
    registro: RegistroFoco,
    aoFocar: (String) -> Unit,
    aoFocarNaFileira: () -> Unit,
    aoClicar: (AcaoFileira) -> Unit,
) {
    if (acoes.isEmpty()) return
    val focos = remember(acoes) { acoes.map { FocusRequester() } }
    DisposableEffect(secaoId, acoes) {
        acoes.forEachIndexed { indice, acao ->
            registro.registrar("acao:$secaoId:${acao.id}", focos[indice])
        }
        onDispose {
            acoes.forEachIndexed { indice, acao ->
                registro.remover("acao:$secaoId:${acao.id}", focos[indice])
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Formas.margemHorizontal),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        acoes.forEachIndexed { indice, acao ->
            val id = "acao:$secaoId:${acao.id}"
            var focado by remember { mutableStateOf(false) }
            val forma = RoundedCornerShape(8.dp)
            Box(
                Modifier
                    .height(40.dp)
                    .testTag(id)
                    .focusRequester(focos[indice])
                    .focusProperties {
                        left = if (indice > 0) focos[indice - 1] else FocusRequester.Cancel
                        right = if (indice < acoes.lastIndex) focos[indice + 1] else FocusRequester.Cancel
                        up = FocusRequester.Cancel
                        down = FocusRequester.Cancel
                    }
                    .onFocusChanged {
                        focado = it.isFocused
                        if (it.isFocused) {
                            aoFocar(id)
                            aoFocarNaFileira()
                        }
                    }
                    .clip(forma)
                    .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.10f))
                    .border(1.dp, Cores.bordaVidro, forma)
                    .focusable()
                    .aoConfirmar { aoClicar(acao) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Texto(
                    acao.rotulo,
                    Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    if (focado) Cores.focoTexto else Cores.texto,
                    maxLinhas = 1,
                )
            }
        }
    }
}
