package dev.krunchytv.tv.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class SubTelaEditarPerfil {
    Formulario,
    Nome,
    Avatar,
    Fundo,
}

private const val MAX_CARACTERES_NOME_PERFIL = 24

private fun Modifier.scrimLocalCabecalho(): Modifier = drawBehind {
    val cx = size.width * 0.42f
    val cy = size.height * 0.50f
    val rx = (size.width * 0.68f).coerceAtLeast(1f)
    val ry = (size.height * 1.10f).coerceAtLeast(1f)
    val pivot = Offset(cx, cy)
    scale(scaleX = 1f, scaleY = ry / rx, pivot = pivot) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color(0xFF101116).copy(alpha = 0.62f),
                0.55f to Color(0xFF101116).copy(alpha = 0.36f),
                1f to Color.Transparent,
                center = pivot,
                radius = rx,
            ),
            radius = rx,
            center = pivot,
        )
    }
}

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

/**
 * E5c: Tela cheia de Editar / Novo perfil no estilo Ajustes:
 * - Fundo ao vivo com o mesmo crossfade (400 ms) da tela "Quem está assistindo?".
 * - Campos: Nome (teclado na tela), Avatar (grade com rolagem; foco aumenta), Fundo (grade 16:9
 *   com prévia ao vivo), Perfil infantil (interruptor, quando suportado).
 * - Ações: Salvar (desabilitado com nome vazio), Cancelar e, só em editar quando permitido,
 *   "Apagar perfil" com popup de confirmação (focus trap, foco inicial em Cancelar).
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

    // Carrega avatares ao entrar na sub-tela Avatar.
    LaunchedEffect(subTela, recarregarAvataresSeq) {
        if (subTela == SubTelaEditarPerfil.Avatar) {
            estadoAvatares = EstadoGradeRecurso.Carregando
            try {
                val lista = gerenciamento.avataresPorCategoria()
                estadoAvatares = EstadoGradeRecurso.Pronto(lista)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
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
                val dados = DadosPerfilEdicao(
                    nome = nome.trim(),
                    avatarUrl = avatarUrl,
                    fundoUrl = fundoUrl,
                    infantil = infantil,
                )
                val salvo = if (perfilInicial != null) {
                    gerenciamento.editarPerfil(perfilInicial.id, dados)
                } else {
                    gerenciamento.criarPerfil(dados)
                }
                // "salvando" fica ligado até a lista recarregar: o editor não reabre com o valor velho.
                aoSalvarComSucesso(
                    salvo,
                    if (ehEdicao) "Perfil salvo" else "Perfil criado",
                )
                salvando = false
            } catch (e: CancellationException) {
                salvando = false
                throw e
            } catch (e: Throwable) {
                salvando = false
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
            } catch (e: CancellationException) {
                apagando = false
                throw e
            } catch (e: Throwable) {
                apagando = false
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
            .background(Color(0xFF14151A))
            .testTag("perfil:editar:tela"),
    ) {
        // Fundo escolhido atrás do formulário. Os catálogos são opacos: nem compõe nem decodifica ali.
        if (subTela != SubTelaEditarPerfil.Avatar && subTela != SubTelaEditarPerfil.Fundo) {
            FundoPerfil(
                urlFundo = fundoUrl,
                urlFundoBlur = urlFundoBlur,
                modifier = Modifier.fillMaxSize(),
                tag = "perfil:editar:fundo_preview",
            )
        }

        val duracaoTroca = if (reduzirMovimento) 0 else 220
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !algumPopupAberto },
        ) {
            AnimatedContent(
                targetState = subTela,
                transitionSpec = {
                    val entrar = if (reduzirMovimento) {
                        EnterTransition.None
                    } else {
                        fadeIn(tween(duracaoTroca, easing = CurvaMovimento)) +
                            scaleIn(initialScale = 0.98f, animationSpec = tween(duracaoTroca, easing = CurvaMovimento))
                    }
                    val sair = if (reduzirMovimento) {
                        ExitTransition.None
                    } else {
                        fadeOut(tween(160, easing = CurvaMovimento)) +
                            scaleOut(targetScale = 0.98f, animationSpec = tween(160, easing = CurvaMovimento))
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
                            ehPrincipal = perfilInicial?.principal == true,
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
                            titulo = "Escolher avatar",
                            estado = estadoAvatares,
                            categorias = { lista ->
                                lista.map { c -> Categoria(c.nome, c.avatares.map { ItemCatalogo(it.id, it.url, it.url) }) }
                            },
                            selecionadoUrl = avatarUrl,
                            perfilPrevia = perfilPrevia,
                            previaDoItem = { perfil, item -> perfil.copy(avatarUrl = item.url) },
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
                            titulo = "Escolher fundo",
                            estado = estadoFundos,
                            categorias = { lista ->
                                listOf(Categoria("Padrão", listOf(ItemCatalogo("padrao", "", "")))) +
                                    lista.map { c -> Categoria(c.nome, c.fundos.map { ItemCatalogo(it.id, it.url, it.miniatura) }) }
                            },
                            selecionadoUrl = fundoUrl,
                            perfilPrevia = perfilPrevia,
                            previaDoItem = { perfil, item -> perfil.copy(fundo = item.miniatura.ifBlank { null }) },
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
    ehPrincipal: Boolean,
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
    val formaPainel = RoundedCornerShape(Formas.painel)

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = Formas.margemHorizontal, vertical = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Cabeçalho estilo Ajustes com scrim radial local suave (não escurece a faixa inteira).
        Column(
            modifier = Modifier
                .scrimLocalCabecalho()
                .padding(end = 36.dp, top = 4.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Texto(
                texto = if (ehEdicao) "Editar perfil" else "Novo perfil",
                estilo = Textos.tituloDestaque.copy(
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.78f),
                        offset = Offset(0f, 2f),
                        blurRadius = 10f,
                    ),
                ),
                cor = Cores.texto,
                modifier = Modifier.testTag("perfil:editar:titulo"),
            )
            Texto(
                texto = if (ehEdicao) {
                    "Personalize o nome, o avatar e o fundo exibido na TV."
                } else {
                    "Configure o nome, o avatar e o fundo do novo perfil."
                },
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

        // Corpo em 2 colunas: prévia à esquerda + linhas estilo Ajustes à direita.
        Row(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Coluna esquerda: cartão de prévia do perfil.
            Column(
                Modifier
                    .width(248.dp)
                    .clip(formaPainel)
                    .background(Cores.vidroPainel)
                    .border(1.dp, Cores.bordaVidro, formaPainel)
                    .padding(horizontal = 22.dp, vertical = 26.dp)
                    .testTag("perfil:editar:previa"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier
                        .size(124.dp)
                        .clip(CircleShape)
                        .border(2.dp, Color.White.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    AvatarPerfil(perfil = perfilPrevia, tamanho = 124.dp)
                }

                Texto(
                    texto = nome.trim().ifEmpty { "Sem nome" },
                    estilo = Textos.tituloFileira.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    cor = if (nomeValido) Cores.texto else Cores.texto60,
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("perfil:editar:previa:nome"),
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (infantil) {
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

                if (ehEdicao && !podeApagar) {
                    Texto(
                        texto = "Este perfil não pode ser apagado.",
                        estilo = Textos.apoio.copy(fontSize = 14.sp, textAlign = TextAlign.Center),
                        cor = Cores.texto60,
                        modifier = Modifier.testTag("perfil:editar:nao_apagavel"),
                    )
                }
            }

            // Coluna direita: lista de campos estilo Ajustes.
            Column(
                Modifier
                    .weight(1f)
                    .clip(formaPainel)
                    .background(Cores.vidroPainel)
                    .border(1.dp, Cores.bordaVidro, formaPainel)
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val primeiroBotaoAcao = if (nomeValido) focoSalvar else focoCancelar
                val destinoAbaixoFundo = if (mostrarInfantil) focoInfantil else primeiroBotaoAcao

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
                    titulo = "Avatar",
                    valor = if (perfilPrevia.avatarUrl.isNullOrBlank()) "Inicial" else "Personalizado",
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
                    titulo = "Fundo",
                    valor = if (fundoUrl.isNullOrBlank()) "Padrão" else "Personalizado",
                    foco = focoFundo,
                    tag = "perfil:editar:fundo",
                    aoSubir = { focoAvatar.tentarFocar() },
                    aoDescer = { destinoAbaixoFundo.tentarFocar() },
                    aoConfirmar = aoAbrirFundo,
                    miniatura = {
                        Box(
                            Modifier
                                .width(58.dp)
                                .height(33.dp)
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
                                    model = fundoUrl,
                                    contentDescription = "Prévia do fundo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    },
                )

                if (mostrarInfantil) {
                    LinhaInterruptorEditarPerfil(
                        titulo = "Perfil infantil",
                        subtitulo = "Mostra apenas conteúdos adequados para crianças.",
                        ligado = infantil,
                        foco = focoInfantil,
                        tag = "perfil:editar:infantil",
                        aoSubir = { focoFundo.tentarFocar() },
                        aoDescer = { primeiroBotaoAcao.tentarFocar() },
                        aoAlternar = aoAlternarInfantil,
                    )
                }
            }
        }

        // Rodapé de ações: Salvar, Cancelar e (só em editar se permitido) Apagar perfil.
        val ultimoCampo = if (mostrarInfantil) focoInfantil else focoFundo
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotaoAcaoPerfil(
                    texto = if (salvando) "Salvando..." else "Salvar",
                    habilitado = nomeValido && !salvando && !apagando,
                    destaque = true,
                    foco = focoSalvar,
                    tag = "perfil:editar:salvar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = {},
                    aoDireita = { focoCancelar.tentarFocar() },
                    aoConfirmar = aoSalvar,
                )

                BotaoAcaoPerfil(
                    texto = "Cancelar",
                    habilitado = !salvando && !apagando,
                    foco = focoCancelar,
                    tag = "perfil:editar:cancelar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = { focoSalvar.tentarFocar() },
                    aoDireita = {
                        if (podeApagar) focoApagar.tentarFocar()
                    },
                    aoConfirmar = aoCancelar,
                )
            }

            if (podeApagar) {
                BotaoAcaoPerfil(
                    texto = if (apagando) "Apagando..." else "Apagar perfil",
                    habilitado = !salvando && !apagando,
                    perigo = true,
                    foco = focoApagar,
                    tag = "perfil:editar:apagar",
                    aoSubir = { ultimoCampo.tentarFocar() },
                    aoEsquerda = { focoCancelar.tentarFocar() },
                    aoDireita = {},
                    aoConfirmar = aoPedirApagar,
                )
            }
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
                modifier = Modifier.testTag("$tag:valor"),
            )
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
            .padding(horizontal = 18.dp, vertical = 12.dp),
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
            .width(if (perigo) 176.dp else 156.dp)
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
            .padding(horizontal = 20.dp),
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
 * Sub-tela Nome: teclado na tela reutilizando o mesmo conjunto de componentes de Buscar/Login.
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
            .padding(horizontal = Formas.margemHorizontal, vertical = 28.dp)
            .testTag("perfil:editar:subtela_nome"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            Modifier.width(760.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Teclado na tela (esquerda)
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

            // Painel do nome (direita)
            Column(
                Modifier
                    .weight(1f)
                    .clip(formaPainel)
                    .background(Cores.vidroPainel)
                    .border(1.dp, Cores.bordaVidro, formaPainel)
                    .padding(horizontal = 26.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Texto(
                    texto = "Nome do perfil",
                    estilo = Textos.tituloTela.copy(fontSize = 24.sp),
                    cor = Cores.texto,
                )

                val formaCampo = RoundedCornerShape(12.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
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

                Texto(
                    texto = "${nomeAtual.length}/$MAX_CARACTERES_NOME_PERFIL caracteres",
                    estilo = Textos.apoio.copy(fontSize = 14.sp),
                    cor = Cores.texto60,
                )

                Spacer(Modifier.height(4.dp))

                BotaoAcaoPerfil(
                    texto = "Concluir",
                    habilitado = true,
                    destaque = true,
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

private fun miniaturaDoFundo(url: String): String =
    url.replace(Regex("/wallpaper/\\d+x\\d+/"), "/wallpaper/360x115/")

/**
 * A 720x180 traz a arte 16:9 inteira no centro (320x180) com as laterais estendidas: o recorte do cartão
 * mostra o mesmo quadro da 1920x1080 com ~8x menos dados. Só existem 360x115, 720x180 e as grandes.
 */
