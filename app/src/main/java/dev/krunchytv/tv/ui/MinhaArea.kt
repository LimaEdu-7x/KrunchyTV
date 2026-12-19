package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.avisoDeErro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TelaMinhaArea(
    repositorio: Repositorio,
    ativa: Boolean = true,
    abaAtiva: Aba,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    sinalVoltarAoTopo: Int = 0,
) {
    // Ao voltar de um anime, o último conteúdo (inclusive histórico e listas) aparece na hora.
    val cacheInicial = remember { CacheTelas.minhaAreaPara(repositorio) }
    var carregando by remember { mutableStateOf(cacheInicial == null) }
    var erro by remember { mutableStateOf<String?>(null) }
    var continuar by remember { mutableStateOf(cacheInicial?.continuar ?: emptyList()) }
    var minhaLista by remember { mutableStateOf(cacheInicial?.minhaLista ?: emptyList()) }
    var historico by remember { mutableStateOf(cacheInicial?.historico ?: emptyList()) }
    var paginaHistorico by remember { mutableIntStateOf(cacheInicial?.paginaHistorico ?: 0) }
    var historicoEsgotado by remember { mutableStateOf(cacheInicial?.historicoEsgotado ?: false) }
    var carregandoMaisHistorico by remember { mutableStateOf(false) }
    var crunchylistas by remember { mutableStateOf(cacheInicial?.crunchylistas ?: emptyList()) }
    var extrasCarregados by remember { mutableStateOf(cacheInicial?.extrasCarregados ?: false) }
    var carregandoExtras by remember { mutableStateOf(false) }
    var nomesGeneros by remember { mutableStateOf(cacheInicial?.nomesGeneros ?: emptyMap()) }
    var tentativa by remember { mutableIntStateOf(0) }
    var recarregarSilencioso by remember { mutableIntStateOf(0) }
    var avisoToast by remember { mutableStateOf<String?>(null) }
    var avisoSeq by remember { mutableIntStateOf(0) }
    var painelListas by rememberSaveable { mutableStateOf(false) }
    var telaHistoricoAberta by rememberSaveable { mutableStateOf(false) }
    var confirmarLimparHistorico by remember { mutableStateOf(false) }
    // Sinal para o TelaComFileiras restaurar o foco ao botão que abriu um painel/diálogo.
    var sinalFoco by remember { mutableIntStateOf(0) }
    val escopo = rememberCoroutineScope()

    LaunchedEffect(avisoSeq) {
        if (avisoSeq > 0 && avisoToast != null) {
            delay(2400L)
            avisoToast = null
        }
    }

    fun aplicarPaginaHistorico(pagina: Int, itens: List<Anime>) {
        if (itens.isEmpty()) {
            historicoEsgotado = true
            return
        }
        paginaHistorico = pagina
        val vistos = historico.map { it.id }.toHashSet()
        val novos = itens.filter { vistos.add(it.id) }
        if (novos.isNotEmpty()) {
            historico = historico + novos
        }
    }

    LaunchedEffect(tentativa) {
        // Com cache (e sem "tentar de novo"), só atualiza o topo; histórico e listas ficam como estavam.
        val reaproveita = cacheInicial != null && tentativa == 0
        if (!reaproveita) {
            carregando = true
            extrasCarregados = false
            paginaHistorico = 0
            historicoEsgotado = false
        }
        erro = null
        carregandoMaisHistorico = false
        try {
            nomesGeneros = repositorio.generos().associate { it.id to it.nome }
            continuar = repositorio.continuar().toList()
            minhaLista = repositorio.minhaLista()
            if (reaproveita) {
                carregando = false
                return@LaunchedEffect
            }
            historico = emptyList()
            // Se o topo estiver vazio ou sem Minha lista, já carrega página 1 do Histórico e Crunchylistas
            // para compor o conteúdo inicial. Caso contrário, carrega sob demanda ao rolar na vertical.
            if (continuar.isEmpty() || minhaLista.isEmpty()) {
                val pagina1 = runCatching { repositorio.historico(1) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
                aplicarPaginaHistorico(1, pagina1)
                crunchylistas = runCatching { repositorio.crunchylistas() }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
                extrasCarregados = true
            } else {
                crunchylistas = emptyList()
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
            android.util.Log.e("KrunchyTV", "Falha ao carregar sua área", e)
            erro = "Não foi possível carregar sua área."
        }
        carregando = false
    }

    LaunchedEffect(recarregarSilencioso) {
        if (recarregarSilencioso == 0) return@LaunchedEffect
        try {
            continuar = repositorio.continuar().toList()
            minhaLista = repositorio.minhaLista()
            if (extrasCarregados) {
                val paginas = paginaHistorico.coerceAtLeast(1)
                val novoHistorico = mutableListOf<Anime>()
                val vistos = HashSet<String>()
                var esgotou = false
                for (p in 1..paginas) {
                    val itensPag = repositorio.historico(p)
                    if (itensPag.isEmpty()) {
                        esgotou = true
                        break
                    }
                    itensPag.forEach { if (vistos.add(it.id)) novoHistorico.add(it) }
                }
                historico = novoHistorico
                historicoEsgotado = esgotou
                crunchylistas = repositorio.crunchylistas()
            }
        } catch (e: Exception) {
            if (e.cancelamentoDeVerdade()) throw e
        }
    }

    LaunchedEffect(carregando, continuar, minhaLista, historico, crunchylistas, extrasCarregados, paginaHistorico, historicoEsgotado) {
        if (!carregando && erro == null) {
            CacheTelas.salvarMinhaArea(
                repositorio,
                CacheTelas.MinhaArea(
                    continuar, minhaLista, historico, paginaHistorico, historicoEsgotado,
                    crunchylistas, extrasCarregados, nomesGeneros,
                ),
            )
        }
    }

    fun carregarExtrasSobDemanda() {
        if (extrasCarregados || carregandoExtras) return
        carregandoExtras = true
        escopo.launch {
            try {
                if (paginaHistorico == 0 && !historicoEsgotado) {
                    val pagina1 = runCatching { repositorio.historico(1) }
                        .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                        .getOrDefault(emptyList())
                    aplicarPaginaHistorico(1, pagina1)
                }
                crunchylistas = runCatching { repositorio.crunchylistas() }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
                extrasCarregados = true
            } catch (e: CancellationException) {
                throw e
            } finally {
                carregandoExtras = false
            }
        }
    }

    fun carregarProximaPaginaHistorico() {
        if (historicoEsgotado || carregandoMaisHistorico || paginaHistorico < 1) return
        carregandoMaisHistorico = true
        val proxima = paginaHistorico + 1
        escopo.launch {
            try {
                val itens = runCatching { repositorio.historico(proxima) }
                    .onFailure { if (it.cancelamentoDeVerdade()) throw it }
                    .getOrDefault(emptyList())
                aplicarPaginaHistorico(proxima, itens)
            } catch (e: CancellationException) {
                throw e
            } finally {
                carregandoMaisHistorico = false
            }
        }
    }

    val secoes = remember(continuar, minhaLista, historico, crunchylistas, painelListas, confirmarLimparHistorico) {
        val listasValidas = crunchylistas.filter { it.animes.isNotEmpty() }
        val temOutras = continuar.isNotEmpty() || historico.isNotEmpty() || listasValidas.isNotEmpty()
        buildList {
            if (continuar.isNotEmpty()) add(SecaoFileira.Continuar(continuar))
            if (minhaLista.isNotEmpty()) {
                add(SecaoFileira.Animes(Fileira(id = "minha_lista", titulo = "Minha lista", animes = minhaLista)))
                if (historico.isNotEmpty()) {
                    add(SecaoFileira.Animes(Fileira(id = "historico", titulo = "Histórico", animes = historico)))
                }
                listasValidas.forEach { add(SecaoFileira.Animes(it)) }
            } else if (temOutras) {
                add(
                    SecaoFileira.Vazia(
                        id = "minha_lista_vazia",
                        titulo = "Minha lista",
                        mensagem = "Sua lista está vazia. Adicione animes pela página deles.",
                    ),
                )
                listasValidas.forEach { add(SecaoFileira.Animes(it)) }
                if (historico.isNotEmpty()) {
                    add(SecaoFileira.Animes(Fileira(id = "historico", titulo = "Histórico", animes = historico)))
                }
            }
            if (continuar.isNotEmpty() || minhaLista.isNotEmpty() || historico.isNotEmpty() || crunchylistas.isNotEmpty()) {
                add(
                    SecaoFileira.Acoes(
                        id = "minhaArea:acoes",
                        acoes = listOf(
                            AcaoFileira("listas", "Minhas listas"),
                            AcaoFileira("limparHistorico", "Limpar histórico"),
                        ),
                        aoEscolher = { acao ->
                            when (acao.id) {
                                "listas" -> painelListas = true
                                "limparHistorico" -> confirmarLimparHistorico = true
                            }
                        },
                    ),
                )
            }
        }
    }

    TelaComFileiras(
        ativa = ativa,
        abaAtiva = abaAtiva,
        carregando = carregando,
        erro = erro,
        secoes = secoes,
        nomesGeneros = nomesGeneros,
        mensagemVazia = "Sua lista está vazia. Adicione animes pela página deles.",
        aoTentar = { tentativa++ },
        aoEscolherAba = aoEscolherAba,
        aoAbrirAnime = aoAbrirAnime,
        aoAbrirGenero = {},
        aoAbrirPlayer = aoAbrirPlayer,
        avisoToast = avisoToast,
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
        tagSecao = "minhaArea:secao",
        aoAproximarDoFim = ::carregarExtrasSobDemanda,
        aoAproximarDoFimHorizontal = { fileiraId ->
            if (fileiraId == "historico") carregarProximaPaginaHistorico()
        },
        sinalVoltarAoTopo = sinalVoltarAoTopo,
        sinalDeFoco = sinalFoco,
        conteudoFocavel = !painelListas && !confirmarLimparHistorico && !telaHistoricoAberta,
        aoClicarTituloFileira = mapOf("historico" to { telaHistoricoAberta = true }),
    )

    val reduzir = LocalReduzirMovimento.current
    // Painel das listas entra com fade + deslize curtos (interrompível, curva do app).
    androidx.compose.animation.AnimatedVisibility(
        visible = painelListas,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(if (reduzir) 0 else 200, easing = CurvaMovimento)) +
            androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(if (reduzir) 0 else 200, easing = CurvaMovimento)) { it / 12 },
        // Sem animação de saída: o foco volta ao botão que abriu o painel no mesmo quadro em que ele some.
        exit = androidx.compose.animation.ExitTransition.None,
    ) {
        TelaMinhasListas(
            repositorio = repositorio,
            aoFechar = {
                painelListas = false
                sinalFoco++
            },
            aoAbrirAnime = aoAbrirAnime,
            aoIrParaInicio = {
                painelListas = false
                aoEscolherAba(Aba.Inicio)
            },
            aoAlterou = { recarregarSilencioso++ },
        )
    }
    if (telaHistoricoAberta) {
        TelaHistorico(
            repositorio = repositorio,
            aoFechar = {
                telaHistoricoAberta = false
                sinalFoco++
            },
            aoAbrirPlayer = aoAbrirPlayer,
            aoAbrirAnime = aoAbrirAnime,
            aoAlterou = { recarregarSilencioso++ },
        )
    }
    if (confirmarLimparHistorico) {
        ConfirmarLimparHistorico(
            aoCancelar = {
                confirmarLimparHistorico = false
                sinalFoco++
            },
            aoConfirmar = {
                confirmarLimparHistorico = false
                sinalFoco++
                escopo.launch {
                    try {
                        repositorio.limparHistorico()
                        tentativa++
                    } catch (e: Exception) {
                        if (e.cancelamentoDeVerdade()) throw e
                        avisoToast = avisoDeErro(e)
                        avisoSeq++
                    }
                }
            },
        )
    }
}

