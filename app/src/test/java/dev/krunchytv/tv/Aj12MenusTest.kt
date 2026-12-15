package dev.krunchytv.tv

import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.VersaoAudio
import dev.krunchytv.tv.ui.audioEmUsoPorNome
import dev.krunchytv.tv.ui.opcoesAudioDe
import dev.krunchytv.tv.ui.rotuloAudio
import dev.krunchytv.tv.ui.rotuloLegenda
import dev.krunchytv.tv.ui.opcoesLegendasDe
import org.junit.Assert.assertEquals
import org.junit.Test

/** v0.9.6, parte 2: o idioma preferido vai primeiro nos menus Legendas e Áudio; só reordena. */
class Aj12MenusTest {

    private fun leg(idioma: String, tipo: String = "legenda") = LegendaStream(idioma, "u", "ass", tipo)

    private fun versao(idioma: String, nome: String, original: Boolean = false) =
        VersaoAudio("g-$idioma", idioma, nome, emUso = false, original = original)

    private fun stream(legendas: List<LegendaStream>, versoes: List<VersaoAudio> = emptyList()) = StreamReproducao(
        episodioId = "e", urlManifesto = "u", renovarSeg = 60, legendas = legendas,
        audios = versoes.map { it.idioma }, versoesAudio = versoes,
    )

    private val legendas = listOf(leg("en-US"), leg("pt-BR", "cc"), leg("es-419"), leg("pt-BR"), leg("ja-JP", "cc"))
    private val versoes = listOf(
        versao("ja-JP", "Japonês", original = true), versao("en-US", "Inglês (EUA)"), versao("pt-BR", "Português (Brasil)"),
    )

    @Test
    fun legendaPreferidaFicaLogoAbaixoDeDesativadasComALegendaAntesDaCC() {
        val opcoes = opcoesLegendasDe(stream(legendas), emptyList(), "pt-BR")
        assertEquals(listOf("Desativadas", "Português (Brasil)", "Português (Brasil) (CC)"), opcoes.take(3))
        // O resto segue a ordem em que o stream trouxe.
        assertEquals(listOf("Inglês (EUA)"), opcoes.drop(3).take(1))
        assertEquals(opcoes.size, opcoesLegendasDe(stream(legendas), emptyList()).size)
    }

    @Test
    fun legendaSemOIdiomaPreferidoMantemAOrdemAtual() {
        val atual = opcoesLegendasDe(stream(legendas), emptyList())
        assertEquals("Desativadas", atual.first())
        assertEquals(atual, opcoesLegendasDe(stream(legendas), emptyList(), "fr-FR"))
        assertEquals(atual, opcoesLegendasDe(stream(legendas), emptyList(), null))
    }

    @Test
    fun legendaPreferidaSemStreamUsaOsNomesDoAnime() {
        val nomes = listOf("Inglês (EUA)", "Português (Brasil)")
        assertEquals(listOf("Desativadas", "Português (Brasil)", "Inglês (EUA)"), opcoesLegendasDe(null, nomes, "pt-BR"))
        assertEquals(listOf("Desativadas") + nomes, opcoesLegendasDe(null, nomes, null))
    }

    @Test
    fun audioPreferidoVaiPrimeiroEOrestoSegueAOrdem() {
        assertEquals(
            listOf("Português (Brasil)", "Japonês (original)", "Inglês (EUA)"),
            opcoesAudioDe(stream(emptyList(), versoes), emptyList(), "pt-BR"),
        )
    }

    @Test
    fun audioPreferidoOriginalMantemOSufixoOriginal() {
        assertEquals(
            listOf("Japonês (original)", "Inglês (EUA)", "Português (Brasil)"),
            opcoesAudioDe(stream(emptyList(), versoes), emptyList(), "ja-JP"),
        )
    }

    @Test
    fun audioSemOIdiomaPreferidoMantemAOrdemAtual() {
        val atual = opcoesAudioDe(stream(emptyList(), versoes), emptyList())
        assertEquals(listOf("Japonês (original)", "Inglês (EUA)", "Português (Brasil)"), atual)
        assertEquals(atual, opcoesAudioDe(stream(emptyList(), versoes), emptyList(), "fr-FR"))
        assertEquals(atual, opcoesAudioDe(stream(emptyList(), versoes), emptyList(), null))
    }

    // Plano B: sem versoesAudio o menu usa stream.audios; o preferido também vai primeiro.
    @Test
    fun audioSemVersoesTambemPoeOPreferidoPrimeiro() {
        val s = StreamReproducao(
            episodioId = "e", urlManifesto = "u", renovarSeg = 60, legendas = emptyList(),
            audios = nomes, versoesAudio = emptyList(),
        )
        assertEquals(listOf("Português (Brasil)", "Japonês", "Inglês (EUA)"), opcoesAudioDe(s, emptyList(), "pt-BR"))
        assertEquals(nomes, opcoesAudioDe(s, emptyList(), null))
        assertEquals(nomes, opcoesAudioDe(s, emptyList(), "fr-FR"))
    }

    private val nomes = listOf("Japonês", "Inglês (EUA)", "Português (Brasil)")

    private fun semVersoes(padrao: String?, locale: String?) = StreamReproducao(
        episodioId = "e", urlManifesto = "u", renovarSeg = 60, legendas = emptyList(),
        audios = nomes, versoesAudio = emptyList(), audioPadrao = padrao, audioLocale = locale,
    )

    // Seleção = faixa em uso: audioPadrao (nome), senão audioLocale; sem nenhum, não marca idioma nenhum.
    @Test
    fun audioSemVersoesMarcaAFaixaEmUso() {
        assertEquals("Inglês (EUA)", audioEmUsoPorNome(semVersoes("Inglês (EUA)", "ja-JP"), nomes))
        assertEquals("Japonês", audioEmUsoPorNome(semVersoes(null, "ja-JP"), nomes))
        assertEquals("Português (Brasil)", audioEmUsoPorNome(semVersoes(null, "pt-BR"), nomes))
        assertEquals(null, audioEmUsoPorNome(semVersoes(null, null), nomes))
        assertEquals(null, audioEmUsoPorNome(semVersoes(null, "fr-FR"), nomes))
    }

    // Escolher no menu reordenado chega à faixa certa: o rótulo (não a posição) aponta a versão e a legenda.
    @Test
    fun escolhaNoMenuReordenadoChegaAFaixaCerta() {
        val s = stream(legendas, versoes)
        val versaoPorRotulo = s.versoesAudio.associate { rotuloAudio(it) to it }
        opcoesAudioDe(s, emptyList(), "pt-BR").forEachIndexed { i, rotulo ->
            val v = versaoPorRotulo.getValue(rotulo)
            assertEquals(if (i == 0) "pt-BR" else versoes.first { it.idioma == v.idioma }.idioma, v.idioma)
        }
        assertEquals("ja-JP", versaoPorRotulo.getValue("Japonês (original)").idioma)
        val legendaPorRotulo = s.legendas.associateBy { rotuloLegenda(it) }
        assertEquals("cc", legendaPorRotulo.getValue("Português (Brasil) (CC)").tipo)
        assertEquals("legenda", legendaPorRotulo.getValue("Português (Brasil)").tipo)
        assertEquals("en-US", legendaPorRotulo.getValue("Inglês (EUA)").idioma)
    }
}
