package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.SingletonImageLoader
import coil3.request.SuccessResult
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * R24: Máquina de estados de autenticação compatível com o contrato do Backend
 * (commits d252c94 / 661f98a): Ocioso, Carregando, CodigoExibido, Autorizado, Erro(KTV-*).
 */
sealed interface EstadoAutenticacao {
    data object Ocioso : EstadoAutenticacao
    data object Carregando : EstadoAutenticacao
    data class CodigoExibido(val codigo: String, val url: String, val expiraEm: Long, val urlQr: String? = null) : EstadoAutenticacao
    data object Autorizado : EstadoAutenticacao
    data class Erro(val codigoErro: String, val detalhe: String? = null) : EstadoAutenticacao
}

/**
 * Contrato local de autenticação para o Telas (sem alterar a pasta dados/ do Backend).
 * A senha só atravessa [entrarComEmail] em memória e nunca é salva nem logada.
 */
interface AutenticacaoRepositorio {
    val estado: StateFlow<EstadoAutenticacao>
    suspend fun entrarComEmail(email: String, senha: String)
    suspend fun iniciarCodigoDispositivo()
    suspend fun consultarCodigoDispositivo()
    fun cancelar()
}

/**
 * Implementação falsa da etapa 4 (sem rede) para o fluxo de login por código de TV e por e-mail.
 */
class AutenticacaoFalsa(
    private val relogio: () -> Long = System::currentTimeMillis,
    private val validadeCodigoMs: Long = 5 * 60_000L,
    private val consultasAteAutorizar: Int = 2,
    private val codigo: String = "AB12CD",
    private val url: String = "https://www.crunchyroll.com/activate",
    private val atrasoMs: Long = 0L,
    private val falharEmail: Boolean = false,
) : AutenticacaoRepositorio {

    private val _estado = MutableStateFlow<EstadoAutenticacao>(EstadoAutenticacao.Ocioso)
    override val estado: StateFlow<EstadoAutenticacao> = _estado.asStateFlow()

    private var consultas = 0
    private var expiraEm = 0L

    override suspend fun entrarComEmail(email: String, senha: String) {
        _estado.value = EstadoAutenticacao.Carregando
        if (atrasoMs > 0L) delay(atrasoMs)
        val emailLimpo = email.trim()
        val emailValido = emailLimpo.contains("@") &&
            emailLimpo.substringBefore("@").isNotBlank() &&
            emailLimpo.substringAfter("@").contains(".")
        if (falharEmail || !emailValido || senha.isBlank()) {
            _estado.value = EstadoAutenticacao.Erro(CatalogoErros.CredenciaisInvalidas.id)
            return
        }
        _estado.value = EstadoAutenticacao.Autorizado
    }

    override suspend fun iniciarCodigoDispositivo() {
        _estado.value = EstadoAutenticacao.Carregando
        if (atrasoMs > 0L) delay(atrasoMs)
        consultas = 0
        expiraEm = relogio() + validadeCodigoMs
        _estado.value = EstadoAutenticacao.CodigoExibido(codigo, url, expiraEm)
    }

    override suspend fun consultarCodigoDispositivo() {
        if (_estado.value !is EstadoAutenticacao.CodigoExibido) return
        if (relogio() >= expiraEm) {
            _estado.value = EstadoAutenticacao.Erro(CatalogoErros.CodigoExpirado.id)
            return
        }
        consultas++
        if (consultas >= consultasAteAutorizar) {
            _estado.value = EstadoAutenticacao.Autorizado
        }
    }

    override fun cancelar() {
        _estado.value = EstadoAutenticacao.Ocioso
    }
}

enum class ModoLogin {
    Opcoes,
    Codigo,
    Email,
}

private enum class CampoEmailLogin {
    Email,
    Senha,
}

private val LINHA_ATALHOS_EMAIL = listOf("@", ".", "_", "-", ".com")

private const val RODAPE_PRIVACIDADE_LOGIN =
    "Usamos sua conta só para falar com a Crunchyroll. A senha nunca é salva."

/**
 * R24: Página de login no estilo Apple TV com:
 * - Boas-vindas com 2 opções grandes lado a lado ("Entrar com o celular" padrão e "Entrar com e-mail").
 * - Fluxo por código de TV com caixas grandes, URL, QR ZXing, contagem regressiva e skeleton.
 * - Fluxo por e-mail/senha com teclado na tela reutilizado da Busca, senha mascarada com •,
 *   "Mostrar senha" segurando OK, PopupErroTV (KTV-AUTH-*) e limpeza estrita da senha em memória.
 */
