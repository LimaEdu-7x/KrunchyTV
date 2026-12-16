package dev.krunchytv.tv.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.rotate
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.krunchytv.tv.BuildConfig
import dev.krunchytv.tv.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay

enum class SecaoAjustes(val titulo: String, val descricao: String, val glifo: Int) {
    PerfilEConta(
        titulo = "Perfil e conta",
        glifo = R.drawable.ic_ajustes_person,
        descricao = "Troque o perfil ativo, confira a conta conectada ou encerre a sessão nesta TV.",
    ),
    Reproducao(
        titulo = "Reprodução",
        glifo = R.drawable.ic_ajustes_play_circle,
        descricao = "Defina a qualidade padrão, o tempo de avanço e retrocesso e as ações automáticas.",
    ),
    AudioELegendas(
        titulo = "Áudio e legendas",
        glifo = R.drawable.ic_ajustes_subtitles,
        descricao = "Escolha os idiomas preferidos e visualize o tamanho das legendas antes de assistir.",
    ),
    Avaliacoes(
        titulo = "Avaliações",
        glifo = R.drawable.ic_ajustes_star,
        descricao = "Defina a fonte principal de notas nos episódios e chaves opcionais de API.",
    ),
    Aparencia(
        titulo = "Aparência",
        glifo = R.drawable.ic_ajustes_palette,
        descricao = "Ajuste animações e transições da interface para maior conforto visual.",
    ),
    Sobre(
        titulo = "Sobre",
        glifo = R.drawable.ic_ajustes_info,
        descricao = "Versão do aplicativo, avisos legais e licenças de código aberto.",
    ),
}

/**
 * R22 B: Interruptor liga/desliga animado (pick-ui-library: updateTransition, como no +/✓).
 */
