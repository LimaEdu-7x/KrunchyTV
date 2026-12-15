package dev.krunchytv.tv.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as CanvasAndroid
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.transformations
import coil3.size.Size as TamanhoCoil
import coil3.toBitmap
import coil3.transform.Transformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal const val FUNDO_PERFIL_LARGURA_MAX_PX = 1920
internal const val FUNDO_PERFIL_ALTURA_MAX_PX = 1080
internal const val DURACAO_CROSSFADE_FUNDO_PERFIL_MS = 400
internal const val URL_FUNDO_BLUR_PADRAO = ""

/** Chaves internas de teste para validar URL, modo (imagem/blur) e crossfade do fundo de perfil. */
val ChaveFundoPerfilUrl = SemanticsPropertyKey<String>("FundoPerfilUrl")
val ChaveFundoPerfilModo = SemanticsPropertyKey<String>("FundoPerfilModo")
val ChaveFundoPerfilProgresso = SemanticsPropertyKey<Float>("FundoPerfilProgresso")

private data class CamadaFundoPerfil(
    val bitmap: ImageBitmap,
    val url: String,
    val ehBlur: Boolean,
)

internal fun pedidoFundoPerfil(
    contexto: Context,
    endereco: String,
    largura: Int,
    altura: Int,
): ImageRequest {
    val w = largura.coerceIn(1, FUNDO_PERFIL_LARGURA_MAX_PX)
    val h = altura.coerceIn(1, FUNDO_PERFIL_ALTURA_MAX_PX)
    return ImageRequest.Builder(contexto)
        .data(endereco)
        .size(w, h)
        .allowHardware(false)
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .transformations(FundoPerfilTransformation(Cores.fundo, w, h))
        .build()
}

/**
 * O wallpaper da Crunchyroll existe em vários recortes da mesma arte; usa o da resolução da tela
 * (1920x1080; 3840x2160 em telas 4K) em vez do recorte estreito de 1920x400.
 */
internal fun urlWallpaperDaTela(url: String, larguraTelaPx: Int): String {
    val resolucao = if (larguraTelaPx >= 3000) "3840x2160" else "1920x1080"
    return url.replace(Regex("/wallpaper/\\d+x\\d+/"), "/wallpaper/$resolucao/")
}

/**
 * Fundo do perfil: o wallpaper grande (1920x1080, ou 3840x2160 em telas 4K) em tela cheia com
 * center-crop, sem scrim cinza e sem camada desfocada. O contraste dos textos vem da sombra
 * no próprio texto (Ajustes 3, orientação da Pesquisa).
 */