@Composable
fun TelaLogin(
    autenticacaoRepositorio: AutenticacaoRepositorio,
    aoAutorizar: () -> Unit,
    modoInicial: ModoLogin = ModoLogin.Opcoes,
    relogio: () -> Long = System::currentTimeMillis,
    intervaloConsultaMs: Long = 5_000L,
    urlFundoBlur: String = "",
) {
    val contexto = LocalContext.current
    val reduzirMovimento = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val estadoAuth by autenticacaoRepositorio.estado.collectAsState()

    var modo by remember(modoInicial) { mutableStateOf(modoInicial) }
    var ultimaOpcaoFocada by remember(modoInicial) {
        mutableStateOf(if (modoInicial == ModoLogin.Email) ModoLogin.Email else ModoLogin.Codigo)
    }

    // Segurança (inviolável): senha vive SOMENTE em memória local (remember, nunca rememberSaveable).
    var email by remember { mutableStateOf("") }
    var senha by remember { mutableStateOf("") }
    var mostrarSenha by remember { mutableStateOf(false) }
    var jaAutorizou by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            senha = ""
            mostrarSenha = false
        }
    }

    // Dispara início do código automaticamente quando abre direto em ModoLogin.Codigo (ex.: testes).
    LaunchedEffect(modo) {
        if (modo == ModoLogin.Codigo && estadoAuth is EstadoAutenticacao.Ocioso) {
            autenticacaoRepositorio.iniciarCodigoDispositivo()
        }
    }

    // Limpa a senha ao errar ou ao autorizar; notifica o App ao autorizar.
    LaunchedEffect(estadoAuth) {
        when (estadoAuth) {
            is EstadoAutenticacao.Autorizado -> {
                senha = ""
                mostrarSenha = false
                if (!jaAutorizou) {
                    jaAutorizou = true
                    aoAutorizar()
                }
            }
            is EstadoAutenticacao.Erro -> {
                senha = ""
                mostrarSenha = false
            }
            else -> Unit
        }
    }

    // Entrada suave (fade + escala 200 ms, respeitando reduzirMovimento).
    val entrada = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    LaunchedEffect(reduzirMovimento) {
        if (reduzirMovimento) {
            entrada.snapTo(1f)
        } else {
            entrada.snapTo(0f)
            entrada.animateTo(1f, tween(200, easing = CurvaMovimento))
        }
    }

    // Mesmo fundo desfocado pré-calculado da tela Quem está assistindo (sem blur em tempo real).
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }
    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current
    val larguraTelaPx = with(densidade) { configuracao.screenWidthDp.dp.roundToPx().coerceAtLeast(1) }
    val alturaTelaPx = with(densidade) { configuracao.screenHeightDp.dp.roundToPx().coerceAtLeast(1) }
    var fundoDesfocado by remember(urlFundoBlur) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(urlFundoBlur, larguraTelaPx, alturaTelaPx) {
        if (urlFundoBlur.isBlank()) {
            fundoDesfocado = null
            return@LaunchedEffect
        }
        fundoDesfocado = try {
            val res = carregador.execute(pedidoArteDesfocada(contexto, urlFundoBlur, larguraTelaPx, alturaTelaPx))
            (res as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    val erroEmailAtivo = (estadoAuth as? EstadoAutenticacao.Erro)
        ?.takeIf { modo == ModoLogin.Email }
    val erroCodigoGenericoAtivo = (estadoAuth as? EstadoAutenticacao.Erro)
        ?.takeIf { modo == ModoLogin.Codigo && it.codigoErro != CatalogoErros.CodigoExpirado.id }
    val popupErroAtivo = erroEmailAtivo ?: erroCodigoGenericoAtivo

    val focoPopupErroTentar = remember { FocusRequester() }
    LaunchedEffect(popupErroAtivo) {
        if (popupErroAtivo != null) {
            tentarFocarRepetindo(6) {
                focoPopupErroTentar.tentarFocar()
            }
        }
    }

    fun voltarParaOpcoes() {
        senha = ""
        mostrarSenha = false
        autenticacaoRepositorio.cancelar()
        modo = ModoLogin.Opcoes
    }

    // Voltar nas opções fica parado (nunca fecha o app); dentro de Código ou E-mail volta às opções.
    BackHandler(enabled = popupErroAtivo == null) {
        when (modo) {
            ModoLogin.Opcoes -> Unit
            ModoLogin.Codigo -> {
                ultimaOpcaoFocada = ModoLogin.Codigo
                voltarParaOpcoes()
            }
            ModoLogin.Email -> {
                ultimaOpcaoFocada = ModoLogin.Email
                voltarParaOpcoes()
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF14151A))
            .testTag("login:tela"),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val bmp = fundoDesfocado
            if (bmp != null) {
                drawImage(
                    image = bmp,
                    dstSize = IntSize(
                        size.width.roundToInt().coerceAtLeast(1),
                        size.height.roundToInt().coerceAtLeast(1),
                    ),
                )
                drawRect(Color(0xFF101116).copy(alpha = 0.58f))
            } else {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF2B2E44), Color(0xFF14151A)),
                        radius = size.maxDimension * 0.72f,
                    ),
                )
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .focusProperties { canFocus = popupErroAtivo == null }
                .graphicsLayer {
                    val p = entrada.value
                    alpha = p
                    val s = if (reduzirMovimento) 1f else 0.98f + 0.02f * p
                    scaleX = s
                    scaleY = s
                }
                .padding(horizontal = Formas.margemHorizontal, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Cabeçalho com nome do app.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                LogoKrunchyTV(Modifier.width(200.dp).height(40.dp).testTag("login:titulo"))
                Texto(
                    texto = when (modo) {
                        ModoLogin.Opcoes -> "Entre com sua conta Crunchyroll"
                        ModoLogin.Codigo -> "Ative esta TV pelo celular"
                        ModoLogin.Email -> "Entre com seu e-mail e senha"
                    },
                    estilo = Textos.apoio.copy(fontSize = 14.5.sp),
                    cor = Cores.texto72,
                    modifier = Modifier.testTag("login:subtitulo"),
                )
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val duracaoTroca = if (reduzirMovimento) 0 else 280
                AnimatedContent(
                    targetState = modo,
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        val voltandoParaOpcoes = targetState == ModoLogin.Opcoes
                        val entrar = if (reduzirMovimento) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(duracaoTroca, easing = CurvaMovimento)) +
                                scaleIn(
                                    initialScale = if (voltandoParaOpcoes) 0.96f else 0.97f,
                                    animationSpec = tween(duracaoTroca, easing = CurvaMovimento),
                                )
                        }
                        val sair = if (reduzirMovimento) {
                            ExitTransition.None
                        } else {
                            val duracaoSaida = if (voltandoParaOpcoes) 220 else 180
                            fadeOut(tween(duracaoSaida, easing = CurvaMovimento)) +
                                scaleOut(
                                    targetScale = if (voltandoParaOpcoes) 0.97f else 0.98f,
                                    animationSpec = tween(duracaoSaida, easing = CurvaMovimento),
                                )
                        }
                        (entrar togetherWith sair).using(null)
                    },
                    label = "transicaoModoLogin",
                ) { modoAtual ->
                    val emTransicao = transition.currentState != EnterExitState.Visible ||
                        transition.targetState != EnterExitState.Visible
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (modoAtual) {
                            ModoLogin.Opcoes -> TelaLoginOpcoes(
                                focoInicialEmEmail = ultimaOpcaoFocada == ModoLogin.Email,
                                reduzirMovimento = reduzirMovimento,
                                emTransicao = emTransicao,
                                aoEscolherCodigo = {
                                    ultimaOpcaoFocada = ModoLogin.Codigo
                                    modo = ModoLogin.Codigo
                                    escopo.launch { autenticacaoRepositorio.iniciarCodigoDispositivo() }
                                },
                                aoEscolherEmail = {
                                    ultimaOpcaoFocada = ModoLogin.Email
                                    autenticacaoRepositorio.cancelar()
                                    modo = ModoLogin.Email
                                },
                            )

                            ModoLogin.Codigo -> TelaLoginCodigo(
                                estadoAuth = estadoAuth,
                                relogio = relogio,
                                intervaloConsultaMs = intervaloConsultaMs,
                                popupAberto = popupErroAtivo != null,
                                aoConsultar = { autenticacaoRepositorio.consultarCodigoDispositivo() },
                                aoGerarNovoCodigo = {
                                    escopo.launch { autenticacaoRepositorio.iniciarCodigoDispositivo() }
                                },
                                aoVoltar = {
                                    ultimaOpcaoFocada = ModoLogin.Codigo
                                    voltarParaOpcoes()
                                },
                            )

                            ModoLogin.Email -> TelaLoginEmail(
                                email = email,
                                aoMudarEmail = { email = it },
                                senha = senha,
                                aoMudarSenha = { senha = it },
                                mostrarSenha = mostrarSenha,
                                aoMudarMostrarSenha = { mostrarSenha = it },
                                carregando = estadoAuth is EstadoAutenticacao.Carregando,
                                popupAberto = popupErroAtivo != null,
                                aoEntrar = {
                                    mostrarSenha = false
                                    val emailAtual = email.trim()
                                    val senhaAtual = senha
                                    escopo.launch {
                                        autenticacaoRepositorio.entrarComEmail(emailAtual, senhaAtual)
                                    }
                                },
                                aoVoltar = {
                                    ultimaOpcaoFocada = ModoLogin.Email
                                    voltarParaOpcoes()
                                },
                            )
                        }
                    }
                }
            }

            // Texto pequeno embaixo (privacidade).
            Texto(
                texto = RODAPE_PRIVACIDADE_LOGIN,
                estilo = Textos.apoio.copy(fontSize = 14.sp),
                cor = Cores.texto60,
                modifier = Modifier.testTag("login:rodape"),
            )
        }

        if (popupErroAtivo != null) {
            val erroCatalogo = mapearCodigoErroAutenticacao(popupErroAtivo.codigoErro)
                .copy(detalhe = popupErroAtivo.detalhe)
            PopupErroTV(
                erro = erroCatalogo,
                focoTentar = focoPopupErroTentar,
                aoTentar = {
                    autenticacaoRepositorio.cancelar()
                    if (modo == ModoLogin.Codigo) {
                        escopo.launch { autenticacaoRepositorio.iniciarCodigoDispositivo() }
                    }
                },
                aoFechar = {
                    autenticacaoRepositorio.cancelar()
                },
            )
        }
    }
}

