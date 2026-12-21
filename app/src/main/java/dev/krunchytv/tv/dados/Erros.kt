package dev.krunchytv.tv.dados

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Catálogo de erros mostrado pelo Telas. As mensagens são fixas e não carregam
 * URL, token, id de conta nem qualquer dado pessoal.
 *
 * Prefixos: NET (rede), CR (Crunchyroll), APP (app/dados).
 */
enum class CodigoErro(val id: String, val mensagem: String) {
    SEM_CONEXAO("KTV-NET-01", "Sem conexão com a Crunchyroll. Verifique a internet da TV e tente de novo."),
    TEMPO_ESGOTADO("KTV-NET-02", "A Crunchyroll demorou demais para responder. Tente de novo."),
    FALHA_REDE("KTV-NET-03", "A conexão com a Crunchyroll falhou. Tente de novo."),

    SESSAO("KTV-CR-01", "Sua sessão expirou. Entre de novo."),
    NAO_ENCONTRADO("KTV-CR-02", "Conteúdo não encontrado na Crunchyroll."),
    LIMITE("KTV-CR-03", "Muitos pedidos seguidos. Espere um pouco e tente de novo."),
    LIMITE_TELAS("KTV-CR-08", "Muitas telas assistindo ao mesmo tempo. Feche o vídeo em outro aparelho e tente de novo."),
    SERVIDOR("KTV-CR-04", "A Crunchyroll está com problemas. Tente de novo."),
    RESPOSTA_INVALIDA("KTV-CR-05", "A Crunchyroll respondeu algo inesperado."),
    LOGIN_INVALIDO("KTV-CR-06", "E-mail ou senha incorretos."),
    CLIENTE("KTV-CR-07", "O app não conseguiu abrir o login por código. Tente e-mail e senha."),
    ANILIST_LIMITE("KTV-NET-04", "O AniList pediu para esperar um pouco. Tente de novo daqui a pouco."),
    ANILIST_INDISPONIVEL("KTV-NET-05", "Não deu para falar com o AniList. Verifique a internet e tente de novo."),
    ANILIST_TEMPO("KTV-NET-06", "O AniList demorou demais para responder. Tente de novo."),
    ANILIST_RESPOSTA("KTV-NET-07", "O AniList respondeu algo inesperado."),
    CODIGO_EXPIRADO("KTV-AUTH-002", "O código expirou. Gere um novo."),

    DADOS_LOCAIS("KTV-APP-01", "Os dados do app estão incompletos."),
    CHAVE_INVALIDA("KTV-APP-02", "A chave informada não é válida."),
    ERRO_INTERNO("KTV-APP-03", "Algo deu errado."),
    PERFIL_ATIVO("KTV-APP-04", "Não dá para apagar o perfil em uso. Troque de perfil antes."),
    DISPOSITIVO_ATUAL("KTV-APP-05", "Não dá para desativar o aparelho em uso. Use outro aparelho ou saia dele antes."),
    LIMITE_LISTAS("KTV-APP-07", "Você já tem ${LimitesListas.MAX_LISTAS} listas, o máximo da Crunchyroll. Apague uma para criar outra."),
    LIMITE_SERIES_LISTA("KTV-APP-08", "Esta lista já tem ${LimitesListas.MAX_SERIES_POR_LISTA} séries, o máximo da Crunchyroll. Tire uma para adicionar outra."),
    LIMITE_PERFIS("KTV-APP-09", "Você já atingiu o limite de perfis permitido. Apague um para criar outro."),
    PERFIL_RECUSADO("KTV-CR-09", "A Crunchyroll recusou apagar este perfil. Você pode apagá-lo pelo app da Crunchyroll."),
    PERFIL_TRAVADO("KTV-APP-06", "Versão de testes: só o perfil Teste pode ser editado."),
}

/** Erro HTTP sem corpo nem URL, para não vazar dado da conta em mensagem. */
class ErroHttp(val codigo: Int) : Exception("HTTP $codigo")

/** Erro de dados já classificado. A [causa] fica para diagnóstico local. */
class ErroDados(
    val codigo: CodigoErro,
    causa: Throwable? = null,
    val status: Int? = null,
    /** True quando o status veio da resposta da requisição original, não do refresh do token. */
    val respostaDaRequisicao: Boolean = false,
    /** Segundos informados por Retry-After, quando a resposta HTTP os trouxe. */
    val retryAfterSeg: Long? = null,
) : Exception(codigo.mensagem, causa)

/** runCatching que não engole cancelamento de coroutine. */
inline fun <T> runCatchingSemCancelamento(bloco: () -> T): Result<T> =
    try {
        Result.success(bloco())
    } catch (erro: CancellationException) {
        throw erro
    } catch (erro: Throwable) {
        Result.failure(erro)
    }

/**
 * Aviso curto de falha ao mexer nas listas, com o código KTV. Os limites de listas e de séries
 * por lista dizem o que fazer, em vez do aviso genérico.
 */
fun avisoDeErro(erro: Throwable): String {
    val codigo = if (erro is ErroDados) erro.codigo.id else classificar(erro).id
    if (erro is ErroDados && (erro.codigo == CodigoErro.LIMITE_LISTAS || erro.codigo == CodigoErro.LIMITE_SERIES_LISTA)) {
        return "${erro.codigo.mensagem} ($codigo)"
    }
    return "Não foi possível atualizar a Minha lista ($codigo)"
}

/** Converte exceção de rede, HTTP ou parse no id que o Telas exibe. */
fun classificar(erro: Throwable): CodigoErro = when (erro) {
    is ErroDados -> erro.codigo
    is ErroHttp -> when (erro.codigo) {
        401, 403 -> CodigoErro.SESSAO
        404 -> CodigoErro.NAO_ENCONTRADO
        420 -> CodigoErro.LIMITE_TELAS
        429 -> CodigoErro.LIMITE
        in 500..599 -> CodigoErro.SERVIDOR
        else -> CodigoErro.ERRO_INTERNO
    }
    is TimeoutCancellationException, is SocketTimeoutException -> CodigoErro.TEMPO_ESGOTADO
    is CancellationException -> throw erro
    is UnknownHostException, is ConnectException -> CodigoErro.SEM_CONEXAO
    is IOException -> CodigoErro.FALHA_REDE
    is JSONException -> CodigoErro.RESPOSTA_INVALIDA
    is IllegalArgumentException, is IllegalStateException -> CodigoErro.DADOS_LOCAIS
    else -> CodigoErro.ERRO_INTERNO
}