@Composable
fun InterruptorTV(
    ligado: Boolean,
    focadoNaLinha: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduzirMovimento = LocalReduzirMovimento.current
    val duracao = if (reduzirMovimento) 0 else 200
    val transicao = updateTransition(targetState = ligado, label = "interruptorTV")
    val progresso by transicao.animateFloat(
        transitionSpec = { tween(duracao, easing = CurvaMovimento) },
        label = "progressoInterruptor",
    ) { ativo -> if (ativo) 1f else 0f }

    val corTrilho by animateColorAsState(
        targetValue = when {
            ligado -> Cores.destaque
            focadoNaLinha -> Color(0xFF101116).copy(alpha = 0.24f)
            else -> Color.White.copy(alpha = 0.20f)
        },
        animationSpec = tween(duracao, easing = CurvaMovimento),
        label = "corTrilhoInterruptor",
    )

    Box(
        modifier
            .width(44.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(corTrilho)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = (20f * progresso).dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/**
 * R22 B: Tela de Ajustes completa no estilo Apple TV.
 * - Lista vertical de 6 seções com título "Ajustes" grande à esquerda, valor atual em cinza e seta ">".
 * - Entrar com Direita/OK desliza para a sub-tela; Voltar/Esquerda devolve ao mesmo item da lista.
 * - Reescolher a aba Ajustes volta ao topo da lista principal.
 */
@Composable
fun TelaAjustes(
    abaAtiva: Aba = Aba.Ajustes,
    ativa: Boolean = true,
    aoEscolherAba: (Aba) -> Unit,
    sinalVoltarAoTopo: Int = 0,
    secaoInicial: SecaoAjustes? = null,
) {
    val contexto = LocalContext.current
    val perfilAtual = LocalPerfilAtual.current
    val aoAbrirPerfil = LocalAbrirEscolherPerfil.current
    val aoSairDaConta = LocalSairDaConta.current
    val reduzirMovimento = LocalReduzirMovimento.current
    val aoMudarReduzirMovimento = LocalAoMudarReduzirMovimento.current
    val armazenamentoChaves = LocalArmazenamentoChavesAvaliacao.current

    // Estado de preferências persistidas.
    var qualidadePadrao by remember { mutableStateOf(PreferenciasApp.lerQualidadePadrao(contexto)) }
    var puloAvancarSeg by remember { mutableIntStateOf(PreferenciasApp.lerAvancarSeg(contexto)) }
    var puloRetrocederSeg by remember { mutableIntStateOf(PreferenciasApp.lerRetrocederSeg(contexto)) }
    var reproduzirProximoAuto by remember { mutableStateOf(PreferenciasApp.lerReproduzirProximoAuto(contexto)) }
    var pularAberturaAuto by remember { mutableStateOf(PreferenciasApp.lerPularAberturaAuto(contexto)) }
    var idiomaAudio by remember { mutableStateOf(PreferenciasApp.lerIdiomaAudio(contexto)) }
    var idiomaLegenda by remember { mutableStateOf(PreferenciasApp.lerIdiomaLegenda(contexto)) }
    // Ajustes 6: estilo de legenda salvo POR PERFIL (TV ou Personalizado).
    var estiloLegenda by remember(perfilAtual.id) {
        mutableStateOf(PreferenciasApp.lerEstiloLegenda(contexto, perfilAtual.id))
    }
    var fonteAvaliacao by remember {
        mutableStateOf(PreferenciasAvaliacao.lerFontePadrao(contexto))
    }

    // Navegação interna.
    var secaoAberta by rememberSaveable { mutableStateOf(secaoInicial) }
    var indiceSecaoFocada by rememberSaveable {
        mutableIntStateOf(secaoInicial?.ordinal ?: 0)
    }
    var personalizandoLegenda by rememberSaveable { mutableStateOf(false) }
    var voltouDeLegenda by remember { mutableStateOf(false) }
    var popupSairAberto by remember { mutableStateOf(false) }
    var popupGithubAberto by remember { mutableStateOf(false) }
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }

    var menuAberto by remember { mutableStateOf(false) }
    var pilulaFocada by remember { mutableStateOf(false) }
    var ultimoFocoConteudo by remember { mutableStateOf<FocusRequester?>(null) }
    var focoAntesPilula by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoSinalTopoProcessado by rememberSaveable { mutableIntStateOf(sinalVoltarAoTopo) }

    val focoPilula = remember { FocusRequester() }
    val focosMenu = remember { Aba.entries.associateWith { FocusRequester() } }
    val focosLista = remember { SecaoAjustes.entries.map { FocusRequester() } }
    val focoPopupSair = remember { FocusRequester() }
    val focoBotaoSair = remember { FocusRequester() }
    val focoPopupGithub = remember { FocusRequester() }
    val focoBotaoGithubSobre = remember { FocusRequester() }

    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0 && avisoToast != null) {
            delay(2400L)
            avisoToast = null
        }
    }

    fun mostrarAviso(msg: String) {
        avisoToast = msg
        avisoSeq++
    }

    // Reescolher a aba Ajustes volta ao topo da lista principal.
    LaunchedEffect(sinalVoltarAoTopo, ativa) {
        if (ativa && sinalVoltarAoTopo != ultimoSinalTopoProcessado) {
            ultimoSinalTopoProcessado = sinalVoltarAoTopo
            menuAberto = false
            pilulaFocada = false
            popupSairAberto = false
            popupGithubAberto = false
            secaoAberta = null
            indiceSecaoFocada = 0
            focoAntesPilula = null
            ultimoFocoConteudo = focosLista.first()
            tentarFocarRepetindo(6, continuar = { !menuAberto && secaoAberta == null }) {
                focosLista.first().tentarFocar()
            }
        }
    }

    // Restaura foco ao abrir/fechar menu ou voltar para a lista principal.
    LaunchedEffect(ativa, menuAberto, secaoAberta, popupSairAberto, popupGithubAberto) {
        if (!ativa) return@LaunchedEffect
        when {
            popupGithubAberto -> {
                tentarFocarRepetindo(6, continuar = { popupGithubAberto }) {
                    focoPopupGithub.tentarFocar()
                }
            }
            popupSairAberto -> {
                tentarFocarRepetindo(6, continuar = { popupSairAberto }) {
                    focoPopupSair.tentarFocar()
                }
            }
            menuAberto -> {
                tentarFocarRepetindo(6, continuar = { menuAberto }) {
                    focosMenu.getValue(abaAtiva).tentarFocar()
                }
            }
            secaoAberta == null -> {
                val alvo = focoAntesPilula ?: focosLista[indiceSecaoFocada.coerceIn(0, focosLista.lastIndex)]
                focoAntesPilula = null
                tentarFocarRepetindo(6, continuar = { !menuAberto && secaoAberta == null }) {
                    alvo.tentarFocar()
                }
            }
        }
    }

    val abrirMenuAjustes: () -> Unit = {
        if (!pilulaFocada && !menuAberto) {
            focoAntesPilula = if (secaoAberta == null) {
                focosLista[indiceSecaoFocada.coerceIn(0, focosLista.lastIndex)]
            } else {
                ultimoFocoConteudo
            }
        }
        pilulaFocada = false
        menuAberto = true
    }

    val fecharMenu: () -> Unit = {
        pilulaFocada = false
        menuAberto = false
        if (secaoAberta != null) {
            val destino = focoAntesPilula ?: ultimoFocoConteudo
            focoAntesPilula = null
            destino?.tentarFocar()
        }
    }

    val sairPilulaAjustes: () -> Unit = {
        pilulaFocada = false
        val destino = focoAntesPilula
            ?: ultimoFocoConteudo
            ?: focosLista[indiceSecaoFocada.coerceIn(0, focosLista.lastIndex)]
        focoAntesPilula = null
        destino.tentarFocar()
    }

    val voltarParaLista: () -> Unit = {
        popupSairAberto = false
        popupGithubAberto = false
        pilulaFocada = false
        focoAntesPilula = null
        ultimoFocoConteudo = null
        personalizandoLegenda = false
        voltouDeLegenda = false
        secaoAberta = null
    }

    val algumPopupAberto = popupSairAberto || popupGithubAberto

    BackHandler(enabled = ativa && popupGithubAberto) {
        popupGithubAberto = false
        focoBotaoGithubSobre.tentarFocar()
    }

    BackHandler(enabled = ativa && !popupGithubAberto && popupSairAberto) {
        popupSairAberto = false
        focoBotaoSair.tentarFocar()
    }

    BackHandler(enabled = ativa && !algumPopupAberto && menuAberto) {
        fecharMenu()
    }

    BackHandler(enabled = ativa && !algumPopupAberto && !menuAberto && pilulaFocada) {
        sairPilulaAjustes()
    }

    BackHandler(enabled = ativa && !algumPopupAberto && !menuAberto && !pilulaFocada && secaoAberta != null) {
        if (personalizandoLegenda) personalizandoLegenda = false else voltarParaLista()
    }

    // R23-7: Voltar na lista principal de Ajustes abre a pílula/menu; Voltar no menu devolve foco.
    BackHandler(enabled = ativa && !algumPopupAberto && !menuAberto && !pilulaFocada && secaoAberta == null) {
        abrirMenuAjustes()
    }

    fun resumoSecao(secao: SecaoAjustes): String = when (secao) {
        SecaoAjustes.PerfilEConta -> perfilAtual.nome
        SecaoAjustes.Reproducao -> "$qualidadePadrao · ${puloAvancarSeg}s"
        SecaoAjustes.AudioELegendas -> {
            val legCurta = when (idiomaLegenda) {
                "Português (Brasil)" -> "PT-BR"
                "Desativadas" -> "Off"
                else -> idiomaLegenda
            }
            "$idiomaAudio · $legCurta"
        }
        SecaoAjustes.Avaliacoes -> fonteAvaliacao
        SecaoAjustes.Aparencia -> if (reduzirMovimento) "Movimento reduzido" else "Padrão"
        SecaoAjustes.Sobre -> "v${BuildConfig.VERSION_NAME}"
    }

    Chassi(
        abaAtiva = abaAtiva,
        aoEscolherAba = { nova ->
            menuAberto = false
            pilulaFocada = false
            popupSairAberto = false
            if (nova == abaAtiva) {
                secaoAberta = null
                indiceSecaoFocada = 0
                focoAntesPilula = null
                ultimoFocoConteudo = focosLista.first()
                focosLista.first().tentarFocar()
            }
            aoEscolherAba(nova)
        },
        menuAberto = menuAberto,
        aoFecharMenu = fecharMenu,
        focoAbaAtiva = focosMenu.getValue(abaAtiva),
        focoPilula = focoPilula,
        aoFocarPilula = {
            if (!pilulaFocada) {
                focoAntesPilula = if (secaoAberta == null) {
                    focosLista[indiceSecaoFocada.coerceIn(0, focosLista.lastIndex)]
                } else {
                    ultimoFocoConteudo
                }
            }
            pilulaFocada = true
        },
        aoAbrirMenu = abrirMenuAjustes,
        aoSairPilula = sairPilulaAjustes,
        pilulaVisivel = { ativa },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties { canFocus = !algumPopupAberto },
        ) {
            val duracaoSlide = if (reduzirMovimento) 0 else 220
            AnimatedContent(
                targetState = secaoAberta,
                transitionSpec = {
                    val entrando = targetState != null && initialState == null
                    if (entrando) {
                        (slideInHorizontally(tween(duracaoSlide, easing = CurvaMovimento)) { it / 6 } +
                            fadeIn(tween(duracaoSlide, easing = CurvaMovimento))) togetherWith
                            (slideOutHorizontally(tween(duracaoSlide, easing = CurvaMovimento)) { -it / 8 } +
                                fadeOut(tween(duracaoSlide, easing = CurvaMovimento)))
                    } else {
                        (slideInHorizontally(tween(duracaoSlide, easing = CurvaMovimento)) { -it / 8 } +
                            fadeIn(tween(duracaoSlide, easing = CurvaMovimento))) togetherWith
                            (slideOutHorizontally(tween(duracaoSlide, easing = CurvaMovimento)) { it / 6 } +
                                fadeOut(tween(duracaoSlide, easing = CurvaMovimento)))
                    }
                },
                label = "transicaoSecaoAjustes",
            ) { secao ->
                if (secao == null) {
                    ListaSecoesAjustes(
                        secaoFocada = SecaoAjustes.entries[indiceSecaoFocada.coerceIn(0, SecaoAjustes.entries.lastIndex)],
                        focosLista = focosLista,
                        resumoSecao = ::resumoSecao,
                        aoFocarSecao = { idx ->
                            pilulaFocada = false
                            indiceSecaoFocada = idx
                            ultimoFocoConteudo = focosLista[idx]
                        },
                        aoSubirParaPilula = { focoPilula.tentarFocar() },
                        aoAbrirMenu = abrirMenuAjustes,
                        aoEntrarSecao = { escolhida ->
                            indiceSecaoFocada = escolhida.ordinal
                            ultimoFocoConteudo = null
                            personalizandoLegenda = false
                            voltouDeLegenda = false
                            secaoAberta = escolhida
                        },
                    )
                } else {
                    SubtelaAjustesContainer(
                        tituloSecao = if (personalizandoLegenda) "Personalizar legenda" else secao.titulo,
                        glifo = secao.glifo,
                        legendaPadrao = secao.descricao,
                        larguraLista = if (secao == SecaoAjustes.Sobre || secao == SecaoAjustes.Avaliacoes) 440.dp else LarguraListaAjustes,
                        modifier = Modifier.testTag("ajustes:subtela:${secao.name}"),
                        esquerda = if (personalizandoLegenda) {
                            { PreviaLegenda(estiloLegenda, Modifier.fillMaxSize()) }
                        } else {
                            null
                        },
                    ) {
                        when (secao) {
                            SecaoAjustes.PerfilEConta -> SubtelaPerfilEConta(
                                perfilAtual = perfilAtual,
                                focoBotaoSair = focoBotaoSair,
                                aoFocarElemento = {
                                    pilulaFocada = false
                                    ultimoFocoConteudo = it
                                },
                                aoSubirParaPilula = { focoPilula.tentarFocar() },
                                aoVoltar = voltarParaLista,
                                aoTrocarPerfil = aoAbrirPerfil,
                                aoPedirSair = { popupSairAberto = true },
                            )

                            SecaoAjustes.Reproducao -> SubtelaReproducao(
                                qualidadePadrao = qualidadePadrao,
                                puloAvancarSeg = puloAvancarSeg,
                                puloRetrocederSeg = puloRetrocederSeg,
                                reproduzirProximoAuto = reproduzirProximoAuto,
                                pularAberturaAuto = pularAberturaAuto,
                                aoFocarElemento = {
                                    pilulaFocada = false
                                    ultimoFocoConteudo = it
                                },
                                aoSubirParaPilula = { focoPilula.tentarFocar() },
                                aoVoltar = voltarParaLista,
                                aoMudarQualidade = { nova ->
                                    qualidadePadrao = nova
                                    PreferenciasApp.salvarQualidadePadrao(contexto, nova)
                                    mostrarAviso("Qualidade padrão: $nova")
                                },
                                aoMudarAvancar = { seg ->
                                    puloAvancarSeg = seg
                                    PreferenciasApp.salvarAvancarSeg(contexto, seg)
                                    mostrarAviso("Avançar: $seg s")
                                },
                                aoMudarRetroceder = { seg ->
                                    puloRetrocederSeg = seg
                                    PreferenciasApp.salvarRetrocederSeg(contexto, seg)
                                    mostrarAviso("Retroceder: $seg s")
                                },
                                aoMudarProximoAuto = { ativo ->
                                    reproduzirProximoAuto = ativo
                                    PreferenciasApp.salvarReproduzirProximoAuto(contexto, ativo)
                                },
                                aoMudarPularAbertura = { ativo ->
                                    pularAberturaAuto = ativo
                                    PreferenciasApp.salvarPularAberturaAuto(contexto, ativo)
                                },
                            )

                            SecaoAjustes.AudioELegendas -> if (personalizandoLegenda) {
                                SubtelaPersonalizarLegenda(
                                    estiloLegenda = estiloLegenda,
                                    aoFocarElemento = {
                                        pilulaFocada = false
                                        ultimoFocoConteudo = it
                                    },
                                    aoSubirParaPilula = { focoPilula.tentarFocar() },
                                    aoVoltar = { personalizandoLegenda = false },
                                    aoMudarEstilo = { novo ->
                                        estiloLegenda = novo
                                        PreferenciasApp.salvarEstiloLegenda(contexto, perfilAtual.id, novo)
                                    },
                                )
                            } else {
                                SubtelaAudioELegendas(
                                    idiomaAudio = idiomaAudio,
                                    idiomaLegenda = idiomaLegenda,
                                    estiloLegenda = estiloLegenda,
                                    focarPersonalizar = voltouDeLegenda,
                                    aoFocarElemento = {
                                        pilulaFocada = false
                                        ultimoFocoConteudo = it
                                    },
                                    aoSubirParaPilula = { focoPilula.tentarFocar() },
                                    aoVoltar = voltarParaLista,
                                    aoMudarAudio = { novo ->
                                        idiomaAudio = novo
                                        PreferenciasApp.salvarIdiomaAudio(contexto, novo)
                                        mostrarAviso("Áudio preferido: $novo")
                                    },
                                    aoMudarLegenda = { nova ->
                                        idiomaLegenda = nova
                                        PreferenciasApp.salvarIdiomaLegenda(contexto, nova)
                                        mostrarAviso("Legendas: $nova")
                                    },
                                    aoPersonalizar = {
                                        voltouDeLegenda = true
                                        personalizandoLegenda = true
                                    },
                                    aoMostrarAviso = ::mostrarAviso,
                                )
                            }

                            SecaoAjustes.Avaliacoes -> SubtelaAvaliacoes(
                                fontePadrao = fonteAvaliacao,
                                armazenamentoChaves = armazenamentoChaves,
                                aoFocarElemento = {
                                    pilulaFocada = false
                                    ultimoFocoConteudo = it
                                },
                                aoSubirParaPilula = { focoPilula.tentarFocar() },
                                aoVoltar = voltarParaLista,
                                aoEscolherFonte = { fonte ->
                                    fonteAvaliacao = fonte
                                    PreferenciasAvaliacao.salvarFontePadrao(contexto, fonte)
                                    mostrarAviso("Fonte padrão: $fonte")
                                },
                                aoMostrarAviso = ::mostrarAviso,
                            )

                            SecaoAjustes.Aparencia -> SubtelaAparencia(
                                reduzirMovimento = reduzirMovimento,
                                aoFocarElemento = {
                                    pilulaFocada = false
                                    ultimoFocoConteudo = it
                                },
                                aoSubirParaPilula = { focoPilula.tentarFocar() },
                                aoVoltar = voltarParaLista,
                                aoAlternarReduzirMovimento = { ativo ->
                                    aoMudarReduzirMovimento(ativo)
                                    mostrarAviso(if (ativo) "Movimento reduzido ativado" else "Movimento padrão ativado")
                                },
                            )

                            SecaoAjustes.Sobre -> SubtelaSobre(
                                focoGithub = focoBotaoGithubSobre,
                                aoFocarElemento = {
                                    pilulaFocada = false
                                    ultimoFocoConteudo = it
                                },
                                aoSubirParaPilula = { focoPilula.tentarFocar() },
                                aoVoltar = voltarParaLista,
                                aoAbrirGithub = { popupGithubAberto = true },
                            )
                        }
                    }
                }
            }

            AvisoToastTV(
                mensagem = avisoToast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp),
            )
        }

        if (popupSairAberto) {
            PopupOpcoesVidro(
                titulo = "Sair da conta?",
                subtitulo = "Você precisará entrar novamente na sua conta Crunchyroll nesta TV.",
                opcoes = listOf(
                    OpcaoPopupVidro("cancelar", "Cancelar") {
                        popupSairAberto = false
                        focoBotaoSair.tentarFocar()
                    },
                    OpcaoPopupVidro("confirmar", "Sair da conta") {
                        popupSairAberto = false
                        aoSairDaConta()
                    },
                ),
                focoInicial = focoPopupSair,
                aoFechar = {
                    popupSairAberto = false
                    focoBotaoSair.tentarFocar()
                },
                tagPopup = "ajustes:popup:sair",
            )
        }

        if (popupGithubAberto) {
            PopupGitHubMantenedor(
                focoInicial = focoPopupGithub,
                aoFechar = {
                    popupGithubAberto = false
                    focoBotaoGithubSobre.tentarFocar()
                },
            )
        }
    }
}

