package dev.krunchytv.tv.dados

/**
 * Data da API em milissegundos: epoch numérico ou texto ISO-8601
 * (com fuso, data e hora local tratadas como UTC, ou só a data).
 * null quando não dá para ler. Nunca lança.
 */
internal fun dataParaMs(valor: Any?): Long? = when (valor) {
    is Number -> valor.toLong()
    is String -> {
        val limpo = valor.trim()
        limpo.toLongOrNull()?.let { numero ->
            // Epoch em segundos (~1e9) ou em milissegundos (~1e12): abaixo de 1e11 é segundos.
            if (kotlin.math.abs(numero) < 100_000_000_000L) numero * 1000 else numero
        } ?: runCatching {
            java.time.OffsetDateTime.parse(limpo).toInstant().toEpochMilli()
        }.recoverCatching {
            java.time.LocalDateTime.parse(limpo).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        }.recoverCatching {
            java.time.LocalDate.parse(limpo).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        }.getOrNull()
    }
    else -> null
}
