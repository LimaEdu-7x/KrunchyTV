package dev.krunchytv.tv.ui

import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.avisoDeErro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val ALTURA_DESTAQUE = 442.dp
private val FAIXA_TOPO_DESTAQUE = 122.dp
private const val INTERVALO_DESTAQUE_MS = 8_000L
private const val DURACAO_TROCA_PONTOS_MS = 400L
private const val JANELA_OK_POS_TROCA_MS = 500L
/** Quanto o carrossel espera, além dos 8 s, pela arte seguinte antes de avançar com fundo liso. */
private const val ESPERA_MAXIMA_ARTE_MS = 4_000L

internal var contadorComposicaoBlocoDestaque: Int = 0
internal var contadorDesenhoArteDestaque: Int = 0

data class DestaqueInicio(
    val anime: Anime,
    val episodioContinuar: Episodio? = null,
)

sealed interface SecaoFileira {
    data class Continuar(val itens: List<dev.krunchytv.tv.dados.Continuar>) : SecaoFileira
    data class Animes(val fileira: Fileira) : SecaoFileira
    data class Generos(val generos: List<Genero>) : SecaoFileira
    data class Vazia(val id: String, val titulo: String, val mensagem: String) : SecaoFileira
    data class Acoes(
        val id: String,
        val acoes: List<AcaoFileira>,
        val aoEscolher: (AcaoFileira) -> Unit,
    ) : SecaoFileira
}

internal data class RotulosIdiomaDestaque(val extra: String?, val metadado: String?)

internal fun rotulosIdiomaDestaque(anime: Anime): RotulosIdiomaDestaque {
    val temLegendaPt = anime.legendas.any { idioma ->
        val normalizado = idioma.lowercase()
        normalizado.contains("portugu") || normalizado.contains("pt-br") || normalizado == "pt"
    }
    val extra = when {
        anime.dublagemPtBrVerificada == true && temLegendaPt -> "Áudio e legendas em português"
        anime.dublagemPtBrVerificada == true -> "Áudio em português"
        temLegendaPt -> "Legendas em português"
        else -> null
    }
    val metadado = when {
        anime.dublagemPtBrVerificada == true && anime.legendas.isNotEmpty() -> "Dublado e legendado"
        anime.dublagemPtBrVerificada == true -> "Dublado"
        anime.legendas.isNotEmpty() -> "Legendado"
        else -> null
    }
    return RotulosIdiomaDestaque(extra, metadado)
}

/** Botão de uma fileira de ações (ex.: Minha área: criar lista, limpar histórico). */
data class AcaoFileira(val id: String, val rotulo: String)

private fun chaveDe(secao: SecaoFileira): String = when (secao) {
    is SecaoFileira.Continuar -> "continuar"
    is SecaoFileira.Animes -> secao.fileira.id
    is SecaoFileira.Generos -> "generos"
    is SecaoFileira.Vazia -> secao.id
    is SecaoFileira.Acoes -> secao.id
}

private data class AlvoFoco(val indiceListaVertical: Int, val itemHorizontal: Int, val chaveLista: String)

/** Guarda o último alvo fora da composição: ele sobrevive à recriação da tela. */
private val SaverAlvoFoco = listSaver<AlvoFoco?, Any>(
    save = { alvo ->
        if (alvo == null) emptyList()
        else listOf(alvo.indiceListaVertical, alvo.itemHorizontal, alvo.chaveLista)
    },
    restore = { valores ->
        if (valores.isEmpty()) null
        else AlvoFoco(valores[0] as Int, valores[1] as Int, valores[2] as String)
    },
)

/** Dois alvos no mesmo lugar da tela; a chave da lista pode mudar quando ela recarrega. */
private fun mesmoAlvo(a: AlvoFoco?, b: AlvoFoco?): Boolean =
    a != null && b != null && a.indiceListaVertical == b.indiceListaVertical && a.itemHorizontal == b.itemHorizontal

/**
 * Marca de restauração de foco: vale enquanto uma restauração pedida ainda não terminou.
 * Cada efeito que restaura recebe uma geração; só o efeito atual pode desarmar a marca,
 * então o `finally` de um efeito cancelado não desarma a restauração do novo.
 */
@Stable
internal class MarcaRestauracao {
    private var geracao = 0
    var ativa by mutableStateOf(false)
        private set

    fun armar() { ativa = true }
    fun desarmar() { ativa = false }

    /** Durante a restauração só o alvo pedido pode atualizar o foco lembrado. */
    fun aceita(id: String, pedido: String?): Boolean = !ativa || id == pedido

    fun iniciarEfeito(): Int = ++geracao

    fun terminarEfeito(minhaGeracao: Int) {
        if (geracao == minhaGeracao) ativa = false
    }
}


@Composable
fun TelaInicio(
    repositorio: Repositorio,
    ativa: Boolean = true,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    sinalVoltarAoTopo: Int = 0,
) {
    val perfilId = LocalPerfilAtual.current.id
    key(repositorio, perfilId) {
        TelaInicioConteudo(
            repositorio = repositorio,
            ativa = ativa,
            abaAtiva = abaAtiva,
            aoEscolherAba = aoEscolherAba,
            aoAbrirAnime = aoAbrirAnime,
            aoAbrirGenero = aoAbrirGenero,
            aoAbrirPlayer = aoAbrirPlayer,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
        )
    }
}

