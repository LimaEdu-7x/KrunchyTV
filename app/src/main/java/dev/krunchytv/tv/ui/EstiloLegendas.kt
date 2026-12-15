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
internal fun reposicionarCues(cues: List<Cue>, config: EstiloLegendaConfig): List<Cue> {
    if (config.estilo != EstiloLegenda.Personalizado) return cues
    return cues.map { cue ->
        val rodape = when (cue.lineType) {
            Cue.LINE_TYPE_FRACTION -> cue.lineAnchor == Cue.ANCHOR_TYPE_END && cue.line > 0.6f
            Cue.LINE_TYPE_NUMBER -> cue.line < 0f
            else -> false
        }
        if (!rodape) {
            cue
        } else {
            cue.buildUpon()
                .setLine(1f - config.posicao.fracaoBase, Cue.LINE_TYPE_FRACTION)
                .setLineAnchor(Cue.ANCHOR_TYPE_END)
                .build()
        }
    }
}

/** Opções do ajuste TEMPORÁRIO do player (não grava): a TV e os tamanhos com o mesmo estilo dos Ajustes. */
internal fun estilosTemporariosLegenda(base: EstiloLegendaConfig): List<EstiloLegendaConfig> =
    listOf(base.copy(estilo = EstiloLegenda.Tv)) +
        TamanhoLegenda.entries.map { base.copy(estilo = EstiloLegenda.Personalizado, tamanho = it) }

internal fun rotuloEstiloLegenda(config: EstiloLegendaConfig): String = when (config.estilo) {
    EstiloLegenda.Tv -> "Seguir a TV"
    EstiloLegenda.Personalizado -> "Personalizado (${config.tamanho.rotulo.lowercase()})"
}
