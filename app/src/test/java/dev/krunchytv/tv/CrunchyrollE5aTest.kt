package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.AutenticacaoCrunchyroll
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.Diagnostico
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.EstadoAutenticacao
import dev.krunchytv.tv.dados.PerfisCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.TransporteHttpUrlConnection
import dev.krunchytv.tv.dados.enderecoDeAsset
import dev.krunchytv.tv.dados.expiracaoEmMs
import dev.krunchytv.tv.dados.urlDeAtivacao
import dev.krunchytv.tv.dados.urlDoQr
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CrunchyrollE5aTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String, codigo: Int = 200) =
        RespostaHttpCrua(codigo, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) {
            valores[nome] = valor
        }
        override fun apagar(nome: String) {
            valores.remove(nome)
        }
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

    private val memoria = ArmazenamentoMemoria()
    private var agora = 1_000_000L
    private val transporte = TransporteGravado()
    private val sessaoSegura = SessaoSegura(
        memoria,
        AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
    )
    private val sessao = SessaoCrunchyroll(
        transporte = transporte,
        sessaoSegura = sessaoSegura,
        clientAuth = "credencial-ficticia",
        deviceId = "aparelho-ficticio",
        relogio = { agora },
        userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    // ---------------------------------------------------------------- sessão

    @Test
    fun loginPorSenhaGuardaRefreshCifradoENaoGuardaSenha() = runBlocking {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")

        assertTrue(sessao.temSessao())
        assertEquals("refresh-ficticio", sessaoSegura.token())
        assertTrue(memoria.valores.values.none { it.contains("refresh-ficticio") })
        assertTrue(memoria.valores.values.none { it.contains("senha-ficticia") })
        assertTrue(String(transporte.pedidos.single().corpo!!).contains("grant_type=password"))
        for (campo in SessaoCrunchyroll::class.java.declaredFields) {
            campo.isAccessible = true
            assertFalse((campo.get(sessao)?.toString() ?: "").contains("senha-ficticia"))
        }
    }

    @Test
    fun accessTokenUsaCacheERenovaAoExpirar() = runBlocking {
        entrar()
        assertEquals("acesso-ficticio", sessao.accessToken())
        assertEquals("acesso-ficticio", sessao.accessToken())
        assertEquals(1, transporte.pedidos.size)

        transporte.respostas += json("auth/token_renovado.json")
        agora += 600_000
        assertEquals("acesso-renovado", sessao.accessToken())
        assertEquals(2, transporte.pedidos.size)
        assertTrue(String(transporte.pedidos.last().corpo!!).contains("grant_type=refresh_token"))
    }

    @Test
    fun loginComCredencialErradaViraLoginInvalido() = runBlocking {
        transporte.respostas += RespostaHttpCrua(401, "{}".toByteArray())
        val erro = runCatching { sessao.entrarComSenha("pessoa@example.com", "errada") }.exceptionOrNull()
        assertEquals(CodigoErro.LOGIN_INVALIDO, (erro as ErroDados).codigo)
    }

    @Test
    fun clienteRenovaOTokenDepoisDe401() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += RespostaHttpCrua(200, "conteudo".toByteArray())
        val cliente = ClienteCrunchyroll(transporte, sessao)
        assertEquals("conteudo", cliente.get("https://www.crunchyroll.com/content/v2/x"))
        assertEquals(4, transporte.pedidos.size)
        assertEquals("Bearer acesso-renovado", transporte.pedidos.last().cabecalhos["Authorization"])
    }

    @Test
    fun clienteMapeiaHttpParaKTV() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(429, ByteArray(0))
        val cliente = ClienteCrunchyroll(transporte, sessao)
        val erro = runCatching { cliente.get("https://www.crunchyroll.com/x") }.exceptionOrNull()
        assertEquals(CodigoErro.LIMITE, (erro as ErroDados).codigo)
    }

    @Test
    fun soHostsDaCrunchyroll() {
        assertTrue(TransporteHttpUrlConnection.hostPermitido("www.crunchyroll.com"))
        assertTrue(TransporteHttpUrlConnection.hostPermitido("cr-play-service.prd.crunchyrollsvc.com"))
        assertFalse(TransporteHttpUrlConnection.hostPermitido("exemplo.com"))
        assertFalse(TransporteHttpUrlConnection.hostPermitido(null))
    }

    // ---------------------------------------------------------------- autenticação

    @Test
    fun autenticacaoPorEmailAutoriza() = runBlocking {
        transporte.respostas += json("auth/token.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.entrarComEmail("pessoa@example.com", "senha-ficticia")
        assertEquals(EstadoAutenticacao.Autorizado, autenticacao.estado.value)
    }

    @Test
    fun codigoDeTvExibeConsultaEAutoriza() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(400, resposta("auth/device_pendente.json").toByteArray())
        transporte.respostas += json("auth/token.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })

        autenticacao.iniciarCodigoDispositivo()
        val exibido = autenticacao.estado.value as EstadoAutenticacao.CodigoExibido
        assertEquals("AB12CD", exibido.codigo)
        assertEquals("https://www.crunchyroll.com/activate", exibido.url)
        assertEquals(agora + 300_000, exibido.expiraEm)

        autenticacao.consultarCodigoDispositivo()
        assertTrue(autenticacao.estado.value is EstadoAutenticacao.CodigoExibido)
        autenticacao.consultarCodigoDispositivo()
        assertEquals(EstadoAutenticacao.Autorizado, autenticacao.estado.value)
    }

    @Test
    fun codigoDeTvExpiraPeloRelogio() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        agora += 300_001
        autenticacao.consultarCodigoDispositivo()
        assertEquals(EstadoAutenticacao.Erro(CodigoErro.CODIGO_EXPIRADO), autenticacao.estado.value)
    }

    @Test
    fun sairApagaOToken() = runBlocking {
        transporte.respostas += json("auth/token.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.entrarComEmail("pessoa@example.com", "senha-ficticia")
        autenticacao.sair()
        assertFalse(sessao.temSessao())
        assertEquals(EstadoAutenticacao.Ocioso, autenticacao.estado.value)
    }

    // ---------------------------------------------------------------- perfis

    @Test
    fun perfisListamComFundo() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile.json")
        val perfis = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)
        val lista = perfis.listar()
        assertEquals(2, lista.size)
        assertEquals("https://static.crunchyroll.com/assets/background/ficticio-1.jpg", lista[0].fundo)
        assertEquals("https://static.crunchyroll.com/assets/background/ficticio-2.jpg", lista[1].fundo)
        assertEquals("https://static.crunchyroll.com/assets/avatar/ficticio-2.png", lista[1].avatar)
        assertTrue(lista[0].principal)
    }

    @Test
    fun escolherPerfilTrocaOToken() = runBlocking {
        entrar()
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += json("auth/multiprofile.json")
        val perfis = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)
        val escolhido = perfis.escolher("perfil-2")
        assertEquals("Perfil dois", escolhido.nome)
        assertTrue(transporte.pedidos[1].url.endsWith("/auth/v1/token"))
    }

    @Test
    fun perfisAceitamRespostaComProfilesEFaltandoCampos() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_sem_extras.json")
        val perfis = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).listar()
        assertEquals(2, perfis.size)
        assertNull(perfis[0].avatar)
        assertNull(perfis[0].fundo)
        assertEquals("https://static.crunchyroll.com/assets/avatar/ficticio-2.png", perfis[1].avatar)
        assertEquals("https://static.crunchyroll.com/assets/background/ficticio-2.jpg", perfis[1].fundo)
    }

    @Test
    fun multiperfilInvalidoViraRespostaInvalida() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "nao-json".toByteArray())
        val erro = runCatching {
            PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).listar()
        }.exceptionOrNull()
        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
    }

    @Test
    fun avatarComNomeDeArquivoViraUrlDoCdn() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_nomes_arquivo.json")
        val perfil = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).listar().single()
        assertEquals("https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png", perfil.avatar)
        assertEquals("https://static.crunchyroll.com/assets/wallpaper/1920x400/fundo.jpg", perfil.fundo)
    }

    @Test
    fun wallpaperNaoEhEscondidoPorBackgroundQueNaoEhUrl() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_wallpaper.json")
        val perfis = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)
        val perfil = perfis.listar().single()
        assertEquals("https://static.crunchyroll.com/assets/wallpaper/1920x400/fundo-1.jpg", perfil.fundo)
        assertEquals(4, perfis.limitePerfis)
    }

    @Test
    fun enderecoDeAssetValidaHostECodificaNome() {        val pasta = "assets/avatar/170x170"
        assertEquals(
            "https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png",
            enderecoDeAsset(" hime-1.png ", pasta),
        )
        assertEquals(
            "https://static.crunchyroll.com/assets/avatar/170x170/nome%20com%20espa%C3%A7o.png",
            enderecoDeAsset("nome com espaço.png", pasta),
        )
        // "http_hime.png" é nome de arquivo, não URL.
        assertEquals(
            "https://static.crunchyroll.com/assets/avatar/170x170/http_hime.png",
            enderecoDeAsset("http_hime.png", pasta),
        )
        assertEquals(
            "https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png",
            enderecoDeAsset("https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png", null),
        )
        assertNull(enderecoDeAsset("https://exemplo.com/a.png", null))
        assertNull(enderecoDeAsset("http://static.crunchyroll.com/a.png", null))
        assertNull(enderecoDeAsset("../x.png", pasta))
        assertNull(enderecoDeAsset("a/b.png", pasta))
        assertNull(enderecoDeAsset("a\\b.png", pasta))
        assertNull(enderecoDeAsset("a?b.png", pasta))
        assertNull(enderecoDeAsset("a#b.png", pasta))
        assertNull(enderecoDeAsset("hime.png", null))
        assertNull(enderecoDeAsset("   ", pasta))
        assertEquals(
            "https://static.crunchyroll.com/assets/wallpaper/1920x400/fundo.jpg",
            enderecoDeAsset("fundo.jpg", "assets/wallpaper/1920x400"),
        )
        assertNull(enderecoDeAsset("../fundo.jpg", "assets/wallpaper/1920x400"))
    }

    @Test
    fun codigoDeTvAceitaRespostaSemUriEUsaOEnderecoDeAtivacao() = runBlocking {
        transporte.respostas += json("auth/device_code_sem_uri.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        val exibido = autenticacao.estado.value as EstadoAutenticacao.CodigoExibido
        assertEquals("ab12cd", exibido.codigo)
        assertEquals("https://www.crunchyroll.com/activate", exibido.url)
        assertEquals(agora + 300_000, exibido.expiraEm)
    }

    @Test
    fun codigoDeTvEnviaContentTypeDeFormulario() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        AutenticacaoCrunchyroll(sessao, relogio = { agora }).iniciarCodigoDispositivo()
        assertEquals(
            "application/x-www-form-urlencoded",
            transporte.pedidos.single().cabecalhos["Content-Type"],
        )
        assertTrue(transporte.pedidos.single().url.endsWith("/auth/v1/device/code"))
    }

    @Test
    fun codigoDeTvRecusadoViraErroDeCliente() = runBlocking {
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        val erro = autenticacao.estado.value as EstadoAutenticacao.Erro
        assertEquals(CodigoErro.CLIENTE, erro.codigoErro)
        assertTrue(erro.detalhe!!.contains("HTTP 401"))
    }

    @Test
    fun clienteInvalidoNoLoginViraErroDeCliente() = runBlocking {
        transporte.respostas += RespostaHttpCrua(401, resposta("auth/login_invalid_client.json").toByteArray())
        val erro = runCatching { sessao.entrarComSenha("pessoa@example.com", "x") }.exceptionOrNull()
        assertEquals(CodigoErro.CLIENTE, (erro as ErroDados).codigo)
    }

    @Test
    fun credencialErradaNoLoginContinuaLoginInvalido() = runBlocking {
        transporte.respostas += RespostaHttpCrua(401, resposta("auth/login_invalid_grant.json").toByteArray())
        val erro = runCatching { sessao.entrarComSenha("pessoa@example.com", "x") }.exceptionOrNull()
        assertEquals(CodigoErro.LOGIN_INVALIDO, (erro as ErroDados).codigo)
    }

    // ---------------------------------------------------------------- diagnóstico

    @Test
    fun autenticacaoRodaForaDaThreadDoChamador() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val threads = mutableListOf<String>()
            val transporteLocal = object : TransporteHttp {
                override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
                    threads += Thread.currentThread().name
                    return RespostaHttpCrua(200, resposta("auth/token.json").toByteArray())
                }
            }
            val sessaoLocal = SessaoCrunchyroll(
                transporteLocal, sessaoSegura, "credencial-ficticia", "aparelho-ficticio",
                { agora }, userAgent = "Teste/1.0",
            )
            AutenticacaoCrunchyroll(sessaoLocal, relogio = { agora }, dispatcher = dispatcher)
                .entrarComEmail("pessoa@example.com", "x")
            assertEquals(1, threads.size)
            assertNotEquals(Thread.currentThread().name, threads.single())
        } finally {
            dispatcher.close()
            executor.shutdown()
        }
    }

    @Test
    fun detalheDeDiagnosticoNaoTemUrlNemBasicNemEmail() {
        val erro = RuntimeException(
            "falhou em https://api.crunchyroll.com/x?y=1 com Basic YWJjMTIz e pessoa@example.com",
        )
        val detalhe = Diagnostico.detalheSeguro(erro, 500)
        assertTrue(detalhe.contains("RuntimeException"))
        assertTrue(detalhe.contains("HTTP 500"))
        assertFalse(detalhe.contains("https"))
        assertFalse(detalhe.contains("YWJjMTIz"))
        assertFalse(detalhe.contains("pessoa@"))
    }

    @Test
    fun erroHttpGuardaOStatusParaODiagnostico() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(429, ByteArray(0))
        val erro = runCatching {
            ClienteCrunchyroll(transporte, sessao).get("https://www.crunchyroll.com/x")
        }.exceptionOrNull()
        assertEquals(429, (erro as ErroDados).status)
    }

    // ---------------------------------------------------------------- poll do código

    @Test
    fun consultaComCorpoVazioContinuaPendente() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(204, ByteArray(0))
        transporte.respostas += json("auth/token.json")
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        autenticacao.consultarCodigoDispositivo()
        assertTrue(autenticacao.estado.value is EstadoAutenticacao.CodigoExibido)
        autenticacao.consultarCodigoDispositivo()
        assertEquals(EstadoAutenticacao.Autorizado, autenticacao.estado.value)
    }

    @Test
    fun consultaCom400SemCorpoContinuaPendente() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(400, ByteArray(0))
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        autenticacao.consultarCodigoDispositivo()
        assertTrue(autenticacao.estado.value is EstadoAutenticacao.CodigoExibido)
    }

    @Test
    fun consultaExpiradaPeloServidorViraTempoEsgotado() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(400, """{"error":"expired_token"}""".toByteArray())
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        autenticacao.consultarCodigoDispositivo()
        val erro = autenticacao.estado.value as EstadoAutenticacao.Erro
        assertEquals(CodigoErro.CODIGO_EXPIRADO, erro.codigoErro)
    }

    @Test
    fun slowDownAumentaOIntervalo() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(400, """{"error":"slow_down"}""".toByteArray())
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        assertEquals(5_000, autenticacao.intervaloConsultaMs)
        autenticacao.consultarCodigoDispositivo()
        assertTrue(autenticacao.estado.value is EstadoAutenticacao.CodigoExibido)
        assertEquals(10_000, autenticacao.intervaloConsultaMs)
    }

    @Test
    fun urlDoQrCodificaOCodigoEUsaACompletaQuandoExiste() {
        assertEquals(
            "https://www.crunchyroll.com/activate?code=ab%2012%26cd",
            urlDoQr("ab 12&cd", "https://www.crunchyroll.com/activate"),
        )
        assertEquals(
            "https://www.crunchyroll.com/activate?t=1&code=AB12CD",
            urlDoQr("AB12CD", "https://www.crunchyroll.com/activate?t=1"),
        )
        assertEquals(
            "https://www.crunchyroll.com/activate?code=PRONTO",
            urlDoQr(
                "ignorado",
                "https://www.crunchyroll.com/activate",
                "https://www.crunchyroll.com/activate?code=PRONTO",
            ),
        )
        // O QR só abre host da Crunchyroll.
        assertEquals(
            "https://www.crunchyroll.com/activate?code=AB12CD",
            urlDoQr("AB12CD", "https://exemplo.com/ativar", "https://exemplo.com/ativar?code=AB12CD"),
        )
        assertEquals(
            "https://www.crunchyroll.com/activate?code=AB12CD",
            urlDoQr("AB12CD", "http://www.crunchyroll.com/activate"),
        )
        assertEquals(
            "https://www.crunchyroll.com/activate?code=AB12CD",
            urlDoQr("AB12CD", "nao-e-url"),
        )
        assertEquals(
            "https://www.crunchyroll.com/activate?code=AB12CD",
            urlDoQr("AB12CD", "  https://www.crunchyroll.com/activate  "),
        )
        assertEquals("https://www.crunchyroll.com/activate", urlDeAtivacao("http://exemplo.com"))
        assertEquals("https://www.crunchyroll.com/activate", urlDeAtivacao("  "))
    }

    @Test
    fun expiracaoAceitaSegundosEAbsoluto() {
        val momento = 1_000_000L
        assertEquals(momento + 300_000, expiracaoEmMs(JSONObject("""{"expires_in":300}"""), momento))
        assertEquals(momento + 30_000, expiracaoEmMs(JSONObject("""{"expires_in":1}"""), momento))
        assertEquals(1_700_000_000_000L, expiracaoEmMs(JSONObject("""{"expires_at":1700000000}"""), momento))
        assertEquals(1_700_000_000_000L, expiracaoEmMs(JSONObject("""{"expires_at":1700000000000}"""), momento))
    }

    @Test
    fun consulta401SemCorpoViraErroDeCliente() = runBlocking {
        transporte.respostas += json("auth/device_code.json")
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))
        val autenticacao = AutenticacaoCrunchyroll(sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        autenticacao.consultarCodigoDispositivo()
        val erro = autenticacao.estado.value as EstadoAutenticacao.Erro
        assertEquals(CodigoErro.CLIENTE, erro.codigoErro)
    }

    @Test
    fun semCredencialDeClienteViraErroDeCliente() = runBlocking {
        val semCredencial = SessaoCrunchyroll(
            transporte, sessaoSegura, "", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
        )
        val erro = runCatching {
            semCredencial.entrarComSenha("pessoa@example.com", "x")
        }.exceptionOrNull()
        assertEquals(CodigoErro.CLIENTE, (erro as ErroDados).codigo)
        assertTrue(transporte.pedidos.isEmpty())
    }

    @Test
    fun trocaDePerfilUsaGrantDePerfil() = runBlocking {
        entrar()
        transporte.respostas += json("auth/token_renovado.json")
        sessao.trocarPerfil("perfil-2")
        val pedido = transporte.pedidos.last()
        assertTrue(pedido.url.endsWith("/auth/v1/token"))
        val corpo = String(pedido.corpo!!)
        assertTrue(corpo.contains("grant_type=refresh_token_profile_id"))
        assertTrue(corpo.contains("profile_id=perfil-2"))
        assertTrue(corpo.contains("refresh_token=refresh-ficticio"))
        assertTrue(pedido.cabecalhos["Authorization"]!!.startsWith("Basic "))
    }

    @Test
    fun trocaAParaBEParaAMantemRefreshDaConta() = runBlocking {
        entrar() // ativo e conta = refresh-ficticio
        repeat(3) { transporte.respostas += json("auth/token_renovado.json") }
        sessao.trocarPerfil("A")
        sessao.trocarPerfil("B")
        sessao.trocarPerfil("A")
        val corpos = transporte.pedidos.drop(1).map { String(it.corpo!!) }
        assertTrue(corpos.all { it.contains("refresh_token=refresh-ficticio") })
        assertEquals("refresh-ficticio", sessaoSegura.tokenConta())
        assertEquals("refresh-renovado", sessaoSegura.token())
    }

    @Test
    fun reabrirMantemContaParaTrocarDePerfil() = runBlocking {
        entrar()
        transporte.respostas += json("auth/token_renovado.json")
        sessao.trocarPerfil("A") // ativo vira refresh-renovado
        val reaberta = SessaoCrunchyroll(
            transporte, sessaoSegura, "credencial-ficticia", "aparelho-ficticio", { agora },
            userAgent = "Teste/1.0",
        )
        transporte.respostas += json("auth/token_renovado.json")
        reaberta.accessToken()
        assertTrue(String(transporte.pedidos.last().corpo!!).contains("refresh_token=refresh-renovado"))
        transporte.respostas += json("auth/token_renovado.json")
        reaberta.trocarPerfil("B")
        assertTrue(String(transporte.pedidos.last().corpo!!).contains("refresh_token=refresh-ficticio"))
    }

    @Test
    fun renovacaoSimultaneaFazUmaChamadaSo() = runBlocking {
        entrar()
        agora += 600_000
        val lento = object : TransporteHttp {
            var chamadas = 0
            override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
                chamadas++
                delay(150)
                return RespostaHttpCrua(200, resposta("auth/token_renovado.json").toByteArray())
            }
        }
        val sessaoLenta = SessaoCrunchyroll(
            lento, sessaoSegura, "credencial-ficticia", "aparelho-ficticio", { agora },
            userAgent = "Teste/1.0",
        )
        val tarefas = listOf(
            async(Dispatchers.Default) { sessaoLenta.accessToken() },
            async(Dispatchers.Default) { sessaoLenta.accessToken() },
        )
        assertEquals(listOf("acesso-renovado", "acesso-renovado"), tarefas.awaitAll())
        assertEquals(1, lento.chamadas)
    }
}
