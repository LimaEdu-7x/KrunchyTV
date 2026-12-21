package dev.krunchytv.tv

import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.ErroHttp
import dev.krunchytv.tv.dados.classificar
import dev.krunchytv.tv.dados.avisoDeErro
import dev.krunchytv.tv.ui.mapearErroParaCatalogo
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ErrosTest {

    @Test
    fun httpViraCodigo() {
        assertEquals(CodigoErro.SESSAO, classificar(ErroHttp(401)))
        assertEquals(CodigoErro.SESSAO, classificar(ErroHttp(403)))
        assertEquals(CodigoErro.NAO_ENCONTRADO, classificar(ErroHttp(404)))
        assertEquals(CodigoErro.LIMITE, classificar(ErroHttp(429)))
        assertEquals(CodigoErro.SERVIDOR, classificar(ErroHttp(503)))
        assertEquals(CodigoErro.ERRO_INTERNO, classificar(ErroHttp(418)))
    }

    @Test
    fun redeViraCodigo() {
        assertEquals(CodigoErro.SEM_CONEXAO, classificar(UnknownHostException()))
        assertEquals(CodigoErro.SEM_CONEXAO, classificar(ConnectException()))
        assertEquals(CodigoErro.TEMPO_ESGOTADO, classificar(SocketTimeoutException()))
        assertEquals(CodigoErro.FALHA_REDE, classificar(IOException()))
    }

    @Test
    fun avisoDeMinhaListaTemOCodigoKtv() {
        assertEquals(
            "Não foi possível atualizar a Minha lista (KTV-CR-01)",
            avisoDeErro(ErroDados(CodigoErro.SESSAO)),
        )
        assertEquals(
            "Não foi possível atualizar a Minha lista (KTV-NET-01)",
            avisoDeErro(UnknownHostException()),
        )
    }

    @Test
    fun timeoutDeCorrotinaViraCodigo() = runBlocking {
        val erro = runCatching { withTimeout(10) { delay(200) } }.exceptionOrNull()
        assertEquals(CodigoErro.TEMPO_ESGOTADO, classificar(erro!!))
    }

    @Test
    fun parseEDadosViraCodigo() {
        assertEquals(CodigoErro.RESPOSTA_INVALIDA, classificar(JSONException("ruim")))
        assertEquals(CodigoErro.DADOS_LOCAIS, classificar(IllegalStateException()))
        assertEquals(CodigoErro.DADOS_LOCAIS, classificar(IllegalArgumentException()))
        assertEquals(CodigoErro.CHAVE_INVALIDA, classificar(ErroDados(CodigoErro.CHAVE_INVALIDA)))
        assertEquals(CodigoErro.ERRO_INTERNO, classificar(RuntimeException()))
    }

    @Test
    fun travaDeTesteApareceNaTelaComoVersaoDeTestes() {
        val cartao = mapearErroParaCatalogo(ErroDados(CodigoErro.PERFIL_TRAVADO))
        assertEquals("KTV-APP-06", cartao.id)
        assertTrue(cartao.oQueAconteceu.contains("só o perfil Teste"))
    }

    @Test
    fun recusaAoApagarPerfilMostraOrientacaoSemMandarAoLogin() {
        val cartao = mapearErroParaCatalogo(ErroDados(CodigoErro.PERFIL_RECUSADO, status = 401))
        assertEquals("KTV-CR-09", cartao.id)
        assertEquals("Não foi possível apagar o perfil", cartao.titulo)
        assertTrue(cartao.oQueAconteceu.contains("A Crunchyroll recusou o pedido"))
        assertTrue(cartao.oQueAconteceu.contains("pelo app da Crunchyroll"))
        assertFalse(cartao.oQueAconteceu.contains("entre de novo", ignoreCase = true))
        assertFalse(cartao.causas.any { it.contains("entrar", ignoreCase = true) || it.contains("login", ignoreCase = true) })
    }

    @Test
    fun idsSeguemOPadraoKtv() {
        for (codigo in CodigoErro.entries) {
            assertTrue(codigo.id, Regex("KTV-(NET|CR|APP|AUTH)-\\d{2,3}").matches(codigo.id))
        }
    }

    @Test
    fun mensagensNaoTemUrlHttpNemSegredo() {
        for (codigo in CodigoErro.entries) {
            assertFalse(codigo.id, codigo.mensagem.contains("http", ignoreCase = true))
            assertFalse(codigo.id, codigo.mensagem.contains("/"))
            assertFalse(codigo.id, codigo.mensagem.contains("token", ignoreCase = true))
            assertFalse(codigo.id, codigo.mensagem.contains("conta", ignoreCase = true))
        }
    }

    @Test
    fun erroDadosUsaIdEMensagemPropriosComStatusHttpSemVazarCorpo() {
        val resposta = mapearErroParaCatalogo(ErroDados(CodigoErro.RESPOSTA_INVALIDA))
        assertEquals("KTV-CR-05", resposta.id)
        assertTrue(resposta.oQueAconteceu.contains(CodigoErro.RESPOSTA_INVALIDA.mensagem))
        assertTrue(resposta.causas.isNotEmpty())

        val limitePerfis = mapearErroParaCatalogo(ErroDados(CodigoErro.LIMITE_PERFIS))
        assertEquals("KTV-APP-09", limitePerfis.id)
        assertTrue(limitePerfis.oQueAconteceu.contains(CodigoErro.LIMITE_PERFIS.mensagem))
        assertTrue(limitePerfis.causas.isNotEmpty())

        val sessao = mapearErroParaCatalogo(ErroDados(CodigoErro.SESSAO))
        assertEquals("KTV-CR-01", sessao.id)
        assertTrue(sessao.oQueAconteceu.contains(CodigoErro.SESSAO.mensagem))

        val http409 = mapearErroParaCatalogo(ErroDados(CodigoErro.ERRO_INTERNO, RuntimeException("corpo secreto"), status = 409))
        assertEquals("KTV-APP-03", http409.id)
        assertTrue(http409.oQueAconteceu.contains("409"))
        assertFalse(http409.oQueAconteceu.contains("corpo secreto"))

        assertEquals("KTV-AUTH-001", mapearErroParaCatalogo(ErroDados(CodigoErro.LOGIN_INVALIDO)).id)
        assertEquals("KTV-AUTH-002", mapearErroParaCatalogo(ErroDados(CodigoErro.CODIGO_EXPIRADO)).id)
        assertEquals("KTV-APP-06", mapearErroParaCatalogo(ErroDados(CodigoErro.PERFIL_TRAVADO)).id)
        assertEquals("KTV-APP-001", mapearErroParaCatalogo(RuntimeException("inesperado")).id)
    }
}
