package dev.krunchytv.tv.dados

import dev.krunchytv.tv.ui.AvatarDisponivel
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import dev.krunchytv.tv.ui.FundoDisponivel
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorio
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private const val VALIDADE_CATALOGO_MS = 60 * 60_000L

/**
 * Implementação real de [PerfisGerenciamento] sobre a API da Crunchyroll.
 *
 * Endpoints (crunchyroll-rs src/profile.rs, Apache-2.0, e pesquisa do projeto):
 * - GET/POST `/accounts/v1/me/multiprofile` (lista com `max_profiles`/`tier_max_profiles`, cria)
 * - PATCH/DELETE `/accounts/v1/me/multiprofile/{id}` (nome, avatar, wallpaper, maturity)
 * - GET `/assets/v2/{locale}/avatar` e `/assets/v2/{locale}/wallpaper` (catálogo)
 *
 * Nunca gravar em `/accounts/v1/me/profile`: ela altera o perfil principal da conta,
 * qualquer que seja o perfil do token.
 *
 * Apagar o perfil ativo é bloqueado ([CodigoErro.PERFIL_ATIVO]): trocar de perfil antes
 * de apagar evita perder a seleção e o token em uso. [podeApagar] já esconde o botão.
 *
 * Perfil infantil/maturity exige a senha da conta, e a interface [DadosPerfilEdicao] não
 * tem campo de senha: por isso [suportaPerfilInfantil] é false e o maturity não muda.
 */
