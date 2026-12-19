@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.LimitesListas
import dev.krunchytv.tv.dados.classificar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Versão 0.9.10, Minha lista. Duas peças, uma só linguagem:
 *  - [TelaMinhasListas]: hub de listas (3 pôsteres inteiros por cartão) e a tela de uma lista (6 colunas);
 *  - [PainelAdicionarALista]: o "+" da página do anime (marcação múltipla, criar lista ali mesmo).
 * Tudo entra e sai com fade curto e interrompível (some com "Reduzir movimento").
 */

internal const val ID_MINHA_LISTA = "minha_lista"
private const val MAX_CARACTERES_LISTA = 40

/** "Minha lista" (watchlist) e as Crunchylists, na mesma forma para a tela. */
internal data class ListaVista(val id: String, val titulo: String, val animes: List<Anime>) {
    val especial: Boolean get() = id == ID_MINHA_LISTA
}

internal suspend fun Repositorio.listasVista(): List<ListaVista> = coroutineScope {
    val minha = async { minhaLista() }
    val outras = async { crunchylistas() }
    listOf(ListaVista(ID_MINHA_LISTA, "Minha lista", minha.await())) +
        outras.await().map { ListaVista(it.id, it.titulo, it.animes) }
}

// Minha lista e Crunchylists têm adicionar e remover explícitos: sempre pela intenção do usuário.
private suspend fun Repositorio.adicionarEm(lista: ListaVista, animeId: String) {
    if (lista.especial) adicionarNaMinhaLista(animeId) else adicionarNaLista(lista.id, animeId)
}

private suspend fun Repositorio.removerDe(lista: ListaVista, animeId: String) {
    if (lista.especial) removerDaMinhaLista(animeId) else removerDaLista(lista.id, animeId)
}

/** Aviso de falha com o que deu errado (criar, renomear, apagar...); limites dizem o que fazer. */
internal fun avisoDaLista(acao: String, erro: Throwable): String {
    val codigo = if (erro is ErroDados) erro.codigo.id else classificar(erro).id
    if (erro is ErroDados && (erro.codigo == CodigoErro.LIMITE_LISTAS || erro.codigo == CodigoErro.LIMITE_SERIES_LISTA)) {
        return "${erro.codigo.mensagem} ($codigo)"
    }
    return "Não foi possível $acao ($codigo)"
}

/** Desfaz só a lista [id]: as outras marcas, já certas na tela, ficam como estão. */
private fun reverterLista(atual: List<ListaVista>, antes: List<ListaVista>, id: String): List<ListaVista> {
    val original = antes.firstOrNull { it.id == id } ?: return atual
    return if (atual.any { it.id == id }) {
        atual.map { if (it.id == id) original else it }
    } else {
        atual.toMutableList().also { it.add(antes.indexOf(original).coerceAtMost(it.size), original) }
    }
}

private fun textoContagem(n: Int) = if (n == 1) "1 anime" else "$n animes"

private fun <T> tweenOuSnap(reduzir: Boolean, ms: Int): FiniteAnimationSpec<T> =
    if (reduzir) snap<T>() else tween<T>(ms, easing = CurvaMovimento)

// ---------------------------------------------------------------------------------------------
// Tela de Minhas listas
// ---------------------------------------------------------------------------------------------

private sealed interface Rota {
    data object Hub : Rota
    data class Lista(val id: String) : Rota
    data object NomeNova : Rota
    data class NomeRenomear(val id: String) : Rota
}

/** Rota guardada como texto: a tela sobrevive a ir para um anime e voltar. */
private val SaverRota = Saver<Rota, String>(
    save = {
        when (it) {
            Rota.Hub -> "hub"
            is Rota.Lista -> "lista:${it.id}"
            Rota.NomeNova -> "nova"
            is Rota.NomeRenomear -> "renomear:${it.id}"
        }
    },
    restore = {
        when {
            it.startsWith("lista:") -> Rota.Lista(it.removePrefix("lista:"))
            it.startsWith("renomear:") -> Rota.Lista(it.removePrefix("renomear:"))
            else -> Rota.Hub
        }
    },
)

