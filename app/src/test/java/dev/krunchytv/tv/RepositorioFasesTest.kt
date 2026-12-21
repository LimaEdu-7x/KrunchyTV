package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.Classificacao
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.PerfisCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

/** Fases F2 a F6 do contrato: respostas gravadas no transporte do repositório real. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioFasesTest {

    private val escopoTeste = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun cancelarVerificacoesDoTeste() { escopoTeste.cancel() }

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String) = RespostaHttpCrua(200, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private class TransporteGravado : TransporteHttp {
        val respostas = ArrayDeque<RespostaHttpCrua>()
        val pedidos = mutableListOf<RequisicaoHttp>()

        /** Portões por índice de pedido: o teste solta quando quiser. */
        val portoes = mutableMapOf<Int, kotlinx.coroutines.CompletableDeferred<Unit>>()

        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            val indice = pedidos.size
            pedidos += requisicao
            check(respostas.isNotEmpty()) { "Sem resposta gravada para ${requisicao.metodo} ${requisicao.url.substringBefore('?')}" }
            val resposta = respostas.removeFirst()
            // Portão depois de consumir: prende a coroutine antes de ela usar o resultado.
            portoes[indice]?.await()
            return resposta
        }
    }

    private val transporte = TransporteGravado()
    private var agora = 1_000_000L
    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(
            ArmazenamentoMemoria(),
            AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        ),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun repositorio(tamanhoPagina: Int = 100) =
        RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao, tamanhoPagina = tamanhoPagina,
            escopoDeVerificacaoDublados = escopoTeste,
        )

    // ---------------------------------------------------------------- F2

    @Test
    fun recomendacoesTrazemAnimes() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/recomendacoes.json")

        val lista = repositorio().recomendacoes()

        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.id })
        assertTrue(transporte.pedidos.any { it.url.contains("/recommendations") })
    }

    @Test
    fun recomendacoesVaziaUsaSimilarToDoHistorico() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/recomendacoes_vazias.json")
        transporte.respostas += json("catalogo/watch_history.json")
        transporte.respostas += json("catalogo/similar_to.json")

        val lista = repositorio().recomendacoes()

        assertEquals(listOf("serie-4"), lista.map { it.id })
        assertTrue(transporte.pedidos.any { it.url.contains("/similar_to/serie-1") })
    }

    @Test
    fun recomendacoesUsaHistoricoLeveSemBaixarSerie() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("catalogo/watch_history_parent.json")
        transporte.respostas += json("catalogo/similar_to.json")

        val lista = repositorio().recomendacoes()

        assertEquals(listOf("serie-4"), lista.map { it.id })
        assertTrue(transporte.pedidos.any { it.url.contains("/watch-history?page_size=1") })
        assertTrue(transporte.pedidos.none { it.url.contains("/cms/series/") })
    }

    @Test
    fun relacionadosUsaSimilarTo() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/similar_to.json")

        val lista = repositorio().relacionados("serie-1", "action")

        assertEquals(listOf("serie-4"), lista.map { it.id })
        assertTrue(transporte.pedidos.any { it.url.contains("/similar_to/serie-1") })
        assertTrue(transporte.pedidos.none { it.url.contains("categories=action") })
    }

    @Test
    fun relacionadosUsaGeneroQuandoSimilarToVemVazio() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
        transporte.respostas += json("catalogo/browse.json")

        val lista = repositorio().relacionados("serie-1", "action")

        assertTrue(lista.none { it.id == "serie-1" })
        assertTrue(transporte.pedidos.any { it.url.contains("/similar_to/serie-1") })
        assertTrue(transporte.pedidos.any { it.url.contains("categories=action") })
    }

    @Test
    fun relacionadosUsaGeneroQuandoSimilarToFalha() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("catalogo/browse.json")

        val lista = repositorio().relacionados("serie-1", "action")

        assertTrue(lista.none { it.id == "serie-1" })
        assertTrue(transporte.pedidos.any { it.url.contains("/similar_to/serie-1") })
        assertTrue(transporte.pedidos.any { it.url.contains("categories=action") })
    }

    @Test
    fun relacionadosNaoRepeteBrowseSeSimilarToDa429() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(429, ByteArray(0), retryAfterSeg = 300)

        val erro = runCatching { repositorio().relacionados("serie-1", "action") }.exceptionOrNull()

        assertTrue(erro is ErroDados && erro.status == 429)
        assertTrue(transporte.pedidos.none { it.url.contains("categories=action") })
    }

    @Test
    fun relacionadosSemGeneroNaoMontaCategoriesVazio() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray())

        assertTrue(repositorio().relacionados("serie-1", "").isEmpty())
        assertTrue(transporte.pedidos.none { it.url.contains("categories=") })
    }

    @Test
    fun recomendacoesRepassaSessaoSemTentarHistorico() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(403, ByteArray(0))

        val erro = runCatching { repositorio().recomendacoes() }.exceptionOrNull()

        assertEquals(CodigoErro.SESSAO, (erro as ErroDados).codigo)
        assertTrue(transporte.pedidos.none { it.url.contains("/watch-history") })
    }

    @Test
    fun recomendacoesVaziaSemHistoricoDevolveVazia() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/recomendacoes_vazias.json")
        transporte.respostas += json("catalogo/watch_history_vazio.json")

        assertTrue(repositorio().recomendacoes().isEmpty())
    }

    @Test
    fun recomendacoesComErroPropagaQuandoNaoHaReserva() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("catalogo/watch_history_vazio.json")

        val erro = runCatching { repositorio().recomendacoes() }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    // ---------------------------------------------------------------- F3

    @Test
    fun avaliacaoDaSerieLeMediaTotalEMinhaNota() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/avaliacao_serie.json")

        val nota = repositorio().avaliacao("serie-1")!!

        assertEquals(4.2, nota.media, 0.001)
        assertEquals(500, nota.total)
        assertEquals("5s", nota.minhaNota)
    }

    @Test
    fun avaliacoesReabertasVemDoCache() = runBlocking {
        entrar()
        val repo = repositorio()
        transporte.respostas += json("catalogo/avaliacao_serie.json")
        transporte.respostas += json("catalogo/avaliacao_episodio.json")
        val serie = repo.avaliacao("serie-1")
        val episodio = repo.avaliacaoEpisodio("ep-1")
        val pedidos = transporte.pedidos.size

        assertEquals(serie, repo.avaliacao("serie-1"))
        assertEquals(episodio, repo.avaliacaoEpisodio("ep-1"))
        assertEquals(pedidos, transporte.pedidos.size)
    }

    @Test
    fun avaliacaoDaSerieSemDadosViraNull() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())

        assertNull(repositorio().avaliacao("serie-1"))
    }

    @Test
    fun avaliacaoDaSeriePropagaErro() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val erro = runCatching { repositorio().avaliacao("serie-1") }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    @Test
    fun avaliacaoDoEpisodioLeCurtidas() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/avaliacao_episodio.json")

        val nota = repositorio().avaliacaoEpisodio("ep-1")!!

        assertEquals(120, nota.curtidas)
        assertEquals(3, nota.descurtidas)
        assertEquals(123, nota.total)
        assertTrue(
            transporte.pedidos.last().url.contains("/content-reviews/v3/user/conta-ficticia/rating/episode/ep-1"),
        )
    }

    @Test
    fun avaliacaoDoEpisodioLeFormatoRealComUnidadeK() = runBlocking {
        entrar()
        // Formato do EpisodeRating da Crunchyroll (crunchyroll-rs media/anime/episode.rs,
        // Episode::rating; rota citada em docs/pesquisa/rotas-f2-f7.md:98).
        transporte.respostas += json("catalogo/avaliacao_episodio_real.json")

        val nota = repositorio().avaliacaoEpisodio("ep-1")!!

        assertEquals(1_700, nota.curtidas) // "1.7" com unit "K"
        assertEquals(38, nota.descurtidas)
        assertEquals(1_738, nota.total)
    }

    @Test
    fun cadaEpisodioTemOsPropriosNumeros() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/avaliacao_episodio_real.json")
        transporte.respostas += json("catalogo/avaliacao_episodio_real2.json")
        val repo = repositorio()

        val primeiro = repo.avaliacaoEpisodio("ep-1")!!
        val segundo = repo.avaliacaoEpisodio("ep-2")!!

        assertEquals(1_738, primeiro.total)
        assertEquals(853, segundo.total)
        assertEquals(842, segundo.curtidas)
        assertTrue(
            transporte.pedidos.last().url.endsWith("/rating/episode/ep-2"),
        )
    }

    @Test
    fun avaliacaoDoEpisodioComCurtidasZeradasAindaDevolveTotal() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"up":{"displayed":"","unit":""},"down":{"displayed":"","unit":""},"total":0}""".toByteArray(),
        )

        val nota = repositorio().avaliacaoEpisodio("ep-1")!!

        assertEquals(0, nota.curtidas)
        assertEquals(0, nota.descurtidas)
        assertEquals(0, nota.total)
    }

    @Test
    fun avaliacaoDoEpisodioSemDadosViraNull() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())

        assertNull(repositorio().avaliacaoEpisodio("ep-1"))
    }

    @Test
    fun avaliacaoDoEpisodioPropagaErro() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val erro = runCatching { repositorio().avaliacaoEpisodio("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    @Test
    fun episodiosTrazemSinopseDaDescricao() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas.json")
        transporte.respostas += json("catalogo/episodios.json")
        transporte.respostas += json("catalogo/playheads.json")

        assertEquals("Sinopse do episódio.", repositorio().episodios("serie-1").single().sinopse)
    }

    // ---------------------------------------------------------------- F4

    @Test
    fun criarListaDevolveOId() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray()) // conta as listas antes
        transporte.respostas += json("catalogo/lista_criada.json")

        assertEquals("lista-nova", repositorio().criarLista("Nova"))

        val pedido = transporte.pedidos.last()
        assertEquals("POST", pedido.metodo)
        assertTrue(pedido.url.contains("/custom-lists?locale=pt-BR"))
        assertTrue(String(pedido.corpo!!).contains("\"title\":\"Nova\""))
    }

    @Test
    fun criarListaSemIdViraRespostaInvalida() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray()) // a releitura também não acha lista nova

        val erro = runCatching { repositorio().criarLista("Nova") }.exceptionOrNull()

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
    }

    @Test
    fun criarListaComErroPropaga() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val erro = runCatching { repositorio().criarLista("Nova") }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    @Test
    fun renomearAdicionarEApagarUsamAsRotas() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // renomear
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray()) // lê a lista antes de adicionar
        repeat(2) { transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) } // adicionar, apagar
        val repositorio = repositorio()

        repositorio.renomearLista("lista-1", "Novo nome")
        repositorio.adicionarNaLista("lista-1", "serie-1")
        repositorio.apagarLista("lista-1")

        val (renomear, adicionar, apagar) = transporte.pedidos.filter { it.metodo != "GET" }.takeLast(3)
        assertEquals("PATCH", renomear.metodo)
        assertTrue(renomear.url.contains("/custom-lists/lista-1?locale=pt-BR"))
        assertEquals("POST", adicionar.metodo)
        assertTrue(String(adicionar.corpo!!).contains("\"content_id\":\"serie-1\""))
        assertEquals("DELETE", apagar.metodo)
        assertTrue(apagar.url.contains("/custom-lists/lista-1?locale=pt-BR"))
    }

    @Test
    fun removerDaListaApagaPelaEntrada() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/custom_list_itens.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio().removerDaLista("lista-1", "serie-2")

        val pedido = transporte.pedidos.last()
        assertEquals("DELETE", pedido.metodo)
        assertTrue(pedido.url.contains("/custom-lists/lista-1/entrada-1?locale=pt-BR"))
    }

    @Test
    fun removerDaListaPaginaAteAchar() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"data":[{"id":"e1","panel":{"id":"serie-8"}},{"id":"e2","panel":{"id":"serie-9"}}]}""".toByteArray(),
        )
        transporte.respostas += json("catalogo/custom_list_itens.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio(tamanhoPagina = 2).removerDaLista("lista-1", "serie-2")

        val consultas = transporte.pedidos.filter { it.metodo == "GET" && it.url.contains("/custom-lists/lista-1") }
        assertEquals(2, consultas.size)
        assertTrue(consultas[0].url.contains("page=1"))
        assertTrue(consultas[1].url.contains("page=2"))
        assertTrue(transporte.pedidos.last().url.contains("/custom-lists/lista-1/entrada-1"))
    }

    @Test
    fun removerDaListaComparaOSeriesIdDoPainel() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"data":[{"id":"e9","panel":{"id":"ep-9","episode_metadata":{"series_id":"serie-2"}}}]}""".toByteArray(),
        )
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio().removerDaLista("lista-1", "serie-2")

        assertTrue(transporte.pedidos.last().url.contains("/custom-lists/lista-1/e9"))
    }

    @Test
    fun removerDaListaSemOAnimeJaEstaRemovido() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/custom_list_itens.json")

        repositorio().removerDaLista("lista-1", "serie-9")

        assertTrue(transporte.pedidos.none { it.metodo == "DELETE" })
    }

    @Test
    fun limparHistoricoApagaOWatchHistory() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio().limparHistorico()

        val pedido = transporte.pedidos.last()
        assertEquals("DELETE", pedido.metodo)
        assertTrue(pedido.url.endsWith("/content/v2/conta-ficticia/watch-history?locale=pt-BR"))
    }

    // ---------------------------------------------------------------- F5

    private fun perfis() = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)

    @Test
    fun senhaErradaNaoRenovaTokenENaoRepete() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))
        val senha = "errada".toCharArray()
        val antes = transporte.pedidos.size

        val erro = runCatching {
            perfis().definirClassificacao("perfil-1", Classificacao.M2, senha)
        }.exceptionOrNull()

        assertEquals(CodigoErro.LOGIN_INVALIDO, (erro as ErroDados).codigo)
        assertEquals(1, transporte.pedidos.size - antes) // só o PATCH, sem renovar token
        assertEquals(1, transporte.pedidos.drop(antes).count { it.metodo == "PATCH" })
        assertTrue(senha.all { it == '\u0000' })
    }

    @Test
    fun senhaErrada403TambemViraLoginInvalido() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(403, ByteArray(0))

        val erro = runCatching {
            perfis().definirClassificacao("perfil-1", Classificacao.M2, "x".toCharArray())
        }.exceptionOrNull()

        assertEquals(CodigoErro.LOGIN_INVALIDO, (erro as ErroDados).codigo)
    }

    @Test
    fun dispositivosListamComUltimoUsoEmMs() = runBlocking {
        entrar()
        transporte.respostas += json("auth/dispositivos.json")

        val lista = perfis().dispositivos()

        assertEquals(listOf("aparelho-tv", "aparelho-celular"), lista.map { it.id })
        assertEquals("TV da sala", lista.first().nome)
        assertTrue(lista.first().atual)
        assertEquals(
            java.time.OffsetDateTime.parse("2026-12-10T18:00:00Z").toInstant().toEpochMilli(),
            lista.first().ultimoUsoMs,
        )
    }

    @Test
    fun dispositivosVazioDevolveListaVazia() = runBlocking {
        entrar()
        transporte.respostas += json("auth/dispositivos_vazio.json")

        assertTrue(perfis().dispositivos().isEmpty())
    }

    @Test
    fun desativarOProprioAparelhoDaSessaoERecusadoSemRede() = runBlocking {
        entrar()
        val antes = transporte.pedidos.size

        val erro = runCatching { perfis().desativarDispositivo("aparelho-ficticio") }.exceptionOrNull()

        assertEquals(CodigoErro.DISPOSITIVO_ATUAL, (erro as ErroDados).codigo)
        assertEquals(antes, transporte.pedidos.size)
    }

    @Test
    fun desativarDispositivoAtualERecusado() = runBlocking {
        entrar()
        transporte.respostas += json("auth/dispositivos.json")

        val erro = runCatching { perfis().desativarDispositivo("aparelho-tv") }.exceptionOrNull()

        assertEquals(CodigoErro.DISPOSITIVO_ATUAL, (erro as ErroDados).codigo)
        assertTrue(transporte.pedidos.none { it.metodo == "POST" && it.url.contains("/deactivate") })
    }

    @Test
    fun desativarOutroDispositivoPosta() = runBlocking {
        entrar()
        transporte.respostas += json("auth/dispositivos.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        perfis().desativarDispositivo("aparelho-celular")

        val pedido = transporte.pedidos.last()
        assertEquals("POST", pedido.metodo)
        assertTrue(pedido.url.endsWith("/accounts/v1/conta-ficticia/devices/aparelho-celular/deactivate"))
    }

    @Test
    fun definirClassificacaoZeraASenha() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        val senha = "segredo".toCharArray()

        perfis().definirClassificacao("perfil-1", Classificacao.M3, senha)

        assertTrue(senha.all { it == '\u0000' })
        val pedido = transporte.pedidos.last()
        assertEquals("PATCH", pedido.metodo)
        assertTrue(pedido.url.contains("/accounts/v1/me/multiprofile/perfil-1"))
        val corpo = JSONObject(String(pedido.corpo!!))
        assertEquals("M3", corpo.getString("maturity_rating"))
        assertEquals("segredo", corpo.getString("password"))
    }

    @Test
    fun definirClassificacaoComErroPropagaEZeraASenha() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        val senha = "segredo".toCharArray()

        val erro = runCatching {
            perfis().definirClassificacao("perfil-1", Classificacao.M2, senha)
        }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
        assertTrue(senha.all { it == '\u0000' })
    }

    // ---------------------------------------------------------------- F6

    @Test
    fun calendarioFiltraAJanelaEMontaOLancamento() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/calendario.json")
        val inicio = java.time.OffsetDateTime.parse("2026-12-10T00:00:00Z").toInstant().toEpochMilli()
        val fim = java.time.OffsetDateTime.parse("2026-12-12T00:00:00Z").toInstant().toEpochMilli()

        val lancamentos = repositorio().calendario(inicio, fim)

        val item = lancamentos.single()
        assertEquals("ep-cal-1", item.episodioId)
        assertEquals("serie-1", item.animeId)
        assertEquals("Anime Fictício", item.animeTitulo)
        assertEquals(1, item.temporada)
        assertEquals(1, item.numero)
        assertEquals(
            java.time.OffsetDateTime.parse("2026-12-11T10:00:00Z").toInstant().toEpochMilli(),
            item.dataHoraMs,
        )
        assertEquals("https://static.crunchyroll.com/assets/ep/cal-1.jpg", item.miniatura)
        val pedido = transporte.pedidos.last()
        assertTrue(pedido.url.contains("type=episode"))
        assertTrue(pedido.url.contains("from_date=$inicio"))
        assertTrue(pedido.url.contains("to_date=$fim"))
    }

    @Test
    fun calendarioPaginaEConverteEpochEmSegundos() = runBlocking {
        entrar()
        val segundos = java.time.OffsetDateTime.parse("2026-12-11T10:00:00Z").toEpochSecond()
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"data":[
              {"id":"ep-a","episode_air_date":"2026-12-11T10:00:00Z","series_id":"serie-1"},
              {"id":"ep-b","episode_air_date":$segundos,"series_id":"serie-2"}
            ],"total":3}""".toByteArray(),
        )
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"data":[{"id":"ep-c","episode_air_date":"2026-12-11T12:00:00Z","series_id":"serie-3"}],"total":3}"""
                .toByteArray(),
        )
        val inicio = java.time.OffsetDateTime.parse("2026-12-11T00:00:00Z").toInstant().toEpochMilli()
        val fim = java.time.OffsetDateTime.parse("2026-12-12T00:00:00Z").toInstant().toEpochMilli()

        val lista = repositorio(tamanhoPagina = 2).calendario(inicio, fim)

        assertEquals(3, lista.size)
        assertEquals(segundos * 1000, lista.first { it.episodioId == "ep-b" }.dataHoraMs)
        val paginas = transporte.pedidos.filter { it.url.contains("type=episode") }
        assertEquals(2, paginas.size)
        assertTrue(paginas[0].url.contains("start=0"))
        assertTrue(paginas[1].url.contains("start=2"))
    }

    @Test
    fun calendarioVazioDevolveListaVazia() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray())

        assertTrue(repositorio().calendario(0, Long.MAX_VALUE).isEmpty())
    }

    @Test
    fun calendarioComErroPropaga() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val erro = runCatching { repositorio().calendario(0, Long.MAX_VALUE) }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    // ---------------------------------------------------------------- cache

    @Test
    fun cacheEvitaRepetirChamadasEExpira() = runBlocking {
        entrar()
        var agora = 0L
        transporte.respostas += json("auth/categorias_repetidas.json")
        transporte.respostas += json("auth/categorias_repetidas.json")
        val repo = RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao),
            sessao,
            validadeCacheMs = 1_000,
            relogio = { agora },
            escopoDeVerificacaoDublados = escopoTeste,
        )

        repo.generos()
        repo.generos()
        assertEquals(1, transporte.pedidos.count { it.url.contains("/discover/categories") })

        agora = 1_001
        repo.generos()
        assertEquals(2, transporte.pedidos.count { it.url.contains("/discover/categories") })
    }

    @Test
    fun cacheDoInicioEvitaRepetirAsFileiras() = runBlocking {
        entrar()
        repeat(5) { transporte.respostas += json("catalogo/browse.json") }
        val repo = repositorio()

        repo.fileirasInicio()
        repo.fileirasInicio()

        assertEquals(5, transporte.pedidos.count { it.url.contains("/discover/browse") })
    }

    @Test
    fun alternarMinhaListaInvalidaOCache() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += json("catalogo/objetos_series.json")
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += json("catalogo/objetos_series.json")
        val repo = repositorio()

        repo.minhaLista()
        repo.alternarMinhaLista("serie-1")
        repo.minhaLista()

        assertEquals(2, transporte.pedidos.count { it.url.contains("/objects/") })
    }

    @Test
    fun trocaDePerfilLimpaOCache() = runBlocking {
        entrar()
        transporte.respostas += json("auth/categorias_repetidas.json")
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += json("auth/categorias_repetidas.json")
        val repo = repositorio()

        repo.generos()
        sessao.trocarPerfil("outro-perfil")
        repo.generos()

        assertEquals(2, transporte.pedidos.count { it.url.contains("/discover/categories") })
    }

    @Test
    fun requisicaoEmVooDoPerfilANaoApareceEmB() = runBlocking {
        entrar()
        val portaoA = kotlinx.coroutines.CompletableDeferred<Unit>()
        transporte.portoes[1] = portaoA // 0 foi o token do entrar; 1 é a 1ª chamada do repositório
        transporte.respostas += RespostaHttpCrua(200, """{"data":[{"id":"acao","title":"Ação"}]}""".toByteArray())
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += RespostaHttpCrua(200, """{"data":[{"id":"drama","title":"Drama"}]}""".toByteArray())
        val repo = repositorio()

        val emVoo = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { repo.generos() }
        sessao.trocarPerfil("perfil-b")
        repo.generos()
        portaoA.complete(Unit)
        emVoo.join()

        assertEquals("Drama", repo.generos().single().nome)
    }

    @Test
    fun logoutELoginDeOutraContaLimpamOCache() = runBlocking {
        entrar()
        transporte.respostas += json("auth/categorias_repetidas.json")
        transporte.respostas += json("auth/token_outra_conta.json")
        transporte.respostas += json("auth/categorias_repetidas.json")
        val repo = repositorio()

        repo.generos()
        sessao.sair()
        sessao.entrarComSenha("outra@example.com", "senha-ficticia")
        repo.generos()

        assertEquals(2, transporte.pedidos.count { it.url.contains("/discover/categories") })
    }

    // ---------------------------------------------------------------- AJ1

    @Test
    fun marcarAssistidoGravaPlayheadNoFim() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/cms_episodio_duracao.json")
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())

        repositorio().marcarAssistido("ep-1")

        val pedido = transporte.pedidos.last()
        assertEquals("POST", pedido.metodo)
        assertTrue(pedido.url.endsWith("/content/v2/conta-ficticia/playheads"))
        val corpo = JSONObject(String(pedido.corpo!!))
        assertEquals("ep-1", corpo.getString("content_id"))
        assertEquals(1440, corpo.getInt("playhead"))
    }

    @Test
    fun marcarAssistidoComErroPropaga() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val erro = runCatching { repositorio().marcarAssistido("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.SERVIDOR, (erro as ErroDados).codigo)
    }

    @Test
    fun marcarAssistidoSemDuracaoNaoGrava() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"data":[{"id":"ep-1"}]}""".toByteArray())

        val erro = runCatching { repositorio().marcarAssistido("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
        assertTrue(transporte.pedidos.none { it.url.contains("/playheads") })
    }
}
