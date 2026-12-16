package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Série com a dublagem em temporada própria (t1 = japonês, t2 = português, as duas "temporada 1"):
 * 429 e sessão vencida na t2 não podem ficar escondidos atrás da t1; outra falha não vira cache.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FontesComFalhaTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private var t2: () -> RespostaHttpCrua = { RespostaHttpCrua(200, episodios("e1b", "pt-BR")) }
    private var t1Servido = false
    private lateinit var sessao: SessaoCrunchyroll

    private fun episodios(id: String, audio: String) =
        """{"data":[{"id":"$id","episode_number":1,"season_number":1,"audio_locale":"$audio"}],"total":1}""".toByteArray()

    private val transporte = TransporteHttp { r ->
        val url = r.url
        when {
            url.contains("/auth/v1/token") ->
                RespostaHttpCrua(200, """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray())
            url.contains("/cms/series/") && url.contains("/seasons") ->
                RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"t1","season_number":1,"audio_locale":"ja-JP","number_of_episodes":1},{"id":"t2","season_number":1,"audio_locale":"pt-BR","number_of_episodes":1}]}""".toByteArray(),
                )
            url.contains("/cms/seasons/t1/") -> RespostaHttpCrua(200, episodios("e1", "ja-JP")).also { t1Servido = true }
            url.contains("/cms/seasons/t2/") -> {
                while (!t1Servido) delay(1) // a t2 só falha depois de a t1 ter dado certo
                t2()
            }
            url.contains("/playheads?") -> RespostaHttpCrua(200, "{}".toByteArray())
            else -> error("rota não prevista: $url")
        }
    }

    private fun repositorio(): RepositorioCrunchyroll {
        sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, relogio = { 1_000_000L }, audioDoApp = { "pt-BR" })
    }

    private suspend fun RepositorioCrunchyroll.deveFalharCom(codigo: CodigoErro) {
        try {
            episodiosDaTemporada("SERIEX", 1)
            fail("a falha tinha de subir")
        } catch (e: ErroDados) {
            assertEquals(codigo, e.codigo)
        }
    }

    @Test
    fun limiteNaTemporadaDeAudioSobeMesmoComAOutraLida() = runBlocking {
        t2 = { RespostaHttpCrua(429, ByteArray(0)) }
        repositorio().deveFalharCom(CodigoErro.LIMITE)
    }

    @Test
    fun sessaoVencidaNaTemporadaDeAudioSobeMesmoComAOutraLida() = runBlocking {
        t2 = {
            sessao.sair() // o 401 não renova: sem refresh token, a sessão acabou
            RespostaHttpCrua(401, ByteArray(0))
        }
        repositorio().deveFalharCom(CodigoErro.SESSAO)
    }

    @Test
    fun outraFalhaDevolveOParcialMasNaoViraCache() = runBlocking {
        val repo = repositorio()
        t2 = { RespostaHttpCrua(500, ByteArray(0)) }
        assertEquals(listOf("e1"), repo.episodiosDaTemporada("SERIEX", 1).map { it.id })
        // A t2 voltou: a leitura incompleta não pode ter ficado guardada.
        t2 = { RespostaHttpCrua(200, episodios("e1b", "pt-BR")) }
        val completa = repo.episodiosDaTemporada("SERIEX", 1)
        assertTrue("a segunda leitura refez a t2: ${completa.map { it.id }}", completa.map { it.id } == listOf("e1b"))
    }
}
