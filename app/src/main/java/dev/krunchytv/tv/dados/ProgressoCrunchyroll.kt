package dev.krunchytv.tv.dados

import org.json.JSONObject

/**
 * Escrita autenticada na Crunchyroll (POST/DELETE), feita pelo cliente da etapa 5.
 * Nenhum token passa por esta interface.
 */
fun interface EnvioCrunchyroll {
    suspend fun enviar(metodo: String, url: String, corpo: String?): String
}

/** Marcação de assistido que a página do anime usa. */
interface ProgressoAssistido {
    suspend fun marcarAssistido(episodio: Episodio)
    suspend fun marcarNaoAssistido(episodio: Episodio)
    suspend fun marcarTemporadaAssistida(episodios: List<Episodio>)
    suspend fun marcarTemporadaNaoAssistida(episodios: List<Episodio>)
}

/**
 * Marca episódios como assistidos pelo mesmo recurso de progresso da Crunchyroll
 * (`POST /content/v2/{account}/playheads` com `content_id` e `playhead`) que o app
 * oficial usa. Assistido grava o playhead no fim do episódio; não assistido grava 0.
 * O endpoint de playheads está confirmado na pesquisa do projeto e no protótipo.
 */
class ProgressoCrunchyroll(
    private val envio: EnvioCrunchyroll,
    private val conta: String,
    private val base: String = "https://www.crunchyroll.com",
) : ProgressoAssistido {

    override suspend fun marcarAssistido(episodio: Episodio) {
        gravar(episodio.id, episodio.duracaoSeg)
    }

    override suspend fun marcarNaoAssistido(episodio: Episodio) {
        gravar(episodio.id, 0)
    }

    override suspend fun marcarTemporadaAssistida(episodios: List<Episodio>) {
        episodios.forEach { marcarAssistido(it) }
    }

    override suspend fun marcarTemporadaNaoAssistida(episodios: List<Episodio>) {
        episodios.forEach { marcarNaoAssistido(it) }
    }

    private suspend fun gravar(idEp: String, segundos: Int) {
        val corpo = JSONObject()
            .put("content_id", idEp)
            .put("playhead", segundos)
            .toString()
        envio.enviar("POST", "$base/content/v2/$conta/playheads", corpo)
    }
}
