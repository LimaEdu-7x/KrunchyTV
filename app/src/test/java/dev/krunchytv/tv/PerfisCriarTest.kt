package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import kotlinx.coroutines.runBlocking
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
}
