package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Editar perfil: avatar e fundo só vão quando o usuário mudou; "Sem fundo" não é "não mexi". */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PerfisEditarMudouTest {

    private val conta = ContaFalsaListas()

    private fun gerenciamento() = PerfisGerenciamentoCrunchyroll(conta.cliente(), relogio = { conta.agora })

    private val avatar = "https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png"
    private val fundo = "https://static.crunchyroll.com/assets/wallpaper/1920x400/novo.png"

    private fun perfilComFundo(id: String = "perfil-9") {
        conta.perfis[id] = JSONObject().put("profile_id", id).put("profile_name", "Teste")
            .put("avatar", "velho.png").put("wallpaper", "do-outro-aparelho.png").put("is_primary", false)
    }

    private fun corpoDoPatch() = JSONObject(String(conta.pedidos.last { it.metodo == "PATCH" }.corpo!!))

    @Test
    fun soONomeMudouNaoEnviaAvatarNemFundoNemLeOMultiprofile() = runBlocking {
        conta.entrar()
        perfilComFundo()

        gerenciamento().editarPerfil(
            "perfil-9",
            DadosPerfilEdicao("Novo nome", avatar, null, avatarMudou = false, fundoMudou = false),
        )

        val corpo = corpoDoPatch()
        assertEquals(setOf("profile_name"), corpo.keys().asSequence().toSet())
        assertEquals("do-outro-aparelho.png", conta.perfis["perfil-9"]!!.getString("wallpaper"))
        assertEquals(0, conta.contar("GET", "/me/multiprofile"))
    }

    @Test
    fun semFundoEscolhidoRemoveOFundoDoPerfil() = runBlocking {
        conta.entrar()
        perfilComFundo()

        val salvo = gerenciamento().editarPerfil(
            "perfil-9",
            DadosPerfilEdicao("Teste", null, null, avatarMudou = false, fundoMudou = true),
        )

        assertTrue(corpoDoPatch().has("wallpaper"))
        assertFalse(corpoDoPatch().has("avatar"))
        assertEquals(null, salvo.fundo)
    }

    @Test
    fun semFundoEscolhidoSemFundoNaContaNaoEnviaNada() = runBlocking {
        conta.entrar()
        conta.perfis["perfil-9"] = JSONObject().put("profile_id", "perfil-9").put("profile_name", "Teste").put("is_primary", false)

        gerenciamento().editarPerfil("perfil-9", DadosPerfilEdicao("Teste", null, null, fundoMudou = true))

        assertFalse(corpoDoPatch().has("wallpaper"))
    }

    @Test
    fun fundoEAvatarEscolhidosSaoEnviadosPeloIdDoArquivo() = runBlocking {
        conta.entrar()
        perfilComFundo()

        gerenciamento().editarPerfil("perfil-9", DadosPerfilEdicao("Teste", avatar, fundo))

        assertEquals("hime-1.png", corpoDoPatch().getString("avatar"))
        assertEquals("novo.png", corpoDoPatch().getString("wallpaper"))
    }

    @Test
    fun avatarSemMudarNaoEhEnviadoMesmoComUrl() = runBlocking {
        conta.entrar()
        perfilComFundo()

        gerenciamento().editarPerfil("perfil-9", DadosPerfilEdicao("Teste", avatar, fundo, avatarMudou = false))

        assertFalse(corpoDoPatch().has("avatar"))
        assertTrue(corpoDoPatch().has("wallpaper"))
    }

    @Test
    fun aoCriarSoVaiOQueFoiEscolhidoEPerfilSemFundoNaoLeOMultiprofile() = runBlocking {
        conta.entrar()

        gerenciamento().criarPerfil(DadosPerfilEdicao("Novo", avatar, null))

        assertEquals("hime-1.png", corpoDoPatch().getString("avatar"))
        assertFalse(corpoDoPatch().has("wallpaper"))
        val indicePost = conta.pedidos.indexOfLast { it.metodo == "POST" && it.url.endsWith("/me/multiprofile") }
        assertTrue(indicePost >= 0)
        assertFalse(conta.pedidos.drop(indicePost + 1).any { it.metodo == "GET" && it.url.endsWith("/me/multiprofile") })
    }

    @Test
    fun aRotaEhSempreOMultiprofileDoPerfilAlvo() = runBlocking {
        conta.entrar()
        perfilComFundo()

        gerenciamento().editarPerfil("perfil-9", DadosPerfilEdicao("Teste", avatar, fundo))

        val patchs = conta.pedidos.filter { it.metodo == "PATCH" }
        assertEquals(1, patchs.size)
        assertTrue(patchs.single().url.endsWith("/accounts/v1/me/multiprofile/perfil-9"))
        assertEquals(0, conta.pedidos.count { it.url.contains("/me/profile") })
    }
}