internal class FundoPerfilTransformation(
    private val corFundo: Color,
    private val largura: Int,
    private val altura: Int,
) : Transformation() {
    override val cacheKey: String = "fundoPerfilV7:${corFundo.value}:$largura:$altura"

    override suspend fun transform(input: Bitmap, size: TamanhoCoil): Bitmap {
        val saida = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val tela = CanvasAndroid(saida)
        tela.drawColor(corFundo.toArgb())

        // Tela cheia mantendo a proporção (center-crop), sem escurecer nem desfocar.
        val escala = maxOf(largura / input.width.toFloat(), altura / input.height.toFloat())
        val larguraSrc = (largura / escala).roundToInt().coerceIn(1, input.width)
        val alturaSrc = (altura / escala).roundToInt().coerceIn(1, input.height)
        val esqSrc = ((input.width - larguraSrc) / 2).coerceIn(0, (input.width - larguraSrc).coerceAtLeast(0))
        val topoSrc = ((input.height - alturaSrc) / 2).coerceIn(0, (input.height - alturaSrc).coerceAtLeast(0))
        tela.drawBitmap(
            input,
            Rect(esqSrc, topoSrc, esqSrc + larguraSrc, topoSrc + alturaSrc),
            Rect(0, 0, largura, altura),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )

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
 * E5a: Fundo do perfil com carregamento via Coil (limitado a 1920x1080), crossfade suave (~400 ms)
 * sem piscar preto durante o carregamento e fallback automático para o blur de cores atual
 * quando o perfil não tem `fundo` ou a imagem falha.
 */
@Composable
fun FundoPerfil(
    urlFundo: String?,
    modifier: Modifier = Modifier,
    urlFundoBlur: String = URL_FUNDO_BLUR_PADRAO,
    larguraMaxPx: Int? = null,
    alturaMaxPx: Int? = null,
    tag: String = "perfis:fundo",
) {
    val contexto = LocalContext.current
    val reduzirMovimento = LocalReduzirMovimento.current
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }
    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current

    val larguraTelaPx = with(densidade) { configuracao.screenWidthDp.dp.roundToPx().coerceAtLeast(1) }
    val alturaTelaPx = with(densidade) { configuracao.screenHeightDp.dp.roundToPx().coerceAtLeast(1) }
    val larguraDecod = (larguraMaxPx ?: larguraTelaPx).coerceIn(1, FUNDO_PERFIL_LARGURA_MAX_PX)
    val alturaDecod = (alturaMaxPx ?: alturaTelaPx).coerceIn(1, FUNDO_PERFIL_ALTURA_MAX_PX)

    val urlLimpa = urlFundo?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { urlWallpaperDaTela(it, larguraTelaPx) }

    var camadaA by remember { mutableStateOf<CamadaFundoPerfil?>(null) }
    var camadaB by remember { mutableStateOf<CamadaFundoPerfil?>(null) }
    var chaveExibida by remember { mutableStateOf<String?>(null) }
    val alfa = remember { Animatable(1f) }

    LaunchedEffect(urlLimpa, urlFundoBlur, larguraDecod, alturaDecod) {
        // Sem arte de fundo (nada de imagem fixa de outro anime): fundo neutro.
        if (urlLimpa == null && urlFundoBlur.isBlank()) {
            camadaA = null
            camadaB = null
            chaveExibida = null
            return@LaunchedEffect
        }
        val alvoChave = urlLimpa ?: "blur:$urlFundoBlur"
        if (alvoChave == chaveExibida && camadaA != null && camadaB == null) {
            return@LaunchedEffect
        }

        val carregadaImagem: CamadaFundoPerfil? = if (urlLimpa != null) {
            try {
                val res = carregador.execute(pedidoFundoPerfil(contexto, urlLimpa, larguraDecod, alturaDecod))
                (res as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()?.let { bmp ->
                    CamadaFundoPerfil(bitmap = bmp, url = urlLimpa, ehBlur = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else {
            null
        }

        val novaCamada: CamadaFundoPerfil? = carregadaImagem ?: try {
            val res = carregador.execute(pedidoArteDesfocada(contexto, urlFundoBlur, larguraDecod, alturaDecod))
            (res as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()?.let { bmp ->
                CamadaFundoPerfil(bitmap = bmp, url = "", ehBlur = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        if (novaCamada == null) return@LaunchedEffect

        val visivel = if (camadaB != null && alfa.value >= 0.5f) camadaB else camadaA
        when {
            visivel == null -> {
                camadaA = novaCamada
                camadaB = null
                alfa.snapTo(1f)
                chaveExibida = alvoChave
            }
            visivel.url == novaCamada.url && visivel.ehBlur == novaCamada.ehBlur -> {
                camadaA = novaCamada
                camadaB = null
                alfa.snapTo(1f)
                chaveExibida = alvoChave
            }
            reduzirMovimento -> {
                camadaA = novaCamada
                camadaB = null
                alfa.snapTo(1f)
                chaveExibida = alvoChave
            }
            else -> {
                camadaA = visivel
                camadaB = novaCamada
                alfa.snapTo(0f)
                alfa.animateTo(1f, tween(DURACAO_CROSSFADE_FUNDO_PERFIL_MS, easing = CurvaMovimento))
                camadaA = novaCamada
                camadaB = null
                chaveExibida = alvoChave
            }
        }
    }

    val camadaAtualSemantica = camadaB ?: camadaA
    val modoSemantico = when {
        camadaAtualSemantica == null -> "gradiente"
        camadaAtualSemantica.ehBlur -> "blur"
        else -> "imagem"
    }
    val progressoSemantico = if (camadaB != null) alfa.value else 1f

    Canvas(
        modifier
            .testTag(tag)
            .semantics {
                this[ChaveFundoPerfilUrl] = camadaAtualSemantica?.url ?: ""
                this[ChaveFundoPerfilModo] = modoSemantico
                this[ChaveFundoPerfilProgresso] = progressoSemantico
            },
    ) {
        val dst = IntSize(
            size.width.roundToInt().coerceAtLeast(1),
            size.height.roundToInt().coerceAtLeast(1),
        )
        val a = camadaA
        val b = camadaB
        if (a == null && b == null) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF2B2E44), Color(0xFF14151A)),
                    radius = size.maxDimension * 0.72f,
                ),
            )
            return@Canvas
        }
        val alfaB = if (b != null) alfa.value.coerceIn(0f, 1f) else 0f
        if (a != null) {
            drawImage(image = a.bitmap, dstSize = dst, alpha = 1f)
            if (a.ehBlur) {
                drawRect(Color(0xFF101116).copy(alpha = 0.54f * (1f - alfaB)))
            }
        }
        if (b != null) {
            drawImage(image = b.bitmap, dstSize = dst, alpha = alfaB)
            if (b.ehBlur) {
                drawRect(Color(0xFF101116).copy(alpha = 0.54f * alfaB))
            }
        }
    }
}

/**
 * Avatar circular reutilizável para pílula, menu lateral, escolher perfil e Ajustes.
 * Mostra gradiente + inicial como base e carrega a imagem do perfil por cima quando houver.
 */
@Composable
fun AvatarPerfil(
    perfil: PerfilUsuario,
    tamanho: Dp,
    modifier: Modifier = Modifier,
    tamanhoLetraSp: Float = (tamanho.value * 0.42f).coerceIn(10f, 44f),
) {
    Box(
        modifier
            .size(tamanho)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    0f to perfil.corInicio,
                    1f to perfil.corFim,
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = perfil.inicial,
            estilo = Textos.tituloDestaque.copy(
                fontSize = tamanhoLetraSp.sp,
                lineHeight = (tamanhoLetraSp * 1.1f).sp,
                fontWeight = FontWeight.Bold,
            ),
            cor = Color.White,
            maxLinhas = 1,
        )
        if (!perfil.avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = perfil.avatarUrl,
                contentDescription = perfil.nome,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Anel escuro entre o aro branco de foco (3 dp) e a imagem: sem ele o aro some em avatar de
 * borda branca. Vem depois do `border` branco na cadeia, por isso é desenhado por baixo dele.
 */
internal fun Modifier.separadorDoAro(focado: Boolean, forma: Shape): Modifier =
    if (focado) border(5.dp, Color.Black.copy(alpha = 0.85f), forma) else this

private sealed interface ModoTelaPerfis {
    data object Escolher : ModoTelaPerfis
    data object Gerenciar : ModoTelaPerfis
    data class Editar(
        val perfil: PerfilUsuario?,
        val origemGerenciar: Boolean,
    ) : ModoTelaPerfis
}

/**
 * R22 A / R23-4 / E5a / E5c: Tela "Quem está assistindo?" no estilo Apple TV,
 * agora com "Adicionar perfil" (quando abaixo do limite), "Gerenciar perfis" com lápis
 * sobre cada avatar e fluxo completo de Editar / Novo perfil.
 * - Voltar: Editar → Gerenciar → Quem está assistindo, sempre devolvendo o foco ao mesmo avatar.
 * - Voltar na tela inicial nunca fecha o app.
 */
@Composable
fun TelaEscolherPerfil(
    perfisRepositorio: PerfisRepositorio,
    telaInicial: Boolean,
    aoEscolherPerfil: (PerfilUsuario) -> Unit,
    aoVoltar: () -> Unit,
    aoIrParaLogin: () -> Unit = {},
    urlFundoBlur: String = URL_FUNDO_BLUR_PADRAO,
    perfisGerenciamento: PerfisGerenciamento? = perfisRepositorio as? PerfisGerenciamento,
    aoAtualizarPerfilAtual: ((PerfilUsuario) -> Unit)? = null,
) {
    val contexto = LocalContext.current
    val reduzirMovimento = LocalReduzirMovimento.current
    // Estado observável: lista vem do repositório e recompõe quando ele carrega.
    val limitePerfis = (perfisGerenciamento?.limitePerfis ?: perfisRepositorio.limitePerfis)
        .coerceAtLeast(1)
    val perfis = perfisRepositorio.listar().take(limitePerfis)

    // Ao abrir a tela (depois do login ou com sessão salva), busca de novo.
    LaunchedEffect(Unit) { perfisRepositorio.tentarDeNovo() }

    // Sem perfis (falha real em release): só o fundo e o popup de erro, sem dados falsos.
    if (perfis.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF14151A))
                .testTag("perfis:tela"),
        ) {
            FundoPerfil(urlFundo = null, modifier = Modifier.fillMaxSize())
            val erro = perfisRepositorio.erro
            if (erro != null) {
                val erroDeSessao = erro.id == CatalogoErros.SessaoExpirada.id || erro.id == "KTV-CR-01"
                PopupErroTV(
                    erro = erro,
                    focoTentar = remember { FocusRequester() },
                    aoTentar = { perfisRepositorio.tentarDeNovo() },
                    // Sessão revogada volta ao login; o resto tenta de novo.
                    aoFechar = { if (erroDeSessao) aoIrParaLogin() else perfisRepositorio.tentarDeNovo() },
                )
            }
        }
        return
    }

    val perfilAtual = perfisRepositorio.atual()

    var modo by remember { mutableStateOf<ModoTelaPerfis>(ModoTelaPerfis.Escolher) }
    var ultimoPerfilIdFocado by remember(perfilAtual.id) { mutableStateOf(perfilAtual.id) }
    var focarAdicionarAoVoltar by remember { mutableStateOf(false) }

    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0 && avisoToast != null) {
            delay(2_600L)
            avisoToast = null
        }
    }

    fun mostrarAviso(msg: String) {
        avisoToast = msg
        avisoSeq++
    }

    val modoAtual = modo
    if (modoAtual is ModoTelaPerfis.Editar && perfisGerenciamento != null) {
        TelaEditarPerfil(
            perfilInicial = modoAtual.perfil,
            gerenciamento = perfisGerenciamento,
            aoSalvarComSucesso = { perfilSalvo, mensagem ->
                ultimoPerfilIdFocado = perfilSalvo.id
                focarAdicionarAoVoltar = false
                // A lista é uma cópia em memória: recarrega antes de sair, senão o editor reabre com o
                // valor velho (um fundo nulo antigo apagaria o recém-escolhido). Se o salvo é o atual,
                // vale o que acabou de voltar.
                // Antes de recarregar: se a recarga falhar, a tela sai e o perfil atual já está certo.
                val atual = perfisRepositorio.atual()
                aoAtualizarPerfilAtual?.invoke(if (perfilSalvo.id == atual.id) perfilSalvo else atual)
                perfisRepositorio.recarregar()
                mostrarAviso(mensagem)
                modo = if (modoAtual.origemGerenciar) {
                    ModoTelaPerfis.Gerenciar
                } else {
                    ModoTelaPerfis.Escolher
                }
            },
            aoApagarComSucesso = { perfilApagadoId, mensagem ->
                val restantes = perfisRepositorio.listar().filterNot { it.id == perfilApagadoId }
                val atual = perfisRepositorio.atual()
                perfisRepositorio.recarregar()
                if (ultimoPerfilIdFocado == perfilApagadoId) {
                    ultimoPerfilIdFocado = restantes.firstOrNull()?.id ?: ""
                }
                focarAdicionarAoVoltar = false
                aoAtualizarPerfilAtual?.invoke(
                    if (atual.id == perfilApagadoId) restantes.firstOrNull() ?: atual else atual,
                )
                mostrarAviso(mensagem)
                modo = ModoTelaPerfis.Gerenciar
            },
            aoCancelar = {
                if (modoAtual.origemGerenciar) {
                    modoAtual.perfil?.id?.let { ultimoPerfilIdFocado = it }
                    focarAdicionarAoVoltar = false
                    modo = ModoTelaPerfis.Gerenciar
                } else {
                    focarAdicionarAoVoltar = true
                    modo = ModoTelaPerfis.Escolher
                }
            },
            urlFundoBlur = urlFundoBlur,
        )
        return
    }

    val emGerenciar = modoAtual == ModoTelaPerfis.Gerenciar
    val podeGerenciar = perfisGerenciamento != null
    val mostrarAdicionar = !emGerenciar && podeGerenciar && perfis.size < limitePerfis
    val totalFileira = perfis.size + if (mostrarAdicionar) 1 else 0

    val focosFileira = remember(totalFileira, emGerenciar) { List(totalFileira.coerceAtLeast(1)) { FocusRequester() } }
    val focoBotaoInferior = remember(emGerenciar) { FocusRequester() }

    val indiceAlvoInicial = remember(perfis, ultimoPerfilIdFocado, focarAdicionarAoVoltar, mostrarAdicionar, emGerenciar) {
        if (!emGerenciar && focarAdicionarAoVoltar && mostrarAdicionar) {
            perfis.size
        } else {
            perfis.indexOfFirst { it.id == ultimoPerfilIdFocado }
                .takeIf { it >= 0 }
                ?: perfis.indexOfFirst { it.id == perfilAtual.id }.coerceAtLeast(0)
        }
    }
    var indiceFocado by remember(emGerenciar, totalFileira) { mutableIntStateOf(indiceAlvoInicial.coerceIn(0, (totalFileira - 1).coerceAtLeast(0))) }
    val perfilEmFoco = perfis.getOrNull(indiceFocado)

    // Entrada suave (fade + escala 200 ms, desligada se reduzirMovimento).
    val entrada = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    LaunchedEffect(reduzirMovimento) {
        if (reduzirMovimento) {
            entrada.snapTo(1f)
        } else {
            entrada.snapTo(0f)
            entrada.animateTo(1f, tween(200, easing = CurvaMovimento))
        }
    }

    // Restaura foco ao entrar na tela ou trocar entre Escolher / Gerenciar / voltar de Editar.
    LaunchedEffect(modoAtual, perfis.size, mostrarAdicionar) {
        val alvoIdx = indiceAlvoInicial.coerceIn(0, focosFileira.lastIndex)
        indiceFocado = alvoIdx
        focarAdicionarAoVoltar = false
        tentarFocarRepetindo(6) {
            focosFileira[alvoIdx].tentarFocar()
        }
    }

    // Pré-carrega somente o fundo dos perfis vizinhos para crossfade imediato sem piscar.
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }
    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current
    val larguraDecod = with(densidade) {
        configuracao.screenWidthDp.dp.roundToPx().coerceIn(1, FUNDO_PERFIL_LARGURA_MAX_PX)
    }
    val alturaDecod = with(densidade) {
        configuracao.screenHeightDp.dp.roundToPx().coerceIn(1, FUNDO_PERFIL_ALTURA_MAX_PX)
    }
    LaunchedEffect(indiceFocado, perfis, larguraDecod, alturaDecod) {
        listOf(indiceFocado - 1, indiceFocado + 1)
            .mapNotNull { perfis.getOrNull(it)?.fundo?.trim()?.takeIf(String::isNotEmpty) }
            .map { urlWallpaperDaTela(it, larguraDecod) }
            .distinct()
            .forEach { urlVizinho ->
                carregador.enqueue(pedidoFundoPerfil(contexto, urlVizinho, larguraDecod, alturaDecod))
            }
    }

    BackHandler(enabled = true) {
        if (emGerenciar) {
            focarAdicionarAoVoltar = false
            modo = ModoTelaPerfis.Escolher
        } else if (!telaInicial) {
            aoVoltar()
        }
    }

    val tamanhoAvatar = if (totalFileira <= 5) 136.dp else 116.dp
    val espacoItens = if (totalFileira <= 5) 28.dp else 20.dp

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF14151A))
            .testTag(if (emGerenciar) "perfis:gerenciar:tela" else "perfis:tela"),
    ) {
        FundoPerfil(
            urlFundo = perfilEmFoco?.fundo,
            urlFundoBlur = urlFundoBlur,
            modifier = Modifier.fillMaxSize(),
            tag = "perfis:fundo",
        )

        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = entrada.value
                    alpha = p
                    val s = if (reduzirMovimento) 1f else 0.98f + 0.02f * p
                    scaleX = s
                    scaleY = s
                }
                .padding(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal,
                    top = 36.dp,
                    bottom = 28.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                Column(
                    modifier = Modifier
                        .drawBehind {
                            val rx = size.width * 0.62f
                            val ry = size.height * 0.95f
                            if (rx > 0f && ry > 0f) {
                                scale(scaleX = 1f, scaleY = ry / rx, pivot = center) {
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            0f to Color(0xFF101116).copy(alpha = 0.56f),
                                            0.55f to Color(0xFF101116).copy(alpha = 0.34f),
                                            1f to Color.Transparent,
                                            center = center,
                                            radius = rx,
                                        ),
                                        radius = rx,
                                        center = center,
                                    )
                                }
                            }
                        }
                        .padding(horizontal = 36.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Texto(
                        texto = if (emGerenciar) "Gerenciar perfis" else "Quem está assistindo?",
                        estilo = Textos.tituloDestaque.copy(
                            fontSize = 32.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Bold,
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.78f),
                                offset = Offset(0f, 2f),
                                blurRadius = 10f,
                            ),
                        ),
                        cor = Cores.texto,
                        modifier = Modifier.testTag(if (emGerenciar) "perfis:gerenciar:titulo" else "perfis:titulo"),
                    )
                    if (emGerenciar) {
                        Texto(
                            texto = "Selecione um perfil para editar nome, avatar ou fundo.",
                            estilo = Textos.apoio.copy(
                                fontSize = 14.sp,
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.72f),
                                    offset = Offset(0f, 1f),
                                    blurRadius = 8f,
                                ),
                            ),
                            cor = Cores.texto72,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(espacoItens),
                    verticalAlignment = Alignment.Top,
                ) {
                    perfis.forEachIndexed { idx, perfil ->
                        val itemTag = if (emGerenciar) {
                            "perfis:gerenciar:item:${perfil.id}"
                        } else {
                            "perfis:item:${perfil.id}"
                        }
                        ItemAvatarPerfil(
                            nome = perfil.nome,
                            tamanho = tamanhoAvatar,
                            reduzirMovimento = reduzirMovimento,
                            foco = focosFileira[idx],
                            tag = itemTag,
                            aoFocar = {
                                indiceFocado = idx
                                ultimoPerfilIdFocado = perfil.id
                            },
                            aoEsquerda = {
                                if (idx > 0) focosFileira[idx - 1].tentarFocar()
                            },
                            aoDireita = {
                                if (idx < totalFileira - 1) focosFileira[idx + 1].tentarFocar()
                            },
                            aoDescer = {
                                if (podeGerenciar) focoBotaoInferior.tentarFocar()
                            },
                            aoConfirmar = {
                                if (emGerenciar) {
                                    ultimoPerfilIdFocado = perfil.id
                                    modo = ModoTelaPerfis.Editar(
                                        perfil = perfil,
                                        origemGerenciar = true,
                                    )
                                } else {
                                    aoEscolherPerfil(perfil)
                                }
                            },
                        ) { focado ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                AvatarPerfil(perfil = perfil, tamanho = tamanhoAvatar)
                                if (emGerenciar) {
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = if (focado) 0.42f else 0.52f))
                                            .testTag("perfis:gerenciar:lapis:${perfil.id}"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (focado) Cores.focoFundo else Color(0xFF1C1D23).copy(alpha = 0.88f),
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (focado) Color.White else Color.White.copy(alpha = 0.28f),
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            IconeLapis(
                                                cor = if (focado) Cores.focoTexto else Cores.texto,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (mostrarAdicionar) {
                        val idxAdicionar = perfis.size
                        ItemAvatarPerfil(
                            nome = "Adicionar perfil",
                            tamanho = tamanhoAvatar,
                            reduzirMovimento = reduzirMovimento,
                            foco = focosFileira[idxAdicionar],
                            tag = "perfis:adicionar",
                            aoFocar = {
                                indiceFocado = idxAdicionar
                            },
                            aoEsquerda = {
                                if (idxAdicionar > 0) focosFileira[idxAdicionar - 1].tentarFocar()
                            },
                            aoDireita = {},
                            aoDescer = {
                                if (podeGerenciar) focoBotaoInferior.tentarFocar()
                            },
                            aoConfirmar = {
                                modo = ModoTelaPerfis.Editar(
                                    perfil = null,
                                    origemGerenciar = false,
                                )
                            },
                        ) { focado ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        if (focado) Color.White.copy(alpha = 0.24f) else Cores.vidroPainel,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                IconeMaisPerfil(
                                    cor = Cores.texto,
                                    modifier = Modifier.size(40.dp),
                                )
                            }
                        }
                    }
                }

                if (podeGerenciar) {
                    Spacer(Modifier.height(2.dp))
                    BotaoSecundarioPerfis(
                        texto = if (emGerenciar) "Concluído" else "Gerenciar perfis",
                        foco = focoBotaoInferior,
                        tag = if (emGerenciar) "perfis:gerenciar:concluido" else "perfis:gerenciar",
                        aoSubir = {
                            val alvo = indiceFocado.coerceIn(0, focosFileira.lastIndex)
                            focosFileira[alvo].tentarFocar()
                        },
                        aoConfirmar = {
                            if (emGerenciar) {
                                focarAdicionarAoVoltar = false
                                modo = ModoTelaPerfis.Escolher
                            } else {
                                focarAdicionarAoVoltar = false
                                modo = ModoTelaPerfis.Gerenciar
                            }
                        },
                    )
                }
            }
        }

        // Falha ao escolher o perfil com a lista visível também mostra o popup.
        perfisRepositorio.erro?.let { erro ->
            val erroDeSessao = erro.id == CatalogoErros.SessaoExpirada.id || erro.id == "KTV-CR-01"
            PopupErroTV(
                erro = erro,
                focoTentar = remember { FocusRequester() },
                aoTentar = { perfisRepositorio.tentarDeNovo() },
                aoFechar = { if (erroDeSessao) aoIrParaLogin() else perfisRepositorio.limparErro() },
            )
        }

        AvisoToastTV(
            mensagem = avisoToast,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp),
        )
    }
}

