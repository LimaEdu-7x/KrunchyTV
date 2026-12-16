package dev.krunchytv.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.avisoDeErro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * F4: painel de Minhas listas (Crunchylists).
 * [animeId] != null: página do anime, cada lista mostra se o anime já está e OK adiciona/remove.
 * [animeId] == null: Minha área, gerencia as listas (criar, renomear, apagar com confirmação e remover itens).
 */
@Composable
fun PainelMinhasListas(
    repositorio: Repositorio,
    animeId: String?,
    aoFechar: () -> Unit,
    aoAbrirAnime: ((String) -> Unit)? = null,
) {
    var listas by remember { mutableStateOf<List<Fileira>>(emptyList()) }
    var carregando by remember { mutableStateOf(true) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var listaAberta by remember { mutableStateOf<Fileira?>(null) }
    var modoTexto by remember { mutableStateOf<ModoTextoLista?>(null) }
    var apagarConfirmado by remember { mutableStateOf<Fileira?>(null) }
    var recarregar by remember { mutableIntStateOf(0) }
    val escopo = rememberCoroutineScope()
    // Regra 4 do mapa de foco: cada sub-painel devolve o foco a quem o abriu.
    val registroFoco = remember { RegistroFoco() }
    var pedidoFoco by remember { mutableStateOf<String?>(null) }
    var focoAoVoltar by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pedidoFoco) {
        val alvo = pedidoFoco ?: return@LaunchedEffect
        val focou = tentarFocarRepetindo(tentativas = 10) { registroFoco.focar(alvo) }
        if (!focou) {
            tentarFocarRepetindo(tentativas = 10) { registroFoco.focar("listas:criar") }
        }
        // A marca só é gasta depois das tentativas: zerá-la antes cancelaria este efeito na recomposição.
        if (pedidoFoco == alvo) pedidoFoco = null
    }

    LaunchedEffect(recarregar) {
        carregando = true
        try {
            listas = repositorio.crunchylistas()
            aviso = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            aviso = avisoDeErro(e)
        }
        carregando = false
    }

    fun executar(bloco: suspend () -> Unit) {
        escopo.launch {
            try {
                bloco()
                recarregar++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                aviso = avisoDeErro(e)
            }
        }
    }

    BackHandler {
        when {
            modoTexto != null -> {
                modoTexto = null
                pedidoFoco = focoAoVoltar
            }
            apagarConfirmado != null -> {
                apagarConfirmado = null
                pedidoFoco = focoAoVoltar
            }
            listaAberta != null -> {
                listaAberta = null
                pedidoFoco = focoAoVoltar
            }
            else -> aoFechar()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0C10).copy(alpha = 0.98f))
            .testTag("listas:painel"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(760.dp)
                .height(440.dp)
                .clip(RoundedCornerShape(Formas.painel))
                .background(Color(0xFF16171C))
                .border(1.dp, Cores.bordaVidro, RoundedCornerShape(Formas.painel))
                .padding(horizontal = 28.dp, vertical = 22.dp),
        ) {
            Texto(
                texto = when {
                    modoTexto != null -> modoTexto!!.titulo
                    apagarConfirmado != null -> "Apagar lista"
                    listaAberta != null -> listaAberta!!.titulo
                    animeId != null -> "Adicionar a uma lista"
                    else -> "Minhas listas"
                },
                estilo = Textos.tituloFileira,
                cor = Cores.texto,
                modifier = Modifier.testTag("listas:titulo"),
            )
            Spacer(Modifier.height(12.dp))

            val avisoAtual = aviso
            if (avisoAtual != null) {
                Texto(
                    avisoAtual,
                    Textos.apoio.copy(fontWeight = FontWeight.SemiBold),
                    Color(0xFFFFB4A9),
                    modifier = Modifier.testTag("listas:aviso"),
                )
                Spacer(Modifier.height(8.dp))
            }

            when {
                carregando -> Texto("Carregando...", Textos.apoio, Cores.texto72)
                modoTexto != null -> EditorTextoLista(
                    modo = modoTexto!!,
                    aoConfirmar = { titulo ->
                        val modo = modoTexto
                        modoTexto = null
                        pedidoFoco = focoAoVoltar
                        if (modo != null && titulo.isNotBlank()) {
                            executar {
                                if (modo.listaId == null) {
                                    repositorio.criarLista(titulo.trim())
                                } else {
                                    repositorio.renomearLista(modo.listaId, titulo.trim())
                                    if (listaAberta?.id == modo.listaId) listaAberta = null
                                }
                            }
                        }
                    },
                    aoCancelar = {
                        modoTexto = null
                        pedidoFoco = focoAoVoltar
                    },
                )
                apagarConfirmado != null -> ConfirmacaoPainel(
                    mensagem = "Apagar \"${apagarConfirmado!!.titulo}\"? Os animes não são removidos de outras listas.",
                    tagBase = "listas:apagar",
                    aoConfirmar = {
                        val alvo = apagarConfirmado
                        apagarConfirmado = null
                        if (alvo != null) {
                            listaAberta = null
                            pedidoFoco = "listas:criar"
                            executar { repositorio.apagarLista(alvo.id) }
                        }
                    },
                    aoCancelar = {
                        apagarConfirmado = null
                        pedidoFoco = focoAoVoltar
                    },
                )
                listaAberta != null -> VistaLista(
                    lista = listas.firstOrNull { it.id == listaAberta!!.id } ?: listaAberta!!,
                    registro = registroFoco,
                    aoAbrirAnime = aoAbrirAnime,
                    aoRenomear = {
                        focoAoVoltar = "listas:renomear"
                        modoTexto = ModoTextoLista(it.id, "Renomear lista", it.titulo)
                    },
                    aoApagar = {
                        focoAoVoltar = "listas:apagarLista"
                        apagarConfirmado = it
                    },
                    aoVoltar = {
                        listaAberta = null
                        pedidoFoco = focoAoVoltar
                    },
                    aoRemover = { lista, anime -> executar { repositorio.removerDaLista(lista.id, anime.id) } },
                )
                else -> ListaDeListas(
                    listas = listas,
                    registro = registroFoco,
                    animeId = animeId,
                    focoAutomatico = pedidoFoco == null,
                    aoEscolherLista = {
                        if (animeId == null) {
                            focoAoVoltar = "listas:abrir:${it.id}"
                            listaAberta = it
                        }
                    },
                    aoAlternarAnime = { lista, contem ->
                        val id = animeId
                        if (id != null) {
                            executar {
                                if (contem) repositorio.removerDaLista(lista.id, id)
                                else repositorio.adicionarNaLista(lista.id, id)
                            }
                        }
                    },
                    aoCriar = { modoTexto = ModoTextoLista(null, "Nova lista", "") },
                    aoFechar = aoFechar,
                )
            }
        }
    }
}