@Composable
private fun TelaLoginOpcoes(
    focoInicialEmEmail: Boolean,
    reduzirMovimento: Boolean,
    emTransicao: Boolean,
    aoEscolherCodigo: () -> Unit,
    aoEscolherEmail: () -> Unit,
) {
    val focoCodigo = remember { FocusRequester() }
    val focoEmail = remember { FocusRequester() }

    LaunchedEffect(focoInicialEmEmail) {
        val alvo = if (focoInicialEmEmail) focoEmail else focoCodigo
        tentarFocarRepetindo(6) { alvo.tentarFocar() }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("login:opcoes"),
    ) {
        CartaoOpcaoLogin(
            titulo = "Entrar com o celular",
            descricao = "Escaneie o QR code ou digite o código no navegador.",
            selo = "Recomendado",
            foco = focoCodigo,
            tag = "login:opcao:codigo",
            reduzirMovimento = reduzirMovimento,
            emTransicao = emTransicao,
            aoEsquerda = {},
            aoDireita = { focoEmail.tentarFocar() },
            aoConfirmar = aoEscolherCodigo,
            icone = { cor -> IconeCelularQr(cor, Modifier.size(34.dp)) },
        )

        CartaoOpcaoLogin(
            titulo = "Entrar com e-mail",
            descricao = "Use o e-mail e a senha da sua conta Crunchyroll.",
            selo = null,
            foco = focoEmail,
            tag = "login:opcao:email",
            reduzirMovimento = reduzirMovimento,
            emTransicao = emTransicao,
            aoEsquerda = { focoCodigo.tentarFocar() },
            aoDireita = {},
            aoConfirmar = aoEscolherEmail,
            icone = { cor -> IconeEmail(cor, Modifier.size(34.dp)) },
        )
    }
}

