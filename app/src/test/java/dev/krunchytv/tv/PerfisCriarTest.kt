package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Criar perfil: falha no PATCH depois do POST não pode virar um segundo perfil ao tentar de novo. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PerfisCriarTest {

    private val conta = ContaFalsaListas()

    private fun gerenciamento() = PerfisGerenciamentoCrunchyroll(conta.cliente(), relogio = { conta.agora })

    private val avatar = "https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png"

    private fun dados(nome: String = "Novo") = DadosPerfilEdicao(nome, avatar, null)

    @Test
    fun falhaNoPatchEntaoTentarDeNovoReaproveitaOPerfilCriado() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }

        val erro = runCatching { gerenciamento.criarPerfil(dados()) }.exceptionOrNull()
        assertTrue(erro != null)
        conta.falhar = { null }
        val salvo = gerenciamento.criarPerfil(dados())

        assertEquals(1, conta.contar("POST", "/me/multiprofile"))
        assertEquals(1, conta.perfis.size)
        assertEquals(conta.perfis.keys.single(), salvo.id)
        assertEquals("hime-1.png", conta.perfis.values.single().getString("avatar"))
    }

    @Test
    fun tentarDeNovoComOutroNomeRenomeiaOPerfilCriado() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Primeiro")) }
        conta.falhar = { null }

        gerenciamento.criarPerfil(dados("Segundo"))

        assertEquals(1, conta.perfis.size)
        assertEquals("Segundo", conta.perfis.values.single().getString("profile_name"))
    }

    @Test
    fun depoisDeCriarComSucessoOProximoCriarEhUmPerfilNovo() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()

        gerenciamento.criarPerfil(dados("Um"))
        gerenciamento.criarPerfil(dados("Dois"))

        assertEquals(2, conta.perfis.size)
    }

    @Test
    fun seOPerfilPendenteFoiApagadoCriaOutro() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Um")) }
        conta.falhar = { null }
        conta.perfis.clear() // apagado em outro aparelho

        val salvo = gerenciamento.criarPerfil(dados("Um"))

        assertEquals(2, conta.contar("POST", "/me/multiprofile"))
        assertEquals(listOf(salvo.id), conta.perfis.keys.toList())
    }

    @Test
    fun pendenteVenceDepoisDeDezMinutosELimparEsquece() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Um")) }
        conta.falhar = { null }
        conta.agora += 11 * 60_000L

        gerenciamento.criarPerfil(dados("Um"))
        assertEquals(2, conta.contar("POST", "/me/multiprofile"))

        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Dois")) }
        conta.falhar = { null }
        gerenciamento.limpar()
        gerenciamento.criarPerfil(dados("Dois"))
        assertEquals(4, conta.contar("POST", "/me/multiprofile"))
    }

    @Test
    fun perfilPendenteDeUmaContaNaoVaiParaOutraConta() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Da conta A")) }
        conta.falhar = { null }
        val idDaContaA = conta.perfis.keys.single()

        // Outra conta entra no mesmo aparelho sem ninguém chamar limpar().
        conta.sessao.sair()
        conta.contaDoToken = "conta-b"
        conta.entrar()
        val salvo = gerenciamento.criarPerfil(dados("Da conta B"))

        assertEquals(2, conta.contar("POST", "/me/multiprofile"))
        assertTrue(salvo.id != idDaContaA)
        assertTrue(conta.pedidos.last { it.metodo == "PATCH" }.url.endsWith("/${salvo.id}"))
        assertEquals("Da conta A", conta.perfis.getValue(idDaContaA).getString("profile_name"))
    }

    @Test
    fun perfilPendenteContinuaValendoNaMesmaConta() = runBlocking {
        conta.entrar()
        val gerenciamento = gerenciamento()
        conta.falhar = { if (it.metodo == "PATCH") 500 else null }
        runCatching { gerenciamento.criarPerfil(dados("Um")) }
        conta.falhar = { null }
        conta.sessao.sair()
        conta.entrar() // mesma conta, outro login

        gerenciamento.criarPerfil(dados("Um"))

        assertEquals(1, conta.contar("POST", "/me/multiprofile"))
    }

    @Test
    fun aceitaDataComoArrayAoCriarEAoEditar() = runBlocking {
        conta.entrar()
        val transporte = TransporteHttp { r ->
            when {
                r.url.contains("/accounts/v1/me/multiprofile") && r.metodo == "POST" -> {
                    val obj = JSONObject().put("profile_id", "p-arr").put("profile_name", "Array").put("is_primary", false)
                    RespostaHttpCrua(200, JSONObject().put("data", JSONArray().put(obj)).toString().toByteArray())
                }
                r.url.contains("/accounts/v1/me/multiprofile/") && r.metodo == "PATCH" -> {
                    val obj = JSONObject().put("profile_id", "p-arr").put("profile_name", "Editado").put("is_primary", false)
                    RespostaHttpCrua(200, JSONObject().put("data", JSONArray().put(obj)).toString().toByteArray())
                }
                else -> conta.executar(r)
            }
        }
        val gerenciamento = PerfisGerenciamentoCrunchyroll(ClienteCrunchyroll(transporte, conta.sessao), relogio = { conta.agora })

        val criado = gerenciamento.criarPerfil(DadosPerfilEdicao("Array", null, null))
        assertEquals("p-arr", criado.id)
        val editado = gerenciamento.editarPerfil("p-arr", DadosPerfilEdicao("Editado", null, null))
        assertEquals("Editado", editado.nome)
    }

    @Test
    fun postSemIdLegivelReleListaEAchaNovoSemRepetirPost() = runBlocking {
        conta.entrar()
        var posts = 0
        val transporte = TransporteHttp { r ->
            if (r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST") {
                posts++
                conta.executar(r)
                RespostaHttpCrua(200, "{}".toByteArray())
            } else {
                conta.executar(r)
            }
        }
        val gerenciamento = PerfisGerenciamentoCrunchyroll(ClienteCrunchyroll(transporte, conta.sessao), relogio = { conta.agora })

        val salvo = gerenciamento.criarPerfil(dados("SemId"))

        assertEquals(1, posts)
        assertEquals(conta.perfis.keys.single(), salvo.id)
        assertEquals("hime-1.png", conta.perfis.values.single().getString("avatar"))
    }

    @Test
    fun limiteDePerfisAtingidoDaErroProprioSemEnviarPost() = runBlocking {
        conta.entrar()
        repeat(5) { i ->
            conta.perfis["p-$i"] = JSONObject().put("profile_id", "p-$i").put("profile_name", "P$i").put("is_primary", i == 0)
        }
        val gerenciamento = gerenciamento()

        val erro = runCatching { gerenciamento.criarPerfil(dados("Sexto")) }.exceptionOrNull() as? ErroDados

        assertEquals(CodigoErro.LIMITE_PERFIS, erro?.codigo)
        assertEquals(0, conta.contar("POST", "/me/multiprofile"))
    }

    @Test
    fun usernameDuplicadoNoPostTentaComSufixoUnico() = runBlocking {
        conta.entrar()
        val usernames = mutableListOf<String>()
        val transporte = TransporteHttp { r ->
            if (r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST") {
                val u = JSONObject(String(r.corpo!!)).getString("username")
                usernames += u
                if (u == "joao") RespostaHttpCrua(409, ByteArray(0)) else conta.executar(r)
            } else {
                conta.executar(r)
            }
        }
        val gerenciamento = PerfisGerenciamentoCrunchyroll(ClienteCrunchyroll(transporte, conta.sessao), relogio = { conta.agora })

        val salvo = gerenciamento.criarPerfil(DadosPerfilEdicao("Joao", null, null))

        assertTrue(salvo.id.isNotBlank())
        assertEquals(2, usernames.size)
        assertEquals("joao", usernames[0])
        assertTrue(usernames[1].startsWith("joao") && usernames[1].length > "joao".length)
    }
}
