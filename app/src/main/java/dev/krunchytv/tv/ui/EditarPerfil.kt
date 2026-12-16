package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal enum class SubTelaEditarPerfil {
    Formulario,
    Nome,
    Avatar,
    Fundo,
}

private const val MAX_CARACTERES_NOME_PERFIL = 24

/** Painel esquerdo fixo das três telas: 43% da largura, altura inteira, encostado nas bordas. */
private const val FRACAO_PAINEL_PERFIL = 0.43f

private val TAMANHO_AVATAR_PAINEL = 190.dp
private val TAMANHO_AVATAR_CATALOGO = 110.dp
private val LARGURA_FUNDO_CATALOGO = 205.dp

/** 16:9 exato (115,3 dp): a miniatura aparece inteira, sem corte. */
private val ALTURA_FUNDO_CATALOGO = 205.dp * 9f / 16f

private val FUNDO_EDITOR = Color(0xFF14151A)

/** Chave de teste: a foto que o painel esquerdo mostra agora (vazia = inicial sobre o degradê). */
val ChaveAvatarPreviaUrl = SemanticsPropertyKey<String>("AvatarPreviaUrl")

private sealed interface EstadoGradeRecurso<out T> {
    data object Carregando : EstadoGradeRecurso<Nothing>
    data class Pronto<T>(val itens: List<T>) : EstadoGradeRecurso<T>
    data class Erro(val erro: ErroCatalogo) : EstadoGradeRecurso<Nothing>
}

private enum class AcaoErroPerfil {
    Salvar,
    Apagar,
    CarregarAvatares,
    CarregarFundos,
}

/** Fundo em foco no catálogo; [url] nulo é o "Padrão" (sem fundo). */
private data class PreviaFundo(val url: String?)

/**
 * Editor de perfil no layout da Crunchyroll: painel esquerdo fixo com o fundo do perfil,
 * a foto redonda e o nome, que mudam ao vivo com o foco; à direita, uma de quatro telas (preferências,
 * nome, avatar, plano de fundo). Pronto grava; Cancelar e Voltar descartam.
 */