@Composable
private fun CartaoOpcaoLogin(
    titulo: String,
    descricao: String,
    selo: String?,
    foco: FocusRequester,
    tag: String,
    reduzirMovimento: Boolean,
    emTransicao: Boolean,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoConfirmar: () -> Unit,
    icone: @Composable (Color) -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val focoVisivel = focado && !emTransicao
    val escala by animateFloatAsState(
        targetValue = if (focoVisivel && !reduzirMovimento) 1.04f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaOpcaoLogin",
    )
    val alfaContorno by animateFloatAsState(
        targetValue = if (focoVisivel) 1f else 0f,
        animationSpec = tween(if (reduzirMovimento) 0 else 140, easing = CurvaMovimento),
        label = "alfaContornoOpcaoLogin",
    )
    val raioDp = 22.dp
    val forma = RoundedCornerShape(raioDp)

    Box(
        Modifier
            .width(340.dp)
            .height(226.dp)
            .zIndex(if (focoVisivel) 1f else 0f)
            .drawBehind {
                if (alfaContorno > 0.01f) {
                    val w = (size.width * escala).roundToInt()
                    val h = (size.height * escala).roundToInt()
                    if (w > 0 && h > 0) {
                        val sombra = CacheSombraCartao.obter(
                            larguraPx = w,
                            alturaPx = h,
                            raioPx = (raioDp.toPx() * escala).roundToInt(),
                            blurPx = 18.dp.toPx().roundToInt(),
                        )
                        val dx = ((size.width - w) / 2f).roundToInt()
                        val dy = ((size.height - h) / 2f).roundToInt()
                        drawImage(
                            image = sombra.bitmap,
                            dstOffset = IntOffset(
                                dx - sombra.margemPx,
                                dy - sombra.margemPx + 10.dp.toPx().roundToInt(),
                            ),
                            dstSize = IntSize(sombra.dstLarguraPx, sombra.dstAlturaPx),
                            alpha = 0.55f * alfaContorno,
                        )
                    }
                }
            }
            .drawWithContent {
                drawContent()
                if (alfaContorno > 0.005f) {
                    val espessura = 3.dp.toPx()
                    val metade = espessura / 2f
                    val dx = size.width * (escala - 1f) / 2f
                    val dy = size.height * (escala - 1f) / 2f
                    val rectW = size.width * escala
                    val rectH = size.height * escala
                    val raioEscalado = (raioDp.toPx() * escala - metade).coerceAtLeast(0f)
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(-dx + metade, -dy + metade),
                        size = Size(rectW - espessura, rectH - espessura),
                        cornerRadius = CornerRadius(raioEscalado, raioEscalado),
                        alpha = alfaContorno,
                        style = Stroke(width = espessura),
                    )
                }
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = escala
                    scaleY = escala
                }
                .testTag(tag)
                .focusRequester(foco)
                .onFocusChanged { focado = it.isFocused }
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionLeft -> { aoEsquerda(); true }
                            Key.DirectionRight -> { aoDireita(); true }
                            Key.DirectionUp, Key.DirectionDown -> true
                            else -> false
                        }
                    } else false
                }
                .aoConfirmar(aoConfirmar)
                .clip(forma)
                .background(if (focoVisivel) Color(0xFF282A33) else Cores.vidroPainel)
                .border(
                    width = 1.dp,
                    color = Cores.bordaVidro,
                    shape = forma,
                )
                .focusable()
                .padding(horizontal = 26.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(if (focoVisivel) Cores.focoFundo else Color.White.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    icone(if (focoVisivel) Cores.focoTexto else Cores.texto)
                }
                if (selo != null) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Cores.destaque.copy(alpha = 0.18f))
                            .border(1.dp, Cores.destaque.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Texto(
                            texto = selo,
                            estilo = Textos.apoio.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            cor = Cores.destaque,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Texto(
                    texto = titulo,
                    estilo = Textos.tituloTela.copy(fontSize = 21.sp, lineHeight = 25.sp),
                    cor = Cores.texto,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Texto(
                    texto = descricao,
                    estilo = Textos.apoio.copy(fontSize = 14.sp, lineHeight = 19.sp),
                    cor = if (focoVisivel) Color.White.copy(alpha = 0.86f) else Cores.texto72,
                    maxLinhas = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TelaLoginCodigo(
    estadoAuth: EstadoAutenticacao,
    relogio: () -> Long,
    intervaloConsultaMs: Long,
    popupAberto: Boolean,
    aoConsultar: suspend () -> Unit,
    aoGerarNovoCodigo: () -> Unit,
    aoVoltar: () -> Unit,
) {
    val formaPainel = RoundedCornerShape(Formas.painel)
    val focoGerar = remember { FocusRequester() }
    val focoVoltar = remember { FocusRequester() }

    val codigoDados = estadoAuth as? EstadoAutenticacao.CodigoExibido
    var ultimoCodigo by remember { mutableStateOf<EstadoAutenticacao.CodigoExibido?>(null) }
    LaunchedEffect(codigoDados) {
        if (codigoDados != null) ultimoCodigo = codigoDados
    }

    var agoraMs by remember(codigoDados?.expiraEm) { mutableLongStateOf(relogio()) }
    LaunchedEffect(codigoDados?.expiraEm) {
        if (codigoDados == null) return@LaunchedEffect
        while (true) {
            agoraMs = relogio()
            if (agoraMs >= codigoDados.expiraEm) {
                aoConsultar()
                break
            }
            delay(1_000L)
        }
    }

    // Consulta periódica de autorização enquanto o código está ativo.
    LaunchedEffect(codigoDados?.codigo, codigoDados?.expiraEm, intervaloConsultaMs) {
        if (codigoDados == null || intervaloConsultaMs <= 0L) return@LaunchedEffect
        while (true) {
            delay(intervaloConsultaMs)
            aoConsultar()
        }
    }

    val carregando = estadoAuth is EstadoAutenticacao.Carregando || estadoAuth is EstadoAutenticacao.Ocioso
    val expiradoPorErro = estadoAuth is EstadoAutenticacao.Erro &&
        estadoAuth.codigoErro == CatalogoErros.CodigoExpirado.id
    val segundosRestantes = codigoDados?.let { ((it.expiraEm - agoraMs) / 1000L).coerceAtLeast(0L) } ?: 0L
    val expirado = !carregando && (expiradoPorErro || (codigoDados != null && segundosRestantes <= 0L))

    LaunchedEffect(carregando, expirado, popupAberto) {
        if (popupAberto) return@LaunchedEffect
        val alvo = if (carregando) focoVoltar else focoGerar
        tentarFocarRepetindo(6, continuar = { !popupAberto }) { alvo.tentarFocar() }
    }

    Box(
        Modifier
            .width(740.dp)
            .clip(formaPainel)
            .background(Cores.vidroPainel)
            .border(1.dp, Cores.bordaVidro, formaPainel)
            .padding(horizontal = 30.dp, vertical = 26.dp)
            .testTag("login:codigo:painel"),
    ) {
        if (carregando) {
            SkeletonLoginCodigo(
                focoVoltar = focoVoltar,
                aoVoltar = aoVoltar,
            )
        } else {
            val dadosVisiveis = codigoDados ?: ultimoCodigo
            val codigoTexto = dadosVisiveis?.codigo ?: "------"
            val urlCompleta = dadosVisiveis?.url.orEmpty()
            val urlCurta = urlCompleta.removePrefix("https://").removePrefix("http://").removePrefix("www.")
            // O QR leva o código embutido; o texto segue com o endereço curto e o código.
            val urlQr = dadosVisiveis?.urlQr ?: urlCompleta
            val qrBitmap = remember(urlQr) {
                if (urlQr.isNotBlank()) gerarBitmapQrCode(urlQr, tamanhoPx = 220) else null
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Texto(
                            texto = "1. Acesse no celular ou computador",
                            estilo = Textos.apoio.copy(fontSize = 14.sp),
                            cor = Cores.texto72,
                        )
                        Texto(
                            texto = urlCurta,
                            estilo = Textos.tituloFileira.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            cor = Cores.texto,
                            maxLinhas = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("login:codigo:url"),
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Texto(
                            texto = "2. Digite o código abaixo",
                            estilo = Textos.apoio.copy(fontSize = 14.sp),
                            cor = Cores.texto72,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("login:codigo:valor"),
                        ) {
                            codigoTexto.forEach { caractere ->
                                val formaCaixa = RoundedCornerShape(12.dp)
                                Box(
                                    Modifier
                                        .width(50.dp)
                                        .height(60.dp)
                                        .clip(formaCaixa)
                                        .background(
                                            if (expirado) Color.White.copy(alpha = 0.05f)
                                            else Color.White.copy(alpha = 0.12f),
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (expirado) Color.White.copy(alpha = 0.10f)
                                            else Color.White.copy(alpha = 0.24f),
                                            shape = formaCaixa,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Texto(
                                        texto = caractere.toString(),
                                        estilo = Textos.tituloDestaque.copy(
                                            fontSize = 26.sp,
                                            lineHeight = 30.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        ),
                                        cor = if (expirado) Cores.texto40 else Cores.texto,
                                    )
                                }
                            }
                        }
                    }

                    if (expirado) {
                        Texto(
                            texto = "Código expirado. Gere um novo código para continuar.",
                            estilo = Textos.apoio.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                            cor = Cores.destaque,
                            modifier = Modifier.testTag("login:codigo:expirado"),
                        )
                    } else {
                        val minutos = segundosRestantes / 60L
                        val segundos = segundosRestantes % 60L
                        val tempoFormatado = "%02d:%02d".format(minutos, segundos)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Cores.destaque),
                            )
                            Texto(
                                texto = "Expira em $tempoFormatado",
                                estilo = Textos.apoio.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                cor = Cores.texto72,
                                modifier = Modifier.testTag("login:codigo:tempo"),
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BotaoTV(
                            texto = "Gerar novo código",
                            aoClicar = aoGerarNovoCodigo,
                            foco = focoGerar,
                            testTag = "login:codigo:gerar",
                            larguraMinima = 190.dp,
                            altura = 38.dp,
                            modifier = Modifier.onPreviewKeyEvent { evento ->
                                if (evento.type == KeyEventType.KeyDown) {
                                    when (evento.key) {
                                        Key.DirectionRight -> { focoVoltar.tentarFocar(); true }
                                        Key.DirectionLeft, Key.DirectionUp, Key.DirectionDown -> true
                                        else -> false
                                    }
                                } else false
                            },
                        )
                        BotaoTV(
                            texto = "Voltar",
                            aoClicar = aoVoltar,
                            foco = focoVoltar,
                            testTag = "login:codigo:voltar",
                            larguraMinima = 110.dp,
                            altura = 38.dp,
                            modifier = Modifier.onPreviewKeyEvent { evento ->
                                if (evento.type == KeyEventType.KeyDown) {
                                    when (evento.key) {
                                        Key.DirectionLeft -> { focoGerar.tentarFocar(); true }
                                        Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> true
                                        else -> false
                                    }
                                } else false
                            },
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val formaQr = RoundedCornerShape(16.dp)
                    Box(
                        Modifier
                            .size(196.dp)
                            .clip(formaQr)
                            .background(Color.White)
                            .padding(10.dp)
                            .testTag("login:codigo:qrcode"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = "QR code para $urlCompleta",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (expirado) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF101116).copy(alpha = 0.82f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Texto(
                                    texto = "Expirado",
                                    estilo = Textos.botao.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                    cor = Cores.destaque,
                                )
                            }
                        }
                    }
                    Texto(
                        texto = "Escaneie com a câmera",
                        estilo = Textos.apoio.copy(fontSize = 14.sp),
                        cor = Cores.texto72,
                    )
                }
            }
        }
    }
}

@Composable
private fun SkeletonLoginCodigo(
    focoVoltar: FocusRequester,
    aoVoltar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("login:codigo:skeleton"),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(220.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(Cores.superficie))
            Box(Modifier.width(280.dp).height(22.dp).clip(RoundedCornerShape(8.dp)).background(Cores.superficie))
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(6) {
                    Box(Modifier.width(50.dp).height(60.dp).clip(RoundedCornerShape(12.dp)).background(Cores.superficie))
                }
            }
            Box(Modifier.width(150.dp).height(16.dp).clip(RoundedCornerShape(6.dp)).background(Cores.superficie))
            BotaoTV(
                texto = "Voltar",
                aoClicar = aoVoltar,
                foco = focoVoltar,
                testTag = "login:codigo:voltar",
                larguraMinima = 110.dp,
                altura = 38.dp,
            )
        }
        Box(
            Modifier
                .size(196.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Cores.superficie),
        )
    }
}

@Composable
private fun TelaLoginEmail(
    email: String,
    aoMudarEmail: (String) -> Unit,
    senha: String,
    aoMudarSenha: (String) -> Unit,
    mostrarSenha: Boolean,
    aoMudarMostrarSenha: (Boolean) -> Unit,
    carregando: Boolean,
    popupAberto: Boolean,
    aoEntrar: () -> Unit,
    aoVoltar: () -> Unit,
) {
    var campoAtivo by remember { mutableStateOf(CampoEmailLogin.Email) }
    val teclado = remember { EstadoTeclado() }

    val registro = remember { RegistroFoco() }

    val focoCampoEmail = remember { FocusRequester() }
    val focoCampoSenha = remember { FocusRequester() }
    val focoMostrarSenha = remember { FocusRequester() }
    val focoEntrar = remember { FocusRequester() }
    val focoVoltar = remember { FocusRequester() }

    val primeiraTeclaTag = "login:tecla:${teclado.linhas()[0][0]}"

    // Foco inicial no teclado (primeira tecla) ou restaurado ao fechar popup de erro.
    LaunchedEffect(popupAberto) {
        if (!popupAberto) {
            tentarFocarRepetindo(6, continuar = { !popupAberto }) {
                focoCampoEmail.tentarFocar()
            }
        }
    }

    val emailAtual by rememberUpdatedState(email)
    val aoMudarEmailAtual by rememberUpdatedState(aoMudarEmail)
    val senhaAtual by rememberUpdatedState(senha)
    val aoMudarSenhaAtual by rememberUpdatedState(aoMudarSenha)

    fun digitarCaractere(caractere: String) {
        when (campoAtivo) {
            CampoEmailLogin.Email -> aoMudarEmailAtual(emailAtual + caractere)
            CampoEmailLogin.Senha -> aoMudarSenhaAtual(senhaAtual + caractere)
        }
    }

    fun apagarCaractere() {
        when (campoAtivo) {
            CampoEmailLogin.Email -> if (emailAtual.isNotEmpty()) aoMudarEmailAtual(emailAtual.dropLast(1))
            CampoEmailLogin.Senha -> if (senhaAtual.isNotEmpty()) aoMudarSenhaAtual(senhaAtual.dropLast(1))
        }
    }

    fun limparCampoAtivo() {
        when (campoAtivo) {
            CampoEmailLogin.Email -> aoMudarEmailAtual("")
            CampoEmailLogin.Senha -> aoMudarSenhaAtual("")
        }
    }

    fun irParaFormulario() {
        when (campoAtivo) {
            CampoEmailLogin.Email -> focoCampoEmail.tentarFocar()
            CampoEmailLogin.Senha -> focoCampoSenha.tentarFocar()
        }
    }

    val primeiraTeclaTagAtual by rememberUpdatedState(primeiraTeclaTag)

    fun irParaTeclado() {
        if (!registro.focar(primeiraTeclaTagAtual)) {
            registro.focar("login:teclado:abc")
        }
    }

    Row(
        Modifier
            .width(848.dp)
            .testTag("login:email:painel"),
        horizontalArrangement = Arrangement.spacedBy(22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // COLUNA ESQUERDA: o mesmo teclado da Busca, com os atalhos de e-mail numa fileira a mais.
        val formaPainel = RoundedCornerShape(Formas.painel)
        TecladoTv(
            estado = teclado,
            registro = registro,
            prefixoTecla = "login:tecla:",
            prefixoAba = "login:teclado:",
            linhaExtra = LINHA_ATALHOS_EMAIL,
            aoDigitar = { digitarCaractere(it) },
            aoEspaco = { digitarCaractere(" ") },
            aoApagar = { apagarCaractere() },
            aoLimpar = { limparCampoAtivo() },
            acaoExtra = AcaoTeclado("proximo", if (campoAtivo == CampoEmailLogin.Email) "Próx." else "Ir") {
                if (campoAtivo == CampoEmailLogin.Email) {
                    campoAtivo = CampoEmailLogin.Senha
                    focoCampoSenha.tentarFocar()
                } else {
                    focoEntrar.tentarFocar()
                }
            },
            aoSairDireita = { irParaFormulario() },
            modifier = Modifier
                .width(268.dp)
                .height(ALTURA_PAINEL_TECLADO)
                .clip(formaPainel)
                .background(Cores.vidroPainel)
                .border(1.dp, Cores.bordaVidro, formaPainel)
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .testTag("login:email:teclado"),
        )

        // COLUNA DIREITA: Campos E-mail, Senha (mascarada com •), Mostrar senha (segurar OK) e Entrar.
        Column(
            Modifier
                .weight(1f)
                .clip(formaPainel)
                .background(Cores.vidroPainel)
                .border(1.dp, Cores.bordaVidro, formaPainel)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CampoFormularioLogin(
                rotulo = "E-mail",
                valorExibido = email,
                placeholder = "nome@example.com",
                ativoParaTeclado = campoAtivo == CampoEmailLogin.Email,
                foco = focoCampoEmail,
                tag = "login:email:campoEmail",
                tagValor = "login:email:valorEmail",
                aoFocar = { campoAtivo = CampoEmailLogin.Email },
                aoEsquerda = { irParaTeclado() },
                aoSubir = {},
                aoDescer = { focoCampoSenha.tentarFocar() },
                aoConfirmar = {
                    campoAtivo = CampoEmailLogin.Email
                    irParaTeclado()
                },
            )

            val valorSenhaExibido = if (mostrarSenha) senha else "•".repeat(senha.length)
            CampoFormularioLogin(
                rotulo = "Senha",
                valorExibido = valorSenhaExibido,
                placeholder = "Digite sua senha",
                ativoParaTeclado = campoAtivo == CampoEmailLogin.Senha,
                foco = focoCampoSenha,
                tag = "login:email:campoSenha",
                tagValor = "login:email:valorSenha",
                aoFocar = { campoAtivo = CampoEmailLogin.Senha },
                aoEsquerda = { irParaTeclado() },
                aoSubir = { focoCampoEmail.tentarFocar() },
                aoDescer = { focoMostrarSenha.tentarFocar() },
                aoConfirmar = {
                    campoAtivo = CampoEmailLogin.Senha
                    irParaTeclado()
                },
            )

            BotaoMostrarSenhaSegurando(
                mostrando = mostrarSenha,
                foco = focoMostrarSenha,
                aoMudarMostrando = aoMudarMostrarSenha,
                aoEsquerda = { irParaTeclado() },
                aoSubir = { focoCampoSenha.tentarFocar() },
                aoDescer = { focoEntrar.tentarFocar() },
            )

            Spacer(Modifier.height(2.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoTV(
                    texto = if (carregando) "Entrando..." else "Entrar",
                    aoClicar = { if (!carregando) aoEntrar() },
                    foco = focoEntrar,
                    testTag = "login:email:entrar",
                    larguraMinima = 160.dp,
                    altura = 40.dp,
                    modifier = Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionUp -> { focoMostrarSenha.tentarFocar(); true }
                                Key.DirectionLeft -> { irParaTeclado(); true }
                                Key.DirectionRight -> { focoVoltar.tentarFocar(); true }
                                Key.DirectionDown -> true
                                else -> false
                            }
                        } else false
                    },
                )
                BotaoTV(
                    texto = "Voltar",
                    aoClicar = aoVoltar,
                    foco = focoVoltar,
                    testTag = "login:email:voltar",
                    larguraMinima = 110.dp,
                    altura = 40.dp,
                    modifier = Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionUp -> { focoMostrarSenha.tentarFocar(); true }
                                Key.DirectionLeft -> { focoEntrar.tentarFocar(); true }
                                Key.DirectionRight, Key.DirectionDown -> true
                                else -> false
                            }
                        } else false
                    },
                )
            }
        }
    }
}

