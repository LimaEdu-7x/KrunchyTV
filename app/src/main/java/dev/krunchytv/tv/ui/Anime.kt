package dev.krunchytv.tv.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.draw.rotate
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import dev.krunchytv.tv.dados.chaveDeTitulo
import dev.krunchytv.tv.dados.runCatchingSemCancelamento
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import coil3.toBitmap
import dev.krunchytv.tv.BuildConfig
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.NotaSerie
import dev.krunchytv.tv.dados.Pessoa
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.dados.avisoDeErro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.roundToInt

/** R21 A1: Chave de teste para confirmar que o número de linhas da sinopse não muda com foco. */
val ChaveLinhasSinopse = SemanticsPropertyKey<Int>("SinopseLineCount")
val ChaveIdsFileiraEpisodios = SemanticsPropertyKey<List<String>>("EpisodeRowIds")

@Composable
fun TelaAnime(
    repositorio: Repositorio,
    animeId: String,
    aoAbrirPlayer: (String, String) -> Unit,
    abaAtiva: Aba = Aba.Inicio,
    aoEscolherAba: (Aba) -> Unit = {},
    ativa: Boolean = true,
    aoAbrirAnime: (String) -> Unit = {},
) {
    // Ao voltar para a mesma página, o último conteúdo aparece na hora e é atualizado por cima.
    val cacheInicial = remember(animeId) { CacheTelas.animePara(repositorio, animeId) }
    var carregando by remember { mutableStateOf(cacheInicial == null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var anime by remember(animeId) { mutableStateOf(cacheInicial?.anime) }
    var episodios by remember { mutableStateOf(cacheInicial?.episodios ?: emptyList()) }
    // Séries longas: a lista de temporadas vem primeiro; os episódios, temporada por temporada.
    var listaTemporadas by remember { mutableStateOf(cacheInicial?.temporadas ?: emptyList()) }
    var temporadasProntas by remember { mutableStateOf(cacheInicial?.episodios?.map { it.temporada }?.toSet() ?: emptySet()) }
    var temporadasCarregando by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var temporadasComErro by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var retomadaAnime by remember(animeId) { mutableStateOf<Retomada?>(null) }
    var retomadaCarregada by remember(animeId) { mutableStateOf(false) }
    var acaoPendenteRetomada by remember(animeId) { mutableStateOf<String?>(null) }
    var solicitarAberturaSerieTerminada by remember(animeId) { mutableStateOf(false) }
    var abrindoSerieTerminadaPendente by remember(animeId) { mutableStateOf(false) }
    var jobAbrirSerieTerminada by remember(animeId) { mutableStateOf<Job?>(null) }
    var episodioPrincipalId by remember(animeId) { mutableStateOf<String?>(null) }
    var usuarioMexeuNaFileiraNestaVisita by remember(animeId) { mutableStateOf(false) }
    var usuarioMexeuNasAbasNestaVisita by remember(animeId) { mutableStateOf(false) }
    var direcaoSegurada by remember { mutableIntStateOf(0) }
    var movimentoPendente by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    // Temporadas em que o usuário apertou "Tentar de novo": o botão mostra "Carregando…" só nelas, até a carga acabar.
    var temporadasTentando by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var focoPendenteTemporada by remember { mutableStateOf<Int?>(null) }
    var focarAoChegar by remember { mutableStateOf(false) }
    // O foco está no botão "Tentar de novo" ou no esqueleto da temporada: ao chegar, vai ao 1º episódio.
    var focoNoEsqueleto by remember { mutableStateOf(false) }
    var relacionados by remember(animeId) { mutableStateOf(cacheInicial?.relacionados ?: emptyList()) }
    var nomesGeneros by remember { mutableStateOf(cacheInicial?.nomesGeneros ?: emptyMap()) }
    var naMinhaLista by remember { mutableStateOf(cacheInicial?.naMinhaLista ?: false) }
    val medicaoNs = remember { System.nanoTime() }
    var medido by remember { mutableStateOf(false) }
    var notaSerie by remember(animeId) { mutableStateOf(cacheInicial?.notaSerie) }
    var temporadaAtiva by rememberSaveable(animeId) { mutableIntStateOf(1) }
    var tentativa by remember { mutableIntStateOf(0) }
    var menuAberto by remember { mutableStateOf(false) }
    var pilulaFocada by remember { mutableStateOf(false) }
    var detalhesAbertos by remember { mutableStateOf(false) }
    var sinopseAberta by remember { mutableStateOf(false) }
    var episodioDetalhe by remember { mutableStateOf<Episodio?>(null) }
    var popupEpisodio by remember { mutableStateOf<Episodio?>(null) }
    var popupTemporada by remember { mutableStateOf<Int?>(null) }
    var popupGithubAberto by remember { mutableStateOf(false) }
    var popupListas by remember { mutableStateOf(false) }
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }
    var blocoFocado by rememberSaveable { mutableIntStateOf(0) }
    val repoAssistido = LocalRepositorioAssistido.current

    val reduzirMovimento = LocalReduzirMovimento.current
    // R21 A2: Entrada leve da página do anime (fade 200 ms + escala 0.98 -> 1.0, sem atrasar foco).
    val entradaPagina = remember(animeId) { Animatable(0f) }
    LaunchedEffect(animeId) {
        entradaPagina.snapTo(0f)
        entradaPagina.animateTo(1f, tweenMov(200, reduzirMovimento))
    }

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

    val focoSinopse = remember { FocusRequester() }
    val focoEpisodiosBtn = remember { FocusRequester() }
    val focoPrincipal = remember { FocusRequester() }
    val focoDetalhesBtn = remember { FocusRequester() }
    val focoListasBtn = remember { FocusRequester() }
    val focoPainelDetalhes = remember { FocusRequester() }
    val focoCardSinopse = remember { FocusRequester() }
    val focoCardEpisodio = remember { FocusRequester() }
    val focoPopupOpcoes = remember { FocusRequester() }
    val focoPopupGithub = remember { FocusRequester() }
    val focoSobre = remember { FocusRequester() }
    val focoRodapeGithub = remember { FocusRequester() }
    val focoPilula = remember { FocusRequester() }
    val focosMenu = remember { Aba.entries.associateWith { FocusRequester() } }
    val focoErro = remember { FocusRequester() }
    val registroRelacionados = remember(animeId) { RegistroFoco() }
    val registroElenco = remember(animeId) { RegistroFoco() }
    // Regra 1 do mapa de foco: ao voltar para a página, o foco retorna ao último item focado.
    var focoSalvo by rememberSaveable(animeId) { mutableStateOf<String?>(null) }
    // Enquanto o foco salvo é devolvido, a fileira de relacionados não "ajusta" o foco para o índice dela.
    var restaurandoFoco by remember { mutableStateOf(false) }
    fun salvarFoco(id: String) {
        focoSalvo = id
    }
    // Pré-carga das imagens do que o card focado vai abrir (~300 ms de foco).
    var jobPrecargaRelacionado by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var jobCurtidas by remember { mutableStateOf<Job?>(null) }
    var jobPrecargaEpisodio by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    var ultimoFocoAntesPilula by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoFocoAntesDetalhes by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoFocoAntesEpDetalhe by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoFocoAntesPopup by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoFocoAntesGithub by remember { mutableStateOf<FocusRequester?>(null) }
    var ultimoFocoAntesListas by remember { mutableStateOf<FocusRequester?>(null) }
    var interacaoFocoSeq by remember { mutableIntStateOf(0) }
    val escopo = rememberCoroutineScope()
    val fonteAvaliacaoPadrao = PreferenciasAvaliacao.lerFontePadrao(LocalContext.current)

    val listaVertical = rememberLazyListState()
    val listaRelacionados = rememberLazyListState()
    val listaElenco = rememberLazyListState()

    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current
    val larguraTelaPx = with(densidade) { configuracao.screenWidthDp.dp.roundToPx().coerceAtLeast(1) }
    val alturaTelaPx = with(densidade) { configuracao.screenHeightDp.dp.roundToPx().coerceAtLeast(1) }
    val contexto = LocalContext.current
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }

    var imagemTopo by remember(animeId) { mutableStateOf<ImageBitmap?>(null) }
    var imagemDesfocada by remember(animeId) { mutableStateOf<ImageBitmap?>(null) }
    var urlArteCarregada by remember(animeId) { mutableStateOf("") }

    var relacionadosCarregadosParaId by remember(animeId) {
        mutableStateOf(cacheInicial?.takeIf { it.relacionados.isNotEmpty() }?.anime?.id)
    }

    var dublagemPtBrVerificada by remember(animeId) {
        mutableStateOf(cacheInicial?.anime?.dublagemPtBrVerificada)
    }

    // A prova de dublagem é consultada sem bloquear a página. Estado e cache são sempre por anime.
    LaunchedEffect(animeId, repositorio) {
        val idConsultado = animeId
        val prova = runCatching { repositorio.verificarDublagemAnime(idConsultado) }
            .onFailure { if (it.cancelamentoDeVerdade()) throw it }
            .getOrNull()
        if (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive != true) return@LaunchedEffect
        if (prova != null) {
            dublagemPtBrVerificada = prova
            anime?.takeIf { it.id == idConsultado }?.let { atual ->
                val atualizado = atual.copy(dublagemPtBrVerificada = prova)
                anime = atualizado
                CacheTelas.animePara(repositorio, idConsultado)?.let { dados ->
                    CacheTelas.salvarAnime(repositorio, idConsultado, dados.copy(anime = atualizado))
                }
            }
        }
    }

    LaunchedEffect(animeId, tentativa) {
        if (anime == null) carregando = true
        erro = null
        if (cacheInicial?.relacionados.isNullOrEmpty()) {
            relacionados = emptyList()
            relacionadosCarregadosParaId = null
        }
        try {
            // As chamadas independentes vão juntas: o primeiro conteúdo espera a mais lenta, não a soma.
            // runCatching dentro do async: falha vira valor, não cancela a tela (sem crash).
            val animeNovo = async { runCatching { repositorio.anime(animeId) } }
            val temporadasNovas = async { runCatching { repositorio.temporadas(animeId) } }
            val retomadaNova = async { runCatching { repositorio.retomada(animeId) } }
            val generosNovos = async { runCatching { repositorio.generos() } }
            val minhaListaNova = async { runCatching { repositorio.minhaLista() } }
            // A nota não espera o resto da página (episódios, Minha lista): aparece assim que chega.
            launch {
                val nova = runCatching { repositorio.avaliacao(animeId) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrNull() ?: return@launch
                notaSerie = nova
                CacheTelas.animePara(repositorio, animeId)?.let {
                    CacheTelas.salvarAnime(repositorio, animeId, it.copy(notaSerie = nova))
                }
            }
            val a = animeNovo.await().getOrThrow()
            val tl = temporadasNovas.await().getOrThrow()
            val gs = generosNovos.await().getOrDefault(emptyList())
            val minhaListaAtual = minhaListaNova.await().getOrDefault(emptyList())
            // Primeiro mostramos a página já conhecida, mantendo o botão no estado neutro
            // enquanto só resta a chamada de retomada.
            val animeComProva = a.copy(
                dublagemPtBrVerificada = dublagemPtBrVerificada ?: a.dublagemPtBrVerificada,
            )
            anime = animeComProva
            listaTemporadas = tl
            nomesGeneros = gs.associate { it.id to it.nome }
            naMinhaLista = minhaListaAtual.any { it.id == animeId }
            carregando = false
            val resultadoRetomada = withTimeoutOrNull(PRAZO_RETOMADA_MS) { retomadaNova.await() }
            if (resultadoRetomada == null) retomadaNova.cancel()
            val retomada = resultadoRetomada?.getOrNull()
            // Abre na temporada em que o perfil parou; só ela vem agora (a vizinha chega em segundo plano).
            val ordemTemporadas = tl.map { it.numero }.distinct().sorted()
            val alvo = retomada?.temporada
                ?.takeIf { t -> tl.any { it.numero == t } }
                ?: tl.firstOrNull()?.numero ?: 1
            val daAlvo = if (tl.isEmpty()) {
                Result.success(emptyList())
            } else {
                runCatching { repositorio.episodiosDaTemporada(animeId, alvo) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
            }
            var eps = episodios.filter { it.temporada != alvo } + daAlvo.getOrDefault(emptyList())
            episodios = eps
            if (daAlvo.isSuccess) {
                temporadasProntas = temporadasProntas + alvo
                temporadasComErro = temporadasComErro - alvo
            } else {
                temporadasComErro = temporadasComErro + alvo
            }
            val temporadaResolvida = temporadaDoEpisodioParaRetomada(retomada, ordemTemporadas, eps)
            if (temporadaResolvida != null && temporadaResolvida != alvo) {
                val epsProxima = runCatching { repositorio.episodiosDaTemporada(animeId, temporadaResolvida) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                eps = eps.filter { it.temporada != temporadaResolvida } + epsProxima.getOrDefault(emptyList())
                episodios = eps
                if (epsProxima.isSuccess) temporadasProntas = temporadasProntas + temporadaResolvida
                else temporadasComErro = temporadasComErro + temporadaResolvida
            }
            eps = eps.sortedWith(compareBy<Episodio> { it.temporada }.thenBy { it.numero })
            episodios = eps
            val episodioResolvido = resolverEpisodioPrincipal(eps, retomada, ordemTemporadas)
            episodioPrincipalId = episodioResolvido?.id
            retomadaAnime = retomada
            retomadaCarregada = true
            // O "+" vira "✓" também quando o anime está só numa Crunchylist (chamada fora do caminho da página).
            if (!naMinhaLista) {
                launch {
                    // Consulta barata do índice de listas, em vez de ler todas as listas.
                    val emOutra = runCatching { repositorio.listasDoAnime(animeId) }.getOrDefault(emptyList()).isNotEmpty()
                    if (emOutra) naMinhaLista = true
                }
            }
            if (!usuarioMexeuNaFileiraNestaVisita && !usuarioMexeuNasAbasNestaVisita && episodioResolvido != null) {
                temporadaAtiva = episodioResolvido.temporada
            } else if (!usuarioMexeuNaFileiraNestaVisita && !usuarioMexeuNasAbasNestaVisita && retomada?.terminado == true) {
                temporadaAtiva = alvo
            } else if (cacheInicial == null || temporadaAtiva !in tl.map { it.numero }) {
                temporadaAtiva = alvo
            }
            CacheTelas.salvarAnime(
                repositorio,
                animeId,
                CacheTelas.PaginaAnime(
                    anime?.takeIf { it.id == animeId } ?: animeComProva,
                    eps,
                    nomesGeneros,
                    naMinhaLista,
                    notaSerie,
                    relacionados,
                    tl,
                ),
            )
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao abrir anime $animeId", e)
            if (anime == null) erro = "Não foi possível abrir o anime."
        }
        carregando = false
        if (!retomadaCarregada) {
            retomadaAnime = null
            episodioPrincipalId = episodios.sortedWith(compareBy<Episodio> { it.temporada }.thenBy { it.numero })
                .let(::episodioParaContinuar)?.id
            retomadaCarregada = true
        }
    }

    // E5l: Relacionados carregam sob demanda quando o usuário desce na página do anime.
    LaunchedEffect(anime?.id, blocoFocado, tentativa) {
        val atual = anime ?: return@LaunchedEffect
        if (blocoFocado < 1 || relacionadosCarregadosParaId == atual.id) return@LaunchedEffect
        val generoId = atual.generos.firstOrNull()
        relacionadosCarregadosParaId = atual.id
        val novosRelacionados = runCatching {
            repositorio.relacionados(atual.id, generoId.orEmpty())
                .filter { it.id != atual.id }
                .take(12)
        }.onFailure { if (it.cancelamentoDeVerdade()) throw it }.getOrDefault(emptyList())
        if (anime?.id == atual.id) {
            relacionados = novosRelacionados
            CacheTelas.animePara(repositorio, atual.id)?.let {
                CacheTelas.salvarAnime(repositorio, atual.id, it.copy(relacionados = novosRelacionados))
            }
        }
    }

    val a = anime

    // Mede uma vez o tempo até o primeiro conteúdo útil (Log.i tag KrunchyTV, sem ids).
    LaunchedEffect(carregando, a) {
        if (!carregando && !medido && a != null) {
            medido = true
            registrarPrimeiroConteudo("Anime", medicaoNs)
        }
    }
    // R12: solta bitmaps de tela cheia quando a página do anime não está ativa (ex.: player por cima).
    LaunchedEffect(ativa, a?.paisagem, a?.arteSemLogo, larguraTelaPx, alturaTelaPx) {
        if (!ativa) {
            imagemTopo = null
            imagemDesfocada = null
            return@LaunchedEffect
        }
        val atual = a ?: return@LaunchedEffect
        suspend fun carregarBitmap(pedido: coil3.request.ImageRequest): ImageBitmap? = try {
            (carregador.execute(pedido) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            null
        }
        // Arte sem logo (o título é texto); em 404 cai na arte atual na mesma carga, sem mostrar nada no meio.
        var url = atual.arteSemLogo ?: atual.paisagem
        var semLogo = atual.arteSemLogo != null
        var topo = carregarBitmap(pedidoArteTopoAnime(contexto, url, larguraTelaPx, alturaTelaPx, semLogo))
        if (topo == null && semLogo) {
            url = atual.paisagem
            semLogo = false
            topo = carregarBitmap(pedidoArteTopoAnime(contexto, url, larguraTelaPx, alturaTelaPx, false))
        }
        val desfocada = carregarBitmap(pedidoArteDesfocada(contexto, url, larguraTelaPx, alturaTelaPx))
        imagemTopo = topo
        imagemDesfocada = desfocada
        if (topo != null) urlArteCarregada = url
    }

    LaunchedEffect(erro) {
        if (erro != null) {
            tentarFocarRepetindo(tentativas = 4) { focoErro.tentarFocar() }
        }
    }

    LaunchedEffect(detalhesAbertos) {
        if (detalhesAbertos) {
            tentarFocarRepetindo(tentativas = 6, continuar = { detalhesAbertos }) {
                focoPainelDetalhes.tentarFocar()
            }
        }
    }

    LaunchedEffect(sinopseAberta) {
        if (sinopseAberta) {
            tentarFocarRepetindo(tentativas = 6, continuar = { sinopseAberta }) {
                focoCardSinopse.tentarFocar()
            }
        }
    }

    LaunchedEffect(episodioDetalhe) {
        if (episodioDetalhe != null) {
            tentarFocarRepetindo(tentativas = 6, continuar = { episodioDetalhe != null }) {
                focoCardEpisodio.tentarFocar()
            }
        }
    }

    LaunchedEffect(popupEpisodio, popupTemporada) {
        if (popupEpisodio != null || popupTemporada != null) {
            tentarFocarRepetindo(tentativas = 6, continuar = { popupEpisodio != null || popupTemporada != null }) {
                focoPopupOpcoes.tentarFocar()
            }
        }
    }

    LaunchedEffect(popupGithubAberto) {
        if (popupGithubAberto) {
            tentarFocarRepetindo(tentativas = 6, continuar = { popupGithubAberto }) {
                focoPopupGithub.tentarFocar()
            }
        }
    }

    // R20 B2: Temporadas contínuas — uma única fileira horizontal com todos os episódios em sequência.
    val todosEpisodiosDisponiveis = remember(episodios) {
        episodios.sortedWith(compareBy({ it.temporada }, { it.numero }))
    }
    val temporadas = remember(todosEpisodiosDisponiveis, listaTemporadas) {
        if (listaTemporadas.isNotEmpty()) listaTemporadas.map { it.numero }.distinct().sorted()
        else todosEpisodiosDisponiveis.map { it.temporada }.distinct().sorted()
    }
    val totalEpisodios = remember(episodios, listaTemporadas) {
        listaTemporadas.sumOf { it.episodios }.takeIf { it > 0 } ?: episodios.size
    }
    var temporadasRetidas by remember(animeId) { mutableStateOf<Set<Int>>(emptySet()) }
    val temporadasNaJanela = remember(temporadas, temporadaAtiva, temporadasRetidas) {
        (janelaTemporadas(temporadas, temporadaAtiva) + temporadasRetidas).toSet()
    }
    val todosEpisodios = remember(todosEpisodiosDisponiveis, temporadasNaJanela) {
        todosEpisodiosDisponiveis.filter { it.temporada in temporadasNaJanela }
    }
    val listaEpisodios = rememberLazyListState()
    val registroEpisodios = remember(animeId) { RegistroFoco() }
    var ultimoEpisodioPorTemporada by rememberSaveable(animeId) { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var episodioFocadoNaFileira by remember { mutableStateOf(false) }
    val episodiosDaFileiraMaisRecentes by rememberUpdatedState(todosEpisodios)
    var temporadaPelaFileira by remember { mutableStateOf(false) }
    var sequenciaMudancaTemporada by remember { mutableIntStateOf(0) }
    LaunchedEffect(sequenciaMudancaTemporada, temporadasRetidas, temporadaAtiva) {
        if (!temporadaPelaFileira || temporadasRetidas.isEmpty()) return@LaunchedEffect
        snapshotFlow { direcaoSegurada == 0 && !listaEpisodios.isScrollInProgress && !listaVertical.isScrollInProgress }
            .collectLatest { parado ->
                if (!parado) return@collectLatest
                delay(1_000L)
                if (direcaoSegurada != 0 || listaEpisodios.isScrollInProgress || listaVertical.isScrollInProgress) return@collectLatest
                val exibidos = todosEpisodios
                val itemVisivel = listaEpisodios.layoutInfo.visibleItemsInfo.firstOrNull()
                val idVisivel = itemVisivel?.let { exibidos.getOrNull(it.index)?.id }
                val deslocamento = listaEpisodios.firstVisibleItemScrollOffset
                val idFocado = ultimoEpisodioPorTemporada[temporadaAtiva]
                val cartaoFocado = listaEpisodios.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                    exibidos.getOrNull(info.index)?.id == idFocado
                }
                val janelaFinal = janelaTemporadas(temporadas, temporadaAtiva).toSet()
                val listaFinal = todosEpisodiosDisponiveis.filter { it.temporada in janelaFinal }
                if (idVisivel != null) {
                    val novoIndice = listaFinal.indexOfFirst { it.id == idVisivel }
                    if (novoIndice >= 0) {
                        listaEpisodios.requestScrollToItem(novoIndice, deslocamento)
                    } else if (idFocado != null && cartaoFocado != null) {
                        val indiceFocado = listaFinal.indexOfFirst { it.id == idFocado }
                        if (indiceFocado >= 0) listaEpisodios.requestScrollToItem(indiceFocado, -cartaoFocado.offset)
                    }
                }
                temporadasRetidas = emptySet()
            }
    }
    fun acompanharTemporadaDoFoco(nova: Int) {
        if (temporadaAtiva != nova) {
            val janelaNova = janelaTemporadas(temporadas, nova).toSet()
            val indicesDaFaixa = (temporadasNaJanela + janelaNova).mapNotNull(temporadas::indexOf).filter { it >= 0 }
            val faixaContinua = if (indicesDaFaixa.isEmpty()) emptySet() else {
                temporadas.subList(indicesDaFaixa.min(), indicesDaFaixa.max() + 1).toSet()
            }
            temporadasRetidas = faixaContinua - janelaNova
            temporadaPelaFileira = true
            sequenciaMudancaTemporada++
            temporadaAtiva = nova
        }
    }
    val temporadaPronta = temporadaAtiva in temporadasProntas
    val focoTentarTemporada = remember { FocusRequester() }
    val entradaTemporada = remember(temporadaAtiva) { Animatable(if (temporadaPronta) 1f else 0f) }
    LaunchedEffect(temporadaPronta) { if (temporadaPronta) entradaTemporada.animateTo(1f, tweenMov(220, reduzirMovimento)) }
    val episodioGeralAtual = remember(todosEpisodiosDisponiveis) { episodioParaContinuar(todosEpisodiosDisponiveis) }
    val temAbas = temporadas.size > 1
    val focosAbas = remember(temporadas) { temporadas.associateWith { FocusRequester() } }
    val focoAbaAtiva = focosAbas[temporadaAtiva] ?: remember { FocusRequester() }
    val transicaoTemporadaX = remember { Animatable(0f) }
    val transicaoTemporadaAlfa = remember { Animatable(1f) }
    var animandoTemporada by remember { mutableStateOf(false) }

    val larguraCartaoEpPx = with(densidade) { 205.dp.roundToPx() }
    val margemHorizPx = with(densidade) { Formas.margemHorizontal.roundToPx() }
    var posicionamentoInicialFeito by rememberSaveable(animeId) { mutableStateOf(false) }
    val voltouDaNavegacao = remember { posicionamentoInicialFeito }
    var focoEstavaNaFileiraAntesDaSaida by rememberSaveable(animeId) { mutableStateOf(false) }
    val episodioDeRetomada = remember(todosEpisodiosDisponiveis, retomadaAnime, temporadas) {
        resolverEpisodioPrincipal(todosEpisodiosDisponiveis, retomadaAnime, temporadas)
    }
    val episodioAtual = if (!retomadaCarregada) null else {
        todosEpisodiosDisponiveis.firstOrNull { it.id == episodioPrincipalId }
            ?: episodioDeRetomada
            ?: episodioGeralAtual.takeUnless { retomadaAnime?.terminado == true }
    }
    LaunchedEffect(animeId, ativa, retomadaCarregada, temporadasProntas, todosEpisodios, episodioAtual?.id) {
        if (!ativa || !retomadaCarregada || posicionamentoInicialFeito || ultimoEpisodioPorTemporada.isNotEmpty() || usuarioMexeuNaFileiraNestaVisita || usuarioMexeuNasAbasNestaVisita) return@LaunchedEffect
        if (todosEpisodios.isEmpty()) return@LaunchedEffect
        val alvoId = episodioAtual?.id ?: return@LaunchedEffect
        val temporadaAlvo = episodioAtual.temporada
        if (temporadaAtiva != temporadaAlvo) temporadaAtiva = temporadaAlvo
        if (temporadaAlvo !in temporadasProntas) return@LaunchedEffect
        val idxAlvo = todosEpisodios.indexOfFirst { it.id == alvoId }
        if (idxAlvo < 0) return@LaunchedEffect
        // Armamos antes de suspender: atualizações posteriores de episódios/progresso jamais podem
        // sobrescrever a posição inicial. Os demais scrolls da fileira são ações explícitas do usuário.
        posicionamentoInicialFeito = true
        val offsetCentral = if (idxAlvo > 0) {
            -(((larguraTelaPx - larguraCartaoEpPx) / 2) - margemHorizPx).coerceAtLeast(0)
        } else 0
        listaEpisodios.scrollToItem(idxAlvo, offsetCentral)
        if (episodioFocadoNaFileira) registroEpisodios.focar(alvoId)
    }
    var restauracaoDeFocoConcluida by remember { mutableStateOf(false) }
    LaunchedEffect(voltouDaNavegacao, retomadaCarregada, temporadasProntas, todosEpisodios) {
        if (!voltouDaNavegacao || restauracaoDeFocoConcluida || !focoEstavaNaFileiraAntesDaSaida) return@LaunchedEffect
        val idSalvo = ultimoEpisodioPorTemporada[temporadaAtiva] ?: return@LaunchedEffect
        if (todosEpisodios.none { it.id == idSalvo } || temporadaAtiva !in temporadasProntas) return@LaunchedEffect
        withFrameNanos { }
        restauracaoDeFocoConcluida = registroEpisodios.focar(idSalvo)
    }

    val deslocamentoEpisodiosPx = with(densidade) { (-90).dp.roundToPx() }
    val deslocamentoSecaoPx = with(densidade) { (-84).dp.roundToPx() }

    fun rolarParaBloco(novoBloco: Int) {
        if (blocoFocado == novoBloco) return
        blocoFocado = novoBloco
        escopo.launch {
            when (novoBloco) {
                0 -> listaVertical.rolarSuavePara(0, 0, reduzirMovimento)
                1 -> listaVertical.rolarSuavePara(1, deslocamentoEpisodiosPx, reduzirMovimento)
                else -> listaVertical.rolarSuavePara(novoBloco, deslocamentoSecaoPx, reduzirMovimento)
            }
        }
    }

    fun focarPorId(id: String): Boolean = when {
        id == "principal" -> focoPrincipal.tentarFocar()
        id == "sinopse" -> focoSinopse.tentarFocar()
        id == "lista" -> focoListasBtn.tentarFocar()
        id == "detalhes" -> focoDetalhesBtn.tentarFocar()
        id == "listas" -> focoListasBtn.tentarFocar()
        id == "episodios" -> focoEpisodiosBtn.tentarFocar()
        id == "sobre" -> focoSobre.tentarFocar()
        id == "github" -> focoRodapeGithub.tentarFocar()
        id.startsWith("aba:") -> {
            val alvo = id.removePrefix("aba:").toIntOrNull()?.let { focosAbas[it] }
            if (alvo != null) {
                rolarParaBloco(1)
                alvo.tentarFocar()
            } else {
                false
            }
        }
        id.startsWith("ep:") -> {
            rolarParaBloco(1)
            registroEpisodios.focar(id.removePrefix("ep:"))
        }
        id.startsWith("rel:") -> {
            rolarParaBloco(2)
            registroRelacionados.focar(id.removePrefix("rel:"))
        }
        else -> false
    }

    // Carregando a tela inteira: o esqueleto é o alvo do foco até o conteúdo chegar.
    val focoCarregando = remember { FocusRequester() }
    LaunchedEffect(carregando) { if (carregando) tentarFocarRepetindo(8) { focoCarregando.tentarFocar() } }
    LaunchedEffect(carregando) {
        if (!carregando && erro == null) {
            val id = focoSalvo
            restaurandoFoco = id != null
            if (id != null && id.startsWith("ep:")) {
                val indice = todosEpisodios.indexOfFirst { it.id == id.removePrefix("ep:") }
                // Só rola se o card não está visível: scrollToItem o levaria à borda e Voltar não cairia no mesmo lugar.
                if (indice >= 0 && listaEpisodios.layoutInfo.visibleItemsInfo.none { it.index == indice }) {
                    listaEpisodios.scrollToItem(indice)
                }
            }
            if (id != null && id.startsWith("rel:")) {
                val indice = relacionados.indexOfFirst { it.id == id.removePrefix("rel:a:relacionados:") }
                if (indice >= 0 && listaRelacionados.layoutInfo.visibleItemsInfo.none { it.index == indice }) {
                    listaRelacionados.scrollToItem(indice)
                }
            }
            val restaurado = if (id != null) {
                // Episódio e relacionado ficam em itens lazy que compõem depois da rolagem restaurada:
                // 6 quadros não bastam e o foco caía no botão principal.
                val paciente = id.startsWith("ep:") || id.startsWith("rel:")
                tentarFocarRepetindo(tentativas = if (paciente) 30 else 6, intervaloMs = if (paciente) 32L else 0L) {
                    focarPorId(id)
                }
            } else {
                false
            }
            if (!restaurado) {
                tentarFocarRepetindo(tentativas = 4) { focoPrincipal.tentarFocar() }
            }
            withFrameNanos { }
            restaurandoFoco = false
        }
    }

    fun irParaTopo() {
        rolarParaBloco(0)
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6) { focoPrincipal.tentarFocar() }
        }
    }

    fun irParaEpisodioAlvo(temporadaAlvo: Int = temporadaAtiva) {
        val daTemp = todosEpisodios.filter { it.temporada == temporadaAlvo }
        val alvoId = ultimoEpisodioPorTemporada[temporadaAlvo]
            ?.takeIf { id -> daTemp.any { it.id == id } }
            ?: episodioAtual?.takeIf { it.temporada == temporadaAlvo }?.id
            ?: daTemp.firstOrNull { it.progressoSeg > 0 }?.id
            ?: daTemp.firstOrNull()?.id
            ?: run {
                // Temporada que falhou: o foco desce ao "Tentar de novo" dela; se ainda carrega, fica na aba.
                if (temporadaAlvo in temporadasComErro) {
                    rolarParaBloco(1)
                    escopo.launch { tentarFocarRepetindo(tentativas = 6) { focoTentarTemporada.tentarFocar() } }
                }
                return
            }
        val indice = todosEpisodios.indexOfFirst { it.id == alvoId }.coerceAtLeast(0)
        rolarParaBloco(1)
        escopo.launch {
            val info = listaEpisodios.layoutInfo
            val itemVisivel = info.visibleItemsInfo.firstOrNull { it.index == indice }
            val totalmenteVisivel = itemVisivel != null &&
                itemVisivel.offset >= 0 &&
                itemVisivel.offset + itemVisivel.size <= info.viewportEndOffset
            if (!totalmenteVisivel) {
                listaEpisodios.scrollToItem(indice)
            }
            if (!registroEpisodios.focar(alvoId)) {
                listaEpisodios.scrollToItem(indice)
                tentarFocarRepetindo(tentativas = 8) { registroEpisodios.focar(alvoId) }
            }
        }
    }

    // R20 B2 / Ajustes 5 R1: escolher a temporada troca os episódios com animação leve, só
    // graphicsLayer (translationX + alpha): o scroll é instantâneo e as imagens entram depois.
    LaunchedEffect(retomadaCarregada, acaoPendenteRetomada, episodioAtual?.id) {
        if (!retomadaCarregada) return@LaunchedEffect
        when (acaoPendenteRetomada) {
            "baixo" -> irParaEpisodioAlvo(episodioAtual?.temporada ?: temporadaAtiva)
            "ok" -> if (retomadaAnime?.terminado == true && episodioAtual == null) {
                solicitarAberturaSerieTerminada = true
            } else episodioAtual?.let { aoAbrirPlayer(animeId, it.id) }
        }
        acaoPendenteRetomada = null
    }

    fun selecionarTemporada(novaTemporada: Int, focarPrimeiroEpisodio: Boolean) {
        val antiga = temporadaAtiva
        temporadaAtiva = novaTemporada
        rolarParaBloco(1)
        val primeiro = todosEpisodios.firstOrNull { it.temporada == novaTemporada }
        if (primeiro == null) {
            // Ainda não chegou: o esqueleto fica no lugar e o foco vai ao 1º episódio quando chegar.
            focoPendenteTemporada = novaTemporada
            focarAoChegar = focarPrimeiroEpisodio
            return
        }
        val indice = todosEpisodios.indexOfFirst { it.id == primeiro.id }.coerceAtLeast(0)
        escopo.launch {
            if (antiga != novaTemporada) {
                animandoTemporada = true
                val direcao = if (novaTemporada > antiga) 1f else -1f
                listaEpisodios.scrollToItem(indice)
                transicaoTemporadaX.snapTo(direcao * 40f)
                transicaoTemporadaAlfa.snapTo(0.35f)
                transicaoTemporadaX.animateTo(0f, tweenMov(220, reduzirMovimento))
                transicaoTemporadaAlfa.animateTo(1f, tweenMov(220, reduzirMovimento))
                animandoTemporada = false
            } else if (focarPrimeiroEpisodio) {
                listaEpisodios.scrollToItem(indice)
            }
            if (focarPrimeiroEpisodio) {
                tentarFocarRepetindo(tentativas = 8) { registroEpisodios.focar(primeiro.id) }
            }
        }
    }

    /** Pede os episódios de UMA temporada; falha marca só ela, com "Tentar de novo". */
    fun carregarTemporada(numero: Int) {
        if (numero in temporadasProntas || numero in temporadasCarregando) return
        temporadasCarregando = temporadasCarregando + numero
        temporadasComErro = temporadasComErro - numero
        escopo.launch {
            // Tempo esgotado é erro (com Tentar de novo); cancelamento de verdade relança. O finally nunca deixa a temporada presa.
            val r = try {
                runCatching { repositorio.episodiosDaTemporada(animeId, numero) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
            } finally {
                temporadasCarregando = temporadasCarregando - numero
                temporadasTentando = temporadasTentando - numero
            }
            if (r.isSuccess) {
                val listaAnterior = episodiosDaFileiraMaisRecentes
                val primeiroVisivelId = listaEpisodios.layoutInfo.visibleItemsInfo.firstOrNull()
                    ?.let { listaAnterior.getOrNull(it.index)?.id }
                val deslocamentoVisivel = listaEpisodios.firstVisibleItemScrollOffset
                episodios = episodios.filter { it.temporada != numero } + r.getOrThrow()
                val janelaAtualizada = janelaTemporadas(temporadas, temporadaAtiva)
                    .flatMap { temporada -> episodios.filter { it.temporada == temporada } }
                if (primeiroVisivelId != null) {
                    val novoIndiceVisivel = janelaAtualizada.indexOfFirst { it.id == primeiroVisivelId }
                    if (novoIndiceVisivel >= 0) listaEpisodios.requestScrollToItem(novoIndiceVisivel, deslocamentoVisivel)
                }
                temporadasProntas = temporadasProntas + numero
                anime?.let { atual ->
                    CacheTelas.animePara(repositorio, animeId)?.let {
                        CacheTelas.salvarAnime(repositorio, animeId, it.copy(episodios = episodios, temporadas = listaTemporadas))
                    }
                }
            } else {
                temporadasComErro = temporadasComErro + numero
            }
        }
    }

    fun abrirEpisodioPrincipal() {
        val finalizada = retomadaAnime?.terminado == true && episodioAtual == null
        if (!finalizada) {
            (episodioAtual ?: episodioParaContinuar(
                todosEpisodiosDisponiveis.sortedWith(compareBy<Episodio> { it.temporada }.thenBy { it.numero }),
            ))?.let { aoAbrirPlayer(animeId, it.id) }
            return
        }
        val primeiraTemporada = temporadas.minOrNull() ?: return
        temporadaAtiva = primeiraTemporada
        rolarParaBloco(1)
        val episodioInicial = todosEpisodiosDisponiveis
            .filter { it.temporada == primeiraTemporada }
            .minWithOrNull(compareBy<Episodio> { it.numero }.thenBy { it.id })
        if (episodioInicial != null) {
            aoAbrirPlayer(animeId, episodioInicial.id)
            return
        }
        if (primeiraTemporada in temporadasProntas) {
            temporadasProntas = temporadasProntas - primeiraTemporada
            temporadasComErro = temporadasComErro + primeiraTemporada
        }
        carregarTemporada(primeiraTemporada)
        if (!abrindoSerieTerminadaPendente) {
            abrindoSerieTerminadaPendente = true
            jobAbrirSerieTerminada = escopo.launch(start = CoroutineStart.LAZY) {
                try {
                    val (pronta, falhou) = snapshotFlow {
                        (primeiraTemporada in temporadasProntas) to (primeiraTemporada in temporadasComErro)
                    }.first { (pronta, falhou) -> pronta || falhou }
                    if (!pronta || falhou) return@launch
                    val primeiro = episodios.filter { it.temporada == primeiraTemporada }
                        .minWithOrNull(compareBy<Episodio> { it.numero }.thenBy { it.id })
                    if (primeiro != null) {
                        aoAbrirPlayer(animeId, primeiro.id)
                    } else {
                        temporadasProntas = temporadasProntas - primeiraTemporada
                        temporadasComErro = temporadasComErro + primeiraTemporada
                    }
                } finally {
                    abrindoSerieTerminadaPendente = false
                    jobAbrirSerieTerminada = null
                }
            }
            jobAbrirSerieTerminada?.start()
        }
    }

    fun cancelarAberturaSerieTerminada() {
        solicitarAberturaSerieTerminada = false
        if (!abrindoSerieTerminadaPendente) return
        jobAbrirSerieTerminada?.cancel()
        jobAbrirSerieTerminada = null
        abrindoSerieTerminadaPendente = false
    }

    LaunchedEffect(solicitarAberturaSerieTerminada) {
        if (!solicitarAberturaSerieTerminada) return@LaunchedEffect
        solicitarAberturaSerieTerminada = false
        abrirEpisodioPrincipal()
    }

    LaunchedEffect(ativa) {
        if (!ativa) cancelarAberturaSerieTerminada()
    }

    LaunchedEffect(temporadaAtiva, carregando, temporadas) {
        if (carregando || listaTemporadas.isEmpty()) return@LaunchedEffect
        delay(ATRASO_PRECARREGAR_VIZINHAS_MS)
        val indice = temporadas.indexOf(temporadaAtiva)
        if (indice < 0) return@LaunchedEffect
        if (temporadaAtiva !in temporadasProntas && temporadaAtiva !in temporadasComErro) carregarTemporada(temporadaAtiva)
        delay(ATRASO_PRECARREGAR_VIZINHAS_MS)
        listOfNotNull(temporadas.getOrNull(indice - 1), temporadas.getOrNull(indice + 1))
            .filter { it !in temporadasProntas && it !in temporadasComErro }
            .filterNot { retomadaAnime?.terminado == true && episodioAtual == null && it == temporadas.firstOrNull() }
            .forEach(::carregarTemporada)
    }
    LaunchedEffect(temporadasProntas, todosEpisodiosDisponiveis, movimentoPendente, direcaoSegurada) {
        val (temporadaAlvo, direcao, origemId) = movimentoPendente ?: return@LaunchedEffect
        if (direcaoSegurada != direcao || temporadaAlvo !in temporadasProntas) return@LaunchedEffect
        if (ultimoEpisodioPorTemporada[temporadaAtiva] != origemId) return@LaunchedEffect
        val itens = todosEpisodiosDisponiveis.filter { it.temporada == temporadaAlvo }
        val alvo = if (direcao < 0) itens.lastOrNull() else itens.firstOrNull()
        if (alvo == null || todosEpisodios.none { it.id == alvo.id }) return@LaunchedEffect
        withFrameNanos { }
        if (!registroEpisodios.focar(alvo.id)) {
            val passoPx = listaEpisodios.layoutInfo.visibleItemsInfo.firstOrNull()
                ?.let { (it.size + listaEpisodios.layoutInfo.mainAxisItemSpacing).toFloat() } ?: 300f
            listaEpisodios.scrollBy(direcao * passoPx)
            tentarFocarRepetindo(tentativas = 6) { registroEpisodios.focar(alvo.id) }
        }
        movimentoPendente = null
    }
    // Quando a temporada pedida chega, a fileira mostra o começo dela; o foco só vai ao 1º episódio
    // se o usuário apertou OK na aba (quem só passou por ela mantém o foco onde está).
    LaunchedEffect(temporadasProntas, focoPendenteTemporada, temporadaAtiva) {
        val pendente = focoPendenteTemporada ?: return@LaunchedEffect
        // O usuário foi para outra aba: o pedido de foco morre (senão roubaria o foco quando a temporada chegasse).
        if (pendente != temporadaAtiva) { focoPendenteTemporada = null; return@LaunchedEffect }
        if (pendente in temporadasProntas) {
            withFrameNanos { }
            // Os episódios novos entram antes dos atuais: sem isto a fileira ficaria no meio deles.
            val primeiro = todosEpisodios.indexOfFirst { it.temporada == pendente }
            if (primeiro >= 0) listaEpisodios.scrollToItem(primeiro)
            if (focarAoChegar || focoNoEsqueleto) selecionarTemporada(pendente, true)
            focoNoEsqueleto = false
            // A marca só se gasta no fim: zerá-la antes muda a chave e este efeito cancela a si mesmo no scroll.
            focoPendenteTemporada = null
        }
    }
    fun abrirDetalheEpisodio(ep: Episodio, origem: FocusRequester) {
        ultimoFocoAntesEpDetalhe = origem
        episodioDetalhe = ep
    }

    fun fecharDetalheEpisodioEVoltarFoco() {
        episodioDetalhe = null
        val destino = ultimoFocoAntesEpDetalhe ?: focoPrincipal
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { episodioDetalhe == null }) {
                destino.tentarFocar()
            }
        }
    }

    fun abrirDetalhes(origem: FocusRequester) {
        ultimoFocoAntesDetalhes = origem
        detalhesAbertos = true
    }

    fun fecharDetalhesEVoltarFoco() {
        detalhesAbertos = false
        val destino = ultimoFocoAntesDetalhes ?: focoPrincipal
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { !detalhesAbertos }) {
                destino.tentarFocar()
            }
        }
    }

    fun abrirSinopse() {
        sinopseAberta = true
    }

    fun fecharSinopseEVoltarFoco() {
        sinopseAberta = false
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { !sinopseAberta }) {
                focoSinopse.tentarFocar()
            }
        }
    }

    LaunchedEffect(menuAberto) {
        if (menuAberto) {
            tentarFocarRepetindo(tentativas = 6, continuar = { menuAberto }) {
                focosMenu.getValue(abaAtiva).tentarFocar()
            }
        }
    }

    fun fecharMenuEVoltarFoco() {
        menuAberto = false
        pilulaFocada = false
        val destino = ultimoFocoAntesPilula ?: focoPrincipal
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { !menuAberto }) {
                destino.tentarFocar()
            }
        }
    }

    fun fecharPopupOpcoesEVoltarFoco() {
        popupEpisodio = null
        popupTemporada = null
        val destino = ultimoFocoAntesPopup
        val seqInicio = interacaoFocoSeq
        escopo.launch {
            val voltou = destino != null && tentarFocarRepetindo(
                tentativas = 6,
                continuar = { popupEpisodio == null && popupTemporada == null && interacaoFocoSeq == seqInicio },
            ) {
                destino.tentarFocar()
            }
            if (!voltou && interacaoFocoSeq == seqInicio) {
                val daTemp = todosEpisodios.filter { it.temporada == temporadaAtiva }
                val sobrevivente = daTemp.firstOrNull { it.id == ultimoEpisodioPorTemporada[temporadaAtiva] }
                    ?: daTemp.firstOrNull()
                if (sobrevivente != null) {
                    tentarFocarRepetindo(
                        tentativas = 6,
                        continuar = { popupEpisodio == null && popupTemporada == null && interacaoFocoSeq == seqInicio },
                    ) {
                        registroEpisodios.focar(sobrevivente.id)
                    }
                } else {
                    tentarFocarRepetindo(
                        tentativas = 6,
                        continuar = { popupEpisodio == null && popupTemporada == null && interacaoFocoSeq == seqInicio },
                    ) {
                        focoAbaAtiva.tentarFocar()
                    }
                }
            }
        }
    }

    fun abrirPopupGithub(origem: FocusRequester) {
        ultimoFocoAntesGithub = origem
        popupGithubAberto = true
    }

    fun fecharPopupGithubEVoltarFoco() {
        popupGithubAberto = false
        val destino = ultimoFocoAntesGithub ?: focoRodapeGithub
        val seqInicio = interacaoFocoSeq
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { !popupGithubAberto && interacaoFocoSeq == seqInicio }) {
                destino.tentarFocar()
            }
        }
    }

    fun abrirListas(origem: FocusRequester) {
        ultimoFocoAntesListas = origem
        popupListas = true
    }

    fun fecharListasEVoltarFoco() {
        popupListas = false
        val destino = ultimoFocoAntesListas ?: focoListasBtn
        val seqInicio = interacaoFocoSeq
        escopo.launch {
            tentarFocarRepetindo(tentativas = 6, continuar = { !popupListas && interacaoFocoSeq == seqInicio }) {
                destino.tentarFocar()
            }
        }
    }

    val algumCardAberto = sinopseAberta || detalhesAbertos || episodioDetalhe != null ||
        popupEpisodio != null || popupTemporada != null || popupGithubAberto || popupListas

    BackHandler(enabled = popupListas) {
        fecharListasEVoltarFoco()
    }

    BackHandler(enabled = popupGithubAberto) {
        fecharPopupGithubEVoltarFoco()
    }

    BackHandler(enabled = !popupGithubAberto && (popupEpisodio != null || popupTemporada != null)) {
        fecharPopupOpcoesEVoltarFoco()
    }

    BackHandler(enabled = popupEpisodio == null && popupTemporada == null && episodioDetalhe != null) {
        fecharDetalheEpisodioEVoltarFoco()
    }

    BackHandler(enabled = episodioDetalhe == null && sinopseAberta) {
        fecharSinopseEVoltarFoco()
    }

    BackHandler(enabled = episodioDetalhe == null && !sinopseAberta && detalhesAbertos) {
        fecharDetalhesEVoltarFoco()
    }

    BackHandler(enabled = !algumCardAberto && menuAberto) {
        fecharMenuEVoltarFoco()
    }

    BackHandler(enabled = !algumCardAberto && !menuAberto && pilulaFocada) {
        pilulaFocada = false
        val destino = ultimoFocoAntesPilula ?: focoSinopse
        if (!destino.tentarFocar()) focoPrincipal.tentarFocar()
    }

    BackHandler(enabled = acaoPendenteRetomada != null || !algumCardAberto && !menuAberto && !pilulaFocada && blocoFocado > 0) {
        acaoPendenteRetomada = null
        if (blocoFocado > 0) irParaTopo()
    }

    val aoNavegarBotaoTopo = { _: FocusRequester ->
        Modifier.onPreviewKeyEvent { evento ->
            if (evento.type == KeyEventType.KeyDown) {
                interacaoFocoSeq++
                when (evento.key) {
                    Key.DirectionDown -> {
                        if (retomadaCarregada) irParaEpisodioAlvo()
                        else acaoPendenteRetomada = "baixo"
                        true
                    }
                    Key.DirectionUp -> {
                        acaoPendenteRetomada = null
                        // Sinopse que cabe inteira não recebe foco: o Up vai direto à pílula.
                        if (!focoSinopse.tentarFocar()) {
                            ultimoFocoAntesPilula = focoPrincipal
                            focoPilula.tentarFocar()
                        }
                        true
                    }
                    Key.DirectionLeft, Key.DirectionRight -> {
                        acaoPendenteRetomada = null
                        false
                    }
                    else -> false
                }
            } else {
                false
            }
        }
    }

    // (reduzirMovimento é lido no topo da tela)
    val opacidadeDesfoque by animateFloatAsState(
        targetValue = if (blocoFocado > 0) 1f else 0f,
        animationSpec = tween(if (reduzirMovimento) 0 else 650, easing = CurvaMovimento),
        label = "desfoqueFundoAnime",
    )
    val blurTopoVisivel = ativa && blocoFocado >= 1 && !algumCardAberto
    val alfaBlurTopo by animateFloatAsState(
        targetValue = if (blurTopoVisivel) 1f else 0f,
        animationSpec = tween(if (reduzirMovimento) 0 else 240, easing = CurvaMovimento),
        label = "alfaBlurTopoAnime",
    )

    Chassi(
        abaAtiva = abaAtiva,
        aoEscolherAba = { novaAba ->
            menuAberto = false
            pilulaFocada = false
            detalhesAbertos = false
            sinopseAberta = false
            episodioDetalhe = null
            aoEscolherAba(novaAba)
        },
        menuAberto = menuAberto,
        aoFecharMenu = ::fecharMenuEVoltarFoco,
        focoAbaAtiva = focosMenu.getValue(abaAtiva),
        focoPilula = focoPilula,
        pilulaVisivel = { ativa && !algumCardAberto },
        pilulaFocavel = { !algumCardAberto },
        // Fora do Início a pílula é só a seta de voltar + o ícone do local atual.
        pilulaCompacta = true,
        // R23-1: remove a faixa preta no topo da página do anime; usa blur progressivo abaixo.
        veuTopoVisivel = { false },
        aoFocarPilula = { pilulaFocada = true },
        aoAbrirMenu = {
            pilulaFocada = false
            menuAberto = true
        },
        aoSairPilula = {
            pilulaFocada = false
            val destino = ultimoFocoAntesPilula ?: focoSinopse
            if (!destino.tentarFocar() && !(destino == focoSinopse && focoPrincipal.tentarFocar())) {
                escopo.launch {
                    tentarFocarRepetindo(tentativas = 4) { destino.tentarFocar() }
                }
            }
        },
        // R23-1: faixa de blur progressivo no topo (barata, só 108 dp, desfoque pré-calculado que some para baixo)
        // sempre estável quando há conteúdo rolado por baixo, com o título centralizado por cima.
        tituloTopoSobreVeu = {
            if (a != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(108.dp)
                        .then(if (blurTopoVisivel) Modifier.testTag("anime:topoBlur") else Modifier)
                        .graphicsLayer {
                            alpha = alfaBlurTopo
                            compositingStrategy = CompositingStrategy.Offscreen
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        if (alfaBlurTopo <= 0.005f) return@Canvas
                        val w = size.width.roundToInt().coerceAtLeast(1)
                        val h = size.height.roundToInt().coerceAtLeast(1)
                        val bmp = imagemDesfocada
                        if (bmp != null) {
                            val srcH = (bmp.height * 0.22f).roundToInt().coerceIn(1, bmp.height)
                            drawImage(
                                image = bmp,
                                srcOffset = IntOffset.Zero,
                                srcSize = IntSize(bmp.width, srcH),
                                dstSize = IntSize(w, h),
                                filterQuality = FilterQuality.High,
                            )
                            drawRect(Color(0xFF101116).copy(alpha = 0.32f))
                        } else {
                            drawRect(Cores.fundo.copy(alpha = 0.85f))
                        }
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                0.48f to Color.Black.copy(alpha = 0.86f),
                                0.78f to Color.Black.copy(alpha = 0.34f),
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
                AnimatedVisibility(
                    visible = blurTopoVisivel,
                    enter = fadeIn(tween(if (reduzirMovimento) 0 else 240, easing = CurvaMovimento)),
                    exit = fadeOut(tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 18.dp, start = 160.dp, end = 160.dp),
                ) {
                    Texto(
                        texto = a.titulo,
                        estilo = Textos.tituloDestaque.copy(fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
                        cor = Cores.texto,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("anime:tituloTopo"),
                    )
                }
            }
        },
    ) {
        if (a != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { evento ->
                        if ((abrindoSerieTerminadaPendente || solicitarAberturaSerieTerminada) &&
                            evento.type == KeyEventType.KeyDown && evento.key in setOf(
                                Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.Back,
                            )
                        ) {
                            cancelarAberturaSerieTerminada()
                        }
                        false
                    }
                    .graphicsLayer {
                        val p = entradaPagina.value
                        alpha = p
                        val s = 0.98f + 0.02f * p
                        scaleX = s
                        scaleY = s
                    },
            ) {
                // Fundo em tela cheia: arte nítida no topo dissolvendo para versão pré-desfocada nos episódios+.
                FundoPaginaAnime(
                    imagemTopo = imagemTopo,
                    imagemDesfocada = imagemDesfocada,
                    opacidadeDesfoque = { opacidadeDesfoque },
                    urlCarregada = urlArteCarregada,
                )

                val temRelacionados = relacionados.isNotEmpty()
                val temElenco = a.elenco.isNotEmpty()
                val indiceRelacionados = if (temRelacionados) 2 else -1
                val indiceElenco = when {
                    !temElenco -> -1
                    temRelacionados -> 3
                    else -> 2
                }
                val indiceSobre = 2 + (if (temRelacionados) 1 else 0) + (if (temElenco) 1 else 0)

                @OptIn(ExperimentalFoundationApi::class)
                CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica) {
                    LazyColumn(
                        state = listaVertical,
                        userScrollEnabled = false,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("anime:pagina")
                            .focusProperties { canFocus = !algumCardAberto },
                    ) {
                        // Bloco 0: Topo (altura 476 dp -> com abas 44 dp abaixo, episódios começam em y = 520 dp = 1040 px)
                        item(key = "topo") {
                            TopoAnime(
                                anime = a,
                                episodioAtual = episodioAtual,
                                serieTerminada = retomadaAnime?.terminado == true && episodioAtual == null,
                                aguardandoRetomada = !retomadaCarregada,
                                primeiroEpisodio = episodios.firstOrNull(),
                                naMinhaLista = naMinhaLista,
                                notaSerie = notaSerie,
                                opacidade = 1f - opacidadeDesfoque,
                                focoSinopse = focoSinopse,
                                focoEpisodiosBtn = focoEpisodiosBtn,
                                focoPrincipal = focoPrincipal,
                                focoDetalhesBtn = focoDetalhesBtn,
                                focoListasBtn = focoListasBtn,
                                aoFocarTopo = { id ->
                                    salvarFoco(id)
                                    pilulaFocada = false
                                    ultimoFocoAntesPilula = focoPrincipal
                                    rolarParaBloco(0)
                                },
                                aoSubirParaPilula = {
                                    ultimoFocoAntesPilula = focoSinopse
                                    focoPilula.tentarFocar()
                                },
                                aoNavegarBotaoTopo = aoNavegarBotaoTopo,
                                aoIrEpisodios = ::irParaEpisodioAlvo,
                                aoAbrirPlayer = ::abrirEpisodioPrincipal,
                                aoGuardarAcaoCarregando = { acaoPendenteRetomada = it },
                                aoAbrirSinopse = ::abrirSinopse,
                                aoAbrirDetalhes = ::abrirDetalhes,
                                aoAbrirListas = { abrirListas(focoListasBtn) },
                            )
                        }

                        // Bloco 1: Abas de temporada + Fileira de episódios (estilo Apple TV R09)
                        item(key = "episodios") {
                            val subidaAbasEpisodios by animateDpAsState(
                                targetValue = if (episodioFocadoNaFileira) deslocamentoTituloFileiraDp(115.5f, 1.08f).dp else 0.dp,
                                animationSpec = tweenMov(180),
                                label = "subidaAbasEpisodios",
                            )
                            Column(Modifier.fillMaxWidth()) {
                                // Abas ficam invisíveis no topo (Bloco 0) para os cartões aparecerem em y=1040 px,
                                // e aparecem suavemente ao descer para Episódios.
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        // Com abas, o seletor usa as margens para as setas.
                                        .padding(horizontal = if (temAbas) 0.dp else Formas.margemHorizontal)
                                        .graphicsLayer {
                                            alpha = opacidadeDesfoque
                                            translationY = -subidaAbasEpisodios.toPx()
                                        }
                                        .testTag("titulo:episodios"),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (temAbas) {
                                        SeletorTemporadasDeslizante(
                                            temporadas = temporadas,
                                            temporadaAtiva = temporadaAtiva,
                                            focosAbas = focosAbas,
                                            podeFocar = blocoFocado > 0,
                                            aoSubir = ::irParaTopo,
                                            aoDescer = { irParaEpisodioAlvo(temporadaAtiva) },
                                            aoFocarTemporada = { temp ->
                                                temporadaPelaFileira = false
                                                temporadasRetidas = emptySet()
                                                usuarioMexeuNasAbasNestaVisita = true
                                                salvarFoco("aba:$temp")
                                                pilulaFocada = false
                                                ultimoFocoAntesPilula = focosAbas.getValue(temp)
                                                selecionarTemporada(temp, focarPrimeiroEpisodio = false)
                                            },
                                            aoClicarTemporada = { temp ->
                                                pilulaFocada = false
                                                ultimoFocoAntesPilula = focosAbas.getValue(temp)
                                                selecionarTemporada(temp, focarPrimeiroEpisodio = true)
                                            },
                                            aoSegurarTemporada = { temp ->
                                                ultimoFocoAntesPopup = focosAbas.getValue(temp)
                                                popupTemporada = temp
                                            },
                                        )
                                    } else {
                                        Texto(
                                            texto = "Temporada ${temporadas.firstOrNull() ?: 1}",
                                            estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                            cor = Cores.texto,
                                        )
                                    }
                                }

                                @OptIn(ExperimentalFoundationApi::class)
                                val regraEpisodios = lembrarRegraRolagemFileira()
                                @OptIn(ExperimentalFoundationApi::class)
                                CompositionLocalProvider(LocalBringIntoViewSpec provides regraEpisodios) {
                                    if (temporadaPronta && todosEpisodios.none { it.temporada == temporadaAtiva }) {
                                        Box(
                                            Modifier.fillMaxWidth().height(150.dp).padding(horizontal = Formas.margemHorizontal),
                                            contentAlignment = Alignment.CenterStart,
                                        ) { Texto("Nenhum episódio disponível", Textos.metaDestaque, Cores.texto72) }
                                    } else if (temporadaPronta) {
                                    LazyRow(
                                        state = listaEpisodios,
                                        modifier = Modifier
                                            .semantics { this[ChaveIdsFileiraEpisodios] = todosEpisodios.map { it.id } }
                                            .testTag("episodios:lista")
                                            // Ajustes 5 R2: a fileira não pode subir por cima do texto das temporadas.
                                            .clipToBounds()
                                            .graphicsLayer {
                                                translationX = transicaoTemporadaX.value.dp.toPx()
                                                alpha = transicaoTemporadaAlfa.value * entradaTemporada.value
                                            }
                                            .onFocusChanged {
                                                episodioFocadoNaFileira = it.hasFocus
                                                focoEstavaNaFileiraAntesDaSaida = it.hasFocus
                                            }
                                            .onPreviewKeyEvent { evento ->
                                                val direcao = when (evento.key) {
                                                    Key.DirectionLeft -> -1
                                                    Key.DirectionRight -> 1
                                                    else -> 0
                                                }
                                                if (direcao == 0) return@onPreviewKeyEvent false
                                                if (evento.type == KeyEventType.KeyUp) {
                                                    if (direcaoSegurada == direcao) direcaoSegurada = 0
                                                    movimentoPendente = null
                                                    return@onPreviewKeyEvent false
                                                }
                                                if (evento.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                                direcaoSegurada = direcao
                                                usuarioMexeuNaFileiraNestaVisita = true
                                                val itensDaAtiva = todosEpisodios.filter { it.temporada == temporadaAtiva }
                                                val origemId = ultimoEpisodioPorTemporada[temporadaAtiva]
                                                val naPonta = if (direcao < 0) itensDaAtiva.firstOrNull()?.id else itensDaAtiva.lastOrNull()?.id
                                                val indiceTemporada = temporadas.indexOf(temporadaAtiva)
                                                val candidatasAdjacentes = if (direcao < 0) {
                                                    temporadas.take(indiceTemporada.coerceAtLeast(0)).asReversed()
                                                } else {
                                                    temporadas.drop((indiceTemporada + 1).coerceAtMost(temporadas.size))
                                                }
                                                val adjacente = candidatasAdjacentes.firstOrNull { candidata ->
                                                    candidata !in temporadasProntas || todosEpisodiosDisponiveis.any { it.temporada == candidata }
                                                }
                                                if (origemId == naPonta && adjacente != null && adjacente !in temporadasProntas) {
                                                    movimentoPendente = Triple(adjacente, direcao, origemId!!)
                                                    temporadasRetidas = (temporadasRetidas + adjacente).toSet()
                                                    temporadaPelaFileira = true
                                                    sequenciaMudancaTemporada++
                                                    if (adjacente in temporadasComErro) {
                                                        temporadasComErro = temporadasComErro - adjacente
                                                    }
                                                    carregarTemporada(adjacente)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            .navegacaoHorizontalFileira(
                                                estadoLista = listaEpisodios,
                                                quantidade = todosEpisodios.size,
                                                indiceAtual = {
                                                    val idAtual = ultimoEpisodioPorTemporada[temporadaAtiva] ?: episodioAtual?.id
                                                    todosEpisodios.indexOfFirst { it.id == idAtual }.coerceAtLeast(0)
                                                },
                                                idDoIndice = { todosEpisodios[it].id },
                                                registro = registroEpisodios,
                                            ),
                                        contentPadding = PaddingValues(
                                            start = Formas.margemHorizontal,
                                            end = Formas.margemHorizontal,
                                            // Contorno (6 dp) + escala 1.08 cabem dentro do recorte.
                                            top = 12.dp,
                                            bottom = 14.dp,
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
                                    ) {
                                        itemsIndexed(todosEpisodios, key = { _, ep -> ep.id }) { indice, ep ->
                                            val focoEp = remember(ep.id) { FocusRequester() }
                                            val focoDesc = remember(ep.id) { FocusRequester() }
                                            val descerParaProximaSecao: () -> Unit = {
                                                when {
                                                    temRelacionados -> {
                                                        rolarParaBloco(indiceRelacionados)
                                                        val primeiroId = "a:relacionados:${relacionados.first().id}"
                                                        escopo.launch {
                                                            tentarFocarRepetindo(6) { registroRelacionados.focar(primeiroId) }
                                                        }
                                                    }
                                                    temElenco -> {
                                                        rolarParaBloco(indiceElenco)
                                                        escopo.launch {
                                                            tentarFocarRepetindo(6) { registroElenco.focar("elenco:0") }
                                                        }
                                                    }
                                                    else -> {
                                                        rolarParaBloco(indiceSobre)
                                                        escopo.launch {
                                                            tentarFocarRepetindo(6) { focoSobre.tentarFocar() }
                                                        }
                                                    }
                                                }
                                            }
                                            CartaoEpisodioAppleTV(
                                                episodio = ep.comCurtidas(),
                                                assistido = repoAssistido.estaAssistido(ep.id),
                                                fonteAvaliacaoPadrao = fonteAvaliacaoPadrao,
                                                foco = focoEp,
                                                focoDescricao = focoDesc,
                                                registro = registroEpisodios,
                                                aoSubir = {
                                                    if (temAbas) {
                                                        focoAbaAtiva.tentarFocar()
                                                    } else {
                                                        irParaTopo()
                                                    }
                                                },
                                                aoDescerSecao = descerParaProximaSecao,
                                                aoFocar = {
                                                    salvarFoco("ep:${ep.id}")
                                                    // Focado ~300 ms: pré-carrega o próximo episódio da fileira.
                                                    jobPrecargaEpisodio?.cancel()
                                                    jobPrecargaEpisodio = escopo.launch {
                                                        delay(300)
                                                        val proximo = todosEpisodios.getOrNull(
                                                            todosEpisodios.indexOfFirst { it.id == ep.id } + 1,
                                                        ) ?: return@launch
                                                        val larguraPx = with(densidade) { 205.dp.roundToPx() }
                                                        val alturaPx = with(densidade) { 116.dp.roundToPx() }
                                                        carregador.enqueue(
                                                            ImageRequest.Builder(contexto)
                                                                .data(proximo.miniatura)
                                                                .size(larguraPx, alturaPx)
                                                                .scale(Scale.FILL)
                                                                .build(),
                                                        )
                                                    }
                                                    // Curtidas só do episódio focado, depois de parar nele, com cache.
                                                    jobCurtidas?.cancel()
                                                    if (ep.curtidas == null && ep.id !in CacheTelas.curtidas) {
                                                        jobCurtidas = escopo.launch {
                                                            delay(300)
                                                            try {
                                                                CacheTelas.curtidas[ep.id] = repositorio.avaliacaoEpisodio(ep.id)?.curtidas
                                                            } catch (e: Exception) {
                                                                if (e.cancelamentoDeVerdade()) throw e
                                                                // Sem curtidas agora: tenta de novo no próximo foco.
                                                            }
                                                        }
                                                    }
                                                    pilulaFocada = false
                                                    ultimoFocoAntesPilula = focoEp
                                                    rolarParaBloco(1)
                                                    // R20 B2: ao cruzar a divisa de temporada, a aba ativa troca sozinha.
                                                    if (temporadaAtiva != ep.temporada) {
                                                        acompanharTemporadaDoFoco(ep.temporada)
                                                    }
                                                    ultimoEpisodioPorTemporada = ultimoEpisodioPorTemporada + (ep.temporada to ep.id)
                                                },
                                                aoEsquerda = if (indice == 0) {
                                                    {
                                                        ultimoFocoAntesPilula = focoEp
                                                        menuAberto = true
                                                    }
                                                } else null,
                                                aoClicar = { aoAbrirPlayer(animeId, ep.id) },
                                                aoSegurar = {
                                                    ultimoFocoAntesPopup = focoEp
                                                    popupEpisodio = ep
                                                },
                                                aoAbrirDetalhe = { abrirDetalheEpisodio(ep, focoDesc) },
                                                mostrarMiniatura = !animandoTemporada,
                                            )
                                        }
                                    }
                                    } else {
                                        EpisodiosFaltando(
                                            comErro = temporadaAtiva in temporadasComErro,
                                            foco = focoTentarTemporada,
                                            aoSubir = { focoAbaAtiva.tentarFocar() },
                                            tentando = temporadaAtiva in temporadasTentando && temporadaAtiva in temporadasCarregando,
                                            aoTentar = {
                                                focoPendenteTemporada = temporadaAtiva
                                                temporadasTentando = temporadasTentando + temporadaAtiva
                                                carregarTemporada(temporadaAtiva)
                                            },
                                            comFoco = focoNoEsqueleto,
                                            aoFocoNoAlvo = { focoNoEsqueleto = it },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                            }
                        }

                        // Bloco 2: Relacionados
                        if (temRelacionados) {
                            item(key = "relacionados") {
                                Column(Modifier.fillMaxWidth()) {
                                    FileiraAnime(
                                        fileiraId = "relacionados",
                                        titulo = "Relacionados",
                                        animes = relacionados,
                                        nomesGeneros = nomesGeneros,
                                        registro = registroRelacionados,
                                        navegouPorTecla = { !restaurandoFoco },
                                        estadoLista = listaRelacionados,
                                        aoFocar = { id, itemFoco ->
                                            salvarFoco("rel:$id")
                                            // Focado ~300 ms: pré-carrega o que abrir esse anime vai precisar.
                                            jobPrecargaRelacionado?.cancel()
                                            jobPrecargaRelacionado = escopo.launch {
                                                delay(300)
                                                val relacionado = itemFoco.anime
                                                carregador.enqueue(
                                                    ImageRequest.Builder(contexto)
                                                        .data(relacionado.paisagem)
                                                        .size(larguraTelaPx, alturaTelaPx)
                                                        .build(),
                                                )
                                                val larguraPx = with(densidade) { 130.dp.roundToPx() }
                                                val alturaPx = with(densidade) { 195.dp.roundToPx() }
                                                carregador.enqueue(
                                                    ImageRequest.Builder(contexto)
                                                        .data(relacionado.poster)
                                                        .size(larguraPx, alturaPx)
                                                        .scale(Scale.FILL)
                                                        .build(),
                                                )
                                            }
                                        },
                                        aoFocarNaFileira = {
                                            pilulaFocada = false
                                            rolarParaBloco(indiceRelacionados)
                                        },
                                        aoClicar = { aoAbrirAnime(it.id) },
                                        aoAbrirMenu = {
                                            menuAberto = true
                                        },
                                    )
                                    Spacer(Modifier.height(22.dp))
                                }
                            }
                        }

                        // Bloco 3: Elenco
                        if (temElenco) {
                            item(key = "elenco") {
                                FileiraElenco(
                                    elenco = a.elenco,
                                    registro = registroElenco,
                                    estadoLista = listaElenco,
                                    aoFocarNaFileira = {
                                        pilulaFocada = false
                                        rolarParaBloco(indiceElenco)
                                    },
                                    aoAbrirMenu = { menuAberto = true },
                                )
                                Spacer(Modifier.height(24.dp))
                            }
                        }

                        // Bloco 4: Sobre + R20 B7 Rodapé discreto
                        item(key = "sobre") {
                            SecaoSobreAnime(
                                anime = a,
                                episodios = episodios,
                                totalEpisodios = totalEpisodios,
                                nomesGeneros = nomesGeneros,
                                focoSobre = focoSobre,
                                aoFocar = {
                                    salvarFoco("sobre")
                                    pilulaFocada = false
                                    rolarParaBloco(indiceSobre)
                                },
                                aoAbrirDetalhes = { abrirDetalhes(focoSobre) },
                            )
                            Spacer(Modifier.height(36.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Formas.margemHorizontal)
                                    .testTag("anime:rodape"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Texto(
                                    texto = "KrunchyTV v${BuildConfig.VERSION_NAME} · Projeto independente, sem vínculo com a Crunchyroll. Crunchyroll é marca de seus respectivos donos. Mantido por LimaEdu-7x.",
                                    estilo = Textos.metaDestaque.copy(fontSize = 10.sp, lineHeight = 14.sp),
                                    cor = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.weight(1f).padding(end = 16.dp),
                                )
                                BotaoGitHubMantenedor(
                                    foco = focoRodapeGithub,
                                    tag = "anime:rodape:github",
                                    aoFocar = {
                                        salvarFoco("github")
                                        pilulaFocada = false
                                        rolarParaBloco(indiceSobre)
                                    },
                                    aoSubir = { focoSobre.tentarFocar() },
                                    aoDescer = {},
                                    aoEsquerda = { focoSobre.tentarFocar() },
                                    aoClicar = { abrirPopupGithub(focoRodapeGithub) },
                                )
                            }
                            Spacer(Modifier.height(120.dp))
                        }
                    }
                }

                // R20 B4: Card próprio de detalhe do episódio (curtidas + todas as avaliações).
                val epDet = episodioDetalhe
                if (epDet != null) {
                    CardDetalheEpisodio(
                        anime = a,
                        episodio = epDet.comCurtidas(),
                        imagemDesfocada = imagemDesfocada,
                        foco = focoCardEpisodio,
                        aoFechar = ::fecharDetalheEpisodioEVoltarFoco,
                    )
                }

                // R18-3: Card próprio de descrição/sinopse do anime (separado de PainelDetalhesAnime).
                if (sinopseAberta) {
                    CardSinopseAnime(
                        anime = a,
                        primeiroEpisodio = episodios.firstOrNull(),
                        imagemDesfocada = imagemDesfocada,
                        foco = focoCardSinopse,
                        aoFechar = ::fecharSinopseEVoltarFoco,
                    )
                }

                // Painel de detalhes em vidro sobreposto.
                if (detalhesAbertos) {
                    PainelDetalhesAnime(
                        anime = a,
                        episodios = episodios,
                        totalEpisodios = totalEpisodios,
                        nomesGeneros = nomesGeneros,
                        imagemDesfocada = imagemDesfocada,
                        foco = focoPainelDetalhes,
                        buscarNomeOriginal = { id, titulo, ano -> repositorio.nomeOriginal(id, titulo, ano) },
                        aoFechar = ::fecharDetalhesEVoltarFoco,
                    )
                }

                // R21 A5: Popup de vidro ao segurar OK (600 ms) num episódio.
                val epPopup = popupEpisodio
                if (epPopup != null) {
                    val jaAssistido = repoAssistido.estaAssistido(epPopup.id)
                    val rotuloAcao = if (jaAssistido) "Marcar como não assistido" else "Marcar como assistido"
                    PopupOpcoesVidro(
                        titulo = "T${epPopup.temporada} E${epPopup.numero} · ${epPopup.titulo}",
                        subtitulo = a.titulo,
                        opcoes = listOf(
                            OpcaoPopupVidro(
                                id = "alternarAssistido",
                                rotulo = rotuloAcao,
                                aoSelecionar = {
                                    val novoEstado = !jaAssistido
                                    repoAssistido.marcarEpisodioAssistido(epPopup.id, novoEstado)
                                    fecharPopupOpcoesEVoltarFoco()
                                    mostrarAviso(
                                        if (novoEstado) "Episódio marcado como assistido"
                                        else "Episódio marcado como não assistido",
                                    )
                                },
                            ),
                            OpcaoPopupVidro(
                                id = "fechar",
                                rotulo = "Fechar",
                                aoSelecionar = ::fecharPopupOpcoesEVoltarFoco,
                            ),
                        ),
                        focoInicial = focoPopupOpcoes,
                        aoFechar = ::fecharPopupOpcoesEVoltarFoco,
                        tagPopup = "popup:episodio",
                    )
                }

                // R21 A5: Popup de vidro ao segurar OK (600 ms) numa aba de temporada.
                val tempPopup = popupTemporada
                if (tempPopup != null) {
                    val epsDaTemporada = todosEpisodios.filter { it.temporada == tempPopup }
                    val tempJaAssistida = repoAssistido.temporadaAssistida(epsDaTemporada)
                    val rotuloAcao = if (tempJaAssistida) {
                        "Marcar temporada como não assistida"
                    } else {
                        "Marcar temporada como assistida"
                    }
                    PopupOpcoesVidro(
                        titulo = "Temporada $tempPopup",
                        subtitulo = "${epsDaTemporada.size} episódios · ${a.titulo}",
                        opcoes = listOf(
                            OpcaoPopupVidro(
                                id = "alternarTemporada",
                                rotulo = rotuloAcao,
                                aoSelecionar = {
                                    val novoEstado = !tempJaAssistida
                                    repoAssistido.marcarTemporadaAssistida(epsDaTemporada, novoEstado)
                                    fecharPopupOpcoesEVoltarFoco()
                                    mostrarAviso(
                                        if (novoEstado) "Temporada $tempPopup marcada como assistida"
                                        else "Temporada $tempPopup marcada como não assistida",
                                    )
                                },
                            ),
                            OpcaoPopupVidro(
                                id = "fechar",
                                rotulo = "Fechar",
                                aoSelecionar = ::fecharPopupOpcoesEVoltarFoco,
                            ),
                        ),
                        focoInicial = focoPopupOpcoes,
                        aoFechar = ::fecharPopupOpcoesEVoltarFoco,
                        tagPopup = "popup:temporada",
                    )
                }

                if (popupGithubAberto) {
                    PopupGitHubMantenedor(
                        focoInicial = focoPopupGithub,
                        aoFechar = ::fecharPopupGithubEVoltarFoco,
                    )
                }

                if (popupListas) {
                    PainelAdicionarALista(
                        repositorio = repositorio,
                        animeId = animeId,
                        tituloAnime = a.titulo,
                        aoFechar = ::fecharListasEVoltarFoco,
                        aoMudou = { naMinhaLista = it },
                        aoAviso = ::mostrarAviso,
                    )
                }

                // R21 A6/A5: Componente único de aviso (Sonner -> AvisoToastTV).
                AvisoToastTV(
                    mensagem = avisoToast,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp),
                )
            }
        }
        when {
            carregando -> CarregandoAnime(focoCarregando)
            erro != null -> ErroTelaComFoco(erro!!, foco = focoErro, aoTentar = { tentativa++ })
        }
    }
}

@Composable
private fun FundoPaginaAnime(
    imagemTopo: ImageBitmap?,
    imagemDesfocada: ImageBitmap?,
    opacidadeDesfoque: () -> Float,
    urlCarregada: String,
) {
    Canvas(
        Modifier
            .fillMaxSize()
            .testTag("anime:arte")
            .semantics { this[ChaveArteDestaque] = urlCarregada },
    ) {
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (w <= 0 || h <= 0) return@Canvas
        val dst = IntSize(w, h)
        val alfa = opacidadeDesfoque().coerceIn(0f, 1f)
        if (alfa < 0.995f || imagemDesfocada == null) {
            if (imagemTopo != null) {
                drawImage(image = imagemTopo, dstSize = dst)
            } else {
                drawRect(Cores.fundo, size = size)
            }
        }
        if (alfa > 0.005f) {
            if (imagemDesfocada != null) {
                drawImage(
                    image = imagemDesfocada,
                    dstSize = dst,
                    alpha = alfa,
                    filterQuality = FilterQuality.High,
                )
            } else {
                drawRect(Cores.fundo.copy(alpha = alfa), size = size)
            }
            // Ajustes 3: ao descer para os episódios, escurece um pouco o fundo (transição suave).
            drawRect(Color.Black.copy(alpha = alfa * 0.35f), size = size)
        }
    }
}

@Composable
private fun TopoAnime(
    anime: Anime,
    episodioAtual: Episodio?,
    serieTerminada: Boolean,
    aguardandoRetomada: Boolean,
    primeiroEpisodio: Episodio?,
    naMinhaLista: Boolean,
    notaSerie: NotaSerie?,
    opacidade: Float,
    focoSinopse: FocusRequester,
    focoEpisodiosBtn: FocusRequester,
    focoPrincipal: FocusRequester,
    focoDetalhesBtn: FocusRequester,
    focoListasBtn: FocusRequester,
    aoFocarTopo: (String) -> Unit,
    aoSubirParaPilula: () -> Unit,
    aoNavegarBotaoTopo: (FocusRequester) -> Modifier,
    aoIrEpisodios: () -> Unit,
    aoAbrirPlayer: () -> Unit,
    aoGuardarAcaoCarregando: (String?) -> Unit,
    aoAbrirSinopse: () -> Unit,
    aoAbrirDetalhes: (FocusRequester) -> Unit,
    aoAbrirListas: () -> Unit,
) {
    // Altura 476 dp: botões em y=426..459 dp (852..918 px), linha de dados em y=394 dp (789 px),
    // sinopse em y=326 dp (653 px), e com as abas (44 dp) os episódios começam em y=520 dp (1040 px).
    Box(
        Modifier
            .fillMaxWidth()
            .height(476.dp)
            .graphicsLayer { alpha = opacidade.coerceIn(0f, 1f) }
            .padding(start = Formas.margemHorizontal, end = Formas.margemHorizontal, bottom = 17.dp),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
        ) {
            var tamanhoTitulo by remember(anime.id) { mutableStateOf(Textos.tituloAnime.fontSize) }
            // Título cortado por nós (sem o espaço antes das reticências que o Compose deixa); null = cabe inteiro.
            var tituloCortado by remember(anime.id, tamanhoTitulo) { mutableStateOf<String?>(null) }
            Texto(
                texto = tituloCortado ?: anime.titulo,
                // Mesma largura do título do Início, com quebra equilibrada (não deixa uma palavra sozinha na 2ª linha).
                estilo = Textos.tituloAnime.copy(fontSize = tamanhoTitulo, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                cor = Cores.texto,
                modifier = Modifier.widthIn(max = 360.dp),
                maxLinhas = 2,
                overflow = TextOverflow.Clip,
                aoMedir = { resultado ->
                    if (resultado.hasVisualOverflow) {
                        if (tamanhoTitulo > 28.sp) {
                            tamanhoTitulo = 28.sp
                        } else if (tituloCortado == null) {
                            val fim = resultado.getLineEnd(resultado.lineCount - 1, visibleEnd = true)
                            tituloCortado = anime.titulo.substring(0, fim).trimEnd(' ', ',', ':', ';', '-') + "…"
                        }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))

            // Sinopse focável (872x118 px = 436x59 dp, 3 linhas, com "MAIS" no fim; OK abre CardSinopseAnime).
            SinopseFocavelTopo(
                sinopse = anime.sinopse,
                foco = focoSinopse,
                aoFocar = { aoFocarTopo("sinopse") },
                aoSubir = aoSubirParaPilula,
                aoDescer = { focoPrincipal.tentarFocar() },
                aoClicar = aoAbrirSinopse,
            )

            Spacer(Modifier.height(9.dp))

            // Linha de dados (y ≈ 394 dp = 789 px, altura ~16 dp = 31 px).
            LinhaDadosAnime(
                anime = anime,
                primeiroEpisodio = primeiroEpisodio,
                notaSerie = notaSerie,
            )

            Spacer(Modifier.height(16.dp))

            // Botões (y ≈ 426 dp = 852 px, altura 33 dp = 66 px).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotaoTV(
                    texto = "Episódios",
                    aoClicar = aoIrEpisodios,
                    foco = focoEpisodiosBtn,
                    testTag = "botao:episodios",
                    aoFocar = { aoFocarTopo("episodios") },
                    larguraMinima = 124.dp,
                    altura = 33.dp,
                    modifier = aoNavegarBotaoTopo(focoEpisodiosBtn),
                )
                val visto = lembrarVisto(anime)
                val textoPrincipal = if (aguardandoRetomada) {
                    "Carregando…"
                } else {
                    when (visto) {
                        Visto.EM_DIA -> "Em dia"
                        Visto.COMPLETO -> "Completo"
                        null -> if (serieTerminada) {
                            "Assistir do in\u00EDcio"
                        } else if (episodioAtual != null && episodioAtual.progressoSeg > 0) {
                            "Continuar T${episodioAtual.temporada} E${episodioAtual.numero}"
                        } else {
                            "Assistir T${episodioAtual?.temporada ?: 1} E${episodioAtual?.numero ?: 1}"
                        }
                    }
                }
                BotaoTV(
                    texto = textoPrincipal,
                    aoClicar = aoAbrirPlayer,
                    foco = focoPrincipal,
                    testTag = "botao:principal",
                    aoFocar = { aoFocarTopo("principal") },
                    larguraMinima = 210.dp,
                    altura = 33.dp,
                    modifier = aoNavegarBotaoTopo(focoPrincipal).onPreviewKeyEvent { evento ->
                        if (!aguardandoRetomada || evento.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (evento.key) {
                            Key.DirectionDown -> { aoGuardarAcaoCarregando("baixo"); true }
                            Key.DirectionCenter, Key.Enter -> { aoGuardarAcaoCarregando("ok"); true }
                            Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight, Key.Back -> {
                                aoGuardarAcaoCarregando(null)
                                false
                            }
                            else -> false
                        }
                    },
                )
                BotaoCircularTV(
                    aoClicar = aoAbrirListas,
                    foco = focoListasBtn,
                    testTag = "botao:adicionarLista",
                    aoFocar = { aoFocarTopo("listas") },
                    tamanho = 33.dp,
                    modifier = aoNavegarBotaoTopo(focoListasBtn),
                ) { cor ->
                    // "+" vira "✓" (crossfade) quando o anime está em alguma lista.
                    IconeMinhaListaAnimado(naLista = naMinhaLista, cor = cor)
                }
                BotaoCircularTV(
                    aoClicar = { aoAbrirDetalhes(focoDetalhesBtn) },
                    foco = focoDetalhesBtn,
                    testTag = "botao:detalhes",
                    aoFocar = { aoFocarTopo("detalhes") },
                    tamanho = 33.dp,
                    modifier = aoNavegarBotaoTopo(focoDetalhesBtn),
                ) { cor ->
                    IconeInfo(cor)
                }
            }
        }

        // Elenco principal à direita (<= 190 dp), se houver dado.
        val nomesElenco = remember(anime.elenco) {
            anime.elenco.take(3).map { it.dublador?.takeIf(String::isNotBlank) ?: it.personagem }
        }
        if (nomesElenco.isNotEmpty()) {
            val textoElenco = buildAnnotatedString {
                withStyle(SpanStyle(color = Cores.texto72, fontWeight = FontWeight.Normal)) {
                    append("Com ")
                }
                withStyle(SpanStyle(color = Cores.texto, fontWeight = FontWeight.SemiBold)) {
                    append(nomesElenco.joinToString(", "))
                }
            }
            androidx.tv.material3.Text(
                text = textoElenco,
                style = Textos.metaDestaque.copy(fontSize = 12.sp, lineHeight = 16.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp)
                    .widthIn(max = 190.dp),
            )
        }
    }
}

/** O texto inteiro cabe em [linhas] linhas dessa largura? Medido antes de desenhar, sem piscar o "MAIS". */
@Composable
private fun cabeEmLinhas(texto: String, estilo: TextStyle, largura: Dp, linhas: Int): Boolean {
    val medidor = rememberTextMeasurer()
    val larguraPx = with(LocalDensity.current) { largura.roundToPx() }
    return remember(texto, estilo, larguraPx, linhas) {
        !medidor.measure(
            texto,
            estilo,
            overflow = TextOverflow.Ellipsis,
            maxLines = linhas,
            constraints = Constraints(maxWidth = larguraPx),
        ).hasVisualOverflow
    }
}

@Composable
private fun SinopseFocavelTopo(
    sinopse: String,
    foco: FocusRequester,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    var linhasMedias by remember(sinopse) { mutableIntStateOf(0) }
    // R21 A1: realce e contorno desenhados por fora em drawBehind com folga negativa e fade,
    // sem alterar padding, largura, tamanho de fonte ou quebras de linha ao focar.
    val alfaFocoState = animateFloatAsState(
        targetValue = if (focado) 1f else 0f,
        animationSpec = tweenMov(180),
        label = "alfaFocoSinopse",
    )
    val estiloSinopse = Textos.sinopseDestaque.copy(fontSize = 13.5.sp, lineHeight = 18.sp)
    val cabe = cabeEmLinhas(sinopse, estiloSinopse, 436.dp, 3)
    Box(
        Modifier
            .width(436.dp)
            .height(59.dp)
            .drawBehind {
                val alfa = alfaFocoState.value
                if (alfa > 0.005f) {
                    val folgaH = 10.dp.toPx()
                    val folgaV = 6.dp.toPx()
                    val raio = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                    val topLeft = Offset(-folgaH, -folgaV)
                    val tam = Size(size.width + folgaH * 2f, size.height + folgaV * 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.16f * alfa),
                        topLeft = topLeft,
                        size = tam,
                        cornerRadius = raio,
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.85f * alfa),
                        topLeft = topLeft,
                        size = tam,
                        cornerRadius = raio,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
            .testTag("anime:sinopse")
            .focusRequester(foco)
            .focusProperties { canFocus = !cabe }
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> {
                            aoSubir()
                            true
                        }
                        Key.DirectionDown -> {
                            aoDescer()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .focusable()
            .aoConfirmar(aoClicar),
    ) {
        val textoComMais = remember(sinopse, cabe) {
            val limite = 168
            val corpo = if (cabe) {
                sinopse
            } else if (sinopse.length > limite) {
                sinopse.take(limite).substringBeforeLast(' ').trimEnd('.', ',', ';', ' ') + "… "
            } else {
                "$sinopse "
            }
            buildAnnotatedString {
                withStyle(SpanStyle(color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Normal)) {
                    append(corpo)
                }
                if (!cabe) {
                    withStyle(SpanStyle(color = Cores.texto, fontWeight = FontWeight.Bold)) {
                        append("MAIS")
                    }
                }
            }
        }
        androidx.tv.material3.Text(
            text = textoComMais,
            style = estiloSinopse,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { resultado -> linhasMedias = resultado.lineCount },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("anime:sinopse:texto")
                .semantics { this[ChaveLinhasSinopse] = linhasMedias },
        )
    }
}

@Composable
private fun LinhaDadosAnime(
    anime: Anime,
    primeiroEpisodio: Episodio?,
    notaSerie: NotaSerie? = null,
    modifier: Modifier = Modifier,
) {
    val reduzirMovimento = LocalReduzirMovimento.current
    val dataTexto = remember(primeiroEpisodio?.lancamento, anime.ano) {
        formatarDataBR(primeiroEpisodio?.lancamento) ?: anime.ano.takeIf { it > 0 }?.toString()
    }
    val duracaoTexto = remember(primeiroEpisodio?.duracaoSeg) {
        val seg = primeiroEpisodio?.duracaoSeg ?: 1440
        formatarDuracaoCurta(seg)
    }
    Row(
        modifier = modifier.height(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (dataTexto != null) {
            Texto(
                texto = dataTexto,
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                cor = Color.White.copy(alpha = 0.78f),
            )
            Texto(
                texto = "·",
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                cor = Color.White.copy(alpha = 0.55f),
            )
        }
        Texto(
            texto = duracaoTexto,
            estilo = Textos.metaDestaque.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            cor = Color.White.copy(alpha = 0.78f),
        )
        Spacer(Modifier.width(3.dp))
        androidx.compose.animation.AnimatedVisibility(
            visible = anime.dublagemPtBrVerificada == true,
            enter = fadeIn(tweenMov(180, reduzirMovimento)),
            exit = fadeOut(tweenMov(120, reduzirMovimento)),
        ) {
            SeloContornoPequeno("Dublado", Modifier.testTag("anime:selo:dublado"))
        }
        if (anime.legendas.any(::idiomaPtBr)) {
            SeloContornoPequeno("Legendado", Modifier.testTag("anime:selo:legendado"))
        }
        SeloContornoPequeno("A${anime.classificacao}")
        // Maior que a linha de 16 dp: centrado e sem cortar (unbounded).
        SeloVisto(
            lembrarVisto(anime),
            Modifier.wrapContentHeight(align = Alignment.CenterVertically, unbounded = true),
            compacto = false,
        )
        if (notaSerie != null && notaSerie.total > 0) {
            Spacer(Modifier.width(3.dp))
            Texto(
                texto = "★ Crunchyroll " + String.format("%.1f", notaSerie.media).replace('.', ',') +
                    " (" + formatarCompactoBR(notaSerie.total) + ")",
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                cor = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.testTag("anime:notaSerie"),
            )
        }
    }
}

@Composable
private fun SeloContornoPequeno(texto: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(14.dp)
            .border(0.8.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = texto,
            estilo = Textos.metaDestaque.copy(
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            cor = Color.White.copy(alpha = 0.85f),
        )
    }
}

/** Ajusta só o texto informativo; anime.audios continua intacto para o player. */
internal fun idiomasAudioParaExibicao(anime: Anime, dublagemPtBrVerificada: Boolean?): List<String> {
    if (dublagemPtBrVerificada != false) return anime.audios
    return anime.audios.map { idioma ->
        if (idiomaPtBr(idioma)) "Português (Brasil), em alguns episódios" else idioma
    }
}

private fun idiomaPtBr(idioma: String): Boolean =
    idioma.equals("pt-BR", ignoreCase = true) || idioma.equals("Português (Brasil)", ignoreCase = true)

private fun Episodio.comCurtidas(): Episodio =
    if (curtidas != null) this else copy(curtidas = CacheTelas.curtidas[id])

/**
 * R20 B3: Seletor de temporadas com transição deslizante (220 ms) tanto para o fundo claro da aba
 * ativa quanto para o contorno branco de foco (3 dp com folga 3 dp).
 */
@Composable
private fun SeletorTemporadasDeslizante(
    temporadas: List<Int>,
    temporadaAtiva: Int,
    focosAbas: Map<Int, FocusRequester>,
    podeFocar: Boolean,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoFocarTemporada: (Int) -> Unit,
    aoClicarTemporada: (Int) -> Unit,
    aoSegurarTemporada: (Int) -> Unit,
) {
    val densidade = LocalDensity.current
    val scrollAbas = rememberScrollState()
    val posicoesAbas = remember(temporadas) { mutableStateMapOf<Int, Float>() }
    val largurasAbas = remember(temporadas) { mutableStateMapOf<Int, Float>() }
    var larguraViewport by remember { mutableIntStateOf(0) }
    var posicionouInicial by remember(temporadas) { mutableStateOf(false) }
    val posicoesX = posicoesAbas
    val larguras = largurasAbas
    val reduzirMovimento = LocalReduzirMovimento.current
    var temporadaFocada by remember { mutableStateOf<Int?>(null) }

    val alvoScrollTemp = temporadaFocada ?: temporadaAtiva
    val xScrollAlvo = posicoesX[alvoScrollTemp]
    val wScrollAlvo = larguras[alvoScrollTemp]
    LaunchedEffect(alvoScrollTemp, larguraViewport, xScrollAlvo, wScrollAlvo) {
        val x = xScrollAlvo ?: return@LaunchedEffect
        val w = wScrollAlvo ?: return@LaunchedEffect
        if (larguraViewport <= 0 || w <= 0f) return@LaunchedEffect
        // A temporada alvo fica no centro da barra; nas pontas o coerceIn a encosta na borda.
        val margemAbaPx = with(densidade) { 6.dp.toPx() } // padding do contêiner das abas
        val destino = ((x + margemAbaPx + w / 2f) - larguraViewport / 2f).roundToInt().coerceIn(0, scrollAbas.maxValue)
        val primeiraVez = !posicionouInicial
        posicionouInicial = true
        if (destino != scrollAbas.value) {
            if (primeiraVez) {
                scrollAbas.scrollTo(destino)
            } else {
                scrollAbas.animateScrollTo(destino, tweenMov(220, reduzirMovimento))
            }
        }
    }

    val xAtivaAlvo = posicoesX[temporadaAtiva] ?: 0f
    val wAtivaAlvo = larguras[temporadaAtiva] ?: 0f
    val xAtiva by animateFloatAsState(
        targetValue = xAtivaAlvo,
        animationSpec = tweenMov(220),
        label = "xFundoTempAtiva",
    )
    val wAtiva by animateFloatAsState(
        targetValue = wAtivaAlvo,
        animationSpec = tweenMov(220),
        label = "wFundoTempAtiva",
    )

    val tempContorno = temporadaFocada ?: temporadaAtiva
    val xFocoAlvo = posicoesX[tempContorno] ?: xAtivaAlvo
    val wFocoAlvo = larguras[tempContorno] ?: wAtivaAlvo
    val xFoco by animateFloatAsState(
        targetValue = xFocoAlvo,
        animationSpec = tweenMov(220),
        label = "xContornoTempFoco",
    )
    val wFoco by animateFloatAsState(
        targetValue = wFocoAlvo,
        animationSpec = tweenMov(220),
        label = "wContornoTempFoco",
    )
    val alfaContorno by animateFloatAsState(
        targetValue = if (temporadaFocada != null) 1f else 0f,
        animationSpec = tweenMov(150),
        label = "alfaContornoTemp",
    )

    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .onSizeChanged { larguraViewport = it.width }
                .testTag("temporadas:janela")
                // Temporada cortada na borda some num degradê curto (sem buraco antes do chevron).
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val fade = 40.dp.toPx().coerceAtMost(size.width / 2f)
                    if (scrollAbas.value > 0) {
                        drawRect(
                            brush = Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, endX = fade),
                            size = Size(fade, size.height),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                        )
                    }
                    if (scrollAbas.value < scrollAbas.maxValue) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0f to Color.Black, 1f to Color.Transparent,
                                startX = size.width - fade, endX = size.width,
                            ),
                            topLeft = Offset(size.width - fade, 0f),
                            size = Size(fade, size.height),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                        )
                    }
                }
                .horizontalScroll(scrollAbas),
        ) {
        Box(
            Modifier
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .height(28.dp)
                .drawBehind {
                    val h = size.height
                    // Fundo claro deslizante da aba ativa (selecionada).
                    if (wAtiva > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.85f),
                            topLeft = Offset(xAtiva, 0f),
                            size = Size(wAtiva, h),
                            cornerRadius = CornerRadius(h / 2f, h / 2f),
                        )
                    }
                    // Contorno branco deslizante (3 dp, folga 3 dp) da aba focada.
                    if (alfaContorno > 0.005f && wFoco > 0f) {
                        val espessura = 3.dp.toPx()
                        val folga = 3.dp.toPx()
                        val desloc = folga + espessura / 2f
                        val raioExt = h / 2f + desloc
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(xFoco - desloc, -desloc),
                            size = Size(wFoco + desloc * 2f, h + desloc * 2f),
                            cornerRadius = CornerRadius(raioExt, raioExt),
                            alpha = alfaContorno,
                            style = Stroke(width = espessura),
                        )
                    }
                },
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                temporadas.forEach { temporada ->
                    val rotulo = "Temporada $temporada"
                    val estaAtiva = temporada == temporadaAtiva
                    val corTexto by animateColorAsState(
                        targetValue = if (estaAtiva) Color(0xFF1C1C1E) else Color.White.copy(alpha = 0.65f),
                        animationSpec = tweenMov(180),
                        label = "textoAbaTemp$temporada",
                    )
                    Box(
                        Modifier
                            .height(28.dp)
                            .onGloballyPositioned { coords ->
                                posicoesX[temporada] = coords.positionInParent().x
                                larguras[temporada] = coords.size.width.toFloat()
                            }
                            .testTag("temporada:$rotulo")
                            .semantics { selected = estaAtiva }
                            .focusRequester(focosAbas.getValue(temporada))
                            .focusProperties { canFocus = podeFocar }
                            .onPreviewKeyEvent { evento ->
                                if (evento.type == KeyEventType.KeyDown) {
                                    when (evento.key) {
                                        Key.DirectionUp -> {
                                            aoSubir()
                                            true
                                        }
                                        Key.DirectionDown -> {
                                            aoDescer()
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            }
                            .aoConfirmarOuSegurar(
                                aoCurto = { aoClicarTemporada(temporada) },
                                aoLongo = { aoSegurarTemporada(temporada) },
                            )
                            .onFocusChanged { estado ->
                                if (estado.isFocused) {
                                    temporadaFocada = temporada
                                    aoFocarTemporada(temporada)
                                } else if (temporadaFocada == temporada) {
                                    temporadaFocada = null
                                }
                            }
                            .clip(CircleShape)
                            .focusable()
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Texto(
                            texto = rotulo,
                            estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            cor = corTexto,
                        )
                    }
                }
            }
        }
        }
        // Setas nas margens quando há temporada fora da janela, sem contagem.
        val haAntes by remember { derivedStateOf { scrollAbas.value > 0 } }
        val haDepois by remember { derivedStateOf { scrollAbas.value < scrollAbas.maxValue } }
        val corSeta = Color.White.copy(alpha = 0.85f)
        if (haAntes) {
            IconeChevronDireita(
                corSeta,
                Modifier.align(Alignment.CenterStart).padding(start = 12.dp).size(18.dp)
                    .rotate(180f).testTag("temporadas:menos"),
            )
        }
        if (haDepois) {
            IconeChevronDireita(
                corSeta,
                Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(18.dp).testTag("temporadas:mais"),
            )
        }
    }
}