/** Texto da coluna da esquerda: o da linha em foco; sem ele, o da seção (a "legenda" do glifo, como na Apple TV). */
private class LegendaAjustes {
    var texto by mutableStateOf<String?>(null)
}

private val LocalLegendaAjustes = compositionLocalOf<LegendaAjustes?> { null }

private val LarguraListaAjustes = 400.dp

/**
 * Página de Ajustes como na Apple TV: à esquerda um glifo grande da seção com a legenda da linha em foco;
 * à direita uma coluna de linhas em pílula, com cabeçalho em caixa alta. [esquerda] troca o glifo (prévia da legenda).
 */
@Composable
private fun PaginaAjustes(
    glifo: Int,
    legendaPadrao: String,
    cabecalho: String?,
    modifier: Modifier = Modifier,
    larguraLista: Dp = LarguraListaAjustes,
    esquerda: (@Composable () -> Unit)? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val legenda = remember { LegendaAjustes() }
    CompositionLocalProvider(LocalLegendaAjustes provides legenda) {
        Row(
            modifier
                .fillMaxSize()
                .padding(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal + 40.dp,
                    top = 84.dp,
                    bottom = 24.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                if (esquerda != null) {
                    esquerda()
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        Image(
                            painter = painterResource(glifo),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.42f)),
                            modifier = Modifier.size(168.dp).testTag("ajustes:glifo"),
                        )
                        Box(Modifier.width(300.dp).height(62.dp), contentAlignment = Alignment.TopCenter) {
                            Texto(
                                texto = legenda.texto ?: legendaPadrao,
                                estilo = Textos.metaDestaque.copy(
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    textAlign = TextAlign.Center,
                                ),
                                cor = Cores.texto72,
                                modifier = Modifier.testTag("ajustes:glifo:legenda"),
                            )
                        }
                    }
                }
            }
            Column(
                Modifier
                    .width(larguraLista + FolgaFocoAjustes * 2)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Folga dentro da rolagem: a escala do foco (1,03) passa da borda da linha e seria cortada.
                Spacer(Modifier.height(FolgaFocoAjustes))
                Column(
                    Modifier.padding(horizontal = FolgaFocoAjustes),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (cabecalho != null) CabecalhoAjustes(cabecalho)
                    conteudo()
                }
                Spacer(Modifier.height(FolgaFocoAjustes))
            }
        }
    }
}

@Composable
private fun CabecalhoAjustes(texto: String) {
    Texto(
        texto = texto.uppercase(),
        estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
        cor = Cores.texto60,
        modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp),
    )
}