@Composable
internal fun TelaEditarPerfil(
    perfilInicial: PerfilUsuario?,
    gerenciamento: PerfisGerenciamento,
    aoSalvarComSucesso: suspend (perfilSalvo: PerfilUsuario, mensagemAviso: String) -> Unit,
    aoApagarComSucesso: suspend (perfilIdApagado: String, mensagemAviso: String) -> Unit,
    aoCancelar: () -> Unit,
    urlFundoBlur: String = URL_FUNDO_BLUR_PADRAO,
) {
    val ehEdicao = perfilInicial != null
    val reduzirMovimento = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()

    var nome by remember(perfilInicial?.id) { mutableStateOf(perfilInicial?.nome.orEmpty()) }
    var avatarUrl by remember(perfilInicial?.id) { mutableStateOf(perfilInicial?.avatarUrl) }
    var fundoUrl by remember(perfilInicial?.id) { mutableStateOf(perfilInicial?.fundo) }
    var infantil by remember(perfilInicial?.id) { mutableStateOf(perfilInicial?.infantil ?: false) }
    var perfilCriado by remember { mutableStateOf<PerfilUsuario?>(null) }

    var subTela by remember(perfilInicial?.id) { mutableStateOf(SubTelaEditarPerfil.Formulario) }
    var campoRetornoFormulario by remember { mutableStateOf("nome") }
    var salvando by remember { mutableStateOf(false) }
    var apagando by remember { mutableStateOf(false) }
    var popupApagarAberto by remember { mutableStateOf(false) }

    var erroPopup by remember { mutableStateOf<ErroCatalogo?>(null) }
    var acaoErroAtiva by remember { mutableStateOf<AcaoErroPerfil?>(null) }

    var estadoAvatares by remember { mutableStateOf<EstadoGradeRecurso<CategoriaAvatares>>(EstadoGradeRecurso.Carregando) }
    var estadoFundos by remember { mutableStateOf<EstadoGradeRecurso<CategoriaFundos>>(EstadoGradeRecurso.Carregando) }
    var recarregarAvataresSeq by remember { mutableIntStateOf(0) }
    var recarregarFundosSeq by remember { mutableIntStateOf(0) }

    // Item em foco no catálogo: o painel esquerdo mostra ele ao vivo, sem gravar nada.
    var previaAvatar by remember { mutableStateOf<String?>(null) }
    var previaFundo by remember { mutableStateOf<PreviaFundo?>(null) }

    val podeApagar = perfilInicial != null && gerenciamento.podeApagar(perfilInicial)
    val mostrarInfantil = gerenciamento.suportaPerfilInfantil
    val nomeValido = nome.trim().isNotEmpty()

    val focoNome = remember { FocusRequester() }
    val focoAvatar = remember { FocusRequester() }
    val focoFundo = remember { FocusRequester() }
    val focoInfantil = remember { FocusRequester() }
    val focoSalvar = remember { FocusRequester() }
    val focoCancelar = remember { FocusRequester() }
    val focoApagar = remember { FocusRequester() }
    val focoPopupCancelar = remember { FocusRequester() }
    val focoPopupErroTentar = remember { FocusRequester() }

    val perfilPrevia = remember(perfilInicial, nome, avatarUrl, fundoUrl, infantil) {
        val base = perfilInicial ?: PerfilUsuario(
            id = "novo_rascunho",
            nome = "Novo perfil",
            corInicio = Color(0xFF5A6BFF),
            corFim = Color(0xFF9C4DFF),
        )
        val nomeLimpo = nome.trim()
        base.copy(
            nome = nomeLimpo.ifEmpty { "Novo perfil" },
            inicial = nomeLimpo.firstOrNull()?.uppercase() ?: "+",
            avatarUrl = avatarUrl,
            fundo = fundoUrl,
            infantil = infantil,
        )
    }
    val perfilPainel = previaAvatar?.let { perfilPrevia.copy(avatarUrl = it) } ?: perfilPrevia

    // O fundo do painel espera o foco parar 140 ms antes de trocar: segurar a seta não baixa um PNG por item.
    val fundoAlvo = if (previaFundo != null) previaFundo?.url else fundoUrl
    var fundoPainel by remember { mutableStateOf(fundoAlvo) }
    LaunchedEffect(fundoAlvo) {
        if (fundoAlvo == fundoPainel) return@LaunchedEffect
        if (previaFundo != null && !reduzirMovimento) delay(140)
        fundoPainel = fundoAlvo
    }

    // Sair do catálogo (escolhendo ou não) desfaz a prévia na hora, sem esperar a transição.
    LaunchedEffect(subTela) {
        if (subTela != SubTelaEditarPerfil.Avatar) previaAvatar = null
        if (subTela != SubTelaEditarPerfil.Fundo) previaFundo = null
    }

    // Carrega avatares ao entrar na sub-tela Avatar.
    LaunchedEffect(subTela, recarregarAvataresSeq) {
        if (subTela == SubTelaEditarPerfil.Avatar) {
            estadoAvatares = EstadoGradeRecurso.Carregando
            try {
                val lista = gerenciamento.avataresPorCategoria()
                estadoAvatares = EstadoGradeRecurso.Pronto(lista)
            } catch (e: Throwable) {
                if (e.cancelamentoDeVerdade()) throw e
                val erroCat = mapearErroParaCatalogo(e)
                estadoAvatares = EstadoGradeRecurso.Erro(erroCat)
                erroPopup = erroCat
                acaoErroAtiva = AcaoErroPerfil.CarregarAvatares
            }
        }
    }

    // Carrega fundos ao entrar na sub-tela Fundo.
    LaunchedEffect(subTela, recarregarFundosSeq) {
        if (subTela == SubTelaEditarPerfil.Fundo) {
            estadoFundos = EstadoGradeRecurso.Carregando
            try {
                val lista = gerenciamento.fundosPorCategoria()
                estadoFundos = EstadoGradeRecurso.Pronto(lista)
            } catch (e: Throwable) {
                if (e.cancelamentoDeVerdade()) throw e
                val erroCat = mapearErroParaCatalogo(e)
                estadoFundos = EstadoGradeRecurso.Erro(erroCat)
                erroPopup = erroCat
                acaoErroAtiva = AcaoErroPerfil.CarregarFundos
            }
        }
    }

    fun executarSalvar() {
        if (!nomeValido || salvando || apagando) return
        salvando = true
        escopo.launch {
            try {
                // Depois que criarPerfil deu certo, o que falhou foi recarregar: o Tentar edita o perfil
                // criado (editarPerfil), nunca cria outro.
                val base = perfilInicial ?: perfilCriado
                val dados = DadosPerfilEdicao(
                    nome = nome.trim(),
                    avatarUrl = avatarUrl,
                    fundoUrl = fundoUrl,
                    infantil = infantil,
                    // Só vai o que mudou: valor igual ao de antes = "não mexi". fundoMudou com fundoUrl nulo = "Sem fundo".
                    avatarMudou = base == null || avatarUrl != base.avatarUrl,
                    fundoMudou = base == null || fundoUrl != base.fundo,
                )
                val salvo = if (base != null) {
                    gerenciamento.editarPerfil(base.id, dados)
                } else {
                    gerenciamento.criarPerfil(dados).also { perfilCriado = it }
                }
                // "salvando" fica ligado até a lista recarregar: o editor não reabre com o valor velho.
                aoSalvarComSucesso(
                    salvo,
                    if (ehEdicao) "Perfil salvo" else "Perfil criado",
                )
                salvando = false
            } catch (e: Throwable) {
                salvando = false
                if (e.cancelamentoDeVerdade()) throw e
                erroPopup = mapearErroParaCatalogo(e)
                acaoErroAtiva = AcaoErroPerfil.Salvar
            }
        }
    }

    fun executarApagar() {
        val alvo = perfilInicial ?: return
        if (!podeApagar || apagando || salvando) return
        apagando = true
        popupApagarAberto = false
        escopo.launch {
            try {
                gerenciamento.apagarPerfil(alvo.id)
                aoApagarComSucesso(alvo.id, "Perfil apagado")
                apagando = false
            } catch (e: Throwable) {
                apagando = false
                if (e.cancelamentoDeVerdade()) throw e
                erroPopup = mapearErroParaCatalogo(e)
                acaoErroAtiva = AcaoErroPerfil.Apagar
            }
        }
    }

    // Restaura foco ao voltar para o formulário ou abrir popups.
    LaunchedEffect(subTela, popupApagarAberto, erroPopup) {
        when {
            erroPopup != null -> {
                tentarFocarRepetindo(6, continuar = { erroPopup != null }) {
                    focoPopupErroTentar.tentarFocar()
                }
            }
            popupApagarAberto -> {
                tentarFocarRepetindo(6, continuar = { popupApagarAberto }) {
                    focoPopupCancelar.tentarFocar()
                }
            }
            subTela == SubTelaEditarPerfil.Formulario -> {
                val alvo = when (campoRetornoFormulario) {
                    "avatar" -> focoAvatar
                    "fundo" -> focoFundo
                    "infantil" -> if (mostrarInfantil) focoInfantil else focoNome
                    "salvar" -> focoSalvar
                    "cancelar" -> focoCancelar
                    "apagar" -> if (podeApagar) focoApagar else focoCancelar
                    else -> focoNome
                }
                tentarFocarRepetindo(6, continuar = { subTela == SubTelaEditarPerfil.Formulario && !popupApagarAberto && erroPopup == null }) {
                    alvo.tentarFocar()
                }
            }
        }
    }

    val algumPopupAberto = popupApagarAberto || erroPopup != null

    BackHandler(enabled = !algumPopupAberto) {
        if (salvando || apagando) return@BackHandler
        when (subTela) {
            SubTelaEditarPerfil.Formulario -> aoCancelar()
            SubTelaEditarPerfil.Nome -> {
                campoRetornoFormulario = "nome"
                subTela = SubTelaEditarPerfil.Formulario
            }
            SubTelaEditarPerfil.Avatar -> {
                campoRetornoFormulario = "avatar"
                subTela = SubTelaEditarPerfil.Formulario
            }
            SubTelaEditarPerfil.Fundo -> {
                campoRetornoFormulario = "fundo"
                subTela = SubTelaEditarPerfil.Formulario
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(FUNDO_EDITOR)
            .testTag("perfil:editar:tela"),
    ) {
        Row(Modifier.fillMaxSize()) {
            PainelPerfilLateral(
                perfil = perfilPainel,
                fundoUrl = fundoPainel,
                urlFundoBlur = urlFundoBlur,
                ehPrincipal = perfilInicial?.principal == true,
                modifier = Modifier
                    .weight(FRACAO_PAINEL_PERFIL)
                    .fillMaxHeight(),
            )

            Box(
                Modifier
                    .weight(1f - FRACAO_PAINEL_PERFIL)
                    .fillMaxHeight()
                    .focusProperties { canFocus = !algumPopupAberto },
            ) {
                AnimatedContent(
                    targetState = subTela,
                    transitionSpec = {
                        val entrar = if (reduzirMovimento) {
                            EnterTransition.None
                        } else {
                            // Como as listas: a tela velha sai primeiro (90 ms), a nova entra depois; nunca as duas misturadas.
                            fadeIn(tween(140, delayMillis = 90, easing = CurvaMovimento))
                        }
                        val sair = if (reduzirMovimento) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(90, easing = CurvaMovimento))
                        }
                        entrar togetherWith sair
                    },
                    label = "subTelaEditarPerfil",
                ) { atual ->
                    when (atual) {
                        SubTelaEditarPerfil.Formulario -> {
                            FormularioEditarPerfil(
                                ehEdicao = ehEdicao,
                                perfilPrevia = perfilPrevia,
                                nome = nome,
                                nomeValido = nomeValido,
                                fundoUrl = fundoUrl,
                                infantil = infantil,
                                mostrarInfantil = mostrarInfantil,
                                podeApagar = podeApagar,
                                salvando = salvando,
                                apagando = apagando,
                                focoNome = focoNome,
                                focoAvatar = focoAvatar,
                                focoFundo = focoFundo,
                                focoInfantil = focoInfantil,
                                focoSalvar = focoSalvar,
                                focoCancelar = focoCancelar,
                                focoApagar = focoApagar,
                                aoAbrirNome = {
                                    campoRetornoFormulario = "nome"
                                    subTela = SubTelaEditarPerfil.Nome
                                },
                                aoAbrirAvatar = {
                                    campoRetornoFormulario = "avatar"
                                    subTela = SubTelaEditarPerfil.Avatar
                                },
                                aoAbrirFundo = {
                                    campoRetornoFormulario = "fundo"
                                    subTela = SubTelaEditarPerfil.Fundo
                                },
                                aoAlternarInfantil = { infantil = !infantil },
                                aoSalvar = ::executarSalvar,
                                aoCancelar = { if (!salvando && !apagando) aoCancelar() },
                                aoPedirApagar = {
                                    campoRetornoFormulario = "apagar"
                                    popupApagarAberto = true
                                },
                            )
                        }

                        SubTelaEditarPerfil.Nome -> {
                            SubTelaNomePerfil(
                                nomeAtual = nome,
                                aoMudarNome = { novo ->
                                    nome = novo.take(MAX_CARACTERES_NOME_PERFIL)
                                },
                                aoConcluir = {
                                    campoRetornoFormulario = "nome"
                                    subTela = SubTelaEditarPerfil.Formulario
                                },
                            )
                        }

                        SubTelaEditarPerfil.Avatar -> {
                            SubTelaCatalogo(
                                tipo = "avatar",
                                titulo = "Escolha um avatar",
                                estado = estadoAvatares,
                                categorias = { lista ->
                                    lista.map { c -> Categoria(c.nome, c.avatares.map { ItemCatalogo(it.id, it.url, it.url) }) }
                                },
                                selecionadoUrl = avatarUrl,
                                aoPrever = { item -> previaAvatar = item?.url },
                                aoVoltar = { subTela = SubTelaEditarPerfil.Formulario },
                                aoEscolher = { escolhido ->
                                    avatarUrl = escolhido
                                    campoRetornoFormulario = "avatar"
                                    subTela = SubTelaEditarPerfil.Formulario
                                },
                            )
                        }

                        SubTelaEditarPerfil.Fundo -> {
                            SubTelaCatalogo(
                                tipo = "fundo",
                                titulo = "Escolha um plano de fundo",
                                estado = estadoFundos,
                                categorias = { lista ->
                                    listOf(Categoria("Padrão", listOf(ItemCatalogo("padrao", "", "")))) +
                                        lista.map { c -> Categoria(c.nome, c.fundos.map { ItemCatalogo(it.id, it.url, it.miniatura) }) }
                                },
                                selecionadoUrl = fundoUrl,
                                aoPrever = { item -> previaFundo = item?.let { PreviaFundo(it.url.ifBlank { null }) } },
                                aoVoltar = { subTela = SubTelaEditarPerfil.Formulario },
                                aoEscolher = { escolhido ->
                                    fundoUrl = escolhido
                                    campoRetornoFormulario = "fundo"
                                    subTela = SubTelaEditarPerfil.Formulario
                                },
                            )
                        }
                    }
                }
            }
        }

        if (popupApagarAberto && perfilInicial != null) {
            PopupConfirmarApagarPerfil(
                nomePerfil = perfilInicial.nome,
                focoCancelar = focoPopupCancelar,
                aoCancelar = { popupApagarAberto = false },
                aoConfirmar = ::executarApagar,
            )
        }

        erroPopup?.let { erroAtual ->
            PopupErroTV(
                erro = erroAtual,
                focoTentar = focoPopupErroTentar,
                aoTentar = {
                    val acao = acaoErroAtiva
                    erroPopup = null
                    acaoErroAtiva = null
                    when (acao) {
                        AcaoErroPerfil.Salvar -> executarSalvar()
                        AcaoErroPerfil.Apagar -> executarApagar()
                        AcaoErroPerfil.CarregarAvatares -> recarregarAvataresSeq++
                        AcaoErroPerfil.CarregarFundos -> recarregarFundosSeq++
                        null -> Unit
                    }
                },
                aoFechar = {
                    val acao = acaoErroAtiva
                    erroPopup = null
                    acaoErroAtiva = null
                    if (acao == AcaoErroPerfil.CarregarAvatares) {
                        campoRetornoFormulario = "avatar"
                        subTela = SubTelaEditarPerfil.Formulario
                    } else if (acao == AcaoErroPerfil.CarregarFundos) {
                        campoRetornoFormulario = "fundo"
                        subTela = SubTelaEditarPerfil.Formulario
                    }
                },
            )
        }
    }
}

