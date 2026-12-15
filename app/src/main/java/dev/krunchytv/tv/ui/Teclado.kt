package dev.krunchytv.tv.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.krunchytv.tv.R

private const val COLUNAS = 6

/** Cabe a maior grade (abc do login, 6 fileiras) mais as margens do painel: trocar de aba não move nada. */
internal val ALTURA_PAINEL_TECLADO = 328.dp

internal val TECLAS_ABC = listOf(
    listOf("a", "b", "c", "d", "e", "f"),
    listOf("g", "h", "i", "j", "k", "l"),
    listOf("m", "n", "o", "p", "q", "r"),
    listOf("s", "t", "u", "v", "w", "x"),
    listOf("y", "z"),
)

internal val TECLAS_123 = listOf(
    listOf("1", "2", "3", "4", "5", "6"),
    listOf("7", "8", "9", "0", "`", "'"),
    listOf("\"", ";", ":", "~", "=", "*"),
    listOf("+", "-", "_", ",", ".", "?"),
    listOf("!", "@", "#", "$", "%", "^"),
    listOf("&", "|", "/", "\\", "(", ")"),
    listOf("[", "]", "{", "}", "<", ">"),
)

/** Aba (abc/123) e shift do teclado; [extra] é uma fileira própria da tela (atalhos de e-mail). */
internal class EstadoTeclado(numerico: Boolean = false, maiusculas: Boolean = false) {
    var numerico by mutableStateOf(numerico)
    var maiusculas by mutableStateOf(maiusculas)

    fun linhas(extra: List<String> = emptyList()): List<List<String>> {
        val base = when {
            numerico -> TECLAS_123
            maiusculas -> TECLAS_ABC.map { linha -> linha.map { it.uppercase() } }
            else -> TECLAS_ABC
        }
        // Na aba 123 os atalhos já estão na grade (só o ".com" não: ele vai para a linha de ações).
        return if (extra.isEmpty() || numerico) base else base + listOf(extra)
    }
}

/** Tecla a mais na linha de baixo (ex.: "Próx." no login). */
internal class AcaoTeclado(val id: String, val rotulo: String, val aoClicar: () -> Unit)

/**
 * Teclado fixo no estilo da Apple TV: abas em pílula, grade de 6 colunas e linha de ações.
 * Todas as teclas entram no [registro] como prefixo + tecla; [aoFocar] recebe a linha (nula nas
 * abas; a linha de ações é a seguinte à última da grade).
 */