/** Linha em pílula: vidro claro em repouso; em foco fundo claro, texto escuro e escala 1,03. */
@Composable
private fun Modifier.pilulaAjustes(focado: Boolean): Modifier {
    val reduzirMovimento = LocalReduzirMovimento.current
    val escala by animateFloatAsState(
        targetValue = if (focado && !reduzirMovimento) 1.03f else 1f,
        animationSpec = tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento),
        label = "escalaLinhaAjustes",
    )
    return this
        .fillMaxWidth()
        .graphicsLayer {
            scaleX = escala
            scaleY = escala
        }
}

// Linha simples tem 42 dp: 21 dp deixa as pontas totalmente redondas; linhas altas (2 linhas) ficam com canto normal.
private val FolgaFocoAjustes = 12.dp

private val FormaPilulaAjustes = RoundedCornerShape(21.dp)

@Composable
private fun ListaSecoesAjustes(
    secaoFocada: SecaoAjustes,
    focosLista: List<FocusRequester>,
    resumoSecao: (SecaoAjustes) -> String,
    aoFocarSecao: (Int) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoAbrirMenu: () -> Unit,
    aoEntrarSecao: (SecaoAjustes) -> Unit,
) {
    PaginaAjustes(
        glifo = secaoFocada.glifo,
        legendaPadrao = secaoFocada.descricao,
        cabecalho = null,
        modifier = Modifier.testTag("ajustes:lista"),
    ) {
        SecaoAjustes.entries.forEachIndexed { idx, secao ->
            // A Apple TV separa a primeira linha (Perfis) do bloco GERAL.
            if (idx == 1) CabecalhoAjustes("Geral")
            LinhaSecaoAjustes(
                titulo = secao.titulo,
                valorAtual = resumoSecao(secao),
                foco = focosLista[idx],
                tag = "ajustes:secao:${secao.name}",
                aoFocar = { aoFocarSecao(idx) },
                aoSubir = {
                    if (idx == 0) aoSubirParaPilula() else focosLista[idx - 1].tentarFocar()
                },
                aoDescer = {
                    if (idx < focosLista.lastIndex) focosLista[idx + 1].tentarFocar()
                },
                aoEsquerda = aoAbrirMenu,
                aoEntrar = { aoEntrarSecao(secao) },
            )
        }
        Spacer(Modifier.height(10.dp))
        Texto(
            texto = "KrunchyTV v${BuildConfig.VERSION_NAME}",
            estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
            cor = Cores.texto40,
            modifier = Modifier.padding(start = 14.dp),
        )
    }
}

@Composable
private fun LinhaSecaoAjustes(
    titulo: String,
    valorAtual: String,
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoEntrar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    Row(
        Modifier
            .pilulaAjustes(focado)
            .heightIn(min = 42.dp)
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
                        Key.DirectionRight -> { aoEntrar(); true }
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoEntrar)
            .clip(FormaPilulaAjustes)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.10f))
            .focusable()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(
            texto = titulo,
            estilo = Textos.botao.copy(
                fontSize = 16.sp,
                fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
            ),
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Texto(
                texto = valorAtual,
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.70f) else Cores.texto60,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("$tag:valor"),
            )
            IconeSetaDireita(
                cor = if (focado) Cores.focoTexto else Cores.texto60,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun SubtelaAjustesContainer(
    tituloSecao: String,
    glifo: Int,
    legendaPadrao: String,
    modifier: Modifier = Modifier,
    larguraLista: Dp = LarguraListaAjustes,
    esquerda: (@Composable () -> Unit)? = null,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    PaginaAjustes(
        glifo = glifo,
        legendaPadrao = legendaPadrao,
        cabecalho = tituloSecao,
        modifier = modifier,
        larguraLista = larguraLista,
        esquerda = esquerda,
        conteudo = conteudo,
    )
}

@Composable
private fun LinhaOpcaoAjustes(
    titulo: String,
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoConfirmar: () -> Unit,
    subtitulo: String? = null,
    aoDireita: (() -> Unit)? = null,
    /** Seta muda o valor (-1/+1); false = não há mais para esse lado. */
    aoPasso: ((Int) -> Boolean)? = null,
    /** Falso com a lista de idiomas aberta: as linhas ficam sem foco por baixo dela. */
    habilitada: Boolean = true,
    conteudoDireita: @Composable (focado: Boolean) -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val legenda = LocalLegendaAjustes.current
    Row(
        Modifier
            .pilulaAjustes(focado)
            .heightIn(min = 42.dp)
            .testTag(tag)
            .focusProperties { canFocus = habilitada }
            .focusRequester(foco)
            .onFocusChanged {
                focado = it.isFocused
                // O aviso da linha vai para a coluna da esquerda, sob o glifo.
                if (it.isFocused) {
                    legenda?.texto = subtitulo
                    aoFocar()
                }
            }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        // No primeiro valor, Esquerda continua saindo da subtela.
                        Key.DirectionLeft -> { if (aoPasso?.invoke(-1) != true) aoEsquerda(); true }
                        Key.DirectionRight -> {
                            aoPasso?.invoke(1) ?: aoDireita?.invoke()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .aoConfirmar(aoConfirmar)
            .clip(FormaPilulaAjustes)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.10f))
            .focusable()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(
            texto = titulo,
            estilo = Textos.botao.copy(
                fontSize = 16.sp,
                fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium,
            ),
            cor = if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        conteudoDireita(focado)
    }
}

private fun <T> passo(lista: List<T>, atual: T, aoMudar: (T) -> Unit): (Int) -> Boolean = { delta ->
    val alvo = lista.indexOf(atual) + delta
    if (alvo in lista.indices) {
        aoMudar(lista[alvo])
        true
    } else {
        false
    }
}

// 1. Perfil e conta
@Composable
private fun SubtelaPerfilEConta(
    perfilAtual: PerfilUsuario,
    focoBotaoSair: FocusRequester,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoTrocarPerfil: () -> Unit,
    aoPedirSair: () -> Unit,
) {
    val focoPerfil = remember { FocusRequester() }
    val focoConta = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focoPerfil.tentarFocar() }
    }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val formaCabecalho = RoundedCornerShape(16.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(formaCabecalho)
                .background(Color(0xFF1E1F25))
                .border(1.dp, Cores.bordaVidro, formaCabecalho)
                .testTag("ajustes:perfil:cabecalho"),
        ) {
            FundoPerfil(
                urlFundo = perfilAtual.fundo,
                modifier = Modifier.fillMaxSize(),
                tag = "ajustes:perfil:cabecalho:fundo",
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.horizontalGradient(0f to Color(0xFF101116).copy(alpha = 0.94f), 0.55f to Color(0xFF101116).copy(alpha = 0.92f), 0.9f to Color.Transparent),
                ),
            )
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AvatarPerfil(perfil = perfilAtual, tamanho = 56.dp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Texto(
                        texto = perfilAtual.nome,
                        estilo = Textos.tituloFileira.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        cor = Cores.texto,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Texto(
                        texto = "Perfil ativo",
                        estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                        cor = Cores.texto72,
                        maxLinhas = 1,
                    )
                }
            }
        }

        LinhaOpcaoAjustes(
            titulo = "Perfil atual",
            subtitulo = "Abrir tela de escolha de perfil",
            foco = focoPerfil,
            tag = "ajustes:perfil:atual",
            aoFocar = { aoFocarElemento(focoPerfil) },
            aoSubir = aoSubirParaPilula,
            aoDescer = { focoConta.tentarFocar() },
            aoEsquerda = aoVoltar,
            aoDireita = aoTrocarPerfil,
            aoConfirmar = aoTrocarPerfil,
        ) { focado ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AvatarPerfil(perfil = perfilAtual, tamanho = 28.dp)
                Texto(
                    texto = perfilAtual.nome,
                    estilo = Textos.botao.copy(fontSize = 14.sp),
                    cor = if (focado) Cores.focoTexto else Cores.texto72,
                )
                IconeSetaDireita(if (focado) Cores.focoTexto else Cores.texto60, Modifier.size(14.dp))
            }
        }

        LinhaOpcaoAjustes(
            titulo = "Conta",
            subtitulo = "Sessão conectada nesta TV",
            foco = focoConta,
            tag = "ajustes:perfil:conta",
            aoFocar = { aoFocarElemento(focoConta) },
            aoSubir = { focoPerfil.tentarFocar() },
            aoDescer = { focoBotaoSair.tentarFocar() },
            aoEsquerda = aoVoltar,
            aoConfirmar = {},
        ) { focado ->
            Texto(
                texto = "e•••@krunchytv.dev",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.78f) else Cores.texto60,
            )
        }

        Spacer(Modifier.height(6.dp))

        LinhaOpcaoAjustes(
            titulo = "Sair da conta",
            subtitulo = "Encerra a sessão ativa neste dispositivo",
            foco = focoBotaoSair,
            tag = "ajustes:perfil:sair",
            aoFocar = { aoFocarElemento(focoBotaoSair) },
            aoSubir = { focoConta.tentarFocar() },
            aoDescer = {},
            aoEsquerda = aoVoltar,
            aoConfirmar = aoPedirSair,
        ) { focado ->
            Texto(
                texto = "Desconectar",
                estilo = Textos.botao.copy(fontSize = 14.sp),
                cor = if (focado) Color(0xFFB42318) else Color(0xFFFF6B6B),
            )
        }
    }
}

