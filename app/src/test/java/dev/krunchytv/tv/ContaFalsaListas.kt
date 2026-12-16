package dev.krunchytv.tv

import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.spec.SecretKeySpec

/**
 * Servidor falso da conta (watchlist e Crunchylistas) por cima do transporte HTTP: guarda o estado,
 * responde por rota e deixa os testes injetarem falha, 404 e espera. Nada de rede nem de conta real.
 */
class ContaFalsaListas : TransporteHttp {
    val pedidos = CopyOnWriteArrayList<RequisicaoHttp>()

    /** Séries na watchlist, em ordem. Um POST repetido entra de novo, para o teste enxergar a duplicata. */
    val watchlist = mutableListOf<String>()

    /** Crunchylistas: id da lista para ids das séries (a ordem de inserção vale). */
    val listas = linkedMapOf<String, MutableList<String>>()
    val titulos = mutableMapOf<String, String>()

    /** Tamanho de página quando o pedido não manda `page_size` (a API real pagina por padrão). */
    var paginaPadrao = 20

    /** Devolve o status HTTP a simular para o pedido, ou null para atender normalmente. */
    var falhar: (RequisicaoHttp) -> Int? = { null }

    /** Roda antes de cada resposta; o teste pode suspender aqui para entrelaçar coroutines. */
    var antes: suspend (RequisicaoHttp) -> Unit = { }
    /** Gancho APÓS calcular a resposta: prende a entrega de uma leitura que já viu o estado antigo. */
    var depois: suspend (RequisicaoHttp) -> Unit = {}

    private var proximaLista = 1

    /**
     * Corpo da resposta do POST que cria a lista. O padrão é o formato REAL, visto na TV em 2026-12-16
     * (só nomes e tipos): `data` é um ARRAY de objetos com `list_id`, `title` e `modified_at`.
     */
    var respostaDeCriar: (id: String, titulo: String) -> String = { id, titulo ->
        JSONObject().put(
            "data",
            JSONArray().put(JSONObject().put("list_id", id).put("title", titulo).put("modified_at", "2026-12-16T11:10:31Z")),
        ).toString()
    }
    /** Perfis da conta (multiprofile): id do perfil para o JSON que a API devolveria. */
    val perfis = linkedMapOf<String, JSONObject>()
    private var proximoPerfil = 1

    /** Conta que o token devolve; mude (e entre de novo) para simular outra conta no mesmo aparelho. */
    var contaDoToken = "conta-ficticia"

    var emVoo = 0
        private set
    var maxEmVoo = 0
        private set

    fun contar(metodo: String, trecho: String) = pedidos.count { it.metodo == metodo && it.url.contains(trecho) }

    fun lista(id: String, vararg animes: String) {
        listas[id] = animes.toMutableList()
        titulos.putIfAbsent(id, "Lista $id")
    }