@Composable
internal fun IconeChevronDireita(cor: Color, modifier: Modifier = Modifier) {
    // Chevron do Material Symbols "chevron_right" (Apache 2.0, https://fonts.google.com/icons).
    Canvas(modifier) {
        val s = size.minDimension / 24f
        val caminho = Path().apply {
            moveTo(10f * s, 6f * s)
            lineTo(8.59f * s, 7.41f * s)
            lineTo(13.17f * s, 12f * s)
            lineTo(8.59f * s, 16.59f * s)
            lineTo(10f * s, 18f * s)
            lineTo(16f * s, 12f * s)
            close()
        }
        drawPath(caminho, cor)
    }
}

/** R21b-3: só a nota da fonte escolhida; nunca mostra a de outra no lugar. */
internal fun selecionarAvaliacaoPrincipal(
    avaliacoes: List<dev.krunchytv.tv.dados.Avaliacao>,
    fontePreferida: String,
): dev.krunchytv.tv.dados.Avaliacao? = avaliacoes.firstOrNull { it.fonte == fontePreferida }

@Composable
private fun CartaoEpisodioAppleTV(
    episodio: Episodio,
    assistido: Boolean,
    fonteAvaliacaoPadrao: String,
    foco: FocusRequester,
    focoDescricao: FocusRequester,
    registro: RegistroFoco,
    aoSubir: () -> Unit,
    aoDescerSecao: () -> Unit,
    aoFocar: () -> Unit,
    aoEsquerda: (() -> Unit)?,
    aoClicar: () -> Unit,
    aoSegurar: () -> Unit,
    aoAbrirDetalhe: () -> Unit,
    mostrarMiniatura: Boolean = true,
) {
    var miniaturaFocada by remember { mutableStateOf(false) }
    var descricaoFocada by remember { mutableStateOf(false) }
    val focado = miniaturaFocada || descricaoFocada
    var imagemCarregada by remember(episodio.miniatura) { mutableStateOf(false) }

    DisposableEffect(episodio.id) {
        registro.registrar(episodio.id, foco)
        onDispose { registro.remover(episodio.id, foco) }
    }

    val escalaState = animateFloatAsState(
        targetValue = if (miniaturaFocada) 1.08f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaEp",
    )
    val alfaContornoState = animateFloatAsState(
        targetValue = if (miniaturaFocada) 1f else 0f,
        animationSpec = tweenMov(150),
        label = "contornoEp",
    )
    val alfaTextoState = animateFloatAsState(
        targetValue = if (focado) 1f else 0.65f,
        animationSpec = tweenMov(180),
        label = "alfaTextoEp",
    )
    val alfaSombraState = animateFloatAsState(
        targetValue = if (miniaturaFocada) 0.62f else 0.42f,
        animationSpec = tweenMov(180),
        label = "alfaSombraEp",
    )
    val offsetYSombraState = animateDpAsState(
        targetValue = if (miniaturaFocada) 12.dp else 6.dp,
        animationSpec = tweenMov(180),
        label = "offsetYSombraEp",
    )
    val forma = RoundedCornerShape(8.dp)
    val duracaoMin = (episodio.duracaoSeg / 60).coerceAtLeast(1)
    val fracaoProgresso = if (episodio.duracaoSeg > 0 && episodio.progressoSeg > 0) {
        (episodio.progressoSeg.toFloat() / episodio.duracaoSeg).coerceIn(0.02f, 1f)
    } else 0f
    val dataFormatada = remember(episodio.lancamento) { formatarDataBR(episodio.lancamento) }
    val avaliacaoPrincipal = remember(episodio.avaliacoes, fonteAvaliacaoPadrao) {
        selecionarAvaliacaoPrincipal(episodio.avaliacoes, fonteAvaliacaoPadrao)
    }

    Column(
        Modifier
            .width(205.dp)
            .zIndex(if (focado) 2f else 0f),
    ) {
        // Miniatura 16:9 (410x231 px = 205x115.5 dp): OK abre Player; Baixo vai para descrição do episódio.
        Box(
            Modifier
                .width(205.dp)
                .height(115.5.dp)
                .testTag("ep:${episodio.id}")
                .focusRequester(foco)
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> {
                                aoSubir()
                                true
                            }
                            Key.DirectionDown -> {
                                focoDescricao.tentarFocar()
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .then(if (aoEsquerda != null) Modifier.aoEsquerda(aoEsquerda) else Modifier)
                .aoConfirmarOuSegurar(
                    aoCurto = aoClicar,
                    aoLongo = aoSegurar,
                )
                .onFocusChanged {
                    miniaturaFocada = it.isFocused
                    if (it.isFocused) aoFocar()
                }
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
                            raioPx = 8.dp.toPx().roundToInt(),
                            blurPx = 18.dp.toPx().roundToInt(),
                        )
                        val offsetYPx = offsetYSombraState.value.toPx().roundToInt()
                        drawImage(
                            image = sombra.bitmap,
                            dstOffset = IntOffset(-sombra.margemPx, -sombra.margemPx + offsetYPx),
                            dstSize = IntSize(sombra.dstLarguraPx, sombra.dstAlturaPx),
                            alpha = alfaSombraState.value,
                        )
                    }
                    desenharContornoSelecao(alfaContornoState.value, 8.dp.toPx())
                }
                .clip(forma)
                .background(Color(0xFF26272E))
                .focusable(),
        ) {
            if (mostrarMiniatura) {
                AsyncImage(
                    model = episodio.miniatura,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { imagemCarregada = true },
                    onError = { imagemCarregada = false },
                    modifier = Modifier.fillMaxSize(),
                )
                if (!imagemCarregada) {
                    BlocoEsqueleto(Modifier.fillMaxSize(), raio = 8.dp)
                }
            } else {
                // Durante a troca de temporada: placeholder leve, sem carregar imagens.
                Box(Modifier.fillMaxSize().background(Color(0xFF26272E)))
            }
            // R21 A5: Selo discreto de episódio assistido.
            if (assistido) {
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 6.dp, end = 6.dp)
                        .testTag("ep:assistido:${episodio.id}")
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    IconeConfirmado(Cores.texto, Modifier.size(9.dp))
                    Texto(
                        texto = "Assistido",
                        estilo = Textos.metaDestaque.copy(fontSize = 8.5.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold),
                        cor = Cores.texto,
                    )
                }
            }
            // Selo de duração no canto inferior esquerdo.
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 7.dp, bottom = if (fracaoProgresso > 0f) 11.dp else 7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                IconeReproduzir(Cores.texto, Modifier.size(7.dp))
                Texto(
                    texto = "$duracaoMin min",
                    estilo = Textos.metaDestaque.copy(fontSize = 9.5.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold),
                    cor = Cores.texto,
                )
            }
            // Barra de progresso se o episódio foi iniciado.
            if (fracaoProgresso > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 7.dp, vertical = 5.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.30f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fracaoProgresso)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.95f)),
                    )
                }
            }
        }

        Spacer(Modifier.height(11.dp))

        // R20 B4: Bloco de descrição abaixo da miniatura é focável — OK abre CardDetalheEpisodio,
        // Cima volta à miniatura, Baixo vai para a próxima seção (Relacionados/Elenco/Sobre).
        val formaDesc = RoundedCornerShape(8.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .testTag("ep:desc:${episodio.id}")
                .focusRequester(focoDescricao)
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionUp -> {
                                foco.tentarFocar()
                                true
                            }
                            Key.DirectionDown -> {
                                aoDescerSecao()
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .aoConfirmar(aoAbrirDetalhe)
                .onFocusChanged {
                    descricaoFocada = it.isFocused
                    if (it.isFocused) aoFocar()
                }
                .clip(formaDesc)
                .background(if (descricaoFocada) Color.White.copy(alpha = 0.12f) else Color.Transparent)
                .then(if (descricaoFocada) Modifier.border(1.dp, Color.White.copy(alpha = 0.65f), formaDesc) else Modifier)
                .focusable()
                .padding(horizontal = 4.dp, vertical = 3.dp)
                .graphicsLayer { alpha = alfaTextoState.value },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // R20 B4: "EPISÓDIO N" + curtidas Crunchyroll (polegar + compacto) + avaliação da fonte padrão.
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Texto(
                    texto = "EPISÓDIO ${episodio.numero}",
                    estilo = Textos.metaDestaque.copy(
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.04.em,
                    ),
                    cor = Color.White.copy(alpha = 0.84f),
                    maxLinhas = 1,
                )
                episodio.curtidas?.let { curtidas ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        IconePolegar(Color.White.copy(alpha = 0.72f), Modifier.size(9.dp))
                        Texto(
                            texto = if (fonteAvaliacaoPadrao == "Crunchyroll") {
                                "Crunchyroll ${formatarCompactoBR(curtidas)}"
                            } else {
                                formatarCompactoBR(curtidas)
                            },
                            estilo = Textos.metaDestaque.copy(fontSize = 8.5.sp, lineHeight = 11.sp),
                            cor = Color.White.copy(alpha = 0.72f),
                            maxLinhas = 1,
                        )
                    }
                }
                // Na Crunchyroll as curtidas já são a avaliação: não repetir com estrela.
                avaliacaoPrincipal?.takeUnless { it.fonte == "Crunchyroll" && episodio.curtidas != null }?.let { av ->
                    Texto(
                        texto = "★ ${av.fonte} ${av.notaTexto}",
                        estilo = Textos.metaDestaque.copy(
                            fontSize = 8.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        cor = Color(0xFFFFD166).copy(alpha = 0.92f),
                        maxLinhas = 1,
                    )
                }
            }
            Texto(
                texto = episodio.titulo,
                estilo = Textos.tituloCartao.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                cor = Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sinopseEp = episodio.sinopse?.takeIf { it.isNotBlank() }
            if (sinopseEp != null) {
                Texto(
                    texto = sinopseEp,
                    estilo = Textos.sinopseDestaque.copy(
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                    ),
                    cor = Color.White.copy(alpha = 0.88f),
                    maxLinhas = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (dataFormatada != null) {
                Spacer(Modifier.height(1.dp))
                Texto(
                    texto = dataFormatada,
                    estilo = Textos.metaDestaque.copy(fontSize = 9.sp, lineHeight = 11.sp),
                    cor = Color.White.copy(alpha = 0.78f),
                    maxLinhas = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileiraElenco(
    elenco: List<Pessoa>,
    registro: RegistroFoco,
    estadoLista: androidx.compose.foundation.lazy.LazyListState,
    aoFocarNaFileira: () -> Unit,
    aoAbrirMenu: () -> Unit,
) {
    var indiceAtual by remember { mutableIntStateOf(0) }
    var dentro by remember { mutableStateOf(false) }
    val corTitulo by animateColorAsState(
        targetValue = if (dentro) Cores.tituloFileiraAtiva else Cores.tituloFileiraInativa,
        animationSpec = tweenMov(180),
        label = "corTituloElenco",
    )
    val subidaTitulo by animateDpAsState(
        targetValue = if (dentro) deslocamentoTituloFileiraDp(100f, 1.08f).dp else 0.dp,
        animationSpec = tweenMov(180),
        label = "subidaTituloElenco",
    )
    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { dentro = it.hasFocus },
    ) {
        Texto(
            texto = "Elenco",
            estilo = Textos.tituloFileira,
            cor = corTitulo,
            modifier = Modifier
                .padding(start = Formas.margemHorizontal)
                .graphicsLayer { translationY = -subidaTitulo.toPx() }
                .testTag("titulo:elenco"),
        )
        val regra = lembrarRegraRolagemFileira()
        CompositionLocalProvider(LocalBringIntoViewSpec provides regra) {
            LazyRow(
                state = estadoLista,
                modifier = Modifier.navegacaoHorizontalFileira(
                    estadoLista = estadoLista,
                    quantidade = elenco.size,
                    indiceAtual = { indiceAtual },
                    idDoIndice = { "elenco:$it" },
                    registro = registro,
                ),
                contentPadding = PaddingValues(
                    start = Formas.margemHorizontal,
                    end = Formas.margemHorizontal,
                    top = 14.dp,
                    bottom = 10.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                itemsIndexed(elenco, key = { idx, p -> "${idx}_${p.personagem}" }) { indice, pessoa ->
                    val id = "elenco:$indice"
                    val foco = remember(id) { FocusRequester() }
                    var focado by remember { mutableStateOf(false) }
                    DisposableEffect(id) {
                        registro.registrar(id, foco)
                        onDispose { registro.remover(id, foco) }
                    }
                    val escala by animateFloatAsState(
                        targetValue = if (focado) 1.08f else 1f,
                        animationSpec = tweenMov(180),
                        label = "escalaElenco",
                    )
                    Column(
                        Modifier
                            .width(104.dp)
                            .testTag(id)
                            .focusRequester(foco)
                            .onFocusChanged {
                                focado = it.isFocused
                                if (it.isFocused) {
                                    indiceAtual = indice
                                    aoFocarNaFileira()
                                }
                            }
                            .focusable()
                            .then(if (indice == 0) Modifier.aoEsquerda(aoAbrirMenu) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(100.dp)
                                .graphicsLayer {
                                    scaleX = escala
                                    scaleY = escala
                                }
                                .clip(CircleShape)
                                .background(Cores.superficie)
                                .then(if (focado) Modifier.border(2.dp, Cores.focoFundo, CircleShape) else Modifier),
                        ) {
                            AsyncImage(
                                model = pessoa.imagem,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Texto(
                            texto = pessoa.personagem,
                            estilo = Textos.metaDestaque.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            cor = if (focado) Cores.texto else Cores.texto72,
                            maxLinhas = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        pessoa.dublador?.takeIf { it.isNotBlank() }?.let { dub ->
                            Texto(
                                texto = dub,
                                estilo = Textos.metaDestaque.copy(fontSize = 10.5.sp),
                                cor = Cores.texto60,
                                maxLinhas = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecaoSobreAnime(
    anime: Anime,
    episodios: List<Episodio>,
    totalEpisodios: Int = episodios.size,
    nomesGeneros: Map<String, String>,
    focoSobre: FocusRequester,
    aoFocar: () -> Unit,
    aoAbrirDetalhes: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val generos = remember(anime.generos, nomesGeneros) {
        anime.generos.mapNotNull { nomesGeneros[it] }.joinToString(" · ")
    }
    val duracaoMediaMin = remember(episodios) {
        val seg = episodios.firstOrNull()?.duracaoSeg ?: 1440
        (seg / 60).coerceAtLeast(1)
    }
    val forma = RoundedCornerShape(16.dp)
    val corCard by animateColorAsState(
        targetValue = if (focado) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.10f),
        animationSpec = tweenMov(180),
        label = "corCardSobre",
    )

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Formas.margemHorizontal),
    ) {
        Texto(
            texto = "Sobre",
            estilo = Textos.tituloFileira,
            cor = if (focado) Cores.tituloFileiraAtiva else Cores.tituloFileiraInativa,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                Modifier
                    .width(380.dp)
                    .testTag("anime:sobre")
                    .focusRequester(focoSobre)
                    .onFocusChanged {
                        focado = it.isFocused
                        if (it.isFocused) aoFocar()
                    }
                    .clip(forma)
                    .background(corCard)
                    .border(
                        width = 1.dp,
                        color = if (focado) Cores.focoFundo.copy(alpha = 0.65f) else Cores.bordaVidro,
                        shape = forma,
                    )
                    .focusable()
                    .aoConfirmar(aoAbrirDetalhes)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Texto(anime.titulo, Textos.tituloCartao, Cores.texto, maxLinhas = 1, overflow = TextOverflow.Ellipsis)
                if (generos.isNotEmpty()) {
                    Texto(generos, Textos.metaDestaque, Cores.texto72, maxLinhas = 1, overflow = TextOverflow.Ellipsis)
                }
                val estiloResumo = Textos.sinopseDestaque.copy(fontSize = 13.sp, lineHeight = 18.sp)
                // 380 dp do cartão menos 18 dp de respiro de cada lado.
                val cabe = cabeEmLinhas(anime.sinopse, estiloResumo, 344.dp, 4)
                // "MAIS" em linha própria: no fim do texto, o ellipsis o engolia.
                androidx.tv.material3.Text(
                    text = anime.sinopse,
                    style = estiloResumo,
                    color = Cores.texto72,
                    maxLines = if (cabe) 4 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!cabe) {
                    Texto("MAIS", estiloResumo.copy(fontWeight = FontWeight.Bold), Cores.texto)
                }
            }

            // Coluna Informações
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Texto("Informações", Textos.botao, Cores.texto)
                if (anime.ano > 0) {
                    LinhaInfoDetalhe("Lançamento", anime.ano.toString())
                }
                LinhaInfoDetalhe("Episódios", "$totalEpisodios")
                LinhaInfoDetalhe("Duração", "$duracaoMediaMin min")
                LinhaInfoDetalhe("Classificação", "A${anime.classificacao}")
                anime.estudio?.takeIf { it.isNotBlank() }?.let {
                    LinhaInfoDetalhe("Estúdio", it)
                }
            }

            // Coluna Idiomas (só se houver áudio ou legenda)
            val temIdiomas = anime.audios.isNotEmpty() || anime.legendas.isNotEmpty()
            if (temIdiomas) {
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Texto("Idiomas", Textos.botao, Cores.texto)
                    if (anime.audios.isNotEmpty()) {
                        LinhaInfoDetalhe("Áudio", idiomasAudioParaExibicao(anime, anime.dublagemPtBrVerificada).joinToString(", "))
                    }
                    if (anime.legendas.isNotEmpty()) {
                        LinhaInfoDetalhe("Legendas", anime.legendas.joinToString(", "))
                    }
                }
            }
        }
    }
}

/**
 * R18-3: Card próprio de descrição/sinopse do anime (vidro, centralizado, título + sinopse completa
 * + linha de dados), independente do PainelDetalhesAnime do botão Informações.
 */
@Composable
private fun CardSinopseAnime(
    anime: Anime,
    primeiroEpisodio: Episodio?,
    imagemDesfocada: ImageBitmap?,
    foco: FocusRequester,
    buscarNomeOriginal: suspend (String, String, Int) -> String? = { _, _, _ -> null },
    aoFechar: () -> Unit,
) {
    var nomeOriginal by remember(anime.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(anime.id) {
        nomeOriginal = runCatchingSemCancelamento {
            buscarNomeOriginal(anime.id, anime.titulo, anime.ano)
        }.getOrNull()
    }
    val reduzirMovimento = LocalReduzirMovimento.current
    val progresso = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        progresso.animateTo(1f, tweenMov(220, reduzirMovimento))
    }
    val scroll = rememberScrollState()
    val escopo = rememberCoroutineScope()
    fun sairAnimado() {
        if (fechando) return
        fechando = true
        escopo.launch {
            progresso.animateTo(0f, tweenMov(160, reduzirMovimento))
            aoFechar()
        }
    }
    BackHandler(enabled = !fechando) { sairAnimado() }
    val passoPx = with(LocalDensity.current) { 36.dp.roundToPx() }
    val forma = RoundedCornerShape(20.dp)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * progresso.value)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(540.dp)
                .heightIn(max = 380.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    scaleX = 0.98f + 0.02f * p
                    scaleY = 0.98f + 0.02f * p
                }
                .testTag("anime:sinopseCard")
                .focusRequester(foco)
                .onPreviewKeyEvent { evento ->
                    if (fechando) return@onPreviewKeyEvent true
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionDown -> {
                                if (scroll.value >= scroll.maxValue) {
                                    false
                                } else {
                                    escopo.launch {
                                        scroll.animateScrollTo(
                                            (scroll.value + passoPx).coerceAtMost(scroll.maxValue),
                                            tweenMov(260, reduzirMovimento),
                                        )
                                    }
                                    true
                                }
                            }
                            Key.DirectionUp -> {
                                if (scroll.value <= 0) {
                                    false
                                } else {
                                    escopo.launch {
                                        scroll.animateScrollTo(
                                            (scroll.value - passoPx).coerceAtLeast(0),
                                            tweenMov(260, reduzirMovimento),
                                        )
                                    }
                                    true
                                }
                            }
                            Key.Back, Key.Escape -> {
                                sairAnimado()
                                true
                            }
                            else -> true
                        }
                    } else {
                        false
                    }
                }
                .clip(forma)
                .drawBehind {
                    if (imagemDesfocada != null) {
                        drawImage(
                            image = imagemDesfocada,
                            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.High,
                        )
                    }
                    drawRect(Color(0xFF16171D).copy(alpha = if (imagemDesfocada != null) 0.84f else 0.96f))
                }
                .border(1.dp, Cores.bordaVidro, forma)
                .focusable()
                .padding(horizontal = 32.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Texto(
                texto = "SINOPSE",
                estilo = Textos.metaDestaque.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.08.em,
                ),
                cor = Color.White.copy(alpha = 0.65f),
            )
            Texto(
                texto = anime.titulo,
                estilo = Textos.tituloDestaque.copy(
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                ),
                cor = Cores.texto,
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(end = if (scroll.maxValue > 0) 10.dp else 0.dp)
                        .verticalScroll(scroll),
                ) {
                    Texto(
                        texto = anime.sinopse.ifBlank { "Sem sinopse disponível." },
                        estilo = Textos.sinopseDestaque.copy(fontSize = 14.sp, lineHeight = 21.sp),
                        cor = Color.White.copy(alpha = 0.90f),
                    )
                }
                BarraRolagemFina(
                    scroll = scroll,
                    modifier = Modifier.align(Alignment.CenterEnd).testTag("anime:sinopseCard:barra"),
                    visivelSempre = true,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
            LinhaDadosAnime(
                anime = anime,
                primeiroEpisodio = primeiroEpisodio,
            )
        }
    }
}

/**
 * R20 B4: Card próprio de detalhe do episódio (estilo Apple TV): "Temporada X, Episódio Y · Nome",
 * descrição completa, data, duração, áudio/legendas, curtidas e TODAS as avaliações disponíveis.
 */
@Composable
private fun CardDetalheEpisodio(
    anime: Anime,
    episodio: Episodio,
    imagemDesfocada: ImageBitmap?,
    foco: FocusRequester,
    buscarNomeOriginal: suspend (String, String, Int) -> String? = { _, _, _ -> null },
    aoFechar: () -> Unit,
) {
    var nomeOriginal by remember(anime.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(anime.id) {
        nomeOriginal = runCatchingSemCancelamento {
            buscarNomeOriginal(anime.id, anime.titulo, anime.ano)
        }.getOrNull()
    }
    val reduzirMovimento = LocalReduzirMovimento.current
    val progresso = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    LaunchedEffect(Unit) {
        progresso.animateTo(1f, tweenMov(240, reduzirMovimento))
    }
    val scroll = rememberScrollState()
    val escopo = rememberCoroutineScope()
    val passoPx = with(LocalDensity.current) { 56.dp.roundToPx() }
    val forma = RoundedCornerShape(20.dp)
    val duracaoMin = (episodio.duracaoSeg / 60).coerceAtLeast(1)
    val dataBr = remember(episodio.lancamento) { formatarDataBR(episodio.lancamento) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.70f * progresso.value)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(580.dp)
                .heightIn(max = 420.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    scaleX = 0.96f + 0.04f * p
                    scaleY = 0.96f + 0.04f * p
                }
                .testTag("ep:cardDetalhe")
                .focusRequester(foco)
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionDown -> {
                                escopo.launch {
                                    scroll.animateScrollTo(
                                        (scroll.value + passoPx).coerceAtMost(scroll.maxValue),
                                        tweenMov(300, reduzirMovimento),
                                    )
                                }
                                true
                            }
                            Key.DirectionUp -> {
                                escopo.launch {
                                    scroll.animateScrollTo(
                                        (scroll.value - passoPx).coerceAtLeast(0),
                                        tweenMov(300, reduzirMovimento),
                                    )
                                }
                                true
                            }
                            Key.Back, Key.Escape -> {
                                aoFechar()
                                true
                            }
                            else -> true
                        }
                    } else false
                }
                .clip(forma)
                .drawBehind {
                    if (imagemDesfocada != null) {
                        drawImage(
                            image = imagemDesfocada,
                            dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                            filterQuality = FilterQuality.High,
                        )
                    }
                    drawRect(Color(0xFF16171D).copy(alpha = if (imagemDesfocada != null) 0.86f else 0.96f))
                }
                .border(1.dp, Cores.bordaVidro, forma)
                .focusable()
                .padding(horizontal = 30.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Texto(
                texto = anime.titulo.uppercase(),
                estilo = Textos.metaDestaque.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.10.em),
                cor = Color.White.copy(alpha = 0.55f),
            )
            Texto(
                texto = "Temporada ${episodio.temporada}, Episódio ${episodio.numero} · ${episodio.titulo}",
                estilo = Textos.tituloDestaque.copy(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
                cor = Cores.texto,
            )
            Box(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Texto(
                        texto = episodio.sinopse?.takeIf { it.isNotBlank() } ?: "Este episódio não tem descrição.",
                        estilo = Textos.sinopseDestaque.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        cor = Color.White.copy(alpha = 0.90f),
                    )
                    // Linha de dados: data, duração, curtidas, áudios/legendas.
                    val metaPartes = buildList {
                        if (!dataBr.isNullOrBlank()) add(dataBr)
                        add("$duracaoMin min")
                        episodio.curtidas?.let { add("${formatarCompactoBR(it)} curtidas") }
                    }
                    Texto(
                        texto = metaPartes.joinToString(" · "),
                        estilo = Textos.metaDestaque.copy(fontSize = 11.sp),
                        cor = Color.White.copy(alpha = 0.72f),
                    )
                    if (anime.audios.isNotEmpty() || anime.legendas.isNotEmpty()) {
                        val idiomas = buildList {
                            val audiosExibidos = idiomasAudioParaExibicao(anime, anime.dublagemPtBrVerificada)
                            if (audiosExibidos.isNotEmpty()) add("Áudio: ${audiosExibidos.joinToString(", ")}")
                            if (anime.legendas.isNotEmpty()) add("Legendas: ${anime.legendas.joinToString(", ")}")
                        }.joinToString(" · ")
                        Texto(
                            texto = idiomas,
                            estilo = Textos.metaDestaque.copy(fontSize = 11.sp),
                            cor = Color.White.copy(alpha = 0.65f),
                        )
                    }
                    if (episodio.avaliacoes.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
                        Texto(
                            texto = "AVALIAÇÕES",
                            estilo = Textos.metaDestaque.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.10.em),
                            cor = Color.White.copy(alpha = 0.55f),
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            episodio.avaliacoes.forEach { av ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.07f))
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Texto(
                                        texto = av.fonte,
                                        estilo = Textos.metaDestaque.copy(fontSize = 9.5.sp),
                                        cor = Color.White.copy(alpha = 0.62f),
                                        maxLinhas = 1,
                                    )
                                    Texto(
                                        texto = av.notaTexto,
                                        estilo = Textos.botao.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                        cor = Cores.texto,
                                        maxLinhas = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconePolegar(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Punho à esquerda
        drawRoundRect(
            color = cor,
            topLeft = Offset(w * 0.08f, h * 0.44f),
            size = Size(w * 0.22f, h * 0.48f),
            cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
        )
        // Palma + polegar simplificado
        drawRoundRect(
            color = cor,
            topLeft = Offset(w * 0.34f, h * 0.40f),
            size = Size(w * 0.54f, h * 0.52f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
        )
        drawRoundRect(
            color = cor,
            topLeft = Offset(w * 0.44f, h * 0.08f),
            size = Size(w * 0.22f, h * 0.42f),
            cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
        )
    }
}

internal fun formatarCompactoBR(valor: Int): String = when {
    valor >= 1_000_000 -> "%.1f mi".format(valor / 1_000_000.0).replace('.', ',')
    valor >= 1_000 -> "%.1f mil".format(valor / 1_000.0).replace('.', ',')
    else -> valor.toString()
}

@Composable
private fun PainelDetalhesAnime(
    anime: Anime,
    episodios: List<Episodio>,
    totalEpisodios: Int = episodios.size,
    nomesGeneros: Map<String, String>,
    imagemDesfocada: ImageBitmap?,
    foco: FocusRequester,
    buscarNomeOriginal: suspend (String, String, Int) -> String? = { _, _, _ -> null },
    aoFechar: () -> Unit,
) {
    var nomeOriginal by remember(anime.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(anime.id) {
        nomeOriginal = runCatchingSemCancelamento {
            buscarNomeOriginal(anime.id, anime.titulo, anime.ano)
        }.getOrNull()
    }
    val reduzirMovimento = LocalReduzirMovimento.current
    val progresso = remember { Animatable(if (reduzirMovimento) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        progresso.animateTo(1f, tweenMov(220, reduzirMovimento))
    }
    val scroll = rememberScrollState()
    val escopo = rememberCoroutineScope()
    fun sairAnimado() {
        if (fechando) return
        fechando = true
        escopo.launch {
            progresso.animateTo(0f, tweenMov(160, reduzirMovimento))
            aoFechar()
        }
    }
    BackHandler(enabled = !fechando) { sairAnimado() }
    val passoPx = with(LocalDensity.current) { 36.dp.roundToPx() }
    val generos = remember(anime.generos, nomesGeneros) {
        anime.generos.mapNotNull { nomesGeneros[it] }.joinToString(" · ")
    }
    val temporadasCount = remember(episodios) { episodios.map { it.temporada }.distinct().size.coerceAtLeast(1) }
    val duracaoMin = remember(episodios) { ((episodios.firstOrNull()?.duracaoSeg ?: 1440) / 60).coerceAtLeast(1) }
    val forma = RoundedCornerShape(Formas.painel)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f * progresso.value)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(380.dp)
                .height(400.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    scaleX = 0.98f + 0.02f * p
                    scaleY = 0.98f + 0.02f * p
                }
                .testTag("anime:detalhes")
                .focusRequester(foco)
                .onPreviewKeyEvent { evento ->
                    if (fechando) return@onPreviewKeyEvent true
                    if (evento.type == KeyEventType.KeyDown) {
                        when (evento.key) {
                            Key.DirectionDown -> {
                                if (scroll.value >= scroll.maxValue) {
                                    false
                                } else {
                                    escopo.launch {
                                        scroll.animateScrollTo(
                                            (scroll.value + passoPx).coerceAtMost(scroll.maxValue),
                                            tweenMov(260, reduzirMovimento),
                                        )
                                    }
                                    true
                                }
                            }
                            Key.DirectionUp -> {
                                if (scroll.value <= 0) {
                                    false
                                } else {
                                    escopo.launch {
                                        scroll.animateScrollTo(
                                            (scroll.value - passoPx).coerceAtLeast(0),
                                            tweenMov(260, reduzirMovimento),
                                        )
                                    }
                                    true
                                }
                            }
                            Key.Back, Key.Escape -> {
                                sairAnimado()
                                true
                            }
                            else -> true
                        }
                    } else {
                        false
                    }
                }
                .clip(forma)
                .focusable(),
        ) {
            // Vidro: bitmap desfocado 48x27 ampliado com filtro bilinear suave sob #1C1D23 a 78%.
            Canvas(Modifier.fillMaxSize()) {
                if (imagemDesfocada != null) {
                    drawImage(
                        image = imagemDesfocada,
                        dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.High,
                    )
                }
                drawRect(Color(0xFF1C1D23).copy(alpha = 0.78f))
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .border(1.dp, Cores.bordaVidro, forma)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                // Cabeçalho fixo: título + nome original (romaji) + gêneros.
                Texto(
                    texto = anime.titulo,
                    estilo = Textos.tituloTela.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    cor = Cores.texto,
                    maxLinhas = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                nomeOriginal
                    ?.takeIf { it.isNotBlank() && chaveDeTitulo(it) != chaveDeTitulo(anime.titulo) }
                    ?.let { romaji ->
                        Spacer(Modifier.height(2.dp))
                        Texto(
                            texto = romaji,
                            estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                            cor = Cores.texto60,
                            maxLinhas = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("anime:detalhes:nome_original"),
                        )
                    }
                if (generos.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Texto(
                        texto = generos,
                        estilo = Textos.metaDestaque,
                        cor = Cores.texto72,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                Spacer(Modifier.height(12.dp))

                // Corpo rolável com Cima e Baixo + barra fina à direita.
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(end = 10.dp)
                            .verticalScroll(scroll),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Texto(
                            texto = anime.sinopse.ifBlank { "Sem sinopse disponível." },
                            estilo = Textos.sinopseDestaque.copy(fontSize = 14.sp, lineHeight = 20.sp),
                            cor = Color.White.copy(alpha = 0.88f),
                        )
                        LinhaDadosAnime(anime = anime, primeiroEpisodio = episodios.firstOrNull())

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))

                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Texto("Informações", Textos.botao, Cores.texto)
                            if (anime.ano > 0) {
                                LinhaInfoDetalhe("Lançamento", anime.ano.toString())
                            }
                            LinhaInfoDetalhe(
                                "Temporadas",
                                if (temporadasCount == 1) "1 temporada" else "$temporadasCount temporadas",
                            )
                            LinhaInfoDetalhe("Episódios", "$totalEpisodios")
                            LinhaInfoDetalhe("Duração", "$duracaoMin min")
                            LinhaInfoDetalhe("Classificação", "A${anime.classificacao}")
                            anime.estudio?.takeIf { it.isNotBlank() }?.let {
                                LinhaInfoDetalhe("Estúdio", it)
                            }
                        }

                        if (anime.audios.isNotEmpty() || anime.legendas.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Texto("Idiomas", Textos.botao, Cores.texto)
                                if (anime.audios.isNotEmpty()) {
                                    LinhaInfoDetalhe("Áudio", idiomasAudioParaExibicao(anime, anime.dublagemPtBrVerificada).joinToString(", "))
                                }
                                if (anime.legendas.isNotEmpty()) {
                                    LinhaInfoDetalhe("Legendas", anime.legendas.joinToString(", "))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    // Pílula fixa de rolagem sempre visível enquanto houver conteúdo abaixo.
                    BarraRolagemFina(
                        scroll = scroll,
                        modifier = Modifier.align(Alignment.CenterEnd).testTag("anime:detalhes:barra"),
                        visivelSempre = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun LinhaInfoDetalhe(rotulo: String, valor: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(rotulo, Textos.metaDestaque.copy(fontSize = 14.sp), Cores.texto60)
        Spacer(Modifier.width(12.dp))
        Texto(
            texto = valor,
            estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            cor = Cores.texto,
            maxLinhas = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatarDataBR(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    val partes = iso.trim().split("-")
    if (partes.size != 3) return iso
    return "${partes[2]}/${partes[1]}/${partes[0]}"
}

internal fun formatarDuracaoCurta(duracaoSeg: Int): String {
    val totalMin = ceil(duracaoSeg / 60.0).toInt().coerceAtLeast(1)
    val horas = totalMin / 60
    val minutos = totalMin % 60
    return when {
        horas > 0 && minutos > 0 -> "$horas h $minutos min"
        horas > 0 -> "$horas h"
        else -> "$minutos min"
    }
}

@Composable
private fun CarregandoAnime(foco: FocusRequester) {
    val aro = rememberAroCarregando()
    Column(
        Modifier
            .fillMaxSize()
            .testTag("anime:carregando")
            .alvoDeFocoCarregando(foco, aro)
            .padding(start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = 82.dp, bottom = 27.dp),
    ) {
        Spacer(Modifier.weight(1f))
        BlocoEsqueleto(Modifier.width(320.dp).height(36.dp), raio = 8.dp)
        Spacer(Modifier.height(12.dp))
        BlocoEsqueleto(Modifier.width(436.dp).height(59.dp), raio = 8.dp)
        Spacer(Modifier.height(12.dp))
        BlocoEsqueleto(Modifier.width(240.dp).height(16.dp), raio = 4.dp)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // O foco da página cai no botão principal: o aro marca onde ele vai surgir.
            BlocoEsqueleto(Modifier.width(124.dp).height(33.dp).aroNoPrimeiroBloco(aro, 999.dp), raio = 999.dp)
            BlocoEsqueleto(Modifier.width(210.dp).height(33.dp), raio = 999.dp)
            BlocoEsqueleto(Modifier.size(33.dp), raio = 999.dp)
            BlocoEsqueleto(Modifier.size(33.dp), raio = 999.dp)
        }
        Spacer(Modifier.height(44.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            repeat(4) {
                BlocoEsqueleto(Modifier.width(205.dp).height(115.dp), raio = 8.dp)
            }
        }
    }
}

/**
 * Episódio do botão principal, com a lista em ordem: o assistido por último (o seguinte, se
 * aquele terminou). Sem data, o primeiro com progresso; sem nada, o primeiro.
 */
internal fun episodioParaContinuar(episodios: List<Episodio>): Episodio? {
    val ultimo = episodios.filter { it.vistoEm != null }.maxByOrNull { it.vistoEm!! }
        ?: return episodios.firstOrNull { it.progressoSeg > 0 } ?: episodios.firstOrNull()
    if (!ultimo.terminado) return ultimo
    return episodios.getOrNull(episodios.indexOf(ultimo) + 1) ?: ultimo
}

internal const val PRAZO_RETOMADA_MS = 1_500L
internal const val ATRASO_PRECARREGAR_VIZINHAS_MS = 180L

internal fun janelaTemporadas(temporadas: List<Int>, ativa: Int): List<Int> {
    val indice = temporadas.indexOf(ativa)
    if (indice < 0) return emptyList()
    return temporadas.subList((indice - 1).coerceAtLeast(0), (indice + 2).coerceAtMost(temporadas.size))
}

internal fun temporadaDoEpisodioParaRetomada(
    retomada: Retomada?,
    temporadas: List<Int>,
    episodios: List<Episodio> = emptyList(),
): Int? {
    if (retomada == null || !retomada.terminado) return retomada?.temporada
    val daTemporada = episodios.filter { it.temporada == retomada.temporada }
        .sortedWith(compareBy<Episodio> { it.numero }.thenBy { it.id })
    val indice = daTemporada.indexOfFirst { it.id == retomada.episodioId || retomada.episodioId in it.outrosIds }
    if (indice < 0 || indice < daTemporada.lastIndex) return retomada.temporada
    val indiceTemporada = temporadas.indexOf(retomada.temporada)
    return if (indiceTemporada >= 0) temporadas.getOrNull(indiceTemporada + 1) ?: retomada.temporada else retomada.temporada
}

internal fun resolverEpisodioPrincipal(
    episodios: List<Episodio>,
    retomada: Retomada?,
    temporadas: List<Int>,
): Episodio? {
    val ordenados = episodios.sortedWith(compareBy<Episodio> { it.temporada }.thenBy { it.numero })
    if (retomada == null) return episodioParaContinuar(ordenados)
    val indice = ordenados.indexOfFirst { it.id == retomada.episodioId || retomada.episodioId in it.outrosIds }
    val atual = ordenados.getOrNull(indice)
    if (!retomada.terminado) return atual ?: episodioParaContinuar(ordenados)
    if (indice >= 0) ordenados.getOrNull(indice + 1)?.let { return it }
    val temporadaSeguinte = temporadaDoEpisodioParaRetomada(retomada, temporadas.sorted(), ordenados)
    if (temporadaSeguinte != retomada.temporada) {
        ordenados.firstOrNull { it.temporada == temporadaSeguinte }?.let { return it }
    }
    return if (retomada.terminado && atual != null && temporadaSeguinte == retomada.temporada) null
    else atual ?: episodioParaContinuar(ordenados)
}

/** Lugar dos episódios enquanto a temporada não chegou: esqueleto com fade; se falhou, "Tentar de novo" só nela. */
@Composable
private fun EpisodiosFaltando(
    comErro: Boolean,
    foco: FocusRequester,
    aoSubir: () -> Unit,
    tentando: Boolean,
    aoTentar: () -> Unit,
    comFoco: Boolean,
    aoFocoNoAlvo: (Boolean) -> Unit,
) {
    // Depois de "Tentar de novo" o botão fica na tela, focado, com "Carregando…" até a temporada chegar ou falhar de novo.
    val aroTemporada = rememberAroCarregando()
    // O botão e o esqueleto trocam de lugar com o mesmo FocusRequester: quem tinha o foco o mantém.
    LaunchedEffect(comErro, tentando) { if (comFoco) tentarFocarRepetindo(6) { foco.tentarFocar() } }
    Box(
        Modifier
            .onFocusChanged { if (it.hasFocus) aoFocoNoAlvo(true) }
            .fillMaxWidth()
            .height(150.dp)
            .padding(horizontal = Formas.margemHorizontal, vertical = 12.dp)
            .testTag(if (comErro) "anime:temporada:erro" else "anime:temporada:esqueleto"),
    ) {
        if (comErro || tentando) {
            Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Texto("Não foi possível carregar esta temporada.", Textos.metaDestaque, Color.White.copy(alpha = 0.78f))
                BotaoTV(
                    texto = if (tentando) "Carregando…" else "Tentar de novo",
                    aoClicar = { if (!tentando) aoTentar() },
                    foco = foco,
                    testTag = "anime:temporada:tentar",
                    modifier = Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) { aoFocoNoAlvo(false); aoSubir(); true } else false
                    },
                )
            }
        } else {
            // Alvo de foco enquanto a temporada carrega (quem apertou "Tentar de novo" não fica sem foco).
            Row(
                Modifier.alvoDeFocoCarregando(foco, aroTemporada).onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) false
                    else if (e.key == Key.DirectionUp) { aoFocoNoAlvo(false); aoSubir(); true }
                    else e.key == Key.DirectionDown || e.key == Key.DirectionLeft || e.key == Key.DirectionRight
                },
                horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
            ) {
                repeat(5) { i ->
                    BlocoEsqueleto(
                        Modifier.width(205.dp).height(116.dp).then(if (i == 0) Modifier.aroNoPrimeiroBloco(aroTemporada, 8.dp) else Modifier),
                        raio = 8.dp,
                    )
                }
            }
        }
    }
}
