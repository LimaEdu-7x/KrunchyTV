package dev.krunchytv.tv.dados

import android.content.Context
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * Cache persistente por id do anime do nome original (romaji) vindo do AniList.
 *
 * `ler(animeId)` retorna `null` quando nunca foi consultado, `""` quando já foi consultado
 * e não houve correspondência confiável, ou o romaji encontrado.
 */
interface CacheNomeOriginal {
    fun ler(animeId: String): String?
    fun gravar(animeId: String, romaji: String)
}

class CacheNomeOriginalMemoria : CacheNomeOriginal {
    private val mapa = ConcurrentHashMap<String, String>()
    override fun ler(animeId: String): String? = mapa[animeId]
    override fun gravar(animeId: String, romaji: String) {
        mapa[animeId] = romaji
    }
}

class CacheNomeOriginalPrefs(contexto: Context) : CacheNomeOriginal {
    private val prefs = contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    override fun ler(animeId: String): String? =
        if (prefs.contains(animeId)) prefs.getString(animeId, "") ?: "" else null

    override fun gravar(animeId: String, romaji: String) {
        prefs.edit().putString(animeId, romaji).apply()
    }

    private companion object {
        const val ARQUIVO = "krunchytv.nome_original"
    }
}

/**
 * Busca o nome original (romaji) de um anime na API pública do AniList.
 *
 * Envia apenas o título na consulta pública (sem token, cookie ou dado do perfil),
 * só exibe quando há correspondência única e confiável (tipo ANIME, título/sinônimo igual
 * e ano ±1 quando conhecido), e guarda o resultado — inclusive "não achou" — por id do anime.
 * Falha de rede não grava no cache e devolve null.
 */
class NomeOriginalAniList(
    private val cache: CacheNomeOriginal = CacheNomeOriginalMemoria(),
    private val consultar: suspend (String) -> String = ::postarNoAniList,
) {
    private val trava = Mutex()

    suspend fun nomeOriginal(animeId: String, titulo: String, ano: Int = 0): String? {
        if (animeId.isBlank() || chaveDeTitulo(titulo).isEmpty()) return null
        cache.ler(animeId)?.let { salvo ->
            return paraExibicao(salvo, titulo)
        }
        return trava.withLock {
            cache.ler(animeId)?.let { salvo ->
                return@withLock paraExibicao(salvo, titulo)
            }
            val encontrado = runCatchingSemCancelamento { buscar(titulo, ano) }
                .getOrNull() ?: return@withLock null
            cache.gravar(animeId, encontrado)
            paraExibicao(encontrado, titulo)
        }
    }

    private fun paraExibicao(romaji: String, tituloExibido: String): String? {
        val limpo = romaji.trim()
        if (limpo.isEmpty()) return null
        if (chaveDeTitulo(limpo) == chaveDeTitulo(tituloExibido)) return null
        return limpo
    }

    private suspend fun buscar(titulo: String, ano: Int): String {
        val tituloLimpo = titulo.trim()
        val corpo = JSONObject()
            .put("query", CONSULTA)
            .put("variables", JSONObject().put("busca", tituloLimpo))
            .toString()
        val lista = JSONObject(consultar(corpo))
            .getJSONObject("data").getJSONObject("Page").getJSONArray("media")
        val procurado = chaveDeTitulo(tituloLimpo)
        val candidato = (0 until lista.length()).map { lista.getJSONObject(it) }.filter { obra ->
            val inicio = obra.optJSONObject("startDate")?.optInt("year", 0) ?: 0
            val anoOk = ano <= 0 || inicio in (ano - 1)..(ano + 1)
            obra.optString("format") in FORMATOS_ANILIST &&
                anoOk &&
                nomesDeObraAniList(obra).any { chaveDeTitulo(it) == procurado }
        }.singleOrNull() ?: return ""
        return candidato.optJSONObject("title")?.optString("romaji")?.trim().orEmpty()
    }

    private companion object {
        const val CONSULTA =
            "query (\$busca: String) { Page(perPage: 10) { media(search: \$busca, type: ANIME) " +
                "{ format startDate { year } title { english romaji } synonyms } } }"
    }
}