class PerfisGerenciamentoCrunchyroll(
    private val cliente: ClienteCrunchyroll,
    private val base: String = "https://www.crunchyroll.com",
    private val locale: String = "pt-BR",
    private val limiteDaConta: () -> Int = { 0 },
    private val perfilAtivo: () -> String? = { null },
    private val relogio: () -> Long = System::currentTimeMillis,
) : PerfisGerenciamento {

    @Volatile
    private var limite = PerfisRepositorio.MAX_PERFIS

    private val catalogos = ConcurrentHashMap<String, Pair<Long, List<Pair<String, List<Pair<String, String>>>>>>()

    override val limitePerfis: Int get() = limiteDaConta().takeIf { it > 0 } ?: limite

    override val suportaPerfilInfantil: Boolean get() = false

    override fun podeApagar(perfil: PerfilUsuario): Boolean =
        !perfil.principal && perfil.id.isNotBlank() && perfil.id != perfilAtivo()

    /** Esquece limite e estado da conta anterior ao sair da conta. */
    fun limpar() {
        limite = PerfisRepositorio.MAX_PERFIS
        catalogos.clear()
    }

    /** Lê o limite da conta (max_profiles) sem esperar uma edição. */
    suspend fun carregarLimite(): Int {
        multiprofile()
        return limite
    }

    override suspend fun avataresPorCategoria(): List<CategoriaAvatares> =
        catalogo("avatar").map { (categoria, itens) ->
            CategoriaAvatares(categoria, itens.mapNotNull { (id, nome) ->
                enderecoDeAsset(id, "assets/avatar/170x170")?.let { AvatarDisponivel(id, nome, it) }
            })
        }.filter { it.avatares.isNotEmpty() }

    override suspend fun fundosPorCategoria(): List<CategoriaFundos> =
        catalogo("wallpaper").map { (categoria, itens) ->
            CategoriaFundos(categoria, itens.mapNotNull { (id, nome) ->
                val url = enderecoDeAsset(id, "assets/wallpaper/1920x400") ?: return@mapNotNull null
                FundoDisponivel(id, nome, url, enderecoDeAsset(id, "assets/wallpaper/360x115") ?: url)
            })
        }.filter { it.fundos.isNotEmpty() }

    override suspend fun listarAvataresDisponiveis(): List<AvatarDisponivel> =
        avataresPorCategoria().flatMap { it.avatares }.distinctBy { it.id }

    override suspend fun listarFundosDisponiveis(): List<FundoDisponivel> =
        fundosPorCategoria().flatMap { it.fundos }.distinctBy { it.id }

    override suspend fun criarPerfil(dados: DadosPerfilEdicao): PerfilUsuario {
        val nome = dados.nome.trim()
        if (nome.isBlank()) throw ErroDados(CodigoErro.DADOS_LOCAIS)
        val corpo = JSONObject()
            .put("profile_name", nome)
            .put("username", nome.lowercase().replace(Regex("[^a-z0-9]+"), "").ifBlank { "perfil" })
        val json = jsonSeguro(cliente.post("$base/accounts/v1/me/multiprofile", corpo.toString()))
        val perfil = paraUsuario(perfilDe(json.optJSONObject("data") ?: json))
        return if (dados.avatarUrl != null || dados.fundoUrl != null) {
            editarPerfil(perfil.id, dados)
        } else {
            perfil
        }
    }

    override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao): PerfilUsuario {
        if (perfilId.isBlank()) throw ErroDados(CodigoErro.DADOS_LOCAIS)
        val nome = dados.nome.trim()
        if (nome.isBlank()) throw ErroDados(CodigoErro.DADOS_LOCAIS)
        val corpo = JSONObject().put("profile_name", nome)
        dados.avatarUrl?.let { corpo.put("avatar", idDoAsset(it)) }
        // Fundo vai no perfil alvo: /me/profile grava sempre no perfil principal da conta.
        val fundoUrl = dados.fundoUrl?.takeIf { it.isNotBlank() }
        val wallpaper = fundoUrl?.let(::idDoAsset)
            // Sem fundo na tela é "Padrão": só grava se o perfil tinha outro.
            ?: FUNDO_PADRAO.takeIf { temFundoEscolhido(perfilId) }
        wallpaper?.let { corpo.put("wallpaper", it) }
        val json = jsonSeguro(
            cliente.patch(
                "$base/accounts/v1/me/multiprofile/${perfilId.codificar()}", corpo.toString(),
            ),
        )
        val perfil = paraUsuario(perfilDe(json.optJSONObject("data") ?: json))
        return when {
            wallpaper == null -> perfil
            wallpaper == FUNDO_PADRAO -> perfil.copy(fundo = null)
            else -> perfil.copy(
                fundo = enderecoDeAsset(wallpaper, "assets/wallpaper/1920x400") ?: fundoUrl,
            )
        }
    }

    override suspend fun apagarPerfil(perfilId: String) {
        if (perfilId.isBlank()) throw ErroDados(CodigoErro.DADOS_LOCAIS)
        if (perfilId == perfilAtivoId()) throw ErroDados(CodigoErro.PERFIL_ATIVO)
        cliente.delete("$base/accounts/v1/me/multiprofile/${perfilId.codificar()}")
    }

    private suspend fun temFundoEscolhido(perfilId: String): Boolean =
        perfisDe(multiprofile()).firstOrNull { it.id == perfilId }?.fundo != null

    private suspend fun perfilAtivoId(): String? {
        // Fonte viva primeiro; sem cache, para não ficar preso ao perfil antigo.
        perfilAtivo()?.takeIf { it.isNotBlank() }?.let { return it }
        val json = multiprofile()
        return perfisDe(json).firstOrNull { it.selecionado }?.id?.takeIf { it.isNotBlank() }
    }

    private suspend fun multiprofile(): JSONObject {
        val json = jsonSeguro(cliente.getPrincipal("/accounts/v1/me/multiprofile"))
        val maximo = json.optInt("max_profiles", json.optInt("tier_max_profiles", limite))
        if (maximo > 0) limite = maximo
        return json
    }

    private fun jsonSeguro(texto: String): JSONObject = try {
        JSONObject(texto)
    } catch (erro: Exception) {
        throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
    }

    private fun perfisDe(json: JSONObject): List<Perfil> {
        val lista = json.optJSONArray("profiles") ?: json.optJSONArray("data") ?: JSONArray()
        return (0 until lista.length()).mapNotNull { indice ->
            lista.optJSONObject(indice)?.let(::perfilDe)
        }
    }

    private fun perfilDe(objeto: JSONObject): Perfil? {
        val id = objeto.optString("profile_id").ifBlank { objeto.optString("id") }
        if (id.isBlank()) return null
        return Perfil(
            id = id,
            nome = objeto.optString("profile_name").ifBlank { objeto.optString("username") },
            avatar = objeto.optString("avatar").takeIf { it.isNotBlank() }
                ?.let { enderecoDeAsset(it, "assets/avatar/170x170") },
            fundo = objeto.optString("wallpaper").takeIf { it.isNotBlank() && !ehFundoPadrao(it) }
                ?.let { enderecoDeAsset(it, "assets/wallpaper/1920x400") },
            principal = objeto.optBoolean("is_primary"),
            selecionado = objeto.optBoolean("is_selected"),
        )
    }

    /**
     * Catálogo público de assets: `{items:[{title, assets:[{id, title}]}]}`, com o nome do
     * arquivo como id. Devolve (categoria, [(id, nome)]). Resposta vazia não vai ao cache.
     */
    private suspend fun catalogo(tipo: String): List<Pair<String, List<Pair<String, String>>>> {
        catalogos[tipo]?.let { (quando, valor) -> if (relogio() - quando < VALIDADE_CATALOGO_MS) return valor }
        val json = jsonSeguro(cliente.getPrincipal("/assets/v2/${locale.codificar()}/$tipo"))
        val grupos = json.optJSONArray("items") ?: JSONArray()
        val saida = (0 until grupos.length()).mapNotNull { grupos.optJSONObject(it) }.mapNotNull { grupo ->
            val lista = grupo.optJSONArray("assets") ?: return@mapNotNull null
            val itens = (0 until lista.length()).mapNotNull { lista.optJSONObject(it) }.mapNotNull { item ->
                val id = item.optString("id")
                if (id.isBlank()) null else id to item.optString("title").ifBlank { id }
            }.distinctBy { it.first }
            if (itens.isEmpty()) null else grupo.optString("title").ifBlank { "Outros" } to itens
        }
        if (saida.isNotEmpty()) catalogos[tipo] = relogio() to saida
        return saida
    }

    private fun paraUsuario(perfil: Perfil?): PerfilUsuario {
        if (perfil == null) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        return PerfilUsuario(
            id = perfil.id,
            nome = perfil.nome,
            avatarUrl = perfil.avatar,
            fundo = perfil.fundo,
            principal = perfil.principal,
        )
    }

    private fun idDoAsset(url: String): String =
        URLDecoder.decode(url.substringBefore('?').trimEnd('/').substringAfterLast('/'), "UTF-8")

    private fun String.codificar(): String = URLEncoder.encode(this, "UTF-8")
}