/**
 * Painel esquerdo fixo: o fundo do perfil preenche tudo (decodificado no tamanho do painel, com a mesma
 * proporção, para não esticar), a foto de [TAMANHO_AVATAR_PAINEL] com borda branca um pouco acima do
 * centro e o nome embaixo. Fundo e foto trocam em crossfade, sem piscar.
 */
@Composable
private fun PainelPerfilLateral(
    perfil: PerfilUsuario,
    fundoUrl: String?,
    urlFundoBlur: String,
    ehPrincipal: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.clipToBounds().testTag("perfil:editar:painel")) {
        val densidade = LocalDensity.current
        val larguraPx = with(densidade) { maxWidth.roundToPx() }.coerceAtLeast(1)
        val alturaPx = with(densidade) { maxHeight.roundToPx() }.coerceAtLeast(1)
        // Em 4K o painel passa do limite de decodificação; reduz os dois lados juntos.
        val escala = minOf(
            1f,
            FUNDO_PERFIL_LARGURA_MAX_PX / larguraPx.toFloat(),
            FUNDO_PERFIL_ALTURA_MAX_PX / alturaPx.toFloat(),
        )
        FundoPerfil(
            urlFundo = fundoUrl,
            urlFundoBlur = urlFundoBlur,
            larguraMaxPx = (larguraPx * escala).roundToInt(),
            alturaMaxPx = (alturaPx * escala).roundToInt(),
            modifier = Modifier.fillMaxSize(),
            tag = "perfil:editar:fundo_preview",
        )
        // Escurece só a base, onde fica o nome: o fundo escolhido continua inteiro por cima.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.50f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.42f),
                    ),
                ),
        )
        Column(
            Modifier
                .align(Alignment.Center)
                .offset(y = (-26).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AvatarPreviaAoVivo(
                perfil = perfil,
                tamanho = TAMANHO_AVATAR_PAINEL,
                modifier = Modifier
                    .clip(CircleShape)
                    .border(3.dp, Color.White, CircleShape)
                    .testTag("perfil:editar:previa"),
            )
            Texto(
                texto = perfil.nome,
                estilo = Textos.tituloFileira.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 10f),
                ),
                cor = Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .testTag("perfil:editar:previa:nome"),
            )
            if (perfil.infantil || ehPrincipal) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (perfil.infantil) {
                        Selo(
                            texto = "Infantil",
                            corFundo = Cores.destaque.copy(alpha = 0.24f),
                            corTexto = Cores.texto,
                        )
                    }
                    if (ehPrincipal) {
                        Selo(
                            texto = "Principal",
                            corFundo = Color.White.copy(alpha = 0.14f),
                            corTexto = Cores.texto,
                        )
                    }
                }
            }
        }
    }
}

