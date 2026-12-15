package dev.krunchytv.tv

import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.NotaAniList
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotaAniListTest {
    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private fun obra(titulo: String, ano: Int, nota: Int, formato: String = "TV") =
        """{"format":"$formato","averageScore":$nota,"startDate":{"year":$ano},""" +
            """"title":{"english":"$titulo","romaji":null},"synonyms":[]}"""

    private fun resposta(vararg obras: String) =
        """{"data":{"Page":{"media":[${obras.joinToString(",")}]}}}"""

    @Test
    fun casaPorTituloEAnoEGuardaNaSessao() = runBlocking {
        var consultas = 0
        val fonte = NotaAniList {
            consultas++
            resposta(obra("Hunter x Hunter", 1999, 84), obra("Hunter x Hunter (2011)", 2011, 89))
        }
        assertEquals(89, fonte.nota("A") { "Hunter x Hunter" to 2011 })
        assertEquals(89, fonte.nota("A") { error("não busca de novo") })
        assertEquals(1, consultas)
    }

    @Test
    fun semCertezaNaoDaNota() = runBlocking {
        val fonte = NotaAniList {
            resposta(obra("Show", 2020, 70), obra("Show", 2021, 80), obra("Show 2", 2015, 90), obra("Show", 2015, 60, "OVA"))
        }
        assertNull(fonte.nota("dois") { "Show" to 2020 })
        assertNull(fonte.nota("outro") { "Show" to 2015 })
        assertNull(fonte.nota("semAno") { "Show" to 0 })
    }

    @Test
    fun repositorioComOutraFonteNaoFazConsultaAlguma() = runBlocking {
        val pedidos = mutableListOf<String>()
        fun gravada(nome: String) =
            javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.readBytes()
        val transporte = TransporteHttp {
            pedidos += "crunchyroll"
            RespostaHttpCrua(200, gravada("auth/token.json"))
        }
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(ArmazenamentoMemoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16), "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
        pedidos.clear()
        var ligado = false
        val repositorio = RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao,
            aniList = NotaAniList { pedidos += "anilist"; "" },
            aniListLigado = { ligado },
        )
        assertNull(repositorio.notaAniList("A"))
        assertEquals(emptyList<String>(), pedidos)
        // Controle: ligado, o mesmo repositório pede a série.
        ligado = true
        assertNull(repositorio.notaAniList("A"))
        assertEquals(listOf("crunchyroll"), pedidos)
    }

    @Test
    fun falhaDeRedeNaoFicaNoCache() = runBlocking {
        var falhar = true
        val fonte = NotaAniList { if (falhar) error("sem rede") else resposta(obra("Show", 2020, 70)) }
        runCatching { fonte.nota("A") { "Show" to 2020 } }
        falhar = false
        assertEquals(70, fonte.nota("A") { "Show" to 2020 })
    }
}