// 2. Reprodução
@Composable
private fun SubtelaReproducao(
    qualidadePadrao: String,
    puloAvancarSeg: Int,
    puloRetrocederSeg: Int,
    reproduzirProximoAuto: Boolean,
    pularAberturaAuto: Boolean,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoMudarQualidade: (String) -> Unit,
    aoMudarAvancar: (Int) -> Unit,
    aoMudarRetroceder: (Int) -> Unit,
    aoMudarProximoAuto: (Boolean) -> Unit,
    aoMudarPularAbertura: (Boolean) -> Unit,
) {
    val focos = remember { List(5) { FocusRequester() } }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focos[0].tentarFocar() }
    }

    fun proximoDaLista(atual: String, lista: List<String>): String {
        val idx = lista.indexOf(atual)
        return lista[(idx + 1) % lista.size]
    }

    fun alternarPulo(atual: Int): Int = if (atual == 10) 30 else 10

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LinhaOpcaoAjustes(
            titulo = "Qualidade padrão",
            foco = focos[0],
            tag = "ajustes:reproducao:qualidade",
            aoFocar = { aoFocarElemento(focos[0]) },
            aoSubir = aoSubirParaPilula,
            aoDescer = { focos[1].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoPasso = passo(PreferenciasApp.qualidadesDisponiveis, qualidadePadrao, aoMudarQualidade),
            aoConfirmar = {
                aoMudarQualidade(proximoDaLista(qualidadePadrao, PreferenciasApp.qualidadesDisponiveis))
            },
        ) { focado ->
            ValorComSetas(qualidadePadrao, focado, "ajustes:reproducao:qualidade:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Avançar",
            subtitulo = "Compartilhado com o player",
            foco = focos[1],
            tag = "ajustes:reproducao:avancar",
            aoFocar = { aoFocarElemento(focos[1]) },
            aoSubir = { focos[0].tentarFocar() },
            aoDescer = { focos[2].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoPasso = passo(if (puloAvancarSeg == 15) listOf(10, 15, 30) else listOf(10, 30), puloAvancarSeg, aoMudarAvancar),
            aoConfirmar = { aoMudarAvancar(alternarPulo(puloAvancarSeg)) },
        ) { focado ->
            ValorComSetas("$puloAvancarSeg s", focado, "ajustes:reproducao:avancar:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Retroceder",
            subtitulo = "Compartilhado com o player",
            foco = focos[2],
            tag = "ajustes:reproducao:retroceder",
            aoFocar = { aoFocarElemento(focos[2]) },
            aoSubir = { focos[1].tentarFocar() },
            aoDescer = { focos[3].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoPasso = passo(if (puloRetrocederSeg == 15) listOf(10, 15, 30) else listOf(10, 30), puloRetrocederSeg, aoMudarRetroceder),
            aoConfirmar = { aoMudarRetroceder(alternarPulo(puloRetrocederSeg)) },
        ) { focado ->
            ValorComSetas("$puloRetrocederSeg s", focado, "ajustes:reproducao:retroceder:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Reproduzir próximo episódio automaticamente",
            foco = focos[3],
            tag = "ajustes:reproducao:proximoAuto",
            aoFocar = { aoFocarElemento(focos[3]) },
            aoSubir = { focos[2].tentarFocar() },
            aoDescer = { focos[4].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoPasso = passo(listOf(false, true), reproduzirProximoAuto, aoMudarProximoAuto),
            aoConfirmar = { aoMudarProximoAuto(!reproduzirProximoAuto) },
        ) { focado ->
            ValorComSetas(if (reproduzirProximoAuto) "Ativado" else "Desativado", focado, "ajustes:reproducao:proximoAuto:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Pular abertura e créditos automaticamente",
            foco = focos[4],
            tag = "ajustes:reproducao:pularAbertura",
            aoFocar = { aoFocarElemento(focos[4]) },
            aoSubir = { focos[3].tentarFocar() },
            aoDescer = {},
            aoEsquerda = aoVoltar,
            aoPasso = passo(listOf(false, true), pularAberturaAuto, aoMudarPularAbertura),
            aoConfirmar = { aoMudarPularAbertura(!pularAberturaAuto) },
        ) { focado ->
            ValorComSetas(if (pularAberturaAuto) "Ativado" else "Desativado", focado, "ajustes:reproducao:pularAbertura:valor")
        }
    }
}

// 3. Áudio e legendas
@Composable
private fun SubtelaAudioELegendas(
    idiomaAudio: String,
    idiomaLegenda: String,
    estiloLegenda: EstiloLegendaConfig,
    focarPersonalizar: Boolean,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoMudarAudio: (String) -> Unit,
    aoMudarLegenda: (String) -> Unit,
    aoPersonalizar: () -> Unit,
    aoMostrarAviso: (String) -> Unit,
) {
    val contexto = LocalContext.current
    val focos = remember { List(4) { FocusRequester() } }
    // Ajustes 10 (7): idioma padrão numa lista que abre com OK (0 = áudio, 1 = legenda); null = fechada.
    var listaAberta by remember { mutableStateOf<Int?>(null) }
    var ultimaLista by remember { mutableIntStateOf(0) }
    val escopo = rememberCoroutineScope()
    val duracaoFade = if (LocalReduzirMovimento.current) 0 else 180
    val alfaLinhas by animateFloatAsState(
        targetValue = if (listaAberta == null) 1f else 0f,
        animationSpec = tween(duracaoFade, easing = CurvaMovimento),
        label = "alfaLinhasIdioma",
    )

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focos[if (focarPersonalizar) 2 else 0].tentarFocar() }
    }

    fun abrirLista(indice: Int) {
        ultimaLista = indice
        listaAberta = indice
    }

    fun fecharLista() {
        val linha = listaAberta ?: return
        listaAberta = null
        escopo.launch { tentarFocarRepetindo(tentativas = 12, intervaloMs = 16L) { focos[linha].tentarFocar() } }
    }

    BackHandler(enabled = listaAberta != null) { fecharLista() }

    Box(Modifier.fillMaxWidth()) {
    Column(
        Modifier.fillMaxWidth().graphicsLayer { alpha = alfaLinhas },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LinhaOpcaoAjustes(
            titulo = "Idioma de áudio preferido",
            foco = focos[0],
            tag = "ajustes:audio:idioma",
            aoFocar = { aoFocarElemento(focos[0]) },
            aoSubir = aoSubirParaPilula,
            aoDescer = { focos[1].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoConfirmar = { abrirLista(0) },
            habilitada = listaAberta == null,
        ) { focado ->
            ValorComChevron(idiomaAudio, focado, "ajustes:audio:idioma:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Idioma de legenda preferido",
            foco = focos[1],
            tag = "ajustes:legenda:idioma",
            aoFocar = { aoFocarElemento(focos[1]) },
            aoSubir = { focos[0].tentarFocar() },
            aoDescer = { focos[2].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoConfirmar = { abrirLista(1) },
            habilitada = listaAberta == null,
        ) { focado ->
            ValorComChevron(idiomaLegenda, focado, "ajustes:legenda:idioma:valor")
        }

        LinhaOpcaoAjustes(
            titulo = "Personalizar legenda",
            subtitulo = "Estilo, tamanho, cores e posição, com prévia",
            foco = focos[2],
            tag = "ajustes:legenda:personalizar",
            aoFocar = { aoFocarElemento(focos[2]) },
            aoSubir = { focos[1].tentarFocar() },
            aoDescer = { focos[3].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoDireita = aoPersonalizar,
            aoConfirmar = aoPersonalizar,
            habilitada = listaAberta == null,
        ) { focado ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Texto(
                    texto = estiloLegenda.estilo.rotulo,
                    estilo = Textos.botao.copy(fontSize = 14.sp),
                    cor = if (focado) Cores.focoTexto else Cores.texto72,
                )
                IconeSetaDireita(if (focado) Cores.focoTexto else Cores.texto60, Modifier.size(14.dp))
            }
        }

        LinhaOpcaoAjustes(
            titulo = "Editor de legendas da TV",
            subtitulo = "Vale quando o estilo é \"${EstiloLegenda.Tv.rotulo}\"",
            foco = focos[3],
            tag = "ajustes:legenda:editorTv",
            aoFocar = { aoFocarElemento(focos[3]) },
            aoSubir = { focos[2].tentarFocar() },
            aoDescer = {},
            aoEsquerda = aoVoltar,
            aoConfirmar = {
                if (!abrirEditorDeLegendasDaTv(contexto)) {
                    aoMostrarAviso("Esta TV não tem editor de legendas. Use Personalizar legenda.")
                }
            },
            habilitada = listaAberta == null,
        ) { focado ->
            IconeSetaDireita(if (focado) Cores.focoTexto else Cores.texto72, Modifier.size(14.dp))
        }
    }

    AnimatedVisibility(
        visible = listaAberta != null,
        enter = fadeIn(tween(duracaoFade, easing = CurvaMovimento)),
        exit = fadeOut(tween(duracaoFade, easing = CurvaMovimento)),
    ) {
        if (ultimaLista == 0) {
            ListaIdiomasAjustes(
                titulo = "Idioma de áudio preferido",
                opcoes = PreferenciasApp.idiomasAudioDisponiveis,
                selecionada = idiomaAudio,
                aoEscolher = aoMudarAudio,
                aoFechar = ::fecharLista,
            )
        } else {
            ListaIdiomasAjustes(
                titulo = "Idioma de legenda preferido",
                opcoes = PreferenciasApp.idiomasLegendaDisponiveis,
                selecionada = idiomaLegenda,
                aoEscolher = aoMudarLegenda,
                aoFechar = ::fecharLista,
            )
        }
    }
    }
}

/**
 * Lista do idioma padrão (mesmo item do menu do player): check no atual, foco nele ao abrir,
 * Esquerda e Direita não fazem nada (nunca saem da tela), OK escolhe e Voltar fecha.
 */
@Composable
private fun ListaIdiomasAjustes(
    titulo: String,
    opcoes: List<String>,
    selecionada: String,
    aoEscolher: (String) -> Unit,
    aoFechar: () -> Unit,
) {
    val focos = remember(opcoes) { opcoes.map { FocusRequester() } }
    val inicial = opcoes.indexOf(selecionada).coerceAtLeast(0)
    LaunchedEffect(opcoes) {
        tentarFocarRepetindo(tentativas = 12, intervaloMs = 16L) { focos[inicial].tentarFocar() }
    }
    Column(
        Modifier.fillMaxWidth().testTag("ajustes:idioma:lista"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Texto(titulo, Textos.botao.copy(fontSize = 12.sp), Cores.texto72)
        opcoes.forEachIndexed { i, opcao ->
            ItemOpcaoPlayer(
                rotulo = opcao,
                marcada = opcao == selecionada,
                foco = focos[i],
                tag = "ajustes:idioma:opcao:$i",
                aoSubir = { if (i > 0) focos[i - 1].tentarFocar() },
                aoDescer = { if (i < focos.lastIndex) focos[i + 1].tentarFocar() },
                aoFechar = aoFechar,
                aoClicar = { aoEscolher(opcao) },
            )
        }
    }
}

@Composable
private fun ValorComChevron(valor: String, focado: Boolean, tag: String) {
    val cor = if (focado) Cores.focoTexto else Cores.texto72
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Texto(valor, Textos.botao.copy(fontSize = 14.sp), cor, modifier = Modifier.testTag(tag))
        IconeSetaDireita(cor, Modifier.size(14.dp))
    }
}

/** false = a TV não tem a tela de legendas do sistema (ou recusou abrir). */
internal fun abrirEditorDeLegendasDaTv(contexto: Context): Boolean = runCatching {
    val intent = Intent(Settings.ACTION_CAPTIONING_SETTINGS)
    if (intent.resolveActivity(contexto.packageManager) == null) return false
    contexto.startActivity(intent)
    true
}.getOrDefault(false)

@Composable
private fun ValorComSetas(valor: String, focado: Boolean, tag: String) {
    val cor = if (focado) Cores.focoTexto else Cores.texto72
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (focado) IconeSetaDireita(cor, Modifier.size(12.dp).rotate(180f))
        Texto(valor, Textos.botao.copy(fontSize = 14.sp), cor, modifier = Modifier.testTag(tag))
        if (focado) IconeSetaDireita(cor, Modifier.size(12.dp))
    }
}

/** Submenu: prévia na metade esquerda, ajustes na direita. */
@Composable
private fun SubtelaPersonalizarLegenda(
    estiloLegenda: EstiloLegendaConfig,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoMudarEstilo: (EstiloLegendaConfig) -> Unit,
) {
    val focos = remember { List(6) { FocusRequester() } }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focos[0].tentarFocar() }
    }

    /** Uma linha de atributo; mexer em qualquer um (menos o estilo) liga o Personalizado. */
    @Composable
    fun <T> atributo(
        indice: Int,
        titulo: String,
        tag: String,
        opcoes: List<T>,
        atual: T,
        rotulo: (T) -> String,
        aplicar: (T) -> EstiloLegendaConfig,
    ) {
        LinhaOpcaoAjustes(
            titulo = titulo,
            foco = focos[indice],
            tag = tag,
            aoFocar = { aoFocarElemento(focos[indice]) },
            aoSubir = { if (indice == 0) aoSubirParaPilula() else focos[indice - 1].tentarFocar() },
            aoDescer = { if (indice < focos.lastIndex) focos[indice + 1].tentarFocar() },
            aoEsquerda = aoVoltar,
            aoPasso = passo(opcoes, atual) { aoMudarEstilo(aplicar(it)) },
            aoConfirmar = { aoMudarEstilo(aplicar(opcoes[(opcoes.indexOf(atual) + 1) % opcoes.size])) },
        ) { focado ->
            ValorComSetas(rotulo(atual), focado, "$tag:valor")
        }
    }

    val pessoal = estiloLegenda.copy(estilo = EstiloLegenda.Personalizado)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            atributo(0, "Estilo", "ajustes:legenda:estilo", EstiloLegenda.entries, estiloLegenda.estilo, { it.rotulo }) {
                estiloLegenda.copy(estilo = it)
            }
            atributo(1, "Tamanho", "ajustes:legenda:tamanho", TamanhoLegenda.entries, estiloLegenda.tamanho, { it.rotulo }) {
                pessoal.copy(tamanho = it)
            }
            atributo(2, "Cor do texto", "ajustes:legenda:cor", CorTextoLegenda.entries, estiloLegenda.corTexto, { it.rotulo }) {
                pessoal.copy(corTexto = it)
            }
            atributo(3, "Fundo", "ajustes:legenda:fundo", FundoLegenda.entries, estiloLegenda.fundo, { it.rotulo }) {
                pessoal.copy(fundo = it)
            }
            atributo(4, "Contorno", "ajustes:legenda:contorno", ContornoLegenda.entries, estiloLegenda.contorno, { it.rotulo }) {
                pessoal.copy(contorno = it)
            }
            atributo(5, "Posição vertical", "ajustes:legenda:posicao", PosicaoLegenda.entries, estiloLegenda.posicao, { it.rotulo }) {
                pessoal.copy(posicao = it)
            }
    }
}

@Composable
private fun PreviaLegenda(config: EstiloLegendaConfig, modifier: Modifier) {
    val forma = RoundedCornerShape(14.dp)
    val corPrevia = Color(config.corTexto.cor)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Texto(
            texto = "Prévia da legenda (${config.estilo.rotulo})",
            estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            cor = Cores.texto72,
        )
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("ajustes:legenda:previa")
                .clip(forma)
                .background(
                    Brush.linearGradient(
                        0f to Color(0xFF1F2436),
                        0.55f to Color(0xFF141722),
                        1f to Color(0xFF2B2230),
                    ),
                )
                .border(1.dp, Cores.bordaVidro, forma),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    // Mesma fração que o player usa a partir do rodapé.
                    .padding(start = 16.dp, end = 16.dp, bottom = maxHeight * config.posicao.fracaoBase)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(config.fundo.cor).copy(alpha = config.fundo.alfa))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Texto(
                    texto = "“Mesmo no caminho mais difícil, não vamos desistir agora.”",
                    estilo = Textos.corpo.copy(
                        fontSize = config.tamanho.tamanhoSp.sp,
                        lineHeight = (config.tamanho.tamanhoSp * 1.3f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        color = corPrevia,
                    ),
                    cor = corPrevia,
                    modifier = Modifier.testTag("ajustes:legenda:previa:texto"),
                )
            }
        }
    }
}