@Composable
private fun CampoFormularioLogin(
    rotulo: String,
    valorExibido: String,
    placeholder: String,
    ativoParaTeclado: Boolean,
    foco: FocusRequester,
    tag: String,
    tagValor: String,
    aoFocar: () -> Unit,
    aoEsquerda: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoConfirmar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(12.dp)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Texto(
                texto = rotulo,
                estilo = Textos.apoio.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado || ativoParaTeclado) Cores.texto else Cores.texto72,
            )
            if (ativoParaTeclado) {
                Texto(
                    texto = "Teclado ativo",
                    estilo = Textos.apoio.copy(fontSize = 14.sp),
                    cor = Cores.destaque,
                )
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(46.dp)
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
                            Key.DirectionUp -> { aoSubir(); true }
                            Key.DirectionDown -> { aoDescer(); true }
                            Key.DirectionRight -> true
                            else -> false
                        }
                    } else false
                }
                .aoConfirmar(aoConfirmar)
                .clip(forma)
                .background(
                    if (focado) Color.White.copy(alpha = 0.16f)
                    else Color.White.copy(alpha = 0.08f),
                )
                .border(
                    width = if (focado) 2.5.dp else 1.dp,
                    color = when {
                        focado -> Color.White
                        ativoParaTeclado -> Cores.destaque.copy(alpha = 0.65f)
                        else -> Cores.bordaVidro
                    },
                    shape = forma,
                )
                .focusable()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Texto(
                texto = valorExibido.ifEmpty { placeholder },
                estilo = Textos.corpo.copy(fontSize = 15.sp),
                cor = if (valorExibido.isEmpty()) Cores.texto60 else Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(tagValor),
            )
        }
    }
}

