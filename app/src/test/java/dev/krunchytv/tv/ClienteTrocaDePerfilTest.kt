package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

/**
 * Pedido nascido num perfil não pode ser reenviado nem esperar token no perfil novo (nem leitura,
 * para não trazer dado do perfil novo a quem pediu no antigo); renovação normal continua reenviando.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClienteTrocaDePerfilTest {

    private val conta = ContaFalsaListas()

    private fun codigo(r: Result<*>) = (r.exceptionOrNull() as? ErroDados)?.codigo

    private fun ehTrocaDePerfil(corpo: ByteArray?) = corpo != null && String(corpo).contains("refresh_token_profile_id")

    @Test
    fun retryDo401NaoReenviaSeOPerfilTrocouNaEsperaDaRenovacao() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val fonte = FonteStreamCrunchyroll(conta.cliente(), conta.sessao, logar = {})
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "POST" && ehTrocaDePerfil(it.corpo)) portao.await() }
            var primeira = true
            conta.falhar = { if (it.metodo == "POST" && it.url.endsWith("/playheads") && primeira) { primeira = false; 401 } else null }

            val troca = async { conta.sessao.trocarPerfil("perfil-novo") } // segura a renovação
            yield()
            val grava = async { runCatching { fonte.salvarProgresso("ep-1", 300) } }
            yield()
            portao.complete(Unit)
            troca.await()

            assertEquals(CodigoErro.SESSAO, codigo(grava.await()))
            assertEquals(1, conta.contar("POST", "/playheads")) // só a 1a tentativa; o retry não saiu
        }
    }

    @Test
    fun renovacaoNormalNoRetryContinuaReenviando() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val fonte = FonteStreamCrunchyroll(conta.cliente(), conta.sessao, logar = {})
            var primeira = true
            conta.falhar = { if (it.metodo == "POST" && it.url.endsWith("/playheads") && primeira) { primeira = false; 401 } else null }

            fonte.salvarProgresso("ep-1", 300)

            assertEquals(2, conta.contar("POST", "/playheads"))
        }
    }

    @Test
    fun leituraEsperandoOTokenNaoVaiAoPerfilNovo() = runBlocking {
        withTimeout(20_000) {
            conta.entrar()
            val cliente = conta.cliente()
            conta.agora += 3_600_000L // o token venceu: o pedido espera a renovação
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "POST" && ehTrocaDePerfil(it.corpo)) portao.await() }

            val troca = async { conta.sessao.trocarPerfil("perfil-novo") }
            yield()
            val leitura = async { runCatching { cliente.getPrincipal("/content/v2/qualquer") } }
            yield()
            portao.complete(Unit)
            troca.await()

            assertEquals(CodigoErro.SESSAO, codigo(leitura.await()))
            assertEquals(0, conta.contar("GET", "/content/v2/qualquer"))
        }
    }

    @Test
    fun primeiraRenovacaoDoProcessoNaoDescartaOProgressoLegitimo() = runBlocking {
        withTimeout(20_000) {
            // Processo novo: há refresh token guardado, mas nenhum token em memória nem conta conhecida.
            val memoria = object : ArmazenamentoSeguro {
                val v = mutableMapOf<String, String>()
                override fun ler(nome: String) = v[nome]
                override fun gravar(nome: String, valor: String) { v[nome] = valor }
                override fun apagar(nome: String) { v.remove(nome) }
            }
            val segura = SessaoSegura(memoria, AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")))
            segura.guardar("refresh-guardado")
            val sessao = SessaoCrunchyroll(conta, segura, "credencial-ficticia", "aparelho-ficticio", { conta.agora }, userAgent = "Teste/1.0")
            assertNull(sessao.contaId)

            FonteStreamCrunchyroll(ClienteCrunchyroll(conta, sessao), sessao, logar = {}).salvarProgresso("ep-1", 300)

            assertEquals(1, conta.contar("POST", "/playheads"))
        }
    }
}
