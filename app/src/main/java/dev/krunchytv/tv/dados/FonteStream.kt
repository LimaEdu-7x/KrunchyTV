package dev.krunchytv.tv.dados

/**
 * Contrato do player real (2026-12-10).
 *
 * O Telas consome só esta interface; o token e a URL de licença nunca saem do Backend
 * (ficam em campos privados da implementação) e nunca chegam à UI nem ao log.
 * Widevine padrão: nunca forçar L3 nem contornar DRM.
 */

/** Legenda lateral vinda do play v3 (arquivo ASS/VTT servido pela Crunchyroll). */
data class LegendaStream(
    val idioma: String, // locale da API, ex.: "pt-BR"
    val url: String,
    val formato: String, // ass/vtt
    val tipo: String = "legenda", // "legenda" ou "cc" (closed captions)
    val nome: String = nomeIdioma(idioma), // nome em pt-BR, ex.: "Português (Brasil)"
    /** Trazida da versão original (áudio dublado sem legenda própria): a tela mostra "(original)". */
    val doOriginal: Boolean = false,
    /**
     * Faixa da dublagem que só traduz placas e textos; o [nome] já termina em "(só letreiros)".
     * A API não marca isso: só é true quando a contagem de falas prova. É a única fonte para
     * chamar uma faixa de letreiros (nunca deduzir de idioma, áudio dublado ou nome).
     */
    val soLetreiros: Boolean = false,
)

/** Uma dublagem/versão do episódio: cada idioma tem o próprio guid para abrir o stream. */
data class VersaoAudio(
    val episodioId: String, // guid da versão, usado em abrirStream
    val idioma: String, // locale, ex.: "pt-BR"
    val nome: String, // "Português (Brasil)"
    val emUso: Boolean,
    /** `versions[].original`: o áudio original da obra. */
    val original: Boolean = false,
)

/**
 * O que a UI e o player precisam para reproduzir um episódio.
 *
 * @param urlManifesto manifesto DASH já autenticado (o token vai interno).
 * @param renovarSeg de quanto em quanto tempo chamar [FonteStream.manterVivo].
 * @param audios nomes para exibir (a versão em uso primeiro); a fonte é [versoesAudio].
 * @param audioPadrao nome da versão que está tocando.
 * @param versoesAudio todas as versões do play, com o guid de cada uma e a em uso.
 * @param legendaEmbutida locale da legenda queimada no vídeo (`burnedInLocale` do play v3),
 *   quando existe; null sem hardsub. A URL do manifesto continua a principal: pedir a
 *   `hardSubs[idioma]` é escolha de outra camada, não desta.
 */
data class StreamReproducao(
    val episodioId: String,
    val urlManifesto: String,
    val renovarSeg: Int,
    val legendas: List<LegendaStream>,
    val audios: List<String>,
    val audioPadrao: String? = null,
    val versoesAudio: List<VersaoAudio> = emptyList(),
    /** Ajustes 6: idioma da legenda queimada no vídeo; null = sem legenda embutida. */
    val legendaEmbutida: String? = null,
    /** audioLocale do play; serve quando nenhuma versão vem marcada em uso. */
    val audioLocale: String? = null,
) {
    /** A URL inteira leva `accountid` e `playbackGuid`: nunca imprimir a query. */
    override fun toString(): String =
        "StreamReproducao(episodioId=$episodioId, " +
            "urlManifesto=${urlManifesto.substringBefore('?')}?<mascarado>, " +
            "renovarSeg=$renovarSeg, legendas=${legendas.map { it.idioma }}, audios=$audios, " +
            "legendaEmbutida=$legendaEmbutida)"
}

/**
 * Fonte de vídeo do player Media3.
 *
 * O token e o endereço da licença ficam internos à implementação, presos ao
 * [StreamReproducao.episodioId]; nem a UI nem o log recebem esses valores.
 */
interface FonteStream {
    /** GET play v3: abre a sessão do episódio e devolve o manifesto e as faixas. */
    suspend fun abrirStream(episodioId: String): StreamReproducao

    /** POST da licença Widevine com o desafio do MediaDrm; devolve a resposta do servidor. */
    suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray): ByteArray

    /** Cabeçalhos para o manifesto e a licença: só hosts da Crunchyroll, nunca CDN. */
    fun cabecalhosParaHost(host: String): Map<String, String>

    /** Heartbeat da sessão, a cada [StreamReproducao.renovarSeg] segundos de reprodução. */
    suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int)

    /** DELETE do token: sair do player, trocar de episódio ou onStop. */
    suspend fun encerrarStream(stream: StreamReproducao)

    /** Grava o playhead: pausa, saída e a cada 30 s. */
    suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int)

    /**
     * Miniatura de trickplay (JPEG) para a posição, lida do BIF do play e cacheada.
     * Devolve null quando o play v3 não trouxe `bifs` ou o arquivo não pôde ser lido.
     */
    suspend fun miniaturaEm(posicaoMs: Long): ByteArray? = null

    /**
     * Troca de dublagem: abre a versão [novoEpisodioId] e encerra o token do stream atual.
     * Devolve o novo stream; a UI deve descartar o antigo. Se abrir falhar, o atual fica.
     */
    suspend fun trocarAudio(streamAtual: StreamReproducao, novoEpisodioId: String): StreamReproducao {
        val novo = abrirStream(novoEpisodioId)
        runCatching { encerrarStream(streamAtual) }
        return novo
    }
}
