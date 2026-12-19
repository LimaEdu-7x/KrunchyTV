package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Provas da revisão da v0.9.11 (dados). Não são testes do app: documentam o que o código atual
 * faz de errado e devem falhar enquanto o defeito existir.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class Revisao0911DadosTest {

    private val conta = ContaFalsaListas()
    private val avatar = "https://static.crunchyroll.com/assets/avatar/170x170/hime-1.png"

    private fun gerenciamento(transporte: TransporteHttp) =
        PerfisGerenciamentoCrunchyroll(ClienteCrunchyroll(transporte, conta.sessao), relogio = { conta.agora })

    private fun perfil(id: String, nome: String, principal: Boolean = false) = JSONObject()
        .put("profile_id", id).put("profile_name", nome).put("is_primary", principal)

    /**
     * (b) Se o POST devolver `data` com a lista de perfis, o primeiro é o principal: o app o toma
     * como recém-criado e o PATCH de avatar/fundo cai NELE.
     */
    @Test
    fun criarComDataArrayDeTodosOsPerfisNaoPodeEditarOPerfilPrincipal() = runBlocking {
        conta.entrar()
        conta.perfis["principal"] = perfil("principal", "Principal", principal = true)
        val transporte = TransporteHttp { r ->
            when {
                r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "GET" ->
                    conta.executar(r)
                r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST" -> {
                    val novo = perfil("novo-x", "Novo")
                    conta.perfis["novo-x"] = novo
                    val data = JSONArray().put(conta.perfis.getValue("principal")).put(novo)
                    RespostaHttpCrua(200, JSONObject().put("data", data).toString().toByteArray())
                }
                else -> conta.executar(r)
            }
        }

        gerenciamento(transporte).criarPerfil(DadosPerfilEdicao("Novo", avatar, null))

        val patch = conta.pedidos.last { it.metodo == "PATCH" }
        assertTrue("PATCH foi para ${patch.url}", patch.url.endsWith("/novo-x"))
        assertEquals("", conta.perfis.getValue("principal").optString("avatar"))
    }

    /** (b) No PATCH, o perfil devolvido tem de ser o alvo, não o primeiro da lista. */
    @Test
    fun editarPerfilDevolveOPerfilDoAlvoMesmoComDataArray() = runBlocking {
        conta.entrar()
        conta.perfis["principal"] = perfil("principal", "Principal", principal = true)
        conta.perfis["alvo"] = perfil("alvo", "Alvo")
        val transporte = TransporteHttp { r ->
            if (r.url.contains("/accounts/v1/me/multiprofile/alvo") && r.metodo == "PATCH") {
                val alvo = JSONObject(conta.perfis.getValue("alvo").toString()).put("profile_name", "Editado")
                val data = JSONArray().put(conta.perfis.getValue("principal")).put(alvo)
                RespostaHttpCrua(200, JSONObject().put("data", data).toString().toByteArray())
            } else {
                conta.executar(r)
            }
        }

        val salvo = gerenciamento(transporte).editarPerfil("alvo", DadosPerfilEdicao("Editado", null, null))

        assertEquals("alvo", salvo.id)
        assertEquals("Editado", salvo.nome)
    }

    /**
     * (a) O servidor cria e a resposta se perde (504): sem `pendente`, a tentativa seguinte
     * manda outro POST e a conta fica com dois perfis.
     */
    @Test
    fun postQueCriouMasFalhouNaRespostaDuplicaNaTentativaSeguinte() = runBlocking {
        conta.entrar()
        var posts = 0
        val transporte = TransporteHttp { r ->
            if (r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST") {
                posts++
                conta.executar(r)
                if (posts == 1) {
                    RespostaHttpCrua(504, ByteArray(0))
                } else {
                    RespostaHttpCrua(200, conta.perfis.values.last().toString().toByteArray())
                }
            } else {
                conta.executar(r)
            }
        }
        val gerenciamento = gerenciamento(transporte)

        runCatching { gerenciamento.criarPerfil(DadosPerfilEdicao("Novo", null, null)) }
        gerenciamento.criarPerfil(DadosPerfilEdicao("Novo", null, null))

        assertEquals(1, conta.perfis.size)
    }

    /**
     * (a) POST 2xx sem id e a releitura falha: `pendente` não é gravado e a próxima tentativa
     * cria outro perfil.
     */
    @Test
    fun postDoisCemSemIdComReleituraFalhandoDuplica() = runBlocking {
        conta.entrar()
        var gets = 0
        val transporte = TransporteHttp { r ->
            when {
                r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "GET" -> {
                    gets++
                    if (gets == 2) RespostaHttpCrua(500, ByteArray(0)) else conta.executar(r)
                }
                r.url.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST" -> {
                    conta.executar(r)
                    RespostaHttpCrua(200, "{}".toByteArray())
                }
                else -> conta.executar(r)
            }
        }
        val gerenciamento = gerenciamento(transporte)

        runCatching { gerenciamento.criarPerfil(DadosPerfilEdicao("Novo", null, null)) }
        runCatching { gerenciamento.criarPerfil(DadosPerfilEdicao("Novo", null, null)) }

        assertEquals(1, conta.perfis.size)
    }

    private class Memoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    /**
     * (f) Custo de UMA confirmação de selo numa série longa (1100 episódios, 3 dublagens): a lista
     * de temporadas/eps é paginada e cada 50 ids de progresso é um GET. O teto de 50 confirmações
     * por hora conta confirmações, não pedidos.
     */
    @Test
    fun serieLongaDeMilECemEpisodiosComTresDublagensEstouraUmTetoDeTrintaPedidos() = runBlocking {
        val pedidos = mutableListOf<String>()
        val transporte = TransporteHttp { r ->
            val url = r.url
            if (url.contains("/auth/v1/token")) {
                return@TransporteHttp RespostaHttpCrua(
                    200,
                    """{"access_token":"a","refresh_token":"r","expires_in":600,"account_id":"conta-ficticia"}""".toByteArray(),
                )
            }
            pedidos += url
            when {
                url.contains("/watch-history") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"panel":{"id":"ep-1","title":"x","episode_metadata":{"series_id":"SERIE","season_number":1,"episode_number":1,"duration_ms":1440000}},"playhead":10,"fully_watched":false}],"total":1}""".toByteArray(),
                )
                url.contains("/cms/series/") && url.contains("/seasons") -> RespostaHttpCrua(
                    200, """{"data":[{"id":"t1","season_number":1,"number_of_episodes":1100}],"total":1}""".toByteArray(),
                )
                url.contains("/cms/seasons/t1/episodes") -> {
                    val inicio = Regex("start=(\\d+)").find(url)!!.groupValues[1].toInt()
                    val itens = JSONArray()
                    for (n in inicio until minOf(inicio + 100, 1100)) {
                        val versoes = JSONArray()
                        for (d in 1..3) {
                            versoes.put(JSONObject().put("guid", "ep-${n + 1}-dub$d").put("audio_locale", "D$d"))
                        }
                        itens.put(
                            JSONObject().put("id", "ep-${n + 1}").put("episode_number", n + 1)
                                .put("season_number", 1).put("versions", versoes),
                        )
                    }
                    RespostaHttpCrua(
                        200,
                        JSONObject().put("data", itens).put("total", 1100).toString().toByteArray(),
                    )
                }
                url.contains("/playheads?") -> RespostaHttpCrua(200, """{"data":[]}""".toByteArray())
                url.contains("/cms/series/") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"SERIE","title":"Serie","series_metadata":{"is_simulcast":false}}]}""".toByteArray(),
                )
                else -> RespostaHttpCrua(404, ByteArray(0))
            }
        }
        val sessao = SessaoCrunchyroll(
            transporte,
            SessaoSegura(Memoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
            "credencial-ficticia", "aparelho-ficticio", { 1_000_000L }, userAgent = "Teste/1.0",
        )
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
        val repo = RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao,
            relogio = { 1_000_000L }, audioDoApp = { "ja-JP" },
        )
        repo.historico(1)
        pedidos.clear()

        repo.visto("SERIE")

        val progresso = pedidos.count { it.contains("/playheads?") }
        val paginas = pedidos.count { it.contains("/cms/seasons/t1/episodes") }
        assertTrue(
            "pedidos=${pedidos.size} (progresso=$progresso, paginas=$paginas)",
            pedidos.size <= 30,
        )
    }
}
