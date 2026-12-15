package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder

/**
 * Perfil da conta Crunchyroll.
 *
 * @param avatar endereço do avatar escolhido no perfil.
 * @param fundo endereço do plano de fundo escolhido pela pessoa. A página de ajuda
 *   oficial da Crunchyroll ("Creating multiple profiles", lida em 2026-12-09) lista
 *   "Choose or change your background" entre as opções do perfil. O nome exato do
 *   campo na resposta da API não é público; [PerfisCrunchyroll] procura as chaves
 *   conhecidas (background, background_image, cover, cover_image, banner, wallpaper)
 *   e devolve null quando a API não traz nenhuma.
 */
/** Valor de `wallpaper` de um perfil sem fundo escolhido; para o app é "Padrão" (null). */
internal const val FUNDO_PADRAO = "default.png"

/** Compara só o nome do arquivo: sem caminho, query nem caixa. */
internal fun ehFundoPadrao(valor: String?): Boolean =
    valor?.substringBefore('?')?.substringAfterLast('/').equals(FUNDO_PADRAO, ignoreCase = true)

data class Perfil(
    val id: String,
    val nome: String,
    val avatar: String? = null,
    val fundo: String? = null,
    val principal: Boolean = false,
    val selecionado: Boolean = false,
)

/** Perfis da conta: listar, escolher (troca o token do perfil) e o atual. */
interface PerfisConta {
    /** Quantos perfis a conta pode ter (max_profiles da API); 5 até a primeira listagem. */
    val limitePerfis: Int get() = 5

    suspend fun listar(): List<Perfil>
    suspend fun escolher(id: String): Perfil
    suspend fun atual(): Perfil?

    /**
     * F5: restrição de conteúdo do perfil. A senha da conta só atravessa a chamada:
     * é zerada no fim e nunca vai para log, estado ou arquivo.
     */
    suspend fun definirClassificacao(perfilId: String, nivel: Classificacao, senha: CharArray) = Unit

    /** F5: aparelhos com sessão ativa na conta. */
    suspend fun dispositivos(): List<Dispositivo> = emptyList()

    /** F5: desativa um aparelho; recusa o aparelho em uso. */
    suspend fun desativarDispositivo(dispositivoId: String) = Unit
}

/**
 * Perfis reais da conta Crunchyroll (máximo de 5).
 *
 * Lista em GET /accounts/v1/me/multiprofile. Escolher chama o passtoken do perfil
 * (POST /auth/v1/{profile_id}/passtoken), que devolve um token novo daquele perfil;
 * a sessão cifrada é atualizada. Nenhum token é devolvido por [listar].
 */
