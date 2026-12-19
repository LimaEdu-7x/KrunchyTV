package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import java.text.Normalizer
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import coil3.compose.AsyncImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.AnimeLigado
import dev.krunchytv.tv.dados.ResultadoAniList
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.dados.classificar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val COLUNAS_EM_ALTA = 4
private const val COLUNAS_EXPLORAR = 5
private const val COLUNAS_RESULTADOS = 2

/** Chave de comparação da busca: minúsculas, sem acento e sem espaços nas pontas. */
private fun chaveBuscaSemAcento(texto: String): String =
    java.text.Normalizer.normalize(texto.trim().lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

enum class CategoriaBusca(val rotulo: String) {
    Animes("Animes"),
    Personagens("Personagens"),
    Estudios("Estúdios"),
}

sealed interface ResultadoBusca {
    val tagId: String

    data class ItemAnime(val anime: Anime) : ResultadoBusca {
        override val tagId: String get() = "bp:${anime.id}"
    }

    /** Personagem ou estúdio vindo do AniList, só depois do clique no botão. Nome e imagem são os do AniList. */
    data class ItemAniList(val indice: Int, val tipo: TipoBuscaAniList, val dado: ResultadoAniList) : ResultadoBusca {
        override val tagId: String get() = "bal:$indice"
    }
}

/** Estado da consulta ao AniList numa categoria (Personagens ou Estúdios). Sem entrada = nada foi pedido. */
internal sealed interface EstadoAniList {
    data object Carregando : EstadoAniList
    data class Ok(val itens: List<ResultadoAniList>) : EstadoAniList
    data class Erro(val mensagem: String) : EstadoAniList
}

private fun CategoriaBusca.tipoAniList(): TipoBuscaAniList? = when (this) {
    CategoriaBusca.Personagens -> TipoBuscaAniList.PERSONAGEM
    CategoriaBusca.Estudios -> TipoBuscaAniList.ESTUDIO
    CategoriaBusca.Animes -> null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelaBuscar(
    repositorio: Repositorio,
    ativa: Boolean = true,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    sinalVoltarAoTopo: Int = 0,
) {
    var consulta by rememberSaveable { mutableStateOf("") }
    val teclado = rememberSaveable(
        saver = listSaver<EstadoTeclado, Boolean>(
            save = { listOf(it.numerico, it.maiusculas) },
            restore = { EstadoTeclado(it[0], it[1]) },
        ),
    ) { EstadoTeclado() }
    var categoriaAtiva by rememberSaveable { mutableStateOf(CategoriaBusca.Animes) }
    // Trocar de categoria (ou o painel do AniList mudar de estado) entra com fade curto, sem troca seca.
    val alfaConteudo = remember { androidx.compose.animation.core.Animatable(1f) }
    val reduzirMovimentoBusca = LocalReduzirMovimento.current
    var carregandoGeneros by remember { mutableStateOf(true) }
    var buscando by remember { mutableStateOf(false) }
    var erroGeneros by remember { mutableStateOf<String?>(null) }
    var erroBusca by remember { mutableStateOf<String?>(null) }
    val erro = if (consulta.trim().isEmpty()) erroGeneros else erroBusca
    var generos by remember { mutableStateOf<List<Genero>>(emptyList()) }
    var nomesGeneros by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var emAlta by remember { mutableStateOf<List<Anime>>(emptyList()) }
    val loteInicialEmAlta = COLUNAS_EM_ALTA * 3
    var limiteEmAltaVisiveis by rememberSaveable { mutableIntStateOf(loteInicialEmAlta) }
    val emAltaVisiveis = remember(emAlta, limiteEmAltaVisiveis, loteInicialEmAlta) {
        emAlta.take(limiteEmAltaVisiveis.coerceAtLeast(loteInicialEmAlta))
    }
    var catalogoAnimes by remember { mutableStateOf<List<Anime>>(emptyList()) }
    var resultados by remember { mutableStateOf<List<Anime>>(emptyList()) }
    var sugestoes by remember { mutableStateOf<List<String>>(emptyList()) }
    val contexto = androidx.compose.ui.platform.LocalContext.current
    var historicoBusca by remember { mutableStateOf(PreferenciasApp.lerHistoricoBusca(contexto)) }
    var tentativa by remember { mutableIntStateOf(0) }
    var focarPrimeiroResultadoAposBusca by remember { mutableStateOf(false) }
    // Termo cuja busca já terminou: o foco só vai ao 1º resultado quando os resultados são do termo atual.
    var termoConcluido by remember { mutableStateOf("") }
    // AniList: nada é consultado até o usuário apertar o botão; cada categoria guarda o seu estado.
    // Voltar de um anime aberto por Personagem/Estúdio devolve a lista guardada do mesmo texto, sem tocar de novo.
    var aniList by remember { mutableStateOf<Map<CategoriaBusca, EstadoAniList>>(CacheTelas.aniListDe(consulta.trim())) }
    val focoBotaoAniList = remember { FocusRequester() }
    LaunchedEffect(consulta) { aniList = CacheTelas.aniListDe(consulta.trim()) }

    var focoId by rememberSaveable { mutableStateOf<String?>(null) }
    var focoAntesPilula by rememberSaveable { mutableStateOf<String?>(null) }
    var pilulaFocada by remember { mutableStateOf(false) }
    var focadoAgora by remember { mutableStateOf<String?>(null) }
    var ultimaLinhaTeclado by remember { mutableIntStateOf(0) }
    var teclaEm by remember { mutableLongStateOf(0L) }
    // Instante da tecla que escolheu a sugestão: se o usuário apertar outra depois, a busca
    // lenta não pode arrastar o foco de volta.
    var teclaAoEscolherSugestao by remember { mutableLongStateOf(0L) }
    var menuAberto by remember { mutableStateOf(false) }
    var menuAtivoFocado by remember { mutableStateOf(false) }
    var mudouNoMenu by remember { mutableStateOf(false) }

    val registro = remember { RegistroFoco() }
    val gradeExplorar = rememberLazyGridState()
    val listaResultados = rememberLazyListState()
    val focoPilula = remember { FocusRequester() }
    val focosMenu = remember { Aba.entries.associateWith { FocusRequester() } }
    val focoErro = remember { FocusRequester() }
    val focosCategorias = remember { CategoriaBusca.entries.associateWith { FocusRequester() } }
    DisposableEffect(Unit) {
        CategoriaBusca.entries.forEach { cat ->
            registro.registrar("cat:${cat.name}", focosCategorias.getValue(cat))
        }
        onDispose {
            CategoriaBusca.entries.forEach { cat ->
                registro.remover("cat:${cat.name}", focosCategorias.getValue(cat))
            }
        }
    }
    var pedidoFocoConteudo by remember { mutableIntStateOf(0) }
    var ultimoSinalTopoProcessado by rememberSaveable { mutableIntStateOf(sinalVoltarAoTopo) }
    val escopo = rememberCoroutineScope()

    val linhasTeclado = teclado.linhas()
    val primeiraTeclaId = "tecla:${linhasTeclado[0][0]}"

    LaunchedEffect(tentativa) {
        carregandoGeneros = true
        erroGeneros = null
        try {
            val fileirasResult = runCatching { repositorio.fileirasInicio() }
                .onFailure { if (it.cancelamentoDeVerdade()) throw it }
            val generosResult = runCatching { repositorio.generos() }
                .onFailure { if (it.cancelamentoDeVerdade()) throw it }

            val gs = generosResult.getOrDefault(emptyList())
            val fileiras = fileirasResult.getOrDefault(emptyList())
            if (fileirasResult.isFailure && generosResult.isFailure) {
                throw (fileirasResult.exceptionOrNull() ?: generosResult.exceptionOrNull()!!)
            }

            generos = gs
            nomesGeneros = gs.associate { it.id to it.nome }

            val todos = LinkedHashMap<String, Anime>()
            val fileiraDestaque = fileiras.firstOrNull {
                it.id.contains("alta", ignoreCase = true) ||
                    it.id.contains("popular", ignoreCase = true) ||
                    it.titulo.contains("alta", ignoreCase = true) ||
                    it.titulo.contains("popular", ignoreCase = true)
            }
            fileiraDestaque?.animes?.forEach { todos[it.id] = it }
            fileiras.forEach { f ->
                f.animes.forEach { todos.putIfAbsent(it.id, it) }
            }
            catalogoAnimes = todos.values.toList()
            emAlta = catalogoAnimes.take(24)
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar o catálogo na busca", e)
            erroGeneros = "Não foi possível carregar os gêneros."
        }
        carregandoGeneros = false
    }

    // Sugestões atualizam conforme o texto (inclusive vazio -> mais procuradas).
    LaunchedEffect(consulta, tentativa, historicoBusca) {
        val termo = consulta.trim()
        try {
            val doServidor = repositorio.sugestoes(termo).take(5)
            sugestoes = if (termo.isEmpty()) {
                // Com o botão de limpar, sobra uma linha a menos para as sugestões caberem na margem.
                val maximo = if (historicoBusca.isNotEmpty()) 4 else 5
                val vistos = mutableSetOf<String>()
                (historicoBusca + doServidor)
                    .filter { vistos.add(chaveBuscaSemAcento(it)) }
                    .take(maximo)
            } else {
                doServidor
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            // Sugestões são auxiliares; não travam a tela.
        }
    }

    fun registrarTermo(termo: String) {
        PreferenciasApp.registrarBusca(contexto, termo)
        historicoBusca = PreferenciasApp.lerHistoricoBusca(contexto)
    }

    // Busca com espera de 250 ms; mantém resultados anteriores na tela até os novos chegarem.
    LaunchedEffect(consulta, tentativa) {
        val termo = consulta.trim()
        if (termo.isEmpty()) {
            erroBusca = null
            resultados = emptyList()
            buscando = false
            categoriaAtiva = CategoriaBusca.Animes
            return@LaunchedEffect
        }
        buscando = true
        erroBusca = null
        try {
            delay(250L)
            val encontrados = repositorio.buscar(termo)
            resultados = encontrados
            termoConcluido = termo
            buscando = false
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao buscar (${e.javaClass.simpleName})")
            erroBusca = "Não foi possível buscar."
            termoConcluido = termo
            buscando = false
        }
    }

    LaunchedEffect(categoriaAtiva, aniList[categoriaAtiva]?.let { it::class }) {
        if (reduzirMovimentoBusca) {
            alfaConteudo.snapTo(1f)
        } else {
            alfaConteudo.snapTo(0.25f)
            alfaConteudo.animateTo(1f, tweenMov(180, reduzirMovimentoBusca))
        }
    }
    val resultadosFiltrados = remember(resultados, categoriaAtiva, aniList) {
        val tipo = categoriaAtiva.tipoAniList()
        if (tipo == null) {
            resultados.map { ResultadoBusca.ItemAnime(it) }
        } else {
            // Personagens e Estúdios só existem com a resposta real do AniList (nunca inventados).
            (aniList[categoriaAtiva] as? EstadoAniList.Ok)?.itens.orEmpty()
                .mapIndexed { i, r -> ResultadoBusca.ItemAniList(i, tipo, r) }
        }
    }

    // Resultado do AniList chegou com itens: se o foco ainda está no botão (teclas consumidas não o tiram de lá) ou vazio, vai ao 1º cartão; se o usuário saiu dali, não rouba.
    var focarResultadoAniList by remember { mutableStateOf(false) }
    // Foco real: o botão "Buscar no AniList" ainda o tem, ou a coluna da tela e o menu não têm foco nenhum.
    var botaoAniListFocado by remember { mutableStateOf(false) }
    var colunaComFoco by remember { mutableStateOf(false) }
    // Aviso curto no padrão do app (AvisoToastTV); o foco fica no cartão.
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }
    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0) {
            delay(2400L)
            avisoToast = null
        }
    }
    fun mostrarAvisoBusca(mensagem: String) {
        avisoToast = mensagem
        avisoSeq++
    }
    // Cartões com a procura na Crunchyroll em andamento (um pedido por cartão; o repositório serializa).
    var procurando by remember { mutableStateOf(setOf<String>()) }
    fun guardarObra(categoria: CategoriaBusca, termo: String, indice: Int, nome: String, j: Int, nova: AnimeLigado) {
        val ok = aniList[categoria] as? EstadoAniList.Ok ?: return
        val r = ok.itens.getOrNull(indice)?.takeIf { it.nome == nome && j in it.animes.indices } ?: return
        val novo = EstadoAniList.Ok(
            ok.itens.toMutableList().also { it[indice] = r.copy(animes = r.animes.toMutableList().also { a -> a[j] = nova }) },
        )
        aniList = aniList + (categoria to novo)
        CacheTelas.guardarAniList(termo, categoria, novo)
    }
    // OK no cartão do AniList: abre o anime achado; senão procura na hora só as obras ainda não procuradas.
    fun aoConfirmarEntidade(id: String, item: ResultadoBusca.ItemAniList) {
        focoId = id
        item.dado.animes.firstOrNull { it.animeId != null }?.animeId?.let { aoAbrirAnime(it); return }
        if (id in procurando) return
        if (item.dado.animes.isEmpty()) {
            mostrarAvisoBusca("Nenhum anime ligado a " + if (item.tipo == TipoBuscaAniList.ESTUDIO) "este estúdio" else "este personagem")
            return
        }
        val pendentes = item.dado.animes.withIndex().filter { !it.value.procurado }
        if (pendentes.isEmpty()) { mostrarAvisoBusca("Não encontrado na Crunchyroll"); return }
        val categoria = categoriaAtiva
        val termo = consulta.trim()
        procurando = procurando + id
        escopo.launch {
            var achado: String? = null
            var falha: String? = null
            try {
                for ((j, obra) in pendentes) {
                    val nova = repositorio.procurarObraAniList(obra)
                    guardarObra(categoria, termo, item.indice, item.dado.nome, j, nova)
                    if (nova.animeId != null) { achado = nova.animeId; break }
                }
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                falha = e.message?.takeIf { it.isNotBlank() } ?: classificar(e).mensagem
            } finally {
                procurando = procurando - id
            }
            // Saiu do cartão ou da tela durante a procura: o resultado fica guardado, mas nada abre sozinho.
            if (!ativa || focadoAgora != id || categoriaAtiva != categoria || menuAberto || pilulaFocada) return@launch
            when {
                falha != null -> mostrarAvisoBusca(falha)
                achado != null -> aoAbrirAnime(achado)
                else -> mostrarAvisoBusca("Não encontrado na Crunchyroll")
            }
        }
    }
    fun buscarNoAniList() {
        val tipo = categoriaAtiva.tipoAniList() ?: return
        val categoria = categoriaAtiva
        val termo = consulta.trim()
        if (termo.isEmpty() || aniList[categoria] is EstadoAniList.Carregando) return
        aniList = aniList + (categoria to EstadoAniList.Carregando)
        escopo.launch {
            val novo = try {
                EstadoAniList.Ok(repositorio.buscarNoAniList(termo, tipo))
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                EstadoAniList.Erro(e.message?.takeIf { it.isNotBlank() } ?: classificar(e).mensagem)
            }
            // Se o texto mudou no caminho, a resposta é de outra busca: o efeito da consulta já limpou o estado.
            if (consulta.trim() == termo) {
                aniList = aniList + (categoria to novo)
                if (novo is EstadoAniList.Ok) CacheTelas.guardarAniList(termo, categoria, novo)
                if (novo is EstadoAniList.Ok && novo.itens.isNotEmpty() && categoria == categoriaAtiva &&
                    (botaoAniListFocado || (!colunaComFoco && !menuAtivoFocado && !mudouNoMenu))
                ) {
                    focarResultadoAniList = true
                }
            }
        }
    }
    LaunchedEffect(focarResultadoAniList) {
        if (!focarResultadoAniList) return@LaunchedEffect
        listaResultados.scrollToItem(0, 0)
        tentarFocarRepetindo(8) { registro.focar("bal:0") }
        focarResultadoAniList = false
    }

    // R21 E3: ao escolher uma sugestão pré-preenchida, move o foco para o 1º resultado
    // assim que a busca concluir (em vez de perder o foco para a pílula do topo).
    // A marca NÃO é chave do efeito: zerá-la antes de focar cancelaria o próprio efeito na
    // recomposição. Ela só é gasta no fim (focou, desistiu no limite ou o usuário apertou tecla),
    // e os resultados são lidos pelo valor atual para uma recarga não interromper as tentativas.
    val resultadosAtuais by rememberUpdatedState(resultadosFiltrados)
    val teclaEmAtual by rememberUpdatedState(teclaEm)
    LaunchedEffect(buscando, termoConcluido) {
        if (!focarPrimeiroResultadoAposBusca || buscando || consulta.trim().isEmpty() ||
            termoConcluido != consulta.trim()
        ) {
            return@LaunchedEffect
        }
        val termo = consulta.trim()
        // A tecla que pediu a busca: qualquer tecla nova depois dela cancela o foco automático.
        val teclaNoInicio = teclaAoEscolherSugestao
        listaResultados.scrollToItem(0, 0)
        tentarFocarRepetindo(
            tentativas = 30,
            intervaloMs = 32L,
            continuar = {
                !menuAberto && focarPrimeiroResultadoAposBusca &&
                    consulta.trim() == termo && teclaEmAtual == teclaNoInicio &&
                    resultadosAtuais.isNotEmpty()
            },
        ) {
            // A lista de resultados compõe depois (imagens): tenta por ~1 s, não 8 quadros.
            registro.focar(resultadosAtuais.first().tagId)
        }
        focarPrimeiroResultadoAposBusca = false
    }

    fun abrirMenuLateral() {
        if (!pilulaFocada && !menuAberto) {
            focoAntesPilula = focoId ?: primeiraTeclaId
        }
        pilulaFocada = false
        menuAtivoFocado = false
        mudouNoMenu = false
        menuAberto = true
    }

    fun irParaColunaDireita(linhaOrigem: Int = ultimaLinhaTeclado) {
        ultimaLinhaTeclado = linhaOrigem
        val termo = consulta.trim()
        if (termo.isEmpty()) {
            if (emAlta.isNotEmpty()) {
                val alvo = emAlta.getOrNull(linhaOrigem * COLUNAS_EM_ALTA) ?: emAlta.firstOrNull()
                if (alvo != null) {
                    registro.focar("emAlta:${alvo.id}")
                }
            } else {
                val alvo = generos.getOrNull(linhaOrigem * COLUNAS_EXPLORAR) ?: generos.firstOrNull()
                if (alvo != null) {
                    registro.focar("g:${alvo.id}")
                }
            }
        } else {
            val alvo = resultadosFiltrados.getOrNull(linhaOrigem * COLUNAS_RESULTADOS)
                ?: resultadosFiltrados.firstOrNull()
            if (alvo != null) {
                registro.focar(alvo.tagId)
            } else {
                focosCategorias.getValue(categoriaAtiva).tentarFocar()
            }
        }
    }

    fun voltarParaTecladoNaLinha(linha: Int) {
        val linhaAlvo = linha.coerceIn(0, linhasTeclado.lastIndex + 1)
        if (linhaAlvo <= linhasTeclado.lastIndex) {
            val ultimaTeclaDaLinha = linhasTeclado[linhaAlvo].last()
            if (registro.focar("tecla:$ultimaTeclaDaLinha")) return
        }
        if (registro.focar("tecla:limpar")) return
        registro.focar(primeiraTeclaId)
    }

    LaunchedEffect(menuAberto) {
        if (menuAberto && !mudouNoMenu) {
            tentarFocarRepetindo(tentativas = 6, continuar = { menuAberto && !mudouNoMenu }) {
                focosMenu.getValue(abaAtiva).tentarFocar()
            }
        }
    }

    LaunchedEffect(erro) {
        if (erro != null) {
            menuAberto = false
            tentarFocarRepetindo(tentativas = 4) { focoErro.tentarFocar() }
        }
    }

    var voltouDaPilha by remember { mutableStateOf(false) }
    LaunchedEffect(ativa, carregandoGeneros, menuAberto, pedidoFocoConteudo) {
        if (!ativa) {
            voltouDaPilha = true
            focadoAgora = null
            return@LaunchedEffect
        }
        if (erro != null || menuAberto || mudouNoMenu) return@LaunchedEffect
        val id = focoId
        if (id != null) {
            if ((id.startsWith("g:") || id.startsWith("emAlta:")) && carregandoGeneros) return@LaunchedEffect
            if (id.startsWith("emAlta:") && consulta.trim().isEmpty()) {
                val indice = emAlta.indexOfFirst { "emAlta:${it.id}" == id }.coerceAtLeast(0)
                val necessario = (indice + COLUNAS_EM_ALTA * 2).coerceAtMost(emAlta.size)
                if (necessario > limiteEmAltaVisiveis) {
                    limiteEmAltaVisiveis = necessario
                }
                gradeExplorar.scrollToItem(indice)
            } else if (id.startsWith("g:") && consulta.trim().isEmpty()) {
                val indice = generos.indexOfFirst { "g:${it.id}" == id }.coerceAtLeast(0)
                gradeExplorar.scrollToItem(indice)
            } else if ((id.startsWith("bp:") || id.startsWith("bal:")) && consulta.trim().isNotEmpty()) {
                val indice = resultadosFiltrados.indexOfFirst { it.tagId == id }.coerceAtLeast(0)
                listaResultados.scrollToItem(indice / COLUNAS_RESULTADOS)
            }
            val teclaNoInicio = teclaEm
            if (voltouDaPilha) {
                repeat(4) {
                    if (focadoAgora == id || teclaEm != teclaNoInicio || menuAberto) return@LaunchedEffect
                    withFrameNanos { }
                    if (focadoAgora == id || teclaEm != teclaNoInicio || menuAberto) return@LaunchedEffect
                    registro.focar(id)
                    delay(150)
                }
                if (focadoAgora == id) return@LaunchedEffect
            } else {
                val focou = tentarFocarRepetindo(
                    tentativas = 6,
                    continuar = { focadoAgora != id && teclaEm == teclaNoInicio && !menuAberto },
                ) {
                    registro.focar(id)
                }
                if (focou || focadoAgora == id || teclaEm != teclaNoInicio || menuAberto) return@LaunchedEffect
            }
        }
        val teclaNoInicio = teclaEm
        tentarFocarRepetindo(
            tentativas = 6,
            continuar = { focadoAgora != primeiraTeclaId && teclaEm == teclaNoInicio && !menuAberto },
        ) {
            registro.focar(primeiraTeclaId)
        }
    }

    val fecharMenuBuscar: () -> Unit = {
        val destino = focoAntesPilula ?: focoId ?: primeiraTeclaId
        focoAntesPilula = null
        focoId = destino
        pilulaFocada = false
        mudouNoMenu = false
        menuAtivoFocado = false
        menuAberto = false
        focadoAgora = null
        pedidoFocoConteudo++
    }

    val sairPilulaBuscar: () -> Unit = {
        pilulaFocada = false
        val id = focoAntesPilula ?: focoId ?: primeiraTeclaId
        focoAntesPilula = null
        focoId = id
        if (!registro.focar(id)) {
            pedidoFocoConteudo++
        }
    }

    // R20 A4: Voltar com o menu aberto fecha o menu e devolve o foco ao item anterior.
    BackHandler(enabled = ativa && menuAberto) {
        fecharMenuBuscar()
    }

    BackHandler(enabled = ativa && !menuAberto && pilulaFocada) {
        sairPilulaBuscar()
    }

    BackHandler(enabled = ativa && !menuAberto && !pilulaFocada) {
        abrirMenuLateral()
    }

    fun voltarAoTopoBuscar() {
        menuAberto = false
        menuAtivoFocado = false
        mudouNoMenu = false
        focoId = primeiraTeclaId
        focadoAgora = null
        escopo.launch {
            gradeExplorar.scrollToItem(0)
            listaResultados.scrollToItem(0, 0)
            tentarFocarRepetindo(6, continuar = { !menuAberto }) { registro.focar(primeiraTeclaId) }
        }
        pedidoFocoConteudo++
    }

    LaunchedEffect(sinalVoltarAoTopo, ativa) {
        if (ativa && sinalVoltarAoTopo != ultimoSinalTopoProcessado) {
            ultimoSinalTopoProcessado = sinalVoltarAoTopo
            voltarAoTopoBuscar()
        }
    }

    LaunchedEffect(gradeExplorar, emAlta.size) {
        snapshotFlow { gradeExplorar.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collectLatest { ultimoVisivel ->
                if (ultimoVisivel + COLUNAS_EM_ALTA >= limiteEmAltaVisiveis && limiteEmAltaVisiveis < emAlta.size) {
                    limiteEmAltaVisiveis = (limiteEmAltaVisiveis + COLUNAS_EM_ALTA * 2).coerceAtMost(emAlta.size)
                }
            }
    }

    val gradeRolada by remember {
        derivedStateOf {
            gradeExplorar.firstVisibleItemIndex > 0 ||
                gradeExplorar.firstVisibleItemScrollOffset > 0 ||
                listaResultados.firstVisibleItemIndex > 0 ||
                listaResultados.firstVisibleItemScrollOffset > 0
        }
    }

    Chassi(
        abaAtiva = abaAtiva,
        aoEscolherAba = { novaAba ->
            menuAberto = false
            if (novaAba == abaAtiva) {
                voltarAoTopoBuscar()
            }
            aoEscolherAba(novaAba)
        },
        menuAberto = menuAberto,
        aoFecharMenu = fecharMenuBuscar,
        focoAbaAtiva = focosMenu.getValue(abaAtiva),
        focoPilula = focoPilula,
        pilulaVisivel = { ativa },
        veuTopoVisivel = { ativa && gradeRolada },
        aoFocarPilula = {
            if (!pilulaFocada) {
                focoAntesPilula = focoId ?: primeiraTeclaId
            }
            pilulaFocada = true
            menuAtivoFocado = false
            mudouNoMenu = false
        },
        aoAbrirMenu = ::abrirMenuLateral,
        aoSairPilula = sairPilulaBuscar,
        aoMudarFocoAba = { abaFocada ->
            if (abaFocada == abaAtiva) {
                menuAtivoFocado = true
                mudouNoMenu = false
            } else if (menuAtivoFocado) {
                mudouNoMenu = true
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = 82.dp)
                .onPreviewKeyEvent { evento ->
                    if (evento.type == KeyEventType.KeyDown) teclaEm = System.currentTimeMillis()
                    false
                }
                .onFocusChanged { colunaComFoco = it.hasFocus },
        ) {
            // Campo de texto no topo (x=84 px = 42 dp, y~180 px = 90 dp): lupa + texto 36 px (18 sp).
            // Aceita teclado físico / voz e performTextInput em testes, sem abrir teclado do sistema.
            CampoBuscaTopo(
                texto = consulta,
                aoMudarTexto = { consulta = it },
                modifier = Modifier.padding(start = 42.dp, end = 40.dp),
            )

            Spacer(Modifier.height(14.dp))

            if (erro != null) {
                ErroTelaComFoco(erro, foco = focoErro, aoTentar = { tentativa++ })
            } else {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(start = 42.dp, end = 28.dp),
                ) {
                    // COLUNA ESQUERDA: Teclado (abc/123 + 6x5 + Espaço/Apagar/Limpar) + Sugestões embaixo.
                    Column(
                        Modifier
                            .width(226.dp)
                            .fillMaxHeight(),
                    ) {
                        TecladoTv(
                            estado = teclado,
                            registro = registro,
                            prefixoTecla = "tecla:",
                            prefixoAba = "teclado:",
                            aoDigitar = { consulta += it },
                            aoEspaco = {
                                if (consulta.isNotEmpty() && !consulta.endsWith(" ")) consulta += " "
                            },
                            aoApagar = { if (consulta.isNotEmpty()) consulta = consulta.dropLast(1) },
                            aoLimpar = {
                                consulta = ""
                                erroBusca = null
                            },
                            aoFocar = { tag, linha ->
                                if (linha == null) pilulaFocada = false
                                menuAtivoFocado = false
                                mudouNoMenu = false
                                focoId = tag
                                focadoAgora = tag
                                // Presa às fileiras do abc: a volta para a coluna direita não muda entre abc e 123.
                                if (linha != null) ultimaLinhaTeclado = linha.coerceAtMost(TECLAS_ABC.lastIndex)
                            },
                            aoSairCima = { focoPilula.tentarFocar() },
                            aoSairBaixo = { if (sugestoes.isNotEmpty()) registro.focar("sugestao:0") },
                            aoSairEsquerda = ::abrirMenuLateral,
                            aoSairDireita = { irParaColunaDireita(it.coerceAtMost(TECLAS_ABC.lastIndex)) },
                        )

                        Spacer(Modifier.height(8.dp))

                        // SUGESTÕES EMBAIXO do teclado (até 5, uma por linha, texto 24 px = 12 sp, foco em pílula clara).
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            sugestoes.forEachIndexed { indice, textoSugestao ->
                                val tag = "sugestao:$indice"
                                val foco = remember(tag) { FocusRequester() }
                                ItemSugestao(
                                    texto = textoSugestao,
                                    termoDigitado = consulta.trim(),
                                    foco = foco,
                                    registro = registro,
                                    tag = tag,
                                    aoFocar = {
                                        menuAtivoFocado = false
                                        mudouNoMenu = false
                                        focoId = tag
                                        focadoAgora = tag
                                    },
                                    aoSubir = {
                                        if (indice == 0) {
                                            registro.focar("tecla:espaco")
                                        } else {
                                            registro.focar("sugestao:${indice - 1}")
                                        }
                                    },
                                    aoDescer = {
                                        if (indice < sugestoes.lastIndex) {
                                            registro.focar("sugestao:${indice + 1}")
                                        } else if (consulta.trim().isEmpty() && historicoBusca.isNotEmpty()) {
                                            registro.focar("limparHistorico")
                                        }
                                    },
                                    aoEsquerda = ::abrirMenuLateral,
                                    aoDireita = { irParaColunaDireita(indice.coerceAtMost(3)) },
                                    aoClicar = {
                                        focarPrimeiroResultadoAposBusca = true
                                        teclaAoEscolherSugestao = teclaEm
                                        categoriaAtiva = CategoriaBusca.Animes
                                        registrarTermo(textoSugestao)
                                        consulta = textoSugestao
                                    },
                                )
                            }
                            if (consulta.trim().isEmpty() && historicoBusca.isNotEmpty()) {
                                val tag = "limparHistorico"
                                val foco = remember(tag) { FocusRequester() }
                                ItemSugestao(
                                    texto = "Limpar histórico de busca",
                                    termoDigitado = "",
                                    foco = foco,
                                    registro = registro,
                                    tag = tag,
                                    aoFocar = {
                                        menuAtivoFocado = false
                                        mudouNoMenu = false
                                        focoId = tag
                                        focadoAgora = tag
                                    },
                                    aoSubir = {
                                        if (sugestoes.isEmpty()) {
                                            registro.focar("tecla:espaco")
                                        } else {
                                            registro.focar("sugestao:${sugestoes.lastIndex}")
                                        }
                                    },
                                    aoDescer = {},
                                    aoEsquerda = ::abrirMenuLateral,
                                    aoDireita = { irParaColunaDireita(0) },
                                    aoClicar = {
                                        PreferenciasApp.limparHistoricoBusca(contexto)
                                        historicoBusca = emptyList()
                                    },
                                )
                            }
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    // COLUNA DIREITA (a partir de x = 592 px = 296 dp, com 14 dp de folga à esquerda para foco 1,05 + sombra).
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        val termo = consulta.trim()
                        if (termo.isEmpty()) {
                            if (carregandoGeneros) {
                                CarregandoGrade(colunas = COLUNAS_EM_ALTA, proporcao = 2f / 3f, topo = 4.dp)
                            } else if (emAlta.isNotEmpty()) {
                                val focoEmAlta = focadoAgora?.startsWith("emAlta:") == true
                                val subidaEmAlta by animateDpAsState(
                                    targetValue = if (focoEmAlta) deslocamentoTituloFileiraDp(195f, 1.10f).dp else 0.dp,
                                    animationSpec = tweenMov(180),
                                    label = "subidaTituloEmAlta",
                                )
                                Texto(
                                    texto = "Em alta",
                                    estilo = Textos.tituloFileira.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                                    cor = Cores.texto,
                                    modifier = Modifier
                                        .padding(start = 14.dp, bottom = 10.dp)
                                        .graphicsLayer { translationY = -subidaEmAlta.toPx() }
                                        .testTag("titulo:emAlta"),
                                )
                                val regraGrade = lembrarRegraRolagemGrade()
                                CompositionLocalProvider(LocalBringIntoViewSpec provides regraGrade) {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(COLUNAS_EM_ALTA),
                                        state = gradeExplorar,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight()
                                            .testTag("buscar:emAlta"),
                                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 24.dp, bottom = 36.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(18.dp),
                                    ) {
                                        itemsIndexed(emAltaVisiveis, key = { _, anime -> anime.id }) { indice, anime ->
                                            val tag = "emAlta:${anime.id}"
                                            val foco = remember(tag) { FocusRequester() }
                                            val coluna = indice % COLUNAS_EM_ALTA
                                            val linha = indice / COLUNAS_EM_ALTA
                                            val generoPrincipal = anime.generos.firstOrNull()?.let { nomesGeneros[it] }
                                            Box(
                                                Modifier.onPreviewKeyEvent { evento ->
                                                    if (linha == 0 && evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionUp) {
                                                        focoPilula.tentarFocar()
                                                        true
                                                    } else false
                                                },
                                            ) {
                                                CartaoAnime(
                                                    id = tag,
                                                    anime = anime,
                                                    generoPrincipal = generoPrincipal,
                                                    foco = foco,
                                                    registro = registro,
                                                    aoFocar = {
                                                        menuAtivoFocado = false
                                                        mudouNoMenu = false
                                                        focoId = tag
                                                        focadoAgora = tag
                                                    },
                                                    aoClicar = {
                                                        focoId = tag
                                                        aoAbrirAnime(anime.id)
                                                    },
                                                    aoEsquerda = if (coluna == 0) {
                                                        { voltarParaTecladoNaLinha(linha) }
                                                    } else null,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (generos.isNotEmpty()) {
                                val focoNoExplorar = focadoAgora?.startsWith("g:") == true
                                val subidaExplorar by animateDpAsState(
                                    targetValue = if (focoNoExplorar) deslocamentoTituloFileiraDp(165f, 1.10f).dp else 0.dp,
                                    animationSpec = tweenMov(180),
                                    label = "subidaTituloExplorar",
                                )
                                Texto(
                                    texto = "Explorar",
                                    estilo = Textos.tituloFileira.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                                    cor = Cores.texto,
                                    modifier = Modifier
                                        .padding(start = 14.dp, bottom = 10.dp)
                                        .graphicsLayer { translationY = -subidaExplorar.toPx() }
                                        .testTag("titulo:explorar"),
                                )
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(COLUNAS_EXPLORAR),
                                    state = gradeExplorar,
                                    modifier = Modifier.width(638.dp).fillMaxHeight(),
                                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 24.dp, bottom = 36.dp),
                                    horizontalArrangement = Arrangement.spacedBy(15.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    itemsIndexed(generos, key = { _, g -> g.id }) { indice, genero ->
                                        val foco = remember(genero.id) { FocusRequester() }
                                        val coluna = indice % COLUNAS_EXPLORAR
                                        val linha = indice / COLUNAS_EXPLORAR
                                        CartaoGeneroExplorar(
                                            genero = genero,
                                            indice = indice,
                                            foco = foco,
                                            registro = registro,
                                            aoFocar = {
                                                menuAtivoFocado = false
                                                mudouNoMenu = false
                                                focoId = "g:${genero.id}"
                                                focadoAgora = "g:${genero.id}"
                                            },
                                            aoClicar = {
                                                focoId = "g:${genero.id}"
                                                aoAbrirGenero(genero.id)
                                            },
                                            aoEsquerda = if (coluna == 0) {
                                                { voltarParaTecladoNaLinha(linha) }
                                            } else null,
                                            aoSubir = if (linha == 0) {
                                                { focoPilula.tentarFocar() }
                                            } else null,
                                        )
                                    }
                                }
                            }
                        } else {
                            // Abas de categoria em pílula (altura 66 px = 33 dp), alinhadas com x=592 px.
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(start = 14.dp),
                            ) {
                                CategoriaBusca.entries.forEachIndexed { idxCat, categoria ->
                                    AbaCategoriaBusca(
                                        rotulo = categoria.rotulo,
                                        ativa = categoria == categoriaAtiva,
                                        foco = focosCategorias.getValue(categoria),
                                        tag = "buscar:cat:${categoria.name}",
                                        aoFocar = {
                                            menuAtivoFocado = false
                                            mudouNoMenu = false
                                            focoId = "buscar:cat:${categoria.name}"
                                            focadoAgora = "buscar:cat:${categoria.name}"
                                        },
                                        aoSubir = { focoPilula.tentarFocar() },
                                        aoDescer = {
                                            val primeiro = resultadosFiltrados.firstOrNull()
                                            if (primeiro != null) registro.focar(primeiro.tagId)
                                            else if (categoria != CategoriaBusca.Animes) focoBotaoAniList.tentarFocar()
                                        },
                                        aoEsquerda = {
                                            if (idxCat == 0) {
                                                voltarParaTecladoNaLinha(0)
                                            } else {
                                                focosCategorias.getValue(CategoriaBusca.entries[idxCat - 1]).tentarFocar()
                                            }
                                        },
                                        aoDireita = {
                                            if (idxCat < CategoriaBusca.entries.lastIndex) {
                                                focosCategorias.getValue(CategoriaBusca.entries[idxCat + 1]).tentarFocar()
                                            }
                                        },
                                        aoClicar = {
                                            categoriaAtiva = categoria
                                            escopo.launch { listaResultados.scrollToItem(0, 0) }
                                        },
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            when {
                                categoriaAtiva != CategoriaBusca.Animes && resultadosFiltrados.isEmpty() -> {
                                    PainelAniList(
                                        categoria = categoriaAtiva,
                                        termo = termo,
                                        estado = aniList[categoriaAtiva],
                                        foco = focoBotaoAniList,
                                        aoBuscar = ::buscarNoAniList,
                                        aoSubir = { focosCategorias.getValue(categoriaAtiva).tentarFocar() },
                                        aoEsquerda = { voltarParaTecladoNaLinha(0) },
                                        aoFocoNoBotao = { botaoAniListFocado = it },
                                        alfa = { alfaConteudo.value },
                                    )
                                }
                                categoriaAtiva == CategoriaBusca.Animes && buscando && resultados.isEmpty() -> {
                                    CarregandoGrade(colunas = COLUNAS_RESULTADOS, proporcao = 280f / 80f, topo = 4.dp)
                                }
                                resultadosFiltrados.isEmpty() -> {
                                    Box(
                                        Modifier.fillMaxSize().padding(start = 14.dp, top = 20.dp),
                                        contentAlignment = Alignment.TopStart,
                                    ) {
                                        Texto(
                                            texto = "Nada encontrado para “$termo”. Tente o nome original ou menos palavras.",
                                            estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                                            cor = Color.White.copy(alpha = 0.60f),
                                            modifier = Modifier.testTag("buscar:vazio"),
                                        )
                                    }
                                }
                                else -> {
                                    // R23-6: grade de 2 colunas com rolagem apenas vertical e alinhamento
                                    // por linha inteira (firstVisibleItemScrollOffset == 0), garantindo que
                                    // nenhum cartão fique cortado no topo abaixo da barra de filtros.
                                    val linhasResultados = remember(resultadosFiltrados) {
                                        resultadosFiltrados.chunked(COLUNAS_RESULTADOS)
                                    }
                                    val reduzirMovimento = LocalReduzirMovimento.current
                                    val linhasVisiveisInteiras = 3
                                    fun garantirLinhaInteiraVisivel(linhaAlvo: Int) {
                                        val primeiroVisivel = listaResultados.firstVisibleItemIndex
                                        val novoTopo = when {
                                            linhaAlvo < primeiroVisivel -> linhaAlvo
                                            linhaAlvo >= primeiroVisivel + linhasVisiveisInteiras ->
                                                (linhaAlvo - linhasVisiveisInteiras + 1).coerceAtLeast(0)
                                            else -> primeiroVisivel
                                        }
                                        if (novoTopo != primeiroVisivel || listaResultados.firstVisibleItemScrollOffset != 0) {
                                            escopo.launch {
                                                listaResultados.rolarSuavePara(novoTopo, 0, reduzirMovimento)
                                            }
                                        }
                                    }
                                    fun focarCelulaResultado(linhaDestino: Int, colDestino: Int) {
                                        val linhaSegura = linhasResultados.getOrNull(linhaDestino) ?: return
                                        val itemAlvo = linhaSegura.getOrNull(colDestino) ?: linhaSegura.lastOrNull() ?: return
                                        garantirLinhaInteiraVisivel(linhaDestino)
                                        if (!registro.focar(itemAlvo.tagId)) {
                                            escopo.launch {
                                                val topo = (linhaDestino - linhasVisiveisInteiras + 1).coerceAtLeast(0)
                                                listaResultados.scrollToItem(topo, 0)
                                                tentarFocarRepetindo(6) { registro.focar(itemAlvo.tagId) }
                                            }
                                        }
                                    }
                                    Box(Modifier.fillMaxSize().clipToBounds()) {
                                        CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica) {
                                            LazyColumn(
                                                state = listaResultados,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { alpha = alfaConteudo.value }
                                                    .testTag("buscar:resultados"),
                                                contentPadding = PaddingValues(
                                                    start = 14.dp,
                                                    end = 14.dp,
                                                    top = 24.dp,
                                                    bottom = 36.dp,
                                                ),
                                                verticalArrangement = Arrangement.spacedBy(20.dp),
                                            ) {
                                                lazyItemsIndexed(
                                                    linhasResultados,
                                                    key = { idx, _ -> "lin:${categoriaAtiva.name}:$idx" },
                                                ) { linha, itensLinha ->
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                                                    ) {
                                                        itensLinha.forEachIndexed { coluna, item ->
                                                            val id = item.tagId
                                                            val foco = remember(id) { FocusRequester() }
                                                            val aoFocarItem = {
                                                                menuAtivoFocado = false
                                                                mudouNoMenu = false
                                                                focoId = id
                                                                focadoAgora = id
                                                                garantirLinhaInteiraVisivel(linha)
                                                            }
                                                            val aoEsquerdaItem: () -> Unit = {
                                                                if (coluna == 0) {
                                                                    voltarParaTecladoNaLinha(linha + 1)
                                                                } else {
                                                                    focarCelulaResultado(linha, coluna - 1)
                                                                }
                                                            }
                                                            val aoDireitaItem: () -> Unit = {
                                                                if (coluna + 1 < itensLinha.size) {
                                                                    focarCelulaResultado(linha, coluna + 1)
                                                                }
                                                            }
                                                            val aoSubirItem: () -> Unit = {
                                                                if (linha == 0) {
                                                                    focosCategorias.getValue(categoriaAtiva).tentarFocar()
                                                                } else {
                                                                    focarCelulaResultado(linha - 1, coluna)
                                                                }
                                                            }
                                                            val aoDescerItem: () -> Unit = {
                                                                if (linha + 1 < linhasResultados.size) {
                                                                    focarCelulaResultado(linha + 1, coluna)
                                                                }
                                                            }

                                                            when (item) {
                                                                is ResultadoBusca.ItemAnime -> {
                                                                    val generoPrincipal = item.anime.generos.firstOrNull()?.let { nomesGeneros[it] }
                                                                    CartaoResultadoHorizontal(
                                                                        anime = item.anime,
                                                                        generoPrincipal = generoPrincipal,
                                                                        foco = foco,
                                                                        registro = registro,
                                                                        tag = id,
                                                                        aoFocar = aoFocarItem,
                                                                        aoEsquerda = aoEsquerdaItem,
                                                                        aoDireita = aoDireitaItem,
                                                                        aoSubir = aoSubirItem,
                                                                        aoDescer = aoDescerItem,
                                                                        aoClicar = {
                                                                            focoId = id
                                                                            aoAbrirAnime(item.anime.id)
                                                                        },
                                                                    )
                                                                }
                                                                is ResultadoBusca.ItemAniList -> {
                                                                    val ehEstudio = item.tipo == TipoBuscaAniList.ESTUDIO
                                                                    CartaoResultadoEntidade(
                                                                        titulo = item.dado.nome,
                                                                        subtitulo = (if (ehEstudio) "Estúdio" else "Personagem") + " · " +
                                                                            item.dado.animes.take(2).joinToString(", ") { it.titulo }
                                                                                .ifBlank { "sem obras listadas" },
                                                                        imagem = item.dado.imagem,
                                                                        circular = !ehEstudio,
                                                                        foco = foco,
                                                                        registro = registro,
                                                                        tag = id,
                                                                        aoFocar = aoFocarItem,
                                                                        aoEsquerda = aoEsquerdaItem,
                                                                        aoDireita = aoDireitaItem,
                                                                        aoSubir = aoSubirItem,
                                                                        aoDescer = aoDescerItem,
                                                                        // Sem animeId seguro (a procura no catálogo já terminou com a busca) não há o que abrir: avisa, sem sugerir outro anime.
                                                                        carregando = id in procurando,
                                                                        aoClicar = { aoConfirmarEntidade(id, item) },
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
                            }
                        }
                    }
                }
            }
        }
        AvisoToastTV(
            mensagem = avisoToast,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
        )
        }
    }
}

@Composable
private fun CampoBuscaTopo(
    texto: String,
    aoMudarTexto: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconeLupa(Cores.texto72, Modifier.size(18.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (texto.isEmpty()) {
                    Texto(
                        texto = "Animes, personagens, estúdios",
                        estilo = Textos.corpo.copy(fontSize = 18.sp, fontWeight = FontWeight.Normal),
                        cor = Cores.texto60,
                        maxLinhas = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = texto,
                    onValueChange = aoMudarTexto,
                    singleLine = true,
                    textStyle = Textos.corpo.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = Cores.texto,
                    ),
                    cursorBrush = SolidColor(Cores.focoFundo),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("buscar:campo"),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.14f)),
        )
    }
}

@Composable
private fun ItemSugestao(
    texto: String,
    termoDigitado: String,
    foco: FocusRequester,
    registro: RegistroFoco,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(22.dp)
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionLeft -> { aoEsquerda(); true }
                        Key.DirectionRight -> { aoDireita(); true }
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(CircleShape)
            .background(if (focado) Cores.focoFundo else Color.Transparent)
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val anotado = remember(texto, termoDigitado, focado) {
            val corDestaque = if (focado) Cores.focoTexto else Cores.texto
            val corResto = if (focado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto72
            val idx = if (termoDigitado.isNotEmpty()) {
                texto.lowercase().indexOf(termoDigitado.lowercase())
            } else -1
            buildAnnotatedString {
                if (idx >= 0) {
                    withStyle(SpanStyle(color = corResto)) { append(texto.substring(0, idx)) }
                    withStyle(SpanStyle(color = corDestaque, fontWeight = FontWeight.SemiBold)) {
                        append(texto.substring(idx, (idx + termoDigitado.length).coerceAtMost(texto.length)))
                    }
                    withStyle(SpanStyle(color = corResto)) {
                        append(texto.substring((idx + termoDigitado.length).coerceAtMost(texto.length)))
                    }
                } else {
                    withStyle(SpanStyle(color = if (focado) corDestaque else corResto)) { append(texto) }
                }
            }
        }
        androidx.tv.material3.Text(
            text = anotado,
            style = Textos.metaDestaque.copy(fontSize = 12.sp, lineHeight = 15.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AbaCategoriaBusca(
    rotulo: String,
    ativa: Boolean,
    foco: FocusRequester,
    tag: String,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val corFundo by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoFundo
            ativa -> Color.White.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
        animationSpec = tweenMov(160),
        label = "fundoCatBusca",
    )
    val corTexto by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoTexto
            ativa -> Cores.texto
            else -> Cores.texto72
        },
        animationSpec = tweenMov(160),
        label = "textoCatBusca",
    )
    Box(
        Modifier
            .height(33.dp)
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> { aoSubir(); true }
                        Key.DirectionDown -> { aoDescer(); true }
                        Key.DirectionLeft -> { aoEsquerda(); true }
                        Key.DirectionRight -> { aoDireita(); true }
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

@Composable
private fun CartaoResultadoHorizontal(
    anime: Anime,
    generoPrincipal: String?,
    foco: FocusRequester,
    registro: RegistroFoco,
    tag: String,
    aoFocar: () -> Unit,
    aoEsquerda: (() -> Unit)?,
    aoDireita: (() -> Unit)? = null,
    aoSubir: (() -> Unit)?,
    aoDescer: (() -> Unit)? = null,
    aoClicar: () -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    val escalaState = animateFloatAsState(
        targetValue = if (focado) 1.05f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaResBusca",
    )
    val alfaContornoState = animateFloatAsState(
        targetValue = if (focado) 1f else 0f,
        animationSpec = tweenMov(150),
        label = "contornoResBusca",
    )
    val forma = RoundedCornerShape(10.dp)
    val subtitulo = remember(generoPrincipal, anime.ano) {
        listOfNotNull("Série", generoPrincipal, anime.ano.takeIf { it > 0 }?.toString()).joinToString(" · ")
    }
    Row(
        Modifier
            .width(280.dp)
            .height(80.dp)
            .zIndex(if (focado) 2f else 0f)
            .graphicsLayer {
                val s = escalaState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                if (focado) {
                    val w = size.width.roundToInt()
                    val h = size.height.roundToInt()
                    if (w > 0 && h > 0) {
                        val sombra = CacheSombraCartao.obter(
                            larguraPx = w,
                            alturaPx = h,
                            raioPx = 10.dp.toPx().roundToInt(),
                            blurPx = 16.dp.toPx().roundToInt(),
                        )
                        drawImage(
                            image = sombra.bitmap,
                            dstOffset = IntOffset(-sombra.margemPx, -sombra.margemPx + 8.dp.toPx().roundToInt()),
                            dstSize = IntSize(sombra.dstLarguraPx, sombra.dstAlturaPx),
                            alpha = 0.55f,
                        )
                    }
                }
                desenharContornoSelecao(alfaContornoState.value, 10.dp.toPx())
            }
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionLeft && aoEsquerda != null -> { aoEsquerda(); true }
                        evento.key == Key.DirectionRight && aoDireita != null -> { aoDireita(); true }
                        evento.key == Key.DirectionUp && aoSubir != null -> { aoSubir(); true }
                        evento.key == Key.DirectionDown && aoDescer != null -> { aoDescer(); true }
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(forma)
            .background(if (focado) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.08f))
            .then(if (!focado) Modifier.border(1.dp, Color.White.copy(alpha = 0.06f), forma) else Modifier)
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .width(114.dp)
                .height(64.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Cores.superficie),
        ) {
            AsyncImage(
                model = anime.paisagem,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            SeloVisto(
                lembrarVisto(anime),
                Modifier.align(Alignment.TopStart).padding(top = 6.dp, start = 6.dp),
            )
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Texto(
                texto = anime.titulo,
                estilo = Textos.botao.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado) Cores.focoTexto else Cores.texto,
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Texto(
                texto = subtitulo,
                estilo = Textos.metaDestaque.copy(fontSize = 10.sp, lineHeight = 13.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto72,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CartaoResultadoEntidade(
    titulo: String,
    subtitulo: String,
    imagem: String?,
    circular: Boolean,
    foco: FocusRequester,
    registro: RegistroFoco,
    tag: String,
    aoFocar: () -> Unit,
    aoEsquerda: (() -> Unit)?,
    aoDireita: (() -> Unit)? = null,
    aoSubir: (() -> Unit)?,
    aoDescer: (() -> Unit)? = null,
    aoClicar: () -> Unit,
    carregando: Boolean = false,
) {
    var focado by remember { mutableStateOf(false) }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    val escalaState = animateFloatAsState(
        targetValue = if (focado) 1.05f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaResEntidade",
    )
    val alfaContornoState = animateFloatAsState(
        targetValue = if (focado) 1f else 0f,
        animationSpec = tweenMov(150),
        label = "contornoResEntidade",
    )
    val forma = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .width(280.dp)
            .height(80.dp)
            .zIndex(if (focado) 2f else 0f)
            .graphicsLayer {
                val s = escalaState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                desenharContornoSelecao(alfaContornoState.value, 10.dp.toPx())
            }
            .testTag(tag)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionLeft && aoEsquerda != null -> { aoEsquerda(); true }
                        evento.key == Key.DirectionRight && aoDireita != null -> { aoDireita(); true }
                        evento.key == Key.DirectionUp && aoSubir != null -> { aoSubir(); true }
                        evento.key == Key.DirectionDown && aoDescer != null -> { aoDescer(); true }
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(forma)
            .background(if (focado) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.08f))
            .then(if (!focado) Modifier.border(1.dp, Color.White.copy(alpha = 0.06f), forma) else Modifier)
            .focusable()
            .aoConfirmar(aoClicar)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (circular) {
            AsyncImage(
                model = imagem,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Cores.superficie),
            )
        } else {
            AsyncImage(
                model = imagem,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(96.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Cores.superficie),
            )
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Texto(
                texto = titulo,
                estilo = Textos.botao.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
                cor = if (focado) Cores.focoTexto else Cores.texto,
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Texto(
                texto = if (carregando) "Procurando na Crunchyroll…" else subtitulo,
                estilo = Textos.metaDestaque.copy(fontSize = 10.sp, lineHeight = 13.sp),
                cor = if (focado) Cores.focoTexto.copy(alpha = 0.72f) else Cores.texto72,
                maxLinhas = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (carregando) Modifier.testTag("$tag:procurando") else Modifier,
            )
        }
    }
}

private val CORES_GENERO_EXPLORAR = listOf(
    Color(0xFFE53935), // vermelho vibrante
    Color(0xFF00897B), // verde-azulado
    Color(0xFFFB8C00), // âmbar
    Color(0xFF8E24AA), // roxo
    Color(0xFF3949AB), // índigo
    Color(0xFFC2185B), // carmesim
    Color(0xFF00ACC1), // ciano
    Color(0xFF5E35B1), // violeta
    Color(0xFFD81B60), // rosa
    Color(0xFF43A047), // verde
    Color(0xFF1E88E5), // azul
    Color(0xFFF4511E), // laranja queimado
)

@Composable
private fun CartaoGeneroExplorar(
    genero: Genero,
    indice: Int,
    foco: FocusRequester,
    registro: RegistroFoco,
    aoFocar: () -> Unit,
    aoClicar: () -> Unit,
    aoEsquerda: (() -> Unit)?,
    aoSubir: (() -> Unit)?,
) {
    val id = "g:${genero.id}"
    var focado by remember { mutableStateOf(false) }
    DisposableEffect(id) {
        registro.registrar(id, foco)
        onDispose { registro.remover(id, foco) }
    }
    val escalaState = animateFloatAsState(
        targetValue = if (focado) 1.10f else 1f,
        animationSpec = tweenMov(180),
        label = "escalaExplorar",
    )
    val alfaSombraState = animateFloatAsState(
        targetValue = if (focado) 0.65f else 0.42f,
        animationSpec = tweenMov(180),
        label = "alfaSombraExplorar",
    )
    val offsetYSombraState = animateDpAsState(
        targetValue = if (focado) 12.dp else 6.dp,
        animationSpec = tweenMov(180),
        label = "offsetYSombraExplorar",
    )
    val corLavagem = remember(genero.id, indice) {
        when (genero.id.lowercase()) {
            "acao" -> Color(0xFFE53935)
            "aventura" -> Color(0xFF00897B)
            "comedia" -> Color(0xFFFB8C00)
            "drama" -> Color(0xFF8E24AA)
            "fantasia" -> Color(0xFF3949AB)
            "terror" -> Color(0xFFAD1457)
            "ficcao", "ficcao-cientifica" -> Color(0xFF00ACC1)
            "misterio" -> Color(0xFF5E35B1)
            "romance" -> Color(0xFFD81B60)
            "esportes" -> Color(0xFF43A047)
            "sobrenatural" -> Color(0xFF6A1B9A)
            else -> CORES_GENERO_EXPLORAR[indice % CORES_GENERO_EXPLORAR.size]
        }
    }
    val forma = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .width(110.dp)
            .height(165.dp)
            .zIndex(if (focado) 2f else 0f)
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
                        raioPx = 10.dp.toPx().roundToInt(),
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
            }
            .testTag(id)
            .focusRequester(foco)
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when {
                        evento.key == Key.DirectionLeft && aoEsquerda != null -> { aoEsquerda(); true }
                        evento.key == Key.DirectionUp && aoSubir != null -> { aoSubir(); true }
                        else -> false
                    }
                } else false
            }
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .clip(forma)
            .background(corLavagem)
            .focusable()
            .aoConfirmar(aoClicar),
    ) {
        AsyncImage(
            model = genero.imagem,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Lavagem de cor diagonal própria do gênero (~alpha 0,55).
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        0f to corLavagem.copy(alpha = 0.42f),
                        0.55f to corLavagem.copy(alpha = 0.58f),
                        1f to corLavagem.copy(alpha = 0.78f),
                    ),
                ),
        )
        // Escurecimento suave na base para contraste do nome em branco bold.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(64.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f),
                    ),
                ),
        )
        Texto(
            texto = genero.nome,
            estilo = Textos.tituloCartao.copy(
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
            cor = Color.White,
            maxLinhas = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

/**
 * Personagens e Estúdios: o app não consulta nada até o botão ser apertado. Mostra a origem dos dados,
 * o carregamento, o vazio e a mensagem de erro de verdade.
 */
@Composable
private fun PainelAniList(
    categoria: CategoriaBusca,
    termo: String,
    estado: EstadoAniList?,
    foco: FocusRequester,
    aoBuscar: () -> Unit,
    aoSubir: () -> Unit,
    aoEsquerda: () -> Unit,
    aoFocoNoBotao: (Boolean) -> Unit = {},
    alfa: () -> Float = { 1f },
) {
    val carregando = estado is EstadoAniList.Carregando
    val tipoTexto = if (categoria == CategoriaBusca.Estudios) "estúdios" else "personagens"
    var focado by remember { mutableStateOf(false) }
    val forma = RoundedCornerShape(999.dp)
    LaunchedEffect(estado) {
        // Depois da resposta (vazio ou erro) o foco continua no botão para tentar de novo.
        if (estado is EstadoAniList.Erro || estado is EstadoAniList.Ok) tentarFocarRepetindo(6) { foco.tentarFocar() }
    }
    Column(
        Modifier.fillMaxSize().graphicsLayer { this.alpha = alfa() }
            .padding(start = 14.dp, top = 20.dp, end = 14.dp).testTag("buscar:anilist:painel"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Texto(
            texto = "Dados do AniList",
            estilo = Textos.tituloFileira.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.testTag("buscar:anilist:origem"),
        )
        Texto(
            texto = "O app só consulta o AniList quando você apertar o botão, e envia apenas o texto digitado: “$termo”.",
            estilo = Textos.metaDestaque.copy(fontSize = 12.sp, lineHeight = 16.sp),
            cor = Cores.texto72,
        )
        when (estado) {
            is EstadoAniList.Carregando -> Texto(
                texto = "Buscando $tipoTexto no AniList…",
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                cor = Cores.texto,
                modifier = Modifier.testTag("buscar:anilist:carregando"),
            )
            is EstadoAniList.Erro -> Texto(
                texto = estado.mensagem,
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                cor = Color(0xFFFFB4A9),
                modifier = Modifier.testTag("buscar:anilist:erro"),
            )
            is EstadoAniList.Ok -> Texto(
                texto = "Nenhum resultado no AniList para “$termo”.",
                estilo = Textos.metaDestaque.copy(fontSize = 12.sp),
                cor = Cores.texto,
                modifier = Modifier.testTag("buscar:anilist:vazio"),
            )
            null -> Unit
        }
        run {
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .height(36.dp)
                    .clip(forma)
                    .background(if (focado) Cores.focoFundo else Color.White.copy(alpha = 0.12f))
                    .testTag("buscar:anilist:botao")
                    .focusRequester(foco)
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown) {
                            when (e.key) {
                                Key.DirectionUp -> { aoSubir(); true }
                                Key.DirectionLeft -> { aoEsquerda(); true }
                                Key.DirectionRight, Key.DirectionDown -> true
                                else -> false
                            }
                        } else false
                    }
                    .onFocusChanged { focado = it.isFocused; aoFocoNoBotao(it.isFocused) }
                    .focusable()
                    .aoConfirmar(aoBuscar)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Texto(
                    texto = when (estado) {
                        is EstadoAniList.Erro -> "Tentar de novo"
                        is EstadoAniList.Ok -> "Buscar de novo no AniList"
                        is EstadoAniList.Carregando -> "Buscando…"
                        else -> "Buscar no AniList"
                    },
                    estilo = Textos.botao.copy(fontSize = 13.sp),
                    cor = if (focado) Cores.focoTexto else Cores.texto,
                )
            }
        }
        // O botão fica no lugar durante a busca (é o alvo do foco); o clique é ignorado em buscarNoAniList.
        if (carregando) CarregandoGrade(colunas = COLUNAS_RESULTADOS, proporcao = 280f / 80f, topo = 4.dp)
    }
}
