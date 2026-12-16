package dev.krunchytv.tv.ui

import android.util.Log
import dev.krunchytv.tv.dados.NotaSerie
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio

/**
 * Tempo até o primeiro conteúdo útil da tela. Tag KrunchyTV, sem ids.
 * O número sai em ms desde que a tela entrou na composição.
 */
internal fun registrarPrimeiroConteudo(tela: String, inicioNs: Long) {
    val ms = (System.nanoTime() - inicioNs) / 1_000_000L
    Log.i("KrunchyTV", "$tela: primeiro conteúdo em $ms ms")
}

/**
 * Último conteúdo carregado por tela, para reexibir na hora ao voltar (a atualização
 * roda por cima). Só vale para o mesmo repositório: trocar de perfil/conta invalida.
 * Vive só na memória do processo, nada é gravado em disco.
 */
internal object CacheTelas {
    /** Curtidas por episódio já consultadas (null = a API não tem). */
    val curtidas = androidx.compose.runtime.mutableStateMapOf<String, Int?>()

    data class Inicio(
        val continuar: List<Continuar>,
        val recomendados: List<Anime>,
        val fileiras: List<Fileira>,
        val generos: List<Genero>,
        val nomesGeneros: Map<String, String>,
        val idsMinhaLista: Set<String>,
    )

    data class PaginaAnime(
        val anime: Anime,
        val episodios: List<Episodio>,
        val nomesGeneros: Map<String, String>,
        val naMinhaLista: Boolean,
        val notaSerie: NotaSerie? = null,
        /** Ajustes 10 (7): sem isto, Voltar de um relacionado não tem o card para devolver o foco. */
        val relacionados: List<Anime> = emptyList(),
    )

    /** Minha área: histórico e listas carregam sob demanda; sem isto Voltar perde o item focado nelas. */
    data class MinhaArea(
        val continuar: List<Continuar>,
        val minhaLista: List<Anime>,
        val historico: List<Anime>,
        val paginaHistorico: Int,
        val historicoEsgotado: Boolean,
        val crunchylistas: List<Fileira>,
        val extrasCarregados: Boolean,
        val nomesGeneros: Map<String, String>,
    )

    private var donoMinhaArea: Repositorio? = null
    private var minhaArea: MinhaArea? = null

    fun minhaAreaPara(repo: Repositorio): MinhaArea? = minhaArea.takeIf { donoMinhaArea === repo }

    fun salvarMinhaArea(repo: Repositorio, dados: MinhaArea) {
        donoMinhaArea = repo
        minhaArea = dados
    }

    private var donoInicio: Repositorio? = null
    private var inicio: Inicio? = null
    private var donoAnime: Repositorio? = null
    private val animes = LinkedHashMap<String, PaginaAnime>()

    fun inicioPara(repo: Repositorio): Inicio? = inicio.takeIf { donoInicio === repo }

    fun salvarInicio(repo: Repositorio, dados: Inicio) {
        donoInicio = repo
        inicio = dados
    }

    fun animePara(repo: Repositorio, animeId: String): PaginaAnime? =
        animes[animeId].takeIf { donoAnime === repo }

    fun salvarAnime(repo: Repositorio, animeId: String, dados: PaginaAnime) {
        if (donoAnime !== repo) {
            animes.clear()
            donoAnime = repo
        }
        animes.remove(animeId)
        animes[animeId] = dados
        while (animes.size > 8) {
            animes.remove(animes.keys.first())
        }
    }

    /** Troca de perfil ou saída da conta: nada do perfil anterior pode reaparecer. */
    fun limpar() {
        curtidas.clear()
        donoInicio = null
        inicio = null
        donoMinhaArea = null
        minhaArea = null
        donoAnime = null
        animes.clear()
    }
}
