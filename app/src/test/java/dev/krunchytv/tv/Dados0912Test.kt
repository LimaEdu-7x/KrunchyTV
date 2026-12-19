package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.Visto
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Dados0912Test {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private fun sessao(transporte: TransporteHttp): SessaoCrunchyroll {
        val armazenamento = ArmazenamentoMemoria()
        val cripto = AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))
        val s = SessaoCrunchyroll(
            transporte,
            SessaoSegura(armazenamento, cripto),
            "credencial-ficticia",
            "aparelho-ficticio",
            userAgent = "Teste/1.0",
        )
        runBlocking { s.entrarComSenha("teste@example.com", "segredo") }
        return s
    }

    @Test
    fun seloConfirmadoApareceNoCartaoDoHistoricoEDaBuscaSemRedeExtra() = runBlocking {
        val pedidos = mutableListOf<String>()
        var totalEps = 2
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                return@TransporteHttp RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            }
            pedidos += r.url
            when {
                r.url.contains("/watch-history") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP2","playhead":1440,"fully_watched":true,"panel":{"id":"EP2","title":"Ep 2","episode_metadata":{"series_id":"SERIE1","series_title":"Fluffy Paradise"}}}]}""".toByteArray(),
                )
                r.url.contains("/objects/") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE1","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                r.url.contains("/cms/series/SERIE1/seasons") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"T1","season_number":1,"number_of_episodes":$totalEps}]}""".toByteArray(),
                )
                r.url.contains("/cms/seasons/T1/episodes") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP1","episode_number":1,"season_number":1,"duration_ms":1440000,"episode_air_date":"2024-01-01"},{"id":"EP2","episode_number":2,"season_number":1,"duration_ms":1440000,"episode_air_date":"2024-01-08"}],"total":2}""".toByteArray(),
                )
                r.url.contains("/playheads") && r.metodo == "POST" -> RespostaHttpCrua(200, "{}".toByteArray())
                r.url.contains("/playheads?") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"content_id":"EP1","playhead":1440,"fully_watched":true},{"content_id":"EP2","playhead":1440,"fully_watched":true}]}""".toByteArray(),
                )
                r.url.contains("/cms/series/SERIE1") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE1","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                r.url.contains("/discover/search") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"type":"series","items":[{"id":"SERIE1","type":"series","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}]}""".toByteArray(),
                )
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        // Carrega histórico (painel de episódio -> ainda sem selo) e confirma selo como na página do anime.
        assertNull(repo.historico(1).single().visto)
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))

        // Nova leitura de histórico, busca e visto() usam o selo confirmado em cache sem rede extra.
        pedidos.clear()
        assertEquals(Visto.COMPLETO, repo.historico(1).single().visto)
        assertEquals(Visto.COMPLETO, repo.buscar("Fluffy").single().visto)
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
        assertTrue(
            "não deve chamar temporadas/playheads com selo e temporadas em cache: $pedidos",
            pedidos.none { it.contains("/seasons") || it.contains("/playheads") },
        )
    }

    @Test
    fun seloFuncionaQuandoProgressoJaFoiLidoNaPaginaDoAnime() = runBlocking {
        val pedidos = mutableListOf<String>()
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                return@TransporteHttp RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            }
            pedidos += r.url
            when {
                r.url.contains("/cms/series/SERIE1/seasons") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"T1","season_number":1,"number_of_episodes":1}]}""".toByteArray(),
                )
                r.url.contains("/cms/seasons/T1/episodes") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP1","episode_number":1,"season_number":1,"duration_ms":1440000,"episode_air_date":"2024-01-01"}],"total":1}""".toByteArray(),
                )
                r.url.contains("/playheads") && r.metodo == "POST" -> RespostaHttpCrua(200, "{}".toByteArray())
                r.url.contains("/playheads?") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"content_id":"EP1","playhead":1440,"fully_watched":true}]}""".toByteArray(),
                )
                r.url.contains("/cms/series/SERIE1") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE1","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        // Sem passar por Minha área antes: abriu a série direto (ex.: pela Busca).
        repo.episodios("SERIE1")
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))

        pedidos.clear()
        assertNull(repo.visto("SERIE_DESCONHECIDA"))
        assertTrue(pedidos.isEmpty())
    }

    @Test
    fun historicoEpisodiosTrazEpisodiosPaginadosComProgressoEData() = runBlocking {
        val pedidos = mutableListOf<String>()
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                return@TransporteHttp RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            }
            pedidos += r.url
            when {
                r.url.contains("/watch-history") && r.url.contains("page=1") -> RespostaHttpCrua(
                    200,
                    """{"data":[
                        {"id":"EP2","playhead":9999,"fully_watched":false,"date_played":"2026-12-18T12:00:00Z","panel":{"id":"EP2","title":"Segundo","description":"Sinopse 2","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":2,"episode_number":5,"duration_ms":1440000,"episode_air_date":"2026-12-10"}}},
                        {"id":"EP1","playhead":600,"fully_watched":false,"date_played":"2026-12-17T10:00:00Z","panel":{"id":"EP1","title":"Primeiro","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":4,"duration_ms":1440000}}}
                    ]}""".toByteArray(),
                )
                r.url.contains("/watch-history") && r.url.contains("page=2") -> RespostaHttpCrua(
                    200,
                    """{"data":[
                        {"id":"EP3","playhead":1200,"fully_watched":true,"date_played":"2026-12-16T08:00:00Z","panel":{"id":"EP3","title":"Outro","episode_metadata":{"series_id":"SERIE2","series_title":"Anime 2","season_number":1,"episode_number":1,"duration_ms":1200000}}}
                    ]}""".toByteArray(),
                )
                r.url.contains("/objects/") -> RespostaHttpCrua(
                    200,
                    """{"data":[
                        {"id":"SERIE1","title":"Anime Um","images":{"poster_tall":[[{"source":"https://imgsrv.crunchyroll.com/p1.jpg","width":480}]]}},
                        {"id":"SERIE2","title":"Anime Dois","images":{"poster_tall":[[{"source":"https://imgsrv.crunchyroll.com/p2.jpg","width":480}]]}}
                    ]}""".toByteArray(),
                )
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        val p1 = repo.historicoEpisodios(1)
        assertEquals(2, p1.size)
        // Não colapsa episódios da mesma série.
        assertEquals("EP2", p1[0].episodio.id)
        assertEquals("SERIE1", p1[0].anime.id)
        assertEquals("Anime Um", p1[0].anime.titulo)
        assertEquals("https://imgsrv.crunchyroll.com/p1.jpg", p1[0].anime.poster)
        assertEquals(2, p1[0].episodio.temporada)
        assertEquals(5, p1[0].episodio.numero)
        assertEquals(1440, p1[0].episodio.duracaoSeg)
        assertEquals(1440, p1[0].episodio.progressoSeg)
        assertTrue(p1[0].episodio.terminado)
        assertEquals("2026-12-18T12:00:00Z", p1[0].vistoEm)
        assertEquals("2026-12-18T12:00:00Z", p1[0].episodio.vistoEm)

        assertEquals("EP1", p1[1].episodio.id)
        assertEquals(1, p1[1].episodio.temporada)
        assertEquals(4, p1[1].episodio.numero)
        assertEquals(600, p1[1].episodio.progressoSeg)
        assertEquals("2026-12-17T10:00:00Z", p1[1].vistoEm)

        val p2 = repo.historicoEpisodios(2)
        assertEquals(1, p2.size)
        assertEquals("EP3", p2[0].episodio.id)
        assertEquals("Anime Dois", p2[0].anime.titulo)
        assertEquals("2026-12-16T08:00:00Z", p2[0].vistoEm)
    }

    @Test
    fun historicoEpisodiosUsaCacheEInvalidaAoLimparHistorico() = runBlocking {
        var chamadasHistorico = 0
        val transporte = TransporteHttp { r ->
            when {
                r.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
                r.url.contains("/watch-history") && r.metodo == "DELETE" -> RespostaHttpCrua(204, ByteArray(0))
                r.url.contains("/watch-history") -> {
                    chamadasHistorico++
                    RespostaHttpCrua(
                        200,
                        """{"data":[{"id":"EP1","playhead":100,"date_played":"2026-12-18T12:00:00Z","panel":{"id":"EP1","title":"Ep 1","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":1,"duration_ms":1440000}}}]}""".toByteArray(),
                    )
                }
                r.url.contains("/objects/") -> RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(1, chamadasHistorico)

        repo.limparHistorico()
        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(2, chamadasHistorico)
    }

    @Test
    fun historicoEpisodiosPropagaErroDeSessaoLimiteERespostaInvalida() = runBlocking {
        var resposta = RespostaHttpCrua(429, ByteArray(0))
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            } else {
                resposta
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        val erroLimite = runCatching { repo.historicoEpisodios(1) }.exceptionOrNull() as? ErroDados
        assertEquals(CodigoErro.LIMITE, erroLimite?.codigo)

        resposta = RespostaHttpCrua(200, "nao-eh-json".toByteArray())
        val erroJson = runCatching { repo.historicoEpisodios(1) }.exceptionOrNull() as? ErroDados
        assertEquals(CodigoErro.RESPOSTA_INVALIDA, erroJson?.codigo)

        resposta = RespostaHttpCrua(401, ByteArray(0))
        val erroSessao = runCatching { repo.historicoEpisodios(1) }.exceptionOrNull() as? ErroDados
        assertEquals(CodigoErro.SESSAO, erroSessao?.codigo)
    }

    @Test
    fun repositorioFalsoServeHistoricoEpisodiosPaginado() = runBlocking {
        val repo = RepositorioFalso { nome ->
            javaClass.classLoader!!.getResourceAsStream(nome)?.bufferedReader()?.use { it.readText() }
                ?: listOf("src/main/assets/$nome", "app/src/main/assets/$nome")
                    .map { java.io.File(it) }
                    .first { it.exists() }
                    .readText()
        }
        val p1 = repo.historicoEpisodios(1)
        val p2 = repo.historicoEpisodios(2)
        assertTrue(p1.isNotEmpty())
        assertTrue(p2.isEmpty())
    }

    @Test
    fun comSeloGuardadoConsomeAlteracaoAposTerminarEpisodio() = runBlocking {
        val transporte = TransporteHttp { r ->
            when {
                r.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
                r.url.contains("/watch-history") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP2","playhead":1440,"fully_watched":true,"panel":{"id":"EP2","title":"Ep 2","episode_metadata":{"series_id":"SERIE1","series_title":"Fluffy Paradise"}}}]}""".toByteArray(),
                )
                r.url.contains("/objects/") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE1","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                r.url.contains("/cms/series/SERIE1/seasons") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"T1","season_number":1,"number_of_episodes":2}]}""".toByteArray(),
                )
                r.url.contains("/cms/seasons/T1/episodes") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP1","episode_number":1,"season_number":1,"duration_ms":1440000,"episode_air_date":"2024-01-01"},{"id":"EP2","episode_number":2,"season_number":1,"duration_ms":1440000,"episode_air_date":"2024-01-08"}],"total":2}""".toByteArray(),
                )
                r.url.contains("/playheads") && r.metodo == "POST" -> RespostaHttpCrua(200, "{}".toByteArray())
                r.url.contains("/playheads?") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"content_id":"EP1","playhead":1440,"fully_watched":true},{"content_id":"EP2","playhead":1440,"fully_watched":true}]}""".toByteArray(),
                )
                r.url.contains("/cms/series/SERIE1") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE1","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                r.url.contains("/discover/search") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"type":"series","items":[{"id":"SERIE1","type":"series","title":"Fluffy Paradise","series_metadata":{"is_simulcast":false}}]}]}""".toByteArray(),
                )
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val cliente = ClienteCrunchyroll(transporte, s)
        val repo = RepositorioCrunchyroll(cliente, s, validadeCacheMs = 60_000)
        val fonte = dev.krunchytv.tv.dados.FonteStreamCrunchyroll(cliente, s)

        repo.historico(1)
        assertEquals(Visto.COMPLETO, repo.visto("SERIE1"))
        assertEquals(Visto.COMPLETO, repo.buscar("Fluffy").single().visto)

        // Simula término de episódio no player: o cartão não pode manter o selo velho do cache.
        fonte.salvarProgresso("EP2", 1440)
        assertNull(repo.buscar("Fluffy").single().visto)
    }

    @Test
    fun historicoEpisodiosDeduplicaEntrePaginasEGuardaFimPorTotal() = runBlocking {
        val pedidos = mutableListOf<String>()
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                return@TransporteHttp RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            }
            pedidos += r.url
            when {
                r.url.contains("/watch-history") && r.url.contains("page=1") -> RespostaHttpCrua(
                    200,
                    """{"data":[
                        {"id":"EP2","playhead":100,"date_played":"2026-12-18T12:00:00Z","panel":{"id":"EP2","title":"Ep 2","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":2,"duration_ms":1440000}}},
                        {"id":"EP1","playhead":100,"date_played":"2026-12-17T12:00:00Z","panel":{"id":"EP1","title":"Ep 1","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":1,"duration_ms":1440000}}}
                    ],"total":3}""".toByteArray(),
                )
                r.url.contains("/watch-history") && r.url.contains("page=2") -> RespostaHttpCrua(
                    200,
                    """{"data":[
                        {"id":"EP1","playhead":100,"date_played":"2026-12-17T12:00:00Z","panel":{"id":"EP1","title":"Ep 1","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":1,"duration_ms":1440000}}},
                        {"id":"EP3","playhead":200,"date_played":"2026-12-16T12:00:00Z","panel":{"id":"EP3","title":"Ep 3","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":3,"duration_ms":1440000}}}
                    ],"total":3}""".toByteArray(),
                )
                r.url.contains("/objects/") -> RespostaHttpCrua(200, """{"data":[{"id":"SERIE1","title":"Anime Um"}]}""".toByteArray())
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, tamanhoPagina = 2, validadeCacheMs = 60_000)

        val p1 = repo.historicoEpisodios(1)
        val p2 = repo.historicoEpisodios(2)
        pedidos.clear()
        val p3 = repo.historicoEpisodios(3)

        assertEquals(listOf("EP2", "EP1"), p1.map { it.episodio.id })
        assertEquals(listOf("EP3"), p2.map { it.episodio.id })
        assertTrue(p3.isEmpty())
        assertTrue("página 3 além do total=3 não deve chamar rede: $pedidos", pedidos.isEmpty())
    }

    @Test
    fun historicoEpisodiosInvalidaAoMarcarAssistido() = runBlocking {
        var chamadasHistorico = 0
        val transporte = TransporteHttp { r ->
            when {
                r.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
                r.url.contains("/watch-history") -> {
                    chamadasHistorico++
                    RespostaHttpCrua(
                        200,
                        """{"data":[{"id":"EP1","playhead":100,"date_played":"2026-12-18T12:00:00Z","panel":{"id":"EP1","title":"Ep 1","episode_metadata":{"series_id":"SERIE1","series_title":"Anime 1","season_number":1,"episode_number":1,"duration_ms":1440000}}}]}""".toByteArray(),
                    )
                }
                r.url.contains("/cms/episodes/EP1") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"EP1","duration_ms":1440000,"episode_metadata":{"series_id":"SERIE1"}}]}""".toByteArray(),
                )
                r.url.contains("/playheads") && r.metodo == "POST" -> RespostaHttpCrua(200, "{}".toByteArray())
                r.url.contains("/objects/") -> RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(1, chamadasHistorico)

        repo.marcarAssistido("EP1")
        assertEquals(1, repo.historicoEpisodios(1).size)
        assertEquals(2, chamadasHistorico)
    }

    @Test
    fun historicoEpisodiosIsoladoNaTrocaDePerfil() = runBlocking {
        var contaAtual = "conta-a"
        val transporte = TransporteHttp { r ->
            when {
                r.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                    200,
                    """{"access_token":"a-$contaAtual","refresh_token":"r-$contaAtual","expires_in":600,"account_id":"$contaAtual"}""".toByteArray(),
                )
                r.url.contains("/watch-history") -> {
                    val ep = if (contaAtual == "conta-a") "EP_A" else "EP_B"
                    RespostaHttpCrua(
                        200,
                        """{"data":[{"id":"$ep","playhead":100,"date_played":"2026-12-18T12:00:00Z","panel":{"id":"$ep","title":"Ep","episode_metadata":{"series_id":"SERIE_$contaAtual","series_title":"Anime","season_number":1,"episode_number":1,"duration_ms":1440000}}}]}""".toByteArray(),
                    )
                }
                r.url.contains("/objects/") -> RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
                else -> RespostaHttpCrua(404, "{}".toByteArray())
            }
        }
        val s = sessao(transporte)
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, s), s, validadeCacheMs = 60_000)

        assertEquals("EP_A", repo.historicoEpisodios(1).single().episodio.id)

        contaAtual = "conta-b"
        s.sair()
        s.entrarComSenha("outra@example.com", "segredo")
        assertEquals("EP_B", repo.historicoEpisodios(1).single().episodio.id)
    }
}