/** F4: confirmação de limpar o histórico, com o foco padrão no Cancelar. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ConfirmarLimparHistorico(aoCancelar: () -> Unit, aoConfirmar: () -> Unit) {
    val focoLimpar = remember { FocusRequester() }
    val focoCancelar = remember { FocusRequester() }
    val reduzir = LocalReduzirMovimento.current
    val escopo = rememberCoroutineScope()
    val progresso = remember { androidx.compose.animation.core.Animatable(if (reduzir) 1f else 0f) }
    var fechando by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!reduzir) progresso.animateTo(1f, androidx.compose.animation.core.tween(220, easing = CurvaMovimento))
        tentarFocarRepetindo(tentativas = 6) { focoCancelar.tentarFocar() }
    }
    fun sairAnimado(acao: () -> Unit) {
        if (fechando) return
        fechando = true
        escopo.launch {
            if (!reduzir) progresso.animateTo(0f, androidx.compose.animation.core.tween(160, easing = CurvaMovimento))
            acao()
        }
    }
    BackHandler(enabled = !fechando) { sairAnimado(aoCancelar) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0C10).copy(alpha = 0.86f * progresso.value))
            .testTag("historico:confirmar"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(620.dp)
                .graphicsLayer {
                    val p = progresso.value
                    alpha = p
                    val s = 0.98f + 0.02f * p
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(Formas.painel))
                .background(Color(0xFF16171C))
                .border(1.dp, Cores.bordaVidro, RoundedCornerShape(Formas.painel))
                .padding(horizontal = 28.dp, vertical = 22.dp)
                .focusProperties { exit = { FocusRequester.Cancel } }
                .focusGroup(),
        ) {
            Texto("Limpar todo o histórico?", Textos.tituloFileira, Cores.texto)
            Spacer(Modifier.height(8.dp))
            Texto(
                "Isso apaga o histórico de episódios assistidos da sua conta na Crunchyroll. Não dá para desfazer.",
                Textos.apoio,
                Cores.texto72,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BotaoPainel(
                    rotulo = "Limpar histórico",
                    tag = "historico:limpar",
                    foco = focoLimpar,
                    direita = focoCancelar,
                    larguraTotal = false,
                    aoClicar = { sairAnimado(aoConfirmar) },
                )
                BotaoPainel(
                    rotulo = "Cancelar",
                    tag = "historico:cancelar",
                    foco = focoCancelar,
                    esquerda = focoLimpar,
                    larguraTotal = false,
                    aoClicar = { sairAnimado(aoCancelar) },
                )
            }
        }
    }
}