data class ModoTextoLista(val listaId: String?, val titulo: String, val inicial: String)

@Composable
private fun ColumnScope.ListaDeListas(
    listas: List<Fileira>,
    registro: RegistroFoco,
    animeId: String?,
    focoAutomatico: Boolean = true,
    aoEscolherLista: (Fileira) -> Unit,
    aoAlternarAnime: (Fileira, Boolean) -> Unit,
    aoCriar: () -> Unit,
    aoFechar: () -> Unit,
) {
    val focoCriar = remember { FocusRequester() }
    val focosListas = remember(listas.size) { listas.map { FocusRequester() } }
    val focoFechar = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // Ao voltar de uma sub-tela, o foco é do pedido pendente (efeito de cima), não do 1º botão.
        if (focoAutomatico) tentarFocarRepetindo(tentativas = 6) { focoCriar.tentarFocar() }
    }
    DisposableEffect(listas, focosListas) {
        registro.registrar("listas:criar", focoCriar)
        registro.registrar("listas:fechar", focoFechar)
        listas.forEachIndexed { indice, lista ->
            val id = if (animeId != null) "listas:alternar:${lista.id}" else "listas:abrir:${lista.id}"
            registro.registrar(id, focosListas[indice])
        }
        onDispose {
            registro.remover("listas:criar", focoCriar)
            registro.remover("listas:fechar", focoFechar)
            listas.forEachIndexed { indice, lista ->
                val id = if (animeId != null) "listas:alternar:${lista.id}" else "listas:abrir:${lista.id}"
                registro.remover(id, focosListas[indice])
            }
        }
    }

    BotaoPainel(
        rotulo = "Nova lista",
        tag = "listas:criar",
        foco = focoCriar,
        baixo = focosListas.firstOrNull() ?: focoFechar,
        aoClicar = aoCriar,
    )
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listas.forEachIndexed { indice, lista ->
            val contem = animeId != null && lista.animes.any { it.id == animeId }
            val rotulo = buildString {
                append(lista.titulo)
                append(" (${lista.animes.size})")
                if (animeId != null && contem) append("  ✓")
            }
            BotaoPainel(
                rotulo = rotulo,
                tag = if (animeId != null) "listas:alternar:${lista.id}" else "listas:abrir:${lista.id}",
                foco = focosListas[indice],
                cima = if (indice == 0) focoCriar else focosListas[indice - 1],
                baixo = focosListas.getOrNull(indice + 1) ?: focoFechar,
                aoClicar = { if (animeId != null) aoAlternarAnime(lista, contem) else aoEscolherLista(lista) },
            )
        }
        if (listas.isEmpty()) {
            Texto("Nenhuma lista ainda. Crie uma com o botão acima.", Textos.apoio, Cores.texto72)
        }
    }
    Spacer(Modifier.height(8.dp))
    BotaoPainel(
        rotulo = "Fechar",
        tag = "listas:fechar",
        foco = focoFechar,
        cima = focosListas.lastOrNull() ?: focoCriar,
        aoClicar = aoFechar,
    )
}

