package dev.krunchytv.tv

import dev.krunchytv.tv.dados.LimpezaUnica
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.ui.episodioParaContinuar
import dev.krunchytv.tv.dados.Episodio
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioAnimeTest {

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
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            check(respostas.isNotEmpty()) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.removeFirst()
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

    private fun repositorio() = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)

    @Test
    fun animeCaiEmSeriesMetadataParaOsCampos() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/serie_meta.json")
        val anime = repositorio().anime("serie-3")
        assertEquals("Meta Anime", anime.titulo)
        assertEquals(listOf("Japonês"), anime.audios)
        assertEquals(listOf("Português (Brasil)"), anime.legendas)
        assertEquals(listOf("drama"), anime.generos)
        assertEquals("18", anime.classificacao)
    }

    @Test
    fun episodiosTrazemProgressoDuracaoEImagem() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas.json")
        transporte.respostas += json("catalogo/episodios.json")
        transporte.respostas += json("catalogo/playheads.json")
        val episodio = repositorio().episodios("serie-1").single()
        assertEquals("ep-1", episodio.id)
        assertEquals(1440, episodio.duracaoSeg)
        assertEquals(300, episodio.progressoSeg)
        assertEquals("https://static.crunchyroll.com/assets/ep/ep-1.jpg", episodio.miniatura)
        assertEquals("2020-10-03", episodio.lancamento)
    }

    @Test
    fun episodiosTrazemAsCurtidasPropriasDeCadaUm() = runBlocking {
        entrar()
        // Campo `rating` no formato do EpisodeRating (crunchyroll-rs media/anime/episode.rs).
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_com_rating.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")

        val episodios = repositorio().episodios("serie-1")

        // Cada episódio com os seus números (o card lê Episodio.curtidas).
        assertEquals(listOf(1_700, 842), episodios.map { it.curtidas })
    }

    @Test
    fun episodioSemRatingFicaComCurtidasNulas() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas.json")
        transporte.respostas += json("catalogo/episodios.json")
        transporte.respostas += json("catalogo/playheads.json")

        assertEquals(listOf<Int?>(null), repositorio().episodios("serie-1").map { it.curtidas })
    }

    @Test
    fun continuarBuscaCadaSerieUmaVez() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_dois.json")
        transporte.respostas += json("catalogo/serie.json")
        val continuar = repositorio().continuar()
        assertEquals(1, continuar.size)
        assertEquals(1, transporte.pedidos.count { it.url.contains("/content/v2/cms/series/") })
        assertTrue(continuar.all { it.anime.id == "serie-1" })
    }

    @Test
    fun buscaPorTextoMontaAnimes() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/busca.json")
        val resultado = repositorio().buscar("buscado").single()
        assertEquals("serie-9", resultado.id)
        assertEquals("Buscado", resultado.titulo)
        assertTrue(transporte.pedidos.last().url.contains("q=buscado"))
    }

    @Test
    fun falhaDeUmaTemporadaNaoDerrubaAsOutras() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas_duas.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("catalogo/episodios.json")
        transporte.respostas += json("catalogo/playheads.json")
        assertEquals(1, repositorio().episodios("serie-1").size)
    }
    @Test
    fun anoDeIgnoraDataInvalidaEUsaAReal() {
        val repo = repositorio()
        assertEquals(0, repo.anoDe(JSONObject("""{"premium_available_date":"0001-01-01"}"""), JSONObject()))
        assertEquals(1999, repo.anoDe(JSONObject("""{"premium_available_date":"1999-10-20"}"""), JSONObject()))
        assertEquals(2020, repo.anoDe(JSONObject("""{"season_year":2020}"""), JSONObject()))
    }

    @Test
    fun nomeAudioDistingueRegiaoESemDuplicata() {
        val repo = repositorio()
        assertEquals("Espanhol (América Latina)", repo.nomeAudio("es-419"))
        assertEquals("Espanhol (Espanha)", repo.nomeAudio("es-ES"))
        assertEquals("Português (Brasil)", repo.nomeAudio("pt-BR"))
        assertEquals("Português (Portugal)", repo.nomeAudio("pt-PT"))
        assertEquals("Francês (França)", repo.nomeAudio("fr-FR"))
        assertEquals("Coreano", repo.nomeAudio("ko-KR"))
        assertEquals("Chinês (Simplificado)", repo.nomeAudio("zh-CN"))
        assertEquals(2, listOf("es-419", "es-ES", "es-419").map(repo::nomeAudio).distinct().size)
    }

    @Test
    fun melhorImagemPriorizaTipoValidaHostEAceitaString() {
        val repo = repositorio()
        val objeto = JSONObject(
            """{"images":{"poster_wide":[[{"source":"https://static.crunchyroll.com/wide.jpg","width":1280}]],
            "thumbnail":[[{"source":"https://static.crunchyroll.com/thumb.jpg","width":1920}]]}}""",
        )
        assertEquals("https://static.crunchyroll.com/wide.jpg", repo.melhorImagem(objeto, "poster_wide", "thumbnail"))
        assertEquals(
            "https://static.crunchyroll.com/direta.jpg",
            repo.melhorImagem(JSONObject("""{"poster_wide":"https://static.crunchyroll.com/direta.jpg"}"""), "poster_wide"),
        )
        assertEquals(
            "https://static.crunchyroll.com/wide.jpg",
            repo.melhorImagem(
                JSONObject("""{"poster_wide":[[{"source":"https://exemplo.com/x.jpg","width":1920},
                    {"source":"https://static.crunchyroll.com/wide.jpg","width":720}]]}"""),
                "poster_wide",
            ),
        )
    }
    @Test
    fun episodiosPreservamProgressoEAudioPreferido() = runBlocking {
        entrar()
        // (1) progresso vence a preferência de áudio: playhead no ep-ja.
        transporte.respostas += json("catalogo/temporadas_audio.json")
        transporte.respostas += json("catalogo/episodios_audio_ja.json")
        transporte.respostas += json("catalogo/episodios_audio_pt.json")
        transporte.respostas += json("catalogo/playheads_audio_ja.json")
        val comProgresso = repositorio().episodios("serie-1").single()
        assertEquals("ep-ja", comProgresso.id)
        assertEquals(300, comProgresso.progressoSeg)

        // (2) sem progresso, o áudio do perfil (pt-BR) vence o ja-JP.
        transporte.respostas += json("catalogo/temporadas_audio.json")
        transporte.respostas += json("catalogo/episodios_audio_ja.json")
        transporte.respostas += json("catalogo/episodios_audio_pt.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")
        val semProgresso = repositorio().episodios("serie-1").single()
        assertEquals("ep-pt", semProgresso.id)
        assertEquals(0, semProgresso.progressoSeg)
    }

    private suspend fun entrarNoPerfil(perfil: String) {
        transporte.respostas += RespostaHttpCrua(
            200,
            JSONObject().put("access_token", "acesso-$perfil").put("refresh_token", "refresh-$perfil")
                .put("expires_in", 600).put("account_id", "conta-ficticia").put("profile_id", perfil)
                .toString().toByteArray(),
        )
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun perfis(chave: String, campoId: String, audio: String?) = RespostaHttpCrua(
        200,
        JSONObject().put(
            chave,
            org.json.JSONArray()
                .put(JSONObject().put(campoId, "outro").put("preferred_content_audio_language", "pt-BR"))
                .put(JSONObject().put(campoId, "perfil-teste").putOpt("preferred_content_audio_language", audio)),
        ).toString().toByteArray(),
    )

    /** Duas temporadas, uma por áudio; [preferencia] é a resposta lida antes do progresso. */
    private fun duasVersoes(preferencia: RespostaHttpCrua? = null) {
        transporte.respostas += json("catalogo/temporadas_audio.json")
        transporte.respostas += json("catalogo/episodios_audio_ja.json")
        transporte.respostas += json("catalogo/episodios_audio_pt.json")
        preferencia?.let { transporte.respostas += it }
        transporte.respostas += json("catalogo/playheads_vazio.json")
    }

    private fun repositorioSemCache(doApp: String? = null) = RepositorioCrunchyroll(
        ClienteCrunchyroll(transporte, sessao), sessao, validadeCacheMs = 0, audioDoApp = { doApp },
    )

    private fun leiturasDoPerfil() = transporte.pedidos.count { it.url.endsWith("/accounts/v1/me/multiprofile") }

    @Test
    fun escolhaDosAjustesVencePerfilESeguirPerfilUsaAContaDepoisOPadrao() = runBlocking {
        suspend fun escolhido(doPerfil: String?, doApp: String?): String {
            entrarNoPerfil("perfil-teste")
            // Com escolha explícita nos Ajustes a conta nem é consultada.
            duasVersoes(if (doApp == null) perfis("profiles", "profile_id", doPerfil) else null)
            return repositorioSemCache(doApp).episodios("serie-1").single().id
        }

        // Explícito nos Ajustes vence o perfil, nos dois sentidos.
        assertEquals("ep-pt", escolhido(doPerfil = "ja-JP", doApp = "pt-BR"))
        assertEquals("ep-ja", escolhido(doPerfil = "pt-BR", doApp = "ja-JP"))
        assertEquals(0, leiturasDoPerfil())
        // Seguir o perfil: conta, depois pt-BR.
        assertEquals("ep-ja", escolhido(doPerfil = "ja-JP", doApp = null))
        assertEquals("ep-pt", escolhido(doPerfil = null, doApp = null))
        // Progresso salvo ganha da escolha explícita.
        entrarNoPerfil("perfil-teste")
        transporte.respostas += json("catalogo/temporadas_audio.json")
        transporte.respostas += json("catalogo/episodios_audio_ja.json")
        transporte.respostas += json("catalogo/episodios_audio_pt.json")
        transporte.respostas += json("catalogo/playheads_audio_ja.json")
        assertEquals("ep-ja", repositorioSemCache("pt-BR").episodios("serie-1").single().id)
        assertTrue(transporte.pedidos.none { it.url.endsWith("/accounts/v1/me/profile") })
    }

    @Test
    fun preferenciaDoPerfilTambemVemEmData() = runBlocking {
        entrarNoPerfil("perfil-teste")
        duasVersoes(perfis("data", "id", "ja-JP"))

        assertEquals("ep-ja", repositorioSemCache().episodios("serie-1").single().id)
    }

    @Test
    fun preferenciaDoPerfilELidaUmaVezPorPerfil() = runBlocking {
        entrarNoPerfil("perfil-teste")
        val repo = repositorioSemCache()
        duasVersoes(perfis("profiles", "profile_id", "ja-JP"))
        repo.episodios("serie-1")
        duasVersoes()
        assertEquals("ep-ja", repo.episodios("serie-1").single().id)
        assertEquals(1, leiturasDoPerfil())

        entrarNoPerfil("outro")
        duasVersoes(perfis("profiles", "profile_id", "ja-JP"))
        assertEquals("ep-pt", repo.episodios("serie-1").single().id)
        assertEquals(2, leiturasDoPerfil())
    }

    @Test
    fun umaVersaoDeAudioNaoConsultaOPerfil() = runBlocking {
        entrarNoPerfil("perfil-teste")
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_especiais.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")

        repositorioSemCache().episodios("serie-1")

        assertEquals(0, leiturasDoPerfil())
    }

    private fun serieComVersions() {
        transporte.respostas += json("catalogo/temporadas_versions.json")
        transporte.respostas += json("catalogo/episodios_versions.json")
    }

    @Test
    fun idiomaEscolhidoTrocaOGuidPeloDeVersions() = runBlocking {
        suspend fun ids(doApp: String?, doPerfil: String? = null, comProgresso: String? = null): List<String> {
            entrarNoPerfil("perfil-teste")
            serieComVersions()
            if (doApp == null) transporte.respostas += perfis("profiles", "profile_id", doPerfil)
            transporte.respostas += RespostaHttpCrua(
                200,
                (comProgresso?.let { "{\"data\":[{\"content_id\":\"$it\",\"playhead\":90}]}" } ?: "{\"data\":[]}")
                    .toByteArray(),
            )
            return repositorioSemCache(doApp).episodios("serie-1").map { it.id }
        }

        assertEquals(listOf("ep3-ja", "ep1-ja", "ep2-ja").sorted(), ids("ja-JP").sorted())
        assertEquals(3, ids(doApp = null, doPerfil = "ja-JP").count { it.endsWith("-ja") })
        assertEquals(3, ids(doApp = null).count { it.endsWith("-pt") })
        assertEquals(3, ids("es-419").count { it.endsWith("-es") })
        // Idioma que o episódio não tem: cai na original.
        assertEquals(3, ids("de-DE").count { it.endsWith("-ja") })
        // Progresso vence a escolha, só no episódio começado.
        val comProgresso = ids("pt-BR", comProgresso = "ep2-ja")
        assertTrue("ep2-ja" in comProgresso && "ep1-pt" in comProgresso)
        // Quem pede o id de outro áudio (up_next manda o pt-BR) acha o episódio escolhido.
        entrarNoPerfil("perfil-teste")
        serieComVersions()
        transporte.respostas += json("catalogo/playheads_vazio.json")
        val ja = repositorioSemCache("ja-JP").episodios("serie-1")
        assertEquals("ep2-ja", ja.single { "ep2-pt" in it.outrosIds }.id)
        assertTrue(ja.all { it.id !in it.outrosIds })
        assertTrue(ja.first { it.numero == 1 }.outrosIds.containsAll(listOf("ep1-pt", "ep1-fr")))
        // Todas as dublagens entram na consulta de progresso.
        val consulta = transporte.pedidos.last { it.url.contains("/playheads") }.url
        assertTrue(listOf("ep1-ja", "ep1-en", "ep1-pt", "ep1-es", "ep1-fr").all { it in consulta })
    }

    @Test
    fun progressoEmQualquerDublagemVenceAEscolha() = runBlocking {
        entrarNoPerfil("perfil-teste")
        serieComVersions()
        transporte.respostas += RespostaHttpCrua(
            200, """{"data":[{"content_id":"ep2-fr","playhead":90}]}""".toByteArray(),
        )

        val lista = repositorioSemCache("ja-JP").episodios("serie-1")

        val dois = lista.single { it.numero == 2 }
        assertEquals("ep2-fr" to 90, dois.id to dois.progressoSeg)
        assertEquals("ep1-ja", lista.single { it.numero == 1 }.id)
    }

    @Test
    fun semOIdiomaEscolhidoCaiNaOriginalMarcadaEmVersions() = runBlocking {
        entrarNoPerfil("perfil-teste")
        // Original em francês, com japonês também presente.
        val episodios = JSONObject(resposta("catalogo/episodios_versions.json"))
        val dados = episodios.getJSONArray("data")
        for (i in 0 until dados.length()) {
            val versoes = dados.getJSONObject(i).getJSONArray("versions")
            for (j in 0 until versoes.length()) {
                val versao = versoes.getJSONObject(j)
                versao.put("original", versao.getString("audio_locale") == "fr-FR")
            }
        }
        transporte.respostas += json("catalogo/temporadas_versions.json")
        transporte.respostas += RespostaHttpCrua(200, episodios.toString().toByteArray())
        transporte.respostas += json("catalogo/playheads_vazio.json")

        val lista = repositorioSemCache("de-DE").episodios("serie-1")

        assertTrue(lista.map { it.id }.toString(), lista.all { it.id.endsWith("-fr") })
    }

    @Test
    fun progressoELidoEmLotesDe50ComTodasAsDublagens() = runBlocking {
        entrarNoPerfil("perfil-teste")
        val um = JSONObject(resposta("catalogo/episodios_versions.json")).getJSONArray("data").getJSONObject(0)
        val muitos = org.json.JSONArray()
        for (n in 1..60) {
            val texto = um.toString().replace("ep1-", "e$n-")
            muitos.put(JSONObject(texto).put("episode_number", n))
        }
        transporte.respostas += json("catalogo/temporadas_versions.json")
        transporte.respostas += RespostaHttpCrua(200, JSONObject().put("data", muitos).put("total", 60).toString().toByteArray())
        repeat(6) { transporte.respostas += json("catalogo/playheads_vazio.json") }

        assertEquals(60, repositorioSemCache("ja-JP").episodios("serie-1").size)

        val lotes = transporte.pedidos.filter { it.url.contains("/playheads") }
        assertEquals(6, lotes.size) // 60 episódios x 5 dublagens
        assertTrue(lotes.all { it.url.substringAfter("content_ids=").split(",").size == 50 })
    }

    @Test
    fun botaoContinuaNoAssistidoPorUltimoEmQualquerDublagem() = runBlocking {
        entrarNoPerfil("perfil-teste")
        serieComVersions()
        // E1 antigo em pt-BR (ainda com progresso); E2 visto depois em japonês.
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"data":[
              {"content_id":"ep1-pt","playhead":125,"fully_watched":false,"last_modified":"2026-12-13T06:58:07Z"},
              {"content_id":"ep1-ja","playhead":30,"fully_watched":false,"last_modified":"2026-12-12T10:00:00Z"},
              {"content_id":"ep2-ja","playhead":100,"fully_watched":false,"last_modified":"2026-12-13T07:47:12Z"}]}"""
                .toByteArray(),
        )

        val lista = repositorioSemCache("ja-JP").episodios("serie-1").filter { it.numero > 0 }

        assertEquals("2026-12-13T06:58:07Z", lista.first().vistoEm) // o mais novo entre os áudios
        assertEquals("ep2-ja", episodioParaContinuar(lista)?.id)
    }

    @Test
    fun episodioParaContinuarPulaOTerminadoEAguentaListaSemData() {
        fun ep(n: Int, visto: String? = null, fim: Boolean = false, seg: Int = 0) =
            Episodio("e$n", "a", 1, n, "E$n", 1440, "", progressoSeg = seg, vistoEm = visto, terminado = fim)

        assertEquals("e3", episodioParaContinuar(listOf(ep(1, "2026-01-01"), ep(2, "2026-01-02", fim = true), ep(3)))?.id)
        assertEquals("e2", episodioParaContinuar(listOf(ep(1), ep(2, "2026-01-02", fim = true)))?.id)
        assertEquals("e2", episodioParaContinuar(listOf(ep(1), ep(2, seg = 9)))?.id)
        assertEquals("e1", episodioParaContinuar(listOf(ep(1), ep(2)))?.id)
        assertEquals(null, episodioParaContinuar(emptyList()))
    }

    /** [quantos] episódios com 5 dublagens cada, ids e<n>-ja, e<n>-pt... */
    private fun serieLonga(quantos: Int) {
        val um = JSONObject(resposta("catalogo/episodios_versions.json")).getJSONArray("data").getJSONObject(0)
        val muitos = org.json.JSONArray()
        for (n in 1..quantos) {
            muitos.put(JSONObject(um.toString().replace("ep1-", "e$n-")).put("episode_number", n))
        }
        transporte.respostas += json("catalogo/temporadas_versions.json")
        transporte.respostas += RespostaHttpCrua(
            200, JSONObject().put("data", muitos).put("total", quantos).toString().toByteArray(),
        )
    }

    private fun comPlayhead(id: String, segundos: Int) = RespostaHttpCrua(
        200, """{"data":[{"content_id":"$id","playhead":$segundos}]}""".toByteArray(),
    )

    private fun pedidosDeProgresso() = transporte.pedidos.filter { it.url.contains("/playheads") }

    @Test
    fun loteDeProgressoComFalhaNaoDerrubaOsOutrosNemDeixaGravarPorCima() = runBlocking {
        entrarNoPerfil("perfil-teste")
        serieLonga(20) // 100 ids, 2 lotes
        transporte.respostas += comPlayhead("e2-ja", 90)
        transporte.respostas += RespostaHttpCrua(404, "{}".toByteArray())

        val lista = repositorioSemCache("ja-JP").episodios("serie-1")

        assertEquals(90, lista.single { it.numero == 2 }.progressoSeg)
        val semLeitura = pedidosDeProgresso()[1].url.substringAfter("content_ids=").split(",").first()
        val fonte = FonteStreamCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, limpeza = LimpezaUnica())
        fun gravacoes() = pedidosDeProgresso().count { it.metodo == "POST" }

        // Salvo mais adiante: não grava. Sem conseguir ler: também não.
        transporte.respostas += comPlayhead(semLeitura, 900)
        fonte.salvarProgresso(semLeitura, 30)
        transporte.respostas += RespostaHttpCrua(404, "{}".toByteArray())
        fonte.salvarProgresso(semLeitura, 30)
        assertEquals(0, gravacoes())

        // Passou do salvo: grava e volta ao normal, sem nova leitura.
        transporte.respostas += comPlayhead(semLeitura, 900)
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        fonte.salvarProgresso(semLeitura, 950)
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        val antes = pedidosDeProgresso().size
        fonte.salvarProgresso(semLeitura, 960)
        assertEquals(2, gravacoes())
        assertEquals(antes + 1, pedidosDeProgresso().size)
    }

    @Test
    fun guardaLeOPlayheadEmItemsESaiLimpaAsMarcas() = runBlocking {
        entrarNoPerfil("perfil-teste")
        val fonte = FonteStreamCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, limpeza = LimpezaUnica())
        sessao.progressoNaoLido.add(sessao.chaveDoProgresso("ep-1"))

        transporte.respostas += RespostaHttpCrua(
            200, """{"items":[{"content_id":"ep-1","playhead":900}]}""".toByteArray(),
        )
        fonte.salvarProgresso("ep-1", 30)
        assertTrue(pedidosDeProgresso().none { it.metodo == "POST" })

        transporte.respostas += RespostaHttpCrua(200, """{"items":[]}""".toByteArray())
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        fonte.salvarProgresso("ep-1", 30)
        assertEquals(1, pedidosDeProgresso().count { it.metodo == "POST" })

        sessao.progressoNaoLido.add(sessao.chaveDoProgresso("ep-2"))
        sessao.sair()
        assertTrue(sessao.progressoNaoLido.isEmpty())
    }

    @Test
    fun serieLongaRespeitaOTetoELeOQueOHistoricoMostra() = runBlocking {
        entrarNoPerfil("perfil-teste")
        serieLonga(400) // 2000 ids
        transporte.respostas += RespostaHttpCrua(200, """{"data":[{"panel":{"id":"e390-fr"}}]}""".toByteArray())
        repeat(20) { transporte.respostas += json("catalogo/playheads_vazio.json") }

        assertEquals(400, repositorioSemCache("ja-JP").episodios("serie-1").size)

        assertEquals(20, pedidosDeProgresso().size)
        val lidos = pedidosDeProgresso().flatMap { it.url.substringAfter("content_ids=").split(",") }.toSet()
        assertTrue("e390-fr" in lidos && "e400-ja" in lidos && "e400-pt" in lidos)
        assertTrue("e400-en" !in lidos)
        assertTrue(sessao.chaveDoProgresso("e400-en") in sessao.progressoNaoLido)
    }

    @Test
    fun especiaisSemNumeroNaoColapsam() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_especiais.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")
        assertEquals(2, repositorio().episodios("serie-1").size)
    }

    @Test
    fun episodiosPaginaAteOTotal() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_pagina1.json")
        transporte.respostas += json("catalogo/episodios_pagina2.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")
        val repo = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, tamanhoPagina = 2)
        assertEquals(3, repo.episodios("serie-1").size)
        assertEquals(2, transporte.pedidos.count { it.url.contains("/seasons/temp-1/episodes") })
        assertTrue(transporte.pedidos.any { it.url.contains("start=0") })
        assertTrue(transporte.pedidos.any { it.url.contains("start=2") })
    }

    @Test
    fun episodiosDeduplicamVersoesDeAudioDoMesmoNumero() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_bc.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")

        val lista = repositorio().episodios("serie-bc")

        assertEquals(listOf(1, 2), lista.map { it.numero })
        assertEquals(lista.size, lista.map { it.id }.distinct().size)
    }

    @Test
    fun episodioUsaAImagemQueCobreOCard() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/temporadas_uma.json")
        transporte.respostas += json("catalogo/episodios_imagens.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")

        assertEquals(
            "https://static.crunchyroll.com/assets/ep/ep-1-640.jpg",
            repositorio().episodios("serie-1").single().miniatura,
        )
    }

    @Test
    fun melhorImagemEscolheAMenorQueCobreOAlvo() {
        val repo = repositorio()
        val objeto = JSONObject(
            """{"images":{"poster_tall":[[
                {"source":"https://static.crunchyroll.com/120.jpg","width":120},
                {"source":"https://static.crunchyroll.com/240.jpg","width":240},
                {"source":"https://static.crunchyroll.com/360.jpg","width":360},
                {"source":"https://static.crunchyroll.com/480.jpg","width":480},
                {"source":"https://static.crunchyroll.com/640.jpg","width":640},
                {"source":"https://static.crunchyroll.com/1920.jpg","width":1920}
            ]]}}""",
        )
        assertEquals(
            "https://static.crunchyroll.com/360.jpg",
            repo.melhorImagem(objeto, dev.krunchytv.tv.dados.LargurasImagem.POSTER, "poster_tall"),
        )
        assertEquals(
            "https://static.crunchyroll.com/640.jpg",
            repo.melhorImagem(objeto, dev.krunchytv.tv.dados.LargurasImagem.CARTAO, "poster_tall"),
        )
        assertEquals(
            "https://static.crunchyroll.com/1920.jpg",
            repo.melhorImagem(objeto, dev.krunchytv.tv.dados.LargurasImagem.BANNER, "poster_tall"),
        )
        // Nenhuma cobre um alvo gigante: cai na maior.
        assertEquals(
            "https://static.crunchyroll.com/1920.jpg",
            repo.melhorImagem(objeto, 3000, "poster_tall"),
        )
    }

    @Test
    fun melhorImagemProcuraEmOutraChaveQuandoAPrimeiraNaoCobreOAlvo() {
        val repo = repositorio()
        val objeto = JSONObject(
            """{"images":{
                "poster_wide":[[{"source":"https://static.crunchyroll.com/wide-160.jpg","width":160}]],
                "thumbnail":[[{"source":"https://static.crunchyroll.com/thumb-640.jpg","width":640}]]
            }}""",
        )
        // A primeira chave só tem 160: para o card da Busca, vale a miniatura de 640.
        assertEquals(
            "https://static.crunchyroll.com/thumb-640.jpg",
            repo.melhorImagem(objeto, dev.krunchytv.tv.dados.LargurasImagem.CARTAO, "poster_wide", "thumbnail"),
        )
    }

    @Test
    fun melhorImagemMantemAPrioridadeDaChaveQuandoElaCobreOAlvo() {
        val repo = repositorio()
        val objeto = JSONObject(
            """{"images":{
                "poster_wide":[[{"source":"https://static.crunchyroll.com/wide-600.jpg","width":600}]],
                "thumbnail":[[{"source":"https://static.crunchyroll.com/thumb-640.jpg","width":640}]]
            }}""",
        )
        assertEquals(
            "https://static.crunchyroll.com/wide-600.jpg",
            repo.melhorImagem(objeto, dev.krunchytv.tv.dados.LargurasImagem.CARTAO, "poster_wide", "thumbnail"),
        )
    }

    @Test
    fun seasonDisplayNumberZeroCaiNoSeasonNumber() = runBlocking {
        entrar()
        // O número vem da lista de temporadas (display 0 cai no season_number) e vale para o episódio.
        transporte.respostas += json("catalogo/temporadas_display_zero.json")
        transporte.respostas += json("catalogo/episodios_display_zero.json")
        transporte.respostas += json("catalogo/playheads_vazio.json")
        assertEquals(7, repositorio().episodios("serie-1").single().temporada)
    }
}
