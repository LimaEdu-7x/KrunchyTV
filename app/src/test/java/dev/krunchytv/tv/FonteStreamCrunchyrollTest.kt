package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.dados.PublicacaoWatchNext
import dev.krunchytv.tv.dados.LimpezaUnica
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.SessoesAbertas
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.baixarTexto
import dev.krunchytv.tv.dados.baixarTextoDeLegenda
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FonteStreamCrunchyrollTest {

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
        var aoExecutar: (RequisicaoHttp) -> Unit = {}
        /** Como o transporte real, suspende antes de responder: um cancelamento interrompe. */
        var suspende = false
        /** Pedido que nunca responde. */
        var pendura: (RequisicaoHttp) -> Boolean = { false }
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            aoExecutar(requisicao)
            if (suspende) yield()
            if (pendura(requisicao)) awaitCancellation()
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

    private val disco = ArmazenamentoMemoria()
    private val cifra = AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))

    /** Instância nova sobre o mesmo [disco]: o app reaberto. */
    private fun abertas() = SessoesAbertas(disco, cifra) { agora }

    private fun fonte(
        maxBifBytes: Int = 32 * 1024 * 1024,
        abertas: SessoesAbertas? = null,
        baixarLegenda: (suspend (String) -> String?)? = null,
        publicacaoWatchNext: PublicacaoWatchNext? = null,
        logar: (String) -> Unit = {},
    ) =
        FonteStreamCrunchyroll(
            ClienteCrunchyroll(transporte, sessao),
            sessao,
            maxBifBytes = maxBifBytes,
            logar = logar,
            abertas = abertas,
            limpeza = LimpezaUnica(), // cada fonte() é um processo novo
            baixarLegenda = baixarLegenda,
            publicacaoWatchNext = publicacaoWatchNext,
        )

    @Test
    fun logaSoOResultadoSemSegredo() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, byteArrayOf(9, 8, 7))
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte { registros += it }

        val stream = fonte.abrirStream("ep-1")
        fonte.obterLicenca(stream, byteArrayOf(1))
        fonte.manterVivo(stream, 10)
        fonte.encerrarStream(stream)

        assertEquals(
            listOf("abrirStream ok", "licenca ok", "keepAlive ok", "encerrarStream ok"),
            registros,
        )
        semSegredo(registros)
    }

    @Test
    fun logaErroDoAbrirComCodigoSemSegredo() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        runCatching { fonte { registros += it }.abrirStream("ep-1") }

        assertEquals(listOf("abrirStream erro(KTV-CR-04)"), registros)
        semSegredo(registros)
    }

    @Test
    fun logaErroDaLicenca() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        val fonte = fonte { registros += it }
        val stream = fonte.abrirStream("ep-1")

        runCatching { fonte.obterLicenca(stream, byteArrayOf(1)) }

        assertEquals(listOf("abrirStream ok", "licenca erro(KTV-CR-04)"), registros)
        semSegredo(registros)
    }

    @Test
    fun logaErroDoKeepAlive() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        val fonte = fonte { registros += it }
        val stream = fonte.abrirStream("ep-1")

        runCatching { fonte.manterVivo(stream, 10) }

        assertEquals(listOf("abrirStream ok", "keepAlive erro(KTV-CR-04)"), registros)
        semSegredo(registros)
    }

    @Test
    fun logaErroDoEncerrar() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        val fonte = fonte { registros += it }
        val stream = fonte.abrirStream("ep-1")

        runCatching { fonte.encerrarStream(stream) }

        assertEquals(listOf("abrirStream ok", "encerrarStream erro(KTV-CR-04)"), registros)
        semSegredo(registros)
    }

    @Test
    fun abrirOutroEpisodioLiberaOTokenAnterior() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE do anterior
        transporte.respostas += json("player/play.json")
        val fonte = fonte()

        fonte.abrirStream("ep-1")
        fonte.abrirStream("ep-2")

        val delete = transporte.pedidos.single { it.metodo == "DELETE" }
        assertTrue(delete.url.endsWith("/v1/token/ep-1/token-play-ficticio"))
    }

    @Test
    fun abrirComTokenSemUrlLiberaOToken() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, """{"token":"token-orfao","url":""}""".toByteArray())
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val erro = runCatching { fonte().abrirStream("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
        assertTrue(transporte.pedidos.any { it.metodo == "DELETE" && it.url.contains("token-orfao") })
    }

    @Test
    fun miniaturaEmLeOBifECacheia() = runBlocking {
        val jpeg1 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 0xFF.toByte(), 0xD9.toByte())
        val jpeg2 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9, 10, 11, 12, 13, 14, 15, 16, 0xFF.toByte(), 0xD9.toByte())
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, bifDeTeste(jpeg1, jpeg2))
        val fonte = fonte()
        fonte.abrirStream("ep-1")

        val primeira = fonte.miniaturaEm(1500)
        val segunda = fonte.miniaturaEm(1500)

        assertArrayEquals(jpeg2, primeira)
        assertArrayEquals(jpeg2, segunda)
        assertEquals(1, transporte.pedidos.count { it.url.contains("ep-1.bif") })
    }

    @Test
    fun miniaturaEmSemBifsDevolveNull() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_sem_limites.json")
        val fonte = fonte()
        fonte.abrirStream("ep-1")

        assertNull(fonte.miniaturaEm(0))
    }

    @Test
    fun miniaturaEmVoltaANullQuandoOMesmoEpisodioReabreSemBif() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json") // tem bifs
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE da sessão anterior
        transporte.respostas += json("player/play_sem_limites.json") // sem bifs
        val fonte = fonte()
        fonte.abrirStream("ep-1")
        fonte.abrirStream("ep-1")

        assertNull(fonte.miniaturaEm(0))
        assertTrue(transporte.pedidos.none { it.url.endsWith(".bif") })
    }

    @Test
    fun miniaturaEmRespeitaOTetoDeTamanho() = runBlocking {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 0xFF.toByte(), 0xD9.toByte())
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, bifDeTeste(jpeg))
        val fonte = fonte(maxBifBytes = 10)
        fonte.abrirStream("ep-1")

        assertNull(fonte.miniaturaEm(0))
        assertNull(fonte.miniaturaEm(0)) // a falha fica lembrada: não baixa de novo

        val pedidosBif = transporte.pedidos.filter { it.url.contains("ep-1.bif") }
        assertEquals(1, pedidosBif.size)
        assertEquals(10, pedidosBif.single().tamanhoMaximo)
    }

    private fun bifDeTeste(vararg jpegs: ByteArray): ByteArray {
        val cabecalho = java.nio.ByteBuffer.allocate(20).order(java.nio.ByteOrder.BIG_ENDIAN)
        cabecalho.put(byteArrayOf(0x89.toByte(), 'B'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        cabecalho.putInt(0)
        cabecalho.putInt(jpegs.size)
        cabecalho.putInt(20)
        val indice = java.nio.ByteBuffer.allocate(12 * jpegs.size).order(java.nio.ByteOrder.BIG_ENDIAN)
        var deslocamento = 20 + 12 * jpegs.size
        jpegs.forEachIndexed { posicao, jpeg ->
            indice.putInt(posicao * 1000)
            indice.putInt(deslocamento)
            indice.putInt(jpeg.size)
            deslocamento += jpeg.size
        }
        return cabecalho.array() + indice.array() + jpegs.reduce { a, b -> a + b }
    }

    /** Nenhum texto logado pode ter token, conta, id ou URL. */
    private fun semSegredo(registros: List<String>) {
        for (texto in registros) {
            for (proibido in listOf("http", "token-play-ficticio", "accountid", "playbackGuid", "ep-1", "conta-ficticia")) {
                assertFalse("log vazou $proibido: $texto", texto.contains(proibido, ignoreCase = true))
            }
        }
    }

    @Test
    fun cabecalhosUsamOTokenAtualDepoisDoRefresh() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        val fonte = fonte()
        fonte.abrirStream("ep-1")
        assertEquals("Bearer acesso-ficticio", fonte.cabecalhosParaHost("www.crunchyroll.com")["Authorization"])

        agora += 10_000_000 // o token de 600 s venceu
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        fonte.salvarProgresso("ep-1", 10) // renova o access token

        assertEquals("Bearer acesso-renovado", fonte.cabecalhosParaHost("www.crunchyroll.com")["Authorization"])
    }

    @Test
    fun toStringMascaraCredenciaisDoManifesto() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")

        val texto = fonte().abrirStream("ep-1").toString()

        assertTrue(!texto.contains("accountid="))
        assertTrue(!texto.contains("playbackGuid="))
        assertTrue(!texto.contains("token-play-ficticio"))
        assertTrue(texto.contains("ep-1"))
    }

    @Test
    fun encerrarStreamFalhaNaoPrendeASessao() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        runCatching { fonte.encerrarStream(stream) }
        val antes = transporte.pedidos.size
        fonte.encerrarStream(stream)

        assertEquals(antes, transporte.pedidos.size)
    }

    @Test
    fun encerrarStreamSimultaneoApagaUmaVez() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        coroutineScope {
            launch { fonte.encerrarStream(stream) }
            launch { fonte.encerrarStream(stream) }
        }

        assertEquals(1, transporte.pedidos.count { it.metodo == "DELETE" })
    }

    @Test
    fun limiteDeTelasViraErroLegivel() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(420, ByteArray(0))

        val erro = runCatching { fonte().abrirStream("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.LIMITE_TELAS, (erro as ErroDados).codigo)
        assertTrue(erro.message!!.contains("telas"))
    }

    @Test
    fun limiteDeTelasNoCorpoViraErroLegivel() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"error":"TOO_MANY_ACTIVE_STREAMS"}""".toByteArray(),
        )

        val erro = runCatching { fonte().abrirStream("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.LIMITE_TELAS, (erro as ErroDados).codigo)
    }

    @Test
    fun limiteDeTelasEmErroHttpViraErroLegivel() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            403,
            """{"error":"TOO_MANY_ACTIVE_STREAMS"}""".toByteArray(),
        )

        val erro = runCatching { fonte().abrirStream("ep-1") }.exceptionOrNull()

        assertEquals(CodigoErro.LIMITE_TELAS, (erro as ErroDados).codigo)
    }

    @Test
    fun abrirStreamMontaManifestoLegendasEAudios() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")

        val stream = fonte().abrirStream("ep-1")

        assertEquals("ep-1", stream.episodioId)
        assertEquals(120, stream.renovarSeg)
        assertTrue(
            stream.urlManifesto.startsWith(
                "https://cr-play-service.prd.crunchyrollsvc.com/v2/abc123/manifest.mpd",
            ),
        )
        assertTrue(stream.urlManifesto.contains("accountid=conta-ficticia"))
        assertTrue(stream.urlManifesto.contains("playbackGuid=token-play-ficticio"))
        assertEquals(listOf("pt-BR", "en-US", "pt-BR"), stream.legendas.map { it.idioma })
        assertEquals(
            listOf("Português (Brasil)", "Inglês (EUA)", "Português (Brasil)"),
            stream.legendas.map { it.nome },
        )
        assertEquals(listOf("ass", "vtt", "vtt"), stream.legendas.map { it.formato })
        assertEquals(listOf("legenda", "legenda", "cc"), stream.legendas.map { it.tipo })
        assertEquals(listOf("Japonês", "Português (Brasil)"), stream.audios)
        assertEquals("Japonês", stream.audioPadrao)
        assertEquals(listOf("ep-ja", "ep-pt"), stream.versoesAudio.map { it.episodioId })
        assertEquals(listOf("Japonês", "Português (Brasil)"), stream.versoesAudio.map { it.nome })
        assertEquals("ja-JP", stream.versoesAudio.single { it.emUso }.idioma)
        assertTrue(transporte.pedidos.last().url.endsWith("/v3/ep-1/tv/android_tv/play"))
    }

    @Test
    fun abrirStreamLePlayRealComLegendasEmMapaEVersoesComAudioLocale() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_real.json")

        val stream = fonte().abrirStream("ep-ja")

        // subtitles/captions vêm como mapa por idioma (com a entrada "none", que não entra).
        assertEquals(
            setOf("pt-BR|ass|legenda", "en-US|ass|legenda", "pt-BR|vtt|cc"),
            stream.legendas.map { "${it.idioma}|${it.formato}|${it.tipo}" }.toSet(),
        )
        assertTrue(stream.legendas.none { it.idioma == "none" })
        // versions usam audio_locale (snake_case), não audioLocale: sem isso o menu Áudio fica vazio.
        assertEquals(listOf("Japonês", "Português (Brasil)"), stream.versoesAudio.map { it.nome })
        assertEquals(listOf("ep-ja", "ep-pt"), stream.versoesAudio.map { it.episodioId })
        assertEquals("ja-JP", stream.versoesAudio.single { it.emUso }.idioma)
        assertEquals(listOf("Japonês", "Português (Brasil)"), stream.audios)
        assertEquals("Japonês", stream.audioPadrao)
    }

    @Test
    fun versaoEmUsoSemGuidIgualCaiNoAudioLocaleDaRaiz() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            javaClass.classLoader!!.getResourceAsStream("respostas/player/play_real.json")!!
                .bufferedReader().readText()
                .replace("\"audioLocale\": \"ja-JP\"", "\"audioLocale\": \"pt-BR\"")
                .toByteArray(),
        )

        val stream = fonte().abrirStream("ep-fora-da-lista")

        assertTrue(stream.versoesAudio.single { it.emUso }.idioma == "pt-BR")
        assertEquals("Português (Brasil)", stream.audioPadrao)
    }

    @Test
    fun abrirStreamTrazALegendaEmbutidaDoPlay() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_com_hardsub.json")

        val stream = fonte().abrirStream("ep-ja")

        // burnedInLocale: a legenda já está queimada no vídeo (docs/pesquisa/legendas_estilo.md).
        assertEquals("pt-BR", stream.legendaEmbutida)
        // A URL escolhida continua sendo a principal, não a do hardSubs.
        assertTrue(stream.urlManifesto.startsWith("https://cr-play-service.prd.crunchyrollsvc.com/v2/abc123/manifest.mpd"))
        assertTrue(!stream.urlManifesto.contains("hardsub"))
    }

    @Test
    fun audioLocaleDoPlayVemNasDuasGrafiasOuFicaNulo() = runBlocking {
        entrar()
        val play = resposta("player/play_real.json")
        val campo = Regex("\"audioLocale\"\\s*:\\s*\"ja-JP\"")
        suspend fun abrir(corpo: String): String? {
            transporte.respostas += RespostaHttpCrua(200, corpo.toByteArray())
            return fonte().abrirStream("ep-ja").audioLocale
        }

        assertEquals("ja-JP", abrir(play))
        assertEquals("ja-JP", abrir(campo.replace(play, "\"audio_locale\":\"ja-JP\"")))
        assertNull(abrir(campo.replace(play, "\"audioLocale\":\"\"")))
    }

    @Test
    fun semBurnedInLocaleALegendaEmbutidaFicaNula() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_real.json") // burnedInLocale: ""

        assertNull(fonte().abrirStream("ep-ja").legendaEmbutida)
    }

    @Test
    fun playSemOCampoBurnedInLocaleTambemFicaNulo() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json") // sem burnedInLocale

        assertNull(fonte().abrirStream("ep-1").legendaEmbutida)
    }

    @Test
    fun dubladaSemLegendaUsaAsDoOriginalEEncerraASessaoExtra() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_real.json") // original ep-ja
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE da extra

        val stream = fonte().abrirStream("ep-pt")

        assertEquals(setOf("pt-BR", "en-US"), stream.legendas.map { it.idioma }.toSet())
        assertTrue(stream.urlManifesto.contains("playbackGuid=token-dublada-ficticio"))
        assertEquals("pt-BR", stream.versoesAudio.single { it.emUso }.idioma)
        val (play, delete) = transporte.pedidos.takeLast(2)
        assertTrue(play.url.endsWith("/v3/ep-ja/tv/android_tv/play"))
        assertEquals("DELETE", delete.metodo)
        assertTrue(delete.url.endsWith("/v1/token/ep-ja/token-play-ficticio"))
        assertEquals(1, transporte.pedidos.count { it.metodo == "DELETE" })
    }

    @Test
    fun originalSemLegendaSegueSemLegendaEEncerraASessaoExtra() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte { registros += it }.abrirStream("ep-pt")

        assertTrue(stream.legendas.isEmpty())
        assertEquals("DELETE", transporte.pedidos.last().metodo)
        assertEquals(listOf("legendasOriginal vazio", "abrirStream ok"), registros)
    }

    @Test
    fun falhaNoPlayDoOriginalNaoDerrubaOStream() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += RespostaHttpCrua(420, ByteArray(0)) // limite de telas

        val stream = fonte { registros += it }.abrirStream("ep-pt")

        assertTrue(stream.legendas.isEmpty())
        assertEquals(listOf("legendasOriginal erro(${CodigoErro.LIMITE_TELAS.id})", "abrirStream ok"), registros)
        semSegredo(registros)
    }

    @Test
    fun cancelarDuranteABuscaDoOriginalEncerraAsDuasSessoes() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        var abertura: Job? = null
        transporte.aoExecutar = { if (it.url.contains("/v3/ep-ja/")) abertura!!.cancel() }
        val fonte = fonte()

        abertura = launch(start = CoroutineStart.LAZY) { fonte.abrirStream("ep-pt") }
        abertura.join()

        assertTrue(abertura.isCancelled)
        assertEquals(
            listOf("ep-ja/token-play-ficticio", "ep-pt/token-dublada-ficticio"),
            transporte.pedidos.filter { it.metodo == "DELETE" }.map { it.url.substringAfter("/v1/token/") },
        )
    }

    @Test
    fun originalIgualAVersaoAtualNaoFazPlayExtra() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json") // original: ep-ja

        val stream = fonte().abrirStream("ep-ja")

        assertTrue(stream.legendas.isEmpty())
        assertEquals(1, transporte.pedidos.count { it.url.endsWith("/play") })
        assertTrue(transporte.pedidos.none { it.metodo == "DELETE" })
    }

    @Test
    fun deleteDaSessaoExtraFalhandoMantemAsLegendasEAvisa() = runBlocking {
        val registros = mutableListOf<String>()
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0)) // DELETE da extra

        val stream = fonte { registros += it }.abrirStream("ep-pt")

        assertEquals(setOf("pt-BR", "en-US"), stream.legendas.map { it.idioma }.toSet())
        assertEquals(
            listOf("liberarSessao erro(KTV-CR-04)", "legendasOriginal ok", "abrirStream ok"),
            registros,
        )
        semSegredo(registros)
    }

    @Test
    fun cancelamentoVindoDoPlayExtraNaoEEngolido() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE da principal
        transporte.aoExecutar = { if (it.url.contains("/v3/ep-ja/")) throw CancellationException() }

        val erro = runCatching { fonte().abrirStream("ep-pt") }.exceptionOrNull()

        assertTrue(erro is CancellationException)
        assertTrue(transporte.pedidos.last().url.endsWith("/v1/token/ep-pt/token-dublada-ficticio"))
    }

    @Test
    fun cancelarDuranteOPlayEncerraASessaoAberta() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        var abertura: Job? = null
        transporte.aoExecutar = { if (it.url.endsWith("/play")) abertura!!.cancel() }
        val fonte = fonte()

        abertura = launch(start = CoroutineStart.LAZY) { fonte.abrirStream("ep-1") }
        abertura.join()

        assertTrue(abertura.isCancelled)
        assertTrue(transporte.pedidos.last().url.endsWith("/v1/token/ep-1/token-play-ficticio"))
        assertEquals("DELETE", transporte.pedidos.last().metodo)
    }

    @Test
    fun encerrarAtrasadoNaoDerrubaASessaoNovaDoMesmoEpisodio() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE da antiga
        transporte.respostas += RespostaHttpCrua(
            200,
            resposta("player/play.json").replace("token-play-ficticio", "token-novo-ficticio").toByteArray(),
        )
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte()
        val antigo = fonte.abrirStream("ep-1")
        val novo = fonte.abrirStream("ep-1")

        fonte.encerrarStream(antigo)
        fonte.encerrarStream(novo)

        assertEquals(
            listOf("ep-1/token-play-ficticio", "ep-1/token-novo-ficticio"),
            transporte.pedidos.filter { it.metodo == "DELETE" }.map { it.url.substringAfter("/v1/token/") },
        )
    }

    @Test
    fun cancelarAoFecharASessaoAnteriorTerminaODeleteENaoAbreOutra() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte()
        fonte.abrirStream("ep-1")
        var abertura: Job? = null
        transporte.suspende = true
        transporte.aoExecutar = { if (it.metodo == "DELETE") abertura!!.cancel() }

        abertura = launch(start = CoroutineStart.LAZY) { fonte.abrirStream("ep-2") }
        abertura.join()

        assertTrue(abertura.isCancelled)
        assertTrue(transporte.respostas.isEmpty()) // o DELETE chegou a ser respondido
        assertTrue(transporte.pedidos.none { it.url.contains("/v3/ep-2/") })
    }

    @Test
    fun trocarDeEpisodioLimpaOCacheDeBifDoAnterior() = runBlocking {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 0xFF.toByte(), 0xD9.toByte())
        val vazio = RespostaHttpCrua(200, ByteArray(0))
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, bifDeTeste(jpeg))
        transporte.respostas += vazio // DELETE ep-1
        transporte.respostas += json("player/play.json")
        transporte.respostas += vazio // DELETE ep-2
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, bifDeTeste(jpeg))
        val fonte = fonte()

        fonte.abrirStream("ep-1")
        fonte.miniaturaEm(0)
        fonte.abrirStream("ep-2")
        fonte.abrirStream("ep-1")
        assertArrayEquals(jpeg, fonte.miniaturaEm(0))

        assertEquals(2, transporte.pedidos.count { it.url.endsWith(".bif") })
    }

    @Test
    fun sessaoAbertaEGravadaCifradaEApagadaAoEncerrar() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte(abertas = abertas())

        val stream = fonte.abrirStream("ep-1")

        assertEquals(listOf("ep-1" to "token-play-ficticio"), abertas().listar().map { it.contentId to it.token })
        assertFalse(disco.valores.values.single().contains("token-play-ficticio"))

        fonte.encerrarStream(stream)

        assertTrue(abertas().listar().isEmpty())
        assertTrue(disco.valores.isEmpty())
    }

    @Test
    fun aoReabrirOAppAsSessoesGuardadasSaoEncerradasAntesDoPlay() = runBlocking {
        entrar()
        abertas().guardar("ep-velho", "token-velho")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        transporte.respostas += json("player/play.json")

        fonte(abertas = abertas()).abrirStream("ep-1")

        val (delete, play) = transporte.pedidos.takeLast(2)
        assertEquals("DELETE", delete.metodo)
        assertTrue(delete.url.endsWith("/v1/token/ep-velho/token-velho"))
        assertTrue(play.url.endsWith("/play"))
        assertEquals(listOf("token-play-ficticio"), abertas().listar().map { it.token })
    }

    @Test
    fun falhaNoDeletePendenteNaoBloqueiaEFicaParaAProximaExecucao() = runBlocking {
        entrar()
        abertas().guardar("ep-velho", "token-velho")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte(abertas = abertas())

        fonte.encerrarStream(fonte.abrirStream("ep-1"))

        assertEquals(listOf("token-velho"), abertas().listar().map { it.token })
    }

    @Test
    fun sessaoParadaHaMaisDeUmaHoraEDescartadaSemDelete() = runBlocking {
        entrar()
        abertas().guardar("ep-velho", "token-velho")
        agora += 60 * 60 * 1000L
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += json("player/play.json")

        fonte(abertas = abertas()).abrirStream("ep-1")

        assertTrue(transporte.pedidos.none { it.metodo == "DELETE" })
        assertEquals(listOf("token-play-ficticio"), abertas().listar().map { it.token })
    }

    @Test
    fun keepAliveRenovaAValidadeDaSessaoGuardada() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte(abertas = abertas())
        val stream = fonte.abrirStream("ep-1")

        agora += 59 * 60 * 1000L
        fonte.manterVivo(stream, 10)
        agora += 59 * 60 * 1000L

        assertEquals(listOf("token-play-ficticio"), abertas().listar().map { it.token })
    }

    @Test
    fun segundaInstanciaNoMesmoProcessoNaoEncerraSessaoViva() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += json("player/play.json")
        // Sem passar `limpeza`: é o padrão de produção, um por processo.
        fun instancia() = FonteStreamCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao, logar = {}, abertas = abertas(),
        )

        instancia().abrirStream("ep-1")
        instancia().abrirStream("ep-2") // Activity recriada

        assertTrue(transporte.pedidos.none { it.metodo == "DELETE" })
    }

    @Test
    fun deleteQueNaoRespondeSeguraOPlayPorNoMaximoCincoSegundos() = runBlocking {
        entrar()
        abertas().guardar("ep-velho", "token-velho")
        transporte.pendura = { it.metodo == "DELETE" }
        transporte.respostas += json("player/play.json")
        val inicio = System.nanoTime()

        fonte(abertas = abertas()).abrirStream("ep-1")

        val ms = (System.nanoTime() - inicio) / 1_000_000
        assertTrue("levou $ms ms", ms in 4_500..9_000)
        assertEquals(setOf("token-velho", "token-play-ficticio"), abertas().listar().map { it.token }.toSet())
    }

    @Test
    fun guardaCorrompidaEDescartadaSemQuebrarOPlay() = runBlocking {
        entrar()
        disco.gravar("stream.sessoes", "isto-nao-e-um-valor-cifrado")
        transporte.respostas += json("player/play.json")

        fonte(abertas = abertas()).abrirStream("ep-1")

        assertTrue(transporte.pedidos.none { it.metodo == "DELETE" })
        assertEquals(listOf("token-play-ficticio"), abertas().listar().map { it.token })
    }

    @Test
    fun cadaCifragemUsaUmIvNovo() {
        val primeiro = cifra.cifrar("token-velho")
        val segundo = cifra.cifrar("token-velho")

        fun iv(valor: String) = java.util.Base64.getDecoder().decode(valor).take(12)
        assertFalse(iv(primeiro) == iv(segundo))
        assertEquals("token-velho", cifra.decifrar(segundo))
    }

    private fun ass(falas: Int) = "[Events]\n" + "Dialogue: 0,x\n".repeat(falas)

    /** Play dublado que traz só a faixa pt-BR de letreiros. */
    private fun dubladaComLetreiros() = RespostaHttpCrua(
        200,
        resposta("player/play_dublada_sem_legenda.json").replace(
            "\"none\": { \"language\": \"none\", \"url\": \"\", \"format\": \"\" }",
            "\"pt-BR\": { \"language\": \"pt-BR\", \"url\": \"https://cdn.exemplo/letreiros.ass\", \"format\": \"ass\" }",
        ).toByteArray(),
    )

    @Test
    fun faixaSoDeLetreirosFicaMarcadaAoLadoDasCompletasDoOriginal() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(baixarLegenda = { ass(if ("letreiros" in it) 10 else 300) }).abrirStream("ep-pt")

        val doPortugues = stream.legendas.filter { it.idioma == "pt-BR" && it.tipo == "legenda" }
        assertEquals(
            listOf("Português (Brasil)", "Português (Brasil) (só letreiros)"),
            doPortugues.map { it.nome },
        )
        assertEquals(listOf(true to false, false to true), doPortugues.map { it.doOriginal to it.soLetreiros })
        assertTrue(stream.legendas.last().soLetreiros)
        assertTrue(stream.versoesAudio.single { it.original }.idioma == "ja-JP")
    }

    @Test
    fun faixaDeLetreirosVaziaNaoEListada() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(baixarLegenda = { ass(if ("letreiros" in it) 0 else 300) }).abrirStream("ep-pt")

        assertTrue(stream.legendas.isNotEmpty())
        assertTrue(stream.legendas.all { it.doOriginal && !it.soLetreiros })
    }

    @Test
    fun semOriginalQueBaixeALetreirosContinuaMarcada() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(baixarLegenda = { if ("letreiros" in it) ass(10) else null }).abrirStream("ep-pt")

        assertEquals(listOf(true), stream.legendas.map { it.soLetreiros })
    }

    @Test
    fun faixaPropriaQueNaoBaixaDaLugarADoOriginal() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(baixarLegenda = { if ("letreiros" in it) null else ass(300) }).abrirStream("ep-pt")

        assertTrue(stream.legendas.isNotEmpty())
        assertTrue(stream.legendas.all { it.doOriginal && !it.soLetreiros })
    }

    @Test
    fun completaCurtaNuncaEChamadaDeLetreiros() = runBlocking {
        // Curta: 80 falas contra 85 do original; e 65 falas sem nada do original para comparar.
        for ((propria, original) in listOf(80 to 85, 65 to null)) {
            entrar()
            transporte.respostas += dubladaComLetreiros()
            transporte.respostas += json("player/play_real.json")
            transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

            val stream = fonte(
                baixarLegenda = { if ("letreiros" in it) ass(propria) else original?.let(::ass) },
            ).abrirStream("ep-pt")

            assertTrue(stream.legendas.isNotEmpty())
            assertTrue("$propria/$original", stream.legendas.none { it.soLetreiros })
        }
    }

    @Test
    fun legendaDoOriginalQueNaoBaixaOuNaoTemFalasNaoEListada() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_real.json") // pt-BR, en-US e CC pt-BR
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(
            baixarLegenda = {
                when {
                    it.endsWith("en-US.ass") -> null // falha ao baixar
                    it.endsWith("cc.vtt") -> "WEBVTT\n" // sem falas
                    else -> ass(300)
                }
            },
        ).abrirStream("ep-pt")

        assertEquals(listOf("pt-BR" to "legenda"), stream.legendas.map { it.idioma to it.tipo })
    }

    @Test
    fun dublagemComLegendaCompletaNaoAbreSessaoExtra() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()

        val stream = fonte(baixarLegenda = { ass(300) }).abrirStream("ep-pt")

        assertEquals(listOf(false), stream.legendas.map { it.doOriginal })
        assertEquals(1, transporte.pedidos.count { it.url.endsWith("/play") })
    }

    @Test
    fun legendaSemHttpsOuComFormatoDesconhecidoNaoEListada() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            (
                """{"token":"t","url":"https://cr-play-service.prd.crunchyrollsvc.com/m.mpd","subtitles":{""" +
                    """"pt-BR":{"url":"/relativa.ass","format":"ass"},""" +
                    """"en-US":{"url":"https://cdn.exemplo/a.bin","format":"image"},""" +
                    """"es-ES":{"url":"https://cdn.exemplo/b.ass","format":"ass"}}}"""
                ).toByteArray(),
        )

        assertEquals(listOf("es-ES"), fonte().abrirStream("ep-1").legendas.map { it.idioma })
    }

    @Test
    fun originalFalhandoMantemAFaixaPropria() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0)) // play do original

        val stream = fonte(baixarLegenda = { ass(10) }).abrirStream("ep-pt")

        assertEquals(listOf("https://cdn.exemplo/letreiros.ass"), stream.legendas.map { it.url })
    }

    @Test
    fun legendaPropriaCompletaNaoEDuplicadaPelaDoOriginal() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(
            200,
            String(dubladaComLetreiros().corpo).replace(
                "\"pt-BR\": { \"language\"",
                "\"en-US\": { \"url\": \"https://cdn.exemplo/propria-en.ass\", \"format\": \"ass\" }, " +
                    "\"pt-BR\": { \"language\"",
            ).toByteArray(),
        )
        transporte.respostas += json("player/play_real.json") // pt-BR, en-US e CC pt-BR
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        val stream = fonte(
            baixarLegenda = { ass(if ("letreiros" in it) 10 else 300) },
        ).abrirStream("ep-pt")

        val ingles = stream.legendas.filter { it.idioma == "en-US" }
        assertEquals(listOf("https://cdn.exemplo/propria-en.ass"), ingles.map { it.url })
        assertEquals(1, stream.legendas.count { it.idioma == "pt-BR" && it.tipo == "legenda" && !it.soLetreiros })
    }

    @Test
    fun downloadLentoNaoSeguraOPlayNemSomeComAsLegendas() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_dublada_sem_legenda.json")
        transporte.respostas += json("player/play_real.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val inicio = System.nanoTime()

        val stream = fonte(baixarLegenda = { delay(30_000); null }).abrirStream("ep-pt")

        val ms = (System.nanoTime() - inicio) / 1_000_000
        assertTrue("levou $ms ms", ms in 1_800..4_000)
        assertEquals(3, stream.legendas.size)
    }

    @Test
    fun mesmoArquivoNaoEBaixadoDeNovoMesmoComOutraAssinatura() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0)) // DELETE da anterior
        transporte.respostas += RespostaHttpCrua(
            200,
            String(dubladaComLetreiros().corpo).replace("letreiros.ass", "letreiros.ass?assinatura=2").toByteArray(),
        )
        var baixados = 0
        val fonte = fonte(baixarLegenda = { baixados++; ass(300) })

        fonte.abrirStream("ep-pt")
        fonte.abrirStream("ep-pt")

        assertEquals(1, baixados)
    }

    @Test
    fun cancelarDuranteODownloadEncerraASessaoPrincipal() = runBlocking {
        entrar()
        transporte.respostas += dubladaComLetreiros()
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        var abertura: Job? = null
        val fonte = fonte(baixarLegenda = { abertura!!.cancel(); awaitCancellation() })

        abertura = launch(start = CoroutineStart.LAZY) { fonte.abrirStream("ep-pt") }
        abertura.join()

        assertTrue(abertura.isCancelled)
        assertEquals("DELETE", transporte.pedidos.last().metodo)
        assertTrue(transporte.pedidos.last().url.endsWith("/v1/token/ep-pt/token-dublada-ficticio"))
    }

    @Test
    fun baixadorRealLeOTextoERespeitaOLimite() = runBlocking {
        val servidor = java.net.ServerSocket(0)
        // Sem Content-Length: o limite tem de valer pelo que chega.
        val atendente = kotlin.concurrent.thread(isDaemon = true) {
            runCatching {
                while (true) {
                    servidor.accept().use { cliente ->
                        val pedido = cliente.getInputStream().bufferedReader()
                        val caminho = pedido.readLine().split(' ')[1]
                        while (!pedido.readLine().isNullOrEmpty()) Unit
                        val status = if (caminho == "/falta") "404 Not Found" else "200 OK"
                        val corpo = if (caminho == "/grande") "x".repeat(5_000) else ass(3)
                        cliente.getOutputStream().write(
                            "HTTP/1.1 $status\r\nConnection: close\r\n\r\n$corpo".toByteArray(),
                        )
                    }
                }
            }
        }
        val base = "http://127.0.0.1:${servidor.localPort}"
        try {
            assertEquals(ass(3), baixarTexto("$base/ok", 4_000))
            assertNull(baixarTexto("$base/grande", 4_000))
            assertNull(baixarTexto("$base/falta", 4_000))
            assertNull(baixarTextoDeLegenda("$base/ok")) // o público exige https
        } finally {
            servidor.close()
            atendente.join(1_000)
        }
    }

    @Test
    fun obterLicencaPostaDesafioComCabecalhos() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, byteArrayOf(9, 8, 7))
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        val licenca = fonte.obterLicenca(stream, byteArrayOf(1, 2, 3))

        assertArrayEquals(byteArrayOf(9, 8, 7), licenca)
        val pedido = transporte.pedidos.last()
        assertEquals("POST", pedido.metodo)
        assertEquals("https://cr-play-service.prd.crunchyrollsvc.com/license/v1/widevine", pedido.url)
        assertEquals("ep-1", pedido.cabecalhos["X-Cr-Content-Id"])
        assertEquals("token-play-ficticio", pedido.cabecalhos["X-Cr-Video-Token"])
        assertEquals("application/octet-stream", pedido.cabecalhos["Content-Type"])
        assertArrayEquals(byteArrayOf(1, 2, 3), pedido.corpo)
    }

    @Test
    fun obterLicencaDecodificaBase64DoJson() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, """{"license":"CQgH"}""".toByteArray())
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        assertArrayEquals(byteArrayOf(9, 8, 7), fonte.obterLicenca(stream, byteArrayOf(1)))
    }

    @Test
    fun licencaBase64InvalidaViraRespostaInvalida() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, """{"license":"@@@"}""".toByteArray())
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        val erro = runCatching { fonte.obterLicenca(stream, byteArrayOf(1)) }.exceptionOrNull()

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
    }

    @Test
    fun manterVivoEnviaKeepAlive() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        fonte.manterVivo(stream, 42)

        val pedido = transporte.pedidos.last()
        assertEquals("PATCH", pedido.metodo)
        assertTrue(pedido.url.contains("/v1/token/ep-1/token-play-ficticio/keepAlive?playhead=42"))
        assertTrue(pedido.cabecalhos["Content-Type"]!!.startsWith("multipart/form-data; boundary="))
        val corpo = String(pedido.corpo!!)
        assertTrue(corpo.contains("name=\"position\""))
        assertTrue(corpo.contains("42"))
    }

    @Test
    fun manterVivoNaoEnviaSemStreamLimits() = runBlocking {
        entrar()
        transporte.respostas += json("player/play_sem_limites.json")
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")
        val antes = transporte.pedidos.size

        assertEquals(30, stream.renovarSeg) // renewSeconds 5 é limitado a 30
        fonte.manterVivo(stream, 10)

        assertEquals(antes, transporte.pedidos.size)
    }

    @Test
    fun encerrarStreamApagaOToken() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))
        val fonte = fonte()
        val stream = fonte.abrirStream("ep-1")

        fonte.encerrarStream(stream)

        assertEquals("DELETE", transporte.pedidos.last().metodo)
        assertTrue(transporte.pedidos.last().url.endsWith("/v1/token/ep-1/token-play-ficticio"))
        val antes = transporte.pedidos.size
        fonte.encerrarStream(stream) // idempotente
        assertEquals(antes, transporte.pedidos.size)
    }

    @Test
    fun salvarProgressoPostaPlayhead() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())

        fonte().salvarProgresso("ep-1", 123)

        val pedido = transporte.pedidos.last()
        assertEquals("POST", pedido.metodo)
        assertTrue(pedido.url.endsWith("/content/v2/conta-ficticia/playheads"))
        val corpo = JSONObject(String(pedido.corpo!!))
        assertEquals("ep-1", corpo.getString("content_id"))
        assertEquals(123, corpo.getInt("playhead"))
    }

    @Test
    fun salvarProgressoAtualizaWatchNextEEngoleFalhaDoPublicador() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        val ids = mutableListOf<String>()
        val publicacao = object : PublicacaoWatchNext {
            override suspend fun atualizar(episodioId: String) {
                ids += episodioId
                error("provider indisponível")
            }
            override suspend fun aoSairDoPlayer(episodioId: String) = Unit
        }

        fonte(publicacaoWatchNext = publicacao).salvarProgresso("ep-1", 123)

        assertEquals(listOf("ep-1"), ids)
        assertEquals("POST", transporte.pedidos.last().metodo)
    }

    @Test
    fun hostComSufixoFalsoNaoRecebeCabecalhos() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        val fonte = fonte()
        fonte.abrirStream("ep-1")

        assertTrue(fonte.cabecalhosParaHost("crunchyroll.com.evil.com").isEmpty())
        assertTrue(fonte.cabecalhosParaHost("naocrunchyroll.com").isEmpty())
        assertTrue(fonte.cabecalhosParaHost("crunchyrollsvc.com.evil.com").isEmpty())
        assertTrue(fonte.cabecalhosParaHost("cr-play-service.prd.crunchyrollsvc.com").isNotEmpty())
    }

    @Test
    fun cabecalhosSoParaHostsDaCrunchyroll() = runBlocking {
        entrar()
        transporte.respostas += json("player/play.json")
        val fonte = fonte()
        fonte.abrirStream("ep-1")

        val daCrunchyroll = fonte.cabecalhosParaHost("www.crunchyroll.com")

        assertEquals("Bearer acesso-ficticio", daCrunchyroll["Authorization"])
        assertTrue(daCrunchyroll.containsKey("User-Agent"))
        assertTrue(fonte.cabecalhosParaHost("cdn.exemplo.com").isEmpty())
    }
}
