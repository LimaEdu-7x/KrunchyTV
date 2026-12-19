@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.krunchytv.tv.dados.ItemHistoricoEpisodio
import dev.krunchytv.tv.dados.Repositorio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Tela dedicada de Histórico por episódio, com paginação, barra fina e menu de ações ao segurar OK. */
@Composable
fun TelaHistorico(
    repositorio: Repositorio,
    aoFechar: () -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAlterou: () -> Unit = {},
) {
    val reduzir = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val progresso = remember { Animatable(if (reduzir) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }

    LaunchedEffect(reduzir) {
        if (reduzir) {
            progresso.snapTo(1f)
        } else {
            progresso.animateTo(1f, tween(200, easing = CurvaMovimento))
        }
    }

    fun sairAnimado() {
        if (fechando) return
        fechando = true
        escopo.launch {
            if (!reduzir) {
                progresso.animateTo(0f, tween(160, easing = CurvaMovimento))
            }
            aoFechar()
        }
    }

    var carregando by remember { mutableStateOf(true) }
    var erro by remember { mutableStateOf<String?>(null) }
    var itens by remember { mutableStateOf<List<ItemHistoricoEpisodio>>(emptyList()) }
    var paginaAtual by remember { mutableIntStateOf(0) }
    var esgotado by remember { mutableStateOf(false) }
    var carregandoMais by remember { mutableStateOf(false) }
    var tentativa by remember { mutableIntStateOf(0) }
    var itemMenu by remember { mutableStateOf<ItemHistoricoEpisodio?>(null) }
    var ultimoFocoIndice by remember { mutableIntStateOf(0) }
    var sinalRestaurarFoco by remember { mutableIntStateOf(0) }
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }

    val listaState = rememberLazyListState()
    val focosItens = remember { mutableMapOf<Int, FocusRequester>() }
    val focoErro = remember { FocusRequester() }
    val focoVazio = remember { FocusRequester() }

    fun focoDoIndice(indice: Int): FocusRequester = focosItens.getOrPut(indice) { FocusRequester() }

    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0 && avisoToast != null) {
            delay(2400L)
            avisoToast = null
        }
    }

    LaunchedEffect(tentativa) {
        carregando = true
        erro = null
        paginaAtual = 0
        esgotado = false
        carregandoMais = false
        try {
            val pag1 = repositorio.historicoEpisodios(1)
            val vistos = HashSet<String>()
            itens = pag1.filter { vistos.add(it.episodio.id) }
            paginaAtual = 1
            if (pag1.isEmpty()) esgotado = true
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            erro = "Não foi possível carregar seu histórico."
        }
        carregando = false
    }

    fun carregarProximaPagina() {
        if (esgotado || carregandoMais || paginaAtual < 1) return
        carregandoMais = true
        val proxima = paginaAtual + 1
        escopo.launch {
            try {
                val novos = repositorio.historicoEpisodios(proxima)
                if (novos.isEmpty()) {
                    esgotado = true
                } else {
                    paginaAtual = proxima
                    val vistos = itens.map { it.episodio.id }.toHashSet()
                    val filtrados = novos.filter { vistos.add(it.episodio.id) }
                    if (filtrados.isNotEmpty()) {
                        itens = itens + filtrados
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Falha em página extra não apaga o que já está na tela.
            } finally {
                carregandoMais = false
            }
        }
    }

    LaunchedEffect(carregando, erro, itens.isEmpty()) {
        if (fechando || itemMenu != null) return@LaunchedEffect
        when {
            erro != null -> tentarFocarRepetindo(tentativas = 8) { focoErro.tentarFocar() }
            !carregando && itens.isEmpty() -> tentarFocarRepetindo(tentativas = 8) { focoVazio.tentarFocar() }
            !carregando && itens.isNotEmpty() -> {
                val idx = ultimoFocoIndice.coerceIn(0, itens.lastIndex)
                tentarFocarRepetindo(tentativas = 12) { focoDoIndice(idx).tentarFocar() }
            }
        }
    }

    LaunchedEffect(sinalRestaurarFoco) {
        if (sinalRestaurarFoco > 0 && itemMenu == null && !fechando && itens.isNotEmpty()) {
            val idx = ultimoFocoIndice.coerceIn(0, itens.lastIndex)
            tentarFocarRepetindo(tentativas = 12) { focoDoIndice(idx).tentarFocar() }
        }
    }

    BackHandler(enabled = itemMenu == null && !fechando) {
        sairAnimado()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progresso.value
                alpha = p
                val s = if (reduzir) 1f else if (fechando) 0.98f + 0.02f * p else 0.96f + 0.04f * p
                scaleX = s
                scaleY = s
            }
            .background(Cores.fundo)
            .testTag("historico:tela")
            .onPreviewKeyEvent { fechando },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = Formas.margemHorizontal, vertical = 32.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Texto(
                    texto = "Histórico",
                    estilo = Textos.tituloTela,
                    cor = Cores.texto,
                    modifier = Modifier.testTag("historico:titulo"),
                )
                if (!carregando && erro == null && itens.isNotEmpty()) {
                    Texto(
                        texto = "${itens.size} episódios",
                        estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                        cor = Cores.texto60,
                        numerosFixos = true,
                    )
                }
            }
            Spacer(Modifier.height(18.dp))

            when {
                carregando -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Texto(
                            texto = "Carregando histórico…",
                            estilo = Textos.corpo.copy(fontSize = 16.sp),
                            cor = Cores.texto72,
                            modifier = Modifier.testTag("historico:carregando"),
                        )
                    }
                }

                erro != null -> {
                    ErroTelaComFoco(
                        mensagem = erro ?: "Erro ao carregar histórico.",
                        foco = focoErro,
                        aoTentar = { tentativa++ },
                    )
                }

                itens.isEmpty() -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .testTag("historico:vazio")
                            .focusRequester(focoVazio)
                            .focusable()
                            .onPreviewKeyEvent { evento ->
                                if (evento.type == KeyEventType.KeyDown &&
                                    (evento.key == Key.Back || evento.key == Key.Escape)
                                ) {
                                    sairAnimado()
                                    true
                                } else false
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Texto(
                            texto = "Seu histórico está vazio.",
                            estilo = Textos.corpo.copy(fontSize = 16.sp),
                            cor = Cores.texto72,
                        )
                    }
                }

                else -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .focusProperties { canFocus = itemMenu == null && !fechando },
                    ) {
                        LazyColumn(
                            state = listaState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(end = 14.dp)
                                .testTag("historico:lista"),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(itens, key = { idx, it -> "${it.episodio.id}#$idx" }) { idx, item ->
                                ItemHistoricoRow(
                                    item = item,
                                    indice = idx,
                                    total = itens.size,
                                    foco = focoDoIndice(idx),
                                    aoFocar = {
                                        ultimoFocoIndice = idx
                                        if (idx >= itens.size - 4) {
                                            carregarProximaPagina()
                                        }
                                    },
                                    aoSubir = {
                                        if (idx > 0) focoDoIndice(idx - 1).tentarFocar()
                                    },
                                    aoDescer = {
                                        if (idx < itens.lastIndex) focoDoIndice(idx + 1).tentarFocar()
                                    },
                                    aoAbrir = { aoAbrirPlayer(item.anime.id, item.episodio.id) },
                                    aoSegurar = { itemMenu = item },
                                )
                            }
                        }
                        BarraRolagemFina(
                            lista = listaState,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(vertical = 6.dp)
                                .testTag("historico:barra"),
                        )
                    }
                }
            }
        }

        val alvoMenu = itemMenu
        if (alvoMenu != null) {
            val ep = alvoMenu.episodio
            val focoMenu = remember(ep.id) { FocusRequester() }
            LaunchedEffect(ep.id) {
                tentarFocarRepetindo(tentativas = 8) { focoMenu.tentarFocar() }
            }
            PopupOpcoesVidro(
                titulo = "T${ep.temporada} E${ep.numero} · ${ep.titulo}",
                subtitulo = alvoMenu.anime.titulo,
                focoInicial = focoMenu,
                tagPopup = "historico:menu",
                opcoes = listOf(
                    OpcaoPopupVidro("assistido", "Marcar como assistido") {
                        itemMenu = null
                        sinalRestaurarFoco++
                        escopo.launch {
                            try {
                                repositorio.marcarAssistido(ep.id)
                                itens = itens.map { atual ->
                                    if (atual.episodio.id == ep.id) {
                                        atual.copy(
                                            episodio = atual.episodio.copy(
                                                progressoSeg = atual.episodio.duracaoSeg.coerceAtLeast(1),
                                            ),
                                        )
                                    } else atual
                                }
                                aoAlterou()
                                avisoToast = "Marcado como assistido"
                                avisoSeq++
                            } catch (e: Exception) {
                                if (e.cancelamentoDeVerdade()) throw e
                                avisoToast = e.message?.takeIf { it.isNotBlank() } ?: "Não foi possível atualizar."
                                avisoSeq++
                            }
                        }
                    },
                    OpcaoPopupVidro("anime", "Ir para a série") {
                        itemMenu = null
                        aoAbrirAnime(alvoMenu.anime.id)
                    },
                ),
                aoFechar = {
                    itemMenu = null
                    sinalRestaurarFoco++
                },
            )
        }

        AvisoToastTV(
            mensagem = avisoToast,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
                .testTag("historico:aviso"),
        )
    }
}

