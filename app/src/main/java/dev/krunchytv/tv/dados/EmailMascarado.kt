package dev.krunchytv.tv.dados

/**
 * Máscara do e-mail da conta, ex.: `li•••@example.com`. É a única forma em que o e-mail sai
 * de `dados/`: o endereço inteiro não vai para tela, log, disco, erro nem `toString`.
 *
 * Regras: no máximo os 2 primeiros caracteres do nome, e nunca mais que a metade dele
 * (1 letra = nenhuma visível, 2 ou 3 = 1, 4 ou mais = 2). Sempre 3 pontos, para não revelar o
 * tamanho. O domínio fica inteiro. Endereço que não parece e-mail devolve null: nunca o texto cru.
 */
fun mascararEmail(email: String?): String? {
    val limpo = email?.trim().orEmpty()
    if (limpo.any { it.isWhitespace() || it.isISOControl() }) return null
    val arroba = limpo.lastIndexOf('@')
    if (arroba <= 0 || arroba == limpo.length - 1) return null
    val nome = limpo.substring(0, arroba)
    val dominio = limpo.substring(arroba + 1)
    val letras = nome.codePointCount(0, nome.length)
    val visiveis = minOf(2, letras / 2)
    val fim = nome.offsetByCodePoints(0, visiveis)
    return nome.substring(0, fim) + "•••@" + dominio
}