// 4. Avaliações (conteúdo preservado do R20/R21 com padrão AniList + chaves AniDB/Trakt)
@Composable
private fun SubtelaAvaliacoes(
    fontePadrao: String,
    armazenamentoChaves: ArmazenamentoChavesAvaliacao,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoEscolherFonte: (String) -> Unit,
    aoMostrarAviso: (String) -> Unit,
) {
    var rascunhoAnidb by remember { mutableStateOf("") }
    var rascunhoTrakt by remember { mutableStateOf("") }
    var versaoChaves by remember { mutableIntStateOf(0) }
    var ultimoIndiceFonte by remember { mutableIntStateOf(0) }

    val focosFontes = remember { PreferenciasAvaliacao.fontesDisponiveis.map { FocusRequester() } }
    val focoCampoAnidb = remember { FocusRequester() }
    val focoSalvarAnidb = remember { FocusRequester() }
    val focoRemoverAnidb = remember { FocusRequester() }
    val focoCampoTrakt = remember { FocusRequester() }
    val focoSalvarTrakt = remember { FocusRequester() }
    val focoRemoverTrakt = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focosFontes.first().tentarFocar() }
    }

    val anidbMascarada = remember(versaoChaves) { armazenamentoChaves.chaveMascarada("anidb") }
    val traktMascarada = remember(versaoChaves) { armazenamentoChaves.chaveMascarada("trakt") }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Texto(
                texto = "Fonte de avaliação",
                estilo = Textos.tituloFileira.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto,
            )
            Texto(
                texto = "Escolha a fonte exibida nos cartões de episódio. Todas as fontes aparecem nos detalhes do episódio.",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = Cores.texto72,
            )

            val forma = RoundedCornerShape(14.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(forma)
                    .background(Color(0xFF1A1B20))
                    .border(1.dp, Cores.bordaVidro, forma)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PreferenciasAvaliacao.fontesDisponiveis.forEachIndexed { idx, fonte ->
                    val selecionada = fonte == fontePadrao
                    var focado by remember { mutableStateOf(false) }
                    val corFundo = if (focado) Cores.focoFundo else Color.White.copy(alpha = if (selecionada) 0.10f else 0.03f)
                    val corTexto = if (focado) Cores.focoTexto else if (selecionada) Cores.texto else Cores.texto72
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .testTag("ajustes:fonte:$fonte")
                            .focusRequester(focosFontes[idx])
                            .onPreviewKeyEvent { evento ->
                                if (evento.type == KeyEventType.KeyDown) {
                                    when (evento.key) {
                                        Key.DirectionUp -> {
                                            if (idx == 0) aoSubirParaPilula() else focosFontes[idx - 1].tentarFocar()
                                            true
                                        }
                                        Key.DirectionDown -> {
                                            if (idx < focosFontes.lastIndex) focosFontes[idx + 1].tentarFocar()
                                            true
                                        }
                                        Key.DirectionLeft -> {
                                            aoVoltar()
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            focoCampoAnidb.tentarFocar()
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                            .aoConfirmar { aoEscolherFonte(fonte) }
                            .onFocusChanged {
                                focado = it.isFocused
                                if (it.isFocused) {
                                    ultimoIndiceFonte = idx
                                    aoFocarElemento(focosFontes[idx])
                                }
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(corFundo)
                            .focusable()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Texto(
                            texto = fonte,
                            estilo = Textos.botao.copy(
                                fontSize = 14.sp,
                                fontWeight = if (selecionada || focado) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            cor = corTexto,
                        )
                        if (selecionada) {
                            IconeConfirmado(
                                cor = if (focado) Cores.focoTexto else Cores.texto,
                                modifier = Modifier.size(14.dp).testTag("ajustes:fonte:$fonte:check"),
                            )
                        }
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Texto(
                texto = "Chaves de API (opcionais)",
                estilo = Textos.tituloFileira.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto,
            )
            Texto(
                texto = "Usadas apenas para buscar notas extras. As chaves ficam mascaradas e são salvas de forma cifrada.",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = Cores.texto72,
            )

            CartaoChaveApi(
                provedor = "AniDB",
                tagPrefixo = "ajustes:chave:anidb",
                valorRascunho = rascunhoAnidb,
                aoMudarRascunho = { rascunhoAnidb = it },
                mascaradaSalva = anidbMascarada,
                focoCampo = focoCampoAnidb,
                focoSalvar = focoSalvarAnidb,
                focoRemover = focoRemoverAnidb,
                aoEsquerda = { focosFontes[ultimoIndiceFonte.coerceIn(0, focosFontes.lastIndex)].tentarFocar() },
                aoSubir = aoSubirParaPilula,
                aoDescer = { focoCampoTrakt.tentarFocar() },
                aoFocarElemento = aoFocarElemento,
                aoSalvar = {
                    if (rascunhoAnidb.isNotBlank()) {
                        armazenamentoChaves.salvarChave("anidb", rascunhoAnidb)
                        rascunhoAnidb = ""
                        versaoChaves++
                        aoMostrarAviso("Chave do AniDB salva")
                    }
                },
                aoRemover = {
                    armazenamentoChaves.removerChave("anidb")
                    rascunhoAnidb = ""
                    versaoChaves++
                    aoMostrarAviso("Chave do AniDB removida")
                },
            )

            CartaoChaveApi(
                provedor = "Trakt",
                tagPrefixo = "ajustes:chave:trakt",
                valorRascunho = rascunhoTrakt,
                aoMudarRascunho = { rascunhoTrakt = it },
                mascaradaSalva = traktMascarada,
                focoCampo = focoCampoTrakt,
                focoSalvar = focoSalvarTrakt,
                focoRemover = focoRemoverTrakt,
                aoEsquerda = { focosFontes[ultimoIndiceFonte.coerceIn(0, focosFontes.lastIndex)].tentarFocar() },
                aoSubir = { focoCampoAnidb.tentarFocar() },
                aoDescer = {},
                aoFocarElemento = aoFocarElemento,
                aoSalvar = {
                    if (rascunhoTrakt.isNotBlank()) {
                        armazenamentoChaves.salvarChave("trakt", rascunhoTrakt)
                        rascunhoTrakt = ""
                        versaoChaves++
                        aoMostrarAviso("Chave do Trakt salva")
                    }
                },
                aoRemover = {
                    armazenamentoChaves.removerChave("trakt")
                    rascunhoTrakt = ""
                    versaoChaves++
                    aoMostrarAviso("Chave do Trakt removida")
                },
            )
        }
    }
}

// 5. Aparência
@Composable
private fun SubtelaAparencia(
    reduzirMovimento: Boolean,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoAlternarReduzirMovimento: (Boolean) -> Unit,
) {
    val focoReduzir = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focoReduzir.tentarFocar() }
    }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LinhaOpcaoAjustes(
            titulo = "Reduzir movimento",
            subtitulo = "Desliga escalas de foco e transições longas entre telas.",
            foco = focoReduzir,
            tag = "ajustes:aparencia:reduzirMovimento",
            aoFocar = { aoFocarElemento(focoReduzir) },
            aoSubir = aoSubirParaPilula,
            aoDescer = {},
            aoEsquerda = aoVoltar,
            aoPasso = passo(listOf(false, true), reduzirMovimento, aoAlternarReduzirMovimento),
            aoConfirmar = { aoAlternarReduzirMovimento(!reduzirMovimento) },
        ) { focado ->
            ValorComSetas(if (reduzirMovimento) "Ativado" else "Desativado", focado, "ajustes:aparencia:reduzirMovimento:valor")
        }
    }
}

// 6. Sobre
@Composable
private fun SubtelaSobre(
    focoGithub: FocusRequester,
    aoFocarElemento: (FocusRequester) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoVoltar: () -> Unit,
    aoAbrirGithub: () -> Unit,
) {
    val focoInfo = remember { FocusRequester() }
    val focoLicencas = remember { FocusRequester() }
    var infoFocado by remember { mutableStateOf(false) }
    var licencasFocado by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        tentarFocarRepetindo(6) { focoGithub.tentarFocar() }
    }

    val forma = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("ajustes:sobre:info")
                .focusRequester(focoInfo)
                .onFocusChanged {
                    infoFocado = it.isFocused
                    if (it.isFocused) aoFocarElemento(focoInfo)
                }
                .onPreviewKeyEvent { evento ->
                    if (infoFocado && evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> { aoSubirParaPilula(); true }
                            Key.DirectionDown -> { focoGithub.tentarFocar(); true }
                            Key.DirectionLeft -> { aoVoltar(); true }
                            else -> false
                        }
                    } else false
                }
                .clip(forma)
                .background(Color(0xFF1E1F25))
                .border(
                    width = if (infoFocado) 2.dp else 1.dp,
                    color = if (infoFocado) Cores.focoFundo else Cores.bordaVidro,
                    shape = forma,
                )
                .focusable()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Texto(
                    texto = "KrunchyTV",
                    estilo = Textos.tituloFileira.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                    cor = Cores.texto,
                )
                Texto(
                    texto = "Versão ${BuildConfig.VERSION_NAME}",
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    cor = Cores.texto72,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Texto(
                    texto = "Mantido por LimaEdu-7x",
                    estilo = Textos.botao.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    cor = Cores.texto,
                )
                BotaoGitHubMantenedor(
                    foco = focoGithub,
                    tag = "ajustes:sobre:github",
                    aoFocar = { aoFocarElemento(focoGithub) },
                    aoSubir = { focoInfo.tentarFocar() },
                    aoDescer = { focoLicencas.tentarFocar() },
                    aoEsquerda = aoVoltar,
                    aoClicar = aoAbrirGithub,
                )
            }
            Texto(
                texto = "KrunchyTV v${BuildConfig.VERSION_NAME} · Projeto independente, sem vínculo com a Crunchyroll. Crunchyroll é marca de seus respectivos donos.",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp, lineHeight = 18.sp),
                cor = Cores.texto72,
                modifier = Modifier.testTag("ajustes:sobre:aviso"),
            )
        }

        Column(
            Modifier
                .fillMaxWidth()
                .testTag("ajustes:sobre:licencas")
                .focusRequester(focoLicencas)
                .onFocusChanged {
                    licencasFocado = it.isFocused
                    if (it.isFocused) aoFocarElemento(focoLicencas)
                }
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> { focoGithub.tentarFocar(); true }
                            Key.DirectionDown -> true
                            Key.DirectionLeft -> { aoVoltar(); true }
                            else -> false
                        }
                    } else false
                }
                .clip(forma)
                .background(Color(0xFF1E1F25))
                .border(
                    width = if (licencasFocado) 2.dp else 1.dp,
                    color = if (licencasFocado) Cores.focoFundo else Cores.bordaVidro,
                    shape = forma,
                )
                .focusable()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Texto(
                texto = "Licenças de código aberto",
                estilo = Textos.tituloFileira.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto,
            )
            val licencas = listOf(
                "Jetpack Compose & AndroidX TV Material" to "Apache License 2.0",
                "Coil 3 (carregamento de imagens)" to "Apache License 2.0",
                "ZXing Core (geração de QR code)" to "Apache License 2.0",
                "Kotlin & Kotlinx Coroutines" to "Apache License 2.0",
                "Fonte Inter (Rasmus Andersson)" to "SIL Open Font License 1.1",
                "Ícones Material Symbols (Google)" to "Apache License 2.0",
            )
            licencas.forEach { (nome, licenca) ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Texto(
                        modifier = Modifier.weight(1f),
                        texto = nome,
                        estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                        cor = Cores.texto,
                    )
                    Texto(
                        texto = licenca,
                        estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                        cor = Cores.texto60,
                    )
                }
            }
        }
    }
}