@Composable
fun TelaMinhasListas(
    repositorio: Repositorio,
    aoFechar: () -> Unit,
    aoAbrirAnime: ((String) -> Unit)? = null,
    aoIrParaInicio: () -> Unit = aoFechar,
    aoAlterou: () -> Unit = {},
) {
    val reduzir = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    var listas by remember { mutableStateOf<List<ListaVista>?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var recarregar by remember { mutableIntStateOf(0) }
    var falhasCarga by remember { mutableIntStateOf(0) }
    // Listas criadas aqui que a leitura seguinte ainda não trouxe (a Crunchyroll pode devolver o índice velho por
    // um instante): entram na tela já e saem desta lista quando uma leitura as traz.
    var criadas by remember { mutableStateOf<List<ListaVista>>(emptyList()) }
    fun comCriadas(lidas: List<ListaVista>): List<ListaVista> {
        val faltam = criadas.filter { c -> lidas.none { it.id == c.id } }
        if (faltam.size != criadas.size) criadas = faltam
        return lidas + faltam
    }
    var rota by rememberSaveable(stateSaver = SaverRota) { mutableStateOf<Rota>(Rota.Hub) }
    var ultimoCartao by rememberSaveable { mutableStateOf<String?>(null) }
    var visoes by rememberSaveable { mutableStateOf(HashMap<String, String>()) }
    var nomesGeneros by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }
    var alterou by remember { mutableStateOf(false) }
    var salvando by remember { mutableStateOf(false) }

    fun mostrarAviso(msg: String) {
        aviso = msg
        avisoSeq++
    }
    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0) {
            delay(2200L)
            aviso = null
        }
    }
    LaunchedEffect(recarregar) {
        try {
            listas = comCriadas(repositorio.listasVista())
            erro = null
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            if (listas == null) erro = avisoDaLista("carregar suas listas", e)
            falhasCarga++
        }
    }
    LaunchedEffect(Unit) {
        nomesGeneros = runCatching { repositorio.generos() }.getOrDefault(emptyList()).associate { it.id to it.nome }
    }

    fun tentarDeNovo() {
        erro = null
        listas = null
        recarregar++
    }

    /** Muda a tela já; se a rede falhar, desfaz e avisa. */
    fun mutar(
        listaId: String,
        acao: String,
        otimista: (List<ListaVista>) -> List<ListaVista>,
        sucesso: String?,
        bloco: suspend () -> Unit,
    ) {
        val antes = listas ?: return
        listas = otimista(antes)
        escopo.launch {
            try {
                bloco()
                alterou = true
                if (sucesso != null) mostrarAviso(sucesso)
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                listas = listas?.let { reverterLista(it, antes, listaId) } ?: antes
                mostrarAviso(avisoDaLista(acao, e))
            }
        }
    }

    fun fechar() {
        if (alterou) aoAlterou()
        aoFechar()
    }

    BackHandler { fechar() }

    Box(
        Modifier
            .fillMaxSize()
            .background(FUNDO_LISTAS)
            .testTag("listas:tela")
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
    ) {
        // Primeiro a tela velha some (90 ms), depois a nova aparece: nada de duas telas misturadas.
        AnimatedContent(
            targetState = rota,
            transitionSpec = {
                if (reduzir) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(140, delayMillis = 90, easing = CurvaMovimento)) togetherWith
                        fadeOut(tween(90, easing = CurvaMovimento))
                }
            },
            label = "rotaListas",
        ) { atual ->
            val todas = listas
            when (atual) {
                Rota.Hub -> HubListas(
                    listas = todas,
                    erro = erro,
                    ultimoCartao = ultimoCartao,
                    aoAbrir = {
                        ultimoCartao = it.id
                        rota = Rota.Lista(it.id)
                    },
                    aoCriar = {
                        ultimoCartao = "criar"
                        // Crunchylists passam do limite: avisa antes de abrir o teclado (e não depois de digitar).
                        if ((todas?.count { !it.especial } ?: 0) >= LimitesListas.MAX_LISTAS) {
                            mostrarAviso("${CodigoErro.LIMITE_LISTAS.mensagem} (${CodigoErro.LIMITE_LISTAS.id})")
                        } else {
                            rota = Rota.NomeNova
                        }
                    },
                    aoTentarDeNovo = ::tentarDeNovo,
                    falhasCarga = falhasCarga,
                )
                is Rota.Lista -> {
                    val lista = todas?.firstOrNull { it.id == atual.id }
                    if (lista == null) {
                        // Enquanto as listas recarregam (voltando de um anime) não se sai da lista.
                        if (todas != null) LaunchedEffect(Unit) { rota = Rota.Hub }
                    } else {
                        VistaDeLista(
                            repositorio = repositorio,
                            lista = lista,
                            nomesGeneros = nomesGeneros,
                            aoAbrirAnime = aoAbrirAnime,
                            aoVoltar = { rota = Rota.Hub },
                            aoIrParaInicio = { if (alterou) aoAlterou(); aoIrParaInicio() },
                            aoRemover = { anime ->
                                mutar(
                                    listaId = lista.id,
                                    acao = "tirar o anime da lista",
                                    otimista = { todasAntes ->
                                        todasAntes.map { l ->
                                            if (l.id == lista.id) l.copy(animes = l.animes.filterNot { it.id == anime.id }) else l
                                        }
                                    },
                                    sucesso = "Removido de ${lista.titulo}",
                                ) { repositorio.removerDe(lista, anime.id) }
                            },
                            aoRenomear = { rota = Rota.NomeRenomear(lista.id) },
                            aoApagar = {
                                val todasAntes = comCriadas(listas.orEmpty())
                                val idxApagada = todasAntes.indexOfFirst { it.id == lista.id }
                                val restantes = todasAntes.filterNot { it.id == lista.id }
                                criadas = criadas.filterNot { it.id == lista.id }
                                ultimoCartao = restantes.getOrNull(idxApagada - 1)?.id
                                    ?: restantes.getOrNull(idxApagada)?.id
                                    ?: ID_MINHA_LISTA
                                rota = Rota.Hub
                                mutar(
                                    listaId = lista.id,
                                    acao = "apagar a lista",
                                    otimista = { todasAntes -> todasAntes.filterNot { it.id == lista.id } },
                                    sucesso = "Lista apagada",
                                ) { repositorio.apagarLista(lista.id) }
                            },
                            aoAlterouListas = {
                                alterou = true
                                recarregar++
                            },
                            mostrarAviso = ::mostrarAviso,
                            visaoInicial = visoes[lista.id].orEmpty(),
                            aoMudarVisao = { visoes = HashMap(visoes).also { m -> m[lista.id] = it } },
                        )
                    }
                }
                Rota.NomeNova -> TelaNomeLista(
                    titulo = "Nova lista",
                    inicial = "",
                    aoConcluir = { nome ->
                        if (!salvando) {
                            salvando = true
                            escopo.launch {
                                try {
                                    val id = repositorio.criarLista(nome)
                                    if (id.isNotBlank()) criadas = criadas + ListaVista(id, nome, emptyList())
                                    // Ler de novo pode devolver o índice velho (ou falhar): a lista criada entra de qualquer jeito.
                                    val lidas = try {
                                        repositorio.listasVista()
                                    } catch (e: Exception) {
                                        if (e.cancelamentoDeVerdade()) throw e
                                        null
                                    }
                                    listas = comCriadas(lidas ?: listas.orEmpty())
                                    ultimoCartao = id.ifBlank { null }
                                    alterou = true
                                    mostrarAviso("Lista criada")
                                } catch (e: Exception) {
                                    if (e.cancelamentoDeVerdade()) throw e
                                    // A lista pode ter sido criada mesmo com erro: o hub relê e mostra o que a conta tem.
                                    val lidas = try {
                                        repositorio.listasVista()
                                    } catch (e2: Exception) {
                                        if (e2.cancelamentoDeVerdade()) throw e2
                                        null
                                    }
                                    if (lidas != null) { listas = comCriadas(lidas); alterou = true }
                                    mostrarAviso(avisoDaLista("criar a lista", e))
                                }
                                salvando = false
                                rota = Rota.Hub
                            }
                        }
                    },
                    aoCancelar = { rota = Rota.Hub },
                )
                is Rota.NomeRenomear -> {
                    val lista = todas?.firstOrNull { it.id == atual.id }
                    TelaNomeLista(
                        titulo = "Renomear lista",
                        inicial = lista?.titulo.orEmpty(),
                        aoConcluir = { nome ->
                            rota = Rota.Lista(atual.id)
                            mutar(
                                listaId = atual.id,
                                acao = "renomear a lista",
                                otimista = { todasAntes ->
                                    todasAntes.map { if (it.id == atual.id) it.copy(titulo = nome) else it }
                                },
                                sucesso = "Lista renomeada",
                            ) { repositorio.renomearLista(atual.id, nome) }
                        },
                        aoCancelar = { rota = Rota.Lista(atual.id) },
                    )
                }
            }
        }
        AvisoToastTV(
            mensagem = aviso,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Hub: um cartão por lista, 3 pôsteres inteiros lado a lado
// ---------------------------------------------------------------------------------------------

/** Fundo liso do hub de listas: o degradê das bordas da grade usa a mesma cor. */
private val FUNDO_LISTAS = Color(0xFF0B0C10)
private val ALTURA_CARTAO_LISTA = 190.dp

@Composable
private fun HubListas(
    listas: List<ListaVista>?,
    erro: String?,
    ultimoCartao: String?,
    aoAbrir: (ListaVista) -> Unit,
    aoCriar: () -> Unit,
    aoTentarDeNovo: () -> Unit,
    /** Sobe a cada falha de carga: a repetição que falha antes de a tela recompor também devolve o botão. */
    falhasCarga: Int = 0,
) {
    val focos = remember { mutableMapOf<String, FocusRequester>() }
    fun focoDe(id: String) = focos.getOrPut(id) { FocusRequester() }
    val focoTentar = remember { FocusRequester() }
    val focoEsqueleto = remember { FocusRequester() }
    val aroHub = rememberAroCarregando()
    // Tentar de novo em andamento: o botão fica, focado, com "Carregando…" (o foco nunca fica vazio).
    var tentando by remember { mutableStateOf(false) }
    LaunchedEffect(erro, listas, falhasCarga) { if (erro != null || listas != null) tentando = false }
    val grade = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }

    LaunchedEffect(listas != null, erro != null, tentando, ultimoCartao, listas?.size) {
        when {
            listas != null -> {
                val alvo = ultimoCartao?.takeIf { id -> id == "criar" || listas.any { it.id == id } }
                    ?: listas.firstOrNull()?.id ?: "criar"
                // Item de grade preguiçosa fora da tela não existe: rola até ele antes de focar.
                val indice = if (alvo == "criar") listas.size else listas.indexOfFirst { it.id == alvo }
                if (indice >= 0 && grade.layoutInfo.visibleItemsInfo.none { it.index == indice }) grade.scrollToItem(indice)
                tentarFocarRepetindo(tentativas = 60) { focoDe(alvo).tentarFocar() }
            }
            erro != null || tentando -> tentarFocarRepetindo(tentativas = 12) { focoTentar.tentarFocar() }
            else -> tentarFocarRepetindo(tentativas = 12) { focoEsqueleto.tentarFocar() }
        }
    }

    Column(Modifier.fillMaxSize().padding(top = Formas.margemVertical)) {
        Texto(
            texto = "Minhas listas",
            estilo = Textos.tituloDestaque.copy(fontSize = 32.sp, lineHeight = 36.sp),
            modifier = Modifier.padding(horizontal = Formas.margemHorizontal).testTag("listas:titulo"),
        )
        Texto(
            texto = if (listas == null) " " else {
                val animes = listas.flatMap { l -> l.animes.map { it.id } }.distinct().size
                "${if (listas.size == 1) "1 lista" else "${listas.size} listas"} · ${textoContagem(animes)}"
            },
            estilo = Textos.apoio,
            cor = Cores.texto72,
            modifier = Modifier.padding(start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = 4.dp).testTag("listas:resumo"),
            numerosFixos = true,
        )
        Spacer(Modifier.height(14.dp))
        when {
            erro != null || tentando -> AvisoEstado(
                titulo = "Não foi possível carregar suas listas.",
                detalhe = "Confira a conexão e tente de novo.",
                rotuloBotao = if (tentando) "Carregando…" else "Tentar de novo",
                focoBotao = focoTentar,
                aoClicarBotao = { if (!tentando) { tentando = true; aoTentarDeNovo() } },
                tagBotao = "listas:tentar",
            )
            listas == null -> Column(
                Modifier.padding(horizontal = Formas.margemHorizontal).testTag("listas:esqueleto").alvoDeFocoCarregando(focoEsqueleto, aroHub),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Nas posições reais dos cartões: 3 colunas, 2 linhas.
                repeat(2) { linha ->
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        repeat(3) { col ->
                            BlocoEsqueleto(
                                Modifier.weight(1f).height(ALTURA_CARTAO_LISTA)
                                    .then(if (linha == 0 && col == 0) Modifier.aroNoPrimeiroBloco(aroHub, 12.dp) else Modifier),
                                raio = 12.dp,
                            )
                        }
                    }
                }
            }
            else -> ComMargemDeRolagem(36.dp, 40.dp) { LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = grade,
                modifier = Modifier.fillMaxSize().testTag("listas:grade")
                    .esmaecerBordasVerticais({ grade.canScrollBackward }, { grade.canScrollForward }, topo = 24.dp, base = 24.dp, fundo = FUNDO_LISTAS),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = 10.dp, bottom = 40.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(listas, key = { it.id }) { lista ->
                    CartaoDeLista(
                        lista = lista,
                        foco = focoDe(lista.id),
                        aoAbrir = { aoAbrir(lista) },
                    )
                }
                item(key = "criar") {
                    CartaoCriarLista(foco = focoDe("criar"), aoAbrir = aoCriar)
                }
            } }
        }
    }
}

