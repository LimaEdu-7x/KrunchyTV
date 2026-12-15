package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject

/**
 * GET na Crunchyroll já autenticado pelo app (a sessão é da etapa 5).
 * Nenhum token, senha ou cabeçalho de conta passa por esta interface.
 */
fun interface FonteCrunchyroll {
    suspend fun get(url: String): String
}

/** POST GraphQL no AniList, que é público e não pede conta. */
fun interface FonteAniList {
    suspend fun consultar(corpo: String): String
}

/**
 * Extras de reprodução vindos da API da Crunchyroll e do AniList.
 *
 * Caminhos confirmados na pesquisa do projeto (`docs/pesquisa/4-api-crunchyroll.md`):
 * - próximo episódio: GET `/content/v2/discover/up_next/{id}`;
 * - trechos: GET estático `https://static.crunchyroll.com/skip-events/production/{id}.json`;
 * - perfil: GET `/accounts/v1/me/profile`.
 *
 * O endpoint de avaliação por série (`/content-reviews/v2/rating/series/{id}`) está na
 * extensão local; o de episódio (`/episode/{id}`) segue o mesmo padrão, mas não foi
 * confirmado. Campos desconhecidos são lidos de forma tolerante e simplesmente ignorados.
 */
class CrunchyrollReproducao(
    private val crunchyroll: FonteCrunchyroll,
    private val anilist: FonteAniList,
    private val base: String = "https://www.crunchyroll.com",
    private val baseEstatica: String = "https://static.crunchyroll.com",
    private val locale: String = "pt-BR",
) : ExtrasReproducao {

    override var fontePadrao: String = "AniList"

    override suspend fun proximoEpisodio(idEp: String): Episodio? {
        val resposta = crunchyroll.get("$base/content/v2/discover/up_next/$idEp?locale=$locale")
        val item = primeiroItem(resposta) ?: return null
        val id = item.optString("id")
        if (id.isBlank() || id == idEp) return null
        // up_next pode devolver o mesmo episódio em outra versão de áudio.
        if (mesmoEpisodio(idEp, item)) return null
        val numero = item.optInt("episode_number", 1)
        val duracaoMs = item.optLong("duration_ms", 0L)
        return Episodio(
            id = id,
            animeId = item.optString("series_id"), // id da série na Crunchyroll
            temporada = item.optInt("season_number", 1),
            numero = numero,
            titulo = item.optString("title").ifBlank { "Episódio $numero" },
            duracaoSeg = if (duracaoMs > 0) (duracaoMs / 1000).toInt() else 0,
            miniatura = miniaturaDe(item),
        )
    }

    /** Confere temporada/número do episódio atual: true se o up_next é outra versão dele. */
    private suspend fun mesmoEpisodio(idEp: String, proximo: JSONObject): Boolean {
        val json = runCatchingSemCancelamento {
            JSONObject(crunchyroll.get("$base/content/v2/cms/episodes/$idEp?locale=$locale"))
        }.getOrNull() ?: return false
        val atual = json.optJSONArray("data")?.optJSONObject(0)
            ?: json.optJSONObject("data")
            ?: return false
        val temporada = atual.optInt("season_number", -1)
        val numero = atual.optInt("episode_number", -1)
        if (temporada < 0 || numero < 0) return false
        return proximo.optInt("season_number", -2) == temporada &&
            proximo.optInt("episode_number", -2) == numero
    }

    override suspend fun autoplayAtivo(): Boolean {
        val perfil = runCatchingSemCancelamento { crunchyroll.get("$base/accounts/v1/me/profile") }.getOrNull() ?: return true
        val dados = JSONObject(perfil).optJSONObject("data") ?: return true
        inteiroBooleano(dados, "autoplay", "auto_play", "autoplay_enabled")?.let { return it }
        dados.optJSONObject("preferences")?.let { preferencias ->
            inteiroBooleano(preferencias, "autoplay", "auto_play", "autoplay_enabled")?.let { return it }
        }
        return true // a API não expôs a preferência: padrão do app oficial
    }

    override suspend fun trechosParaPular(idEp: String): List<Trecho> {
        val resposta = crunchyroll.get("$baseEstatica/skip-events/production/$idEp.json")
        val raiz = JSONObject(resposta)
        val tipos = mapOf(
            "recap" to TipoTrecho.RECAP,
            "intro" to TipoTrecho.ABERTURA,
            "credits" to TipoTrecho.CREDITOS,
            "preview" to TipoTrecho.PREVIA,
        )
        val trechos = mutableListOf<Trecho>()
        for ((chave, tipo) in tipos) {
            when (val valor = raiz.opt(chave)) {
                is JSONObject -> trechoDe(valor)?.let { trechos += Trecho(tipo, it.first, it.second) }
                is JSONArray -> for (i in 0 until valor.length()) {
                    valor.optJSONObject(i)?.let { trechoDe(it)?.let { (inicio, fim) ->
                        trechos += Trecho(tipo, inicio, fim)
                    } }
                }
            }
        }
        return trechos.sortedBy { it.inicio }
    }

    override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> {
        val avaliacoes = mutableListOf<NotaFonte>()

        val anilistId = idAnime.toIntOrNull()
        if (anilistId != null) {
            runCatchingSemCancelamento {
                val corpo = JSONObject()
                    .put("query", CONSULTA_ANILIST)
                    .put("variables", JSONObject().put("id", anilistId))
                    .toString()
                val media = JSONObject(anilist.consultar(corpo))
                    .optJSONObject("data")?.optJSONObject("Media")
                if (media != null) {
                    val nota = media.optInt("averageScore", -1)
                    if (nota >= 0) {
                        val distribuicao = media.optJSONObject("stats")?.optJSONArray("scoreDistribution")
                        val votos = distribuicao?.let { lista ->
                            (0 until lista.length()).sumOf { lista.optJSONObject(it)?.optInt("amount", 0) ?: 0 }
                        }
                        avaliacoes += NotaFonte("AniList", nota.toDouble(), "0-100", votos)
                    }
                }
            }
        }

        runCatchingSemCancelamento {
            val resposta = crunchyroll.get("$base/content-reviews/v2/rating/episode/$idEp")
            val dados = JSONObject(resposta).optJSONObject("data") ?: JSONObject(resposta)
            val curtidas = inteiroDe(dados, "likes", "like_count", "up_votes", "positive")
            val descurtidas = inteiroDe(dados, "dislikes", "dislike_count", "down_votes", "negative")
            if (curtidas != null || descurtidas != null) {
                avaliacoes += NotaFonte(
                    "Crunchyroll curtidas", (curtidas ?: 0).toDouble(), "curtidas",
                    (curtidas ?: 0) + (descurtidas ?: 0),
                )
                avaliacoes += NotaFonte("Crunchyroll descurtidas", (descurtidas ?: 0).toDouble(), "descurtidas")
            }
        }

        return avaliacoes.sortedBy { if (it.fonte.equals(fontePadrao, ignoreCase = true)) 0 else 1 }
    }

    private fun primeiroItem(resposta: String): JSONObject? {
        val raiz = JSONObject(resposta)
        raiz.optJSONObject("data")?.let { return it }
        val lista = raiz.optJSONArray("data") ?: return null
        return if (lista.length() > 0) lista.optJSONObject(0) else null
    }

    private fun miniaturaDe(episodio: JSONObject): String {
        val imagens = episodio.optJSONObject("images") ?: return ""
        return procurarMiniatura(imagens.opt("thumbnail")) ?: ""
    }

    private fun procurarMiniatura(valor: Any?): String? = when (valor) {
        is JSONArray -> (0 until valor.length()).firstNotNullOfOrNull { procurarMiniatura(valor.opt(it)) }
        is JSONObject -> valor.optString("source").takeIf { it.isNotBlank() }
            ?: valor.keys().asSequence().firstNotNullOfOrNull { procurarMiniatura(valor.opt(it)) }
        is String -> valor.takeIf { it.startsWith("http") }
        else -> null
    }

    private fun trechoDe(evento: JSONObject): Pair<Int, Int>? {
        val inicio = evento.optDouble("start", -1.0)
        if (inicio < 0) return null
        // end nulo: o evento vai até o fim do episódio (o player corta na duração real).
        val fim = if (!evento.has("end") || evento.isNull("end")) {
            Int.MAX_VALUE
        } else {
            val bruto = evento.optDouble("end", -1.0)
            if (bruto < 0) return null
            bruto.toInt()
        }
        if (fim < inicio) return null
        return inicio.toInt() to fim
    }

    private fun inteiroBooleano(objeto: JSONObject, vararg chaves: String): Boolean? {
        for (chave in chaves) {
            if (objeto.has(chave)) return objeto.optBoolean(chave, true)
        }
        return null
    }

    private fun inteiroDe(objeto: JSONObject, vararg chaves: String): Int? {
        for (chave in chaves) {
            if (objeto.has(chave)) return objeto.optInt(chave)
        }
        return null
    }

    private companion object {
        // Média do anime no AniList (0-100); o AniList não tem nota por episódio.
        const val CONSULTA_ANILIST =
            "query (\$id: Int) { Media(id: \$id) { averageScore stats { scoreDistribution { amount } } } }"
    }
}
