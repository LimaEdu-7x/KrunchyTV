package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.mascararEmail
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** Endereços fictícios (example.com): a máscara e o caminho até ela. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EmailMascaradoTest {

    @Test
    fun mostraNoMaximoDoisCaracteresENuncaMaisQueAMetade() {
        assertEquals("•••@example.com", mascararEmail("a@example.com")) // 1 letra: nenhuma
        assertEquals("a•••@example.com", mascararEmail("ab@example.com")) // 2 letras: 1
        assertEquals("a•••@example.com", mascararEmail("abc@example.com"))
        assertEquals("ab•••@example.com", mascararEmail("abcd@example.com"))
        assertEquals("fu•••@example.com", mascararEmail("fuba.fictício@example.com"))
    }

    @Test
    fun oTamanhoDoNomeNaoApareceENadaDoRestoVaza() {
        val curto = mascararEmail("pessoa@example.com")!!
        val longo = mascararEmail("pessoa.ficticia.com.nome.longo@example.com")!!
        assertEquals(curto.length, longo.length)
        assertFalse("ssoa" in curto)
        assertFalse("ficticia" in longo)
        // O que vem depois de + também não aparece.
        assertEquals("fu•••@example.com", mascararEmail("fu+filtro@example.com"))
    }

    @Test
    fun naoPartePareDeEmoji() {
        assertEquals("😀😀•••@example.com", mascararEmail("😀😀😀😀😀@example.com"))
    }

    @Test
    fun aceitaEspacoNasPontasEMaiusculas() {
        assertEquals("Pe•••@Example.com", mascararEmail("  Pessoa@Example.com \n"))
    }

    @Test
    fun textoQueNaoEEmailNuncaVoltaCru() {
        listOf(null, "", "   ", "semarroba", "@example.com", "pessoa@", "pes soa@example.com", "a\u0000b@example.com")
            .forEach { assertNull(it, mascararEmail(it)) }
    }

    // ---------------------------------------------------------------- do servidor até a máscara

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private val inteiro = "pessoa.ficticia@example.com"
    private var corpo = """{"email":"$inteiro","username":"Pessoa"}"""
    private var status = 200
    private var chamadas = 0

    private val transporte = TransporteHttp { requisicao ->
        if (requisicao.url.contains("/auth/v1/token")) {
            RespostaHttpCrua(
                200,
                """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
            )
        } else {
            chamadas++
            RespostaHttpCrua(status, corpo.toByteArray())
        }
    }

    private fun repositorio(): RepositorioCrunchyroll {
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(
                ArmazenamentoMemoria(),
                AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
            ),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("login.ficticio@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)
    }

    private fun semRastroDoEndereco(vararg partes: String) {
        val logs = ShadowLog.getLogs().joinToString("\n") { "${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" }
        partes.forEach { assertFalse("log vazou $it", it in logs) }
    }

    @Test
    fun devolveSoAMascaraEGuardaEmMemoriaSemNovaChamada() = runBlocking {
        val repo = repositorio()
        assertEquals("pe•••@example.com", repo.emailMascarado())
        assertEquals("pe•••@example.com", repo.emailMascarado())
        assertEquals(1, chamadas)
        semRastroDoEndereco(inteiro, "ficticia")
    }

    @Test
    fun aceitaOEmailDentroDeData() = runBlocking {
        corpo = """{"data":{"email":"$inteiro"}}"""
        assertEquals("pe•••@example.com", repositorio().emailMascarado())
    }

    @Test
    fun falhaOuRespostaEstranhaViraNullSemVazarNadaNoErroNemNoLog() = runBlocking {
        val repo = repositorio()
        // JSON quebrado: a mensagem do JSONException traria o corpo inteiro.
        corpo = """{"email":"$inteiro","username":"""
        assertNull(repo.emailMascarado())
        // Sem o campo, ou o campo não é e-mail.
        corpo = """{"username":"Pessoa"}"""
        assertNull(repo.emailMascarado())
        corpo = """{"email":"nao-e-email"}"""
        assertNull(repo.emailMascarado())
        // Erro HTTP.
        corpo = """{"email":"$inteiro"}"""
        status = 500
        assertNull(repo.emailMascarado())
        status = 429
        assertNull(repo.emailMascarado())
        semRastroDoEndereco(inteiro, "ficticia")
        // Falha não fica guardada: voltou, aparece.
        status = 200
        assertEquals("pe•••@example.com", repo.emailMascarado())
        assertTrue(chamadas >= 5)
    }

    @Test
    fun falsoNaoTemEmail() = runBlocking {
        assertNull(dev.krunchytv.tv.dados.RepositorioFalso { "" }.emailMascarado())
    }
}