private data class ChaveAvatarPrevia(
    val url: String?,
    val inicial: String,
    val corInicio: Color,
    val corFim: Color,
)

/**
 * A foto só entra depois de decodificada: a nova camada nunca aparece vazia (inicial sobre o degradê)
 * durante o crossfade.
 */
@Composable
private fun AvatarPreviaAoVivo(
    perfil: PerfilUsuario,
    tamanho: Dp,
    modifier: Modifier = Modifier,
) {
    val contexto = LocalContext.current
    val reduzirMovimento = LocalReduzirMovimento.current
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }
    val tamanhoPx = with(LocalDensity.current) { tamanho.roundToPx() }.coerceAtLeast(1)
    val alvo = ChaveAvatarPrevia(
        url = perfil.avatarUrl?.takeIf { it.isNotBlank() },
        inicial = perfil.inicial,
        corInicio = perfil.corInicio,
        corFim = perfil.corFim,
    )
    var exibido by remember { mutableStateOf(alvo) }
    LaunchedEffect(alvo) {
        if (alvo != exibido && alvo.url != null) {
            try {
                carregador.execute(
                    ImageRequest.Builder(contexto).data(alvo.url).size(tamanhoPx, tamanhoPx).build(),
                )
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                // Falhou: o AvatarPerfil mostra a inicial, como em qualquer outra tela.
            }
        }
        exibido = alvo
    }
    Crossfade(
        targetState = exibido,
        modifier = modifier.semantics { this[ChaveAvatarPreviaUrl] = exibido.url.orEmpty() },
        animationSpec = tween(if (reduzirMovimento) 0 else 220, easing = CurvaMovimento),
        label = "avatarPreviaPerfil",
    ) { chave ->
        AvatarPerfil(
            perfil = perfil.copy(
                avatarUrl = chave.url,
                inicial = chave.inicial,
                corInicio = chave.corInicio,
                corFim = chave.corFim,
            ),
            tamanho = tamanho,
        )
    }
}

@Composable
private fun FormularioEditarPerfil(
    ehEdicao: Boolean,
    perfilPrevia: PerfilUsuario,
    nome: String,
    nomeValido: Boolean,
    fundoUrl: String?,
    infantil: Boolean,
    mostrarInfantil: Boolean,
    podeApagar: Boolean,
    salvando: Boolean,
    apagando: Boolean,
    focoNome: FocusRequester,
    focoAvatar: FocusRequester,
    focoFundo: FocusRequester,
    focoInfantil: FocusRequester,
    focoSalvar: FocusRequester,
    focoCancelar: FocusRequester,
    focoApagar: FocusRequester,
    aoAbrirNome: () -> Unit,
    aoAbrirAvatar: () -> Unit,
    aoAbrirFundo: () -> Unit,
    aoAlternarInfantil: () -> Unit,
    aoSalvar: () -> Unit,
    aoCancelar: () -> Unit,
    aoPedirApagar: () -> Unit,
) {
    val primeiroBotaoAcao = if (nomeValido) focoSalvar else focoCancelar
    val ultimoCampo = if (mostrarInfantil) focoInfantil else focoFundo
    val destinoAbaixoFundo = if (mostrarInfantil) focoInfantil else primeiroBotaoAcao

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Texto(
            texto = if (ehEdicao) "Preferências de perfil" else "Novo perfil",
            estilo = Textos.tituloTela.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            cor = Cores.texto,
            maxLinhas = 1,
            modifier = Modifier.testTag("perfil:editar:titulo"),
        )
        Spacer(Modifier.height(18.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LinhaOpcaoEditarPerfil(
                titulo = "Nome",
                valor = nome.trim().ifEmpty { "Obrigatório" },
                valorVazio = !nomeValido,
                foco = focoNome,
                tag = "perfil:editar:nome",
                aoSubir = {},
                aoDescer = { focoAvatar.tentarFocar() },
                aoConfirmar = aoAbrirNome,
            )

            LinhaOpcaoEditarPerfil(
                titulo = "Mudar avatar",
                valor = "",
                foco = focoAvatar,
                tag = "perfil:editar:avatar",
                aoSubir = { focoNome.tentarFocar() },
                aoDescer = { focoFundo.tentarFocar() },
                aoConfirmar = aoAbrirAvatar,
                miniatura = {
                    AvatarPerfil(perfil = perfilPrevia, tamanho = 34.dp)
                },
            )

            LinhaOpcaoEditarPerfil(
                titulo = "Mudar plano de fundo",
                valor = "",
                foco = focoFundo,
                tag = "perfil:editar:fundo",
                aoSubir = { focoAvatar.tentarFocar() },
                aoDescer = { destinoAbaixoFundo.tentarFocar() },
                aoConfirmar = aoAbrirFundo,
                miniatura = {
                    // Mesma proporção da miniatura do catálogo: 16:9 inteiro.
                    Box(
                        Modifier
                            .size(width = 58.dp, height = 58.dp * 9f / 16f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF2B2E44), Color(0xFF14151A)),
                                ),
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(6.dp)),
                    ) {
                        if (!fundoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = capa16x9DoFundo(fundoUrl),
                                contentDescription = "Prévia do fundo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                },
            )

            if (mostrarInfantil) {
                LinhaInterruptorEditarPerfil(
                    titulo = "Perfil infantil",
                    subtitulo = "Só conteúdos para crianças.",
                    ligado = infantil,
                    foco = focoInfantil,
                    tag = "perfil:editar:infantil",
                    aoSubir = { focoFundo.tentarFocar() },
                    aoDescer = { primeiroBotaoAcao.tentarFocar() },
                    aoAlternar = aoAlternarInfantil,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Pronto fica à direita, como na Crunchyroll; Apagar perfil, que é raro, fica na outra ponta.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (podeApagar) {
                BotaoAcaoPerfil(
                    texto = if (apagando) "Apagando..." else "Apagar perfil",
                    habilitado = !salvando && !apagando,
                    perigo = true,
                    largura = 150.dp,
                    foco = focoApagar,
                    tag = "perfil:editar:apagar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = {},
                    aoDireita = { focoCancelar.tentarFocar() },
                    aoConfirmar = aoPedirApagar,
                )
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoAcaoPerfil(
                    texto = "Cancelar",
                    habilitado = !salvando && !apagando,
                    largura = 112.dp,
                    foco = focoCancelar,
                    tag = "perfil:editar:cancelar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = { if (podeApagar) focoApagar.tentarFocar() },
                    aoDireita = { focoSalvar.tentarFocar() },
                    aoConfirmar = aoCancelar,
                )
                // O botão de gravar: "Pronto" na tela, `salvar` na tag (os testes antigos o chamam assim).
                BotaoAcaoPerfil(
                    texto = if (salvando) "Salvando..." else "Pronto",
                    habilitado = nomeValido && !salvando && !apagando,
                    destaque = true,
                    largura = 128.dp,
                    foco = focoSalvar,
                    tag = "perfil:editar:salvar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = { focoCancelar.tentarFocar() },
                    aoDireita = {},
                    aoConfirmar = aoSalvar,
                )
            }
        }

        if (ehEdicao && !podeApagar) {
            Spacer(Modifier.height(14.dp))
            Texto(
                texto = "Este perfil não pode ser apagado.",
                estilo = Textos.apoio.copy(fontSize = 14.sp),
                cor = Cores.texto60,
                modifier = Modifier.testTag("perfil:editar:nao_apagavel"),
            )
        }
    }
}

@Composable
private fun LinhaOpcaoEditarPerfil(
    titulo: String,
    valor: String,
    foco: FocusRequester,
    tag: String,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoConfirmar: () -> Unit,
    valorVazio: Boolean = false,
    miniatura: (@Composable () -> Unit)? = null,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(12.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoConfirmar)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.07f))
            .border(
                width = if (focado) 3.dp else 1.dp,
                color = if (focado) Color.White else Cores.bordaVidro,
                shape = forma,
            )
            .focusable()
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(
            texto = titulo,
            estilo = Textos.corpo.copy(
                fontSize = 16.sp,
                fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
            ),
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            miniatura?.invoke()
            if (valor.isNotEmpty()) {
                Texto(
                    texto = valor,
                    estilo = Textos.apoio.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    cor = when {
                        focado -> Cores.focoTexto.copy(alpha = 0.78f)
                        valorVazio -> Cores.destaque
                        else -> Cores.texto72
                    },
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 200.dp)
                        .testTag("$tag:valor"),
                )
            }
            Texto(
                texto = "›",
                estilo = Textos.corpo.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado) Cores.focoTexto else Cores.texto60,
            )
        }
    }
}