@Composable
private fun BotaoMostrarSenhaSegurando(
    mostrando: Boolean,
    foco: FocusRequester,
    aoMudarMostrando: (Boolean) -> Unit,
    aoEsquerda: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(10.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .testTag("login:email:mostrarSenha")
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (!it.isFocused && mostrando) {
                    aoMudarMostrando(false)
                }
            }
            .onPreviewKeyEvent { evento ->
                val ehOk = evento.key == Key.Enter || evento.key == Key.DirectionCenter
                if (ehOk) {
                    when (evento.type) {
                        KeyEventType.KeyDown -> {
                            aoMudarMostrando(true)
                            true
                        }
                        KeyEventType.KeyUp -> {
                            aoMudarMostrando(false)
                            true
                        }
                        else -> false
                    }
                } else if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionLeft -> { aoEsquerda(); true }
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.08f))
            .border(
                width = if (focado) 2.dp else 1.dp,
                color = if (focado) Color.White else Cores.bordaVidro,
                shape = forma,
            )
            .focusable()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconeOlho(
            aberto = mostrando,
            cor = if (focado) Cores.focoTexto else Cores.texto,
            modifier = Modifier.size(18.dp),
        )
        Texto(
            texto = if (mostrando) "Mostrando senha" else "Mostrar senha (segure OK)",
            estilo = Textos.apoio.copy(
                fontSize = 14.sp,
                fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
            ),
            cor = if (focado) Cores.focoTexto else Cores.texto72,
            maxLinhas = 1,
        )
    }
}

