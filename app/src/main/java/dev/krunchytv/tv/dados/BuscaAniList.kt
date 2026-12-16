package dev.krunchytv.tv.dados

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/**
 * Busca de personagens e estúdios no AniList (GraphQL público, sem login).
 *
 * Só roda quando a tela chama (o usuário apertou o botão). O que sai do app é o texto
 * buscado e a consulta fixa: nenhum cabeçalho de conta, cookie, id ou dado do perfil.
 * Origem da API: documentação pública do AniList (https://docs.anilist.co), uso sem chave.
 */
enum class TipoBuscaAniList { PERSONAGEM, ESTUDIO }

/**
 * Anime ligado a um resultado. [animeId] só vem quando casa com segurança com o catálogo da Crunchyroll.
 * [procurado] = a Crunchyroll foi de fato consultada por este título: com [animeId] nulo, "não existe lá";
 * falso = ficou fora do teto da busca, ou a consulta falhou (429, rede): ainda não se sabe.
 * [nomes] e [formato] guardam o necessário para procurar só este título depois, com o mesmo critério.
 */
data class AnimeLigado(
    val titulo: String,
    val ano: Int,
    val animeId: String?,
    val nomes: List<String> = emptyList(),
    val formato: String = "",
    val procurado: Boolean = true,
)

data class ResultadoAniList(val nome: String, val imagem: String?, val animes: List<AnimeLigado>)

/** Obra como o AniList a descreve, antes do casamento com o catálogo. */
data class ObraAniList(val titulo: String, val nomes: List<String>, val ano: Int, val formato: String)

data class ResultadoBruto(val nome: String, val imagem: String?, val obras: List<ObraAniList>)

fun interface TransporteAniList {
    /** POST do corpo JSON da consulta; devolve a resposta crua. Erro de rede sai como IOException. */
    suspend fun postar(corpo: String): RespostaHttpCrua
}

/** HTTP real: um POST, tempo limite curto, User-Agent fixo e mais nenhum cabeçalho próprio. */
class TransporteAniListHttp(
    private val url: String = "https://graphql.anilist.co",
    private val conectarMs: Int = 5_000,
    private val lerMs: Int = 8_000,
) : TransporteAniList {
    override suspend fun postar(corpo: String): RespostaHttpCrua = withContext(Dispatchers.IO) {
        val conexao = URL(url).openConnection() as HttpURLConnection
        val cancelamento = currentCoroutineContext()[Job]?.invokeOnCompletion { causa ->
            if (causa != null) conexao.disconnect()
        }
        try {
            conexao.requestMethod = "POST"
            conexao.connectTimeout = conectarMs
            conexao.readTimeout = lerMs
            conexao.instanceFollowRedirects = false
            conexao.doOutput = true
            conexao.setRequestProperty("Content-Type", "application/json")
            conexao.setRequestProperty("Accept", "application/json")
            conexao.setRequestProperty("User-Agent", "KrunchyTV")
            conexao.outputStream.use { it.write(corpo.toByteArray(Charsets.UTF_8)) }
            val codigo = conexao.responseCode
            val fluxo = if (codigo in 200..299) conexao.inputStream else conexao.errorStream
            val bytes = fluxo?.use(::lerComTeto) ?: ByteArray(0)
            RespostaHttpCrua(codigo, bytes, segundosDeRetryAfter(conexao.getHeaderField("Retry-After")))
        } finally {
            cancelamento?.dispose()
            conexao.disconnect()
        }
    }
}

/** Teto de 512 KB (a resposta de 8 resultados tem poucos KB); readNBytes(int) só existe a partir da API 33. */
private fun lerComTeto(fluxo: java.io.InputStream): ByteArray {
    val saida = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val lidos = fluxo.read(buffer)
        if (lidos < 0) break
        if (saida.size() + lidos > 512 * 1024) throw ErroDados(CodigoErro.ANILIST_RESPOSTA)
        saida.write(buffer, 0, lidos)
    }
    return saida.toByteArray()
}

