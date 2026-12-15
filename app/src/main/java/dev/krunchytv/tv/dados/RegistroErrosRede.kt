package dev.krunchytv.tv.dados

import android.util.Log
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Últimos erros de rede do app, num arquivo do cacheDir.
 *
 * Cada linha tem hora, método, rota sem ids (a query inteira é descartada),
 * código HTTP ou classe da exceção e o número de tentativas. Nunca entram
 * token, id de conta/conteúdo, cabeçalho, corpo ou mensagem crua da exceção.
 */
class RegistroErrosRede(
    private val arquivo: File,
    private val maximo: Int = 50,
    private val agora: () -> Long = System::currentTimeMillis,
    private val logar: (String) -> Unit = { Log.w(Diagnostico.TAG, it) },
) {
    private val trava = Any()

    fun registrar(
        metodo: String,
        url: String,
        status: Int? = null,
        erro: Throwable? = null,
        tentativas: Int = 1,
    ) {
        val linha = linha(metodo, url, status, erro, tentativas, agora())
        logar(linha)
        synchronized(trava) {
            val antigas = runCatching { arquivo.readLines() }.getOrDefault(emptyList())
                .filter { it.isNotBlank() }
            runCatching {
                arquivo.parentFile?.mkdirs()
                arquivo.writeText((antigas + linha).takeLast(maximo).joinToString("\n") + "\n")
            }
        }
    }

    fun ultimos(): List<String> = synchronized(trava) {
        runCatching { arquivo.readLines() }.getOrDefault(emptyList()).filter { it.isNotBlank() }
    }

    companion object {
        private val FORMATO = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        /** Uma linha segura: hora, método, rota mascarada, resultado e tentativas. */
        fun linha(
            metodo: String,
            url: String,
            status: Int?,
            erro: Throwable?,
            tentativas: Int,
            agoraMs: Long,
        ): String {
            val resultado = status?.let { "HTTP $it" } ?: erro?.javaClass?.simpleName ?: "erro"
            val hora = synchronized(FORMATO) { FORMATO.format(Date(agoraMs)) }
            return "$hora ${metodo.uppercase()} ${rotaSegura(url)} $resultado tentativas=$tentativas"
        }

        /** Caminho sem query, trocando por `{id}` o que parece id. */
        fun rotaSegura(url: String): String {
            val caminho = runCatching { URI(url).path }.getOrNull() ?: return "/{rota}"
            val segmentos = caminho.split('/').filter { it.isNotBlank() }
            if (segmentos.isEmpty()) return "/"
            return "/" + segmentos.joinToString("/") { if (pareceId(it)) "{id}" else it }
        }

        private fun pareceId(segmento: String): Boolean =
            segmento.length >= 16 ||
                segmento.all { it.isDigit() } ||
                (segmento.length >= 4 && segmento.any { it.isDigit() })
    }
}

/**
 * Registro do processo: instalado quando o app cria o armazenamento (cacheDir)
 * e chamado pelo transporte HTTP. Sem instalação, só loga a linha segura.
 */
object DiagnosticoRede {
    @Volatile
    private var registro: RegistroErrosRede? = null

    fun instalar(arquivo: File) {
        if (registro == null) registro = RegistroErrosRede(arquivo)
    }

    fun registrar(
        metodo: String,
        url: String,
        status: Int? = null,
        erro: Throwable? = null,
        tentativas: Int = 1,
    ) {
        val atual = registro
        if (atual != null) {
            atual.registrar(metodo, url, status, erro, tentativas)
        } else {
            Log.w(
                Diagnostico.TAG,
                RegistroErrosRede.linha(metodo, url, status, erro, tentativas, System.currentTimeMillis()),
            )
        }
    }
}