/** Fundo e aro de foco comuns aos cartões do hub. */
@Composable
private fun Modifier.cartaoDoHub(
    focado: Boolean,
    foco: FocusRequester,
    tag: String,
    aoFocar: (Boolean) -> Unit,
    aoAbrir: () -> Unit,
): Modifier {
    val reduzir = LocalReduzirMovimento.current
    val escala by animateFloatAsState(if (focado) 1.05f else 1f, tweenOuSnap(reduzir, 180), label = "escalaCartaoLista")
    val forma = RoundedCornerShape(12.dp)
    return this
        .zIndex(if (focado) 1f else 0f)
        .graphicsLayer { scaleX = escala; scaleY = escala }
        .clip(forma)
        .background(Color.White.copy(alpha = if (focado) 0.16f else 0.07f))
        .border(if (focado) 2.dp else 1.dp, if (focado) Color.White else Cores.bordaVidro, forma)
        .testTag(tag)
        .focusRequester(foco)
        .onFocusChanged { aoFocar(it.isFocused) }
        .focusable()
        .aoConfirmar(aoAbrir)
}

@Composable
private fun CartaoDeLista(lista: ListaVista, foco: FocusRequester, aoAbrir: () -> Unit) {
    var focado by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(ALTURA_CARTAO_LISTA)
            .cartaoDoHub(focado, foco, "listas:cartao:${lista.id}", { focado = it }, aoAbrir)
            .padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(3) { i ->
                val url = lista.animes.getOrNull(i)?.poster
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.06f)),
                ) {
                    if (url != null) {
                        // Fit: o pôster inteiro, sem recorte (a caixa já é 2:3).
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().testTag("listas:cartao:${lista.id}:poster:$i"),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Texto(
            texto = lista.titulo,
            estilo = Textos.tituloCartao,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Texto(texto = textoContagem(lista.animes.size), estilo = Textos.apoio, cor = Cores.texto72, maxLinhas = 1, numerosFixos = true)
    }
}

@Composable
private fun CartaoCriarLista(foco: FocusRequester, aoAbrir: () -> Unit) {
    var focado by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .height(ALTURA_CARTAO_LISTA)
            .cartaoDoHub(focado, foco, "listas:criar", { focado = it }, aoAbrir),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Texto("+", Textos.tituloDestaque.copy(fontSize = 48.sp, lineHeight = 52.sp, fontWeight = FontWeight.Light))
        Spacer(Modifier.height(6.dp))
        Texto("Criar lista", Textos.tituloCartao, maxLinhas = 1)
    }
}

// ---------------------------------------------------------------------------------------------
// Uma lista: 6 colunas de pôster, Ordenar, Filtrar, Editar
// ---------------------------------------------------------------------------------------------

private enum class OrdemLista(val rotulo: String) {
    Recentes("Recentes"),
    Titulo("A-Z"),
    Ano("Ano"),
}

private sealed interface Janela {
    data object Ordenar : Janela
    data object Filtrar : Janela
    data object Editar : Janela
    data object ApagarLista : Janela
    data class Acoes(val anime: Anime, val focoEm: String? = null) : Janela
    data class OutraLista(val anime: Anime) : Janela
}

