package dev.krunchytv.tv.dados

/**
 * Extras de reprodução que o player consome da Crunchyroll e de fontes públicas.
 *
 * Nada aqui guarda token, senha ou dado da conta: a sessão é do app (etapa 5) e chega
 * pela [FonteCrunchyroll]. Os ids de episódio são os da Crunchyroll.
 *
 * Fontes de avaliação conferidas em 2026-12-09:
 * - AniList: média do anime (0-100); não há nota por episódio. É a fonte padrão.
 * - Crunchyroll: curtidas/descurtidas do episódio (ratings do conteúdo).
 * - Jikan/MyAnimeList: o recurso de episódios da spec v4 (`anime_episode`) não tem
 *   `score`; a chamada real não respondeu da máquina de desenvolvimento.
 * - Kitsu: episódio não tem campo de nota (conferido na API).
 * - IMDb, Trakt e AniDB: têm nota por episódio, mas exigem chave ou registro.
 */

/** Trechos que a Crunchyroll marca como puláveis. */
enum class TipoTrecho { ABERTURA, RECAP, CREDITOS, PREVIA }

/** Trecho pulável de um episódio, em segundos. */
data class Trecho(val tipo: TipoTrecho, val inicio: Int, val fim: Int) {
    init {
        require(inicio >= 0 && fim >= inicio) { "Trecho inválido: $inicio..$fim" }
    }
}

/**
 * Nota de uma fonte pública.
 *
 * @param escala intervalo do valor, por exemplo "0-100" (AniList) ou "0-5" (episódio no Jikan).
 * @param votos quantas pessoas votaram, quando a fonte informa.
 */
data class NotaFonte(
    val fonte: String,
    val valor: Double,
    val escala: String,
    val votos: Int? = null,
)

/** Interface usada pelo player. */
interface ExtrasReproducao {
    /** Próximo episódio na ordem da Crunchyroll, ou null no fim da temporada/série. */
    suspend fun proximoEpisodio(idEp: String): Episodio?

    /** Preferência de reprodução automática da conta; true quando a API não informa. */
    suspend fun autoplayAtivo(): Boolean

    /** Abertura, recap, créditos e prévia, em segundos, do episódio. */
    suspend fun trechosParaPular(idEp: String): List<Trecho>

    /**
     * Notas públicas do anime e do episódio. A Crunchyroll não tem nota por episódio;
     * o AniList tem a média do anime. O padrão de exibição é [fontePadrao].
     */
    suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte>

    /** Fonte mostrada primeiro na lista. Padrão: "AniList". */
    var fontePadrao: String
}
