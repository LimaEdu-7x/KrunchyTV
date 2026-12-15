package dev.krunchytv.tv.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * Tempo de um botão flutuante do player (Pular 5 s, Próximo 12 s, prazo de 4 s após pular créditos).
 * Só corre com o player limpo (controles ocultos e nenhum menu aberto); congela com qualquer interface
 * aberta e continua de onde parou. Um trecho ou episódio novo cria uma contagem nova.
 */
class ContagemBotao(val totalMs: Long) {
    var decorridoMs by mutableLongStateOf(0L)
        private set

    // derivedStateOf: quem lê [esgotada] na composição só recompõe quando o valor muda, não a cada 32 ms.
    private val esgotadaDerivada = derivedStateOf { decorridoMs >= totalMs }
    val esgotada: Boolean get() = esgotadaDerivada.value

    val progresso: Float get() = (decorridoMs / totalMs.toFloat()).coerceIn(0f, 1f)

    fun avancar(passoMs: Long, playerLimpo: Boolean) {
        if (playerLimpo && !esgotada) decorridoMs = minOf(totalMs, decorridoMs + passoMs)
    }

    /** Esgotado, o botão só reaparece enquanto a interface está aberta e some quando ela fecha. */
    fun visivel(interfaceAberta: Boolean): Boolean = !esgotada || interfaceAberta
}
