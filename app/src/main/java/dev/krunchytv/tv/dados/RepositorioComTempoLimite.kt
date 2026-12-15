package dev.krunchytv.tv.dados

import kotlinx.coroutines.withTimeout

/** Limite das chamadas da aba Gêneros (60 s). */
const val LIMITE_GENEROS_MS: Long = 60_000

/**
 * Aplica 60 s às chamadas da aba Gêneros ([generos] e [animesDoGenero]) e deixa o resto
 * do contrato passar direto. Se estourar, sai `TimeoutCancellationException`, que
 * [classificar] mostra como KTV-NET-02.
 */
class RepositorioComTempoLimite(
    private val origem: Repositorio,
    private val limiteMs: Long = LIMITE_GENEROS_MS,
) : Repositorio by origem {

    override suspend fun generos(): List<Genero> =
        withTimeout(limiteMs) { origem.generos() }

    override suspend fun animesDoGenero(id: String): List<Anime> =
        withTimeout(limiteMs) { origem.animesDoGenero(id) }
}