class BuscaAniList(
    private val transporte: TransporteAniList = TransporteAniListHttp(),
    private val relogio: () -> Long = System::currentTimeMillis,
    /** Limite do pedido inteiro, além dos tempos do transporte. */
    private val limiteMs: Long = 10_000,
) {
    /** Depois de um 429, nada é enviado até esta hora: insistir só piora o bloqueio. */
    @Volatile
    private var esperarAte = 0L

    suspend fun buscar(texto: String, tipo: TipoBuscaAniList): List<ResultadoBruto> {
        val busca = texto.trim().replace(Regex("\\s+"), " ").take(80)
        if (busca.length < 2) return emptyList()
        if (relogio() < esperarAte) throw ErroDados(CodigoErro.ANILIST_LIMITE)
        val corpo = JSONObject()
            .put("query", if (tipo == TipoBuscaAniList.PERSONAGEM) CONSULTA_PERSONAGEM else CONSULTA_ESTUDIO)
            .put("variables", JSONObject().put("busca", busca))
            .toString()
        val resposta = try {
            withTimeout(limiteMs) { transporte.postar(corpo) }
        } catch (erro: TimeoutCancellationException) {
            throw ErroDados(CodigoErro.ANILIST_TEMPO)
        } catch (erro: CancellationException) {
            throw erro
        } catch (erro: SocketTimeoutException) {
            throw ErroDados(CodigoErro.ANILIST_TEMPO)
        } catch (erro: IOException) {
            throw ErroDados(CodigoErro.ANILIST_INDISPONIVEL)
        }
        when (resposta.codigo) {
            in 200..299 -> Unit
            429 -> {
                esperarAte = relogio() + ((resposta.retryAfterSeg ?: 60) * 1_000).coerceIn(5_000, 300_000)
                throw ErroDados(CodigoErro.ANILIST_LIMITE, null, 429)
            }
            else -> throw ErroDados(CodigoErro.ANILIST_INDISPONIVEL, null, resposta.codigo)
        }
        // Sem causa de propósito: a mensagem do JSONException traria o corpo da resposta.
        return try {
            interpretar(String(resposta.corpo, Charsets.UTF_8), tipo)
        } catch (erro: Exception) {
            throw ErroDados(CodigoErro.ANILIST_RESPOSTA)
        }
    }

    private fun interpretar(texto: String, tipo: TipoBuscaAniList): List<ResultadoBruto> {
        val raiz = JSONObject(texto)
        if (raiz.has("errors") && raiz.isNull("data")) throw IllegalStateException()
        val pagina = raiz.getJSONObject("data").getJSONObject("Page")
        val lista = pagina.getJSONArray(if (tipo == TipoBuscaAniList.PERSONAGEM) "characters" else "studios")
        return (0 until lista.length()).mapNotNull { lista.optJSONObject(it) }.mapNotNull { item ->
            val nome = (item.optJSONObject("name")?.optString("full") ?: item.optString("name")).trim()
            if (nome.isEmpty()) return@mapNotNull null
            val nos = item.optJSONObject("media")?.optJSONArray("nodes")
            val obras = (0 until (nos?.length() ?: 0)).mapNotNull { nos!!.optJSONObject(it) }
                .mapNotNull(::obraDe).distinctBy { it.titulo to it.ano }.take(MAX_OBRAS)
            ResultadoBruto(
                nome = nome.take(120),
                imagem = item.optJSONObject("image")?.optString("large")?.takeIf(::imagemDoAniList),
                obras = obras,
            )
        }.take(MAX_RESULTADOS)
    }

    private fun obraDe(no: JSONObject): ObraAniList? {
        val titulos = no.optJSONObject("title")
        val ingles = titulos?.optString("english").orEmpty().takeIf { it.isNotBlank() && it != "null" }
        val romaji = titulos?.optString("romaji").orEmpty().takeIf { it.isNotBlank() && it != "null" }
        val titulo = ingles ?: romaji ?: return null
        val sinonimos = no.optJSONArray("synonyms")
        val nomes = listOfNotNull(ingles, romaji) +
            (0 until (sinonimos?.length() ?: 0)).map { sinonimos!!.optString(it) }
        return ObraAniList(
            titulo = titulo,
            nomes = nomes.filter { it.isNotBlank() },
            ano = no.optJSONObject("startDate")?.optInt("year", 0) ?: 0,
            formato = no.optString("format"),
        )
    }

    /** Só https em anilist.co: a tela não carrega imagem de outro lugar por causa de uma resposta. */
    private fun imagemDoAniList(url: String): Boolean = runCatching {
        val uri = java.net.URI(url)
        uri.scheme == "https" && (uri.host == "anilist.co" || uri.host.endsWith(".anilist.co"))
    }.getOrDefault(false)

    private companion object {
        const val MAX_RESULTADOS = 8
        const val MAX_OBRAS = 6
        const val OBRA = "nodes { format startDate { year } title { english romaji } synonyms }"
        const val CONSULTA_PERSONAGEM =
            "query (\$busca: String) { Page(perPage: $MAX_RESULTADOS) { characters(search: \$busca) " +
                "{ name { full } image { large } media(type: ANIME, perPage: $MAX_OBRAS) { $OBRA } } } }"
        const val CONSULTA_ESTUDIO =
            "query (\$busca: String) { Page(perPage: $MAX_RESULTADOS) { studios(search: \$busca) " +
                "{ name media(sort: POPULARITY_DESC, perPage: $MAX_OBRAS) { $OBRA } } } }"
    }
}
