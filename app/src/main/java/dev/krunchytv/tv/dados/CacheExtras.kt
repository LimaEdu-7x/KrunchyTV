package dev.krunchytv.tv.dados

import java.util.concurrent.ConcurrentHashMap

/**
 * Cache em memória com validade para [ExtrasReproducao].
 *
 * Guarda cada resposta por [validadeMs] (padrão 5 min). Serve para o player pedir
 * "próximo episódio" e "trechos" várias vezes sem repetir chamada de rede.
 * O relógio é injetável para teste.
 */
class ExtrasComCache(
    private val origem: ExtrasReproducao,
    private val validadeMs: Long = 5 * 60_000,
    private val relogio: () -> Long = System::currentTimeMillis,
) : ExtrasReproducao {

    private data class Entrada(val valor: Any?, val expiraEm: Long)

    private val entradas = ConcurrentHashMap<String, Entrada>()

    override var fontePadrao: String
        get() = origem.fontePadrao
        set(valor) {
            origem.fontePadrao = valor
        }

    override suspend fun proximoEpisodio(idEp: String): Episodio? =
        lembrar("proximo:$idEp") { origem.proximoEpisodio(idEp) }

    override suspend fun autoplayAtivo(): Boolean =
        lembrar("autoplay") { origem.autoplayAtivo() }

    override suspend fun trechosParaPular(idEp: String): List<Trecho> =
        lembrar("trechos:$idEp") { origem.trechosParaPular(idEp) }

    override suspend fun avaliacoes(idAnime: String, idEp: String): List<NotaFonte> =
        lembrar("avaliacoes:$idAnime:$idEp") { origem.avaliacoes(idAnime, idEp) }

    /** Esvazia o cache (troca de perfil, por exemplo). */
    fun limpar() {
        entradas.clear()
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> lembrar(chave: String, acao: suspend () -> T): T {
        val agora = relogio()
        entradas[chave]?.let { entrada ->
            if (entrada.expiraEm > agora) return entrada.valor as T
            entradas.remove(chave)
        }
        val valor = acao()
        entradas[chave] = Entrada(valor, relogio() + validadeMs)
        return valor
    }
}
