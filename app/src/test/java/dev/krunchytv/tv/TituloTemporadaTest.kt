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
import dev.krunchytv.tv.dados.limparTituloTemporada
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Título de temporada sem o sufixo de dublagem. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TituloTemporadaTest {

    private fun limpo(t: String) = limparTituloTemporada(t, "Temporada 9")

    @Test
    fun tiraSufixoDeDublagemEDeIdioma() {
        assertEquals("Wano", limpo("Wano (English Dub)"))
        assertEquals("Wano", limpo("Wano (Dublado)"))
        assertEquals("Wano", limpo("Wano (Dublagem em Português)"))
        assertEquals("Wano", limpo("Wano (Portuguese)"))
        assertEquals("Wano", limpo("Wano (Doblaje Latino)"))
        assertEquals("Wano", limpo("Wano (Spanish Dub) "))
        assertEquals("Wano", limpo("Wano - English Dub"))
        assertEquals("Wano", limpo("Wano (Dub) (English)"))
        assertEquals("Wano", limpo("Wano [Dublado]"))
    }

    @Test
    fun deixaOQueNaoEDublagem() {
        assertEquals("Hunter x Hunter (2011)", limpo("Hunter x Hunter (2011)"))
        assertEquals("Arco Final (Parte 2)", limpo("Arco Final (Parte 2)"))
        assertEquals("Spy x Family - Parte 2", limpo("Spy x Family - Parte 2"))
        assertEquals("Season 2", limpo("Season 2"))
        assertEquals("Português para Iniciantes", limpo("Português para Iniciantes"))
    }

    @Test
    fun tituloSoDeSufixoUsaAReserva() {
        assertEquals("Temporada 9", limpo("(English Dub)"))
        assertEquals("Temporada 9", limpo("  "))
    }

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    @Test
    fun temporadasDoRepositorioJaVemLimpas() = runBlocking {
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/auth/v1/token")) {
                RespostaHttpCrua(200, """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"c"}""".toByteArray())
            } else {
                RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"t1","season_number":1,"title":"Arco Um (English Dub)","audio_locale":"en-US"},
                        {"id":"t2","season_number":1,"title":"Arco Um","audio_locale":"ja-JP"},
                        {"id":"t3","season_number":2,"title":"(Dublado)","audio_locale":"pt-BR"}]}""".toByteArray(),
                )
            }
        }
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
        val lista = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao).temporadas("x")
        assertEquals(listOf(1 to "Arco Um", 2 to "Temporada 2"), lista.map { it.numero to it.titulo })
    }
}
