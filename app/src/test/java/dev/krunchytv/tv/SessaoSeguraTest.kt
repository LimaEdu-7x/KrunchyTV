package dev.krunchytv.tv

import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.apagarChavesAntigas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.spec.SecretKeySpec

/** O cofre do login (SessaoSegura + AES-GCM), que não muda, e a limpeza única das chaves antigas. */
class SessaoSeguraTest {

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    // Chave fixa só para o teste: nenhum segredo real no arquivo.
    private val chaveFixa = SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")
    private val memoria = ArmazenamentoMemoria()
    private val sessao = SessaoSegura(memoria, AesGcmCriptografia(chaveFixa))

    @Test
    fun guardaCifradoEDevolveIgual() {
        sessao.guardar("token-secreto")
        sessao.guardarConta("conta-secreta")
        assertTrue(memoria.valores.values.none { it.contains("secret") })
        assertEquals("token-secreto", sessao.token())
        assertEquals("conta-secreta", sessao.tokenConta())
    }

    @Test
    fun encerrarApagaOsDois() {
        sessao.guardar("a")
        sessao.guardarConta("b")
        sessao.encerrar()
        assertNull(sessao.token())
        assertNull(sessao.tokenConta())
        assertTrue(memoria.valores.isEmpty())
    }

    @Test
    fun valorAdulteradoNaoDecifraEApagaAEntrada() {
        sessao.guardar("token")
        val nome = memoria.valores.keys.first()
        memoria.valores[nome] = memoria.valores.getValue(nome).dropLast(4) + "AAAA"
        assertNull(sessao.token())
        assertTrue(memoria.valores.isEmpty())
    }

    @Test
    fun chaveAntigaDeAniDbETraktSaiUmaVezSemMexerNoLogin() {
        sessao.guardar("token")
        sessao.guardarConta("conta")
        memoria.valores["chave.anidb"] = "cifrado-1"
        memoria.valores["chave.trakt"] = "cifrado-2"
        memoria.valores["outra.coisa"] = "fica"

        apagarChavesAntigas(memoria)

        assertNull(memoria.valores["chave.anidb"])
        assertNull(memoria.valores["chave.trakt"])
        assertEquals("fica", memoria.valores["outra.coisa"])
        assertEquals("token", sessao.token())
        assertEquals("conta", sessao.tokenConta())
    }

    @Test
    fun aLimpezaRodaUmaVezSo() {
        apagarChavesAntigas(memoria)
        // Algo gravado depois, com o mesmo nome, não é tocado de novo (a marca já existe).
        memoria.valores["chave.trakt"] = "nova"
        apagarChavesAntigas(memoria)
        assertEquals("nova", memoria.valores["chave.trakt"])
        assertFalse(memoria.valores.isEmpty())
    }

    @Test
    fun falhaNaLimpezaNaoDerrubaOAppETentaDeNovoNaProximaAbertura() {
        var falhar = true
        val quebradico = object : ArmazenamentoSeguro {
            val v = mutableMapOf("chave.trakt" to "cifrado")
            override fun ler(nome: String) = v[nome]
            override fun gravar(nome: String, valor: String) { v[nome] = valor }
            override fun apagar(nome: String) {
                if (falhar) throw IllegalStateException("disco cheio")
                v.remove(nome)
            }
        }

        apagarChavesAntigas(quebradico) // não lança

        assertEquals("cifrado", quebradico.v["chave.trakt"])
        assertNull(quebradico.v["limpeza.chaves-antigas"]) // sem marca: tenta de novo

        falhar = false
        apagarChavesAntigas(quebradico)

        assertNull(quebradico.v["chave.trakt"])
        assertEquals("1", quebradico.v["limpeza.chaves-antigas"])
    }
}
