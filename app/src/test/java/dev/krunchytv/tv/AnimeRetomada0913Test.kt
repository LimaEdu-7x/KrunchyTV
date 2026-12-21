package dev.krunchytv.tv

import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.ui.resolverEpisodioPrincipal
import dev.krunchytv.tv.ui.janelaTemporadas
import org.junit.Assert.assertEquals
import org.junit.Test

class AnimeRetomada0913Test {
    @Test
    fun janelaUsaVizinhasNaOrdemRealEContemNoMaximoTres() {
        assertEquals(listOf(2, 31, 44), janelaTemporadas(listOf(1, 2, 31, 44, 61), 31))
        assertEquals(listOf(1, 2), janelaTemporadas(listOf(1, 2, 31, 44, 61), 1))
        assertEquals(listOf(44, 61), janelaTemporadas(listOf(1, 2, 31, 44, 61), 61))
    }

    @Test
    fun retomadaNoE45De61EEncontradaMesmoComOutroIdDeAudio() {
        val eps = (1..61).map { Episodio("ja-$it", "a", 1, it, "E$it", 1000, "", outrosIds = if (it == 45) listOf("pt-45") else emptyList()) }
        assertEquals("ja-45", resolverEpisodioPrincipal(eps, Retomada("pt-45", 1, 45, false), listOf(1))?.id)
    }

    @Test
    fun episodioCompletoNoFimDaTemporadaEscolhePrimeiroDaProximaNaOrdemReal() {
        val eps = (1..61).map { Episodio("t1e$it", "a", 1, it, "E$it", 1000, "") } +
            Episodio("t31e1", "a", 31, 1, "E1", 1000, "")
        assertEquals("t31e1", resolverEpisodioPrincipal(eps, Retomada("t1e61", 1, 61, true), listOf(1, 31))?.id)
    }

    @Test
    fun episodioCompletoNoMeioDaTemporadaEscolheOProximoEpisodioDaMesmaTemporada() {
        val eps = (1..61).map { Episodio("t1e$it", "a", 1, it, "E$it", 1000, "", terminado = it == 5) }
        assertEquals("t1e6", resolverEpisodioPrincipal(eps, Retomada("t1e5", 1, 5, true), listOf(1, 31))?.id)
    }

    @Test
    fun episodioTerminadoEmTemporadaNumeradaContinuamenteAvancaNaListaDaTemporada() {
        val eps = (26..37).map { Episodio("t2e$it", "a", 2, it, "E$it", 1000, "") }
        assertEquals("t2e31", resolverEpisodioPrincipal(eps, Retomada("t2e30", 2, 30, true), listOf(1, 2))?.id)
    }

    @Test
    fun semRetomadaUsaRegraGeral() {
        val eps = listOf(Episodio("e1", "a", 1, 1, "E1", 1000, "", progressoSeg = 100), Episodio("e2", "a", 1, 2, "E2", 1000, ""))
        assertEquals("e1", resolverEpisodioPrincipal(eps, null, listOf(1))?.id)
    }

    @Test
    fun retomadaTerminadaNoUltimoEpisodioDaUltimaTemporadaNaoReabreEpisodioConcluido() {
        val eps = listOf(Episodio("fim", "a", 31, 12, "E12", 1000, "", progressoSeg = 1000, terminado = true))
        assertEquals(null, resolverEpisodioPrincipal(eps, Retomada("fim", 31, 12, true), listOf(31)))
    }

    @Test
    fun retomadaSemDadosDeTemporadaEscolheEpisodioGeralEmOrdemNumerica() {
        val eps = listOf(
            Episodio("e10", "a", 1, 10, "E10", 1000, ""),
            Episodio("e2", "a", 1, 2, "E2", 1000, "", progressoSeg = 100),
        )
        assertEquals("e2", resolverEpisodioPrincipal(eps, null, listOf(1))?.id)
    }
}