internal fun capaDoCartao(url: String): String = url.replace("/wallpaper/360x115/", "/wallpaper/720x180/")

/**
 * Catálogo de avatares ou fundos: prévia do perfil na metade esquerda; na direita, uma fileira por
 * categoria. Tudo aqui é miniatura; o fundo
 * grande só é carregado depois do OK.
 */
@Composable
private fun <T> SubTelaCatalogo(
    tipo: String,
    titulo: String,
    estado: EstadoGradeRecurso<T>,
    categorias: (List<T>) -> List<Categoria>,
    selecionadoUrl: String?,
    perfilPrevia: PerfilUsuario,
    previaDoItem: (PerfilUsuario, ItemCatalogo) -> PerfilUsuario,
    aoEscolher: (String?) -> Unit,
) {
    var emFoco by remember { mutableStateOf<ItemCatalogo?>(null) }
    val perfil = emFoco?.let { previaDoItem(perfilPrevia, it) } ?: perfilPrevia
    val fundoPrevia = perfil.fundo?.takeIf { it.isNotBlank() }?.let(::miniaturaDoFundo)

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF14151A))
            .padding(horizontal = Formas.margemHorizontal, vertical = 28.dp)
            .testTag("perfil:editar:subtela_$tipo"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Texto(
            texto = titulo,
            estilo = Textos.tituloDestaque.copy(fontSize = 28.sp, lineHeight = 32.sp),
            cor = Cores.texto,
            modifier = Modifier.testTag("perfil:$tipo:titulo"),
        )
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(Modifier.width(384.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Proporção da miniatura (360x115): a arte aparece inteira e sem decodificar a grande.
                Box(
                    Modifier
                        .size(384.dp, 123.dp)
                        .clip(RoundedCornerShape(Formas.painel))
                        .background(Cores.superficie)
                        .testTag("perfil:catalogo:previa"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (fundoPrevia != null) {
                        AsyncImage(
                            model = fundoPrevia,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("perfil:catalogo:fundo")
                                .semantics { this[ChaveFundoPerfilUrl] = fundoPrevia },
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AvatarPerfil(perfil, 68.dp)
                        Texto(
                            texto = perfil.nome,
                            estilo = Textos.apoio.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                shadow = Shadow(Color.Black, Offset(0f, 1f), 8f),
                            ),
                            cor = Cores.texto,
                            maxLinhas = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Texto(
                    texto = "OK escolhe. Voltar cancela.",
                    estilo = Textos.apoio.copy(fontSize = 14.sp),
                    cor = Cores.texto72,
                )
            }

            Box(Modifier.weight(1f).fillMaxHeight()) {
                when (estado) {
                    is EstadoGradeRecurso.Carregando -> Column(
                        Modifier.testTag("perfil:$tipo:skeleton").padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        repeat(3) {
                            BlocoEsqueleto(Modifier.fillMaxWidth().height(76.dp), raio = 12.dp)
                        }
                    }
                    is EstadoGradeRecurso.Erro -> Unit
                    is EstadoGradeRecurso.Pronto -> {
                        val lista = remember(estado.itens) { categorias(estado.itens) }
                        if (estado.itens.isEmpty()) {
                            AvisoEstado(titulo = "Nenhum $tipo disponível no momento.")
                        } else {
                            FileirasDoCatalogo(
                                tipo = tipo,
                                categorias = lista,
                                selecionadoUrl = selecionadoUrl,
                                aoFocar = { emFoco = it },
                                aoEscolher = { aoEscolher(it.url.ifBlank { null }) },
                            )
                        }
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
    // Só cartões e categorias inteiros: a lista tem o tamanho exato do que cabe.
    val redondo = tipo == "avatar"
    val largura = if (redondo) alturaCartaoCatalogo else larguraCartaoCatalogo
    val calha = 13.dp
    val colunas = ((maxWidth - calha * 2) / (largura + 16.dp)).toInt().coerceAtLeast(1)
    val linhas = ((maxHeight + 10.dp) / (alturaCategoria + 10.dp)).toInt().coerceAtLeast(1)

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
            escopo.launch { coluna.rolarSuavePara(novoTopo, 0, if (reduzirMovimento) 0 else 650) }
        }
        val atual = inicios[c] ?: 0
        val novo = primeiroDaJanela(atual, i, colunas)
        if (novo != atual) {
            inicios[c] = novo
            escopo.launch { fileira(c).rolarSuavePara(novo, 0, if (reduzirMovimento) 0 else 400) }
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
    CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica) {
        LazyColumn(
            state = coluna,
            modifier = Modifier
                .fillMaxWidth()
                .height(alturaCategoria * linhas + 10.dp * (linhas - 1))
                .testTag("perfil:$tipo:grade"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(categorias, key = { c, categoria -> "$c:${categoria.nome}" }) { c, categoria ->
                Column(Modifier.height(alturaCategoria), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Texto(
                        texto = categoria.nome,
                        estilo = Textos.apoio.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        cor = Cores.texto72,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = calha + 8.dp),
                    )
                    LazyRow(
                            state = fileira(c),
                            modifier = Modifier
                                .width((largura + 16.dp) * colunas + calha * 2)
                                .setasDeMais(fileira(c), margem = calha / 2)
                                .padding(horizontal = calha),
                            contentPadding = PaddingValues(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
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

/** Tamanho do cartão de episódio da página do anime. */
private val larguraCartaoCatalogo = 205.dp
private val alturaCartaoCatalogo = 115.5.dp
private val alturaCategoria = 156.dp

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
    val forma = if (redondo) CircleShape else RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(if (redondo) alturaCartaoCatalogo else larguraCartaoCatalogo, alturaCartaoCatalogo)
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
            .clip(forma)
            .background(Cores.superficie)
            .border(
                width = if (focado) 3.dp else if (selecionado) 2.dp else 1.dp,
                color = when {
                    focado -> Color.White
                    selecionado -> Cores.destaque
                    else -> Color.White.copy(alpha = 0.18f)
                },
                shape = forma,
            )
            .separadorDoAro(focado, forma)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        if (item.miniatura.isBlank()) {
            Texto("Sem fundo", Textos.apoio.copy(fontSize = 14.sp), Cores.texto)
        } else {
            AsyncImage(
                model = capaDoCartao(item.miniatura),
                contentDescription = descricao,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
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