@Composable
private fun VistaDeLista(
    repositorio: Repositorio,
    lista: ListaVista,
    nomesGeneros: Map<String, String>,
    aoAbrirAnime: ((String) -> Unit)?,
    aoVoltar: () -> Unit,
    aoIrParaInicio: () -> Unit,
    aoRemover: (Anime) -> Unit,
    aoRenomear: () -> Unit,
    aoApagar: () -> Unit,
    aoAlterouListas: () -> Unit,
    mostrarAviso: (String) -> Unit,
    visaoInicial: String,
    aoMudarVisao: (String) -> Unit,
) {
    val reduzir = LocalReduzirMovimento.current
    // Ordenar e Filtrar vêm de quem guarda a visão da lista: sobrevivem a renomear (a tela sai e volta).
    var ordem by rememberSaveable(lista.id) {
        mutableStateOf(OrdemLista.entries.firstOrNull { it.name == visaoInicial.substringBefore('|') } ?: OrdemLista.Recentes)
    }
    var filtro by rememberSaveable(lista.id) { mutableStateOf<String?>(visaoInicial.substringAfter('|', "").ifEmpty { null }) }
    LaunchedEffect(ordem, filtro) { aoMudarVisao("${ordem.name}|${filtro.orEmpty()}") }
    var ultimoPoster by rememberSaveable(lista.id) { mutableStateOf<String?>(null) }
    var ultimoIndice by rememberSaveable(lista.id) { mutableIntStateOf(0) }
    val grade = rememberSaveable(lista.id, saver = LazyGridState.Saver) { LazyGridState() }
    var janela by remember { mutableStateOf<Janela?>(null) }
    var focoPendente by remember { mutableStateOf<String?>(null) }
    var voltarAoPoster by remember { mutableStateOf<String?>(null) }
    var saindo by remember { mutableStateOf(setOf<String>()) }
    var precisaFocoNaGrade by remember { mutableStateOf(false) }

    val generosDaLista = remember(lista.animes, nomesGeneros) {
        lista.animes.flatMap { it.generos }.distinct()
            .mapNotNull { id -> nomesGeneros[id]?.let { id to it } }
            .sortedBy { it.second }
    }
    LaunchedEffect(generosDaLista) {
        if (filtro != null && generosDaLista.none { it.first == filtro }) filtro = null
    }
    val exibidos = remember(lista.animes, ordem, filtro) {
        val base = lista.animes.filter { filtro == null || filtro in it.generos }
        when (ordem) {
            OrdemLista.Recentes -> base
            OrdemLista.Titulo -> base.sortedBy { it.titulo.lowercase() }
            OrdemLista.Ano -> base.sortedByDescending { it.ano }
        }
    }

    val focos = remember { mutableMapOf<String, FocusRequester>() }
    fun focoDe(id: String) = focos.getOrPut(id) { FocusRequester() }
    val focoOrdenar = remember { FocusRequester() }
    val focoFiltrar = remember { FocusRequester() }
    val focoEditar = remember { FocusRequester() }
    val focoVazio = remember { FocusRequester() }

    // Entrada: foco no primeiro pôster (ou no botão do estado vazio), nunca numa pílula.
    // Voltando de um anime: o pôster em que estava; se saiu da lista, o vizinho (mesmo lugar).
    LaunchedEffect(lista.id) {
        val alvo = exibidos.firstOrNull { it.id == ultimoPoster }
            ?: ultimoPoster?.let { exibidos.getOrNull(ultimoIndice.coerceAtMost(exibidos.lastIndex)) }
            ?: exibidos.firstOrNull()
        // O pôster lembrado já está na tela (a rolagem foi restaurada); só o vizinho pode estar fora.
        if (alvo != null && alvo.id != ultimoPoster) grade.scrollToItem(exibidos.indexOf(alvo))
        tentarFocarRepetindo(tentativas = 12) {
            if (alvo != null) focoDe(alvo.id).tentarFocar() else focoVazio.tentarFocar()
        }
    }
    // A grade voltou (Limpar filtro, ou saiu o último do filtro): o foco vai ao primeiro pôster.
    LaunchedEffect(precisaFocoNaGrade, exibidos.firstOrNull()?.id, saindo.isEmpty()) {
        if (precisaFocoNaGrade && saindo.isEmpty() && exibidos.isNotEmpty()) {
            // A marca só se gasta depois de focar, de desistir no limite ou de o usuário mexer: zerá-la antes
            // muda a chave deste efeito e ele cancela a si mesmo antes de a grade (lazy) compor o alvo.
            val primeiro = exibidos.first().id
            val pousoAntes = ultimoPoster
            grade.scrollToItem(0)
            tentarFocarRepetindo(tentativas = 12, continuar = { ultimoPoster == pousoAntes }) { focoDe(primeiro).tentarFocar() }
            precisaFocoNaGrade = false
        }
    }
    // Lista esvaziou ao remover: o foco vai ao botão do estado vazio.
    LaunchedEffect(exibidos.isEmpty()) {
        if (exibidos.isEmpty()) tentarFocarRepetindo(tentativas = 12) { focoVazio.tentarFocar() }
    }

    // Fechar uma janela devolve o foco a quem a abriu; se o alvo sumiu, cai no vizinho ou barra/vazio (nunca na pílula).
    val escopoFoco = rememberCoroutineScope()
    fun fecharJanela(alvo: FocusRequester?) {
        janela = null
        escopoFoco.launch {
            val voltou = alvo != null && tentarFocarRepetindo(tentativas = 12) { alvo.tentarFocar() }
            if (!voltou) {
                val posterAtual = ultimoPoster?.takeIf { id -> exibidos.any { it.id == id } }
                    ?: exibidos.firstOrNull()?.id
                tentarFocarRepetindo(tentativas = 12) {
                    when {
                        posterAtual != null -> focoDe(posterAtual).tentarFocar()
                        exibidos.isEmpty() -> focoVazio.tentarFocar()
                        else -> focoOrdenar.tentarFocar()
                    }
                }
            }
        }
    }

    BackHandler { aoVoltar() }

    Column(Modifier.fillMaxSize().padding(top = Formas.margemVertical)) {
        Texto(
            texto = lista.titulo,
            estilo = Textos.tituloDestaque.copy(fontSize = 32.sp, lineHeight = 36.sp),
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Formas.margemHorizontal).testTag("listas:lista:titulo"),
        )
        Texto(
            texto = textoContagem(lista.animes.size) +
                if (exibidos.size != lista.animes.size) " · ${exibidos.size} no filtro" else "",
            estilo = Textos.apoio,
            cor = Cores.texto72,
            modifier = Modifier.padding(start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = 4.dp).testTag("listas:lista:contagem"),
            numerosFixos = true,
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.padding(horizontal = Formas.margemHorizontal),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (lista.animes.size > 1) {
                PilulaAcao("Ordenar: ${ordem.rotulo}", "listas:ordenar", focoOrdenar) { janela = Janela.Ordenar }
            }
            if (generosDaLista.isNotEmpty()) {
                PilulaAcao(
                    "Filtrar: ${generosDaLista.firstOrNull { it.first == filtro }?.second ?: "Todos"}",
                    "listas:filtrar",
                    focoFiltrar,
                ) { janela = Janela.Filtrar }
            }
            if (!lista.especial) {
                PilulaAcao("Editar lista", "listas:editar", focoEditar) { janela = Janela.Editar }
            }
        }
        Spacer(Modifier.height(14.dp))

        if (exibidos.isEmpty()) {
            EstadoVazioLista(
                especial = lista.especial,
                porFiltro = lista.animes.isNotEmpty(),
                foco = focoVazio,
                aoClicar = {
                    if (lista.animes.isNotEmpty()) { precisaFocoNaGrade = true; filtro = null } else aoIrParaInicio()
                },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = grade,
                modifier = Modifier.fillMaxSize().testTag("listas:lista:grade"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Formas.margemHorizontal, end = Formas.margemHorizontal, top = 12.dp, bottom = 60.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                items(exibidos, key = { it.id }) { anime ->
                    val foco = focoDe(anime.id)
                    LaunchedEffect(focoPendente) {
                        if (focoPendente == anime.id) {
                            // Só limpa depois de focar: limpar antes reinicia o efeito de todos os cartões.
                            // E sempre limpa no fim (inclusive cancelado ou sem ter conseguido): um pedido que
                            // nunca foi atendido não pode roubar o foco quando este cartão voltar à tela.
                            try {
                                tentarFocarRepetindo(tentativas = 12) { foco.tentarFocar() }
                            } finally {
                                if (focoPendente == anime.id) focoPendente = null
                            }
                        }
                    }
                    PosterDaLista(
                        saindo = anime.id in saindo,
                        anime = anime,
                        foco = foco,
                        modifier = Modifier.animateItem(
                            fadeInSpec = null,
                            fadeOutSpec = tweenOuSnap(reduzir, 180),
                            placementSpec = tweenOuSnap(reduzir, 240),
                        ),
                        aoFocar = {
                            // O usuário mexeu no foco: um pedido de foco ainda pendente morre.
                            if (focoPendente != null && focoPendente != anime.id) focoPendente = null
                            ultimoPoster = anime.id
                            ultimoIndice = exibidos.indexOfFirst { it.id == anime.id }.coerceAtLeast(0)
                        },
                        aoAbrir = { aoAbrirAnime?.invoke(anime.id) },
                        aoSegurar = {
                            voltarAoPoster = anime.id
                            janela = Janela.Acoes(anime)
                        },
                    )
                }
            }
        }
    }

    fun removerComFoco(anime: Anime) {
        val i = exibidos.indexOfFirst { it.id == anime.id }
        focoPendente = exibidos.getOrNull(i + 1)?.id ?: exibidos.getOrNull(i - 1)?.id
        // O cartão some com fade (escala 0,92 e opacidade 0) e só então a grade se reorganiza.
        // Sem vizinho (último do filtro): quando a grade voltar, o foco vai ao primeiro pôster.
        if (focoPendente == null) precisaFocoNaGrade = true
        // Cada cartão tem o seu fade: um segundo "remover" não cancela o do primeiro.
        escopoFoco.launch {
            saindo = saindo + anime.id
            delay(if (reduzir) 0L else 180L)
            aoRemover(anime)
            saindo = saindo - anime.id
        }
    }

    val alvoDoPoster = voltarAoPoster?.let { focoDe(it) }
    var focoInicialEditar by remember { mutableStateOf<String?>(null) }
    when (val j = janela) {
        null -> Unit
        Janela.Ordenar -> JanelaOpcoes(
            titulo = "Ordenar por",
            tag = "listas:janela:ordenar",
            opcoes = OrdemLista.entries.map { it.name to it.rotulo },
            selecionada = ordem.name,
            aoEscolher = { id -> ordem = OrdemLista.valueOf(id); fecharJanela(focoOrdenar) },
            aoFechar = { fecharJanela(focoOrdenar) },
        )
        Janela.Filtrar -> JanelaOpcoes(
            titulo = "Filtrar por gênero",
            tag = "listas:janela:filtrar",
            opcoes = listOf("" to "Todos") + generosDaLista,
            selecionada = filtro ?: "",
            aoEscolher = { id -> filtro = id.ifEmpty { null }; fecharJanela(focoFiltrar) },
            aoFechar = { fecharJanela(focoFiltrar) },
        )
        Janela.Editar -> JanelaOpcoes(
            titulo = "Editar lista",
            tag = "listas:janela:editar",
            opcoes = listOf("renomear" to "Renomear", "apagar" to "Apagar lista"),
            selecionada = null,
            focoInicialId = focoInicialEditar,
            aoEscolher = { id ->
                if (id == "renomear") {
                    focoInicialEditar = null
                    janela = null
                    aoRenomear()
                } else {
                    focoInicialEditar = "apagar"
                    janela = Janela.ApagarLista
                }
            },
            aoFechar = {
                focoInicialEditar = null
                fecharJanela(focoEditar)
            },
        )
        Janela.ApagarLista -> JanelaConfirmar(
            titulo = "Apagar lista?",
            mensagem = "\"${lista.titulo}\" será apagada. Os animes continuam nas outras listas.",
            rotuloConfirmar = "Apagar",
            tag = "listas:janela:apagar",
            aoConfirmar = {
                focoInicialEditar = null
                janela = null
                aoApagar()
            },
            aoCancelar = { janela = Janela.Editar },
        )
        is Janela.Acoes -> JanelaOpcoes(
            titulo = j.anime.titulo,
            tag = "listas:janela:acoes",
            opcoes = listOf(
                "abrir" to "Abrir anime",
                "outra" to "Adicionar a outra lista",
                "remover" to "Remover de ${lista.titulo}",
            ),
            selecionada = null,
            focoInicialId = j.focoEm,
            aoEscolher = { id ->
                when (id) {
                    "abrir" -> { janela = null; aoAbrirAnime?.invoke(j.anime.id) }
                    "outra" -> janela = Janela.OutraLista(j.anime)
                    else -> { janela = null; removerComFoco(j.anime) }
                }
            },
            aoFechar = { fecharJanela(alvoDoPoster) },
        )
        is Janela.OutraLista -> PainelAdicionarALista(
            repositorio = repositorio,
            animeId = j.anime.id,
            tituloAnime = j.anime.titulo,
            aoFechar = { janela = Janela.Acoes(j.anime, focoEm = "outra") },
            aoMudou = { aoAlterouListas() },
            aoAviso = mostrarAviso,
            notificarNaCarga = false,
        )
    }
}