@Composable
private fun TelaInicioConteudo(
    repositorio: Repositorio,
    ativa: Boolean,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    sinalVoltarAoTopo: Int,
) {
    // Ao voltar para a tela, o último conteúdo carregado aparece na hora; a atualização roda por cima.
    val cacheInicial = remember { CacheTelas.inicioPara(repositorio) }
    var carregando by remember { mutableStateOf(cacheInicial == null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var continuar by remember { mutableStateOf(cacheInicial?.continuar ?: emptyList()) }
    var recomendados by remember { mutableStateOf(cacheInicial?.recomendados ?: emptyList()) }
    var fileiras by remember { mutableStateOf(cacheInicial?.fileiras ?: emptyList()) }
    var generos by remember { mutableStateOf(cacheInicial?.generos ?: emptyList()) }
    var nomesGeneros by remember { mutableStateOf(cacheInicial?.nomesGeneros ?: emptyMap()) }
    var idsMinhaLista by remember { mutableStateOf(cacheInicial?.idsMinhaLista ?: emptySet()) }
    val cacheAtual by rememberUpdatedState(
        CacheTelas.Inicio(continuar, recomendados, fileiras, generos, nomesGeneros, idsMinhaLista),
    )
    var cargaInicialTerminou by remember { mutableStateOf(false) }
    var dubladosReleituraFeita by remember { mutableStateOf(false) }
    val medicaoNs = remember { System.nanoTime() }
    var medido by remember { mutableStateOf(false) }
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }
    var tentativa by remember { mutableIntStateOf(0) }
    val escopo = rememberCoroutineScope()

    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0 && avisoToast != null) {
            delay(2400L)
            avisoToast = null
        }
    }

    var generosCarregados by remember { mutableStateOf(false) }
    var carregandoGenerosSobDemanda by remember { mutableStateOf(false) }

    LaunchedEffect(tentativa) {
        val temConteudo = continuar.isNotEmpty() || fileiras.isNotEmpty()
        if (!temConteudo) carregando = true
        erro = null
        generosCarregados = false
        try {
            // As chamadas independentes vão juntas: o primeiro conteúdo espera a mais lenta, não a soma.
            // runCatching dentro do async: falha vira valor, não cancela a tela (sem crash).
            val continuarNovo = async { runCatching { repositorio.continuar().toList() } }
            val fileirasNovas = async { runCatching { repositorio.fileirasInicio() } }
            val recomendadosNovos = async {
                runCatching { repositorio.recomendacoes() }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
            }
            val generosNovos = async {
                runCatching { repositorio.generos() }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
            }
            val minhaListaNova = async {
                runCatching { repositorio.minhaLista().map { it.id }.toSet() }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptySet())
            }
            continuar = continuarNovo.await().getOrThrow()
            fileiras = fileirasNovas.await().getOrThrow()
            recomendados = recomendadosNovos.await()
            val listaGeneros = generosNovos.await()
            nomesGeneros = listaGeneros.associate { it.id to it.nome }
            if (continuar.isEmpty() && fileiras.isEmpty()) {
                generos = listaGeneros
                generosCarregados = true
            } else {
                generos = emptyList()
            }
            idsMinhaLista = minhaListaNova.await()
            CacheTelas.salvarInicio(
                repositorio,
                CacheTelas.Inicio(continuar, recomendados, fileiras, generos, nomesGeneros, idsMinhaLista),
            )
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar o início", e)
            if (temConteudo) {
                avisoToast = "Não foi possível atualizar."
                avisoSeq++
            } else {
                erro = "Não foi possível carregar o início."
            }
        }
        carregando = false
        cargaInicialTerminou = true
    }

    LaunchedEffect(repositorio) {
        snapshotFlow { cargaInicialTerminou }.first { it }
        if (dubladosReleituraFeita || fileiras.any { it.id == "dublados" }) {
            return@LaunchedEffect
        }
        dubladosReleituraFeita = true
        withFrameNanos { }
        try {
            repositorio.aguardarDubladosProntos()
            val atualizadas = repositorio.fileirasInicio()
            if (atualizadas != cacheAtual.fileiras) {
                CacheTelas.salvarInicio(
                    repositorio,
                    cacheAtual.copy(fileiras = atualizadas),
                )
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            // A atualização tardia é opcional para a tela; preserva as fileiras que já estão visíveis.
        }
    }

    fun carregarGenerosSobDemanda() {
        if (generosCarregados || carregandoGenerosSobDemanda) return
        carregandoGenerosSobDemanda = true
        escopo.launch {
            try {
                val lista = repositorio.generos()
                generos = lista
                if (nomesGeneros.isEmpty()) {
                    nomesGeneros = lista.associate { it.id to it.nome }
                }
                generosCarregados = true
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                // Mantém o Início navegável mesmo se a última fileira falhar.
            } finally {
                carregandoGenerosSobDemanda = false
            }
        }
    }

    val destaques = remember(continuar, fileiras) {
        val continuarPorAnime = continuar.associateBy { it.anime.id }
        buildList {
            val vistos = mutableSetOf<String>()
            continuar.firstOrNull()?.let { primeiro ->
                add(DestaqueInicio(primeiro.anime, primeiro.episodio))
                vistos.add(primeiro.anime.id)
            }
            for (fileira in fileiras) {
                for (anime in fileira.animes) {
                    if (size >= 6) break
                    if (vistos.add(anime.id)) {
                        add(DestaqueInicio(anime, continuarPorAnime[anime.id]?.episodio))
                    }
                }
                if (size >= 6) break
            }
        }
    }

    val secoes = remember(continuar, recomendados, fileiras, generos) {
        buildList {
            if (continuar.isNotEmpty()) add(SecaoFileira.Continuar(continuar))
            if (recomendados.isNotEmpty()) {
                add(
                    SecaoFileira.Animes(
                        Fileira(id = "recomendados", titulo = "Recomendados para você", animes = recomendados),
                    ),
                )
            }
            fileiras.filter { it.animes.isNotEmpty() }.forEach { add(SecaoFileira.Animes(it)) }
            // A fileira de gêneros sai do Início (ficam na aba Gêneros, como no Apple TV).
        }
    }

    // Mede uma vez o tempo até o primeiro conteúdo útil (Log.i tag KrunchyTV, sem ids).
    LaunchedEffect(carregando, secoes, destaques) {
        if (!carregando && !medido && (secoes.isNotEmpty() || destaques.isNotEmpty())) {
            medido = true
            registrarPrimeiroConteudo("Inicio", medicaoNs)
        }
    }

    TelaComFileiras(
        ativa = ativa,
        abaAtiva = abaAtiva,
        aoEscolherAba = aoEscolherAba,
        carregando = carregando,
        erro = erro,
        aoTentar = { tentativa++ },
        secoes = secoes,
        destaques = destaques,
        idsMinhaLista = idsMinhaLista,
        aoAlternarMinhaLista = { animeId ->
            val adicionou = animeId !in idsMinhaLista
            escopo.launch {
                try {
                    // Pela intenção do usuário (adicionar ou tirar), não pelo estado que o servidor tiver.
                    if (adicionou) repositorio.adicionarNaMinhaLista(animeId) else repositorio.removerDaMinhaLista(animeId)
                    idsMinhaLista = if (adicionou) idsMinhaLista + animeId else idsMinhaLista - animeId
                    avisoToast = if (adicionou) "Adicionado à Minha lista" else "Removido da Minha lista"
                    avisoSeq++
                } catch (e: Exception) {
                    if (e.cancelamentoDeVerdade()) throw e
                    avisoToast = avisoDeErro(e)
                    avisoSeq++
                }
            }
        },
        avisoToast = avisoToast,
        aoAssistirDestaque = { destaque ->
            val ep = destaque.episodioContinuar
            if (ep != null) {
                aoAbrirPlayer(destaque.anime.id, ep.id)
            } else {
                escopo.launch {
                    val primeiroEp = runCatching { episodioParaAssistir(repositorio, destaque.anime.id) }.getOrNull()
                    if (primeiroEp != null) {
                        aoAbrirPlayer(destaque.anime.id, primeiroEp)
                    } else {
                        aoAbrirAnime(destaque.anime.id)
                    }
                }
            }
        },
        nomesGeneros = nomesGeneros,
        mensagemVazia = "Nada por aqui ainda.",
        aoAbrirAnime = aoAbrirAnime,
        aoAbrirGenero = aoAbrirGenero,
        aoAbrirPlayer = aoAbrirPlayer,
        aoAproximarDoFim = ::carregarGenerosSobDemanda,
        aoMarcarAssistidoContinuar = { item ->
            try {
                // Copia a lista antes: o repositório falso devolve a própria lista mutável.
                continuar = continuar.toList()
                repositorio.marcarAssistido(item.episodio.id)
                continuar = repositorio.continuar().toList()
                avisoToast = "Marcado como assistido"
                avisoSeq++
            } catch (e: Exception) {
                if (e.cancelamentoDeVerdade()) throw e
                avisoToast = avisoDeErro(e)
                avisoSeq++
            }
        },
        sinalVoltarAoTopo = sinalVoltarAoTopo,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelaComFileiras(
    ativa: Boolean,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    carregando: Boolean,
    erro: String?,
    aoTentar: () -> Unit,
    secoes: List<SecaoFileira>,
    nomesGeneros: Map<String, String>,
    mensagemVazia: String,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    tagSecao: String = "secao",
    destaques: List<DestaqueInicio> = emptyList(),
    idsMinhaLista: Set<String> = emptySet(),
    aoAlternarMinhaLista: (String) -> Unit = {},
    aoAssistirDestaque: (DestaqueInicio) -> Unit = {},
    avisoToast: String? = null,
    aoAproximarDoFim: () -> Unit = {},
    aoAproximarDoFimHorizontal: (String) -> Unit = {},
    aoMarcarAssistidoContinuar: suspend (Continuar) -> Unit = {},
    sinalVoltarAoTopo: Int = 0,
    sinalDeFoco: Int = 0,
    conteudoFocavel: Boolean = true,
    aoClicarTituloFileira: Map<String, () -> Unit> = emptyMap(),
) {
    var menuContinuarAberto by remember { mutableStateOf(false) }
    val temDestaque = destaques.isNotEmpty()
    val offsetSecao = if (temDestaque) 1 else 0
    val janelaInicialSecoes = if (temDestaque) 2 else 3
    var limiteSecoesVisiveis by rememberSaveable(temDestaque) { mutableIntStateOf(janelaInicialSecoes) }
    val secoesExibidas = remember(secoes, limiteSecoesVisiveis, janelaInicialSecoes) {
        secoes.take(limiteSecoesVisiveis.coerceAtLeast(janelaInicialSecoes))
    }

    var indiceDestaque by rememberSaveable { mutableIntStateOf(0) }
    var focoId by rememberSaveable { mutableStateOf<String?>(null) }
    var focoAntesPilula by rememberSaveable { mutableStateOf<String?>(null) }
    val marcaRestauracao = remember { MarcaRestauracao() }
    // Foco real (o último item que de fato recebeu foco), para o log de divergência. Sem ids.
    var focoReal by remember { mutableStateOf<AlvoFoco?>(null) }
    val focoAntesDaTecla = remember { arrayOfNulls<AlvoFoco>(1) }
    val instanteRecarga = remember { LongArray(1) }
    var menuAberto by remember { mutableStateOf(false) }
    var menuAtivoFocado by remember { mutableStateOf(false) }
    var mudouNoMenu by remember { mutableStateOf(false) }
    var pilulaFocada by remember { mutableStateOf(false) }
    var pedidoPilulaAtivo by remember { mutableStateOf(false) }
    // Foco em qualquer botão do destaque: o carrossel não gira (o OK cairia noutro anime).
    var focoNosBotoesDestaque by remember { mutableStateOf(false) }
    val focoPilula = remember { FocusRequester() }
    fun focarPilula() {
        pedidoPilulaAtivo = true
        if (!focoPilula.tentarFocar()) {
            pedidoPilulaAtivo = false
        }
    }
    val focoCarregando = remember { FocusRequester() }
    val registro = remember { RegistroFoco() }
    val listasRegistradas = remember { mutableMapOf<String, LazyListState>() }
    val listaVertical = rememberLazyListState()
    val focosMenu = remember { Aba.entries.associateWith { FocusRequester() } }
    val focoErro = remember { FocusRequester() }
    var blocoFocado by rememberSaveable { mutableIntStateOf(0) }
    var secoesAnteriores by remember { mutableStateOf(secoes) }
    var secoesMudaramNesteFrame by remember { mutableStateOf(false) }
    if (secoes != secoesAnteriores) {
        secoesAnteriores = secoes
        if (!pilulaFocada && blocoFocado > 0 && focoId != null) {
            secoesMudaramNesteFrame = true
        }
    }
    var pedidoFocoConteudo by remember { mutableIntStateOf(0) }
    var ultimaTeclaEm by remember { mutableLongStateOf(0L) }
    var ultimoSinalTopoProcessado by rememberSaveable { mutableIntStateOf(sinalVoltarAoTopo) }
    val escopoVoltarTopo = rememberCoroutineScope()
    val ultimoFocoPorSecao = remember { mutableMapOf<String, String>() }
    var ultimoAlvo by rememberSaveable(stateSaver = SaverAlvoFoco) { mutableStateOf<AlvoFoco?>(null) }
    var jobFocoVertical by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Carrossel automático de 8 s: pausa com o foco nos botões do destaque, fora do destaque, menu aberto, outra tela ou app fora de cena.
    val progressoDestaque = remember { mutableFloatStateOf(0f) }
    var acumuladoDestaqueMs by remember { mutableLongStateOf(0L) }
    var esperaCrescimentoPilulaMs by remember { mutableLongStateOf(0L) }
    var reinicioDestaque by remember { mutableIntStateOf(0) }
    var destaqueAntesTrocaAuto by remember { mutableStateOf<DestaqueInicio?>(null) }
    var trocaAutoEmMs by remember { mutableLongStateOf(0L) }
    var arteProximaPronta by remember { mutableStateOf<String?>(null) }

    val contexto = LocalContext.current
    val escalaAnimacaoZero = remember(contexto) {
        runCatching {
            Settings.Global.getFloat(contexto.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var appEmCena by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> appEmCena = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> appEmCena = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val noDestaque by remember { derivedStateOf { blocoFocado == 0 } }
    val carrosselRodando = temDestaque && destaques.size > 1 && ativa && appEmCena &&
        !carregando && erro == null && !menuAberto && noDestaque && !focoNosBotoesDestaque && !escalaAnimacaoZero

    // R20 A1: Um único dono do carrossel automático de 8 s usando delay(32L) (não trava
    // ComposeIdlingResource em testes e avança exatamente com o relógio virtual e real).
    // Nunca relança ao mudar indiceDestaque, eliminando trocas duplas na volta circular último -> primeiro.
    LaunchedEffect(carrosselRodando, reinicioDestaque) {
        if (!carrosselRodando) return@LaunchedEffect
        val passoMs = 32L
        while (isActive) {
            delay(passoMs)
            if (esperaCrescimentoPilulaMs > 0L) {
                progressoDestaque.floatValue = 0f
                esperaCrescimentoPilulaMs = (esperaCrescimentoPilulaMs - passoMs).coerceAtLeast(0L)
                continue
            }
            acumuladoDestaqueMs += passoMs
            if (acumuladoDestaqueMs >= INTERVALO_DESTAQUE_MS) {
                val indiceSeguro = indiceDestaque.coerceIn(0, destaques.lastIndex)
                val seguinte = destaques[(indiceSeguro + 1) % destaques.size].anime
                val arteSeguinte = seguinte.arteSemLogo ?: seguinte.paisagem
                // Texto e arte trocam juntos: espera a arte seguinte, com limite.
                if (arteProximaPronta != arteSeguinte && acumuladoDestaqueMs < INTERVALO_DESTAQUE_MS + ESPERA_MAXIMA_ARTE_MS) {
                    progressoDestaque.floatValue = 1f
                    continue
                }
                destaqueAntesTrocaAuto = destaques[indiceSeguro]
                trocaAutoEmMs = SystemClock.uptimeMillis()
                acumuladoDestaqueMs = 0L
                esperaCrescimentoPilulaMs = DURACAO_TROCA_PONTOS_MS
                progressoDestaque.floatValue = 0f
                indiceDestaque = (indiceSeguro + 1) % destaques.size
            } else {
                progressoDestaque.floatValue = (acumuladoDestaqueMs.toFloat() / INTERVALO_DESTAQUE_MS).coerceIn(0f, 1f)
            }
        }
    }

    fun reiniciarCarrossel(aguardarPilula: Boolean = false) {
        acumuladoDestaqueMs = 0L
        esperaCrescimentoPilulaMs = if (aguardarPilula) DURACAO_TROCA_PONTOS_MS else 0L
        progressoDestaque.floatValue = 0f
        reinicioDestaque++
    }

    fun destaqueParaOk(atual: DestaqueInicio): DestaqueInicio {
        val anterior = destaqueAntesTrocaAuto
        return if (anterior != null && SystemClock.uptimeMillis() - trocaAutoEmMs <= JANELA_OK_POS_TROCA_MS) {
            anterior
        } else {
            atual
        }
    }

    val densidade = LocalDensity.current
    val configuracao = LocalConfiguration.current
    val alturaTela = configuracao.screenHeightDp.dp
    val alturaDestaquePx = with(densidade) { ALTURA_DESTAQUE.roundToPx() }
    val deslocamentoFaixaDestaquePx = with(densidade) { (ALTURA_DESTAQUE - FAIXA_TOPO_DESTAQUE).roundToPx() }
    // R20 A5: garante que o título da fileira focada (mesmo após subir no foco) fique sempre
    // abaixo do fim do degradê de topo (110 dp).
    val margemTopoContinuarPx = with(densidade) { 144.dp.roundToPx() }
    val margemTopoFileiraPx = with(densidade) { 156.dp.roundToPx() }

    fun descrever(id: String): AlvoFoco? {
        if (id.startsWith("destaque:") && temDestaque) {
            return AlvoFoco(0, 0, "")
        }
        if (id.startsWith("c:")) {
            val secao = secoes.indexOfFirst { it is SecaoFileira.Continuar }
            if (secao < 0) return null
            val itens = (secoes[secao] as SecaoFileira.Continuar).itens
            val indice = itens.indexOfFirst { "c:${it.anime.id}" == id }
            return if (indice >= 0) AlvoFoco(secao + offsetSecao, indice, "continuar") else null
        }
        if (id.startsWith("a:")) {
            val partes = id.split(":")
            if (partes.size < 3) return null
            val secao = secoes.indexOfFirst { it is SecaoFileira.Animes && it.fileira.id == partes[1] }
            if (secao < 0) return null
            val fileira = (secoes[secao] as SecaoFileira.Animes).fileira
            val indice = fileira.animes.indexOfFirst { it.id == partes[2] }
            return if (indice >= 0) AlvoFoco(secao + offsetSecao, indice, fileira.id) else null
        }
        if (id.startsWith("g:")) {
            val secao = secoes.indexOfFirst { it is SecaoFileira.Generos }
            if (secao < 0) return null
            val generos = (secoes[secao] as SecaoFileira.Generos).generos
            val indice = generos.indexOfFirst { "g:${it.id}" == id }
            return if (indice >= 0) AlvoFoco(secao + offsetSecao, indice, "generos") else null
        }
        if (id.startsWith("titulo:")) {
            val fileiraId = id.removePrefix("titulo:")
            val secao = secoes.indexOfFirst { it is SecaoFileira.Animes && it.fileira.id == fileiraId }
            return if (secao >= 0) AlvoFoco(secao + offsetSecao, 0, fileiraId) else null
        }
        if (id.startsWith("acao:")) {
            // O id da seção de ações pode ter ":" no meio (ex.: acao:minhaArea:acoes:listas).
            val partes = id.removePrefix("acao:").split(":")
            if (partes.size < 2) return null
            val acaoId = partes.last()
            val secaoId = partes.dropLast(1).joinToString(":")
            val secao = secoes.indexOfFirst { it is SecaoFileira.Acoes && it.id == secaoId }
            if (secao < 0) return null
            val acoes = (secoes[secao] as SecaoFileira.Acoes).acoes
            val indice = acoes.indexOfFirst { it.id == acaoId }
            return if (indice >= 0) AlvoFoco(secao + offsetSecao, indice, secaoId) else null
        }
        return null
    }

    fun idInicial(): String? {
        if (temDestaque) return "destaque:principal"
        for (secao in secoes) {
            when (secao) {
                is SecaoFileira.Continuar -> return "c:${secao.itens.first().anime.id}"
                is SecaoFileira.Animes -> return "a:${secao.fileira.id}:${secao.fileira.animes.first().id}"
                is SecaoFileira.Generos -> return "g:${secao.generos.first().id}"
                is SecaoFileira.Vazia -> Unit
                is SecaoFileira.Acoes -> return secao.acoes.firstOrNull()?.let { "acao:${secao.id}:${it.id}" }
            }
        }
        return null
    }

    fun primeiroIdDaSecao(secao: SecaoFileira): String? = when (secao) {
        is SecaoFileira.Continuar -> secao.itens.firstOrNull()?.let { "c:${it.anime.id}" }
        is SecaoFileira.Animes -> secao.fileira.animes.firstOrNull()?.let { "a:${secao.fileira.id}:${it.id}" }
        is SecaoFileira.Generos -> secao.generos.firstOrNull()?.let { "g:${it.id}" }
        is SecaoFileira.Vazia -> null
        is SecaoFileira.Acoes -> secao.acoes.firstOrNull()?.let { "acao:${secao.id}:${it.id}" }
    }

    fun tamanhoDaSecao(secao: SecaoFileira): Int = when (secao) {
        is SecaoFileira.Continuar -> secao.itens.size
        is SecaoFileira.Animes -> secao.fileira.animes.size
        is SecaoFileira.Generos -> secao.generos.size
        is SecaoFileira.Vazia -> 0
        is SecaoFileira.Acoes -> secao.acoes.size
    }

    fun idDaSecao(secao: SecaoFileira, indice: Int): String? = when (secao) {
        is SecaoFileira.Continuar -> secao.itens.getOrNull(indice)?.let { "c:${it.anime.id}" }
        is SecaoFileira.Animes -> secao.fileira.animes.getOrNull(indice)?.let { "a:${secao.fileira.id}:${it.id}" }
        is SecaoFileira.Generos -> secao.generos.getOrNull(indice)?.let { "g:${it.id}" }
        is SecaoFileira.Vazia -> null
        is SecaoFileira.Acoes -> secao.acoes.getOrNull(indice)?.let { "acao:${secao.id}:${it.id}" }
    }

    /**
     * Regra 3 do mapa de foco: quando o item focado some (lista recarregada, item removido,
     * diálogo fechado), o foco vai para o vizinho mais próximo na mesma fileira; se ela ficou
     * vazia, para a fileira de cima ou de baixo. Nunca para a pílula.
     */
    fun idVizinhoDoAlvo(antigo: AlvoFoco?): String? {
        if (antigo == null) return idInicial()
        val secaoAntiga = (antigo.indiceListaVertical - offsetSecao)
            .coerceIn(0, (secoes.size - 1).coerceAtLeast(0))
        secoes.getOrNull(secaoAntiga)?.let { secao ->
            val total = tamanhoDaSecao(secao)
            if (total > 0) return idDaSecao(secao, antigo.itemHorizontal.coerceIn(0, total - 1))
        }
        for (passo in 1..secoes.size) {
            for (indice in listOf(secaoAntiga - passo, secaoAntiga + passo)) {
                val secao = secoes.getOrNull(indice) ?: continue
                if (tamanhoDaSecao(secao) == 0) continue
                val lembrado = ultimoFocoPorSecao[chaveDe(secao)]
                if (lembrado != null && descrever(lembrado)?.indiceListaVertical == indice + offsetSecao) return lembrado
                return idDaSecao(secao, 0)
            }
        }
        return idInicial()
    }

    /** Visibilidade do alvo na janela da fileira; null quando não há fileira registrada. */
    fun alvoVisivelNaFileira(alvo: AlvoFoco): Boolean? {
        if (alvo.chaveLista.isEmpty()) return null
        val lista = listasRegistradas[alvo.chaveLista] ?: return null
        return lista.layoutInfo.visibleItemsInfo.any { it.index == alvo.itemHorizontal }
    }

    /** Rola a fileira na horizontal até o alvo, se ele ainda não estiver na janela. */
    suspend fun rolarFileiraAte(alvo: AlvoFoco?) {
        if (alvo == null || alvo.chaveLista.isEmpty()) return
        val lista = listasRegistradas[alvo.chaveLista] ?: return
        if (lista.layoutInfo.visibleItemsInfo.none { it.index == alvo.itemHorizontal }) {
            lista.scrollToItem(alvo.itemHorizontal)
        }
    }

    fun irParaSecaoVertical(indiceSecaoDestino: Int) {
        val secao = secoes.getOrNull(indiceSecaoDestino) ?: return
        val necessario = (indiceSecaoDestino + 2).coerceAtMost(secoes.size)
        if (necessario > limiteSecoesVisiveis) {
            limiteSecoesVisiveis = necessario
        }
        if (indiceSecaoDestino >= secoes.lastIndex - 1) {
            aoAproximarDoFim()
        }
        val idAlvo = ultimoFocoPorSecao[chaveDe(secao)]
            ?.takeIf { descrever(it)?.indiceListaVertical == indiceSecaoDestino + offsetSecao }
            ?: primeiroIdDaSecao(secao)
            ?: return
        val alvo = descrever(idAlvo)
        val blocoDestino = indiceSecaoDestino + offsetSecao
        blocoFocado = blocoDestino
        // O cartão lembrado pode estar fora da janela da fileira: nunca foca item invisível.
        if (alvo == null || alvoVisivelNaFileira(alvo) != false) {
            if (registro.focar(idAlvo)) {
                jobFocoVertical?.cancel()
                jobFocoVertical = null
                return
            }
        }
        jobFocoVertical?.cancel()
        jobFocoVertical = escopoVoltarTopo.launch {
            rolarFileiraAte(alvo)
            val focou = tentarFocarRepetindo(
                tentativas = 24,
                intervaloMs = 24L,
                continuar = { !menuAberto && !pilulaFocada && blocoFocado == blocoDestino },
            ) {
                registro.focar(idAlvo)
            }
            if (!focou && !menuAberto && !pilulaFocada && blocoFocado == blocoDestino) {
                val offset = when {
                    blocoDestino == 0 -> 0
                    temDestaque && blocoDestino == 1 -> -margemTopoContinuarPx
                    else -> if (temDestaque) -margemTopoFileiraPx else 0
                }
                listaVertical.scrollToItem(blocoDestino, offset)
                withFrameNanos { }
                rolarFileiraAte(alvo)
                val focouAlvo = tentarFocarRepetindo(
                    tentativas = 6,
                    continuar = { !menuAberto && !pilulaFocada && blocoFocado == blocoDestino },
                ) {
                    registro.focar(idAlvo)
                }
                if (!focouAlvo && !menuAberto && !pilulaFocada && blocoFocado == blocoDestino) {
                    // Sem o lembrado, o primeiro da seção.
                    val idPrimeiro = primeiroIdDaSecao(secao)
                    if (idPrimeiro != null && idPrimeiro != idAlvo) {
                        rolarFileiraAte(descrever(idPrimeiro))
                        tentarFocarRepetindo(
                            tentativas = 6,
                            continuar = { !menuAberto && !pilulaFocada && blocoFocado == blocoDestino },
                        ) {
                            registro.focar(idPrimeiro)
                        }
                    }
                }
            }
        }
    }

    val semConteudo = !carregando && erro == null && secoes.isEmpty() && !temDestaque

    // Durante carregamento, mantém exatamente um elemento em foco: a pílula do menu (fechada),
    // sem abrir o menu lateral. No estado vazio, o menu abre no item ativo.
    LaunchedEffect(ativa, carregando, erro, semConteudo) {
        if (!ativa || erro != null) return@LaunchedEffect
        if (carregando) {
            if (!mudouNoMenu) {
                tentarFocarRepetindo(tentativas = 6, continuar = { !mudouNoMenu && !menuAberto }) {
                    focoCarregando.tentarFocar()
                }
            }
        } else if (semConteudo) {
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

    // Sempre que o menu abre por ação do usuário, foca o item da aba ativa.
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

    var estavaBloqueado by remember { mutableStateOf(!conteudoFocavel || carregando) }
    LaunchedEffect(conteudoFocavel, sinalDeFoco, carregando) {
        if (!conteudoFocavel || carregando) {
            estavaBloqueado = true
        } else if (estavaBloqueado) {
            estavaBloqueado = false
            pilulaFocada = false
            withFrameNanos { }
            if (!menuAberto && !mudouNoMenu) {
                pilulaFocada = false
            }
        }
    }

    LaunchedEffect(secoes) {
        secoesMudaramNesteFrame = false
        val alvoAtual = focoId?.let { descrever(it) } ?: return@LaunchedEffect
        blocoFocado = alvoAtual.indiceListaVertical
    }

    // Sempre que a tela está ativa com conteúdo e menu fechado, devolve o foco ao mesmo item.
    // A marca é desarmada em QUALQUER saída (inclusive cancelamento): as saídas antecipadas
    // ficam dentro do try, e a geração impede que o finally de um efeito antigo desarme a
    // restauração do novo.
    LaunchedEffect(ativa, carregando, secoes, destaques, menuAberto, pedidoFocoConteudo, sinalDeFoco, conteudoFocavel, pilulaFocada) {
        val geracao = marcaRestauracao.iniciarEfeito()
        try {
            if (!ativa || carregando || erro != null || menuAberto || mudouNoMenu || !conteudoFocavel) return@LaunchedEffect
            // A pílula já tem o foco: restaurar aqui roubaria o foco dela.
            if (pilulaFocada) return@LaunchedEffect
            if (secoes.isEmpty() && !temDestaque) return@LaunchedEffect
            val idPedido = focoId
            var id = idPedido ?: idInicial() ?: return@LaunchedEffect
            if (idPedido != null && descrever(idPedido) == null) {
                // O item focado sumiu: vai ao vizinho mais próximo, nunca à pílula.
                val vizinho = idVizinhoDoAlvo(ultimoAlvo)
                if (vizinho != null) {
                    id = vizinho
                    focoId = vizinho
                }
            }
            val alvo = descrever(id) ?: descrever(idInicial() ?: return@LaunchedEffect)
            if (alvo != null) {
                val secaoAlvo = (alvo.indiceListaVertical - offsetSecao).coerceAtLeast(0)
                val necessario = (secaoAlvo + 2).coerceAtMost(secoes.size)
                if (necessario > limiteSecoesVisiveis) {
                    limiteSecoesVisiveis = necessario
                    withFrameNanos { }
                }
                blocoFocado = alvo.indiceListaVertical
                if (temDestaque && alvo.indiceListaVertical == 1) {
                    listaVertical.scrollToItem(1, -margemTopoContinuarPx)
                } else if (alvo.indiceListaVertical == 0) {
                    listaVertical.scrollToItem(0, 0)
                } else {
                    listaVertical.scrollToItem(alvo.indiceListaVertical, if (temDestaque) -margemTopoFileiraPx else 0)
                }
                withFrameNanos { }
                if (alvo.chaveLista.isNotEmpty() && !id.startsWith("titulo:")) {
                    // Só rola se o card não estiver visível: scrollToItem o jogaria para a borda esquerda
                    // e Voltar não cairia exatamente onde estava (a posição da fileira já foi restaurada).
                    listasRegistradas[alvo.chaveLista]?.let { lista ->
                        if (lista.layoutInfo.visibleItemsInfo.none { it.index == alvo.itemHorizontal }) {
                            lista.scrollToItem(alvo.itemHorizontal)
                        }
                    }
                }
            }
            val teclaNoInicio = ultimaTeclaEm
            tentarFocarRepetindo(
                tentativas = 12,
                intervaloMs = 16L,
                continuar = { !menuAberto && !mudouNoMenu && ultimaTeclaEm == teclaNoInicio },
            ) {
                registro.focar(id)
            }
        } finally {
            marcaRestauracao.terminarEfeito(geracao)
        }
    }

    LaunchedEffect(listaVertical, secoes.size, offsetSecao, janelaInicialSecoes) {
        snapshotFlow {
            val ultimoVisivel = listaVertical.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val rolouVertical = listaVertical.firstVisibleItemIndex > 0 ||
                listaVertical.firstVisibleItemScrollOffset > 0 ||
                blocoFocado > offsetSecao
            Triple(maxOf(ultimoVisivel, blocoFocado), rolouVertical, secoes.size)
        }
            .distinctUntilChanged()
            .collectLatest { (indiceVerticalAtual, rolouVertical, totalSecoes) ->
                val secaoAtual = (indiceVerticalAtual - offsetSecao).coerceAtLeast(0)
                if (secaoAtual + 2 > limiteSecoesVisiveis && limiteSecoesVisiveis < totalSecoes) {
                    limiteSecoesVisiveis = (secaoAtual + 2).coerceAtMost(totalSecoes)
                }
                if (rolouVertical && totalSecoes > 0 && secaoAtual >= totalSecoes - 2) {
                    aoAproximarDoFim()
                }
            }
    }

    val reduzirMovimentoInicio = LocalReduzirMovimento.current
    LaunchedEffect(temDestaque) {
        snapshotFlow { blocoFocado }
            .distinctUntilChanged()
            .collectLatest { indice ->
                when {
                    indice == 0 -> listaVertical.rolarSuavePara(0, 0, reduzirMovimentoInicio)
                    temDestaque && indice == 1 -> listaVertical.rolarSuavePara(1, -margemTopoContinuarPx, reduzirMovimentoInicio)
                    else -> listaVertical.rolarSuavePara(indice, if (temDestaque) -margemTopoFileiraPx else 0, reduzirMovimentoInicio)
                }
            }
    }

    val abrirMenu = {
        if (!pilulaFocada && !menuAberto) {
            focoAntesPilula = focoId ?: idInicial()
        }
        pilulaFocada = false
        menuAtivoFocado = false
        mudouNoMenu = false
        menuAberto = true
    }

    val fecharMenu = {
        if (!carregando && !semConteudo) {
            val destino = focoAntesPilula ?: focoId ?: idInicial()
            focoAntesPilula = null
            mudouNoMenu = false
            menuAtivoFocado = false
            pilulaFocada = false
            if (destino != null) {
                focoId = destino
                descrever(destino)?.let { blocoFocado = it.indiceListaVertical }
                marcaRestauracao.armar()
            }
            menuAberto = false
            pedidoFocoConteudo++
        }
    }

    val sairPilula: () -> Unit = {
        pilulaFocada = false
        val alvo = focoAntesPilula ?: focoId ?: idInicial()
        focoAntesPilula = null
        if (alvo != null) {
            focoId = alvo
            descrever(alvo)?.let { blocoFocado = it.indiceListaVertical }
            marcaRestauracao.armar()
            if (registro.focar(alvo)) {
                marcaRestauracao.desarmar()
            } else {
                pedidoFocoConteudo++
            }
        } else {
            pedidoFocoConteudo++
        }
    }

    // R20 A4: Voltar com o menu aberto fecha o menu e devolve o foco ao item anterior.
    BackHandler(enabled = ativa && menuAberto) {
        fecharMenu()
    }

    // R20 A3/A4: Voltar com a pílula focada devolve o foco ao item anterior (incluindo Continuar assistindo).
    BackHandler(enabled = ativa && !menuAberto && pilulaFocada) {
        sairPilula()
    }

    // R23-7: Voltar no conteúdo do Início (e de Minha área) leva o foco à pílula e a expande;
    // Voltar com o menu aberto fecha e devolve o foco ao mesmo item. Nunca fecha o app.
    BackHandler(
        enabled = ativa && !menuAberto && !pilulaFocada && !carregando && erro == null && !semConteudo && conteudoFocavel,
    ) {
        abrirMenu()
    }

    fun voltarAoTopoDaAba() {
        menuAberto = false
        pilulaFocada = false
        menuAtivoFocado = false
        mudouNoMenu = false
        blocoFocado = 0
        // Zera a rolagem E a memória de foco por seção: ao descer de novo, começa do primeiro.
        ultimoFocoPorSecao.clear()
        val idTopo = idInicial()
        focoId = idTopo
        escopoVoltarTopo.launch {
            listaVertical.scrollToItem(0, 0)
            listasRegistradas.values.forEach { it.scrollToItem(0) }
            if (idTopo != null) {
                tentarFocarRepetindo(tentativas = 6, continuar = { !menuAberto }) {
                    registro.focar(idTopo)
                }
            }
        }
        pedidoFocoConteudo++
    }

    LaunchedEffect(sinalVoltarAoTopo, ativa, carregando) {
        if (ativa && !carregando && sinalVoltarAoTopo != ultimoSinalTopoProcessado) {
            ultimoSinalTopoProcessado = sinalVoltarAoTopo
            voltarAoTopoDaAba()
        }
    }

    val listaRolada by remember {
        derivedStateOf {
            listaVertical.firstVisibleItemIndex > 0 || listaVertical.firstVisibleItemScrollOffset > 0
        }
    }

    // Log de foco (tag KrunchyTVFoco), barato: só nos casos raros pedidos. Sem título, id, perfil ou conta.
    LaunchedEffect(secoes, destaques) { instanteRecarga[0] = SystemClock.uptimeMillis() }

    fun descricaoCurta(alvo: AlvoFoco?): String {
        if (alvo == null) return "nenhum"
        if (temDestaque && alvo.indiceListaVertical == 0) return "fileira=destaque tipo=destaque item=0/0"
        val indiceSecao = (alvo.indiceListaVertical - offsetSecao).coerceAtLeast(0)
        val secao = secoes.getOrNull(indiceSecao)
        val tipo = when (secao) {
            is SecaoFileira.Continuar -> "continuar"
            is SecaoFileira.Animes -> "animes"
            is SecaoFileira.Generos -> "generos"
            is SecaoFileira.Acoes -> "acoes"
            is SecaoFileira.Vazia -> "vazia"
            null -> "vazia"
        }
        val total = secao?.let { tamanhoDaSecao(it) } ?: 0
        return "fileira=$indiceSecao tipo=$tipo item=${alvo.itemHorizontal}/$total"
    }

    fun temChaveRepetida(alvo: AlvoFoco): Boolean {
        val indiceSecao = (alvo.indiceListaVertical - offsetSecao).coerceAtLeast(0)
        val chaves: List<String> = when (val secao = secoes.getOrNull(indiceSecao)) {
            is SecaoFileira.Continuar -> secao.itens.map { it.anime.id }
            is SecaoFileira.Animes -> secao.fileira.animes.map { it.id }
            is SecaoFileira.Generos -> secao.generos.map { it.id }
            is SecaoFileira.Acoes -> secao.acoes.map { it.id }
            else -> emptyList()
        }
        return chaves.size != chaves.distinct().size
    }

    fun logFocoInicio(motivo: String, pedido: AlvoFoco?, real: AlvoFoco?) {
        runCatching {
            val recargaHa = if (instanteRecarga[0] == 0L) -1L else SystemClock.uptimeMillis() - instanteRecarga[0]
            android.util.Log.i(
                "KrunchyTVFoco",
                "inicio $motivo pedido=[${descricaoCurta(pedido)}] real=[${descricaoCurta(real)}] " +
                    "restaurando=${marcaRestauracao.ativa} recargaHaMs=$recargaHa " +
                    "chaveRepetida=${real?.let { temChaveRepetida(it) } ?: false}",
            )
        }
    }

    // Alvo pedido e foco real divergindo por mais de 500 ms.
    LaunchedEffect(focoId, focoReal, marcaRestauracao.ativa) {
        val pedido = focoId?.let { descrever(it) }
        val real = focoReal
        if (pedido == null || real == null || mesmoAlvo(pedido, real)) return@LaunchedEffect
        delay(500L)
        if (focoReal == real && focoId?.let { descrever(it) } == pedido) {
            logFocoInicio("divergencia", pedido, real)
        }
    }

    // Uma seta no Início que não muda o foco real.
    LaunchedEffect(ultimaTeclaEm) {
        val tecla = ultimaTeclaEm
        if (tecla == 0L) return@LaunchedEffect
        val antes = focoAntesDaTecla[0] ?: return@LaunchedEffect
        delay(500L)
        if (ultimaTeclaEm == tecla && focoReal == antes) {
            logFocoInicio("seta sem efeito", focoId?.let { descrever(it) }, antes)
        }
    }

    // Pré-carrega as imagens da próxima fileira, no tamanho exato dos cards.
    val imagensProximaFileira = remember(secoes, blocoFocado, offsetSecao) {
        when (val proxima = secoes.getOrNull(blocoFocado - offsetSecao + 1)) {
            is SecaoFileira.Animes -> proxima.fileira.animes.take(8).map {
                ImagemPrecarga(it.poster, 130.dp, 195.dp)
            }
            is SecaoFileira.Continuar -> proxima.itens.take(4).map {
                val escala = if (abaAtiva == Aba.MinhaArea) ESCALA_CONTINUAR_MINHA_AREA else ESCALA_CONTINUAR_INICIO
                ImagemPrecarga(it.episodio.miniatura, LARGURA_CONTINUAR * escala, ALTURA_CONTINUAR * escala)
            }
            is SecaoFileira.Generos -> proxima.generos.take(4).map {
                ImagemPrecarga(it.imagem, 205.dp, 115.dp)
            }
            else -> emptyList()
        }
    }
    PrecarregarImagens(imagensProximaFileira)

    Chassi(
        abaAtiva = abaAtiva,
        aoEscolherAba = { novaAba ->
            menuAberto = false
            pilulaFocada = false
            if (novaAba == abaAtiva) {
                voltarAoTopoDaAba()
            }
            aoEscolherAba(novaAba)
        },
        menuAberto = menuAberto,
        aoFecharMenu = fecharMenu,
        focoAbaAtiva = focosMenu.getValue(abaAtiva),
        focoPilula = focoPilula,
        pilulaVisivel = { ativa },
        // Com o menu de um card ou popup aberto, a pílula não pode roubar o foco.
        pilulaFocavel = { !menuContinuarAberto && conteudoFocavel },
        veuTopoVisivel = { ativa && listaRolada },
        aoFocarPilula = {
            val pedidoExplicito = pedidoPilulaAtivo
            pedidoPilulaAtivo = false
            if (!pedidoExplicito && !pilulaFocada && secoesMudaramNesteFrame && blocoFocado > 0 && focoId != null) {
                // Recomposição/inserção de fileira (ex.: Histórico sob demanda) empurrou o item
                // focado para fora da janela e o sistema jogou o foco na pílula: devolve ao item.
                pedidoFocoConteudo++
            } else {
                if (!pilulaFocada) {
                    focoAntesPilula = focoId ?: idInicial()
                }
                pilulaFocada = true
                menuAtivoFocado = false
                mudouNoMenu = false
            }
        },
        aoAbrirMenu = abrirMenu,
        aoSairPilula = sairPilula,
        aoMudarFocoAba = { abaFocada ->
            if (abaFocada == abaAtiva) {
                menuAtivoFocado = true
                mudouNoMenu = false
            } else if (menuAtivoFocado) {
                mudouNoMenu = true
            }
        },
        // Ajustes 4 (P5): a pílula não encolhe na Minha área; compacta só onde há título atrás.
        pilulaCompacta = abaAtiva != Aba.Inicio && abaAtiva != Aba.MinhaArea,
    ) {
        when {
            carregando -> CarregandoInicio(
                foco = focoCarregando,
                aoSubir = { focarPilula() },
                comDestaque = abaAtiva == Aba.Inicio,
            )
            erro != null -> ErroTelaComFoco(erro, foco = focoErro, aoTentar = aoTentar)
            semConteudo -> VazioTela(mensagemVazia)
            else -> {
                if (temDestaque) {
                    FundoDestaqueInicio(
                        destaques = destaques,
                        indiceDestaque = { indiceDestaque },
                        emFileiras = { blocoFocado > 0 },
                        listaVertical = listaVertical,
                        alturaTela = alturaTela,
                        alturaDestaquePx = alturaDestaquePx,
                        aoProximaPronta = { arteProximaPronta = it },
                    )
                }

                CompositionLocalProvider(LocalBringIntoViewSpec provides SemRolagemAutomatica) {
                    LazyColumn(
                        state = listaVertical,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("inicio:lista")
                            .focusProperties { canFocus = conteudoFocavel }
                            .onPreviewKeyEvent { evento ->
                                // Com o menu do card Continuar aberto, as setas ficam no menu.
                                if (menuContinuarAberto) return@onPreviewKeyEvent false
                                if (evento.type == KeyEventType.KeyDown &&
                                    evento.key in setOf(
                                        Key.DirectionUp,
                                        Key.DirectionDown,
                                        Key.DirectionLeft,
                                        Key.DirectionRight,
                                    )
                                ) {
                                    focoAntesDaTecla[0] = focoReal
                                    ultimaTeclaEm = System.currentTimeMillis()
                                }
                                if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionUp) {
                                    val blocoAtual = focoId?.let { descrever(it)?.indiceListaVertical } ?: blocoFocado
                                    when {
                                        !temDestaque && blocoAtual == 0 -> {
                                            val secao0 = secoes.getOrNull(0)
                                            if (secao0 is SecaoFileira.Animes &&
                                                secao0.fileira.id in aoClicarTituloFileira &&
                                                focoId != "titulo:${secao0.fileira.id}"
                                            ) {
                                                val idTitulo = "titulo:${secao0.fileira.id}"
                                                focoId = idTitulo
                                                registro.focar(idTitulo)
                                                true
                                            } else {
                                                focarPilula()
                                                true
                                            }
                                        }
                                        temDestaque && blocoAtual == 1 -> {
                                            registro.focar("destaque:principal")
                                            true
                                        }
                                        blocoAtual > offsetSecao -> {
                                            val secaoAtual = blocoAtual - offsetSecao
                                            val secaoObj = secoes.getOrNull(secaoAtual)
                                            if (secaoObj is SecaoFileira.Animes &&
                                                secaoObj.fileira.id in aoClicarTituloFileira &&
                                                focoId != "titulo:${secaoObj.fileira.id}"
                                            ) {
                                                val idTitulo = "titulo:${secaoObj.fileira.id}"
                                                focoId = idTitulo
                                                registro.focar(idTitulo)
                                                true
                                            } else {
                                                val anterior = (secaoAtual - 1 downTo 0)
                                                    .firstOrNull { primeiroIdDaSecao(secoes[it]) != null }
                                                when {
                                                    anterior != null -> {
                                                        irParaSecaoVertical(anterior)
                                                        true
                                                    }
                                                    temDestaque -> {
                                                        registro.focar("destaque:principal")
                                                        true
                                                    }
                                                    else -> {
                                                        focarPilula()
                                                        true
                                                    }
                                                }
                                            }
                                        }
                                        else -> false
                                    }
                                } else if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionDown) {
                                    val blocoAtual = focoId?.let { descrever(it)?.indiceListaVertical } ?: blocoFocado
                                    val secaoAtual = blocoAtual - offsetSecao
                                    val secaoObj = secoes.getOrNull(secaoAtual)
                                    if (secaoObj is SecaoFileira.Animes && focoId == "titulo:${secaoObj.fileira.id}") {
                                        irParaSecaoVertical(secaoAtual)
                                        true
                                    } else {
                                        val proxima = ((secaoAtual + 1).coerceAtLeast(0) until secoes.size)
                                            .firstOrNull { primeiroIdDaSecao(secoes[it]) != null }
                                        if (proxima != null) {
                                            irParaSecaoVertical(proxima)
                                            true
                                        } else {
                                            // Fim da lista: consome a tecla para manter o foco firme no último item.
                                            true
                                        }
                                    }
                                } else {
                                    false
                                }
                            },
                        contentPadding = PaddingValues(
                            top = if (temDestaque) 0.dp else 136.dp,
                            bottom = Formas.margemVertical,
                        ),
                        verticalArrangement = Arrangement.spacedBy(Formas.espacoFileiras),
                    ) {
                        if (temDestaque) {
                            item(key = "destaque") {
                                // Espaço reservado na lista; o conteúdo real de BlocoDestaque fica
                                // montado fora da LazyColumn (com graphicsLayer) para não recompor
                                // nem medir do zero no meio da subida para "Continuar assistindo".
                                Spacer(Modifier.fillMaxWidth().height(ALTURA_DESTAQUE))
                            }
                        }

                        itemsIndexed(secoesExibidas, key = { _, secao -> chaveDe(secao) }) { indiceSecao, secao ->
                            val indiceVertical = indiceSecao + offsetSecao
                            Box(Modifier.testTag("$tagSecao:$indiceSecao")) {
                                when (secao) {
                                    is SecaoFileira.Continuar -> {
                                        val lista = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
                                        DisposableEffect(lista) {
                                            listasRegistradas["continuar"] = lista
                                            onDispose { listasRegistradas.remove("continuar") }
                                        }
                                        FileiraContinuar(
                                            itens = secao.itens,
                                            registro = registro,
                                            navegouPorTecla = { System.currentTimeMillis() - ultimaTeclaEm < 500 },
                                            estadoLista = lista,
                                            aoFocar = { id, itemFoco ->
                                                val indiceItem = secao.itens.indexOfFirst { it.anime.id == itemFoco.anime.id }
                                                    .coerceAtLeast(0)
                                                focoReal = AlvoFoco(indiceVertical, indiceItem, "continuar")
                                                if (marcaRestauracao.aceita(id, focoId)) {
                                                    val alvoMudou = id != focoId
                                                    focoId = id
                                                    ultimoFocoPorSecao[chaveDe(secao)] = id
                                                    if (alvoMudou) ultimoAlvo = focoReal
                                                    marcaRestauracao.desarmar()
                                                }
                                            },
                                            aoFocarNaFileira = {
                                                if (!marcaRestauracao.ativa && !menuAberto) {
                                                    pilulaFocada = false
                                                    menuAtivoFocado = false
                                                    mudouNoMenu = false
                                                    blocoFocado = indiceVertical
                                                }
                                            },
                                            aoClicar = { aoAbrirPlayer(it.anime.id, it.episodio.id) },
                                            aoAbrirMenu = abrirMenu,
                                            aoMarcarAssistido = aoMarcarAssistidoContinuar,
                                            aoIrParaAnime = { aoAbrirAnime(it.anime.id) },
                                            aoMenuMudou = { menuContinuarAberto = it },
                                            escala = if (abaAtiva == Aba.MinhaArea) {
                                                ESCALA_CONTINUAR_MINHA_AREA
                                            } else {
                                                ESCALA_CONTINUAR_INICIO
                                            },
                                        )
                                    }

                                    is SecaoFileira.Animes -> {
                                        val fileira = secao.fileira
                                        val lista = rememberSaveable(fileira.id, saver = LazyListState.Saver) { LazyListState() }
                                        DisposableEffect(lista) {
                                            listasRegistradas[fileira.id] = lista
                                            onDispose { listasRegistradas.remove(fileira.id) }
                                        }
                                        FileiraAnime(
                                            fileiraId = fileira.id,
                                            titulo = fileira.titulo,
                                            animes = fileira.animes,
                                            nomesGeneros = nomesGeneros,
                                            registro = registro,
                                            navegouPorTecla = { System.currentTimeMillis() - ultimaTeclaEm < 500 },
                                            estadoLista = lista,
                                            aoFocar = { id, itemFoco ->
                                                val indiceItem = fileira.animes.indexOfFirst { it.id == itemFoco.anime.id }
                                                focoReal = AlvoFoco(indiceVertical, indiceItem.coerceAtLeast(0), fileira.id)
                                                if (marcaRestauracao.aceita(id, focoId)) {
                                                    val alvoMudou = id != focoId
                                                    focoId = id
                                                    ultimoFocoPorSecao[chaveDe(secao)] = id
                                                    if (alvoMudou) ultimoAlvo = focoReal
                                                    marcaRestauracao.desarmar()
                                                }
                                                if (indiceItem >= 0 && indiceItem >= fileira.animes.size - 3) {
                                                    aoAproximarDoFimHorizontal(fileira.id)
                                                }
                                            },
                                            aoFocarNaFileira = {
                                                if (!marcaRestauracao.ativa && !menuAberto) {
                                                    pilulaFocada = false
                                                    menuAtivoFocado = false
                                                    mudouNoMenu = false
                                                    blocoFocado = indiceVertical
                                                }
                                            },
                                            aoClicar = { aoAbrirAnime(it.id) },
                                            aoAbrirMenu = abrirMenu,
                                            aoClicarTitulo = aoClicarTituloFileira[fileira.id],
                                            tituloFocavel = focoId?.startsWith("a:${fileira.id}:") == true || focoId == "titulo:${fileira.id}",
                                            aoFocarTitulo = {
                                                val idTitulo = "titulo:${fileira.id}"
                                                focoReal = AlvoFoco(indiceVertical, 0, fileira.id)
                                                if (marcaRestauracao.aceita(idTitulo, focoId)) {
                                                    val alvoMudou = idTitulo != focoId
                                                    focoId = idTitulo
                                                    if (alvoMudou) ultimoAlvo = focoReal
                                                    marcaRestauracao.desarmar()
                                                }
                                            },
                                        )
                                    }

                                    is SecaoFileira.Generos -> {
                                        val lista = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
                                        DisposableEffect(lista) {
                                            listasRegistradas["generos"] = lista
                                            onDispose { listasRegistradas.remove("generos") }
                                        }
                                        FileiraGeneros(
                                            generos = secao.generos,
                                            registro = registro,
                                            navegouPorTecla = { System.currentTimeMillis() - ultimaTeclaEm < 500 },
                                            estadoLista = lista,
                                            aoFocar = {
                                                val id = "g:${it.id}"
                                                val indiceItem = secao.generos.indexOfFirst { g -> g.id == it.id }
                                                    .coerceAtLeast(0)
                                                focoReal = AlvoFoco(indiceVertical, indiceItem, "generos")
                                                if (marcaRestauracao.aceita(id, focoId)) {
                                                    val alvoMudou = id != focoId
                                                    focoId = id
                                                    ultimoFocoPorSecao[chaveDe(secao)] = id
                                                    if (alvoMudou) ultimoAlvo = focoReal
                                                    marcaRestauracao.desarmar()
                                                }
                                            },
                                            aoFocarNaFileira = {
                                                if (!marcaRestauracao.ativa && !menuAberto) {
                                                    pilulaFocada = false
                                                    menuAtivoFocado = false
                                                    mudouNoMenu = false
                                                    blocoFocado = indiceVertical
                                                }
                                            },
                                            aoClicar = { aoAbrirGenero(it.id) },
                                            aoAbrirMenu = abrirMenu,
                                        )
                                    }

                                    is SecaoFileira.Vazia -> {
                                        Column(Modifier.padding(horizontal = Formas.margemHorizontal)) {
                                            Texto(
                                                secao.titulo,
                                                Textos.tituloFileira,
                                                modifier = Modifier.padding(bottom = 10.dp),
                                            )
                                            Texto(
                                                secao.mensagem,
                                                Textos.metaDestaque.copy(fontSize = 12.sp),
                                                Color.White.copy(alpha = 0.60f),
                                            )
                                        }
                                    }

                                    is SecaoFileira.Acoes -> {
                                        FileiraAcoes(
                                            secaoId = secao.id,
                                            acoes = secao.acoes,
                                            registro = registro,
                                            aoFocar = { id ->
                                                val indiceItem = secao.acoes.indexOfFirst { "acao:${secao.id}:${it.id}" == id }
                                                    .coerceAtLeast(0)
                                                focoReal = AlvoFoco(indiceVertical, indiceItem, secao.id)
                                                if (marcaRestauracao.aceita(id, focoId)) {
                                                    val alvoMudou = id != focoId
                                                    focoId = id
                                                    ultimoFocoPorSecao[chaveDe(secao)] = id
                                                    if (alvoMudou) ultimoAlvo = focoReal
                                                    marcaRestauracao.desarmar()
                                                }
                                            },
                                            aoFocarNaFileira = {
                                                if (!marcaRestauracao.ativa && !menuAberto) {
                                                    pilulaFocada = false
                                                    menuAtivoFocado = false
                                                    mudouNoMenu = false
                                                    blocoFocado = indiceVertical
                                                }
                                            },
                                            aoClicar = secao.aoEscolher,
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "respiro-fim") {
                            Spacer(Modifier.height(260.dp))
                        }
                    }
                }

                if (temDestaque) {
                    val indiceSeguro = indiceDestaque.coerceIn(0, destaques.lastIndex)
                    val destaqueAtual = destaques[indiceSeguro]
                    BlocoDestaque(
                        destaque = destaqueAtual,
                        indiceAtual = indiceSeguro,
                        total = destaques.size,
                        progressoAtual = { progressoDestaque.floatValue },
                        deslocamentoY = {
                            if (listaVertical.firstVisibleItemIndex > 0) {
                                alturaDestaquePx.toFloat()
                            } else {
                                listaVertical.firstVisibleItemScrollOffset.toFloat()
                            }
                        },
                        opacidadeConteudo = {
                            if (listaVertical.firstVisibleItemIndex > 0) {
                                0f
                            } else {
                                val limite = (deslocamentoFaixaDestaquePx * 0.65f).coerceAtLeast(1f)
                                (1f - listaVertical.firstVisibleItemScrollOffset / limite).coerceIn(0f, 1f)
                            }
                        },
                        podeFocar = { conteudoFocavel && (blocoFocado == 0 || (!marcaRestauracao.ativa && blocoFocado <= 1)) },
                        nomesGeneros = nomesGeneros,
                        naMinhaLista = destaqueAtual.anime.id in idsMinhaLista,
                        registro = registro,
                        aoFocarBotao = { idBotao ->
                            focoReal = AlvoFoco(0, 0, "")
                            if (marcaRestauracao.aceita(idBotao, focoId)) {
                                val alvoMudou = idBotao != focoId
                                focoId = idBotao
                                blocoFocado = 0
                                if (alvoMudou) ultimoAlvo = AlvoFoco(0, 0, "")
                                pilulaFocada = false
                                menuAtivoFocado = false
                                mudouNoMenu = false
                                marcaRestauracao.desarmar()
                            }
                        },
                        aoMudarFocoNosBotoes = { focoNosBotoesDestaque = it },
                        aoTeclaNoDestaque = { reiniciarCarrossel(aguardarPilula = false) },
                        aoIrParaPilula = { focarPilula() },
                        aoDescerParaFileiras = {
                            irParaSecaoVertical(0)
                        },
                        aoAbrirMenu = abrirMenu,
                        aoAssistir = { aoAssistirDestaque(destaqueParaOk(destaqueAtual)) },
                        aoAlternarLista = { aoAlternarMinhaLista(destaqueParaOk(destaqueAtual).anime.id) },
                        aoAbrirInfo = { aoAbrirAnime(destaqueParaOk(destaqueAtual).anime.id) },
                        aoProximo = {
                            destaqueAntesTrocaAuto = null
                            reiniciarCarrossel(aguardarPilula = true)
                            indiceDestaque = (indiceSeguro + 1) % destaques.size
                        },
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
    }
}

@Composable
private fun FundoDestaqueInicio(
    destaques: List<DestaqueInicio>,
    indiceDestaque: () -> Int,
    emFileiras: () -> Boolean,
    listaVertical: LazyListState,
    alturaTela: androidx.compose.ui.unit.Dp,
    alturaDestaquePx: Int,
    aoProximaPronta: (String) -> Unit,
) {
    val indiceSeguro = indiceDestaque().coerceIn(0, destaques.lastIndex)
    val destaqueAtual = destaques[indiceSeguro]
    val destaqueProximo = destaques[(indiceSeguro + 1) % destaques.size]

    // Mantém ArteDestaque montado para não destruir o ImageBitmap na GPU nem disparar
    // recarga do Coil ao subir de volta para "Continuar assistindo"; fora da tela,
    // alturaVisivelPx retorna 0 e o Canvas sai imediatamente (zero overdraw).
    val alturaTelaPx = with(LocalDensity.current) { alturaTela.roundToPx() }
    ArteDestaque(
        url = destaqueAtual.anime.arteSemLogo ?: destaqueAtual.anime.paisagem,
        urlProximo = destaqueProximo.anime.arteSemLogo ?: destaqueProximo.anime.paisagem,
        urlReserva = destaqueAtual.anime.arteSemLogo?.let { destaqueAtual.anime.paisagem },
        urlReservaProximo = destaqueProximo.anime.arteSemLogo?.let { destaqueProximo.anime.paisagem },
        altura = alturaTela,
        aoProximaPronta = aoProximaPronta,
        modifier = Modifier.fillMaxSize(),
        deslocamentoY = {
            if (listaVertical.firstVisibleItemIndex > 0) alturaTelaPx else listaVertical.firstVisibleItemScrollOffset
        },
        alturaVisivelPx = {
            if (listaVertical.firstVisibleItemIndex > 0) {
                0
            } else {
                val scroll = listaVertical.firstVisibleItemScrollOffset
                if (scroll <= 0 && !emFileiras()) {
                    Int.MAX_VALUE
                } else {
                    (alturaTelaPx - scroll).coerceAtLeast(0)
                }
            }
        },
    )
}

@Composable
private fun BlocoDestaque(
    destaque: DestaqueInicio,
    indiceAtual: Int,
    total: Int,
    progressoAtual: () -> Float,
    deslocamentoY: () -> Float,
    opacidadeConteudo: () -> Float,
    podeFocar: () -> Boolean,
    nomesGeneros: Map<String, String>,
    naMinhaLista: Boolean,
    registro: RegistroFoco,
    aoFocarBotao: (String) -> Unit,
    aoMudarFocoNosBotoes: (Boolean) -> Unit,
    aoTeclaNoDestaque: () -> Unit,
    aoIrParaPilula: () -> Unit,
    aoDescerParaFileiras: () -> Unit,
    aoAbrirMenu: () -> Unit,
    aoAssistir: () -> Unit,
    aoAlternarLista: () -> Unit,
    aoAbrirInfo: () -> Unit,
    aoProximo: () -> Unit,
) {
    contadorComposicaoBlocoDestaque++
    val focoPrincipal = remember { FocusRequester() }
    val focoLista = remember { FocusRequester() }
    val focoInfo = remember { FocusRequester() }
    val focoProximo = remember { FocusRequester() }

    DisposableEffect(Unit) {
        registro.registrar("destaque:principal", focoPrincipal)
        registro.registrar("destaque:lista", focoLista)
        registro.registrar("destaque:info", focoInfo)
        registro.registrar("destaque:proximo", focoProximo)
        onDispose {
            registro.remover("destaque:principal", focoPrincipal)
            registro.remover("destaque:lista", focoLista)
            registro.remover("destaque:info", focoInfo)
            registro.remover("destaque:proximo", focoProximo)
        }
    }

    val anime = destaque.anime
    val ep = destaque.episodioContinuar
    val rotuloPrincipal = if (ep != null) {
        "Continuar T${ep.temporada} E${ep.numero}"
    } else {
        "Assistir T1 E1"
    }
    val generosTexto = anime.generos.mapNotNull { nomesGeneros[it] }.take(2).joinToString(" · ")
    val linhaMeta = listOfNotNull("Série", generosTexto.takeIf { it.isNotEmpty() }).joinToString(" · ")
    val rotulosIdioma = rotulosIdiomaDestaque(anime)
    val infoExtra = if (ep != null) {
        val faltam = kotlin.math.ceil((ep.duracaoSeg - ep.progressoSeg).coerceAtLeast(0) / 60.0).toInt()
        listOfNotNull("T${ep.temporada} E${ep.numero} · faltam $faltam min", rotulosIdioma.extra).joinToString("\n")
    } else {
        val linhaIdioma = listOfNotNull(
            anime.ano.takeIf { it > 0 }?.toString(),
            rotulosIdioma.metadado,
        ).joinToString(" · ")
        val primeiraLinha = if (anime.episodioNovo) {
            "Novo episódio disponível"
        } else {
            linhaIdioma
        }
        val segundaLinha = if (anime.episodioNovo) {
            linhaIdioma
        } else {
            "Disponível na Crunchyroll"
        }
        "$primeiraLinha\n$segundaLinha"
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(ALTURA_DESTAQUE)
            .graphicsLayer {
                translationY = -deslocamentoY()
                alpha = opacidadeConteudo()
            }
            .focusProperties { canFocus = podeFocar() }
            .testTag("destaque:bloco")
            .onPreviewKeyEvent { evento ->
                if (evento.type == KeyEventType.KeyDown) {
                    when (evento.key) {
                        Key.DirectionUp -> {
                            aoIrParaPilula()
                            true
                        }
                        Key.DirectionDown -> {
                            aoDescerParaFileiras()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = Formas.margemHorizontal, bottom = 20.dp)
                .width(360.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Texto(
                anime.titulo,
                Textos.tituloDestaque,
                Cores.texto,
                modifier = Modifier.testTag("destaque:titulo"),
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Texto(
                    linhaMeta,
                    Textos.metaDestaque,
                    Color.White.copy(alpha = 0.70f),
                    modifier = Modifier.weight(1f, fill = false),
                    maxLinhas = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SeloContorno(anime.classificacao)
            }
            Texto(
                anime.sinopse,
                Textos.sinopseDestaque,
                Color.White.copy(alpha = 0.70f),
                modifier = Modifier.testTag("destaque:sinopse"),
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.onFocusChanged { aoMudarFocoNosBotoes(it.hasFocus) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotaoTV(
                    texto = rotuloPrincipal,
                    aoClicar = aoAssistir,
                    foco = focoPrincipal,
                    testTag = "destaque:principal",
                    aoFocar = { aoFocarBotao("destaque:principal") },
                    aoEsquerda = aoAbrirMenu,
                )
                BotaoCircularTV(
                    aoClicar = aoAlternarLista,
                    foco = focoLista,
                    testTag = "destaque:lista",
                    aoFocar = { aoFocarBotao("destaque:lista") },
                ) { cor ->
                    IconeMinhaListaAnimado(naLista = naMinhaLista, cor = cor)
                }
                BotaoCircularTV(
                    aoClicar = aoAbrirInfo,
                    foco = focoInfo,
                    testTag = "destaque:info",
                    aoFocar = { aoFocarBotao("destaque:info") },
                ) { cor ->
                    IconeInfo(cor)
                }
                if (total > 1) {
                    BotaoCircularTV(
                        aoClicar = aoProximo,
                        foco = focoProximo,
                        testTag = "destaque:proximo",
                        aoFocar = { aoFocarBotao("destaque:proximo") },
                        modifier = Modifier.onPreviewKeyEvent { evento ->
                            // R21 B1: Direita no último botão do banner troca de destaque manualmente
                            // reiniciando o tempo do novo destaque uma única vez.
                            if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionRight) {
                                aoProximo()
                                true
                            } else {
                                false
                            }
                        },
                    ) { cor ->
                        IconeSetaDireita(cor)
                    }
                }
            }
            Texto(
                infoExtra,
                Textos.metaDestaque,
                Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .padding(top = 2.dp)
                    .testTag("destaque:extra"),
                maxLinhas = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (total > 1) {
            // Contêiner em pílula preta translúcida (R01): altura 14 dp, padding horizontal 6 dp.
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 6.dp)
                    .testTag("destaque:pontos"),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(total) { i ->
                    val ativo = i == indiceAtual
                    val expansao by animateFloatAsState(
                        targetValue = if (ativo) 1f else 0f,
                        animationSpec = tweenMov(DURACAO_TROCA_PONTOS_MS.toInt()),
                        label = "pontoExpansao$i",
                    )
                    val tamanhoBaseAlvo = when {
                        ativo -> 4.dp
                        i == 0 && indiceAtual >= 3 -> 2.dp
                        i == 1 && indiceAtual >= 4 -> 3.dp
                        i == total - 1 && indiceAtual <= total - 4 -> 2.dp
                        i == total - 2 && indiceAtual <= total - 5 -> 3.dp
                        else -> 4.dp
                    }
                    val alturaPonto by animateDpAsState(
                        targetValue = tamanhoBaseAlvo,
                        animationSpec = tweenMov(DURACAO_TROCA_PONTOS_MS.toInt()),
                        label = "pontoAltura$i",
                    )
                    val larguraPonto by animateDpAsState(
                        targetValue = if (ativo) 24.dp else tamanhoBaseAlvo,
                        animationSpec = tweenMov(DURACAO_TROCA_PONTOS_MS.toInt()),
                        label = "pontoLargura$i",
                    )
                    // Pílula de 24 x 4 dp com trilho branco 0.30 e progresso em pílula branca
                    // de pontas arredondadas recortada dentro do trilho (lido só no desenho).
                    Canvas(
                        Modifier
                            .width(larguraPonto)
                            .height(alturaPonto)
                            .clip(CircleShape)
                            .then(if (ativo) Modifier.testTag("destaque:progresso") else Modifier.testTag("destaque:ponto:$i")),
                    ) {
                        val corTrilha = lerp(
                            Color.White.copy(alpha = 0.50f),
                            Color.White.copy(alpha = 0.30f),
                            expansao,
                        )
                        drawRect(color = corTrilha)
                        if (ativo && expansao >= 0.99f) {
                            val fracao = progressoAtual().coerceIn(0f, 1f)
                            if (fracao > 0f) {
                                val r = CornerRadius(size.height / 2f, size.height / 2f)
                                drawRoundRect(
                                    color = Cores.texto,
                                    size = Size(size.width * fracao, size.height),
                                    cornerRadius = r,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Rola suavemente até (indiceAlvo, offsetAlvoPx) em [duracaoMs] com a curva do projeto,
 * sem a mola padrão de animateScrollToItem. Se cancelado por nova tecla, para na posição atual.
 * Com [reduzir] (Reduzir movimento) a rolagem é imediata.
 */
internal suspend fun LazyListState.rolarSuavePara(indiceAlvo: Int, offsetAlvoPx: Int, reduzir: Boolean, duracaoMs: Int = 650) {
    if (reduzir) { scrollToItem(indiceAlvo, offsetAlvoPx); return }
    val visivel = layoutInfo.visibleItemsInfo.firstOrNull { it.index == indiceAlvo }
    val deltaPx = if (visivel != null) {
        visivel.offset + offsetAlvoPx
    } else {
        val primeiro = layoutInfo.visibleItemsInfo.firstOrNull()
        val passoMedio = layoutInfo.visibleItemsInfo
            .map { it.size + layoutInfo.mainAxisItemSpacing }
            .average()
            .takeIf { !it.isNaN() && it > 0.0 }
            ?.toFloat()
            ?: 260f
        if (primeiro != null) {
            ((indiceAlvo - primeiro.index) * passoMedio + primeiro.offset + offsetAlvoPx).toInt()
        } else {
            scrollToItem(indiceAlvo, offsetAlvoPx)
            return
        }
    }
    if (deltaPx != 0) {
        animateScrollBy(deltaPx.toFloat(), tweenMov(duracaoMs, reduzir))
    }
    val depois = layoutInfo.visibleItemsInfo.firstOrNull { it.index == indiceAlvo }
    if (depois == null || kotlin.math.abs(depois.offset + offsetAlvoPx) > 2) {
        scrollToItem(indiceAlvo, offsetAlvoPx)
    }
}

/** O foco do Compose rola sozinho; aqui a rolagem é controlada pela posição da fileira em foco. */
internal val SemRolagemAutomatica = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/**
 * Ajustes 4 (P6): esqueleto no layout ATUAL das telas.
 * Início: arte do destaque (442 dp) com título, sinopse e botões nas MESMAS posições do carregado
 * (botões em ~360 dp) + fileira Continuar (205x115) e pôsteres (130x195), sem sobreposição.
 * Minha área (sem destaque): as mesmas fileiras, começando no topo.
 */
@Composable
fun CarregandoInicio(
    foco: FocusRequester = remember { FocusRequester() },
    aoSubir: () -> Unit = {},
    comDestaque: Boolean = false,
) {
    Box(Modifier.fillMaxSize().testTag(if (comDestaque) "inicio:esqueleto" else "minhaArea:esqueleto")) {
        if (comDestaque) {
            // Arte do destaque cobrindo o topo e passando por trás do título da 1ª fileira
            // (no carregado a arte continua atrás das fileiras; assim não há faixa escura).
            BlocoEsqueleto(
                Modifier
                    .fillMaxWidth()
                    .height(ALTURA_DESTAQUE + 70.dp)
                    .testTag("esqueleto:destaque:arte"),
                raio = 0.dp,
            )
            // Título, sinopse e botões na mesma faixa do destaque real (botões em ~360 dp).
            Box(Modifier.fillMaxWidth().height(ALTURA_DESTAQUE)) {
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = Formas.margemHorizontal, bottom = 20.dp)
                        .width(360.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    BlocoEsqueleto(Modifier.width(300.dp).height(38.dp), raio = 8.dp)
                    BlocoEsqueleto(Modifier.width(210.dp).height(13.dp), raio = 4.dp)
                    BlocoEsqueleto(Modifier.fillMaxWidth().height(34.dp), raio = 6.dp)
                    Row(
                        Modifier.testTag("esqueleto:destaque:botoes"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BlocoEsqueleto(Modifier.width(210.dp).height(33.dp), raio = 999.dp)
                        BlocoEsqueleto(Modifier.size(33.dp), raio = 999.dp)
                        BlocoEsqueleto(Modifier.size(33.dp), raio = 999.dp)
                        BlocoEsqueleto(Modifier.size(33.dp), raio = 999.dp)
                    }
                    BlocoEsqueleto(Modifier.width(230.dp).height(12.dp), raio = 4.dp)
                }
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = if (comDestaque) ALTURA_DESTAQUE else 136.dp),
        ) {
            // Nó neutro de foco enquanto carrega: invisível, sem contorno, só para o foco não ficar
            // na pílula do menu (que pareceria "aberta" com o foco). Ao carregar, o foco vai ao 1º card.
            val aro = rememberAroCarregando()
            Box(
                Modifier
                    .size(1.dp)
                    .testTag("inicio:focoCarregando")
                    .onPreviewKeyEvent { evento ->
                        if (evento.type == KeyEventType.KeyDown && evento.key == Key.DirectionUp) {
                            aoSubir()
                            true
                        } else {
                            false
                        }
                    }
                    .alvoDeFocoCarregando(foco, aro),
            )
            FileiraEsqueleto(
                larguraCartao = LARGURA_CONTINUAR * ESCALA_CONTINUAR_INICIO,
                alturaCartao = ALTURA_CONTINUAR * ESCALA_CONTINUAR_INICIO,
                cartoes = 4,
                tag = "esqueleto:fileira:continuar",
                aroNoPrimeiro = aro,
            )
            Spacer(Modifier.height(Formas.espacoFileiras))
            FileiraEsqueleto(
                larguraCartao = 130.dp,
                alturaCartao = 195.dp,
                cartoes = 7,
                tag = "esqueleto:fileira:posteres",
            )
            if (comDestaque) {
                Spacer(Modifier.height(Formas.espacoFileiras))
                FileiraEsqueleto(larguraCartao = 130.dp, alturaCartao = 195.dp, cartoes = 7)
            }
        }
    }
}

@Composable
private fun FileiraEsqueleto(
    larguraCartao: androidx.compose.ui.unit.Dp,
    alturaCartao: androidx.compose.ui.unit.Dp,
    cartoes: Int,
    tag: String? = null,
    /** Aro do foco do esqueleto: só no primeiro cartão (onde o foco vai pousar ao carregar). */
    aroNoPrimeiro: AroCarregando? = null,
) {
    BlocoEsqueleto(
        Modifier
            .padding(start = Formas.margemHorizontal, bottom = 10.dp)
            .width(180.dp)
            .height(18.dp),
        raio = 6.dp,
    )
    Row(
        Modifier
            .padding(start = Formas.margemHorizontal)
            .wrapContentWidth(align = Alignment.Start, unbounded = true)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(Formas.espacoCartoes),
    ) {
        repeat(cartoes) { i ->
            BlocoEsqueleto(
                Modifier
                    .width(larguraCartao)
                    .height(alturaCartao)
                    .then(if (i == 0 && aroNoPrimeiro != null) Modifier.aroNoPrimeiroBloco(aroNoPrimeiro, Formas.cartao) else Modifier),
                raio = Formas.cartao,
            )
        }
    }
}

@Composable
fun VazioTela(mensagem: String) {
    AvisoEstado(titulo = mensagem)
}

/**
 * Id do episódio que o "Assistir" do destaque toca, sem ler a série inteira (One Piece tem mais de mil):
 * onde o perfil parou ([Repositorio.retomada]) ou, sem isso, o 1º episódio da 1ª temporada.
 */
internal suspend fun episodioParaAssistir(repositorio: Repositorio, animeId: String): String? {
    repositorio.retomada(animeId)?.let { return it.episodioId }
    val primeira = repositorio.temporadas(animeId).minByOrNull { it.numero } ?: return null
    return repositorio.episodiosDaTemporada(animeId, primeira.numero).minByOrNull { it.numero }?.id
}