class PerfisCrunchyroll(
    private val cliente: ClienteCrunchyroll,
    private val sessao: SessaoCrunchyroll,
) : PerfisConta {

    private var atualId: String? = null

    override suspend fun listar(): List<Perfil> {
        val corpo = cliente.getPrincipal("/accounts/v1/me/multiprofile")
        val json = try {
            JSONObject(corpo)
        } catch (erro: Exception) {
            throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
        }
        // A API devolve {"profiles": [...]}; algumas respostas usam "data".
        val lista = json.optJSONArray("profiles") ?: json.optJSONArray("data")
            ?: throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        if (lista.length() == 0) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        val maximo = json.optInt("max_profiles", json.optInt("tier_max_profiles", limitePerfis))
        if (maximo > 0) limitePerfis = maximo
        return (0 until lista.length()).mapNotNull { indice ->
            lista.optJSONObject(indice)?.let(::perfilDe)?.takeIf { it.id.isNotBlank() }
        }
    }

    override suspend fun escolher(id: String): Perfil {
        sessao.trocarPerfil(id)
        atualId = id
        return listar().firstOrNull { it.id == id } ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
    }

    override suspend fun atual(): Perfil? =
        atualId?.let { id -> listar().firstOrNull { it.id == id } }

    override suspend fun definirClassificacao(perfilId: String, nivel: Classificacao, senha: CharArray) {
        try {
            val corpo = JSONObject()
                .put("maturity_rating", nivel.paraApi())
                .put("password", String(senha))
                .toString()
            cliente.patchPrincipalSemRenovar("/accounts/v1/me/multiprofile/${perfilId.codificar()}", corpo)
        } finally {
            senha.fill('\u0000')
        }
    }

    override suspend fun dispositivos(): List<Dispositivo> {
        sessao.accessToken()
        val conta = sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
        val json = try {
            JSONObject(cliente.getPrincipal("/accounts/v1/$conta/devices/active"))
        } catch (erro: ErroDados) {
            throw erro
        } catch (erro: Exception) {
            throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
        }
        val itens = json.optJSONArray("items") ?: json.optJSONArray("data") ?: JSONArray()
        return (0 until itens.length()).mapNotNull { indice ->
            val item = itens.optJSONObject(indice) ?: return@mapNotNull null
            val id = item.optString("id").ifBlank { item.optString("device_id") }
            if (id.isBlank()) return@mapNotNull null
            Dispositivo(
                id = id,
                nome = item.optString("device_name").ifBlank { item.optString("name") }
                    .ifBlank { item.optString("device_type") },
                tipo = item.optString("device_type").ifBlank { item.optString("platform_type") },
                ultimoUsoMs = dataParaMs(item.opt("last_used")),
                atual = item.optBoolean("is_current"),
            )
        }
    }

    override suspend fun desativarDispositivo(dispositivoId: String) {
        // O próprio aparelho desta sessão nunca sai, nem sem consultar a API.
        if (dispositivoId == sessao.deviceId) throw ErroDados(CodigoErro.DISPOSITIVO_ATUAL)
        // Confere na fonte: nunca desativa o aparelho em uso, mesmo com a tela desatualizada.
        if (dispositivos().firstOrNull { it.id == dispositivoId }?.atual == true) {
            throw ErroDados(CodigoErro.DISPOSITIVO_ATUAL)
        }
        val conta = sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
        cliente.postPrincipal("/accounts/v1/$conta/devices/${dispositivoId.codificar()}/deactivate")
    }

    private fun Classificacao.paraApi(): String = when (this) {
        Classificacao.TODAS -> "M1" // nível base (todas as idades); M2/M3 são os confirmados
        Classificacao.M2 -> "M2"
        Classificacao.M3 -> "M3"
    }

    private fun String.codificar(): String = URLEncoder.encode(this, "UTF-8")

    @Volatile
    override var limitePerfis: Int = 5 // a API manda max_profiles; 5 é o padrão da conta
        private set

    private fun perfilDe(objeto: JSONObject): Perfil = Perfil(
        id = objeto.optString("profile_id").ifBlank { objeto.optString("id") },
        nome = objeto.optString("profile_name").ifBlank { objeto.optString("username") },
        avatar = candidatos(objeto, "avatar", "avatar_image", "image")
            .firstNotNullOfOrNull { enderecoDeAsset(it, "assets/avatar/170x170") },
        // Padrão do wallpaper (crunchyroll-rs src/profile.rs:256-277, Apache-2.0):
        // https://static.crunchyroll.com/assets/wallpaper/<tamanho>/<id>, com 360x115,
        // 720x180 e 1920x400. A tela de perfis usa 1920x400.
        // O wallpaper vem primeiro: um "background" que não é URL não pode escondê-lo.
        // Wallpaper padrão encerra a busca: não cai em background/cover/banner.
        fundo = if (ehFundoPadrao(candidatos(objeto, "wallpaper").firstOrNull())) {
            null
        } else {
            candidatos(objeto, "wallpaper", "background", "background_image", "cover", "cover_image", "banner")
                .firstNotNullOfOrNull { enderecoDeAsset(it, "assets/wallpaper/1920x400") }
        },
        principal = objeto.optBoolean("is_primary"),
        selecionado = objeto.optBoolean("is_selected"),
    )

    /** Todos os valores textuais conhecidos de uma chave (string ou objeto com url/source/src/id). */
    private fun candidatos(objeto: JSONObject, vararg chaves: String): List<String> {
        val saida = mutableListOf<String>()
        for (chave in chaves) {
            if (!objeto.has(chave) || objeto.isNull(chave)) continue
            when (val valor = objeto.opt(chave)) {
                is String -> if (valor.isNotBlank()) saida += valor
                is JSONObject -> for (campo in listOf("url", "source", "src", "id")) {
                    val texto = valor.optString(campo)
                    if (texto.isNotBlank()) saida += texto
                }
            }
        }
        return saida
    }
}

/**
 * Resolve uma referência de asset do perfil:
 * - URL absoluta só `https://`, com host da Crunchyroll; senão null;
 * - nome de arquivo simples (sem `..`, `/`, `\`, `?`, `#`) no CDN estático, com o
 *   segmento codificado; sem [pasta] o nome solto vira null;
 * - vazio ou caminho suspeito vira null.
 *
 * O fundo usa `assets/wallpaper/1920x400` (crunchyroll-rs src/profile.rs:256-277, Apache-2.0).
 */
internal fun enderecoDeAsset(valorBruto: String, pasta: String?): String? {
    val valor = valorBruto.trim()
    if (valor.isEmpty()) return null
    if (valor.startsWith("https://", ignoreCase = true)) {
        val host = runCatching { URI(valor).host }.getOrNull() ?: return null
        return valor.takeIf { TransporteHttpUrlConnection.hostPermitido(host) }
    }
    if (pasta == null) return null
    if (".." in valor || valor.any { it in "/\\?#" }) return null
    val segmento = URLEncoder.encode(valor, "UTF-8").replace("+", "%20")
    return "https://static.crunchyroll.com/$pasta/$segmento"
}