@Composable
private fun LinhaInterruptorEditarPerfil(
    titulo: String,
    subtitulo: String,
    ligado: Boolean,
    foco: FocusRequester,
    tag: String,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoAlternar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(12.dp)

    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoAlternar)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.07f))
            .border(
                width = if (focado) 3.dp else 1.dp,
                color = if (focado) Color.White else Cores.bordaVidro,
                shape = forma,
            )
            .focusable()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            Modifier.weight(1f).padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Texto(
                texto = titulo,
                estilo = Textos.corpo.copy(
                    fontSize = 16.sp,
                    fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
                ),
                cor = if (focado) Cores.focoTexto else Cores.texto,
                maxLinhas = 1,
            )
            Texto(
                texto = subtitulo,
                estilo = Textos.apoio.copy(fontSize = 14.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto72,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Texto(
                texto = if (ligado) "Ativado" else "Desativado",
                estilo = Textos.apoio.copy(fontSize = 14.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.78f) else Cores.texto72,
                modifier = Modifier.testTag("$tag:estado"),
            )
            InterruptorTV(ligado = ligado, focadoNaLinha = focado)
        }
    }
}

@Composable
private fun BotaoAcaoPerfil(
    texto: String,
    habilitado: Boolean,
    foco: FocusRequester,
    tag: String,
    aoSubir: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoConfirmar: () -> Unit,
    destaque: Boolean = false,
    perigo: Boolean = false,
    largura: Dp = 156.dp,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(Formas.botao)
    val fundoBase = when {
        !habilitado -> Color.White.copy(alpha = 0.06f)
        focado -> Cores.focoFundo
        perigo -> Color(0xFF4A1F24).copy(alpha = 0.88f)
        destaque -> Color.White.copy(alpha = 0.22f)
        else -> Cores.vidroPainel
    }
    val corTexto = when {
        !habilitado -> Cores.texto40
        focado -> if (perigo) Color(0xFFB42318) else Cores.focoTexto
        perigo -> Color(0xFFFFB4AB)
        else -> Cores.texto
    }
    val corBorda = when {
        focado -> Color.White
        perigo && habilitado -> Color(0xFFFF6B6B).copy(alpha = 0.45f)
        else -> Cores.bordaVidro
    }

    Box(
        Modifier
            .height(42.dp)
            .width(largura)
            .testTag(tag)
            .semantics {
                if (!habilitado) disabled()
            }
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionLeft -> { aoEsquerda(); true }
                        Key.DirectionRight -> { aoDireita(); true }
                        Key.DirectionDown -> true
                        else -> false
                    }
                } else false
            }
            .aoConfirmar {
                if (habilitado) aoConfirmar()
            }
            .clip(forma)
            .background(fundoBase)
            .border(
                width = if (focado) 3.dp else 1.dp,
                color = corBorda,
                shape = forma,
            )
            .focusable()
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = texto,
            estilo = Textos.botao.copy(
                fontSize = 15.sp,
                fontWeight = if (focado) FontWeight.Bold else FontWeight.SemiBold,
            ),
            cor = corTexto,
            maxLinhas = 1,
        )
    }
}

/**
 * Sub-tela Nome: o mesmo teclado da Busca e do Login, na área da direita; o nome aparece ao vivo
 * no painel esquerdo.
 */
