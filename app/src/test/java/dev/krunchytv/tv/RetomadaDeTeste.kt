package dev.krunchytv.tv

import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.Retomada

/**
 * O falso de dados/ não implementa `retomada` (null = abre na 1ª temporada, como no contrato).
 * Estes testes querem a página aberta onde o perfil parou: a retomada vem do progresso dos episódios.
 */
fun Repositorio.comRetomadaPeloProgresso(): Repositorio = object : Repositorio by this {
    override suspend fun retomada(animeId: String): Retomada? {
        val ep = (this@comRetomadaPeloProgresso).episodios(animeId)
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
            .firstOrNull { it.progressoSeg > 0 } ?: return null
        return Retomada(ep.id, ep.temporada, ep.numero, terminado = false)
    }
}

fun temporadasDe(episodios: List<Episodio>): List<dev.krunchytv.tv.dados.Temporada> =
    episodios.groupBy { it.temporada }.toSortedMap().map { (n, l) -> dev.krunchytv.tv.dados.Temporada(n, "Temporada $n", l.size) }
