package dev.krunchytv.tv.dados

import android.util.Log
import dev.krunchytv.tv.BuildConfig

/**
 * Diagnóstico seguro para a TV.
 *
 * Registra só a classe da exceção, o código KTV-* e o status HTTP.
 * Nunca URL, cabeçalho, corpo, token, senha, e-mail nem mensagem crua da exceção.
 */
object Diagnostico {
    const val TAG = "KrunchyTV"

    /** Ex.: "ErroDados · KTV-CR-05 · HTTP 403". */
    fun detalheSeguro(erro: Throwable?, status: Int? = null): String {
        val classe = erro?.javaClass?.simpleName ?: "Desconhecida"
        val codigo = when (erro) {
            is ErroDados -> erro.codigo.id
            is ErroHttp -> when (erro.codigo) {
                401, 403 -> "KTV-CR-01"
                404 -> "KTV-CR-02"
                429 -> "KTV-CR-03"
                in 500..599 -> "KTV-CR-04"
                else -> "KTV-APP-03"
            }
            else -> null
        }
        return buildList {
            add(classe)
            if (codigo != null) add(codigo)
            if (status != null && status > 0) add("HTTP $status")
        }.joinToString(" · ")
    }

    /** Em release (a TV) grava o detalhe; em debug, não polui o log. */
    fun registrar(erro: Throwable?, status: Int? = null) {
        if (!BuildConfig.DEBUG) {
            Log.w(TAG, detalheSeguro(erro, status))
        }
    }
}