@Composable
private fun ItemHistoricoRow(
    item: ItemHistoricoEpisodio,
    indice: Int,
    total: Int,
    foco: FocusRequester,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoAbrir: () -> Unit,
    aoSegurar: () -> Unit,
) {
    val reduzir = LocalReduzirMovimento.current
    var focado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(
        targetValue = if (focado) 1.02f else 1f,
        animationSpec = tweenMov(180, reduzir),
        label = "escalaItemHistorico",
    )
    val forma = RoundedCornerShape(12.dp)
    val ep = item.episodio
    val fracaoProgresso = if (ep.duracaoSeg > 0 && ep.progressoSeg > 0) {
        (ep.progressoSeg.toFloat() / ep.duracaoSeg.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val dataFormatada = remember(item.vistoEm) { formatarDataHistorico(item.vistoEm) }

    Row(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .testTag("historico:item:$indice")
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { if (indice > 0) aoSubir(); true }
                        Key.DirectionDown -> { if (indice < total - 1) aoDescer(); true }
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.06f))
            .then(if (!focado) Modifier.border(1.dp, Cores.bordaVidro, forma) else Modifier)
            .aoConfirmarOuSegurar(aoCurto = aoAbrir, aoLongo = aoSegurar)
            .focusable()
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .width(142.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(Cores.superficie),
        ) {
            AsyncImage(
                model = ep.miniatura.ifBlank { item.anime.paisagem },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (fracaoProgresso > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .testTag("historico:item:$indice:progresso"),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fracaoProgresso)
                            .background(Color(0xFFFF640A)),
                    )
                }
            }
        }

        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Texto(
                texto = "${item.anime.titulo} · T${ep.temporada} E${ep.numero}",
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.78f) else Cores.texto72,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Texto(
                texto = ep.titulo,
                estilo = Textos.tituloFileira.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                cor = if (focado) Cores.focoTexto else Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (!dataFormatada.isNullOrBlank()) {
            Texto(
                texto = dataFormatada,
                estilo = Textos.metaDestaque.copy(fontSize = 14.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto60,
                maxLinhas = 1,
                numerosFixos = true,
                modifier = Modifier.padding(end = 6.dp).testTag("historico:item:$indice:data"),
            )
        }
    }
}

private fun formatarDataHistorico(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val dataIso = raw.trim().substringBefore("T").substringBefore(" ")
    return formatarDataBR(dataIso) ?: raw.trim()
}
