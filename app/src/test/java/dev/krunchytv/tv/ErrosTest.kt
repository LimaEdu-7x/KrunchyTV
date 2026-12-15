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
}