@Composable
private fun SubTelaNomePerfil(
    nomeAtual: String,
    aoMudarNome: (String) -> Unit,
    aoConcluir: () -> Unit,
) {
    val nomeRef by rememberUpdatedState(nomeAtual)
    val aoMudarRef by rememberUpdatedState(aoMudarNome)

    val teclado = remember { EstadoTeclado() }
    val registro = remember { RegistroFoco() }
    val focoConcluir = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { registro.focar("perfil:nome:tecla:a") }
    }

    val formaPainel = RoundedCornerShape(Formas.painel)

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 28.dp)
            .testTag("perfil:editar:subtela_nome"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Texto(
            texto = "Nome do perfil",
            estilo = Textos.tituloTela.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            cor = Cores.texto,
            maxLinhas = 1,
        )

        val formaCampo = RoundedCornerShape(12.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(formaCampo)
                .background(Color.White.copy(alpha = 0.10f))
                .border(2.dp, Color.White.copy(alpha = 0.45f), formaCampo)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Texto(
                texto = nomeAtual.ifEmpty { "Digite o nome do perfil" },
                estilo = Textos.corpo.copy(fontSize = 18.sp),
                cor = if (nomeAtual.isEmpty()) Cores.texto60 else Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("perfil:nome:valor"),
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TecladoTv(
                estado = teclado,
                registro = registro,
                prefixoTecla = "perfil:nome:tecla:",
                prefixoAba = "perfil:nome:aba:",
                aoDigitar = { aoMudarRef(nomeRef + it) },
                aoEspaco = { aoMudarRef(nomeRef + " ") },
                aoApagar = { if (nomeRef.isNotEmpty()) aoMudarRef(nomeRef.dropLast(1)) },
                aoLimpar = { aoMudarRef("") },
                aoSairDireita = { focoConcluir.tentarFocar() },
                modifier = Modifier
                    .width(280.dp)
                    .height(ALTURA_PAINEL_TECLADO)
                    .clip(formaPainel)
                    .background(Cores.vidroPainel)
                    .border(1.dp, Cores.bordaVidro, formaPainel)
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            )

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Texto(
                    texto = "${nomeAtual.length}/$MAX_CARACTERES_NOME_PERFIL caracteres",
                    estilo = Textos.apoio.copy(fontSize = 14.sp),
                    cor = Cores.texto60,
                )
                BotaoAcaoPerfil(
                    texto = "Concluir",
                    habilitado = true,
                    destaque = true,
                    largura = 130.dp,
                    foco = focoConcluir,
                    tag = "perfil:nome:concluir",
                    aoSubir = {},
                    aoEsquerda = {
                        registro.focar("perfil:nome:tecla:${teclado.linhas()[0].last()}")
                    },
                    aoDireita = {},
                    aoConfirmar = aoConcluir,
                )
            }
        }
    }
}

private data class ItemCatalogo(val id: String, val url: String, val miniatura: String)

private data class Categoria(val nome: String, val itens: List<ItemCatalogo>)

/** O mesmo arquivo pode vir em outro tamanho (avatar do perfil x catálogo). */
private fun mesmaArte(a: String?, b: String?): Boolean =
    a.orEmpty().substringAfterLast('/') == b.orEmpty().substringAfterLast('/')

/**
 * Só a versão 1920x1080 do wallpaper é 16:9 de verdade; as de 360x115, 720x180 e 1920x400 são
 * recortes largos que cortariam a arte. A miniatura usa a 16:9 e a Coil a reduz ao tamanho do cartão.
 */
internal fun capa16x9DoFundo(url: String): String =
    url.replace(Regex("/wallpaper/\\d+x\\d+/"), "/wallpaper/1920x1080/")

/**
 * Catálogo de avatares ou fundos, na área da direita: uma fileira por categoria, com a contagem no
 * título. O painel esquerdo mostra o item em foco ao vivo; nada é gravado antes do OK.
 */
