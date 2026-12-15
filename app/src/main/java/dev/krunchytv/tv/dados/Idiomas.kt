package dev.krunchytv.tv.dados

/**
 * Nome do idioma como o app oficial mostra, a partir do locale da API
 * (ex.: "pt-BR" vira "Português (Brasil)").
 */
internal fun nomeIdioma(locale: String): String = when {
    locale.equals("pt-BR", ignoreCase = true) -> "Português (Brasil)"
    locale.equals("pt-PT", ignoreCase = true) -> "Português (Portugal)"
    locale.equals("es-419", ignoreCase = true) -> "Espanhol (América Latina)"
    locale.equals("es-ES", ignoreCase = true) -> "Espanhol (Espanha)"
    locale.equals("en-US", ignoreCase = true) -> "Inglês (EUA)"
    locale.equals("en-GB", ignoreCase = true) -> "Inglês (Reino Unido)"
    locale.equals("fr-FR", ignoreCase = true) -> "Francês (França)"
    locale.equals("de-DE", ignoreCase = true) -> "Alemão (Alemanha)"
    locale.equals("zh-CN", ignoreCase = true) -> "Chinês (Simplificado)"
    locale.equals("zh-TW", ignoreCase = true) -> "Chinês (Tradicional)"
    locale.equals("zh-HK", ignoreCase = true) -> "Chinês (Hong Kong)"
    locale.equals("en-IN", ignoreCase = true) -> "Inglês (Índia)"
    locale.startsWith("ca", ignoreCase = true) -> "Catalão"
    locale.startsWith("id", ignoreCase = true) -> "Indonésio"
    locale.startsWith("ms", ignoreCase = true) -> "Malaio"
    locale.startsWith("pl", ignoreCase = true) -> "Polonês"
    locale.startsWith("ta", ignoreCase = true) -> "Tâmil"
    locale.startsWith("te", ignoreCase = true) -> "Télugo"
    locale.startsWith("th", ignoreCase = true) -> "Tailandês"
    locale.startsWith("tr", ignoreCase = true) -> "Turco"
    locale.startsWith("vi", ignoreCase = true) -> "Vietnamita"
    locale.startsWith("pt", ignoreCase = true) -> "Português"
    locale.startsWith("ja", ignoreCase = true) -> "Japonês"
    locale.startsWith("en", ignoreCase = true) -> "Inglês"
    locale.startsWith("es", ignoreCase = true) -> "Espanhol"
    locale.startsWith("fr", ignoreCase = true) -> "Francês"
    locale.startsWith("de", ignoreCase = true) -> "Alemão"
    locale.startsWith("it", ignoreCase = true) -> "Italiano"
    locale.startsWith("ru", ignoreCase = true) -> "Russo"
    locale.startsWith("ar", ignoreCase = true) -> "Árabe"
    locale.startsWith("hi", ignoreCase = true) -> "Híndi"
    locale.startsWith("ko", ignoreCase = true) -> "Coreano"
    locale.startsWith("zh", ignoreCase = true) -> "Chinês"
    else -> locale
}
