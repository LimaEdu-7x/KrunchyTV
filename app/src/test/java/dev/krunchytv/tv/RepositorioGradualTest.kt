package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Leitura gradual de séries longas: o que cada passo custa em chamadas,
 * contado num servidor falso que gera a série (nenhuma rede, nenhuma conta).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioGradualTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    /** Série de [temporadas] x [porTemporada] episódios, cada um com as dublagens de [dubs]. */
    private class Servidor(
        val temporadas: Int = 12,
        val porTemporada: Int = 20,
        val dubs: List<String> = listOf("ja", "en", "pt"),
    ) : TransporteHttp {
        val pedidos = mutableListOf<String>()
        val progresso = mutableMapOf<String, Int>()
        var historico = """{"data":[],"total":0}"""
        var upNext = """{"data":[]}"""
        var playheadsFalham = false
        var atrasoMs = 0L
        private var emVoo = 0
        var maxEmVooDeTemporadas = 0
        /** Respostas fixas por trecho da URL, vencem a série gerada. */
        val fixas = mutableMapOf<String, String>()

        fun id(t: Int, k: Int, dub: String) = "s${t}e${k}-$dub"

        private fun locale(dub: String) = mapOf(
            "ja" to "ja-JP", "en" to "en-US", "pt" to "pt-BR", "es" to "es-419", "fr" to "fr-FR",
        ).getValue(dub)

        private fun episodio(t: Int, k: Int, dub: String = "ja") = JSONObject()
            .put("id", id(t, k, dub)).put("episode_number", k).put("season_number", t)
            .put("title", "T${t}E$k").put("duration_ms", 1_440_000).put("audio_locale", locale(dub))
            .put(
                "versions",
                JSONArray(dubs.map { d ->
                    JSONObject().put("guid", id(t, k, d)).put("audio_locale", locale(d)).put("original", d == "ja")
                }),
            )

        private fun resposta(json: String, status: Int = 200) = RespostaHttpCrua(status, json.toByteArray())

        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            val url = requisicao.url
            if (url.contains("/auth/v1/token")) {
                return resposta(
                    """{"access_token":"acesso-ficticio","refresh_token":"refresh-ficticio","expires_in":600,""" +
                        """"account_id":"conta-ficticia","profile_id":"perfil-ficticio"}""",
                )
            }
            pedidos += url
            fixas.entries.firstOrNull { url.contains(it.key) }?.let { return resposta(it.value) }
            return when {
                url.contains("/series/") && url.contains("/seasons") -> resposta(
                    JSONObject().put(
                        "data",
                        JSONArray((1..temporadas).map {
                            JSONObject().put("id", "t$it").put("season_number", it).put("title", "Arco $it")
                                .put("audio_locale", "ja-JP").put("number_of_episodes", porTemporada)
                        }),
                    ).toString(),
                )
                url.contains("/cms/seasons/") -> {
                    val t = Regex("seasons/t(\\d+)/episodes").find(url)!!.groupValues[1].toInt()
                    emVoo++
                    maxEmVooDeTemporadas = maxOf(maxEmVooDeTemporadas, emVoo)
                    try {
                        if (atrasoMs > 0) delay(atrasoMs)
                        resposta(
                            JSONObject().put("data", JSONArray((1..porTemporada).map { episodio(t, it) }))
                                .put("total", porTemporada).toString(),
                        )
                    } finally {
                        emVoo--
                    }
                }
                url.contains("/cms/episodes/") -> {
                    val (t, k, d) = Regex("episodes/s(\\d+)e(\\d+)-(\\w+)").find(url)!!.destructured
                    resposta(JSONObject().put("data", JSONArray().put(episodio(t.toInt(), k.toInt(), d))).toString())
                }
                url.contains("/playheads?") -> {
                    if (playheadsFalham) return resposta("{}", 404)
                    val ids = url.substringAfter("content_ids=").split(",")
                    resposta(
                        JSONObject().put(
                            "data",
                            JSONArray(ids.filter { it in progresso }.map {
                                JSONObject().put("content_id", it).put("playhead", progresso.getValue(it))
                                    .put("last_modified", "2026-12-01T10:00:00Z")
                            }),
                        ).toString(),
                    )
                }
                url.contains("/watch-history") -> resposta(historico)
                url.contains("/up_next/") -> resposta(upNext)
                else -> error("rota não prevista: $url")
            }
        }

        fun chamadas(trecho: String) = pedidos.count { it.contains(trecho) }
    }

    private fun montar(servidor: Servidor, cache: Boolean = true): Pair<RepositorioCrunchyroll, SessaoCrunchyroll> {
        val sessao = SessaoCrunchyroll(
            servidor,
            SessaoSegura(
                ArmazenamentoMemoria(),
                AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
            ),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        val repo = RepositorioCrunchyroll(
            ClienteCrunchyroll(servidor, sessao), sessao,
            audioDoApp = { "ja-JP" }, validadeCacheMs = if (cache) 60_000 else 0,
        )
        return repo to sessao
    }

    private fun historicoEm(t: Int, k: Int, playhead: Int, terminado: Boolean = false, serie: String = "op") =
        """{"data":[{"panel":{"id":"s${t}e$k-ja","title":"x","episode_metadata":""" +
            """{"series_id":"$serie","season_number":$t,"episode_number":$k,"duration_ms":1440000}},""" +
            """"playhead":$playhead,"fully_watched":$terminado}],"total":1}"""

    // ---------------------------------------------------------------- chamadas antes x depois

    @Test
    fun primeiraTelaDeUmAnimeLongoCustaMuitoMenosChamadasQueEpisodios() = runBlocking {
        // 12 temporadas x 20 episódios x 3 dublagens = 720 ids de progresso.
        val antes = Servidor()
        val (repoAntes, _) = montar(antes)
        antes.pedidos.clear()
        val todos = repoAntes.episodios("op")
        val chamadasAntes = antes.pedidos.size

        val depois = Servidor()
        depois.historico = historicoEm(t = 9, k = 3, playhead = 300)
        val (repoDepois, _) = montar(depois)
        depois.pedidos.clear()
        val temporadas = repoDepois.temporadas("op")
        val parou = repoDepois.retomada("op")
        val daTemporada = repoDepois.episodiosDaTemporada("op", parou!!.temporada)
        val chamadasDepois = depois.pedidos.size

        println("CHAMADAS episodios()=$chamadasAntes; temporadas+retomada+1 temporada=$chamadasDepois")
        // 1 (temporadas) + 12 (episódios) + 15 (720 ids em lotes de 50)
        assertEquals(28, chamadasAntes)
        // 1 (temporadas) + 1 (histórico) + 1 (episódios) + 2 (60 ids em lotes de 50)
        assertEquals(5, chamadasDepois)
        assertEquals(240, todos.size)
        assertEquals(12, temporadas.size)
        assertEquals(20, daTemporada.size)
        assertTrue(daTemporada.all { it.temporada == 9 })
    }

    @Test
    fun episodiosAntigoNaoPassaDe3TemporadasBaixandoAoMesmoTempo() = runBlocking {
        val servidor = Servidor().apply { atrasoMs = 5 }
        val (repo, _) = montar(servidor)
        assertEquals(240, repo.episodios("op").size)
        assertTrue("em voo: ${servidor.maxEmVooDeTemporadas}", servidor.maxEmVooDeTemporadas in 2..3)
    }

    // ---------------------------------------------------------------- (a) temporadas

    @Test
    fun temporadasVemNumaChamadaEFicamEmCache() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        servidor.pedidos.clear()

        val lista = repo.temporadas("op")
        repo.temporadas("op")
        repo.episodiosDaTemporada("op", 4) // reaproveita a lista de temporadas

        assertEquals(1, servidor.chamadas("/seasons?"))
        assertEquals((1..12).toList(), lista.map { it.numero })
        assertEquals("Arco 1", lista.first().titulo)
        assertEquals(20, lista.first().episodios)
    }

    @Test
    fun dublagensEmTemporadasProprias_viramUmaTemporadaSo() = runBlocking {
        val servidor = Servidor(temporadas = 1)
        servidor.fixas["/series/"] =
            """{"data":[{"id":"tj","season_number":1,"audio_locale":"ja-JP"},{"id":"tp","season_number":1,"audio_locale":"pt-BR"}]}"""
        servidor.fixas["seasons/tj/episodes"] =
            """{"data":[{"id":"j1","episode_number":1,"season_number":1,"audio_locale":"ja-JP"}],"total":1}"""
        servidor.fixas["seasons/tp/episodes"] =
            """{"data":[{"id":"p1","episode_number":1,"season_number":1,"audio_locale":"pt-BR"}],"total":1}"""
        val (repo, _) = montar(servidor)

        assertEquals(listOf(1), repo.temporadas("op").map { it.numero })
        val eps = repo.episodiosDaTemporada("op", 1)

        assertEquals(1, eps.size)
        assertEquals("j1", eps.single().id) // áudio escolhido: japonês
        assertEquals(listOf("p1"), eps.single().outrosIds)
    }

    // ---------------------------------------------------------------- (b) uma temporada

    @Test
    fun umaTemporadaTrazSoOsSeusEpisodiosComDublagensAgrupadasEProgresso() = runBlocking {
        val servidor = Servidor()
        servidor.progresso["s5e2-pt"] = 90 // visto na dublagem, não na escolhida
        val (repo, _) = montar(servidor)
        servidor.pedidos.clear()

        val lista = repo.episodiosDaTemporada("op", 5)

        assertEquals((1..20).toList(), lista.map { it.numero })
        assertEquals("s5e1-ja", lista[0].id)
        assertEquals(setOf("s5e1-en", "s5e1-pt"), lista[0].outrosIds.toSet())
        // A dublagem com progresso vence a escolha.
        assertEquals("s5e2-pt" to 90, lista[1].id to lista[1].progressoSeg)
        assertEquals(1, servidor.chamadas("/cms/seasons/"))
        assertEquals(0, servidor.chamadas("/cms/seasons/t4"))
    }

    @Test
    fun temporadaInexistenteVemVazia() = runBlocking {
        val (repo, _) = montar(Servidor())
        assertTrue(repo.episodiosDaTemporada("op", 99).isEmpty())
    }

    @Test
    fun segundaLeituraGuardaOsEpisodiosMasLeOProgressoDeNovo() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        assertEquals(0, repo.episodiosDaTemporada("op", 3)[0].progressoSeg)
        servidor.pedidos.clear()
        servidor.progresso["s3e1-ja"] = 500

        val lista = repo.episodiosDaTemporada("op", 3)

        assertEquals(500, lista[0].progressoSeg) // não ficou velho
        assertEquals(0, servidor.chamadas("/cms/seasons/"))
        assertEquals(2, servidor.chamadas("/playheads?")) // 60 ids
    }

    @Test
    fun falhaAoLerProgressoMarcaNaoLidoEALeituraBoaLimpa() = runBlocking {
        val servidor = Servidor(temporadas = 2, porTemporada = 10)
        val (repo, sessao) = montar(servidor, cache = false)
        servidor.playheadsFalham = true

        repo.episodiosDaTemporada("op", 2)
        assertTrue(sessao.chaveDoProgresso("s2e1-ja") in sessao.progressoNaoLido)
        assertTrue(sessao.chaveDoProgresso("s2e10-pt") in sessao.progressoNaoLido)

        servidor.playheadsFalham = false
        repo.episodiosDaTemporada("op", 2)
        assertTrue(sessao.progressoNaoLido.isEmpty())
    }

    @Test
    fun temporadaMaiorQueOTetoDeProgressoProtegeOQueNaoLeu() = runBlocking {
        // 250 episódios x 5 dublagens = 1250 ids: só 1000 são lidos (20 lotes).
        val servidor = Servidor(temporadas = 1, porTemporada = 250, dubs = listOf("ja", "en", "pt", "es", "fr"))
        servidor.historico = """{"data":[],"total":0}"""
        val (repo, sessao) = montar(servidor)
        servidor.pedidos.clear()

        assertEquals(250, repo.episodiosDaTemporada("op", 1).size)

        assertEquals(20, servidor.chamadas("/playheads?"))
        assertEquals(250, sessao.progressoNaoLido.size)
    }

    // ---------------------------------------------------------------- (c) onde parei

    @Test
    fun retomadaEmAndamentoCustaUmaChamada() = runBlocking {
        val servidor = Servidor().apply { historico = historicoEm(7, 3, playhead = 200) }
        val (repo, _) = montar(servidor)
        servidor.pedidos.clear()

        assertEquals(Retomada("s7e3-ja", 7, 3, terminado = false), repo.retomada("op"))
        assertEquals(1, servidor.pedidos.size)
    }

    @Test
    fun retomadaDeEpisodioTerminadoVaiParaOProximoPeloUpNext() = runBlocking {
        val servidor = Servidor().apply {
            historico = historicoEm(7, 20, playhead = 1440, terminado = true)
            upNext = """{"data":[{"id":"s8e1-ja","episode_number":1,"season_number":8,"series_id":"op","title":"x"}]}"""
        }
        val (repo, _) = montar(servidor)
        servidor.pedidos.clear()

        assertEquals(Retomada("s8e1-ja", 8, 1, terminado = false), repo.retomada("op"))
        assertEquals(2, servidor.pedidos.size)
    }

    @Test
    fun retomadaSemCertezaDevolveNull() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        // Série fora do histórico recente.
        servidor.historico = historicoEm(1, 1, 10, serie = "outra")
        assertNull(repo.retomada("op"))
        // Histórico com erro: desconhecido, não falha.
        servidor.fixas["/watch-history"] = "isto não é json"
        assertNull(repo.retomada("op"))
        // Terminado e sem up_next: fica no episódio terminado.
        servidor.fixas.clear()
        servidor.historico = historicoEm(7, 20, playhead = 1440, terminado = true)
        assertEquals(Retomada("s7e20-ja", 7, 20, terminado = true), repo.retomada("op"))
    }

    // ---------------------------------------------------------------- Player: próximo e abrir por id

    @Test
    fun proximoNaMesmaTemporadaLeProgressoSoDele() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        val lista = repo.episodiosDaTemporada("op", 5)
        servidor.pedidos.clear()
        servidor.progresso["s5e4-ja"] = 77

        val proximo = repo.proximoEpisodio("op", lista[2])!! // E3 -> E4

        assertEquals(4, proximo.numero)
        assertEquals(77, proximo.progressoSeg)
        assertEquals(listOf(true), servidor.pedidos.map { it.contains("/playheads?") })
        assertEquals(3, servidor.pedidos.single().substringAfter("content_ids=").split(",").size)
    }

    @Test
    fun proximoAtravessaAViradaDeTemporada() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        val ultimo = repo.episodiosDaTemporada("op", 5).last()
        servidor.pedidos.clear()

        val proximo = repo.proximoEpisodio("op", ultimo)!!

        assertEquals(6 to 1, proximo.temporada to proximo.numero)
        assertEquals(1, servidor.chamadas("/cms/seasons/t6/"))
        assertEquals(1, servidor.chamadas("/playheads?"))
    }

    @Test
    fun proximoAceitaOIdDeOutraDublagemENuloNoFimDaSerie() = runBlocking {
        val (repo, _) = montar(Servidor(temporadas = 2, porTemporada = 3))
        val e3 = repo.episodiosDaTemporada("op", 1)[2]
        val pelaDublagemPt = e3.copy(id = "s1e3-pt", outrosIds = listOf("s1e3-ja"))

        assertEquals(1, repo.proximoEpisodio("op", pelaDublagemPt)!!.numero)
        assertEquals(2, repo.proximoEpisodio("op", pelaDublagemPt)!!.temporada)
        assertNull(repo.proximoEpisodio("op", repo.episodiosDaTemporada("op", 2).last()))
    }

    @Test
    fun episodioPorIdAchaATemporadaPeloIdDeQualquerDublagem() = runBlocking {
        val servidor = Servidor()
        val (repo, _) = montar(servidor)
        servidor.pedidos.clear()

        val ep = repo.episodioPorId("op", "s5e3-pt")!!

        assertEquals(5 to 3, ep.temporada to ep.numero)
        assertEquals("s5e3-ja", ep.id)
        assertTrue("s5e3-pt" in ep.outrosIds)
        // episódio + lista de temporadas + a temporada + progresso só do episódio; nenhuma outra temporada.
        assertEquals(1, servidor.chamadas("/cms/episodes/"))
        assertEquals(1, servidor.chamadas("/cms/seasons/t5/"))
        assertEquals(1, servidor.chamadas("/playheads?"))
        assertEquals(4, servidor.pedidos.size)
    }
}
