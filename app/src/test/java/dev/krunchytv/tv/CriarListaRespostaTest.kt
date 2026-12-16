package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A criação aceita o id de qualquer formato que a API já devolveu (`data` array, `data` objeto, `list_id` ou `id`) e,
 * sem id, acha a lista nova pela diferença entre os ids de antes e de depois. O POST nunca é repetido.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CriarListaRespostaTest {

    private val conta = ContaFalsaListas()

    private fun codigo(r: Result<*>) = (r.exceptionOrNull() as? ErroDados)?.codigo

    @Test
    fun dataComoArrayDevolveOIdSemReler() = runBlocking {
        conta.entrar()

        val id = conta.repositorio().criarLista("Nova")

        assertEquals(conta.listas.keys.single(), id)
        assertEquals(1, conta.contar("POST", "/custom-lists"))
        assertEquals(1, conta.contar("GET", "/custom-lists")) // só a contagem de antes, nenhuma releitura
    }

    @Test
    fun dataComoObjetoComListIdDevolveOId() = runBlocking {
        conta.entrar()
        conta.respostaDeCriar = { id, _ -> JSONObject().put("data", JSONObject().put("list_id", id)).toString() }

        assertEquals(conta.repositorio().criarLista("Nova"), conta.listas.keys.single())
        assertEquals(1, conta.contar("GET", "/custom-lists"))
    }

    @Test
    fun dataComoArrayComIdEmVezDeListIdDevolveOId() = runBlocking {
        conta.entrar()
        conta.respostaDeCriar = { id, _ -> JSONObject().put("data", JSONArray().put(JSONObject().put("id", id))).toString() }

        assertEquals(conta.repositorio().criarLista("Nova"), conta.listas.keys.single())
    }

    @Test
    fun semIdNaRespostaAcheONovoPelaDiferencaDeIds() = runBlocking {
        conta.entrar()
        conta.lista("velha")
        conta.respostaDeCriar = { _, _ -> """{"data":[]}""" }

        val id = conta.repositorio().criarLista("Nova")

        assertEquals("nova-1", id)
        assertEquals(1, conta.contar("POST", "/custom-lists"))
    }

    @Test
    fun semIdENenhumaListaNovaDaRespostaInvalidaSemRepetirOPost() = runBlocking {
        conta.entrar()
        conta.respostaDeCriar = { id, _ -> conta.listas.remove(id); """{"data":[]}""" } // 2xx, mas a lista não aparece

        val erro = runCatching { conta.repositorio().criarLista("Nova") }

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, codigo(erro))
        assertEquals(1, conta.contar("POST", "/custom-lists"))
    }

    @Test
    fun tituloRepetidoNaoConfundeANovaComAVelha() = runBlocking {
        conta.entrar()
        conta.lista("velha")
        conta.titulos["velha"] = "Igual"
        conta.respostaDeCriar = { _, _ -> "{}" }

        val id = conta.repositorio().criarLista("Igual")

        assertNotEquals("velha", id)
        assertEquals("nova-1", id)
    }

    @Test
    fun duasListasNovasNaReleituraNaoAdivinhamEDaErro() = runBlocking {
        conta.entrar()
        conta.respostaDeCriar = { _, _ -> conta.lista("de-outro-aparelho"); "{}" } // outra lista surgiu junto
        val erro = runCatching { conta.repositorio().criarLista("Nova") }

        assertEquals(CodigoErro.RESPOSTA_INVALIDA, codigo(erro))
        assertEquals(1, conta.contar("POST", "/custom-lists"))
    }

    @Test
    fun trocaDePerfilNoMeioNaoLeNemEscreveNoPerfilNovo() = runBlocking {
        conta.entrar()
        conta.respostaDeCriar = { _, _ -> "{}" }
        val repositorio = conta.repositorio()
        // o perfil muda logo depois do POST, antes da releitura de ids
        conta.depois = { if (it.metodo == "POST" && it.url.contains("/custom-lists")) conta.sessao.trocarPerfil("perfil-novo") }

        val erro = runCatching { repositorio.criarLista("Nova") }

        assertEquals(CodigoErro.SESSAO, codigo(erro))
        assertEquals(1, conta.contar("POST", "/custom-lists"))
        assertEquals(1, conta.contar("GET", "/custom-lists")) // a releitura não saiu para o perfil novo
        assertTrue(conta.pedidos.none { it.url.contains("perfil-novo") })
    }
}
