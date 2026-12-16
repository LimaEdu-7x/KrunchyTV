package dev.krunchytv.tv.dados

import java.text.Normalizer

/** Palavras que, dentro de um parêntese final (ou depois de " - "), indicam dublagem ou idioma. */
private val SINAL_DE_DUBLAGEM = Regex(
    "\\b(dub|dubs|dubbed|dublad[oa]s?|dublagem|dobla\\w*|doubl\\w*|synchro\\w*|vf|vostfr|" +
        "english|ingles|portuguese|portugues|brazilian|brasil|spanish|espanol|espanhol|castellano|latino|latin|latam|" +
        "french|frances|francais|german|alemao|deutsch|italian|italiano|russian|russo|arabic|arabe|hindi|tamil|telugu|" +
        "japanese|japones|mandarin|cantonese)\\b",
)

private val PARENTESE_FINAL = Regex("\\s*[(\\[]([^()\\[\\]]*)[)\\]]\\s*$")
private val TRACO_FINAL = Regex("\\s+[-–—:]\\s+([^-–—:]*)$")

private fun semAcento(texto: String) =
    Normalizer.normalize(texto, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

/**
 * Tira do título da temporada o sufixo de dublagem que a Crunchyroll acrescenta quando a
 * dublagem é uma temporada própria: "Arco (English Dub)" vira "Arco", "Arco - Dublado" vira
 * "Arco". Parênteses de outro tipo, como "(2011)" ou "(Parte 2)", ficam. Sobrou nada: [reserva].
 */
internal fun limparTituloTemporada(titulo: String, reserva: String): String {
    var atual = titulo.trim()
    repeat(2) { // "Arco (English Dub) (Dublado)" também
        val alvo = PARENTESE_FINAL.find(atual) ?: TRACO_FINAL.find(atual)
        if (alvo != null && SINAL_DE_DUBLAGEM.containsMatchIn(semAcento(alvo.groupValues[1]))) {
            atual = atual.removeRange(alvo.range).trim()
        }
    }
    return atual.ifBlank { reserva }
}