@Composable
private fun PilulaAcao(rotulo: String, tag: String, foco: FocusRequester, aoClicar: () -> Unit) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(Formas.botao)
    Box(
        Modifier
            .height(36.dp)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Cores.vidroBotao)
            .then(if (!focado) Modifier.border(1.dp, Cores.bordaVidro, forma) else Modifier)
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            rotulo,
            Textos.botao,
            if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
        )
    }
}

@Composable
private fun PosterDaLista(
    anime: Anime,
    foco: FocusRequester,
    modifier: Modifier,
    aoAbrir: () -> Unit,
    aoSegurar: () -> Unit,
    saindo: Boolean,
    aoFocar: () -> Unit = {},
) {
    val reduzir = LocalReduzirMovimento.current
    var focado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(if (focado) 1.08f else 1f, tweenOuSnap(reduzir, 180), label = "escalaPosterLista")
    val alfaRotulo by animateFloatAsState(if (focado) 1f else 0f, tweenOuSnap(reduzir, 180), label = "rotuloPosterLista")
    val alfaSaida by animateFloatAsState(if (saindo) 0f else 1f, tweenOuSnap(reduzir, 180), label = "saidaPosterLista")
    val forma = RoundedCornerShape(12.dp)
    Box(modifier) {
        Box(
            Modifier
                .width(130.dp)
                .height(195.dp)
                .zIndex(if (focado) 1f else 0f)
                .graphicsLayer {
                    val s = escala * (0.92f + 0.08f * alfaSaida)
                    scaleX = s
                    scaleY = s
                    alpha = alfaSaida
                }
                .clip(forma)
                .background(Cores.superficie)
                .then(if (focado) Modifier.border(2.dp, Color.White, forma) else Modifier)
                .testTag("listas:poster:${anime.id}")
                .focusRequester(foco)
                .onFocusChanged { focado = it.isFocused; if (it.isFocused) aoFocar() }
                .focusable()
                .aoConfirmarOuSegurar(aoCurto = aoAbrir, aoLongo = aoSegurar),
        ) {
            AsyncImage(
                model = anime.poster,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            SeloVisto(lembrarVisto(anime), Modifier.align(Alignment.TopStart).padding(top = 6.dp, start = 6.dp))
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = alfaRotulo }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(start = 8.dp, end = 8.dp, top = 28.dp, bottom = 8.dp),
            ) {
                Texto(
                    anime.titulo,
                    Textos.tituloCartao.copy(fontSize = 14.sp, lineHeight = 17.sp),
                    maxLinhas = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("listas:poster:${anime.id}:titulo"),
                )
                if (anime.ano > 0) Texto(anime.ano.toString(), Textos.apoio, Cores.texto72, maxLinhas = 1)
            }
        }
    }
}

