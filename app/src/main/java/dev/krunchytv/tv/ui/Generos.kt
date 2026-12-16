package dev.krunchytv.tv.ui

import kotlinx.coroutines.flow.first
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed as lazyRowItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val COLUNAS_POSTERES = 6

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelaGeneros(
    repositorio: Repositorio,
    ativa: Boolean = true,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    aoAbrirAnime: (String) -> Unit = {},
    sinalVoltarAoTopo: Int = 0,
    timeoutCarregamentoMs: Long = 60_000L,
) {
    var carregando by remember { mutableStateOf(true) }
    var erroCatalogo by remember { mutableStateOf<ErroCatalogo?>(null) }
    var generos by remember { mutableStateOf<List<Genero>>(emptyList()) }
    var nomesGeneros by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var generoAtivoId by rememberSaveable { mutableStateOf<String?>(null) }
    var generoCarregadoId by remember { mutableStateOf<String?>(null) }
    // Cada gênero é buscado uma vez: voltar a ele na fileira é imediato.
    val porGenero = remember { mutableMapOf<String, List<Anime>>() }
    var animes by remember { mutableStateOf<List<Anime>>(emptyList()) }
    val loteInicialGrade = COLUNAS_POSTERES * 3
    var limiteAnimesVisiveis by rememberSaveable(generoAtivoId) { mutableIntStateOf(loteInicialGrade) }
    val animesVisiveis = remember(animes, limiteAnimesVisiveis, loteInicialGrade) {
        animes.take(limiteAnimesVisiveis.coerceAtLeast(loteInicialGrade))
    }
    var tentativa by remember { mutableIntStateOf(0) }
    var tentativaGenero by remember { mutableIntStateOf(0) }

    var focoId by rememberSaveable { mutableStateOf<String?>(null) }
    var focoAntesPilula by rememberSaveable { mutableStateOf<String?>(null) }
    var pilulaFocada by remember { mutableStateOf(false) }
    var focadoAgora by remember { mutableStateOf<String?>(null) }
    var teclaEm by remember { mutableLongStateOf(0L) }
    var menuAberto by remember { mutableStateOf(false) }
    var menuAtivoFocado by remember { mutableStateOf(false) }
    var mudouNoMenu by remember { mutableStateOf(false) }
    val registro = remember { RegistroFoco() }
    val listaAbas = rememberLazyListState()
    val grade = rememberLazyGridState()
    // Os dados recarregam do zero e a grade vazia zera a rolagem restaurada; guarda e reaplica.
    var rolagemIndice by rememberSaveable { mutableIntStateOf(0) }
    var rolagemOffset by rememberSaveable { mutableIntStateOf(0) }
    var rolagemPronta by remember { mutableStateOf(false) }
    LaunchedEffect(grade) {
        snapshotFlow { grade.firstVisibleItemIndex to grade.firstVisibleItemScrollOffset }.collect { (i, o) ->
            if (rolagemPronta) {
                rolagemIndice = i
                rolagemOffset = o
            }
        }
    }
    val focosMenu = remember { Aba.entries.associateWith { FocusRequester() } }
    val focoErro = remember { FocusRequester() }
    val focoPilula = remember { FocusRequester() }
    var pedidoFocoConteudo by remember { mutableIntStateOf(0) }
    var ultimoSinalTopoProcessado by rememberSaveable { mutableIntStateOf(sinalVoltarAoTopo) }
    val escopo = rememberCoroutineScope()
    val alfaGrade = remember { androidx.compose.animation.core.Animatable(1f) }
    val reduzirMovimento = LocalReduzirMovimento.current

    LaunchedEffect(tentativa) {
        carregando = true
        erroCatalogo = null
        try {
            withTimeout(timeoutCarregamentoMs) {
                // Gênero sem nome vira uma "bolinha" sem função na fileira: não entra.
                val gs = repositorio.generos().filter { it.nome.isNotBlank() }
                generos = gs
                nomesGeneros = gs.associate { it.id to it.nome }
                // Ajustes 9: sem etapa inicial, a aba já abre num gênero.
                val ativo = generoAtivoId?.takeIf { id -> gs.any { it.id == id } } ?: gs.firstOrNull()?.id
                generoAtivoId = ativo
                if (ativo != null) {
                    animes = repositorio.animesDoGenero(ativo)
                    porGenero[ativo] = animes
                    generoCarregadoId = ativo
                }
            }
        } catch (e: TimeoutCancellationException) {
            android.util.Log.e("KrunchyTV", "Tempo limite esgotado ao carregar os gêneros")
            erroCatalogo = CatalogoErros.TempoEsgotado
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar os gêneros", e)
            erroCatalogo = mapearErroParaCatalogo(e)
        }
        carregando = false
    }

    LaunchedEffect(generoAtivoId, tentativaGenero) {
        val id = generoAtivoId ?: return@LaunchedEffect
        if (carregando) return@LaunchedEffect
        if (id == generoCarregadoId && erroCatalogo == null && tentativaGenero == 0) {
            // Voltou ao gênero que já está na grade no meio de uma troca: a grade reaparece.
            if (alfaGrade.value < 1f) alfaGrade.animateTo(1f, tween(if (reduzirMovimento) 0 else 120, easing = CurvaMovimento))
            return@LaunchedEffect
        }
        erroCatalogo = null
        try {
            // A grade antiga sai suave enquanto o gênero novo carrega. Um só Animatable: apertar rápido
            // reaproveita o valor atual (o efeito anterior é cancelado), sem empilhar animação.
            val trocando = id != generoCarregadoId
            val saida = if (trocando) launch { alfaGrade.animateTo(0f, tween(if (reduzirMovimento) 0 else 110, easing = CurvaMovimento)) } else null
            val novos = porGenero[id] ?: withTimeout(timeoutCarregamentoMs) {
                // Passando pela fileira, só busca o gênero em que o foco parar.
                delay(250)
                repositorio.animesDoGenero(id)
            }.also { porGenero[id] = it }
            saida?.join()
            grade.scrollToItem(0)
            animes = novos
            generoCarregadoId = id
            alfaGrade.animateTo(1f, tween(if (reduzirMovimento) 0 else 180, easing = CurvaMovimento))
        } catch (e: TimeoutCancellationException) {
            android.util.Log.e("KrunchyTV", "Tempo limite esgotado ao carregar o gênero")
            alfaGrade.snapTo(1f)
            erroCatalogo = CatalogoErros.TempoEsgotado
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar animes do gênero", e)
            alfaGrade.snapTo(1f)
            erroCatalogo = mapearErroParaCatalogo(e)
        }
    }

    LaunchedEffect(ativa, carregando, erroCatalogo, generos.isEmpty()) {
        if (!ativa || erroCatalogo != null) return@LaunchedEffect
        if (carregando || generos.isEmpty()) {
            menuAberto = true
            if (!mudouNoMenu) {
                tentarFocarRepetindo(tentativas = 6, continuar = { !mudouNoMenu }) {
                    focosMenu.getValue(abaAtiva).tentarFocar()
                }
            }
        } else if (!mudouNoMenu && menuAberto) {
            menuAberto = false
        }
    }

    LaunchedEffect(menuAberto) {
        if (menuAberto && !mudouNoMenu) {
            tentarFocarRepetindo(tentativas = 6, continuar = { menuAberto && !mudouNoMenu }) {
                focosMenu.getValue(abaAtiva).tentarFocar()
            }
        }
    }

    LaunchedEffect(erroCatalogo) {
        if (erroCatalogo != null) {
            menuAberto = false
            tentarFocarRepetindo(tentativas = 6) { focoErro.tentarFocar() }
        }
    }

    var voltouDaPilha by remember { mutableStateOf(false) }
    LaunchedEffect(ativa, carregando, generos, menuAberto, pedidoFocoConteudo) {
        if (!ativa) {
            voltouDaPilha = true
            focadoAgora = null
            return@LaunchedEffect
        }
        if (carregando || erroCatalogo != null || generos.isEmpty() || menuAberto || mudouNoMenu) return@LaunchedEffect
        // Ao entrar, o foco cai na aba do gênero ativo: Esquerda/Direita já troca de gênero.
        val desejado = focoId ?: "g:$generoAtivoId"
        if (!rolagemPronta && (rolagemIndice > 0 || rolagemOffset > 0)) {
            val necessarioRolagem = (rolagemIndice + COLUNAS_POSTERES * 2).coerceAtMost(animes.size)
            if (necessarioRolagem > limiteAnimesVisiveis) limiteAnimesVisiveis = necessarioRolagem
            withFrameNanos { }
            grade.scrollToItem(rolagemIndice, rolagemOffset)
            withFrameNanos { }
        }
        if (desejado.startsWith("gp:")) {
            val indice = animes.indexOfFirst { "gp:${it.id}" == desejado }.coerceAtLeast(0)
            val necessario = (indice + COLUNAS_POSTERES * 2).coerceAtMost(animes.size)
            if (necessario > limiteAnimesVisiveis) {
                limiteAnimesVisiveis = necessario
            }
            // Só rola se o card não estiver visível: scrollToItem o levaria ao topo da grade.
            if (grade.layoutInfo.visibleItemsInfo.none { it.index == indice }) grade.scrollToItem(indice)
        } else if (desejado.startsWith("g:")) {
            val indice = generos.indexOfFirst { "g:${it.id}" == desejado }.coerceAtLeast(0)
            listaAbas.scrollToItem(indice)
        }
        rolagemPronta = true
        val teclaNoInicio = teclaEm
        if (voltouDaPilha) {
            repeat(4) {
                if (focadoAgora == desejado || teclaEm != teclaNoInicio || menuAberto) return@LaunchedEffect
                withFrameNanos { }
                if (focadoAgora == desejado || teclaEm != teclaNoInicio || menuAberto) return@LaunchedEffect
                registro.focar(desejado)
                delay(150)
            }
        } else {
            tentarFocarRepetindo(
                tentativas = 6,
                continuar = { focadoAgora != desejado && teclaEm == teclaNoInicio && !menuAberto },
            ) {
                registro.focar(desejado)
            }
        }
    }

    val abrirMenuGeneros = {
        if (!pilulaFocada && !menuAberto) {
            focoAntesPilula = focoId ?: generos.firstOrNull()?.let { "g:${it.id}" }
        }
        pilulaFocada = false
        menuAtivoFocado = false
        mudouNoMenu = false
        menuAberto = true
    }

    val fecharMenuGeneros = {
        if (!carregando && generos.isNotEmpty()) {
            val destino = focoAntesPilula ?: focoId ?: generos.firstOrNull()?.let { "g:${it.id}" }
            focoAntesPilula = null
            if (destino != null) focoId = destino
            pilulaFocada = false
            mudouNoMenu = false
            menuAtivoFocado = false
            menuAberto = false
            focadoAgora = null
            pedidoFocoConteudo++
        }
    }

    val sairPilulaGeneros: () -> Unit = {
        pilulaFocada = false
        val id = focoAntesPilula ?: focoId ?: generos.firstOrNull()?.let { "g:${it.id}" }
        focoAntesPilula = null
        if (id != null) {
            focoId = id
            if (!registro.focar(id)) pedidoFocoConteudo++
        } else {
            pedidoFocoConteudo++
        }
    }

    // R20 A4: Voltar com o menu aberto fecha o menu e devolve o foco ao item anterior.
    BackHandler(enabled = ativa && menuAberto) {
        fecharMenuGeneros()
    }

    BackHandler(enabled = ativa && !menuAberto && pilulaFocada) {
        sairPilulaGeneros()
    }

    // R23-7: Voltar no conteúdo de Gêneros leva o foco à pílula e a expande;
    // Voltar com o menu aberto fecha e devolve o foco ao mesmo item.
    BackHandler(enabled = ativa && !menuAberto && !pilulaFocada && !carregando && erroCatalogo == null && generos.isNotEmpty()) {
        abrirMenuGeneros()
    }

    fun voltarAoTopoGeneros() {
        menuAberto = false
        menuAtivoFocado = false
        mudouNoMenu = false
        generoAtivoId = generos.firstOrNull()?.id
        focoId = null
        focadoAgora = null
        escopo.launch {
            listaAbas.scrollToItem(0)
            grade.scrollToItem(0)
        }
        pedidoFocoConteudo++
    }

    LaunchedEffect(sinalVoltarAoTopo, ativa, carregando) {
        if (ativa && !carregando && sinalVoltarAoTopo != ultimoSinalTopoProcessado) {
            ultimoSinalTopoProcessado = sinalVoltarAoTopo
            voltarAoTopoGeneros()
        }
    }

    LaunchedEffect(grade, animes.size, generoAtivoId) {
        snapshotFlow { grade.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collectLatest { ultimoVisivel ->
                if (ultimoVisivel + COLUNAS_POSTERES >= limiteAnimesVisiveis && limiteAnimesVisiveis < animes.size) {
                    limiteAnimesVisiveis = (limiteAnimesVisiveis + COLUNAS_POSTERES * 2).coerceAtMost(animes.size)
                }
            }
    }

    fun descerParaOsPosteres(aoVazio: () -> Unit = {}) {
        val alvo = generoAtivoId ?: return
        escopo.launch {
            snapshotFlow { Triple(generoCarregadoId, generoAtivoId, erroCatalogo) }
                .first { (carregado, atual, erro) -> carregado == alvo || atual != alvo || erro != null }
            if (generoCarregadoId != alvo || generoAtivoId != alvo) return@launch
            val primeiro = animes.firstOrNull() ?: return@launch aoVazio()
            tentarFocarRepetindo(6) { registro.focar("gp:${primeiro.id}") }
        }
    }

    val gradeRolada by remember {
        derivedStateOf {
            grade.firstVisibleItemIndex > 0 || grade.firstVisibleItemScrollOffset > 0
        }
    }

    Chassi(
        abaAtiva = abaAtiva,
        aoEscolherAba = { novaAba ->
            menuAberto = false
            if (novaAba == abaAtiva) {
                voltarAoTopoGeneros()
            }
            aoEscolherAba(novaAba)
        },
        menuAberto = menuAberto,
        aoFecharMenu = fecharMenuGeneros,
        focoAbaAtiva = focosMenu.getValue(abaAtiva),
        focoPilula = focoPilula,
        pilulaVisivel = { ativa },
        veuTopoVisivel = { ativa && gradeRolada },
        aoFocarPilula = {
            if (!pilulaFocada) {
                focoAntesPilula = focoId ?: generos.firstOrNull()?.let { "g:${it.id}" }
            }
            pilulaFocada = true
            menuAtivoFocado = false
            mudouNoMenu = false
        },
        aoAbrirMenu = abrirMenuGeneros,
        aoSairPilula = sairPilulaGeneros,
        aoMudarFocoAba = { abaFocada ->
            if (abaFocada == abaAtiva) {
                menuAtivoFocado = true
                mudouNoMenu = false
            } else if (menuAtivoFocado) {
                mudouNoMenu = true
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) teclaEm = System.currentTimeMillis()
                    false
                },
        ) {
            when {
                carregando -> CarregandoGrade(colunas = COLUNAS_POSTERES, proporcao = 2f / 3f, topo = 112.dp)
                erroCatalogo != null && generos.isEmpty() -> {
                    PopupErroTV(
                        erro = erroCatalogo!!,
                        focoTentar = focoErro,
                        aoTentar = { tentativa++ },
                        aoFechar = {
                            erroCatalogo = null
                            menuAberto = true
                        },
                    )
                }
                generos.isEmpty() -> VazioTela("Nenhum gênero disponível.")
                else -> {
                    Column(Modifier.fillMaxSize().padding(top = 74.dp)) {
                        // Abas de gênero no topo em pílula (R10-4).
                        val regraAbas = lembrarRegraRolagemFileira()
                        CompositionLocalProvider(LocalBringIntoViewSpec provides regraAbas) {
                            LazyRow(
                                state = listaAbas,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navegacaoHorizontalFileira(
                                        estadoLista = listaAbas,
                                        quantidade = generos.size,
                                        indiceAtual = {
                                            generos.indexOfFirst { it.id == generoAtivoId }.coerceAtLeast(0)
                                        },
                                        idDoIndice = { "g:${generos[it].id}" },
                                        registro = registro,
                                    ),
                                contentPadding = PaddingValues(horizontal = Formas.margemHorizontal),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                lazyRowItemsIndexed(generos, key = { _, g -> g.id }) { indice, genero ->
                                    val tag = "g:${genero.id}"
                                    val foco = remember(tag) { FocusRequester() }
                                    AbaGeneroPilula(
                                        rotulo = genero.nome,
                                        ativa = genero.id == generoAtivoId,
                                        foco = foco,
                                        registro = registro,
                                        tag = tag,
                                        aoFocar = {
                                            pilulaFocada = false
                                            menuAtivoFocado = false
                                            mudouNoMenu = false
                                            generoAtivoId = genero.id
                                            focoId = tag
                                            focadoAgora = tag
                                        },
                                        aoSubir = { focoPilula.tentarFocar() },
                                        aoDescer = { descerParaOsPosteres() },
                                        aoEsquerda = if (indice == 0) {
                                            {
                                                menuAtivoFocado = false
                                                mudouNoMenu = false
                                                menuAberto = true
                                            }
                                        } else null,
                                        aoClicar = {
                                            generoAtivoId = genero.id
                                            descerParaOsPosteres { aoAbrirGenero(genero.id) }
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // Ajustes 9: troca leve (sem crossfade nem esqueleto); a grade atual fica até a nova chegar.
                        val regraGrade = lembrarRegraRolagemGrade()
                        if (animes.isEmpty() && generoCarregadoId == generoAtivoId) {
                            VazioTela("Nenhum anime neste gênero.")
                        } else {
                                CompositionLocalProvider(LocalBringIntoViewSpec provides regraGrade) {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(COLUNAS_POSTERES),
                                        state = grade,
                                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = alfaGrade.value },
                                        contentPadding = PaddingValues(
                                            start = Formas.margemHorizontal,
                                            end = Formas.margemHorizontal,
                                            top = 16.dp,
                                            bottom = 32.dp,
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
                                        verticalArrangement = Arrangement.spacedBy(22.dp),
                                    ) {
                                        itemsIndexed(animesVisiveis, key = { _, a -> a.id }) { indice, anime ->
                                            val id = "gp:${anime.id}"
                                            val foco = remember(id) { FocusRequester() }
                                            val coluna = indice % COLUNAS_POSTERES
                                            val linha = indice / COLUNAS_POSTERES
                                            Box(
                                                Modifier.onPreviewKeyEvent { evento ->
                                                    if (evento.type == KeyEventType.KeyDown) {
                                                        when {
                                                            evento.key == Key.DirectionUp && linha == 0 -> {
                                                                val abaId = "g:${generoAtivoId ?: generos.first().id}"
                                                                registro.focar(abaId)
                                                                true
                                                            }
                                                            evento.key == Key.DirectionLeft && coluna == 0 -> {
                                                                menuAtivoFocado = false
                                                                mudouNoMenu = false
                                                                menuAberto = true
                                                                true
                                                            }
                                                            else -> false
                                                        }
                                                    } else false
                                                },
                                            ) {
                                                CartaoAnime(
                                                    id = id,
                                                    anime = anime,
                                                    generoPrincipal = null,
                                                    foco = foco,
                                                    registro = registro,
                                                    aoFocar = {
                                                        menuAtivoFocado = false
                                                        mudouNoMenu = false
                                                        focoId = id
                                                        focadoAgora = id
                                                    },
                                                    aoClicar = {
                                                        focoId = id
                                                        aoAbrirAnime(anime.id)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                        }
                    }
                    // Popup de erro com ID sobreposto quando falha ao trocar de gênero (ex.: timeout 60 s).
                    val erroTroca = erroCatalogo
                    if (erroTroca != null) {
                        PopupErroTV(
                            erro = erroTroca,
                            focoTentar = focoErro,
                            aoTentar = {
                                erroCatalogo = null
                                tentativaGenero++
                            },
                            aoFechar = {
                                erroCatalogo = null
                                val abaId = "g:${generoAtivoId ?: generos.first().id}"
                                escopo.launch {
                                    tentarFocarRepetindo(6) { registro.focar(abaId) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AbaGeneroPilula(
    rotulo: String,
    ativa: Boolean,
    foco: FocusRequester,
    registro: RegistroFoco,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: (() -> Unit)?,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    val corFundo by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoFundo
            ativa -> Color.White.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
        animationSpec = tween(160, easing = CurvaMovimento),
        label = "fundoAbaGenero",
    )
    val corTexto by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoTexto
            ativa -> Cores.texto
            else -> Cores.texto72
        },
        animationSpec = tween(160, easing = CurvaMovimento),
        label = "textoAbaGenero",
    )
    Box(
        Modifier
            .height(33.dp)
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionUp -> { aoSubir(); true }
                        evento.key == Key.DirectionDown -> { aoDescer(); true }
                        evento.key == Key.DirectionLeft && aoEsquerda != null -> { aoEsquerda(); true }
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(CircleShape)
            .background(corFundo)
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = rotulo,
            estilo = Textos.botao.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold),
            cor = corTexto,
            maxLinhas = 1,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelaGenero(
    generoId: String,
    repositorio: Repositorio,
    ativa: Boolean = true,
    aoAbrirAnime: (String) -> Unit,
    aoVoltar: () -> Unit,
) {
    var carregando by remember { mutableStateOf(true) }
    var erro by remember { mutableStateOf<String?>(null) }
    var nomeGenero by remember { mutableStateOf("") }
    var nomesGeneros by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var animes by remember { mutableStateOf<List<Anime>>(emptyList()) }
    val loteInicialGrade = COLUNAS_POSTERES * 3
    var limiteAnimesVisiveis by rememberSaveable(generoId) { mutableIntStateOf(loteInicialGrade) }
    val animesVisiveis = remember(animes, limiteAnimesVisiveis, loteInicialGrade) {
        animes.take(limiteAnimesVisiveis.coerceAtLeast(loteInicialGrade))
    }
    var tentativa by remember { mutableIntStateOf(0) }

    var focoId by rememberSaveable(generoId) { mutableStateOf<String?>(null) }
    val registro = remember { RegistroFoco() }
    val grade = rememberLazyGridState()
    val focoErro = remember { FocusRequester() }

    LaunchedEffect(grade, animes.size, generoId) {
        snapshotFlow { grade.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collectLatest { ultimoVisivel ->
                if (ultimoVisivel + COLUNAS_POSTERES >= limiteAnimesVisiveis && limiteAnimesVisiveis < animes.size) {
                    limiteAnimesVisiveis = (limiteAnimesVisiveis + COLUNAS_POSTERES * 2).coerceAtMost(animes.size)
                }
            }
    }

    LaunchedEffect(generoId, tentativa) {
        carregando = true
        erro = null
        try {
            val todosGeneros = repositorio.generos()
            nomesGeneros = todosGeneros.associate { it.id to it.nome }
            nomeGenero = todosGeneros.firstOrNull { it.id == generoId }?.nome ?: generoId
            animes = repositorio.animesDoGenero(generoId)
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar o gênero $generoId", e)
            erro = "Não foi possível carregar o gênero."
        }
        carregando = false
    }

    LaunchedEffect(erro) {
        if (erro != null) {
            tentarFocarRepetindo(tentativas = 4) { focoErro.tentarFocar() }
        }
    }

    LaunchedEffect(ativa, carregando, animes) {
        if (!ativa || carregando || erro != null || animes.isEmpty()) return@LaunchedEffect
        val id = focoId ?: "gp:${animes.first().id}"
        val indice = animes.indexOfFirst { "gp:${it.id}" == id }.coerceAtLeast(0)
        // A rolagem salva volta sozinha: só rola se o cartão focado não estiver composto,
        // para Voltar cair exatamente onde estava.
        val focou = tentarFocarRepetindo(tentativas = 3) { registro.focar(id) }
        if (!focou) {
            grade.scrollToItem(indice)
            tentarFocarRepetindo(tentativas = 6) { registro.focar(id) }
        }
    }

    BackHandler(enabled = ativa) { aoVoltar() }

    Box(Modifier.fillMaxSize().background(Cores.fundo)) {
        when {
            carregando -> CarregandoGrade(colunas = COLUNAS_POSTERES, proporcao = 2f / 3f, topo = 88.dp)
            erro != null -> ErroTelaComFoco(erro!!, foco = focoErro, aoTentar = { tentativa++ })
            animes.isEmpty() -> VazioTela("Nenhum anime neste gênero.")
            else -> {
                Column(Modifier.fillMaxSize().padding(top = 34.dp)) {
                    Texto(
                        texto = nomeGenero,
                        estilo = Textos.tituloTela,
                        cor = Cores.texto,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Spacer(Modifier.height(14.dp))
                    val regraGrade = lembrarRegraRolagemGrade()
                    CompositionLocalProvider(LocalBringIntoViewSpec provides regraGrade) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(COLUNAS_POSTERES),
                            state = grade,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = Formas.margemHorizontal,
                                end = Formas.margemHorizontal,
                                top = 16.dp,
                                bottom = 32.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                        ) {
                            itemsIndexed(animesVisiveis, key = { _, a -> a.id }) { _, anime ->
                                val id = "gp:${anime.id}"
                                val foco = remember(id) { FocusRequester() }
                                CartaoAnime(
                                    id = id,
                                    anime = anime,
                                    generoPrincipal = null,
                                    foco = foco,
                                    registro = registro,
                                    aoFocar = { focoId = id },
                                    aoClicar = {
                                        focoId = id
                                        aoAbrirAnime(anime.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CarregandoGrade(colunas: Int, proporcao: Float, topo: androidx.compose.ui.unit.Dp) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(colunas),
        modifier = Modifier.fillMaxSize().testTag("grade:carregando"),
        contentPadding = PaddingValues(start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = topo, bottom = 27.dp),
        horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
        verticalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
    ) {
        items(colunas * 3) {
            BlocoEsqueleto(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(proporcao),
                raio = Formas.cartao,
            )
        }
    }
}

@Composable
fun ErroTelaComFoco(
    mensagem: String,
    foco: FocusRequester,
    aoTentar: () -> Unit,
    detalhe: String = "Verifique sua conexão e tente novamente.",
) {
    AvisoEstado(
        titulo = mensagem,
        detalhe = detalhe,
        rotuloBotao = "Tentar de novo",
        focoBotao = foco,
        aoClicarBotao = aoTentar,
        tagBotao = "erro:tentar",
    )
}
