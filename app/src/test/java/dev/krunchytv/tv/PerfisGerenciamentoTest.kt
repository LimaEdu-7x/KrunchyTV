package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.PerfisCrunchyroll
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import dev.krunchytv.tv.ui.PerfilUsuario
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PerfisGerenciamentoTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String, codigo: Int = 200) =
        RespostaHttpCrua(codigo, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private class TransporteGravado : TransporteHttp {
        val respostas = ArrayDeque<RespostaHttpCrua>()
        val pedidos = mutableListOf<RequisicaoHttp>()
        var falharUrlContendo: String? = null
        var excecao: Throwable = IllegalStateException("falha simulada")
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            falharUrlContendo?.let { if (requisicao.url.contains(it)) throw excecao }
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
        transporte,
        sessaoSegura,
        "credencial-ficticia",
        "aparelho-ficticio",
        { agora },
        userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun gerenciamento() = PerfisGerenciamentoCrunchyroll(ClienteCrunchyroll(transporte, sessao))

    private fun tokenDe(perfil: String?) = RespostaHttpCrua(
        200,
        JSONObject().put("access_token", "acesso-$perfil").put("refresh_token", "refresh-$perfil")
            .put("expires_in", 600).put("account_id", "conta-ficticia")
            .apply { perfil?.let { put("profile_id", it) } }.toString().toByteArray(),
    )

    @Test
    fun catalogoDeAvataresMontaUrlDoCdn() = runBlocking {
        entrar()
        transporte.respostas += json("auth/assets_avatar.json")
        val avatares = gerenciamento().listarAvataresDisponiveis()
        assertEquals(listOf("hime-1.png", "http_hime.png", "asta.png"), avatares.map { it.id })
        assertEquals("https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png", avatares[0].url)
        assertTrue(transporte.pedidos.last().url.endsWith("/assets/v2/pt-BR/avatar"))
    }

    @Test
    fun catalogoDeFundosUsaWallpaper1920() = runBlocking {
        entrar()
        transporte.respostas += json("auth/assets_wallpaper.json")
        val fundos = gerenciamento().listarFundosDisponiveis()
        assertEquals("https://static.crunchyroll.com/assets/wallpaper/1920x400/fundo-1.jpg", fundos.single().url)
    }

    @Test
    fun categoriasSeguemOCatalogoEFundoTemMiniatura() = runBlocking {
        entrar()
        transporte.respostas += json("auth/assets_avatar.json")
        transporte.respostas += json("auth/assets_wallpaper.json")
        val gerenciamento = gerenciamento()

        val avatares = gerenciamento.avataresPorCategoria()
        assertEquals(listOf("Crunchyroll", "Black Clover"), avatares.map { it.nome })
        assertEquals(listOf("asta.png", "hime-1.png"), avatares[1].avatares.map { it.id })
        val fundo = gerenciamento.fundosPorCategoria().single()
        assertEquals("Release the Villains", fundo.nome)
        assertEquals(
            "https://static.crunchyroll.com/assets/wallpaper/360x115/fundo-1.jpg",
            fundo.fundos.single().miniatura,
        )
    }

    @Test
    fun catalogoFicaEmCacheEVazioNaoEGuardado() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(200, "{\"items\":[]}".toByteArray())
        transporte.respostas += json("auth/assets_avatar.json")
        val gerenciamento = gerenciamento()
        val antes = transporte.pedidos.size

        assertTrue(gerenciamento.avataresPorCategoria().isEmpty())
        gerenciamento.avataresPorCategoria()
        gerenciamento.listarAvataresDisponiveis()
        assertEquals(antes + 2, transporte.pedidos.size)

        gerenciamento.limpar()
        transporte.respostas += json("auth/assets_avatar.json")
        gerenciamento.avataresPorCategoria()
        assertEquals(antes + 3, transporte.pedidos.size)
    }

    @Test
    fun limiteVemDoMaxProfiles() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        assertEquals(5, gerenciamento().carregarLimite())
    }

    @Test
    fun criarPerfilEnviaNomeEUsuario() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        transporte.respostas += json("auth/perfil_criado.json")
        val perfil = gerenciamento().criarPerfil(DadosPerfilEdicao("Novo Perfil", null, null))
        assertEquals("novo-1", perfil.id)
        val corpo = JSONObject(String(transporte.pedidos.last().corpo!!))
        assertEquals("Novo Perfil", corpo.getString("profile_name"))
        assertEquals("novoperfil", corpo.getString("username"))
    }

    @Test
    fun apagarPerfilFazDelete() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        transporte.respostas += RespostaHttpCrua(204, ByteArray(0))
        gerenciamento().apagarPerfil("perfil-2")
        assertEquals("DELETE", transporte.pedidos.last().metodo)
        assertTrue(transporte.pedidos.last().url.endsWith("/accounts/v1/me/multiprofile/perfil-2"))
    }

    @Test
    fun delete401NasDuasTentativasViraPerfilRecusado() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) // DELETE inicial
        transporte.respostas += json("auth/token_renovado.json") // refresh token
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) // DELETE repetido

        val erro = runCatching { gerenciamento().apagarPerfil("perfil-2") }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.PERFIL_RECUSADO, erro.codigo)
        assertEquals(401, erro.status)
        assertEquals(2, transporte.pedidos.count { it.metodo == "DELETE" })
        assertTrue(transporte.pedidos.any { it.url.endsWith("/auth/v1/token") && String(it.corpo!!).contains("grant_type=refresh_token") })
    }

    @Test
    fun refreshRecusadoDuranteDeleteContinuaSessaoExpirada() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) // DELETE inicial
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) // refresh recusado

        val erro = runCatching { gerenciamento().apagarPerfil("perfil-2") }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.SESSAO, erro.codigo)
        assertEquals(401, erro.status) // Status do refresh recusado, preservado como sessão.
        assertFalse(erro.respostaDaRequisicao)
        assertEquals(1, transporte.pedidos.count { it.metodo == "DELETE" })
    }

    @Test
    fun refreshRecusadoAntesDoDeleteContinuaSessaoExpiradaSemEnviarDelete() = runBlocking {
        entrar()
        agora += 600_000L // O access token venceu.
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) // refresh recusado
        val gerenciamento = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao),
            perfilAtivo = { "perfil-1" }, // perfil ativo conhecido sem consultar a rede
        )

        val erro = runCatching { gerenciamento.apagarPerfil("perfil-2") }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.SESSAO, erro.codigo)
        assertEquals(401, erro.status)
        assertFalse(erro.respostaDaRequisicao)
        assertEquals(0, transporte.pedidos.count { it.metodo == "DELETE" })
    }

    @Test
    fun outraRotaCom401AposRenovacaoContinuaSessaoExpirada() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))
        transporte.respostas += json("auth/token_renovado.json")
        transporte.respostas += RespostaHttpCrua(401, ByteArray(0))

        val erro = runCatching {
            ClienteCrunchyroll(transporte, sessao).get("https://www.crunchyroll.com/content/v2/x")
        }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.SESSAO, erro.codigo)
        assertEquals(401, erro.status) // O retry da própria rota também segue como sessão.
        assertTrue(erro.respostaDaRequisicao)
    }

    @Test
    fun apagarPerfilAtivoEhBloqueado() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        val erro = runCatching { gerenciamento().apagarPerfil("perfil-1") }.exceptionOrNull()
        assertEquals(CodigoErro.PERFIL_ATIVO, (erro as ErroDados).codigo)
        assertEquals(2, transporte.pedidos.size) // login + GET, sem DELETE
    }

    @Test
    fun limiteEPerfilAtivoVemDoPerfisReais() {
        val gerenciamento = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao),
            limiteDaConta = { 4 }, perfilAtivo = { "perfil-1" },
        )
        assertEquals(4, gerenciamento.limitePerfis)
        assertFalse(gerenciamento.podeApagar(PerfilUsuario("perfil-1", "Um")))
        assertTrue(gerenciamento.podeApagar(PerfilUsuario("perfil-2", "Dois")))
    }

    @Test
    fun estadoDaInstanciaPersisteEntreChamadas() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        val gerenciamento = gerenciamento()
        assertEquals(5, gerenciamento.carregarLimite())
        assertEquals(5, gerenciamento.limitePerfis)
    }

    @Test
    fun perfilAtivoVemDaFonteVivaSemCache() {
        var ativo = "perfil-1"
        val gerenciamento = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), perfilAtivo = { ativo },
        )
        assertFalse(gerenciamento.podeApagar(PerfilUsuario("perfil-1", "Um")))
        ativo = "perfil-2"
        assertTrue(gerenciamento.podeApagar(PerfilUsuario("perfil-1", "Um")))
        assertFalse(gerenciamento.podeApagar(PerfilUsuario("perfil-2", "Dois")))
    }

    @Test
    fun limparEsqueceLimiteDaContaAnterior() = runBlocking {
        entrar()
        transporte.respostas += json("auth/multiprofile_limite.json")
        var limiteConta = 0
        val gerenciamento = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), limiteDaConta = { limiteConta },
        )
        assertEquals(5, gerenciamento.carregarLimite())
        limiteConta = 0
        gerenciamento.limpar()
        assertEquals(5, gerenciamento.limitePerfis)
    }

    @Test
    fun idVazioNaoEhPerfilValido() = runBlocking {
        val gerenciamento = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), perfilAtivo = { "" },
        )
        assertTrue(gerenciamento.podeApagar(PerfilUsuario("perfil-1", "Um")))
        val erro = runCatching { gerenciamento.apagarPerfil("") }.exceptionOrNull()
        assertEquals(CodigoErro.DADOS_LOCAIS, (erro as ErroDados).codigo)
    }

    private val fundo1 = "https://static.crunchyroll.com/assets/wallpaper/1920x400/fundo-1.jpg"

    @Test
    fun fundoEGravadoNoMultiprofileDoPerfilAlvoSemTrocarToken() = runBlocking {
        entrar()
        transporte.respostas += json("auth/perfil_editado.json")
        val antes = transporte.pedidos.size

        gerenciamento().editarPerfil("perfil-2", DadosPerfilEdicao("Editado", null, fundo1))

        val gravacao = transporte.pedidos.drop(antes).single()
        assertEquals("PATCH", gravacao.metodo)
        assertTrue(gravacao.url.endsWith("/accounts/v1/me/multiprofile/perfil-2"))
        assertEquals("fundo-1.jpg", JSONObject(String(gravacao.corpo!!)).getString("wallpaper"))
    }

    private fun lista(fundo: String) = RespostaHttpCrua(
        200,
        """{"profiles":[{"profile_id":"perfil-2","profile_name":"Dois","wallpaper":"$fundo"}]}""".toByteArray(),
    )

    @Test
    fun escolherPadraoGravaOValorPadraoNoPerfil() = runBlocking {
        entrar()
        transporte.respostas += lista("fundo-1.jpg")
        transporte.respostas += json("auth/perfil_editado.json")
        val tela = PerfisGerenciamentoCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), perfilAtivo = { "perfil-2" },
        )

        val perfil = tela.editarPerfil("perfil-2", DadosPerfilEdicao("Editado", null, null))

        val gravacao = transporte.pedidos.last()
        assertTrue(gravacao.url.endsWith("/accounts/v1/me/multiprofile/perfil-2"))
        assertEquals("default.png", JSONObject(String(gravacao.corpo!!)).getString("wallpaper"))
        assertNull(perfil.fundo)
    }

    @Test
    fun fundoPadraoLidoDaContaViraNuloSemCairNasReservas() = runBlocking {
        entrar()
        fun perfil(id: String, campos: String) = "{\"profile_id\":\"$id\",\"profile_name\":\"$id\",$campos}"
        transporte.respostas += RespostaHttpCrua(
            200,
            ("{\"profiles\":[" + listOf(
                perfil("padrao", "\"wallpaper\":\"default.png\",\"background\":\"outro.png\""),
                perfil("caminho", "\"wallpaper\":\"/assets/x/DEFAULT.PNG?v=2\",\"banner\":\"outro.png\""),
                perfil("reserva", "\"wallpaper\":\"\",\"background\":\"fundo-2.jpg\""),
                perfil("proprio", "\"wallpaper\":\"meu-default.png\",\"cover\":\"outro.png\""),
            ).joinToString(",") + "]}").toByteArray(),
        )

        val fundos = PerfisCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).listar()
            .associate { it.id to it.fundo?.substringAfterLast('/') }

        assertEquals(
            mapOf("padrao" to null, "caminho" to null, "reserva" to "fundo-2.jpg", "proprio" to "meu-default.png"),
            fundos,
        )
    }

    @Test
    fun fundoEmBrancoContaComoPadrao() = runBlocking {
        entrar()
        transporte.respostas += lista("default.png")
        transporte.respostas += json("auth/perfil_editado.json")
        gerenciamento().editarPerfil("perfil-2", DadosPerfilEdicao("Editado", null, "  "))
        assertFalse(JSONObject(String(transporte.pedidos.last().corpo!!)).has("wallpaper"))
    }

    @Test
    fun padraoEmPerfilQueJaEstaNoPadraoNaoGravaFundo() = runBlocking {
        entrar()
        transporte.respostas += lista("default.png")
        transporte.respostas += json("auth/perfil_editado.json")
        gerenciamento().editarPerfil("perfil-2", DadosPerfilEdicao("Editado", null, null))
        assertFalse(JSONObject(String(transporte.pedidos.last().corpo!!)).has("wallpaper"))
    }

    @Test
    fun travaDeTesteSoDeixaGravarNoPerfilDeTeste() = runBlocking {
        val travada = SessaoCrunchyroll(
            transporte, sessaoSegura, "credencial-ficticia", "aparelho-ficticio", { agora },
            userAgent = "Teste/1.0", travaPerfil = "perfil-teste",
        )
        val cliente = ClienteCrunchyroll(transporte, travada)
        val tela = PerfisGerenciamentoCrunchyroll(cliente, perfilAtivo = { "perfil-teste" })
        suspend fun recusado(acao: suspend () -> Unit) {
            val antes = transporte.pedidos.size
            val erro = runCatching { acao() }.exceptionOrNull()
            assertEquals(CodigoErro.PERFIL_TRAVADO, (erro as ErroDados).codigo)
            assertEquals(antes, transporte.pedidos.size)
        }

        // Token de outro perfil: nem no perfil de teste se grava.
        transporte.respostas += tokenDe("perfil-1")
        travada.entrarComSenha("pessoa@example.com", "senha-ficticia")
        recusado { tela.editarPerfil("perfil-teste", DadosPerfilEdicao("X", null, fundo1)) }
        recusado { tela.criarPerfil(DadosPerfilEdicao("X", null, null)) }

        // Token do perfil de teste: o alvo de outro perfil continua recusado.
        transporte.respostas += tokenDe("perfil-teste")
        travada.trocarPerfil("perfil-teste")
        recusado { tela.editarPerfil("perfil-1", DadosPerfilEdicao("X", null, fundo1)) }
        recusado { cliente.delete("https://www.crunchyroll.com/accounts/v1/me/multiprofile/perfil-1") }
        recusado { cliente.patchPrincipalSemRenovar("/accounts/v1/me/multiprofile/perfil-1", "{}") }

        // Criar não, nem com o token do perfil de teste.
        recusado { tela.criarPerfil(DadosPerfilEdicao("X", null, null)) }

        // Fechada por padrão: sem o id do perfil de teste na rota, nada sai.
        val eu = "https://www.crunchyroll.com/accounts/v1/me"
        recusado { cliente.patch("$eu/profile", "{}") }
        recusado { cliente.patchPrincipalSemRenovar("/accounts/v1/me/profile", "{}") }
        recusado { cliente.post("$eu/profile?x=/multiprofile/perfil-teste", "{}") }
        recusado { cliente.delete("$eu/outra-rota/perfil-teste") }
        recusado { cliente.patch(eu, "{}") }
        recusado { cliente.post("$eu?x=1", "{}") }
        recusado {
            cliente.postPrincipal("/accounts/v1/conta-ficticia/devices/aparelho-2/deactivate")
        }

        transporte.respostas += lista("default.png")
        transporte.respostas += RespostaHttpCrua(200, """{"data":{"profile_id":"perfil-teste","profile_name":"X","is_primary":false}}""".toByteArray())
        tela.editarPerfil("perfil-teste", DadosPerfilEdicao("X", null, null))
        assertTrue(transporte.pedidos.any { it.metodo == "PATCH" })

        // Sub-rota do próprio perfil de teste passa; a de outro perfil, não.
        val base = "https://www.crunchyroll.com/accounts/v1/me/multiprofile"
        transporte.respostas += RespostaHttpCrua(200, "{}".toByteArray())
        cliente.post("$base/perfil-teste/pin?locale=pt-BR", "{}")
        assertTrue(transporte.pedidos.last().url.contains("/perfil-teste/pin"))
        recusado { cliente.post("$base/perfil-1/pin", "{}") }
        recusado { cliente.delete("$base/perfil-teste-2") }
    }

    @Test
    fun catalogoDeAvataresDeduplicaIds() = runBlocking {
        entrar()
        transporte.respostas += json("auth/assets_avatar_repetido.json")
        assertEquals(1, gerenciamento().listarAvataresDisponiveis().size)
    }
}
