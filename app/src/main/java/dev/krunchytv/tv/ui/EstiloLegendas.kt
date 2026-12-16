package dev.krunchytv.tv.ui

import android.content.Context
import android.view.accessibility.CaptioningManager
import android.util.TypedValue
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView

/**
 * Ajustes 6: estilo das legendas sem libass, aplicado no SubtitleView do Media3.
 * Duas opções: seguir a TV (CaptioningManager) ou personalizado (app).
 */
internal fun estiloCaptionCompat(config: EstiloLegendaConfig, contexto: Context): CaptionStyleCompat =
    when (config.estilo) {
        EstiloLegenda.Tv -> {
            val gerenciador = contexto.getSystemService(Context.CAPTIONING_SERVICE) as? CaptioningManager
            gerenciador?.userStyle?.let { CaptionStyleCompat.createFromCaptionStyle(it) }
                ?: CaptionStyleCompat.DEFAULT
        }
        EstiloLegenda.Personalizado -> CaptionStyleCompat(
            config.corTexto.cor.toInt(),
            ((config.fundo.alfa * 255).toInt().coerceIn(0, 255) shl 24) or (config.fundo.cor.toInt() and 0x00FFFFFF),
            android.graphics.Color.TRANSPARENT,
            when (config.contorno) {
                ContornoLegenda.Nenhum -> CaptionStyleCompat.EDGE_TYPE_NONE
                ContornoLegenda.Contorno -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                ContornoLegenda.Sombra -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            },
            android.graphics.Color.BLACK,
            null,
        )
    }

/** Escala da fonte pedida pela TV (1.0 = padrão); no personalizado vale o tamanho escolhido. */
internal fun escalaFonteLegenda(config: EstiloLegendaConfig, contexto: Context): Float =
    if (config.estilo == EstiloLegenda.Tv) {
        val gerenciador = contexto.getSystemService(Context.CAPTIONING_SERVICE) as? CaptioningManager
        (gerenciador?.fontScale ?: 1f).coerceIn(0.5f, 2f)
    } else {
        1f
    }

/** Aplica o estilo escolhido no SubtitleView do PlayerView. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun SubtitleView.aplicarEstiloLegenda(config: EstiloLegendaConfig, contexto: Context) {
    setStyle(estiloCaptionCompat(config, contexto))
    when (config.estilo) {
        EstiloLegenda.Tv -> {
            // A escala da TV multiplica a fração padrão; a fração sozinha é parte da altura da tela.
            setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * escalaFonteLegenda(config, contexto))
            // Cores e tamanhos que o ASS traz venceriam o estilo do sistema.
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setBottomPaddingFraction(SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION)
        }
        EstiloLegenda.Personalizado -> {
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, config.tamanho.tamanhoSp)
            // O estilo do app prevalece sobre o que o ASS embutiria (sem libass).
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setBottomPaddingFraction(config.posicao.fracaoBase)
        }
    }
}

/**
 * No Personalizado, as falas de rodapé que já vêm posicionadas (ASS/VTT) passam para a posição
 * escolhida. Placas no alto ou no meio da tela ficam onde estão.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun reposicionarCues(
    cues: List<Cue>,
    config: EstiloLegendaConfig,
    alturaTelaDp: Float = 540f,
    /** Linhas que o texto ocupa na tela (a tela mede com a largura real); padrão: só as quebras explícitas. */
    linhasDe: (CharSequence) -> Int = { t -> t.count { it == '\n' } + 1 },
): List<Cue> {
    if (config.estilo != EstiloLegenda.Personalizado) return cues
    val rodape = cues.indices.filter { cues[it].lineType != Cue.TYPE_UNSET && cues[it].noRodape() }
    // Falas simultâneas no rodapé empilham na ordem em que estavam (a de cima primeiro), a de baixo na posição escolhida.
    fun chave(i: Int) = cues[i].let { if (it.lineType == Cue.LINE_TYPE_NUMBER) 1f + it.line / 100f else it.line }
    val deCimaParaBaixo = rodape.sortedWith(compareBy({ chave(it) }, { it }))
    val novaLinha = HashMap<Int, Float>()
    var subida = 0f
    for (i in deCimaParaBaixo.asReversed()) {
        novaLinha[i] = 1f - config.posicao.fracaoBase - subida
        val linhas = cues[i].text?.let(linhasDe) ?: 1
        subida += linhas * config.tamanho.tamanhoSp * 1.4f / alturaTelaDp
    }
    return cues.mapIndexed { i, cue ->
        val linha = novaLinha[i]
        if (linha == null) cue else cue.buildUpon().setLine(linha, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_END).build()
    }
}

/** Linhas que [texto] ocupa quando quebra na largura [larguraPx], no tamanho fixo [tamanhoSp] da legenda. */
internal fun linhasDoTexto(texto: CharSequence, tamanhoSp: Float, larguraPx: Int, metricas: android.util.DisplayMetrics): Int {
    val paint = android.text.TextPaint().apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, tamanhoSp, metricas)
    }
    return android.text.StaticLayout.Builder.obtain(texto, 0, texto.length, paint, larguraPx.coerceAtLeast(1)).build().lineCount
}

/** Fala que fica no rodapé: sem linha própria (padrão da view), ou linha fixa na parte de baixo da tela. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun Cue.noRodape(): Boolean = when (lineType) {
    Cue.LINE_TYPE_FRACTION -> lineAnchor == Cue.ANCHOR_TYPE_END && line > 0.6f
    Cue.LINE_TYPE_NUMBER -> line < 0f
    else -> true
}

/**
 * Quanto as falas do rodapé precisam subir (px) para a base delas não encostar no bloco de títulos
 * (que começa em [topoBlocoPx]). Só conta as falas de rodapé: topo e meio nunca sobem. 0 = nenhuma encosta.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun subidaDaLegenda(cues: List<Cue>, alturaPx: Float, topoBlocoPx: Float, folgaPx: Float, fracaoBase: Float): Float =
    cues.filter { it.noRodape() }.maxOfOrNull { cue ->
        val base = if (cue.lineType == Cue.LINE_TYPE_FRACTION) cue.line else 1f - fracaoBase
        maxOf(0f, base * alturaPx - (topoBlocoPx - folgaPx))
    } ?: 0f

/** Opções do ajuste TEMPORÁRIO do player (não grava): a TV e os tamanhos com o mesmo estilo dos Ajustes. */
internal fun estilosTemporariosLegenda(base: EstiloLegendaConfig): List<EstiloLegendaConfig> =
    listOf(base.copy(estilo = EstiloLegenda.Tv)) +
        TamanhoLegenda.entries.map { base.copy(estilo = EstiloLegenda.Personalizado, tamanho = it) }

internal fun rotuloEstiloLegenda(config: EstiloLegendaConfig): String = when (config.estilo) {
    EstiloLegenda.Tv -> "Seguir a TV"
    EstiloLegenda.Personalizado -> "Personalizado (${config.tamanho.rotulo.lowercase()})"
}
