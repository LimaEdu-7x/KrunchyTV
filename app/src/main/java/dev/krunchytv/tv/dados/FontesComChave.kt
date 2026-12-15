package dev.krunchytv.tv.dados

import kotlinx.coroutines.CancellationException

/** Fontes extras que só ficam ativas quando o usuário informa uma chave. */
enum class FonteComChave(val id: String, val nome: String) {
    ANIDB("anidb", "AniDB"),
    TRAKT("trakt", "Trakt"),
}

/** Resposta mínima de HTTP; sem cabeçalhos para não guardar nada sensível. */
data class RespostaHttp(val codigo: Int, val corpo: String = "")

/** GET simples. O app liga ao cliente HTTP da etapa 5. */
fun interface HttpSimples {
    suspend fun get(url: String, cabecalhos: Map<String, String>): RespostaHttp
}

/** Resultado da validação; de propósito não carrega a chave usada. */
data class ValidacaoChave(val valida: Boolean, val erro: CodigoErro? = null)

/**
 * Ativa, desativa e confere as chaves opcionais.
 *
 * A chave só é guardada depois de uma chamada de validação bem-sucedida, e vai
 * cifrada para o [CofreDeChaves]. A chave nunca aparece em mensagem, retorno ou log.
 *
 * Chamadas de validação (2026-12-09):
 * - Trakt: GET `https://api.trakt.tv/shows/trending?limit=1` com `trakt-api-key` e
 *   `trakt-api-version: 2`.
 * - AniDB: GET `https://api.anidb.net:9001/httpapi` com `client`, `clientver=1`,
 *   `protover=1` e `aid=1` (a própria API recebe o nome do cliente na URL).
 *   Como a chave do AniDB vai na query, o cliente HTTP da etapa 5 nunca deve logar a URL.
 */
class GerenciadorDeChaves(
    private val cofre: CofreDeChaves,
    private val http: HttpSimples,
) {
    suspend fun ativar(fonte: FonteComChave, chave: String): ValidacaoChave {
        if (chave.isBlank()) return ValidacaoChave(false, CodigoErro.CHAVE_INVALIDA)
        val validacao = validar(fonte, chave)
        if (validacao.valida) cofre.guardar(fonte, chave)
        return validacao
    }

    fun desativar(fonte: FonteComChave) = cofre.remover(fonte)

    fun ativa(fonte: FonteComChave): Boolean = cofre.ler(fonte) != null

    fun fontesAtivas(): Set<FonteComChave> = cofre.fontesComChave()

    private suspend fun validar(fonte: FonteComChave, chave: String): ValidacaoChave = try {
        val resposta = when (fonte) {
            FonteComChave.TRAKT -> http.get(
                "https://api.trakt.tv/shows/trending?limit=1",
                mapOf("trakt-api-key" to chave, "trakt-api-version" to "2"),
            )
            FonteComChave.ANIDB -> http.get(
                "https://api.anidb.net:9001/httpapi?request=anime&client=$chave" +
                    "&clientver=1&protover=1&aid=1",
                emptyMap(),
            )
        }
        when {
            resposta.codigo == 401 || resposta.codigo == 403 ->
                ValidacaoChave(false, CodigoErro.CHAVE_INVALIDA)
            resposta.codigo == 429 -> ValidacaoChave(false, CodigoErro.LIMITE)
            resposta.codigo in 500..599 -> ValidacaoChave(false, CodigoErro.SERVIDOR)
            resposta.codigo != 200 -> ValidacaoChave(false, CodigoErro.ERRO_INTERNO)
            // O AniDB responde 200 com XML de erro quando o cliente não existe.
            fonte == FonteComChave.ANIDB && resposta.corpo.contains("<error") ->
                ValidacaoChave(false, CodigoErro.CHAVE_INVALIDA)
            else -> ValidacaoChave(true)
        }
    } catch (erro: CancellationException) {
        throw erro
    } catch (erro: Exception) {
        ValidacaoChave(false, classificar(erro))
    }
}