@Composable
private fun IconeCelularQr(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        // Contorno do celular
        drawRoundRect(
            color = cor,
            topLeft = Offset(w * 0.24f, h * 0.08f),
            size = Size(w * 0.52f, h * 0.84f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
            style = stroke,
        )
        // Pequenos quadrados de QR dentro da tela
        val q = w * 0.12f
        drawRect(cor, topLeft = Offset(w * 0.35f, h * 0.28f), size = Size(q, q))
        drawRect(cor, topLeft = Offset(w * 0.53f, h * 0.28f), size = Size(q, q))
        drawRect(cor, topLeft = Offset(w * 0.35f, h * 0.46f), size = Size(q, q))
        drawRect(cor, topLeft = Offset(w * 0.53f, h * 0.46f), size = Size(q * 0.6f, q * 0.6f))
        // Barra inferior
        drawLine(
            color = cor,
            start = Offset(w * 0.42f, h * 0.78f),
            end = Offset(w * 0.58f, h * 0.78f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun IconeEmail(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(width = size.minDimension * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = cor,
            topLeft = Offset(w * 0.10f, h * 0.22f),
            size = Size(w * 0.80f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
            style = stroke,
        )
        val aba = Path().apply {
            moveTo(w * 0.14f, h * 0.28f)
            lineTo(w * 0.50f, h * 0.55f)
            lineTo(w * 0.86f, h * 0.28f)
        }
        drawPath(aba, color = cor, style = stroke)
    }
}

@Composable
private fun IconeOlho(aberto: Boolean, cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val contorno = Path().apply {
            moveTo(w * 0.08f, h * 0.50f)
            quadraticTo(w * 0.50f, h * 0.14f, w * 0.92f, h * 0.50f)
            quadraticTo(w * 0.50f, h * 0.86f, w * 0.08f, h * 0.50f)
        }
        drawPath(contorno, color = cor, style = stroke)
        drawCircle(color = cor, radius = size.minDimension * 0.14f, center = Offset(w * 0.50f, h * 0.50f))
        if (!aberto) {
            drawLine(
                color = cor,
                start = Offset(w * 0.18f, h * 0.82f),
                end = Offset(w * 0.82f, h * 0.18f),
                strokeWidth = stroke.width,
                cap = StrokeCap.Round,
            )
        }
    }
}