@Composable
private fun <T> SubTelaCatalogo(
    tipo: String,
    titulo: String,
    estado: EstadoGradeRecurso<T>,
    categorias: (List<T>) -> List<Categoria>,
    selecionadoUrl: String?,
    aoPrever: (ItemCatalogo?) -> Unit,
    aoEscolher: (String?) -> Unit,
    aoVoltar: () -> Unit,
) {
    // Carregando, erro ou catálogo vazio: sempre há um alvo de foco (o esqueleto ou o botão Voltar).
    val focoAlvo = remember { FocusRequester() }
    LaunchedEffect(estado) {
        if (estado !is EstadoGradeRecurso.Pronto || estado.itens.isEmpty()) tentarFocarRepetindo(8) { focoAlvo.tentarFocar() }
    }
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp)
            .testTag("perfil:editar:subtela_$tipo"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Texto(
            texto = titulo,
            estilo = Textos.tituloTela.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            cor = Cores.texto,
            maxLinhas = 1,
            modifier = Modifier
                .padding(start = 42.dp)
                .testTag("perfil:$tipo:titulo"),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (estado) {
                is EstadoGradeRecurso.Carregando -> {
                    val aro = rememberAroCarregando()
                    Column(
                        Modifier.testTag("perfil:$tipo:skeleton").alvoDeFocoCarregando(focoAlvo, aro).padding(start = 42.dp, end = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        repeat(3) { i ->
                            BlocoEsqueleto(
                                Modifier.fillMaxWidth().height(76.dp).then(if (i == 0) Modifier.aroNoPrimeiroBloco(aro, 12.dp) else Modifier),
                                raio = 12.dp,
                            )
                        }
                    }
                }
                is EstadoGradeRecurso.Erro -> AvisoEstado(
                    titulo = "Não foi possível carregar o catálogo.",
                    rotuloBotao = "Voltar",
                    focoBotao = focoAlvo,
                    aoClicarBotao = aoVoltar,
                    tagBotao = "perfil:$tipo:voltar",
                )
                is EstadoGradeRecurso.Pronto -> {
                    val lista = remember(estado.itens) { categorias(estado.itens) }
                    if (estado.itens.isEmpty()) {
                        AvisoEstado(
                            titulo = "Nenhum $tipo disponível no momento.",
                            rotuloBotao = "Voltar",
                            focoBotao = focoAlvo,
                            aoClicarBotao = aoVoltar,
                            tagBotao = "perfil:$tipo:voltar",
                        )
                    } else {
                        FileirasDoCatalogo(
                            tipo = tipo,
                            categorias = lista,
                            selecionadoUrl = selecionadoUrl,
                            aoFocar = aoPrever,
                            aoEscolher = { aoEscolher(it.url.ifBlank { null }) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileirasDoCatalogo(
    tipo: String,
    categorias: List<Categoria>,
    selecionadoUrl: String?,
    aoFocar: (ItemCatalogo) -> Unit,
    aoEscolher: (ItemCatalogo) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val redondo = tipo == "avatar"
    val larguraItem = if (redondo) TAMANHO_AVATAR_CATALOGO else LARGURA_FUNDO_CATALOGO
    val alturaItem = if (redondo) TAMANHO_AVATAR_CATALOGO else ALTURA_FUNDO_CATALOGO
    // Folga em volta do item para a ampliação de 1,08 e o aro caberem sem corte.
    val calha = 14.dp
    // A fileira nasce na borda do painel (os itens cortados somem ali); o conteúdo começa 28 dp depois.
    val inicioConteudo = 28.dp
    val folgaVertical = 12.dp // o aro do item focado (e a escala) não encosta no título da categoria
    val vao = 12.dp
    val alturaRotulo = 22.dp
    val espacoCategorias = 8.dp
    val alturaCategoria = alturaRotulo + alturaItem + folgaVertical * 2

    // Só itens e categorias inteiros contam; o próximo aparece pela ponta, na borda direita.
    val colunas = ((maxWidth - inicioConteudo - calha * 2 + vao) / (larguraItem + vao)).toInt().coerceAtLeast(1)
    val linhas = ((maxHeight + espacoCategorias) / (alturaCategoria + espacoCategorias)).toInt().coerceAtLeast(1)
    val alturaJanela = alturaCategoria * linhas + espacoCategorias * (linhas - 1)
    val resto = maxHeight - alturaJanela
    val espiada = if (resto >= 30.dp) minOf(resto, 44.dp) else 0.dp

    val inicial = remember(categorias) {
        categorias.indices.firstNotNullOfOrNull { c ->
            categorias[c].itens.indexOfFirst { mesmaArte(it.url, selecionadoUrl) }
                .takeIf { it >= 0 }?.let { c to it }
        } ?: (0 to 0)
    }
    // Primeira categoria e primeiro cartão de cada fileira: a rolagem só anda quando o foco sai da janela.
    val topo = remember(categorias) { intArrayOf(primeiroDaJanela(0, inicial.first, linhas)) }
    val inicios = remember(categorias) {
        mutableMapOf(inicial.first to primeiroDaJanela(0, inicial.second, colunas))
    }
    val coluna = rememberLazyListState(topo[0])
    // Estado das fileiras fica aqui: existe mesmo com a categoria fora da tela.
    val fileiras = remember(categorias) { mutableMapOf<Int, LazyListState>() }
    fun fileira(c: Int) = fileiras.getOrPut(c) { LazyListState(inicios[c] ?: 0) }
    val colunaPorFileira = remember(categorias) { mutableMapOf(inicial) }
    val registro = remember { RegistroFoco() }
    val escopo = rememberCoroutineScope()
    val reduzirMovimento = LocalReduzirMovimento.current
    // Só o último alvo tenta focar: um job antigo não pode puxar o foco de volta.
    val pendente = remember { arrayOfNulls<Job>(1) }

    fun mostrar(c: Int, i: Int) {
        val novoTopo = primeiroDaJanela(topo[0], c, linhas)
        if (novoTopo != topo[0]) {
            topo[0] = novoTopo
            escopo.launch { coluna.rolarSuavePara(novoTopo, 0, reduzirMovimento, 650) }
        }
        val atual = inicios[c] ?: 0
        val novo = primeiroDaJanela(atual, i, colunas)
        if (novo != atual) {
            inicios[c] = novo
            escopo.launch { fileira(c).rolarSuavePara(novo, 0, reduzirMovimento, 400) }
        }
    }

    fun focar(c: Int, i: Int) {
        if (c !in categorias.indices || i !in categorias[c].itens.indices) return
        pendente[0]?.cancel()
        if (!registro.focar("$c:$i")) {
            mostrar(c, i)
            pendente[0] = escopo.launch { tentarFocarRepetindo(30) { registro.focar("$c:$i") } }
        }
    }

    LaunchedEffect(categorias) {
        tentarFocarRepetindo(8) { registro.focar("${inicial.first}:${inicial.second}") }
    }

    // A rolagem é toda de [mostrar]; a automática do foco brigava com ela e a tela pulava.
    val rolagemEmAndamento = remember { { coluna.isScrollInProgress || fileiras.values.any { it.isScrollInProgress } } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica, LocalRolagemDoCatalogo provides rolagemEmAndamento) {
        LazyColumn(
            state = coluna,
            modifier = Modifier
                .fillMaxWidth()
                .height(maxHeight)
                .testTag("perfil:$tipo:grade"),
            // A rolagem vai até a borda da tela; o que sobra da janela vira folga no fim: a última categoria também sobe até o topo.
            contentPadding = PaddingValues(bottom = resto.coerceAtLeast(0.dp)),
            verticalArrangement = Arrangement.spacedBy(espacoCategorias),
        ) {
            itemsIndexed(categorias, key = { c, categoria -> "$c:${categoria.nome}" }) { c, categoria ->
                Column(Modifier.height(alturaCategoria)) {
                    Texto(
                        texto = "${categoria.nome} (${categoria.itens.size})",
                        estilo = Textos.apoio.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        cor = Cores.texto72,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .height(alturaRotulo)
                            .padding(start = inicioConteudo + calha)
                            .testTag("perfil:$tipo:categoria:$c"),
                    )
                    LazyRow(
                        state = fileira(c),
                        modifier = Modifier
                            .fillMaxWidth()
                            .setasDeMais(fileira(c), margem = 8.dp),
                        contentPadding = PaddingValues(
                            start = inicioConteudo + calha,
                            end = calha,
                            top = folgaVertical,
                            bottom = folgaVertical,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(vao),
                    ) {
                        itemsIndexed(categoria.itens) { i, item ->
                            CartaoCatalogo(
                                item = item,
                                redondo = redondo,
                                descricao = "${categoria.nome}, ${i + 1} de ${categoria.itens.size}",
                                selecionado = mesmaArte(item.url, selecionadoUrl),
                                chave = "$c:$i",
                                tag = "perfil:$tipo:item:${item.id}",
                                registro = registro,
                                aoFocar = {
                                    colunaPorFileira[c] = i
                                    aoFocar(item)
                                    mostrar(c, i)
                                },
                                aoTecla = { tecla ->
                                    when (tecla) {
                                        Key.DirectionLeft -> focar(c, i - 1)
                                        Key.DirectionRight -> focar(c, i + 1)
                                        Key.DirectionUp -> focar(c - 1, colunaPorFileira[c - 1] ?: 0)
                                        Key.DirectionDown -> focar(c + 1, colunaPorFileira[c + 1] ?: 0)
                                        else -> return@CartaoCatalogo false
                                    }
                                    true
                                },
                                aoConfirmar = { aoEscolher(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aro de foco por FORA do item: claro, com uma faixa escura por baixo que o separa de fotos de borda
 * branca. Fora, porque por dentro ele cobriria a borda da miniatura (e a miniatura é 16:9 inteira).
 */
private fun Modifier.aroDeFocoExterno(focado: Boolean, raio: Dp): Modifier =
    if (!focado) this else drawWithContent {
        drawContent()
        val r = raio.toPx()
        fun aro(largura: Dp, cor: Color) {
            val l = largura.toPx()
            drawRoundRect(
                color = cor,
                topLeft = Offset(-l / 2f, -l / 2f),
                size = Size(size.width + l, size.height + l),
                cornerRadius = CornerRadius(r + l / 2f),
                style = Stroke(l),
            )
        }
        aro(4.dp, Color.Black.copy(alpha = 0.85f))
        aro(3.dp, Color.White)
    }

@Composable
private fun CartaoCatalogo(
    item: ItemCatalogo,
    redondo: Boolean,
    descricao: String,
    selecionado: Boolean,
    chave: String,
    tag: String,
    registro: RegistroFoco,
    aoFocar: () -> Unit,
    aoTecla: (Key) -> Boolean,
    aoConfirmar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    DisposableEffect(chave) {
        registro.registrar(chave, foco)
        onDispose { registro.remover(chave, foco) }
    }
    val raio = if (redondo) TAMANHO_AVATAR_CATALOGO / 2 else 10.dp
    val forma = if (redondo) CircleShape else RoundedCornerShape(raio)
    Box(
        Modifier
            .size(
                if (redondo) TAMANHO_AVATAR_CATALOGO else LARGURA_FUNDO_CATALOGO,
                if (redondo) TAMANHO_AVATAR_CATALOGO else ALTURA_FUNDO_CATALOGO,
            )
            .graphicsLayer {
                scaleX = if (focado) 1.08f else 1f
                scaleY = if (focado) 1.08f else 1f
            }
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .onPreviewKeyEvent { it.type == KeyEventType.KeyDown && aoTecla(it.key) }
            .aoConfirmar(aoConfirmar)
            .aroDeFocoExterno(focado, raio)
            .clip(forma)
            .background(Cores.superficie)
            .then(if (selecionado && !focado) Modifier.border(2.dp, Cores.destaque, forma) else Modifier)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        if (item.url.isBlank() && item.miniatura.isBlank()) {
            Texto("Sem fundo", Textos.apoio.copy(fontSize = 14.sp), Cores.texto)
        } else {
            if (redondo) {
                AsyncImage(
                    model = item.miniatura,
                    contentDescription = descricao,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                MiniaturaDeFundo(capa16x9DoFundo(item.url.ifBlank { item.miniatura }), descricao)
            }
        }
        if (selecionado) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(4.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Cores.focoFundo),
                contentAlignment = Alignment.Center,
            ) {
                IconeConfirmado(Cores.focoTexto, Modifier.size(12.dp))
            }
        }
    }
}

/**
 * Popup de confirmação de exclusão de perfil com focus trap e foco inicial em "Cancelar".
 */
@Composable
internal fun PopupConfirmarApagarPerfil(
    nomePerfil: String,
    focoCancelar: FocusRequester,
    aoCancelar: () -> Unit,
    aoConfirmar: () -> Unit,
) {
    val reduzirMovimento = LocalReduzirMovimento.current
    val progresso = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    LaunchedEffect(reduzirMovimento) {
        if (reduzirMovimento) {
            progresso.snapTo(1f)
        } else {
            progresso.snapTo(0f)
            progresso.animateTo(1f, tween(200, easing = CurvaMovimento))
        }
    }
    val focoConfirmar = remember { FocusRequester() }
    val forma = RoundedCornerShape(Formas.painel)

    BackHandler(enabled = true) {
        aoCancelar()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.66f * progresso.value))
            .testTag("perfil:apagar:popup"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    val s = if (reduzirMovimento) 1f else 0.96f + 0.04f * p
                    scaleX = s
                    scaleY = s
                }
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Color.White.copy(alpha = 0.18f), forma)
                .padding(horizontal = 26.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Texto(
                texto = "Apagar perfil?",
                estilo = Textos.tituloFileira.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                cor = Cores.texto,
                modifier = Modifier.testTag("perfil:apagar:titulo"),
            )
            Texto(
                texto = "O perfil “$nomePerfil” será removido desta conta. Esta ação não pode ser desfeita.",
                estilo = Textos.sinopseDestaque.copy(fontSize = 15.sp, lineHeight = 21.sp),
                cor = Color.White.copy(alpha = 0.84f),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoAcaoPerfil(
                    texto = "Cancelar",
                    habilitado = true,
                    destaque = true,
                    foco = focoCancelar,
                    tag = "perfil:apagar:cancelar",
                    aoSubir = {},
                    aoEsquerda = {},
                    aoDireita = { focoConfirmar.tentarFocar() },
                    aoConfirmar = aoCancelar,
                )
                BotaoAcaoPerfil(
                    texto = "Apagar",
                    habilitado = true,
                    perigo = true,
                    foco = focoConfirmar,
                    tag = "perfil:apagar:confirmar",
                    aoSubir = {},
                    aoEsquerda = { focoCancelar.tentarFocar() },
                    aoDireita = {},
                    aoConfirmar = aoConfirmar,
                )
            }
        }
    }
}

/** No máximo 3 miniaturas de fundo (1920x1080 cada) baixando ao mesmo tempo. */
private val limiteMiniaturasFundo = kotlinx.coroutines.sync.Semaphore(3)

/** A grade de fundos diz se alguma rolagem (de categorias ou de fileira) está em andamento. */
private val LocalRolagemDoCatalogo = compositionLocalOf<() -> Boolean> { { false } }

/**
 * Miniatura 16:9 inteira do fundo. Só pede a imagem com a rolagem parada de verdade (150 ms sem rolar;
 * voltar a rolar cancela o pedido), respeita o limite de downloads simultâneos e decodifica no tamanho
 * do cartão, não nos 1920x1080 da arte. Não existe versão 16:9 menor para baixar.
 */
@Composable
private fun MiniaturaDeFundo(url: String, descricao: String?) {
    val contexto = LocalContext.current
    val rolando = LocalRolagemDoCatalogo.current
    // O cartão cresce 8% no foco: decodifica um pouco acima para não ficar mole.
    val (largura, altura) = with(androidx.compose.ui.platform.LocalDensity.current) {
        (LARGURA_FUNDO_CATALOGO * 1.1f).roundToPx() to (ALTURA_FUNDO_CATALOGO * 1.1f).roundToPx()
    }
    var imagem by remember(url) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(url) {
        snapshotFlow { rolando() }.collectLatest { andando ->
            if (andando || imagem != null) return@collectLatest
            kotlinx.coroutines.delay(150)
            limiteMiniaturasFundo.withPermit {
                val res = try {
                    coil3.SingletonImageLoader.get(contexto).execute(
                        coil3.request.ImageRequest.Builder(contexto).data(url).size(largura, altura).build(),
                    )
                } catch (e: Exception) {
                    if (e.cancelamentoDeVerdade()) throw e
                    null
                }
                imagem = (res as? coil3.request.SuccessResult)?.image?.let { it.toBitmap().asImageBitmap() }
            }
        }
    }
    imagem?.let {
        androidx.compose.foundation.Image(
            bitmap = it,
            contentDescription = descricao,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
