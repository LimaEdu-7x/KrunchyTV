package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.MAX_CONFIRMACOES_VISTO
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.Visto
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * Selo "visto" por série: quais leituras acontecem, quantas, e em
 * que casos o selo NÃO pode aparecer. Servidor falso; nenhuma resposta real da API.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class VistoTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private val pedidos = mutableListOf<String>()
    private var agora = 1_000_000L
    private var simulcast: String? = "false"
    private val vazio = RespostaHttpCrua(200, """{"data":[],"total":0}""".toByteArray())
    private val pendente = RespostaHttpCrua(200, """{"data":[{"id":"prox"}]}""".toByteArray())

    /** Resposta do up_next por id (episódio ou série); sem entrada = 404. */
    private val upNext = mutableMapOf<String, RespostaHttpCrua>()
    private var historico = "{}"
    private var watchlist = "{}"
    private var atrasoUpNextMs = 0L
    private var emVoo = 0
    private var maxEmVoo = 0
    private var episodiosFalham = emptySet<String>()
    private var episodios429 = emptySet<String>()
    private var totalPorTemporada = 2
    private var temporadas429 = false
    private var atrasoTemporadasMs = 0L
    private var temporadasEmVoo = 0
    private var maxTemporadasEmVoo = 0
    private var especialSemNumero = false
    private var displayDaT2: Int? = null
    private var atrasoPlayheadsMs = 0L
    private var playheadsEmVoo = 0
    private var maxPlayheadsEmVoo = 0
    private val todosTerminados = """{"data":[
        {"content_id":"t1-e1","playhead":1,"fully_watched":true},{"content_id":"t1-e2","playhead":1,"fully_watched":true},
        {"content_id":"t2-e1","playhead":1,"fully_watched":true},{"content_id":"t2-e2","playhead":1,"fully_watched":true}]}"""

    /** Por padrão, o perfil terminou todos os episódios: o up_next vazio é confirmado pelo progresso. */
    private var progressoDosEpisodios = todosTerminados
    private fun chamadasDaSerie() = pedidos.count { it.contains("/cms/series/") && !it.contains("/seasons") }

    private fun chamadas(trecho: String) = pedidos.count { it.contains(trecho) }

    private val transporte = TransporteHttp { r ->
        val url = r.url
        if (url.contains("/auth/v1/token")) {
            return@TransporteHttp RespostaHttpCrua(
                200, """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
            )
        }
        pedidos += url
        when {
            url.contains("/up_next/") -> {
                val id = url.substringAfter("/up_next/").substringBefore("?")
                emVoo++
                maxEmVoo = maxOf(maxEmVoo, emVoo)
                try {
                    if (atrasoUpNextMs > 0) delay(atrasoUpNextMs)
                    upNext[id] ?: RespostaHttpCrua(404, "{}".toByteArray())
                } finally {
                    emVoo--
                }
            }
            url.contains("/watch-history") -> RespostaHttpCrua(200, historico.toByteArray())
            url.contains("/watchlist?") -> RespostaHttpCrua(200, watchlist.toByteArray())
            url.contains("/objects/") -> RespostaHttpCrua(500, ByteArray(0)) // vale o painel da lista
            url.contains("/cms/series/") && url.contains("/seasons") -> {
                temporadasEmVoo++
                maxTemporadasEmVoo = maxOf(maxTemporadasEmVoo, temporadasEmVoo)
                try {
                    if (atrasoTemporadasMs > 0) delay(atrasoTemporadasMs)
                    if (temporadas429) {
                        RespostaHttpCrua(429, ByteArray(0))
                    } else {
                        val display = displayDaT2?.let { ""","season_display_number":$it""" }.orEmpty()
                        RespostaHttpCrua(
                            200,
                            """{"data":[{"id":"t1","season_number":1,"number_of_episodes":$totalPorTemporada},{"id":"t2","season_number":2$display,"number_of_episodes":$totalPorTemporada}]}""".toByteArray(),
                        )
                    }
                } finally {
                    temporadasEmVoo--
                }
            }
            url.contains("/cms/seasons/") -> {
                val t = Regex("seasons/(t\\d)/").find(url)!!.groupValues[1]
                if (t in episodios429) {
                    RespostaHttpCrua(429, ByteArray(0))
                } else if (t in episodiosFalham) {
                    RespostaHttpCrua(500, ByteArray(0))
                } else {
                    RespostaHttpCrua(200, """{"data":[{"id":"$t-e1","episode_number":1,"season_number":${t.last()}},{"id":"$t-e2","episode_number":2,"season_number":${t.last()}}${if (especialSemNumero && t == "t2") """,{"id":"t2-sp","season_number":2}""" else ""}],"total":${if (especialSemNumero && t == "t2") 3 else 2}}""".toByteArray())
                }
            }
            url.contains("/playheads?") -> {
                playheadsEmVoo++
                maxPlayheadsEmVoo = maxOf(maxPlayheadsEmVoo, playheadsEmVoo)
                try {
                    if (atrasoPlayheadsMs > 0) delay(atrasoPlayheadsMs)
                    RespostaHttpCrua(200, progressoDosEpisodios.toByteArray())
                } finally {
                    playheadsEmVoo--
                }
            }
            url.contains("/cms/series/") -> {
                val id = url.substringAfter("/cms/series/").substringBefore("?")
                val meta = simulcast?.let { ""","series_metadata":{"is_simulcast":$it}""" }.orEmpty()
                RespostaHttpCrua(200, """{"data":[{"id":"$id","title":"Serie"$meta}]}""".toByteArray())
            }
            else -> error("rota não prevista: $url")
        }
    }

    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    private fun repositorio(): RepositorioCrunchyroll {
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, relogio = { agora }, audioDoApp = { "ja-JP" })
    }

    private fun itemHistorico(serie: String, episodio: String) =
        """{"panel":{"id":"$episodio","title":"x","episode_metadata":{"series_id":"$serie","season_number":2,"episode_number":2,"duration_ms":1440000}},"playhead":1440,"fully_watched":true}"""

    private fun noHistorico(vararg series: Pair<String, String>) {
        historico = """{"data":[${series.joinToString(",") { itemHistorico(it.first, it.second) }}],"total":${series.size}}"""
    }

    // ---------------------------------------------------------------- up_next

    @Test
    fun upNextDoEpisodioEDaSerieVaziosESerieTerminadaViraCompleto() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        pedidos.clear()

        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        assertEquals(2, chamadas("/up_next/"))
        assertEquals(1, chamadasDaSerie())
        val depois = pedidos.size
        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        assertEquals(depois, pedidos.size) // a segunda vez saiu do cache
    }

    @Test
    fun serieEmLancamentoEmDiaNuncaCompleta() = runBlocking {
        simulcast = "true"
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.EM_DIA, repo.visto("SERIEAAA"))
    }

    @Test
    fun semSaberSeEstaEmLancamentoFicaDesconhecido() = runBlocking {
        simulcast = null
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        assertNull(repo.visto("SERIEAAA"))
    }

    @Test
    fun episodioPendenteNaoMostraSeloENemChamaOUpNextDaSerie() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = pendente
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        pedidos.clear()

        assertNull(repo.visto("SERIEAAA"))
        assertEquals(1, chamadas("/up_next/"))
        assertNull(repo.visto("SERIEAAA"))
        assertEquals(1, pedidos.size) // "ainda falta" também fica guardado, por menos tempo
    }

    @Test
    fun upNextDaSerieQueDiscordaOuNaoExisteNaoDaSelo() = runBlocking {
        noHistorico("SERIE1" to "EP1", "SERIE2" to "EP2")
        upNext["EP1"] = vazio
        upNext["SERIE1"] = pendente // a série ainda tem o que ver
        upNext["EP2"] = vazio // SERIE2: rota da série não existe (404)
        val repo = repositorio()
        repo.historico(1)
        assertNull(repo.visto("SERIE1"))
        assertNull(repo.visto("SERIE2"))
    }

    @Test
    fun serieForaDoHistoricoEDaListaNaoFazChamada() = runBlocking {
        val repo = repositorio()
        pedidos.clear()
        assertNull(repo.visto("SERIEOUTRA"))
        assertTrue(pedidos.isEmpty())
    }

    @Test
    fun trocaDeSessaoEsqueceAsSeriesConhecidas() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        val repo = repositorio()
        repo.historico(1)
        sessao.sair()
        sessao.entrarComSenha("outra@example.com", "senha-ficticia")
        pedidos.clear()
        assertNull(repo.visto("SERIEAAA"))
        assertTrue(pedidos.isEmpty())
    }

    @Test
    fun paraNo429EVoltaDepoisDeUmMinuto() = runBlocking {
        noHistorico("SERIE1" to "EP1", "SERIE2" to "EP2", "SERIE3" to "EP3")
        upNext["EP1"] = RespostaHttpCrua(429, ByteArray(0))
        upNext["EP2"] = vazio
        upNext["SERIE2"] = vazio
        upNext["EP3"] = vazio
        upNext["SERIE3"] = vazio
        val repo = repositorio()
        repo.historico(1)
        pedidos.clear()

        assertNull(repo.visto("SERIE1"))
        val depoisDoLimite = chamadas("/up_next/")
        assertNull(repo.visto("SERIE2")) // pausado: nada vai para a rede
        assertEquals(depoisDoLimite, chamadas("/up_next/"))

        agora += 61_000
        assertEquals(Visto.COMPLETO, repo.visto("SERIE2"))
    }

    @Test
    fun noMaximoDuasLeiturasAoMesmoTempo() = runBlocking {
        val series = (1..6).map { "SERIE$it" to "EP$it" }
        noHistorico(*series.toTypedArray())
        series.forEach { (s, e) -> upNext[e] = vazio; upNext[s] = vazio }
        atrasoUpNextMs = 5
        val repo = repositorio()
        repo.historico(1)

        val r = series.map { (s, _) -> async { repo.visto(s) } }.awaitAll()

        assertTrue(r.all { it == Visto.COMPLETO })
        assertTrue("em voo: $maxEmVoo", maxEmVoo in 1..2)
    }

    @Test
    fun logDoSeloNaoTemIdNemCorpo() = runBlocking {
        noHistorico("SERIESECRETA" to "EPSECRETO")
        upNext["EPSECRETO"] = vazio
        upNext["SERIESECRETA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        repo.visto("SERIESECRETA")
        val log = ShadowLog.getLogs().joinToString("\n") { it.msg }
        assertTrue(log, "selo via=up_next upNextEpisodio=vazio upNextSerie=vazio emLancamento=false -> COMPLETO" in log)
        assertTrue("selo lista series=1 painelEpisodio=1" in log)
        listOf("SERIESECRETA", "EPSECRETO", "conta-ficticia", "example.com").forEach { assertFalse(it, it in log) }
    }

    // ---------------------------------------------------------------- aproveitar o que o app já leu


    @Test
    fun todasAsTemporadasCarregadasETerminadasDispensamOUpNext() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        progressoDosEpisodios = todosTerminados
        val repo = repositorio()
        repo.historico(1)
        repo.episodios("SERIEAAA")
        pedidos.clear()

        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        assertEquals(0, chamadas("/up_next/"))
        assertEquals(1, chamadas("/cms/series/")) // só para saber se está em lançamento
    }

    @Test
    fun episodioPorTerminarEmQualquerTemporadaCarregadaNaoDaSeloSemChamada() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        progressoDosEpisodios = """{"data":[{"content_id":"t1-e1","playhead":1,"fully_watched":true}]}"""
        val repo = repositorio()
        repo.historico(1)
        repo.episodios("SERIEAAA")
        pedidos.clear()

        assertNull(repo.visto("SERIEAAA"))
        assertTrue(pedidos.isEmpty())
    }

    @Test
    fun soUmaTemporadaCarregadaNaoBastaEVaiParaOUpNext() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        progressoDosEpisodios = todosTerminados
        upNext["EPAAA"] = pendente
        val repo = repositorio()
        repo.historico(1)
        repo.episodiosDaTemporada("SERIEAAA", 1)
        pedidos.clear()

        assertNull(repo.visto("SERIEAAA"))
        assertEquals(1, chamadas("/up_next/"))
        // Carregando a outra temporada também, o app já sabe: nada de up_next.
        repo.episodiosDaTemporada("SERIEAAA", 2)
        val comTudo = repositorio2(repo)
        assertEquals(1, comTudo)
    }

    /** Sem selo guardado ainda (outra série), com as duas temporadas já lidas. */
    private suspend fun repositorio2(repo: RepositorioCrunchyroll): Int {
        noHistorico("SERIEBBB" to "EPBBB")
        repo.historico(1)
        repo.episodiosDaTemporada("SERIEBBB", 1)
        repo.episodiosDaTemporada("SERIEBBB", 2)
        pedidos.clear()
        repo.visto("SERIEBBB")
        return chamadas("/cms/series/") + chamadas("/up_next/") * 100
    }

    @Test
    fun leituraComTemporadaQueFalhouNaoVale() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        progressoDosEpisodios = todosTerminados
        episodiosFalham = setOf("t2")
        upNext["EPAAA"] = pendente
        val repo = repositorio()
        repo.historico(1)
        assertEquals(2, repo.episodios("SERIEAAA").size) // só a temporada que veio
        pedidos.clear()

        assertNull(repo.visto("SERIEAAA"))
        assertEquals(1, chamadas("/up_next/")) // não confiou na lista incompleta
    }

    // ---------------------------------------------------------------- do item da lista, de graça

    @Test
    fun painelDeSerieDaMinhaListaDaOSeloSemNenhumaChamadaDeVisto() = runBlocking {
        watchlist = """{"data":[{"panel":{"id":"SERIEWL","title":"S","series_metadata":{"is_simulcast":true}},"fully_watched":true}],"total":1}"""
        val repo = repositorio()
        val lista = repo.minhaLista()
        pedidos.clear()

        assertEquals(Visto.EM_DIA, lista.single().visto)
        assertEquals(Visto.EM_DIA, repo.visto("SERIEWL"))
        assertTrue(pedidos.isEmpty())
    }

    // ---------------------------------------------------------------- o selo nunca mente (up_next + progresso)

    @Test
    fun upNextVazioMasEpisodioPuladoNaoDaSelo() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        // Viu o último (t2-e2) pulando t1-e2.
        progressoDosEpisodios = """{"data":[
            {"content_id":"t1-e1","playhead":1,"fully_watched":true},
            {"content_id":"t2-e1","playhead":1,"fully_watched":true},{"content_id":"t2-e2","playhead":1,"fully_watched":true}]}"""
        val repo = repositorio()
        repo.historico(1)
        assertNull(repo.visto("SERIEAAA"))
    }

    @Test
    fun leituraDeTemporadaQueFalhaNaConfirmacaoDeixaNull() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        episodiosFalham = setOf("t2")
        val repo = repositorio()
        repo.historico(1)
        assertNull(repo.visto("SERIEAAA"))
    }

    @Test
    fun confirmacaoLeUmaSerieDeCadaVez() = runBlocking {
        val series = (1..4).map { "SERIE$it" to "EP$it" }
        noHistorico(*series.toTypedArray())
        series.forEach { (s, e) -> upNext[e] = vazio; upNext[s] = vazio }
        atrasoPlayheadsMs = 5
        val repo = repositorio()
        repo.historico(1)
        val r = series.map { (s, _) -> async { repo.visto(s) } }.awaitAll()
        assertTrue(r.all { it == Visto.COMPLETO })
        // O progresso de duas séries nunca é lido ao mesmo tempo (uma temporada por vez dentro de cada).
        assertEquals(1, maxPlayheadsEmVoo)
    }

    @Test
    fun limiteNaConfirmacaoParaTudoENaoGuardaSelo() = runBlocking {
        noHistorico("SERIE1" to "EP1", "SERIE2" to "EP2")
        upNext["EP1"] = vazio; upNext["SERIE1"] = vazio
        upNext["EP2"] = vazio; upNext["SERIE2"] = vazio
        episodios429 = setOf("t2")
        val repo = repositorio()
        repo.historico(1)
        pedidos.clear()
        assertNull(repo.visto("SERIE1"))
        val depois = pedidos.size
        assertNull(repo.visto("SERIE2")) // pausado: nada vai para a rede
        assertEquals(depois, pedidos.size)
        // Passada a pausa e sem o limite, a série é confirmada (nada de "terminada" guardado do 429).
        episodios429 = emptySet()
        agora += 61_000
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
    }

    @Test
    fun seloConfirmadoFicaGuardadoPorMaisTempoSemLerOProgressoDeNovo() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        pedidos.clear()
        agora += 11 * 60_000 // além dos 10 min do cache comum
        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        assertEquals(0, chamadas("/up_next/"))
        assertEquals(0, chamadas("/playheads"))
    }

    @Test
    fun episodioNovoDerrubaOSeloConfirmado() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        // Saiu um episódio novo: a série passa a ter 3 por temporada e o up_next já não está vazio.
        totalPorTemporada = 3
        upNext["EPAAA"] = pendente
        agora += 11 * 60_000
        assertNull(repo.visto("SERIEAAA"))
    }

    @Test
    fun naoDaParaConferirSeSeloGuardadoEntaoNaoAfirma() = runBlocking {
        noHistorico("SERIEAAA" to "EPAAA")
        upNext["EPAAA"] = vazio
        upNext["SERIEAAA"] = vazio
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIEAAA"))
        agora += 11 * 60_000
        sessao.sair() // sem sessão, a conferência do total de episódios não é possível
        assertNull(repo.visto("SERIEAAA"))
    }

    // ---------------------------------------------------------------- 2ª passada de revisão: selo guardado

    private fun duasSeriesCompletas(n: Int = 1) = (1..n).map { "SERIE$it" to "EP$it" }.also { series ->
        noHistorico(*series.toTypedArray())
        series.forEach { (s, e) -> upNext[e] = vazio; upNext[s] = vazio }
    }

    @Test
    fun limiteNaConferenciaDoSeloGuardadoLigaAPausaENaoAfirma() = runBlocking {
        duasSeriesCompletas(2)
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
        assertEquals(Visto.COMPLETO, repo.visto("SERIE2"))
        agora += 11 * 60_000 // o total guardado precisa ser conferido de novo
        temporadas429 = true
        pedidos.clear()

        assertNull(repo.visto("SERIE1"))
        val depois = pedidos.size
        assertNull(repo.visto("SERIE2")) // pausado por 60 s: nada vai para a rede
        assertEquals(depois, pedidos.size)
        temporadas429 = false
        agora += 61_000
        assertEquals(Visto.COMPLETO, repo.visto("SERIE2"))
    }

    @Test
    fun conferenciaDoSeloGuardadoRespeitaOLimiteDeDuasLeituras() = runBlocking {
        val series = duasSeriesCompletas(6)
        val repo = repositorio()
        repo.historico(1)
        series.forEach { assertEquals(Visto.COMPLETO, repo.visto(it.first)) }
        agora += 11 * 60_000
        atrasoTemporadasMs = 5
        maxTemporadasEmVoo = 0

        val r = series.map { (s, _) -> async { repo.visto(s) } }.awaitAll()

        assertTrue(r.all { it == Visto.COMPLETO })
        assertTrue("em voo: $maxTemporadasEmVoo", maxTemporadasEmVoo <= 2)
    }

    @Test
    fun totalZeroOuAusenteNaoSeguraOSeloPorUmaHora() = runBlocking {
        duasSeriesCompletas(1)
        totalPorTemporada = 0
        val repo = repositorio()
        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
        // Saiu episódio novo, mas a API não informa o total: 0 == 0 não pode manter o selo além do cache comum.
        upNext["EP1"] = pendente
        agora += 11 * 60_000
        assertNull(repo.visto("SERIE1"))
    }

    @Test
    fun especialSemNumeroNaoImpedeOSeloNemContaParaCompleto() = runBlocking {
        duasSeriesCompletas(1)
        especialSemNumero = true // progressoDosEpisodios não traz o especial: não terminado
        val repo = repositorio()
        repo.historico(1)

        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
    }

    @Test
    fun temporadaQueNaoCarregouImpedeOSeloMesmoComEspecial() = runBlocking {
        duasSeriesCompletas(1)
        especialSemNumero = true
        episodiosFalham = setOf("t2")
        val repo = repositorio()
        repo.historico(1)

        assertNull(repo.visto("SERIE1"))
    }

    @Test
    fun confirmacoesCompletasPorHoraTemTeto() = runBlocking {
        val series = duasSeriesCompletas(MAX_CONFIRMACOES_VISTO + 5)
        val repo = repositorio()
        repo.historico(1)

        val r = series.map { repo.visto(it.first) }

        assertEquals(MAX_CONFIRMACOES_VISTO, r.count { it == Visto.COMPLETO })
        assertEquals(5, r.count { it == null })
        pedidos.clear()
        assertNull(repo.visto(series.last().first)) // acima do teto: nada vai para a rede
        assertTrue(pedidos.isEmpty())
        agora += 61 * 60_000
        assertEquals(Visto.COMPLETO, repo.visto(series.last().first)) // a janela de 1 h renovou
    }

    /** Quem sai da tela cancela: com 2 lugares, só cancelar 3 (2 em voo e 1 na fila) prova que nenhum vazou. */
    @Test
    fun cartoesQueSairamDaTelaCancelamEDevolvemOsDoisLugares() = runBlocking {
        duasSeriesCompletas(4)
        atrasoUpNextMs = 60_000
        val repo = repositorio()
        repo.historico(1)
        val saindo = (1..3).map { n -> async { repo.visto("SERIE$n") } }
        while (emVoo < 2) kotlinx.coroutines.yield() // os 2 lugares ocupados, o terceiro cartão na fila
        saindo.forEach { it.cancel() }
        saindo.forEach { it.join() }
        assertTrue(saindo.all { it.isCancelled })
        assertEquals(0, emVoo) // as leituras em voo pararam
        val pedidosAoSair = pedidos.size
        atrasoUpNextMs = 0

        // Se um lugar tivesse vazado, estes dois (que cabem nos 2 lugares) esperariam para sempre.
        val novos = kotlinx.coroutines.withTimeout(10_000) {
            listOf(async { repo.visto("SERIE4") }, async { repo.visto("SERIE1") }).awaitAll()
        }

        assertEquals(listOf(Visto.COMPLETO, Visto.COMPLETO), novos)
        // O cartão que estava na fila não foi atendido depois de cancelado: o que saiu antes não se repete.
        assertTrue(pedidos.size > pedidosAoSair)
    }

    @Test
    fun cartaoCanceladoNaConfirmacaoDevolveOLugarDaConfirmacao() = runBlocking {
        duasSeriesCompletas(3)
        atrasoPlayheadsMs = 60_000
        val repo = repositorio()
        repo.historico(1)
        val saindo = (1..2).map { n -> async { repo.visto("SERIE$n") } }
        while (playheadsEmVoo < 1) kotlinx.coroutines.yield() // um lê o progresso, o outro espera a vez
        saindo.forEach { it.cancel() }
        saindo.forEach { it.join() }
        assertEquals(0, playheadsEmVoo)
        atrasoPlayheadsMs = 0

        val novo = kotlinx.coroutines.withTimeout(10_000) { repo.visto("SERIE3") }

        assertEquals(Visto.COMPLETO, novo)
    }

    @Test
    fun retomadaUsaONumeroDaTemporadaDaListaNormalizadaQuandoEstaEmCache() = runBlocking {
        displayDaT2 = 5
        historico = """{"data":[{"panel":{"id":"EPAAA","title":"x","episode_metadata":{"series_id":"SERIEAAA","season_id":"t2","season_number":2,"episode_number":2,"duration_ms":1440000}},"playhead":10,"fully_watched":false}],"total":1}"""
        val repo = repositorio()
        repo.temporadas("SERIEAAA") // a lista normalizada entra no cache
        pedidos.clear()

        assertEquals(5, repo.retomada("SERIEAAA")?.temporada)
        assertEquals(0, chamadas("/seasons"))
    }
}