@Composable
internal fun TecladoTv(
    estado: EstadoTeclado,
    registro: RegistroFoco,
    prefixoTecla: String,
    prefixoAba: String,
    aoDigitar: (String) -> Unit,
    aoEspaco: () -> Unit,
    aoApagar: () -> Unit,
    aoLimpar: () -> Unit,
    modifier: Modifier = Modifier,
    linhaExtra: List<String> = emptyList(),
    acaoExtra: AcaoTeclado? = null,
    aoFocar: (String, Int?) -> Unit = { _, _ -> },
    aoSairCima: () -> Unit = {},
    aoSairBaixo: () -> Unit = {},
    aoSairEsquerda: () -> Unit = {},
    aoSairDireita: (Int) -> Unit = {},
) {
    val linhas = estado.linhas(linhaExtra)
    // Sete fileiras na 123: teclas e folga menores para as sugestões da Busca caberem na tela.
    val altura = if (estado.numerico) 27 else 30
    val folga = if (estado.numerico) 3 else 7
    // Espaço no canto esquerdo, como na Apple TV; a última vaga é o shift (abc) ou o ".com" (123 do login).
    val acoes = buildList {
        add("espaco")
        add("apagar")
        add("limpar")
        if (!estado.numerico) add("shift") else if (".com" in linhaExtra) add(".com")
        acaoExtra?.let { add(it.id) }
    }

    fun focar(id: String) {
        registro.focar(prefixoTecla + id)
    }

    // Do topo da grade para as abas, da grade para as ações: mantém o lado em que o foco está.
    fun abaDaColuna(coluna: Int) {
        registro.focar(prefixoAba + if (coluna < COLUNAS / 2) "abc" else "123")
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(29.dp)
                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                .padding(2.dp),
        ) {
            listOf("abc" to false, "123" to true).forEach { (nome, numerica) ->
                Aba(
                    rotulo = nome,
                    ativa = estado.numerico == numerica,
                    tag = prefixoAba + nome,
                    registro = registro,
                    aoFocar = { aoFocar(prefixoAba + nome, null) },
                    aoSubir = aoSairCima,
                    aoDescer = { focar(linhas[0][if (numerica) 3 else 0]) },
                    aoEsquerda = { if (numerica) registro.focar(prefixoAba + "abc") else aoSairEsquerda() },
                    aoDireita = { if (numerica) aoSairDireita(0) else registro.focar(prefixoAba + "123") },
                    aoClicar = { estado.numerico = numerica },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(folga.dp)) {
            linhas.forEachIndexed { l, teclas ->
                Row(Modifier.fillMaxWidth()) {
                    teclas.forEachIndexed { c, letra ->
                        // A última tecla larga (".com") ocupa o resto da fileira.
                        val peso = if (letra.length > 1) (COLUNAS - c).toFloat() else 1f
                        Box(Modifier.weight(peso), contentAlignment = Alignment.Center) {
                            key(letra) {
                                Tecla(
                                    tag = prefixoTecla + letra,
                                    registro = registro,
                                    largura = if (letra.length > 1) 46 else 30,
                                    altura = altura,
                                    aoFocar = { aoFocar(prefixoTecla + letra, l) },
                                    aoSubir = {
                                        // Sobe e desce pulando as fileiras que não têm essa coluna (a do "y z").
                                        val acima = linhas.take(l).lastOrNull { c <= it.lastIndex }
                                        if (acima == null) abaDaColuna(c) else focar(acima[c])
                                    },
                                    aoDescer = {
                                        val abaixo = linhas.drop(l + 1)
                                        val alvo = abaixo.firstOrNull { c <= it.lastIndex }
                                        val largo = abaixo.lastOrNull()?.last()?.takeIf { it.length > 1 }
                                        val coluna = if (letra.length > 1) COLUNAS - 1 else c
                                        focar(alvo?.get(c) ?: largo ?: acoes[coluna * acoes.size / COLUNAS])
                                    },
                                    aoEsquerda = { if (c == 0) aoSairEsquerda() else focar(teclas[c - 1]) },
                                    aoDireita = { if (c == teclas.lastIndex) aoSairDireita(l) else focar(teclas[c + 1]) },
                                    aoClicar = { aoDigitar(letra) },
                                ) { cor ->
                                    Texto(
                                        texto = letra,
                                        estilo = Textos.corpo.copy(
                                            fontSize = if (letra.length > 1) 13.sp else 17.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        cor = cor,
                                        maxLinhas = 1,
                                    )
                                }
                            }
                        }
                    }
                    val sobra = COLUNAS - teclas.size
                    if (sobra > 0 && teclas.last().length == 1) Spacer(Modifier.weight(sobra.toFloat()))
                }
            }
        }

        Row(Modifier.fillMaxWidth()) {
            acoes.forEachIndexed { i, id ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    key(id) {
                        Tecla(
                            tag = prefixoTecla + id,
                            registro = registro,
                            largura = if (acoes.size > 4) 42 else 50,
                            altura = altura,
                            aoFocar = { aoFocar(prefixoTecla + id, linhas.size) },
                            aoSubir = {
                                // A fileira mais baixa que tem essa coluna (a do "y z" é curta).
                                val coluna = i * COLUNAS / acoes.size
                                val linha = linhas.lastOrNull { coluna <= it.lastIndex } ?: linhas.last()
                                focar(linha[coluna.coerceAtMost(linha.lastIndex)])
                            },
                            aoDescer = aoSairBaixo,
                            aoEsquerda = { if (i == 0) aoSairEsquerda() else focar(acoes[i - 1]) },
                            aoDireita = { if (i == acoes.lastIndex) aoSairDireita(linhas.size) else focar(acoes[i + 1]) },
                            aoClicar = {
                                when (id) {
                                    "shift" -> estado.maiusculas = !estado.maiusculas
                                    ".com" -> aoDigitar(".com")
                                    "espaco" -> aoEspaco()
                                    "apagar" -> aoApagar()
                                    "limpar" -> aoLimpar()
                                    else -> acaoExtra?.aoClicar?.invoke()
                                }
                            },
                        ) { cor ->
                            when (id) {
                                "shift" -> Icone(
                                    if (estado.maiusculas) R.drawable.ic_tecla_shift_cheio else R.drawable.ic_tecla_shift,
                                    if (estado.maiusculas) "Maiúsculas ligadas" else "Maiúsculas desligadas",
                                    cor,
                                )
                                "espaco" -> Icone(R.drawable.ic_tecla_espaco, "Espaço", cor)
                                "apagar" -> Icone(R.drawable.ic_tecla_apagar, "Apagar", cor)
                                else -> Texto(
                                    texto = when (id) {
                                        "limpar" -> "LIMPAR"
                                        ".com" -> ".com"
                                        else -> acaoExtra?.rotulo.orEmpty().uppercase()
                                    },
                                    estilo = Textos.metaDestaque.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                                    cor = cor,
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

@Composable
private fun Icone(@DrawableRes desenho: Int, descricao: String, cor: Color) {
    Image(
        painter = painterResource(desenho),
        contentDescription = descricao,
        colorFilter = ColorFilter.tint(cor),
        modifier = Modifier.size(19.dp),
    )
}

private fun Modifier.dPad(
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
) = onPreviewKeyEvent { evento ->
    if (evento.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    when (evento.key) {
        Key.DirectionUp -> aoSubir()
        Key.DirectionDown -> aoDescer()
        Key.DirectionLeft -> aoEsquerda()
        Key.DirectionRight -> aoDireita()
        else -> return@onPreviewKeyEvent false
    }
    true
}

/** Realce do foco como na Apple TV: a peça cresce e ganha sombra. */
private fun Modifier.realce(focado: Boolean, forma: Shape, escala: Float) = graphicsLayer {
    scaleX = if (focado) escala else 1f
    scaleY = if (focado) escala else 1f
    shadowElevation = if (focado) 10.dp.toPx() else 0f
    shape = forma
}

/** Caractere solto, sem fundo; focada vira um quadrado branco com o desenho escuro. */
@Composable
private fun Tecla(
    tag: String,
    registro: RegistroFoco,
    largura: Int,
    altura: Int,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoClicar: () -> Unit,
    conteudo: @Composable (Color) -> Unit,
) {
    var focado by remember { mutableStateOf(false) }
    val foco = remember(tag) { FocusRequester() }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    Box(
        Modifier
            .width(largura.dp)
            .height(altura.dp)
            .testTag(tag)
            .focusRequester(foco)
            .dPad(aoSubir, aoDescer, aoEsquerda, aoDireita)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .realce(focado, RoundedCornerShape(7.dp), 1.18f)
            .clip(RoundedCornerShape(7.dp))
            .background(if (focado) Cores.focoFundo else Color.Transparent)
            .focusable()
            .aoConfirmar(aoClicar),
        contentAlignment = Alignment.Center,
    ) {
        conteudo(if (focado) Cores.focoTexto else Color.White.copy(alpha = 0.90f))
    }
}

@Composable
private fun Aba(
    rotulo: String,
    ativa: Boolean,
    tag: String,
    registro: RegistroFoco,
    aoFocar: () -> Unit,
    aoSubir: () -> Unit,
    aoDescer: () -> Unit,
    aoEsquerda: () -> Unit,
    aoDireita: () -> Unit,
    aoClicar: () -> Unit,
    modifier: Modifier,
) {
    var focado by remember { mutableStateOf(false) }
    val foco = remember { FocusRequester() }
    DisposableEffect(tag) {
        registro.registrar(tag, foco)
        onDispose { registro.remover(tag, foco) }
    }
    val fundo by animateColorAsState(
        targetValue = when {
            focado -> Cores.focoFundo
            ativa -> Color.White.copy(alpha = 0.40f)
            else -> Color.Transparent
        },
        animationSpec = tween(160, easing = CurvaMovimento),
        label = "fundoAbaTeclado",
    )
    Box(
        modifier
            .height(25.dp)
            .testTag(tag)
            .semantics { if (ativa) contentDescription = "$rotulo, selecionado" }
            .focusRequester(foco)
            .dPad(aoSubir, aoDescer, aoEsquerda, aoDireita)
            .onFocusChanged {
                focado = it.isFocused
                if (it.isFocused) aoFocar()
            }
            .realce(focado, CircleShape, 1.06f)
            .clip(CircleShape)
            .background(fundo)
            .focusable()
            .aoConfirmar(aoClicar),
        contentAlignment = Alignment.Center,
    ) {
        Texto(
            texto = rotulo,
            estilo = Textos.botao.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            cor = if (focado) Cores.focoTexto else Cores.texto,
        )
    }
}
