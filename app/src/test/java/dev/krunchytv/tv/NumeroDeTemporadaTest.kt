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
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * O número da temporada é um só: o da lista de temporadas. Especiais (temporada 0) existem na lista e
 * precisam abrir; o número de exibição do item pode divergir do da lista sem quebrar o "próximo".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NumeroDeTemporadaTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    /** Lista: t0 = especiais (season_number 0); t1 é exibida como "3". Os itens de t1 dizem display 1. */
    private val transporte = TransporteHttp { r ->
        val url = r.url
        fun ok(corpo: String) = RespostaHttpCrua(200, corpo.toByteArray())
        when {
            url.contains("/auth/v1/token") ->
                ok("""{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""")
            url.contains("/cms/series/") && url.contains("/seasons") ->
                ok("""{"data":[{"id":"t0","season_number":0,"number_of_episodes":1},{"id":"t1","season_number":1,"season_display_number":3,"number_of_episodes":2}]}""")
            url.contains("/cms/seasons/t0/") ->
                ok("""{"data":[{"id":"sp1","season_number":0,"sequence_number":1,"season_id":"t0"}],"total":1}""")
            url.contains("/cms/seasons/t1/") ->
                ok(
                    """{"data":[{"id":"e1","episode_number":1,"season_number":1,"season_display_number":1,"season_id":"t1"},""" +
                        """{"id":"e2","episode_number":2,"season_number":1,"season_display_number":1,"season_id":"t1"}],"total":2}""",
                )
            url.contains("/cms/episodes/sp1") ->
                ok("""{"data":[{"id":"sp1","season_number":0,"sequence_number":1,"season_id":"t0"}]}""")
            url.contains("/cms/episodes/e2") ->
                ok("""{"data":[{"id":"e2","episode_number":2,"season_number":1,"season_display_number":1,"season_id":"t1"}]}""")
            url.contains("/playheads?") -> ok("{}")
            else -> error("rota não prevista: $url")
        }
    }

    private fun repositorio(): RepositorioCrunchyroll {
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        runBlocking { sessao.entrarComSenha("pessoa@example.com", "senha-ficticia") }
        return RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, relogio = { 1_000_000L }, audioDoApp = { "ja-JP" })
    }

    @Test
    fun episodioDeEspecialAbrePorIdQuandoATemporadaZeroEstaNaLista() = runBlocking {
        val repo = repositorio()
        assertEquals(listOf(0, 3), repo.temporadas("SERIEX").map { it.numero })
        val especial = repo.episodioPorId("SERIEX", "sp1")
        assertNotNull(especial)
        assertEquals(0, especial!!.temporada)
    }

    @Test
    fun episodiosTemOMesmoNumeroDeTemporadaDaLista() = runBlocking {
        val repo = repositorio()
        assertEquals(setOf(3), repo.episodiosDaTemporada("SERIEX", 3).map { it.temporada }.toSet())
        assertEquals(setOf(0), repo.episodiosDaTemporada("SERIEX", 0).map { it.temporada }.toSet())
        assertEquals(setOf(0, 3), repo.episodios("SERIEX").map { it.temporada }.toSet())
    }

    @Test
    fun proximoEpisodioSegueMesmoComNumeroDeExibicaoDivergente() = runBlocking {
        val repo = repositorio()
        val primeiro = repo.episodiosDaTemporada("SERIEX", 3).first()
        assertEquals("e2", repo.proximoEpisodio("SERIEX", primeiro)?.id)
    }

    @Test
    fun episodioPorIdUsaONumeroDaLista() = runBlocking {
        assertEquals(3, repositorio().episodioPorId("SERIEX", "e2")?.temporada)
    }

    @Test
    fun proximoDoEspecialVaiParaATemporadaSeguinte() = runBlocking {
        val repo = repositorio()
        val especial = repo.episodiosDaTemporada("SERIEX", 0).single()
        assertEquals("e1", repo.proximoEpisodio("SERIEX", especial)?.id)
    }
}