@Composable
private fun ColumnScope.VistaLista(
    lista: Fileira,
    registro: RegistroFoco,
    aoAbrirAnime: ((String) -> Unit)?,
    aoRenomear: (Fileira) -> Unit,
    aoApagar: (Fileira) -> Unit,
    aoVoltar: () -> Unit,
    aoRemover: (Fileira, Anime) -> Unit,
) {
    val focoRenomear = remember { FocusRequester() }
    val focoApagar = remember { FocusRequester() }
    val focoVoltar = remember { FocusRequester() }
    val focosAbrir = remember(lista.animes.size) { lista.animes.map { FocusRequester() } }
    val focosRemover = remember(lista.animes.size) { lista.animes.map { FocusRequester() } }
    LaunchedEffect(lista.id) {
        (focosAbrir.firstOrNull() ?: focoRenomear).tentarFocar()
    }
    // Regra 3: removido o item focado, o foco vai para o vizinho na mesma lista.
    var removendoIndice by remember { mutableIntStateOf(-1) }
    var tamanhoAoRemover by remember { mutableIntStateOf(-1) }
    LaunchedEffect(lista.animes.size) {
        if (removendoIndice < 0 || lista.animes.size >= tamanhoAoRemover) return@LaunchedEffect
        val alvo = if (lista.animes.isEmpty()) {
            focoRenomear
        } else {
            focosRemover[removendoIndice.coerceIn(0, lista.animes.lastIndex)]
        }
        removendoIndice = -1
        tamanhoAoRemover = -1
        tentarFocarRepetindo(tentativas = 10) { alvo.tentarFocar() }
    }
    DisposableEffect(lista.id, lista.animes.size) {
        registro.registrar("listas:renomear", focoRenomear)
        registro.registrar("listas:apagarLista", focoApagar)
        registro.registrar("listas:voltar", focoVoltar)
        lista.animes.forEachIndexed { indice, anime ->
            registro.registrar("listas:item:${anime.id}", focosAbrir[indice])
            registro.registrar("listas:remover:${anime.id}", focosRemover[indice])
        }
        onDispose {
            registro.remover("listas:renomear", focoRenomear)
            registro.remover("listas:apagarLista", focoApagar)
            registro.remover("listas:voltar", focoVoltar)
            lista.animes.forEachIndexed { indice, anime ->
                registro.remover("listas:item:${anime.id}", focosAbrir[indice])
                registro.remover("listas:remover:${anime.id}", focosRemover[indice])
            }
        }
    }

    if (lista.animes.isEmpty()) {
        Texto(
            "Esta lista está vazia.",
            Textos.apoio,
            Cores.texto72,
            modifier = Modifier.weight(1f),
        )
    } else {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            lista.animes.forEachIndexed { indice, anime ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotaoPainel(
                        rotulo = anime.titulo,
                        tag = "listas:item:${anime.id}",
                        foco = focosAbrir[indice],
                        direita = focosRemover[indice],
                        cima = if (indice == 0) null else focosAbrir[indice - 1],
                        baixo = focosAbrir.getOrNull(indice + 1) ?: focoRenomear,
                        larguraTotal = false,
                        modificador = Modifier.weight(1f),
                        aoClicar = { aoAbrirAnime?.invoke(anime.id) },
                    )
                    BotaoPainel(
                        rotulo = "Remover",
                        tag = "listas:remover:${anime.id}",
                        foco = focosRemover[indice],
                        esquerda = focosAbrir[indice],
                        cima = if (indice == 0) null else focosRemover[indice - 1],
                        baixo = focosRemover.getOrNull(indice + 1) ?: focoApagar,
                        larguraTotal = false,
                        aoClicar = {
                            removendoIndice = indice
                            tamanhoAoRemover = lista.animes.size
                            aoRemover(lista, anime)
                        },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    BotaoPainel(
        rotulo = "Renomear lista",
        tag = "listas:renomear",
        foco = focoRenomear,
        baixo = focoApagar,
        aoClicar = { aoRenomear(lista) },
    )
    Spacer(Modifier.height(6.dp))
    BotaoPainel(
        rotulo = "Apagar lista",
        tag = "listas:apagarLista",
        foco = focoApagar,
        cima = focoRenomear,
        baixo = focoVoltar,
        aoClicar = { aoApagar(lista) },
    )
    Spacer(Modifier.height(6.dp))
    BotaoPainel(
        rotulo = "Voltar",
        tag = "listas:voltar",
        foco = focoVoltar,
        cima = focoApagar,
        aoClicar = aoVoltar,
    )
}

@Composable
private fun ColumnScope.ConfirmacaoPainel(
    mensagem: String,
    tagBase: String,
    aoConfirmar: () -> Unit,
    aoCancelar: () -> Unit,
) {
    val focoSim = remember { FocusRequester() }
    val focoNao = remember { FocusRequester() }
    // Foco padrão no Cancelar.
    LaunchedEffect(Unit) { tentarFocarRepetindo(tentativas = 6) { focoNao.tentarFocar() } }

    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
        Texto(mensagem, Textos.corpo, Cores.texto)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BotaoPainel(
                rotulo = "Apagar",
                tag = "$tagBase:sim",
                foco = focoSim,
                direita = focoNao,
                larguraTotal = false,
                aoClicar = aoConfirmar,
            )
            BotaoPainel(
                rotulo = "Cancelar",
                tag = "$tagBase:nao",
                foco = focoNao,
                esquerda = focoSim,
                larguraTotal = false,
                aoClicar = aoCancelar,
            )
        }
    }
}

@Composable
private fun ColumnScope.EditorTextoLista(
    modo: ModoTextoLista,
    aoConfirmar: (String) -> Unit,
    aoCancelar: () -> Unit,
) {
    var titulo by remember(modo) { mutableStateOf(modo.inicial) }
    val focoSalvar = remember(modo) { FocusRequester() }
    val focoCancelar = remember(modo) { FocusRequester() }
    val focoCampo = remember(modo) { FocusRequester() }
    val teclado = LocalSoftwareKeyboardController.current
    LaunchedEffect(modo) {
        focoCampo.tentarFocar()
        // Nome da lista digitado no teclado padrão da TV (IME do sistema).
        teclado?.show()
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .focusRequester(focoCampo)
            .focusProperties { down = focoSalvar }
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (titulo.isEmpty()) {
            Texto("Nome da lista", Textos.corpo, Cores.texto60)
        }
        BasicTextField(
            value = titulo,
            onValueChange = { titulo = it },
            singleLine = true,
            textStyle = Textos.corpo.copy(fontSize = 16.sp, color = Cores.texto),
            cursorBrush = SolidColor(Cores.focoFundo),
            modifier = Modifier.fillMaxWidth().testTag("listas:texto"),
        )
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BotaoPainel(
            rotulo = "Salvar",
            tag = "listas:salvar",
            foco = focoSalvar,
            esquerda = focoCancelar,
            larguraTotal = false,
            aoClicar = { aoConfirmar(titulo) },
        )
        BotaoPainel(
            rotulo = "Cancelar",
            tag = "listas:cancelar",
            foco = focoCancelar,
            direita = focoSalvar,
            larguraTotal = false,
            aoClicar = aoCancelar,
        )
    }
}

/** Linha de botão focável dos painéis, com foco explícito via focusProperties. */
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