@Composable
private fun EstadoVazioLista(especial: Boolean, porFiltro: Boolean, foco: FocusRequester, aoClicar: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = Formas.margemHorizontal).testTag("listas:vazio"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Texto(
            if (porFiltro) "Nenhum anime com esse filtro" else if (especial) "Sua lista está vazia" else "Esta lista está vazia",
            Textos.tituloTela.copy(fontSize = 24.sp),
        )
        Spacer(Modifier.height(6.dp))
        Texto(
            if (porFiltro) "Tire o filtro para ver todos." else "Adicione animes com + na página do anime.",
            Textos.corpo,
            Cores.texto72,
        )
        Spacer(Modifier.height(18.dp))
        BotaoTV(
            texto = if (porFiltro) "Limpar filtro" else "Ver Em alta",
            aoClicar = aoClicar,
            foco = foco,
            testTag = "listas:vazio:botao",
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Janelas de vidro (ordenar, filtrar, editar, ações, confirmar)
// ---------------------------------------------------------------------------------------------

/** Moldura das janelas: fundo escurecido, painel de vidro, entrada 220 ms, saída 160 ms, foco preso até sair. */
@Composable
private fun JanelaVidro(
    largura: Dp,
    tag: String,
    aoFechar: () -> Unit,
    conteudo: @Composable androidx.compose.foundation.layout.ColumnScope.(sair: (() -> Unit) -> Unit) -> Unit,
) {
    val reduzir = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val progresso = remember { Animatable(if (reduzir) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!reduzir) progresso.animateTo(1f, tween(220, easing = CurvaMovimento)) }

    val sair: (() -> Unit) -> Unit = { acao ->
        if (!fechando) {
            fechando = true
            escopo.launch {
                if (!reduzir) progresso.animateTo(0f, tween(160, easing = CurvaMovimento))
                acao()
            }
        }
    }

    BackHandler(enabled = !fechando) { sair(aoFechar) }
    val forma = RoundedCornerShape(Formas.painel)
    val alturaMax = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.70f).dp
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progresso.value }
            .background(Color.Black.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = largura, max = 480.dp)
                .heightIn(max = alturaMax)
                .graphicsLayer {
                    val s = 0.98f + 0.02f * progresso.value
                    scaleX = s
                    scaleY = s
                }
                .clip(forma)
                .background(Cores.vidroPainel)
                .border(1.dp, Cores.bordaVidro, forma)
                .testTag(tag)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            conteudo(sair)
        }
    }
}

@Composable
private fun LinhaOpcao(
    rotulo: String,
    tag: String,
    foco: FocusRequester,
    marcado: Boolean = false,
    comMais: Boolean = false,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val escala by animateFloatAsState(
        targetValue = if (focado) 1.03f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaOpcaoJanela",
    )
    val forma = RoundedCornerShape(12.dp)
    val cor = if (focado) Cores.focoTexto else Cores.texto
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = escala
                scaleY = escala
            }
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.06f))
            .testTag(tag)
            .focusRequester(foco)
            .onFocusChanged { focado = it.isFocused }
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Texto(
            rotulo,
            Textos.corpo.copy(fontSize = 16.sp, fontWeight = if (focado) FontWeight.SemiBold else FontWeight.Medium),
            cor,
            Modifier.weight(1f),
            1,
            TextOverflow.Ellipsis,
        )
        if (comMais) IconeMais(cor)
        if (marcado) IconeConfirmado(cor, Modifier.testTag("$tag:marca"))
    }
}

