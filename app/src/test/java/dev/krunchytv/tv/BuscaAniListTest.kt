package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.AnimeLigado
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.BuscaAniList
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.dados.TransporteAniList
import dev.krunchytv.tv.dados.TransporteAniListHttp
import dev.krunchytv.tv.dados.TransporteHttp
import java.io.IOException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Busca de personagens e estúdios no AniList, tudo com transporte falso. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BuscaAniListTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private fun obra(titulo: String, ano: Int, formato: String = "TV", romaji: String? = null, sinonimos: String = "") =
        """{"format":"$formato","startDate":{"year":$ano},"title":{"english":"$titulo","romaji":${romaji?.let { "\"$it\"" } ?: "null"}},"synonyms":[$sinonimos]}"""

    private fun personagens(vararg itens: String) = """{"data":{"Page":{"characters":[${itens.joinToString(",")}]}}}"""

    private fun personagem(nome: String, imagem: String, vararg obras: String) =
        """{"name":{"full":"$nome"},"image":{"large":"$imagem"},"media":{"nodes":[${obras.joinToString(",")}]}}"""

    private fun estudios(vararg itens: String) = """{"data":{"Page":{"studios":[${itens.joinToString(",")}]}}}"""

    // ---------------------------------------------------------------- AniList sozinho

    @Test
    fun personagemTrazNomeImagemEAnimes() = runBlocking {
        val busca = BuscaAniList(
            { RespostaHttpCrua(200, personagens(
                personagem("Pessoa Fictícia", "https://s4.anilist.co/file/a.png", obra("Anime Um", 2019), obra("Anime Dois", 2021)),
            ).toByteArray()) },
        )
        val r = busca.buscar("pessoa", TipoBuscaAniList.PERSONAGEM).single()
        assertEquals("Pessoa Fictícia", r.nome)
        assertEquals("https://s4.anilist.co/file/a.png", r.imagem)
        assertEquals(listOf("Anime Um" to 2019, "Anime Dois" to 2021), r.obras.map { it.titulo to it.ano })
    }

    @Test
    fun estudioNaoTemImagemEImagemDeOutroHostEDescartada() = runBlocking {
        val busca = BuscaAniList({ req ->
            if ("studios" in JSONObject(req).getString("query")) {
                RespostaHttpCrua(200, estudios("""{"name":"Estúdio Fictício","media":{"nodes":[${obra("Anime Um", 2019)}]}}""").toByteArray())
            } else {
                RespostaHttpCrua(200, personagens(personagem("Quem", "https://exemplo.test/x.png")).toByteArray())
            }
        })
        val estudio = busca.buscar("estudio", TipoBuscaAniList.ESTUDIO).single()
        assertEquals("Estúdio Fictício" to null, estudio.nome to estudio.imagem)
        assertNull(busca.buscar("quem", TipoBuscaAniList.PERSONAGEM).single().imagem)
    }

    @Test
    fun soOTextoBuscadoSaiNoCorpo() = runBlocking {
        val corpos = mutableListOf<String>()
        val busca = BuscaAniList({ corpos += it; RespostaHttpCrua(200, personagens().toByteArray()) })
        busca.buscar("  texto   buscado ", TipoBuscaAniList.PERSONAGEM)
        val variaveis = JSONObject(corpos.single()).getJSONObject("variables")
        assertEquals(listOf("busca"), variaveis.keys().asSequence().toList())
        assertEquals("texto buscado", variaveis.getString("busca"))
    }

    @Test
    fun textoCurtoOuVazioNaoFazChamada() = runBlocking {
        var chamadas = 0
        val busca = BuscaAniList({ chamadas++; RespostaHttpCrua(200, personagens().toByteArray()) })
        assertTrue(busca.buscar("", TipoBuscaAniList.PERSONAGEM).isEmpty())
        assertTrue(busca.buscar("  a ", TipoBuscaAniList.ESTUDIO).isEmpty())
        assertEquals(0, chamadas)
    }

    @Test
    fun limite429BloqueiaAsProximasAteOTempoPassar() = runBlocking {
        var agora = 1_000_000L
        var chamadas = 0
        val busca = BuscaAniList({ chamadas++; RespostaHttpCrua(429, ByteArray(0), retryAfterSeg = 30) }, { agora })
        fun codigo() = runBlocking { runCatching { busca.buscar("pessoa", TipoBuscaAniList.PERSONAGEM) }.exceptionOrNull() as ErroDados }

        assertEquals(CodigoErro.ANILIST_LIMITE, codigo().codigo)
        assertEquals(CodigoErro.ANILIST_LIMITE, codigo().codigo)
        agora += 29_000
        assertEquals(CodigoErro.ANILIST_LIMITE, codigo().codigo)
        assertEquals(1, chamadas) // nada foi enviado durante a espera
        agora += 2_000
        codigo()
        assertEquals(2, chamadas)
    }

    @Test
    fun falhasViramMensagemLegivelSemDadoNenhum() = runBlocking {
        suspend fun codigoDe(limiteMs: Long = 10_000, transporte: TransporteAniList): ErroDados =
            runCatching { BuscaAniList(transporte, limiteMs = limiteMs).buscar("pessoa", TipoBuscaAniList.PERSONAGEM) }
                .exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.ANILIST_INDISPONIVEL, codigoDe { RespostaHttpCrua(500, ByteArray(0)) }.codigo)
        assertEquals(CodigoErro.ANILIST_INDISPONIVEL, codigoDe { throw IOException("sem rede") }.codigo)
        assertEquals(CodigoErro.ANILIST_TEMPO, codigoDe { throw SocketTimeoutException() }.codigo)
        // Travou: o limite do pedido inteiro corta.
        assertEquals(CodigoErro.ANILIST_TEMPO, codigoDe(50) { delay(10_000); RespostaHttpCrua(200, ByteArray(0)) }.codigo)
        // Resposta que não é a esperada, sem repetir o corpo na mensagem nem na causa.
        val segredo = "texto-que-nao-pode-aparecer"
        val invalida = codigoDe { RespostaHttpCrua(200, """{"data":{"Page":$segredo""".toByteArray()) }
        assertEquals(CodigoErro.ANILIST_RESPOSTA, invalida.codigo)
        assertNull(invalida.cause)
        assertFalse(segredo in invalida.message.orEmpty())
        assertEquals(CodigoErro.ANILIST_RESPOSTA, codigoDe { RespostaHttpCrua(200, """{"errors":[{"message":"x"}],"data":null}""".toByteArray()) }.codigo)
        CodigoErro.entries.filter { it.name.startsWith("ANILIST") }.forEach {
            assertTrue(it.id, it.mensagem.isNotBlank() && it.id.startsWith("KTV-NET-"))
        }
    }

    // ---------------------------------------------------------------- transporte real, servidor local

    @Test
    fun transporteRealMandaSoOCorpoEUmUserAgentFixo() = runBlocking {
        val cabecalhos = mutableMapOf<String, String>()
        var corpoRecebido = ""
        val servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        servidor.createContext("/") { troca ->
            troca.requestHeaders.forEach { (k, v) -> cabecalhos[k.lowercase()] = v.joinToString() }
            corpoRecebido = troca.requestBody.readBytes().decodeToString()
            troca.responseHeaders.add("Retry-After", "7")
            troca.sendResponseHeaders(429, -1)
            troca.close()
        }
        servidor.start()
        try {
            val resposta = TransporteAniListHttp("http://127.0.0.1:${servidor.address.port}/").postar("""{"a":1}""")
            assertEquals(429, resposta.codigo)
            assertEquals(7L, resposta.retryAfterSeg)
            assertEquals("""{"a":1}""", corpoRecebido)
            assertEquals("KrunchyTV", cabecalhos["user-agent"])
            assertNull(cabecalhos["authorization"])
            assertNull(cabecalhos["cookie"])
            assertTrue(cabecalhos.keys.none { it.startsWith("etp") || it.startsWith("x-") })
        } finally {
            servidor.stop(0)
        }
    }

    @Test
    fun transporteRealCortaPeloTempoDeLeitura() = runBlocking {
        val servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        servidor.createContext("/") { troca ->
            Thread.sleep(600)
            runCatching { troca.sendResponseHeaders(200, -1); troca.close() }
        }
        servidor.start()
        try {
            val busca = BuscaAniList(TransporteAniListHttp("http://127.0.0.1:${servidor.address.port}/", lerMs = 100))
            val erro = runCatching { busca.buscar("pessoa", TipoBuscaAniList.PERSONAGEM) }.exceptionOrNull() as ErroDados
            assertEquals(CodigoErro.ANILIST_TEMPO, erro.codigo)
        } finally {
            servidor.stop(0)
        }
    }

    // ---------------------------------------------------------------- casamento com o catálogo

    private val buscasNaCrunchyroll = mutableListOf<String>()
    private var emVoo = 0
    private var maxEmVoo = 0
    private var crunchyroll: (String) -> String = { """{"data":[]}""" }
    private var corposDoAniList = mutableListOf<String>()
    private var limitar429 = false
    private var agora = 1_000_000L

    private val transporte = TransporteHttp { req ->
        when {
            req.url.contains("/auth/v1/token") -> RespostaHttpCrua(
                200,
                """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia","profile_id":"perfil-ficticio"}""".toByteArray(),
            )
            req.url.contains("/discover/search") -> {
                val q = java.net.URLDecoder.decode(req.url.substringAfter("q=").substringBefore("&"), "UTF-8")
                buscasNaCrunchyroll += q
                if (limitar429) return@TransporteHttp RespostaHttpCrua(429, ByteArray(0))
                emVoo++
                maxEmVoo = maxOf(maxEmVoo, emVoo)
                try {
                    delay(5)
                    RespostaHttpCrua(200, crunchyroll(q).toByteArray())
                } finally {
                    emVoo--
                }
            }
            else -> error("rota não prevista: ${req.url}")
        }
    }

    private fun serie(id: String, titulo: String, ano: Int) =
        """{"id":"$id","type":"series","title":"$titulo","series_metadata":{"series_launch_year":$ano}}"""

    private fun encontrados(vararg series: String) = """{"data":[{"type":"series","items":[${series.joinToString(",")}]}]}"""

    private fun repositorio(aniList: TransporteAniList): RepositorioCrunchyroll {
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(
                ArmazenamentoMemoria(),
                AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
            ),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("login.ficticio@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao,
            buscaAniList = BuscaAniList({ corpo -> corposDoAniList += corpo; aniList.postar(corpo) }),
            relogio = { agora },
        )
    }

    @Test
    fun soOferecAbrirOQueCasaComSegurancaComOCatalogo() = runBlocking {
        crunchyroll = { q ->
            when (q) {
                "Anime Um" -> encontrados(serie("cr-1", "Anime Um", 2019), serie("cr-x", "Anime Um Especial", 2019))
                "Anime Dois" -> encontrados(serie("cr-2", "Anime Dois", 2010)) // ano muito diferente
                "Anime Tres" -> encontrados(serie("cr-3a", "Anime Tres", 2020), serie("cr-3b", "ANIME TRES!", 2020)) // ambíguo
                "Anime Quatro" -> encontrados(serie("cr-4", "Anime Quatro", 2020)) // OVA no AniList
                "Anime Cinco" -> encontrados(serie("cr-5", "Nome Diferente", 2020))
                else -> encontrados(serie("cr-6", "Título Original Seis", 2018)) // casa pelo romaji
            }
        }
        val repo = repositorio({
            RespostaHttpCrua(200, personagens(
                personagem(
                    "Pessoa", "https://s4.anilist.co/a.png",
                    obra("Anime Um", 2019), obra("Anime Dois", 2020), obra("Anime Tres", 2020),
                    obra("Anime Quatro", 2020, "OVA"), obra("Anime Cinco", 2020),
                    obra("Six", 2019, romaji = "Título Original Seis"),
                ),
            ).toByteArray())
        })

        val animes = repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM).single().animes

        assertEquals(
            listOf(
                AnimeLigado("Anime Um", 2019, "cr-1"),
                AnimeLigado("Anime Dois", 2020, null),
                AnimeLigado("Anime Tres", 2020, null),
                AnimeLigado("Anime Quatro", 2020, null),
                AnimeLigado("Anime Cinco", 2020, null),
                AnimeLigado("Six", 2019, "cr-6"),
            ),
            animes.map { AnimeLigado(it.titulo, it.ano, it.animeId) },
        )
        assertTrue("todos foram procurados de verdade", animes.all { it.procurado })
    }

    @Test
    fun nadaDaContaVaiParaOAniList() = runBlocking {
        val repo = repositorio({ RespostaHttpCrua(200, personagens(personagem("Pessoa", "https://s4.anilist.co/a.png", obra("Anime Um", 2019))).toByteArray()) })
        repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM)
        val corpo = corposDoAniList.single()
        listOf("conta-ficticia", "perfil-ficticio", "login.ficticio", "example.com", "acesso", "refresh", "aparelho-ficticio")
            .forEach { assertFalse(it, it in corpo) }
    }

    @Test
    fun limitaOsPedidosNaCrunchyrollEOParalelismo() = runBlocking {
        val muitas = (1..20).map { obra("Anime $it", 2020) }.toTypedArray()
        val repo = repositorio({ RespostaHttpCrua(200, estudios("""{"name":"E","media":{"nodes":[${muitas.take(6).joinToString(",")}]}}""", """{"name":"F","media":{"nodes":[${muitas.drop(6).take(6).joinToString(",")}]}}""", """{"name":"G","media":{"nodes":[${muitas.drop(12).take(6).joinToString(",")}]}}""").toByteArray()) })

        val r = repo.buscarNoAniList("estudio", TipoBuscaAniList.ESTUDIO)

        assertEquals(12, buscasNaCrunchyroll.size) // 18 obras, teto de 12
        assertTrue("em voo: $maxEmVoo", maxEmVoo <= 2)
        assertEquals(18, r.sumOf { it.animes.size })
        // Os 12 primeiros foram procurados; os 6 fora do teto NÃO foram: a tela não pode dizer "não existe".
        val todas = r.flatMap { it.animes }
        assertEquals(12, todas.count { it.procurado })
        assertTrue(todas.filter { !it.procurado }.all { it.animeId == null })
    }

    @Test
    fun obraForaDoTetoEProcuradaNoCliqueComOMesmoCasamento() = runBlocking {
        crunchyroll = { q -> if (q == "Anime 13") encontrados(serie("cr-13", "Anime 13", 2020)) else encontrados() }
        val muitas = (1..18).map { obra("Anime $it", 2020) }
        val repo = repositorio({ RespostaHttpCrua(200, estudios("""{"name":"E","media":{"nodes":[${muitas.take(6).joinToString(",")}]}}""", """{"name":"F","media":{"nodes":[${muitas.drop(6).take(6).joinToString(",")}]}}""", """{"name":"G","media":{"nodes":[${muitas.drop(12).take(6).joinToString(",")}]}}""").toByteArray()) })
        val g = repo.buscarNoAniList("estudio", TipoBuscaAniList.ESTUDIO).last().animes
        assertFalse(g[0].procurado)
        val existe = repo.procurarObraAniList(g[0])
        assertEquals("cr-13", existe.animeId)
        assertTrue(existe.procurado)
        val naoExiste = repo.procurarObraAniList(g[1]) // "Anime 14"
        assertEquals(null, naoExiste.animeId)
        assertTrue("procurado e não achado", naoExiste.procurado)
    }

    @Test
    fun procuraNoCliqueFalhaCom429ENaoMarcaProcuradoENovaTentativaDepoisDaEspera() = runBlocking {
        crunchyroll = { encontrados(serie("cr-1", "Anime Um", 2019)) }
        val repo = repositorio({ RespostaHttpCrua(200, personagens(personagem("Pessoa", "https://s4.anilist.co/a.png", obra("Anime Um", 2019))).toByteArray()) })
        limitar429 = true
        val obra = repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM).single().animes.single()
        assertFalse("429 na busca: não procurado", obra.procurado)
        val erro = runCatching { repo.procurarObraAniList(obra) }.exceptionOrNull() as ErroDados
        assertTrue(erro.codigo == CodigoErro.LIMITE || erro.status == 429)
        val pedidos = buscasNaCrunchyroll.size
        val ainda = runCatching { repo.procurarObraAniList(obra) }.exceptionOrNull()
        assertTrue("dentro da espera nada é enviado", ainda is ErroDados && buscasNaCrunchyroll.size == pedidos)
        limitar429 = false
        agora += 6_000
        val achou = repo.procurarObraAniList(obra)
        assertEquals("cr-1", achou.animeId)
        assertTrue(achou.procurado)
    }

    @Test
    fun limiteDaCrunchyrollParaOsPedidosSeguintes() = runBlocking {
        crunchyroll = { error("não é usado") }
        val chamadas = mutableListOf<String>()
        val transporteLimitado = TransporteHttp { req ->
            if (req.url.contains("/discover/search")) {
                chamadas += req.url
                RespostaHttpCrua(429, ByteArray(0))
            } else {
                transporte.executar(req)
            }
        }
        val sessao = SessaoCrunchyroll(
            transporteLimitado,
            SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        sessao.entrarComSenha("login.ficticio@example.com", "senha-ficticia")
        val obras = (1..8).map { obra("Anime $it", 2020) }
        val repo = RepositorioCrunchyroll(
            ClienteCrunchyroll(transporteLimitado, sessao), sessao,
            buscaAniList = BuscaAniList({ RespostaHttpCrua(200, estudios("""{"name":"E","media":{"nodes":[${obras.joinToString(",")}]}}""").toByteArray()) }),
        )

        val r = repo.buscarNoAniList("estudio", TipoBuscaAniList.ESTUDIO).single()

        // Mostra o que veio do AniList, sem id, e para de pedir depois do primeiro 429.
        assertEquals(6, r.animes.size)
        assertTrue(r.animes.all { it.animeId == null })
        assertTrue("o que não foi procurado não é dado como inexistente", r.animes.any { !it.procurado })
        assertTrue("pedidos: ${chamadas.size}", chamadas.size <= 2)
    }

    @Test
    fun mesmaBuscaDuasVezesFalaComOAniListUmaVez() = runBlocking {
        crunchyroll = { encontrados() }
        val repo = repositorio({ RespostaHttpCrua(200, personagens(personagem("Pessoa", "https://s4.anilist.co/a.png", obra("Anime Um", 2019))).toByteArray()) })
        repo.buscarNoAniList("Pessoa", TipoBuscaAniList.PERSONAGEM)
        repo.buscarNoAniList(" pessoa ", TipoBuscaAniList.PERSONAGEM)
        assertEquals(1, corposDoAniList.size)
        assertEquals(1, buscasNaCrunchyroll.size)
    }

    @Test
    fun erroDoAniListSaiDoRepositorioComAMensagemLegivel() = runBlocking {
        val repo = repositorio({ RespostaHttpCrua(429, ByteArray(0)) })
        val erro = runCatching { repo.buscarNoAniList("pessoa", TipoBuscaAniList.PERSONAGEM) }.exceptionOrNull() as ErroDados
        assertEquals(CodigoErro.ANILIST_LIMITE, erro.codigo)
        assertEquals(CodigoErro.ANILIST_LIMITE.mensagem, erro.message)
    }
}
