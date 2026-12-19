package dev.krunchytv.tv.dados

import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Média do AniList (0-100) de uma série da Crunchyroll. Só o título em inglês sai do app.
 *
 * O AniList não tem nota por episódio, e cada temporada é uma obra separada: a nota é a
 * da obra que estreou no ano de lançamento da série (a 1ª temporada).
 * Não há id em comum (a Crunchyroll não informa o do MAL), então o casamento é por título
 * igual (inglês, romaji ou sinônimo) e ano (±1), com um único candidato; senão, sem nota.
 */
class NotaAniList(private val consultar: suspend (String) -> String = ::postarNoAniList) {

    /** Resultado por série na sessão, inclusive "sem nota". Falha de rede não entra. */
    private val cache = ConcurrentHashMap<String, Int>()

    /** [serie] devolve título em inglês e ano de lançamento; só é chamado fora do cache. */
    suspend fun nota(animeId: String, serie: suspend () -> Pair<String, Int>): Int? {
        cache[animeId]?.let { return it.takeIf { nota -> nota > 0 } }
        val (titulo, ano) = serie()
        val nota = if (chave(titulo).isEmpty() || ano <= 0) 0 else buscar(titulo, ano)
        cache[animeId] = nota
        return nota.takeIf { it > 0 }
    }

    private suspend fun buscar(titulo: String, ano: Int): Int {
        val corpo = JSONObject()
            .put("query", CONSULTA)
            .put("variables", JSONObject().put("busca", titulo))
            .toString()
        val lista = JSONObject(consultar(corpo))
            .getJSONObject("data").getJSONObject("Page").getJSONArray("media")
        val procurado = chave(titulo)
        val iguais = (0 until lista.length()).map { lista.getJSONObject(it) }.filter { obra ->
            val inicio = obra.optJSONObject("startDate")?.optInt("year", 0) ?: 0
            obra.optString("format") in FORMATOS &&
                inicio in ano - 1..ano + 1 &&
                nomesDe(obra).any { chave(it) == procurado }
        }
        return iguais.singleOrNull()?.optInt("averageScore", 0) ?: 0
    }

    private fun nomesDe(obra: JSONObject): List<String> {
        val titulos = obra.optJSONObject("title")
        val sinonimos = obra.optJSONArray("synonyms")
        return listOfNotNull(titulos?.optString("english"), titulos?.optString("romaji")) +
            (0 until (sinonimos?.length() ?: 0)).map { sinonimos!!.optString(it) }
    }

    private fun chave(texto: String): String = chaveDeTitulo(texto)

    private companion object {
        const val CONSULTA =
            "query (\$busca: String) { Page(perPage: 10) { media(search: \$busca, type: ANIME) " +
                "{ format averageScore startDate { year } title { english romaji } synonyms } } }"
        val FORMATOS = FORMATOS_ANILIST
    }
}

/** Formatos do AniList que existem como série ou filme na Crunchyroll. */
internal val FORMATOS_ANILIST = setOf("TV", "TV_SHORT", "ONA", "MOVIE")

private val SUFIXO_ANILIST = Regex("\\s*\\((TV|\\d{4})\\)\\s*$", RegexOption.IGNORE_CASE)

/** Sem caixa, acento e pontuação, e sem o "(2011)" ou "(TV)" que o AniList acrescenta. */
internal fun chaveDeTitulo(texto: String): String =
    Normalizer.normalize(texto.replace(SUFIXO_ANILIST, ""), Normalizer.Form.NFD)
        .lowercase()
        .filter { it.isLetterOrDigit() }

/**
 * O mesmo casamento de [NotaAniList], no sentido contrário: de uma obra do AniList para a série
 * da Crunchyroll. Só casa com título igual (nomes da obra) e ano (±1), e só se houver um único
 * candidato; senão null. Ano 0 (desconhecido) de qualquer lado não casa.
 */
internal fun casarComCatalogo(nomes: List<String>, ano: Int, formato: String, candidatos: List<Anime>): Anime? {
    if (ano <= 0 || formato !in FORMATOS_ANILIST) return null
    val chaves = nomes.map(::chaveDeTitulo).filter { it.isNotEmpty() }.toSet()
    return candidatos.filter { it.ano in ano - 1..ano + 1 && chaveDeTitulo(it.titulo) in chaves }
        .distinctBy { it.id }.singleOrNull()
}

internal fun nomesDeObraAniList(obra: JSONObject): List<String> {
    val titulos = obra.optJSONObject("title")
    val sinonimos = obra.optJSONArray("synonyms")
    return listOfNotNull(titulos?.optString("english"), titulos?.optString("romaji")) +
        (0 until (sinonimos?.length() ?: 0)).map { sinonimos!!.optString(it) }
}

/** POST público, sem conta nem cookie. User-Agent fixo para não enviar o modelo do aparelho. */
internal suspend fun postarNoAniList(corpo: String): String = withContext(Dispatchers.IO) {
    val conexao = URL("https://graphql.anilist.co").openConnection() as HttpURLConnection
    try {
        conexao.connectTimeout = 5_000
        conexao.readTimeout = 5_000
        conexao.doOutput = true
        conexao.setRequestProperty("Content-Type", "application/json")
        conexao.setRequestProperty("Accept", "application/json")
        conexao.setRequestProperty("User-Agent", "KrunchyTV")
        conexao.outputStream.use { it.write(corpo.toByteArray()) }
        conexao.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conexao.disconnect()
    }
}