@Composable
private fun JanelaOpcoes(
    titulo: String,
    tag: String,
    opcoes: List<Pair<String, String>>,
    selecionada: String?,
    aoEscolher: (String) -> Unit,
    aoFechar: () -> Unit,
    focoInicialId: String? = null,
) {
    val focos = remember(opcoes) { opcoes.map { FocusRequester() } }
    LaunchedEffect(Unit) {
        val inicial = opcoes.indexOfFirst { it.first == (focoInicialId ?: selecionada) }.coerceAtLeast(0)
        tentarFocarRepetindo(tentativas = 12) { focos[inicial].tentarFocar() }
    }
    val scroll = rememberScrollState()
    JanelaVidro(largura = 420.dp, tag = tag, aoFechar = aoFechar) { sair ->
        Texto(titulo, Textos.tituloTela.copy(fontSize = 22.sp), maxLinhas = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(end = if (scroll.maxValue > 0) 10.dp else 0.dp)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                opcoes.forEachIndexed { i, (id, rotulo) ->
                    LinhaOpcao(
                        rotulo = rotulo,
                        tag = "$tag:${id.ifEmpty { "todos" }}",
                        foco = focos[i],
                        marcado = id == selecionada,
                        aoClicar = { sair { aoEscolher(id) } },
                    )
                }
            }
            BarraRolagemFina(scroll = scroll, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun JanelaConfirmar(
    titulo: String,
    mensagem: String,
    rotuloConfirmar: String,
    tag: String,
    aoConfirmar: () -> Unit,
    aoCancelar: () -> Unit,
) {
    val focoCancelar = remember { FocusRequester() }
    val focoConfirmar = remember { FocusRequester() }
    // Padrão seguro: o foco nasce no Cancelar.
    LaunchedEffect(Unit) { tentarFocarRepetindo(tentativas = 12) { focoCancelar.tentarFocar() } }
    JanelaVidro(largura = 420.dp, tag = tag, aoFechar = aoCancelar) { sair ->
        Texto(titulo, Textos.tituloTela.copy(fontSize = 22.sp))
        Texto(mensagem, Textos.corpo.copy(fontSize = 16.sp), Cores.texto72)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotaoTV(
                texto = "Cancelar",
                aoClicar = { sair(aoCancelar) },
                foco = focoCancelar,
                testTag = "$tag:nao",
                larguraMinima = 150.dp,
                modifier = Modifier.focusProperties { right = focoConfirmar },
            )
            BotaoTV(
                texto = rotuloConfirmar,
                aoClicar = { sair(aoConfirmar) },
                foco = focoConfirmar,
                testTag = "$tag:sim",
                larguraMinima = 150.dp,
                modifier = Modifier.focusProperties { left = focoCancelar },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Painel do "+" da página do anime
// ---------------------------------------------------------------------------------------------

/**
 * Marcação múltipla: OK marca ou desmarca e o painel continua aberto. A tela muda na hora; se a
 * rede falhar, a marca volta e [aoAviso] explica. [aoMudou] diz se o anime está em alguma lista.
 */
@Composable
fun PainelAdicionarALista(
    repositorio: Repositorio,
    animeId: String,
    tituloAnime: String,
    aoFechar: () -> Unit,
    aoMudou: (emAlgumaLista: Boolean) -> Unit,
    aoAviso: (String) -> Unit,
    /** Falso: abrir o painel não avisa a tela de trás (só uma marca do usuário avisa). */
    notificarNaCarga: Boolean = true,
) {
    val escopo = rememberCoroutineScope()
    var listas by remember { mutableStateOf<List<ListaVista>?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var recarregar by remember { mutableIntStateOf(0) }
    // Tentar de novo em andamento: o botão fica na tela, focado, com "Carregando…" (o foco nunca fica vazio).
    var recarregando by remember { mutableStateOf(false) }
    var criando by remember { mutableStateOf(false) }
    // Lista criada cuja adição falhou (nome e id): tentar de novo com o mesmo nome reaproveita, não duplica.
    var criadaSemAdicao by remember { mutableStateOf<Pair<String, String>?>(null) }
    var focoInicial by remember { mutableStateOf<String?>(null) }
    var pendentes by remember { mutableStateOf(setOf<String>()) }
    val focos = remember { mutableMapOf<String, FocusRequester>() }
    fun focoDe(id: String) = focos.getOrPut(id) { FocusRequester() }
    val focoTentar = remember { FocusRequester() }
    val focoEsqueleto = remember { FocusRequester() }
    val aroPainel = rememberAroCarregando()
    val estadoLista = rememberLazyListState()
    val aoMudouRef by rememberUpdatedState(aoMudou)

    var sinalFoco by remember { mutableIntStateOf(0) }
    LaunchedEffect(recarregar) {
        try {
            val carregadas = repositorio.listasVista()
            listas = carregadas
            erro = null
            recarregando = false
            if (notificarNaCarga) aoMudouRef(carregadas.any { l -> l.animes.any { it.id == animeId } })
            sinalFoco++
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            erro = avisoDaLista("carregar suas listas", e)
            recarregando = false
            sinalFoco++
        }
    }
    LaunchedEffect(sinalFoco, criando) {
        if (criando) return@LaunchedEffect
        val l = listas
        when {
            l != null -> {
                val alvo = focoInicial
                    ?: l.firstOrNull { x -> x.animes.any { it.id == animeId } }?.id
                    ?: l.firstOrNull()?.id ?: "criar"
                focoInicial = null
                // Linha fora da tela (5+ listas) não existe na lista preguiçosa: rola antes de focar,
                // senão o foco vazaria para trás do painel.
                val indice = if (alvo == "criar") l.size else l.indexOfFirst { it.id == alvo }
                if (indice >= 0 && estadoLista.layoutInfo.visibleItemsInfo.none { it.index == indice }) estadoLista.scrollToItem(indice)
                tentarFocarRepetindo(tentativas = 60) { focoDe(alvo).tentarFocar() }
            }
            erro != null -> tentarFocarRepetindo(tentativas = 12) { focoTentar.tentarFocar() }
            else -> tentarFocarRepetindo(tentativas = 12) { focoEsqueleto.tentarFocar() }
        }
    }

    fun alternar(lista: ListaVista) {
        // OK numa linha com operação em andamento não faz nada: dois pedidos seguidos se atropelariam.
        if (lista.id in pendentes) return
        val antes = listas ?: return
        val contem = lista.animes.any { it.id == animeId }
        val depois = antes.map { l ->
            if (l.id != lista.id) l
            else if (contem) l.copy(animes = l.animes.filterNot { it.id == animeId })
            else l.copy(animes = l.animes + (antes.firstNotNullOfOrNull { x -> x.animes.firstOrNull { it.id == animeId } }
                ?: Anime(animeId, tituloAnime, "", 0, emptyList(), "", false, false, "", "")))
        }
        listas = depois
        aoMudou(depois.any { l -> l.animes.any { it.id == animeId } })
        pendentes = pendentes + lista.id
        escopo.launch {
            try {
                if (contem) repositorio.removerDe(lista, animeId) else repositorio.adicionarEm(lista, animeId)
                aoAviso(if (contem) "Removido de ${lista.titulo}" else "Adicionado a ${lista.titulo}")
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                // Só esta marca volta; as outras listas, já certas, ficam como estão.
                val agora = listas?.let { reverterLista(it, antes, lista.id) } ?: antes
                listas = agora
                aoMudou(agora.any { l -> l.animes.any { it.id == animeId } })
                aoAviso(avisoDaLista(if (contem) "tirar o anime da lista" else "adicionar o anime à lista", e))
            } finally {
                pendentes = pendentes - lista.id
            }
        }
    }

    if (criando) {
        TelaNomeLista(
            titulo = "Nova lista",
            inicial = "",
            aoConcluir = { nome ->
                criando = false
                escopo.launch {
                    // Dois passos, dois erros: criar a lista e pôr o anime nela.
                    val id = criadaSemAdicao?.takeIf { it.first == nome }?.second ?: try {
                        repositorio.criarLista(nome)
                    } catch (e: Exception) {
                        if (e.cancelamentoDeVerdade()) throw e
                        focoInicial = "criar"
                        recarregar++
                        aoAviso(avisoDaLista("criar a lista", e))
                        return@launch
                    }
                    try {
                        if (id.isNotBlank()) repositorio.adicionarNaLista(id, animeId)
                        criadaSemAdicao = null
                        focoInicial = id.ifBlank { null }
                        recarregar++
                        aoAviso("Adicionado a $nome")
                    } catch (e: Exception) {
                        if (e.cancelamentoDeVerdade()) throw e
                        // A lista existe: o painel a mostra, com o foco nela, e repetir o nome não cria outra.
                        criadaSemAdicao = nome to id
                        focoInicial = id.ifBlank { "criar" }
                        recarregar++
                        aoAviso(avisoDaLista("adicionar o anime à lista \"$nome\", que foi criada", e))
                    }
                }
            },
            aoCancelar = {
                criando = false
                focoInicial = "criar"
                recarregar++
            },
        )
        return
    }

    JanelaVidro(largura = 380.dp, tag = "listas:painel", aoFechar = aoFechar) {
        Texto("Adicionar à lista", Textos.tituloTela.copy(fontSize = 24.sp), maxLinhas = 1)
        Texto(
            tituloAnime,
            Textos.apoio,
            Cores.texto72,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("listas:painel:anime"),
        )
        Spacer(Modifier.height(6.dp))
        val atual = listas
        when {
            erro != null -> {
                Texto(erro.orEmpty(), Textos.apoio, Color(0xFFFFB4A9), modifier = Modifier.testTag("listas:aviso"))
                BotaoTV(
                    texto = if (recarregando) "Carregando…" else "Tentar de novo",
                    aoClicar = { if (!recarregando) { recarregando = true; recarregar++ } },
                    foco = focoTentar,
                    testTag = "listas:tentar",
                )
            }
            atual == null -> Column(Modifier.testTag("listas:esqueleto").alvoDeFocoCarregando(focoEsqueleto, aroPainel), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    BlocoEsqueleto(
                        Modifier.fillMaxWidth().height(44.dp).then(if (i == 0) Modifier.aroNoPrimeiroBloco(aroPainel, 12.dp) else Modifier),
                        raio = 12.dp,
                    )
                }
            }
            else -> ComMargemDeRolagem(26.dp, 36.dp) { LazyColumn(
                state = estadoLista,
                // 4 linhas inteiras + metade da 5ª, esmaecida: é o aviso de que há mais listas abaixo.
                modifier = Modifier.heightIn(max = 222.dp).testTag("listas:painel:lista")
                    .esmaecerBordasVerticais({ estadoLista.canScrollBackward }, { estadoLista.canScrollForward }, topo = 20.dp, base = 30.dp, fundo = Color(0xFF1E1F25)),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(atual, key = { it.id }) { lista ->
                    LinhaOpcao(
                        rotulo = lista.titulo,
                        tag = "listas:alternar:${lista.id}",
                        foco = focoDe(lista.id),
                        marcado = lista.animes.any { it.id == animeId },
                        aoClicar = { alternar(lista) },
                    )
                }
                item(key = "criar") {
                    LinhaOpcao(
                        rotulo = "Criar nova lista",
                        tag = "listas:criar",
                        foco = focoDe("criar"),
                        comMais = true,
                        aoClicar = {
                            if (atual.count { !it.especial } >= LimitesListas.MAX_LISTAS) {
                                aoAviso("${CodigoErro.LIMITE_LISTAS.mensagem} (${CodigoErro.LIMITE_LISTAS.id})")
                            } else criando = true
                        },
                    )
                }
            } }
        }
        Spacer(Modifier.height(4.dp))
        Texto("OK marca ou desmarca · Voltar fecha", Textos.apoio, Cores.texto72)
    }
}

// ---------------------------------------------------------------------------------------------
// Nome da lista (criar e renomear), com o teclado de 6 colunas
// ---------------------------------------------------------------------------------------------

@Composable
private fun TelaNomeLista(
    titulo: String,
    inicial: String,
    aoConcluir: (String) -> Unit,
    aoCancelar: () -> Unit,
) {
    var nome by remember { mutableStateOf(inicial) }
    val nomeRef by rememberUpdatedState(nome)
    val teclado = remember { EstadoTeclado() }
    val registro = remember { RegistroFoco() }
    val focoConcluir = remember { FocusRequester() }
    var explicarVazio by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { tentarFocarRepetindo(12) { registro.focar("listas:nome:tecla:a") } }
    BackHandler(onBack = aoCancelar)

    val formaPainel = RoundedCornerShape(Formas.painel)
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0C10))
            .padding(horizontal = 40.dp, vertical = 28.dp)
            .testTag("listas:nome:tela")
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Texto(titulo, Textos.tituloTela.copy(fontSize = 28.sp, lineHeight = 32.sp), maxLinhas = 1)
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
                texto = nome.ifEmpty { "Nome da lista" },
                estilo = Textos.corpo.copy(fontSize = 18.sp),
                cor = if (nome.isEmpty()) Cores.texto60 else Cores.texto,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("listas:nome:valor"),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            TecladoTv(
                estado = teclado,
                registro = registro,
                prefixoTecla = "listas:nome:tecla:",
                prefixoAba = "listas:nome:aba:",
                aoDigitar = { if (nomeRef.length < MAX_CARACTERES_LISTA) nome = nomeRef + it },
                aoEspaco = { if (nomeRef.length < MAX_CARACTERES_LISTA) nome = nomeRef + " " },
                aoApagar = { if (nomeRef.isNotEmpty()) nome = nomeRef.dropLast(1) },
                aoLimpar = { nome = "" },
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
                Texto("${nome.length}/$MAX_CARACTERES_LISTA caracteres", Textos.apoio, Cores.texto60)
                if (explicarVazio && nome.isBlank()) {
                    Texto(
                        "Escreva um nome para a lista.",
                        Textos.apoio,
                        Color(0xFFFFB4A9),
                        modifier = Modifier.testTag("listas:nome:dica"),
                    )
                }
                BotaoTV(
                    texto = "Concluir",
                    aoClicar = { if (nomeRef.isNotBlank()) aoConcluir(nomeRef.trim()) else explicarVazio = true },
                    foco = focoConcluir,
                    testTag = "listas:nome:concluir",
                    modifier = Modifier.onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                            registro.focar("listas:nome:tecla:${teclado.linhas()[0].last()}")
                            true
                        } else false
                    },
                )
            }
        }
    }
}

/** Linha de botão focável dos painéis (usada também pela confirmação de limpar o histórico). */
@Composable
fun BotaoPainel(
    rotulo: String,
    tag: String,
    foco: FocusRequester,
    aoClicar: () -> Unit,
    cima: FocusRequester? = null,
    baixo: FocusRequester? = null,
    esquerda: FocusRequester? = null,
    direita: FocusRequester? = null,
    larguraTotal: Boolean = true,
    modificador: Modifier = Modifier,
) {
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(8.dp)
    Box(
        modificador
            .then(if (larguraTotal) Modifier.fillMaxWidth() else Modifier)
            .height(40.dp)
            .clip(forma)
            .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.08f))
            .testTag(tag)
            .focusRequester(foco)
            .focusProperties {
                up = cima ?: FocusRequester.Cancel
                down = baixo ?: FocusRequester.Cancel
                left = esquerda ?: FocusRequester.Cancel
                right = direita ?: FocusRequester.Cancel
            }
            .onFocusChanged { focado = it.isFocused }
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Texto(
            rotulo,
            Textos.apoio.copy(fontWeight = FontWeight.SemiBold),
            if (focado) Cores.focoTexto else Cores.texto,
            maxLinhas = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