    override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
        pedidos += requisicao
        emVoo++
        maxEmVoo = maxOf(maxEmVoo, emVoo)
        try {
            antes(requisicao)
            yield()
            falhar(requisicao)?.let { return RespostaHttpCrua(it, ByteArray(0)) }
            val resposta = atender(requisicao)
            depois(requisicao) // a resposta já reflete o estado de agora; só a entrega pode ficar presa
            return resposta
        } finally {
            emVoo--
        }
    }

    private fun ok(corpo: String = "{}") = RespostaHttpCrua(200, corpo.toByteArray())

    private fun param(url: String, nome: String): String? =
        url.substringAfter('?', "").split('&').firstOrNull { it.startsWith("$nome=") }
            ?.substringAfter('=')?.let { URLDecoder.decode(it, "UTF-8") }

    /** Data de entrada (`modified_at`) por série; sem entrada, o item vem sem o campo, como a API pode devolver. */
    val datas = mutableMapOf<String, String>()

    private fun painel(id: String) =
        JSONObject().put("id", "e-$id").put("panel", JSONObject().put("id", id).put("type", "series").put("title", "Anime $id"))
            .also { item -> datas[id]?.let { item.put("modified_at", it) } }

    private fun pagina(ids: List<String>, url: String): RespostaHttpCrua {
        val tamanho = param(url, "page_size")?.toInt() ?: paginaPadrao
        val numero = param(url, "page")?.toInt() ?: 1
        val fatia = ids.drop((numero - 1) * tamanho).take(tamanho)
        val data = JSONArray().also { a -> fatia.forEach { a.put(painel(it)) } }
        return ok(JSONObject().put("data", data).put("total", ids.size).toString())
    }

    private fun atender(r: RequisicaoHttp): RespostaHttpCrua {
        val caminho = r.url.substringAfter("crunchyroll.com").substringBefore('?')
        return when {
            caminho.contains("/auth/v1/token") ->
                ok("""{"access_token":"acesso","refresh_token":"refresh","expires_in":600,"account_id":"$contaDoToken"}""")
            caminho.contains("/discover/conta-ficticia/watchlist") && r.metodo == "GET" -> {
                val inicio = param(r.url, "start")?.toInt() ?: 0
                val tamanho = param(r.url, "n")?.toInt() ?: paginaPadrao
                val data = JSONArray().also { a -> watchlist.drop(inicio).take(tamanho).forEach { a.put(painel(it)) } }
                ok(JSONObject().put("data", data).put("total", watchlist.size).toString())
            }
            caminho.endsWith("/content/v2/conta-ficticia/watchlist") && r.metodo == "POST" -> {
                watchlist += JSONObject(String(r.corpo!!)).getString("content_id")
                ok()
            }
            caminho.contains("/conta-ficticia/watchlist/") && r.metodo == "DELETE" -> {
                val id = caminho.substringAfterLast('/')
                if (watchlist.remove(id)) ok() else RespostaHttpCrua(404, ByteArray(0))
            }
            caminho.endsWith("/conta-ficticia/custom-lists") && r.metodo == "GET" -> {
                val data = JSONArray().also { a ->
                    listas.keys.forEach { a.put(JSONObject().put("list_id", it).put("title", titulos[it] ?: it)) }
                }
                ok(JSONObject().put("data", data).toString())
            }
            caminho.endsWith("/conta-ficticia/custom-lists") && r.metodo == "POST" -> {
                val id = "nova-${proximaLista++}"
                listas[id] = mutableListOf()
                titulos[id] = JSONObject(String(r.corpo!!)).getString("title")
                ok(respostaDeCriar(id, titulos.getValue(id)))
            }
            caminho.contains("/cms/episodes/") && r.metodo == "GET" ->
                ok("""{"data":[{"id":"ep-1","duration_ms":1440000}]}""")
            caminho.endsWith("/conta-ficticia/playheads") && r.metodo == "GET" -> ok("""{"data":[]}""")
            caminho.endsWith("/conta-ficticia/playheads") && r.metodo == "POST" -> ok()
            caminho.endsWith("/conta-ficticia/watch-history") && r.metodo == "DELETE" -> ok()
            caminho.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "GET" ->
                ok(JSONObject().put("max_profiles", 5).put("profiles", JSONArray(perfis.values.toList())).toString())
            caminho.endsWith("/accounts/v1/me/multiprofile") && r.metodo == "POST" -> {
                val id = "perfil-${proximoPerfil++}"
                val corpo = JSONObject(String(r.corpo!!))
                val perfil = JSONObject().put("profile_id", id).put("profile_name", corpo.getString("profile_name")).put("is_primary", false)
                perfis[id] = perfil
                ok(perfil.toString())
            }
            caminho.contains("/accounts/v1/me/multiprofile/") && r.metodo == "PATCH" -> {
                val perfil = perfis[caminho.substringAfterLast('/')]
                if (perfil == null) RespostaHttpCrua(404, ByteArray(0)) else {
                    val corpo = JSONObject(String(r.corpo!!))
                    corpo.keys().forEach { perfil.put(it, corpo.get(it)) }
                    ok(perfil.toString())
                }
            }
            caminho.contains("/conta-ficticia/custom-lists/") -> listaPorId(r, caminho.substringAfter("/custom-lists/"))
            else -> RespostaHttpCrua(404, ByteArray(0))
        }
    }

    private fun listaPorId(r: RequisicaoHttp, resto: String): RespostaHttpCrua {
        val partes = resto.split('/')
        val id = partes[0]
        val itens = listas[id] ?: return RespostaHttpCrua(404, ByteArray(0))
        return when {
            partes.size == 2 && r.metodo == "DELETE" -> {
                if (itens.remove(partes[1].removePrefix("e-"))) ok() else RespostaHttpCrua(404, ByteArray(0))
            }
            r.metodo == "GET" -> pagina(itens, r.url)
            r.metodo == "POST" -> {
                itens += JSONObject(String(r.corpo!!)).getString("content_id")
                ok()
            }
            r.metodo == "DELETE" -> { listas.remove(id); ok() }
            r.metodo == "PATCH" -> { titulos[id] = JSONObject(String(r.corpo!!)).getString("title"); ok() }
            else -> RespostaHttpCrua(404, ByteArray(0))
        }
    }

    // ---------------------------------------------------------------- montagem do repositório real

    private class Memoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    var agora = 1_000_000L

    val sessao = SessaoCrunchyroll(
        this,
        SessaoSegura(Memoria(), AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES"))),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    suspend fun entrar() = sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")

    fun cliente() = ClienteCrunchyroll(this, sessao)

    fun repositorio(tamanhoPagina: Int = 100) =
        RepositorioCrunchyroll(cliente(), sessao, tamanhoPagina = tamanhoPagina, relogio = { agora })
}
