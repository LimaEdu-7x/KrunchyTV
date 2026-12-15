package dev.krunchytv.tv

import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.AutenticacaoFalsa
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.EstadoAutenticacao
import dev.krunchytv.tv.dados.SessaoSegura
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

class AutenticacaoTest {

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

    private val memoria = ArmazenamentoMemoria()
    private val sessao = SessaoSegura(
        memoria,
        AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
    )
    private var agora = 1_000L

    @Test
    fun comecaOcioso() {
        assertEquals(EstadoAutenticacao.Ocioso, AutenticacaoFalsa(relogio = { agora }).estado.value)
    }

    @Test
    fun emailValidoAutorizaEGuardaTokenCifrado() = runBlocking {
        val autenticacao = AutenticacaoFalsa(sessao = sessao, relogio = { agora })
        autenticacao.entrarComEmail("pessoa@example.com", "senha-de-teste")
        assertEquals(EstadoAutenticacao.Autorizado, autenticacao.estado.value)
        assertEquals("token-falso", sessao.token())
        assertTrue(memoria.valores.values.none { it.contains("token-falso") })
    }

    @Test
    fun emailInvalidoViraErro() = runBlocking {
        val autenticacao = AutenticacaoFalsa(relogio = { agora })
        autenticacao.entrarComEmail("sem-arroba", "x")
        assertEquals(EstadoAutenticacao.Erro(CodigoErro.LOGIN_INVALIDO), autenticacao.estado.value)
    }

    @Test
    fun senhaNaoFicaNoObjetoNemNoEstado() = runBlocking {
        val senha = "senha-secreta-123"
        val autenticacao = AutenticacaoFalsa(relogio = { agora })
        autenticacao.entrarComEmail("pessoa@example.com", senha)
        val campos = AutenticacaoFalsa::class.java.declaredFields
        assertTrue(campos.none { "senha" in it.name.lowercase() || "password" in it.name.lowercase() })
        for (campo in campos) {
            campo.isAccessible = true
            assertFalse((campo.get(autenticacao)?.toString() ?: "").contains(senha))
        }
        assertFalse(autenticacao.estado.value.toString().contains(senha))
    }

    @Test
    fun codigoDeDispositivoAutorizaNaSegundaConsulta() = runBlocking {
        val autenticacao = AutenticacaoFalsa(sessao = sessao, relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        val exibido = autenticacao.estado.value as EstadoAutenticacao.CodigoExibido
        assertEquals("ABC123", exibido.codigo)
        assertEquals("https://www.crunchyroll.com/activate", exibido.url)
        autenticacao.consultarCodigoDispositivo()
        assertTrue(autenticacao.estado.value is EstadoAutenticacao.CodigoExibido)
        autenticacao.consultarCodigoDispositivo()
        assertEquals(EstadoAutenticacao.Autorizado, autenticacao.estado.value)
    }

    @Test
    fun codigoExpiraPeloRelogio() = runBlocking {
        val autenticacao = AutenticacaoFalsa(relogio = { agora }, validadeCodigoMs = 100)
        autenticacao.iniciarCodigoDispositivo()
        agora += 101
        autenticacao.consultarCodigoDispositivo()
        assertEquals(EstadoAutenticacao.Erro(CodigoErro.TEMPO_ESGOTADO), autenticacao.estado.value)
    }

    @Test
    fun cancelarVoltaAoOcioso() = runBlocking {
        val autenticacao = AutenticacaoFalsa(relogio = { agora })
        autenticacao.iniciarCodigoDispositivo()
        autenticacao.cancelar()
        assertEquals(EstadoAutenticacao.Ocioso, autenticacao.estado.value)
    }
}