@Composable
private fun BotaoSecundarioPerfis(
    texto: String,
    foco: FocusRequester,
    tag: String,
    aoSubir: () -> Unit,
    aoConfirmar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(Formas.botao)

    Box(
        Modifier
            .height(42.dp)
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoConfirmar)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Cores.vidroPainel)
            .border(
                width = if (focado) 3.dp else 1.dp,
                color = if (focado) Color.White else Color.White.copy(alpha = 0.22f),
                shape = forma,
            )
            .focusable()
            .padding(horizontal = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = texto,
            estilo = Textos.botao.copy(
                fontSize = 15.sp,
                fontWeight = if (focado) FontWeight.Bold else FontWeight.SemiBold,
            ),
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
        )
    }
}

@Composable
private fun IconeMaisPerfil(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val traco = size.minDimension * 0.11f
        val margem = size.minDimension * 0.16f
        val centroX = size.width / 2f
        val centroY = size.height / 2f
        drawLine(
            color = cor,
            start = Offset(centroX, margem),
            end = Offset(centroX, size.height - margem),
            strokeWidth = traco,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = cor,
            start = Offset(margem, centroY),
            end = Offset(size.width - margem, centroY),
            strokeWidth = traco,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun IconeLapis(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val traco = Stroke(
            width = size.minDimension * 0.10f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val corpo = Path().apply {
            moveTo(w * 0.68f, h * 0.14f)
            lineTo(w * 0.86f, h * 0.32f)
            lineTo(w * 0.34f, h * 0.84f)
            lineTo(w * 0.14f, h * 0.86f)
            lineTo(w * 0.16f, h * 0.66f)
            close()
        }
        drawPath(corpo, color = cor, style = traco)
        drawLine(
            color = cor,
            start = Offset(w * 0.56f, h * 0.26f),
            end = Offset(w * 0.74f, h * 0.44f),
            strokeWidth = traco.width,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun ItemAvatarPerfil(
    nome: String,
    tamanho: Dp,
    reduzirMovimento: Boolean,
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoDescer: () -> Unit,
    aoConfirmar: () -> Unit,
    conteudoAvatar: @Composable (focado: Boolean) -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.1f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaAvatarPerfil",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.width(tamanho + 12.dp),
    ) {
        Box(
            Modifier
                .size(tamanho)
                .graphicsLayer {
                    scaleX = escala
                    scaleY = escala
                    shadowElevation = if (focado) 22f else 0f
                    shape = CircleShape
                    clip = false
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
                            Key.DirectionLeft -> { aoEsquerda(); true }
                            Key.DirectionRight -> { aoDireita(); true }
                            Key.DirectionDown -> { aoDescer(); true }
                            Key.DirectionUp -> true
                            else -> false
                        }
                    } else false
                }
                .aoConfirmar(aoConfirmar)
                .clip(CircleShape)
                .border(
                    width = if (focado) 3.dp else 1.dp,
                    color = if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.16f),
                    shape = CircleShape,
                )
                .separadorDoAro(focado, CircleShape)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            conteudoAvatar(focado)
        }

        Texto(
            texto = nome,
            estilo = Textos.botao.copy(
                fontSize = 15.sp,
                fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.78f),
                    offset = Offset(0f, 2f),
                    blurRadius = 8f,
                ),
            ),
            cor = if (focado) Cores.texto else Cores.texto72,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("$tag:nome"),
        )
    }
}