@Composable
private fun CartaoChaveApi(
    provedor: String,
    tagPrefixo: String,
    valorRascunho: String,
    aoMudarRascunho: (String) -> Unit,
    mascaradaSalva: String?,
    focoCampo: FocusRequester,
    focoSalvar: FocusRequester,
    focoRemover: FocusRequester,
    aoEsquerda: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoFocarElemento: (FocusRequester) -> Unit = {},
    aoSalvar: () -> Unit,
    aoRemover: () -> Unit,
) {
    val forma = RoundedCornerShape(14.dp)
    var campoFocado by remember { mutableStateOf(false) }
    // O campo do BasicTextField sÃ³ pede o cursor; o cartÃ£o inteiro (campo e botÃµes) Ã© que precisa entrar na tela.
    val trazerCartao = remember { BringIntoViewRequester() }
    val escopo = rememberCoroutineScope()
    val focarElemento: (FocusRequester) -> Unit = { foco ->
        aoFocarElemento(foco)
        escopo.launch { trazerCartao.bringIntoView() }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(trazerCartao)
            .clip(forma)
            .background(Color(0xFF1A1B20))
            .border(1.dp, Cores.bordaVidro, forma)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Texto(
                texto = "Chave do $provedor",
                estilo = Textos.botao.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                cor = Cores.texto,
            )
            Texto(
                texto = if (mascaradaSalva != null) "Salva ($mascaradaSalva)" else "Não configurada",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = if (mascaradaSalva != null) Color(0xFF8CE99A) else Cores.texto60,
                modifier = Modifier.testTag("$tagPrefixo:status"),
            )
        }

        val formaCampo = RoundedCornerShape(8.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(formaCampo)
                .background(if (campoFocado) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f))
                .border(
                    width = if (campoFocado) 1.5.dp else 1.dp,
                    color = if (campoFocado) Cores.focoFundo else Cores.bordaVidro,
                    shape = formaCampo,
                )
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> { aoSubir(); true }
                            Key.DirectionDown -> { focoSalvar.tentarFocar(); true }
                            Key.DirectionLeft -> { aoEsquerda(); true }
                            else -> false
                        }
                    } else false
                }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (valorRascunho.isEmpty()) {
                Texto(
                    texto = mascaradaSalva ?: "Colar chave do $provedor (opcional)",
                    estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                    cor = Cores.texto60,
                )
            }
            BasicTextField(
                value = valorRascunho,
                onValueChange = aoMudarRascunho,
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                textStyle = Textos.botao.copy(fontSize = 14.sp, color = Cores.texto),
                cursorBrush = SolidColor(Cores.focoFundo),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("$tagPrefixo:campo")
                    .focusRequester(focoCampo)
                    .onFocusChanged {
                        campoFocado = it.isFocused
                        if (it.isFocused) focarElemento(focoCampo)
                    },
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BotaoTV(
                texto = "Salvar chave",
                aoClicar = aoSalvar,
                foco = focoSalvar,
                testTag = "$tagPrefixo:salvar",
                larguraMinima = 130.dp,
                altura = 30.dp,
                aoFocar = { focarElemento(focoSalvar) },
                modifier = Modifier.onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> { focoCampo.tentarFocar(); true }
                            Key.DirectionDown -> { aoDescer(); true }
                            Key.DirectionLeft -> { aoEsquerda(); true }
                            Key.DirectionRight -> {
                                if (mascaradaSalva != null) focoRemover.tentarFocar()
                                true
                            }
                            else -> false
                        }
                    } else false
                },
            )
            if (mascaradaSalva != null) {
                BotaoTV(
                    texto = "Remover chave",
                    aoClicar = aoRemover,
                    foco = focoRemover,
                    testTag = "$tagPrefixo:remover",
                    larguraMinima = 136.dp,
                    altura = 30.dp,
                    aoFocar = { focarElemento(focoRemover) },
                    modifier = Modifier.onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown) {
                            when (evento.key) {
                                Key.DirectionUp -> { focoCampo.tentarFocar(); true }
                                Key.DirectionDown -> { aoDescer(); true }
                                Key.DirectionLeft -> { focoSalvar.tentarFocar(); true }
                                else -> false
                            }
                        } else false
                    },
                )
            }
        }
    }
}
