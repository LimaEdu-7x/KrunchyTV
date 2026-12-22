package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import android.util.Log

/** Larguras-alvo em pixels na TV 1920x1080 (960x540 dp, densidade 2) com 1,25x de folga. */
internal object LargurasImagem {
    /** Pôster 130 dp × 2 × 1,1 de foco × 1,25 ≈ 360. */
    const val POSTER = 360

    /** Card de episódio/Continuar 205 dp × 2 × 1,1 de foco × 1,25 ≈ 564. */
    const val CARTAO = 564

    /** Banner/fundo de tela cheia. */
    const val BANNER = 1920
}

/**
 * Arte original dos gêneros, gerada no muse.ai e guardada em
 * `assets/generos/<id>.webp` (960x540, abaixo de 100 KB). Serve de reserva quando a
 * Crunchyroll não manda arte para a categoria. A origem está em `assets/generos/ORIGEM.md`.
 */
internal object ArteGenero {
    /** Ids de categoria da API que têm arte no app. */
    val IDS: List<String> = listOf(
        "action", "adventure", "comedy", "drama", "fantasy", "music", "romance", "sci-fi",
        "seinen", "shojo", "shonen", "slice-of-life", "sports", "supernatural", "thriller",
        "villains",
    )

    private val porId: Map<String, String> =
        IDS.associateWith { "file:///android_asset/generos/$it.webp" }

    /** Endereço aceito pelo Coil para a arte do gênero; null quando não há asset. */
    fun asset(id: String): String? = porId[id]
}

/**
 * Keyart larga sem logotipo da série, redimensionada pelo CDN da Crunchyroll (largura 1920, JPEG).
 * Só aceita id de série com letras, números, `_` e `-`: qualquer outra coisa não entra na URL.
 */
internal fun arteSemLogoDe(serieId: String): String? =
    serieId.takeIf { Regex("[A-Za-z0-9_-]{1,40}").matches(it) }?.let {
        "https://imgsrv.crunchyroll.com/cdn-cgi/image/fit=cover,format=jpeg,quality=85,width=1920/keyart/$it-backdrop_wide"
    }

/**
 * Máximo de pedidos HTTP por hora e por perfil para confirmação do selo "Completo" / "Em dia".
 * Passado o teto, séries novas ficam sem selo até a janela renovar (negar não incrementa o teto);
 * o selo já guardado e o que vem do app/da lista não gastam orçamento.
 */
const val MAX_PEDIDOS_VISTO = 300

private const val TRINTA_DIAS_MS = 30L * 24 * 60 * 60_000L

/** Tetos de segurança da paginação das listas da conta (10 páginas de 100 = 1000 itens). */
private const val MAX_PAGINAS_LISTAS = 10

/** Teto do calendário: 10 páginas de 100 = 1000 episódios na janela pedida. */
private const val MAX_PAGINAS_CALENDARIO = 10

/** Cartões de "Continuar assistindo" (o mesmo teto de antes). */
private const val MAX_CONTINUAR = 8

/** Teto do progresso lido por lista de episódios: 20 pedidos de 50 ids. */
private const val MAX_IDS_PROGRESSO = 1000

/** Orçamento de consultas de up_next por carga do "Continuar assistindo". */
private const val MAX_UP_NEXT = 16
private const val VALIDADE_CACHE_DUBLADOS_MS = 7L * 24 * 60 * 60_000
private const val CHAVE_CACHE_DUBLADOS = "catalogo.dublagem_pt_br.v4"
private const val COBERTURA_MINIMA_DUBLAGEM = 0.90
private const val INTERVALO_FALHA_DUBLAGEM_MS = 5L * 60_000
private const val INTERVALO_INDETERMINADO_DUBLAGEM_MS = 24L * 60 * 60_000
private const val MAX_RETRY_AFTER_DUBLAGEM_MS = 30L * 60_000
private const val PAUSA_ENTRE_SERIES_DUBLAGEM_MS = 200L
private const val MAX_MEMORIA_DUBLAGEM = 300
private const val MINIMO_APROVADOS_PARA_SEGUNDA_PAGINA = 8

/**
 * Repositório real do catálogo Crunchyroll (etapa 5).
 *
 * Endpoints confirmados na pesquisa do projeto (docs/pesquisa/4-api-crunchyroll.md):
 * histórico, playheads, temporadas, episódios, browse, busca, watchlist, Crunchylistas
 * e categorias. Usa o token do perfil ativo da [SessaoCrunchyroll] em todas as chamadas.
 *
 * Imagens vêm do CDN https da Crunchyroll. A resposta é lida de forma tolerante: campo
 * opcional ausente não derruba; o que não existe fica null/vazio.
 */
/** Áudio quando nem os Ajustes nem o perfil escolheram um. */
internal const val AUDIO_PADRAO = "pt-BR"

class RepositorioCrunchyroll(
    private val cliente: ClienteCrunchyroll,
    private val sessao: SessaoCrunchyroll,
    private val base: String = "https://www.crunchyroll.com",
    private val locale: String = "pt-BR",
    /** Idioma escolhido nos Ajustes, que vence o do perfil; null = "Seguir o perfil". */
    private val audioDoApp: () -> String? = { null },
    private val tamanhoPagina: Int = 100,
    /** Validade do cache curto de catálogo; 0 desliga. */
    private val validadeCacheMs: Long = 60_000,
    private val relogio: () -> Long = System::currentTimeMillis,
    private val aniList: NotaAniList = NotaAniList(),
    /** Fonte escolhida nos Ajustes é o AniList. Desligado por padrão: nenhuma consulta. */
    private val aniListLigado: () -> Boolean = { false },
    private val buscaAniList: BuscaAniList = BuscaAniList(),
    private val nomeOriginalAniList: NomeOriginalAniList = NomeOriginalAniList(),
    private val escopoDeVerificacaoDublados: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : Repositorio {

    private data class EntradaCache(val valor: Any?, val expiraEm: Long)

    private val cache = java.util.concurrent.ConcurrentHashMap<String, EntradaCache>()

    private data class ResultadoDublagem(
        val dublado: Boolean,
        val verificadoEm: Long,
        val temporada: Int,
        val totalEpisodios: Int,
        val episodiosPtBr: Int,
        val origem: String,
        val totalTemporadas: Int = 0,
        val campoTipoPresente: Boolean = false,
        val temporadasPtBr: Int = 0,
        val temporadasComAudio: Int = 0,
        val ultimaTemporada: String = "-",
        val ultimaPtBr: String = "-",
    )

    private val verificacaoDubladosEmAndamento = java.util.concurrent.atomic.AtomicBoolean(false)
    private val versaoDublados = java.util.concurrent.atomic.AtomicInteger()
    private val limiteDeVerificacaoDublados = Semaphore(2)
    private val limiteDeVerificacaoPrioritaria = Semaphore(1)
    @Volatile
    private var conclusaoDublados = CompletableDeferred(Unit)
    private val inicioDublados = CompletableDeferred<Unit>()
    private val trancaConclusaoDublados = Any()
    private val candidatosJaTentados = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val falhasDublagemAte = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val indeterminadasDublagemAte = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val bloqueioDublagem429Ate = java.util.concurrent.atomic.AtomicLong(0)
    @Volatile private var jobLoteDublados: Job? = null
    @Volatile private var identidadeVerificacao: String? = null
    @Volatile private var segundaPaginaDubladosBuscada = false

    /** Cache de conteúdo público, sem identidade de conta ou perfil. Ausência = não verificado. */
    private val dublagemPtBrPorSerie = java.util.concurrent.ConcurrentHashMap<String, ResultadoDublagem>()
    private val trancasDublagem = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val trancasTemporadasApi = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val trancasFontesDublagem = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private val carregamentoCacheDublados = escopoDeVerificacaoDublados.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
        withContext(Dispatchers.IO) { carregarCacheDublados() }
    }

    private suspend fun assegurarCacheDubladosCarregado() {
        carregamentoCacheDublados.start()
        carregamentoCacheDublados.await()
    }

    /** Última geração de sessão vista pelo cache. */
    @Volatile
    private var geracaoDoCache: Long = -1

    /**
     * Cache em memória de validade curta. A chave completa leva conta, perfil e geração:
     * uma requisição em voo do perfil anterior grava numa chave que o novo não lê.
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> comCache(chave: String, versao: (() -> Int)? = null, buscar: suspend () -> T): T {
        if (validadeCacheMs <= 0) return buscar()
        val completa = "${identidadeDaSessao()}:$chave"
        val agora = relogio()
        val guardado = cache[completa]
        if (guardado != null && agora < guardado.expiraEm) return guardado.valor as T
        val antes = versao?.invoke()
        val valor = buscar()
        // Houve escrita (a versão mudou) com a leitura em voo: o valor é do estado velho, só vai para quem pediu.
        if (versao == null || versao() == antes) cache[completa] = EntradaCache(valor, agora + validadeCacheMs)
        return valor
    }

    /** Conta + perfil + geração; ao mudar, o cache antigo é descartado. */
    private fun identidadeDaSessao(): String {
        val geracao = sessao.geracao
        if (geracao != geracaoDoCache) {
            cache.clear()
            geracaoDoCache = geracao
        }
        val identidade = "${sessao.contaId ?: "-"}/${sessao.perfilAtual ?: "-"}/$geracao"
        synchronized(trancaConclusaoDublados) {
            val anterior = identidadeVerificacao
            if (anterior != null && anterior != identidade) {
                val loteAnterior = jobLoteDublados
                loteAnterior?.cancel()
                jobLoteDublados = null
                verificacaoDubladosEmAndamento.set(false)
                candidatosJaTentados.clear()
                falhasDublagemAte.clear()
                indeterminadasDublagemAte.clear()
                segundaPaginaDubladosBuscada = false
                conclusaoDublados.complete(Unit)
                val conclusaoDaNovaIdentidade = CompletableDeferred<Unit>()
                conclusaoDublados = conclusaoDaNovaIdentidade
                if (loteAnterior == null) conclusaoDaNovaIdentidade.complete(Unit)
                else loteAnterior.invokeOnCompletion {
                    conclusaoDaNovaIdentidade.complete(Unit)
                }
            }
            identidadeVerificacao = identidade
        }
        return identidade
    }

    private fun carregarCacheDublados() {
        val agora = relogio()
        val guardado = try {
            sessao.lerCachePublico(CHAVE_CACHE_DUBLADOS)
        } catch (_: Exception) {
            null
        } ?: return
        try {
            val itens = JSONArray(guardado)
            for (i in 0 until itens.length()) {
                val item = itens.optJSONObject(i) ?: continue
                val id = item.optString("id")
                val data = item.optLong("verificadoEm", 0)
                if (id.isBlank() || data <= 0 || data > agora || agora - data > VALIDADE_CACHE_DUBLADOS_MS || !item.has("dublado")) continue
                val resultado = ResultadoDublagem(
                    dublado = item.optBoolean("dublado"),
                    verificadoEm = data,
                    temporada = item.optInt("temporada"),
                    totalEpisodios = item.optInt("totalEpisodios"),
                    episodiosPtBr = item.optInt("episodiosPtBr"),
                    origem = item.optString("origem"),
                    totalTemporadas = item.optInt("totalTemporadas"),
                    campoTipoPresente = item.optBoolean("campoTipoPresente"),
                    temporadasPtBr = item.optInt("temporadasPtBr"),
                    temporadasComAudio = item.optInt("temporadasComAudio"),
                    ultimaTemporada = item.optString("ultimaTemporada", "-"),
                    ultimaPtBr = item.optString("ultimaPtBr", "-"),
                )
                if (resultadoValido(resultado)) dublagemPtBrPorSerie[id] = resultado
            }
            limitarCacheDubladosEmMemoria()
        } catch (_: Exception) {
            dublagemPtBrPorSerie.clear()
            try {
                sessao.apagarCachePublico(CHAVE_CACHE_DUBLADOS)
            } catch (_: Exception) {
                // Cache corrompido continua fora da memória se a remoção do disco falhar.
            }
        }
    }

    private fun resultadoValido(resultado: ResultadoDublagem): Boolean =
        resultado.temporada > 0 && resultado.totalEpisodios > 0 &&
            resultado.episodiosPtBr in 0..resultado.totalEpisodios &&
            resultado.origem in setOf("temporada", "episodios")

    private fun limitarCacheDubladosEmMemoria() {
        synchronized(dublagemPtBrPorSerie) {
            val agora = relogio()
            dublagemPtBrPorSerie.entries.removeIf { (_, resultado) ->
                !resultadoValido(resultado) || resultado.verificadoEm > agora || agora - resultado.verificadoEm > VALIDADE_CACHE_DUBLADOS_MS
            }
            val excedentes = dublagemPtBrPorSerie.size - MAX_MEMORIA_DUBLAGEM
            if (excedentes > 0) {
                dublagemPtBrPorSerie.entries.sortedBy { it.value.verificadoEm }.take(excedentes)
                    .forEach { dublagemPtBrPorSerie.remove(it.key, it.value) }
            }
        }
    }

    private fun resultadoDublagemAtual(id: String): ResultadoDublagem? {
        val atual = dublagemPtBrPorSerie[id] ?: return null
        val agora = relogio()
        if (atual.verificadoEm <= agora && agora - atual.verificadoEm <= VALIDADE_CACHE_DUBLADOS_MS) return atual
        dublagemPtBrPorSerie.remove(id, atual)
        return null
    }

    private fun guardarResultadoDublagem(id: String, resultado: ResultadoDublagem, persistir: Boolean = true) {
        if (!resultadoValido(resultado)) return
        dublagemPtBrPorSerie[id] = resultado
        limitarCacheDubladosEmMemoria()
        if (persistir) escopoDeVerificacaoDublados.launch { withContext(Dispatchers.IO) { persistirCacheDublados() } }
    }

    private fun persistirCacheDublados() {
        synchronized(dublagemPtBrPorSerie) {
            val json = JSONArray()
            dublagemPtBrPorSerie.entries
                .filter { it.value.verificadoEm <= relogio() && relogio() - it.value.verificadoEm <= VALIDADE_CACHE_DUBLADOS_MS }
                .sortedBy { it.value.verificadoEm }
                .takeLast(MAX_MEMORIA_DUBLAGEM)
                .forEach { (id, resultado) ->
                    json.put(JSONObject()
                        .put("id", id)
                        .put("dublado", resultado.dublado)
                        .put("verificadoEm", resultado.verificadoEm)
                        .put("temporada", resultado.temporada)
                        .put("totalEpisodios", resultado.totalEpisodios)
                        .put("episodiosPtBr", resultado.episodiosPtBr)
                        .put("origem", resultado.origem)
                        .put("totalTemporadas", resultado.totalTemporadas)
                        .put("campoTipoPresente", resultado.campoTipoPresente)
                        .put("temporadasPtBr", resultado.temporadasPtBr)
                        .put("temporadasComAudio", resultado.temporadasComAudio)
                        .put("ultimaTemporada", resultado.ultimaTemporada)
                        .put("ultimaPtBr", resultado.ultimaPtBr))
                }
            if (json.length() == 0) sessao.apagarCachePublico(CHAVE_CACHE_DUBLADOS)
            else sessao.guardarCachePublico(CHAVE_CACHE_DUBLADOS, json.toString())
        }
    }

    /** Remove a chave em qualquer identidade (conta/perfil/geração). */
    private fun invalidar(chave: String) {
        cache.keys.removeIf { it == chave || it.endsWith(":$chave") }
    }

    /**
     * Escrita presa à sessão: a identidade (conta/perfil/geração) é capturada ANTES de esperar trava,
     * e quem acorda depois de uma troca aborta sem escrever, em vez de gravar no perfil novo.
     */
    private fun exigirIdentidade(identidade: String) {
        if (identidadeDaSessao() != identidade) throw ErroDados(CodigoErro.SESSAO)
    }

    /** Identidade da escrita: espera o token (que preenche a conta) antes de capturar, para não "mudar" no 1º uso. */
    private suspend fun identidadeDeEscrita(): String {
        conta()
        return identidadeDaSessao()
    }

    /** A conta para a URL de uma escrita, conferida contra a identidade de quando o pedido começou. */
    private suspend fun contaDaEscrita(identidade: String): String {
        val conta = conta()
        exigirIdentidade(identidade)
        return conta
    }

    private suspend fun conta(): String {
        sessao.accessToken() // com sessão salva, o refresh preenche o contaId
        return sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
    }

    // ---------------------------------------------------------------- contrato

    override suspend fun continuar(): List<Continuar> {
        val identidade = identidadeDaSessao()
        // Janela maior que a de antes: os itens mais recentes podem estar concluídos
        // e ainda assim render o próximo episódio, como no app oficial.
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/${conta()}/watch-history?page_size=$tamanhoPagina&locale=${locale.codificar()}"),
        )
        val itens = json.optJSONArray("data") ?: JSONArray()

        // Um por série, na ordem do histórico (mais recente primeiro), contando só
        // cartões válidos: concluído sem próximo não ocupa vaga.
        val escolhidos = LinkedHashMap<String, Episodio>()
        val paineis = LinkedHashMap<String, JSONObject>()
        val vistos = mutableSetOf<String>()
        var cursor = 0
        var chamadasUpNext = 0
        while (cursor < itens.length() && escolhidos.size < MAX_CONTINUAR) {
            val lote = mutableListOf<EntradaContinuar>()
            while (cursor < itens.length() && lote.size < MAX_CONTINUAR) {
                val item = itens.optJSONObject(cursor++) ?: continue
                val painel = item.optJSONObject("panel") ?: continue
                if (painel.optString("id").isBlank()) continue
                val serieId = idDaSerie(item)
                if (serieId.isBlank() || !vistos.add(serieId)) continue
                registrarConhecida(serieId, painel.optString("id"), identidade)
                val duracao = duracaoDoEpisodio(painel.optJSONObject("episode_metadata") ?: JSONObject(), painel)
                val playhead = item.optLong("playhead", 0).toInt()
                val terminado = item.optBoolean("fully_watched") || (duracao > 0 && playhead >= duracao)
                if (!terminado && playhead <= 0) continue
                lote += EntradaContinuar(serieId, item, painel, terminado)
            }

            // Próximo episódio dos concluídos, em paralelo e com orçamento.
            val pedir = lote.filter { it.terminado && chamadasUpNext < MAX_UP_NEXT }
            chamadasUpNext += pedir.size
            val proximos = coroutineScope {
                pedir.map { entrada ->
                    entrada.serieId to async {
                        runCatchingSemCancelamento {
                            proximoDoUpNext(entrada.painel.optString("id"), entrada.serieId)
                        }.getOrNull()
                    }
                }.map { (serieId, tarefa) -> serieId to tarefa.await() }.toMap()
            }
            for (entrada in lote) {
                if (escolhidos.size >= MAX_CONTINUAR) break
                val proximo = proximos[entrada.serieId]
                if (entrada.terminado) {
                    if (proximo != null) {
                        escolhidos[entrada.serieId] = proximo
                        paineis[entrada.serieId] = entrada.painel
                    }
                } else {
                    val meta = entrada.painel.optJSONObject("episode_metadata") ?: JSONObject()
                    val duracao = duracaoDoEpisodio(meta, entrada.painel)
                    escolhidos[entrada.serieId] = Episodio(
                        id = entrada.painel.optString("id"),
                        animeId = entrada.serieId,
                        temporada = temporadaNormalizada(entrada.serieId, meta, entrada.painel),
                        numero = meta.optInt("episode_number", 1),
                        titulo = entrada.painel.optString("title")
                            .ifBlank { "Episódio ${meta.optInt("episode_number", 1)}" },
                        duracaoSeg = duracao,
                        miniatura = primeiraImagem(entrada.painel, "thumbnail", LargurasImagem.CARTAO) ?: "",
                        progressoSeg = entrada.item.optLong("playhead", 0).toInt()
                            .let { if (duracao > 0) it.coerceAtMost(duracao) else it },
                    )
                    paineis[entrada.serieId] = entrada.painel
                }
            }
        }

        val baixados = coroutineScope {
            escolhidos.keys.map { id -> id to async { runCatchingSemCancelamento { animeComContagem(id, null) }.getOrNull() } }
                .map { (id, tarefa) -> id to tarefa.await() }
                .toMap()
        }
        return escolhidos.mapNotNull { (serieId, episodio) ->
            val anime = baixados[serieId] ?: paineis[serieId]?.let(::animeDoPainel) ?: return@mapNotNull null
            if (anime.id.isBlank()) return@mapNotNull null
            Continuar(anime, episodio.copy(miniatura = episodio.miniatura.ifBlank { anime.paisagem }))
        }
    }

    private data class EntradaContinuar(
        val serieId: String,
        val item: JSONObject,
        val painel: JSONObject,
        val terminado: Boolean,
    )

    override suspend fun fileirasInicio(): List<Fileira> {
        assegurarCacheDubladosCarregado()
        try {
        return comCache("inicio", { versaoDublados.get() }) {
        coroutineScope {
        val emAltaTarefa = async { runCatchingSemCancelamento { emAlta() } }
        val consultas = listOf(
            ConsultaFileira("novidades", "Novidades", "sort_by=newly_added", 0),
            ConsultaFileira("acao", "Ação sem fôlego", "sort_by=popularity&categories=action", 0),
            ConsultaFileira("maratonar", "Populares", "sort_by=popularity", 14),
        )
        val tarefas = consultas.map { consulta ->
            consulta to async {
                runCatchingSemCancelamento { browse(consulta.filtro, 14, consulta.inicio) }
            }
        }
        val candidatosDubladosTarefa = async {
            runCatchingSemCancelamento { browse("sort_by=popularity&is_dubbed=true", 28) }
        }
        val resultados = tarefas.map { (consulta, tarefa) -> consulta to tarefa.await() }
        val candidatosDublados = candidatosDubladosTarefa.await()
        val emAlta = emAltaTarefa.await()
        val conhecidos = candidatosDublados.getOrNull()?.mapNotNull { anime ->
            resultadoDublagemAtual(anime.id)?.let { aplicarResultadoDublagem(anime, it) }
        }?.filter { it.dublado }?.take(14).orEmpty()
        iniciarVerificacaoDublados(
            candidatosDublados.getOrNull().orEmpty(),
            podeBuscarMais = candidatosDublados.isSuccess,
        ) { browse("sort_by=popularity&is_dubbed=true", 28, 28) }
        val fileiras = buildList {
            emAlta.getOrNull()?.takeIf { it.isNotEmpty() }
                ?.let { add(Fileira("em-alta", "Em alta na Crunchyroll", it.distinctBy { anime -> anime.id })) }
            resultados.filterNot { it.first.id == "maratonar" }.forEach { (consulta, resultado) ->
                resultado.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?.let { add(Fileira(consulta.id, consulta.titulo, it.distinctBy { anime -> anime.id })) }
            }
            conhecidos.takeIf { it.isNotEmpty() }
                ?.let { add(Fileira("dublados", "Dublados em português", it)) }
            resultados.firstOrNull { it.first.id == "maratonar" }?.let { (consulta, resultado) ->
                resultado.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?.let { add(Fileira(consulta.id, consulta.titulo, it.distinctBy { anime -> anime.id })) }
            }
        }
        // Falha parcial mostra o que veio; se nada veio, propaga o erro original (KTV-*).
        if (fileiras.isEmpty()) {
            (listOf(emAlta) + resultados.map { it.second })
                .firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
        fileiras
        }
        }
        } finally {
            inicioDublados.complete(Unit)
        }
    }

    /** A tela pode aguardar este sinal depois de desenhar o resultado inicial e recarregar as fileiras. */
    override suspend fun aguardarDubladosProntos() {
        inicioDublados.await()
        val atual = conclusaoDublados
        atual.await()
    }

    /** Valida candidatos fora da chamada inicial; resultados guardados aparecem sem refazer as temporadas. */
    private fun iniciarVerificacaoDublados(
        candidatos: List<Anime>,
        podeBuscarMais: Boolean,
        buscarMais: suspend () -> List<Anime>,
    ) {
        synchronized(trancaConclusaoDublados) {
            if (!verificacaoDubladosEmAndamento.compareAndSet(false, true)) return
            val agora = relogio()
            val pendentes = candidatos.distinctBy { it.id }.filter { anime ->
                val resultado = resultadoDublagemAtual(anime.id)
                if (resultado != null) {
                    candidatosJaTentados.add(anime.id)
                    false
                } else {
                    candidatosJaTentados.remove(anime.id)
                    falhasDublagemAte[anime.id]?.let { it > agora } != true &&
                        indeterminadasDublagemAte[anime.id]?.let { it > agora } != true
                }
            }
            val aprovadosConhecidos = candidatos.count { resultadoDublagemAtual(it.id)?.dublado == true }
            val buscarSegundaPagina = podeBuscarMais && !segundaPaginaDubladosBuscada &&
                aprovadosConhecidos < MINIMO_APROVADOS_PARA_SEGUNDA_PAGINA
            if (pendentes.isEmpty() && !buscarSegundaPagina) {
                verificacaoDubladosEmAndamento.set(false)
                return
            }
            val conclusao = CompletableDeferred<Unit>()
            conclusaoDublados = conclusao
            jobLoteDublados = escopoDeVerificacaoDublados.launch {
                var houveMudanca = false
                try {
                    try {
                        val primeira = if (pendentes.isEmpty()) emptyList() else verificarCandidatosDublados(
                            pendentes,
                            invalidarInicioAoFinal = false,
                            aoMudarResultado = { houveMudanca = true },
                        )
                        val aprovados = aprovadosConhecidos + primeira.count { it.dublagemPtBrVerificada == true }
                        if (buscarSegundaPagina && aprovados < MINIMO_APROVADOS_PARA_SEGUNDA_PAGINA &&
                            relogio() >= bloqueioDublagem429Ate.get()) {
                            segundaPaginaDubladosBuscada = true
                            val mais = buscarMais().filterNot { it.id in candidatosJaTentados }
                            if (mais.isNotEmpty()) verificarCandidatosDublados(
                                mais,
                                invalidarInicioAoFinal = false,
                                aoMudarResultado = { houveMudanca = true },
                            )
                        }
                    } catch (falha: kotlinx.coroutines.CancellationException) {
                        throw falha
                    } catch (_: Exception) {
                        // Sinaliza o fim mesmo se a validação falhar; não gira em novas tentativas.
                    }
                    if (houveMudanca) {
                        versaoDublados.incrementAndGet()
                        invalidar("inicio")
                    }
                } finally {
                    synchronized(trancaConclusaoDublados) {
                        if (conclusaoDublados === conclusao) {
                            verificacaoDubladosEmAndamento.set(false)
                            jobLoteDublados = null
                        }
                        conclusao.complete(Unit)
                    }
                }
            }
        }
    }

    /** O lote usa duas vagas comuns; a série aberta pode usar uma terceira vaga prioritária. */
    internal suspend fun verificarCandidatosDublados(
        candidatos: List<Anime>,
        invalidarInicioAoFinal: Boolean = true,
        aoMudarResultado: (() -> Unit)? = null,
    ): List<Anime> {
        assegurarCacheDubladosCarregado()
        val resultado = mutableListOf<Anime>()
        var houveMudanca = false
        for ((indice, anime) in candidatos.distinctBy { it.id }.withIndex()) {
            if (relogio() < bloqueioDublagem429Ate.get()) break
            val eraConhecida = resultadoDublagemAtual(anime.id) != null
            val validacao = verificarDublagemDaSerie(
                anime.id, prioritaria = false, persistir = false, invalidarInicio = false,
            )
            if (validacao == null) resultado += anime.copy(dublado = false, dublagemPtBrVerificada = null)
            else {
                if (!eraConhecida) houveMudanca = true
                candidatosJaTentados.add(anime.id)
                falhasDublagemAte.remove(anime.id)
                indeterminadasDublagemAte.remove(anime.id)
                resultado += aplicarResultadoDublagem(anime, validacao)
            }
            if (indice < candidatos.size - 1 && relogio() >= bloqueioDublagem429Ate.get()) delay(PAUSA_ENTRE_SERIES_DUBLAGEM_MS)
        }
        if (resultado.any { it.dublagemPtBrVerificada != null }) {
            escopoDeVerificacaoDublados.launch { withContext(Dispatchers.IO) { persistirCacheDublados() } }
        }
        if (houveMudanca) {
            aoMudarResultado?.invoke()
            if (invalidarInicioAoFinal) {
                versaoDublados.incrementAndGet()
                invalidar("inicio")
            }
        }
        return resultado
    }

    private fun aplicarResultadoDublagem(anime: Anime, resultado: ResultadoDublagem): Anime = anime.copy(
        dublado = resultado.dublado,
        dublagemPtBrVerificada = resultado.dublado,
        audios = if (resultado.dublado) (anime.audios + nomeAudio("pt-BR")).distinct() else anime.audios,
    )

    private suspend fun verificarDublagemDaSerie(
        animeId: String,
        prioritaria: Boolean = true,
        persistir: Boolean = true,
        invalidarInicio: Boolean = true,
    ): ResultadoDublagem? {
        assegurarCacheDubladosCarregado()
        resultadoDublagemAtual(animeId)?.let {
            registrarDecisaoDublagem(animeId, it)
            return it
        }
        val bloqueio = maxOf(
            bloqueioDublagem429Ate.get(),
            falhasDublagemAte[animeId] ?: 0L,
            indeterminadasDublagemAte[animeId] ?: 0L,
        )
        if (relogio() < bloqueio) return null
        val limite = if (prioritaria) limiteDeVerificacaoPrioritaria else limiteDeVerificacaoDublados
        var falhaNaChecagem = false
        val resultado = limite.withPermit {
            trancasDublagem.computeIfAbsent(animeId) { Mutex() }.withLock {
                resultadoDublagemAtual(animeId)?.let {
                    registrarDecisaoDublagem(animeId, it)
                    return@withLock it
                }
                try {
                    inspecionarDublagemPtBr(animeId)
                        ?.copy(verificadoEm = relogio())
                        ?.also { guardarResultadoDublagem(animeId, it, persistir) }
                } catch (falha: kotlinx.coroutines.CancellationException) {
                    throw falha
                } catch (falha: Exception) {
                    if (falha is ErroDados && falha.status == 429) {
                        val retryAfterMs = (falha.retryAfterSeg ?: 0L).coerceAtLeast(0L)
                            .coerceAtMost(MAX_RETRY_AFTER_DUBLAGEM_MS / 1000) * 1000
                        val aguardar = maxOf(INTERVALO_FALHA_DUBLAGEM_MS, retryAfterMs)
                        bloqueioDublagem429Ate.set(relogio() + aguardar)
                    }
                    falhaNaChecagem = true
                    falhasDublagemAte[animeId] = relogio() + INTERVALO_FALHA_DUBLAGEM_MS
                    null
                }
            }
        }
        if (resultado == null && falhaNaChecagem) {
            falhasDublagemAte.putIfAbsent(animeId, relogio() + INTERVALO_FALHA_DUBLAGEM_MS)
        } else if (resultado == null) {
            indeterminadasDublagemAte[animeId] = relogio() + INTERVALO_INDETERMINADO_DUBLAGEM_MS
        } else {
            falhasDublagemAte.remove(animeId)
            indeterminadasDublagemAte.remove(animeId)
            candidatosJaTentados.add(animeId)
        }
        resultado?.let {
            registrarDecisaoDublagem(animeId, it)
            if (invalidarInicio) {
                versaoDublados.incrementAndGet()
                invalidar("inicio")
            }
        }
        return resultado
    }

    override suspend fun verificarDublagemAnime(animeId: String): Boolean? =
        verificarDublagemDaSerie(animeId, prioritaria = true)?.dublado

    private fun registrarDecisaoDublagem(animeId: String, resultado: ResultadoDublagem) {
        Log.i(
            "KrunchyTV",
            "Dublagem série=$animeId temporada=${resultado.temporada} total=${resultado.totalEpisodios} " +
                "ptBR=${resultado.episodiosPtBr} origem=${resultado.origem} temporadas=${resultado.totalTemporadas} " +
                "campoTipoPresente=${resultado.campoTipoPresente} temporadasPtBr=${resultado.temporadasPtBr} " +
                "temporadasComAudio=${resultado.temporadasComAudio} ultimaTemporada=${resultado.ultimaTemporada} " +
                "ultimaPtBr=${resultado.ultimaPtBr}",
        )
    }

    /** Usa a primeira temporada regular; áudio explícito de episódios prevalece sobre a temporada. */
    private suspend fun inspecionarDublagemPtBr(animeId: String): ResultadoDublagem? {
        val temporadas = temporadasApi(animeId)
        val temNumeroDeclarado = temporadas.any { it.numeroApiDeclarado }
        val numeradas = temporadas.filter {
            (!temNumeroDeclarado || it.numeroApiDeclarado) && it.numeroApi > 0 && it.numero > 0
        }
        val tiposNaoRegulares = setOf("special", "movie", "ova", "music")
        val regulares = numeradas.filterNot { temporada -> temporada.tiposConteudo.any { it in tiposNaoRegulares } }
        val primeira = regulares.minOfOrNull { it.numeroApi } ?: return null
        val versoesDaPrimeira = regulares.filter { it.numeroApi == primeira }
        val temporada = versoesDaPrimeira.firstOrNull { temporada ->
            temporada.audio.equals("pt-BR", ignoreCase = true) ||
                temporada.audios.any { it.equals("pt-BR", ignoreCase = true) }
        } ?: versoesDaPrimeira.first()
        val temporadaPtBr = temporada.audio.equals("pt-BR", true) || temporada.audios.any { it.equals("pt-BR", true) }
        val temporadasOrdenadas = listOf(temporada) + versoesDaPrimeira.filterNot { it.id == temporada.id }
        val fontes = fontesDaPrimeiraTemporada(animeId, temporadasOrdenadas, temporada.numero) ?: return null
        val episodios = fontes.filter { it.episodio.numero > 0 || (it.episodio.numero == 0 && it.numeroDeclarado) }
            .groupBy { it.episodio.numero }
        val episodiosComSinal = episodios.values.filter { grupo ->
            grupo.any { it.audioDeclarado.isNotBlank() || it.versoes.isNotEmpty() }
        }
        val episodiosPtBr = episodiosComSinal.count { grupo ->
            grupo.any { fonte ->
                fonte.audioDeclarado.equals("pt-BR", ignoreCase = true) ||
                    fonte.versoes.any { it.audio.equals("pt-BR", ignoreCase = true) }
            }
        }
        val decisaoPorEpisodios = episodiosComSinal.isNotEmpty()
        val totalEpisodios = maxOf(versoesDaPrimeira.maxOf { it.total }, episodios.size)
        val cobertura = if (totalEpisodios > 0) episodiosPtBr.toDouble() / totalEpisodios else 0.0
        val temporadaTemDadosDeAudio = temporada.audio.isNotBlank() || temporada.audios.isNotEmpty()
        if (!decisaoPorEpisodios && !temporadaTemDadosDeAudio) return null
        val primeiraTemporadaDublada = if (decisaoPorEpisodios) cobertura >= COBERTURA_MINIMA_DUBLAGEM else temporadaPtBr
        val porNumero = regulares.groupBy { it.numeroApi }
        val temporadasComIdiomas = porNumero.map { (numero, grupo) ->
            numero to grupo.flatMap { versao -> listOf(versao.audio) + versao.audios }.filter { it.isNotBlank() }
        }
        val temporadasComAudio = temporadasComIdiomas.count { it.second.isNotEmpty() }
        val temporadasPtBr = temporadasComIdiomas.count { (_, idiomas) ->
            idiomas.any { it.equals("pt-BR", ignoreCase = true) }
        }
        val serieDublada = porNumero.size == 1 || temporadasComAudio == 0 ||
            temporadasPtBr.toDouble() / temporadasComAudio >= COBERTURA_MINIMA_DUBLAGEM
        val algumaPosteriorSemAudio = temporadasComIdiomas.any { (numero, idiomas) -> numero != primeira && idiomas.isEmpty() }
        val ultima = porNumero.keys.maxOrNull() ?: primeira
        var ultimaTemporadaLog = "-"
        var ultimaPtBrLog = "-"
        val ultimaTemporadaDublada = if (ultima != primeira && algumaPosteriorSemAudio) {
            val versoesDaUltima = porNumero.getValue(ultima).sortedByDescending { versao ->
                versao.audio.equals("pt-BR", true) || versao.audios.any { it.equals("pt-BR", true) }
            }
            val fontesUltima = fontesDaTemporada(animeId, versoesDaUltima, ultima) ?: return null
            if (fontesUltima.isEmpty()) return null
            val episodiosUltima = fontesUltima
                .filter { it.episodio.numero > 0 || (it.episodio.numero == 0 && it.numeroDeclarado) }
                .groupBy { it.episodio.numero }
            val totalUltimo = maxOf(versoesDaUltima.maxOf { it.total }, episodiosUltima.size)
            if (totalUltimo <= 0) return null
            val ptBrUltimo = episodiosUltima.values.count { grupo ->
                grupo.any { fonte ->
                    fonte.audioDeclarado.equals("pt-BR", true) || fonte.versoes.any { it.audio.equals("pt-BR", true) }
                }
            }
            ultimaTemporadaLog = ultima.toString()
            ultimaPtBrLog = "$ptBrUltimo/$totalUltimo"
            ptBrUltimo.toDouble() / totalUltimo >= COBERTURA_MINIMA_DUBLAGEM
        } else true
        val dublado = primeiraTemporadaDublada && serieDublada && ultimaTemporadaDublada
        val origem = if (decisaoPorEpisodios) "episodios" else "temporada"
        return ResultadoDublagem(
            dublado, 0, temporada.numeroApi, totalEpisodios, episodiosPtBr, origem,
            totalTemporadas = temporadas.size,
            campoTipoPresente = temporadas.any { it.tipoConteudoDeclarado },
            temporadasPtBr = temporadasPtBr,
            temporadasComAudio = temporadasComAudio,
            ultimaTemporada = ultimaTemporadaLog,
            ultimaPtBr = ultimaPtBrLog,
        )
    }

    private suspend fun fontesDaTemporada(animeId: String, temporadas: List<TemporadaApi>, numero: Int): List<EpisodioFonte>? {
        val identidade = identidadeDaSessao()
        val chave = "dublagem:fontes:$animeId:$numero"
        val trava = trancasFontesDublagem.computeIfAbsent("$identidade:$chave") { Mutex() }
        return trava.withLock {
            lerCache<List<EpisodioFonte>>(chave, identidade)?.let { return@withLock it }
            val fontes = mutableListOf<EpisodioFonte>()
            val temporadasParaLer = listOf(temporadas.first()) + temporadas.drop(1).filter { it.total <= 0 }
            for (temporada in temporadasParaLer) {
                val fontesDaVersao = fontesDaTemporadaApi(animeId, temporada)
                if (temporada.total <= 0 && fontesDaVersao.isEmpty()) return@withLock null
                fontes += fontesDaVersao
            }
            if (fontes.isNotEmpty()) gravarCache(chave, fontes, identidade = identidade)
            if (fontes.isEmpty() && temporadas.first().total <= 0) null else fontes
        }
    }

    private suspend fun fontesDaPrimeiraTemporada(
        animeId: String,
        temporadas: List<TemporadaApi>,
        numero: Int,
    ): List<EpisodioFonte>? = fontesDaTemporada(animeId, temporadas, numero)

    internal suspend fun temDublagemPtBrNaPrimeiraTemporada(animeId: String): Boolean =
        verificarDublagemDaSerie(animeId)?.dublado == true

    /**
     * "Em alta" como a home oficial: procura no home_feed a fileira Trending/Popular do
     * idioma e região da conta e segue o link dela. Sem essa fileira (ou sem home_feed),
     * cai no browse de popularidade.
     */
    private suspend fun emAlta(): List<Anime> {
        val daHome = runCatchingSemCancelamento {
            val json = jsonSeguro(
                cliente.getPrincipal(
                    "/content/v2/discover/${conta()}/home_feed?n=20&start=0&locale=${locale.codificar()}",
                ),
            )
            val grupos = json.optJSONArray("data") ?: JSONArray()
            var link: String? = null
            var itens: List<Anime> = emptyList()
            for (indice in 0 until grupos.length()) {
                val grupo = grupos.optJSONObject(indice) ?: continue
                val normalizado = grupo.optString("title").lowercase()
                val ehDestaque = normalizado.contains("trending") ||
                    normalizado.contains("popular") ||
                    normalizado.contains("em alta")
                if (!ehDestaque) continue
                link = grupo.optString("link").takeIf { it.isNotBlank() }
                grupo.optJSONArray("items")?.let { itens = it.paraAnimes() }
                if (link != null || itens.isNotEmpty()) break
            }
            if (itens.isNotEmpty()) return@runCatchingSemCancelamento itens
            val caminho = link ?: return@runCatchingSemCancelamento emptyList<Anime>()
            val limpo = if (caminho.startsWith("http")) caminho.substringAfter("crunchyroll.com") else caminho
            val doLink = jsonSeguro(cliente.getPrincipal(limpo))
            (doLink.optJSONArray("data") ?: JSONArray()).paraAnimes()
        }.getOrDefault(emptyList())
        return daHome.ifEmpty { browse("sort_by=popularity", 14) }
    }

    private data class ConsultaFileira(
        val id: String,
        val titulo: String,
        val filtro: String,
        val inicio: Int,
    )

    /**
     * Gêneros com a arte oficial da categoria (`images.background`, caindo em `images.low`,
     * sempre a menor variante que cobre o card).
     *
     * A resposta real do `/discover/categories` pode vir sem arte nenhuma (as listas vêm
     * vazias): nesse caso o card ficava cinza. A ordem é arte oficial > arte original do app
     * (`assets/generos/<id>.webp`, do muse) > pôster do anime mais popular do gênero.
     */
    override suspend fun generos(): List<Genero> = comCache("generos") {
        val json = jsonSeguro(cliente.getPrincipal("/content/v2/discover/categories?locale=${locale.codificar()}"))
        val itens = json.optJSONArray("data") ?: JSONArray()
        val base = (0 until itens.length()).mapNotNull { indice ->
            val item = itens.optJSONObject(indice) ?: return@mapNotNull null
            val id = item.optString("id").ifBlank { item.optString("slug") }
            if (id.isBlank()) return@mapNotNull null
            val localizacao = item.optJSONObject("localization")
            Genero(
                id = id,
                nome = localizacao?.optString("title").orEmpty()
                    .ifBlank { item.optString("title") }
                    .ifBlank { item.optString("name") },
                imagem = arteDaCategoria(item) ?: ArteGenero.asset(id) ?: "",
            )
        }.distinctBy { it.id }
        if (base.none { it.imagem.isBlank() }) return@comCache base

        // Uma chamada leve por gênero sem arte, no máximo 3 ao mesmo tempo, com o cache da tela.
        val posters = coroutineScope {
            base.filter { it.imagem.isBlank() }.map { genero ->
                async {
                    limiteDeObjetos.withPermit {
                        runCatchingSemCancelamento {
                            browse("sort_by=popularity&categories=${genero.id.codificar()}", 1)
                                .firstOrNull()
                                ?.let { it.paisagem.ifBlank { it.poster } }
                                .orEmpty()
                        }.getOrDefault("")
                    }
                }
            }.awaitAll()
        }
        val porId = base.filter { it.imagem.isBlank() }.map { it.id }.zip(posters).toMap()
        base.map { genero -> genero.copy(imagem = genero.imagem.ifBlank { porId[genero.id].orEmpty() }) }
    }

    /** Arte da categoria no formato do crunchyroll-rs/Crawlora; null quando não há. */
    private fun arteDaCategoria(item: JSONObject): String? =
        primeiraImagem(item, "background", LargurasImagem.CARTAO)
            ?: primeiraImagem(item, "thumbnail", LargurasImagem.CARTAO)
            ?: primeiraImagem(item, "low", LargurasImagem.CARTAO)
            // Formato inesperado (ex.: images como lista de {type, source}): procura qualquer arte.
            ?: procurarImagem(item.optJSONObject("images"))

    override suspend fun animesDoGenero(id: String): List<Anime> =
        browse("sort_by=popularity&categories=${id.codificar()}", 24)

    override suspend fun relacionados(animeId: String, generoFallbackId: String): List<Anime> {
        return try {
            val json = jsonSeguro(
                cliente.getPrincipal(
                    "/content/v2/discover/${conta()}/similar_to/${animeId.codificar()}?n=24&start=0&locale=${locale.codificar()}",
                ),
            )
            val similares = (json.optJSONArray("data") ?: JSONArray()).paraAnimes()
                .filter { it.id != animeId }
            if (similares.isNotEmpty()) similares
            else if (generoFallbackId.isBlank()) emptyList()
            else animesDoGenero(generoFallbackId).filter { it.id != animeId }
        } catch (falha: kotlinx.coroutines.CancellationException) {
            throw falha
        } catch (falha: ErroDados) {
            if (falha.codigo == CodigoErro.SESSAO || falha.codigo == CodigoErro.LIMITE || falha.status == 429) throw falha
            if (generoFallbackId.isBlank()) emptyList() else animesDoGenero(generoFallbackId).filter { it.id != animeId }
        } catch (_: Exception) {
            if (generoFallbackId.isBlank()) emptyList() else animesDoGenero(generoFallbackId).filter { it.id != animeId }
        }
    }

    override suspend fun minhaLista(): List<Anime> = comCache("minhaLista", { versaoDaMinhaLista.get() }) { animesDeItens(itensDaWatchlist()) }

    /** Uma escrita por anime de cada vez: duas marcas rápidas não leem o mesmo estado velho. */
    private val trancasDaMinhaLista = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /**
     * Decide pela INTENÇÃO e confere o servidor na hora (sem cache): já estar como se quer é sucesso
     * e não envia nada; 404 ao remover e 409 ao adicionar (já estava) também. O cache da Minha lista
     * é invalidado antes e depois, mesmo com erro.
     */
    private val versaoDaMinhaLista = java.util.concurrent.atomic.AtomicInteger()

    private fun invalidarMinhaLista() {
        versaoDaMinhaLista.incrementAndGet()
        invalidar("minhaLista")
    }

    private suspend fun escreverNaMinhaLista(animeId: String, quero: Boolean?) {
        val identidade = identidadeDeEscrita()
        trancasDaMinhaLista.getOrPut(animeId) { Mutex() }.withLock {
            exigirIdentidade(identidade) // a espera da trava pode ter atravessado uma troca de perfil
            invalidarMinhaLista()
            try {
                val estaNa = estaNaWatchlist(animeId)
                val adicionar = quero ?: !estaNa
                if (estaNa == adicionar) return@withLock
                try {
                    if (adicionar) {
                        cliente.post(
                            "$base/content/v2/${contaDaEscrita(identidade)}/watchlist",
                            JSONObject().put("content_id", animeId).toString(),
                        )
                    } else {
                        cliente.delete("$base/content/v2/${contaDaEscrita(identidade)}/watchlist/${animeId.codificar()}")
                    }
                } catch (erro: ErroDados) {
                    val jaEstaComoQueria = if (adicionar) erro.status == 409 else erro.status == 404
                    if (!jaEstaComoQueria) throw erro
                }
            } finally {
                invalidarMinhaLista()
            }
        }
    }

    override suspend fun alternarMinhaLista(animeId: String) = escreverNaMinhaLista(animeId, null)

    override suspend fun adicionarNaMinhaLista(animeId: String) = escreverNaMinhaLista(animeId, true)

    override suspend fun removerDaMinhaLista(animeId: String) = escreverNaMinhaLista(animeId, false)

    private val versaoDoHistorico = java.util.concurrent.atomic.AtomicInteger()

    /** Rastreamento por (identidade, versão) para deduplicar e guardar fim/repetição do histórico de episódios. */
    private class EstadoHistoricoEpisodios(val chave: String) {
        val vistosPorPagina = java.util.concurrent.ConcurrentHashMap<Int, List<String>>()
        @Volatile var totalConhecido: Int = -1
    }

    @Volatile
    private var estadoHistoricoEpisodios = EstadoHistoricoEpisodios("")

    private fun estadoHistoricoAtual(identidade: String, versao: Int): EstadoHistoricoEpisodios {
        val chave = "$identidade:$versao"
        val atual = estadoHistoricoEpisodios
        if (atual.chave == chave) return atual
        return EstadoHistoricoEpisodios(chave).also { estadoHistoricoEpisodios = it }
    }

    override suspend fun historico(pagina: Int): List<Anime> = animesDeItens(paginaDoHistorico(pagina))

    override suspend fun historicoEpisodios(pagina: Int): List<ItemHistoricoEpisodio> {
        val numero = pagina.coerceAtLeast(1)
        val versao = versaoDoHistorico.get()
        return comCache("historicoEpisodios:$versao:$numero") {
            val identidade = identidadeDaSessao()
            val estado = estadoHistoricoAtual(identidade, versao)
            if (numero > 1 && estado.totalConhecido in 0..((numero - 1) * tamanhoPagina)) {
                return@comCache emptyList()
            }
            val (itens, total) = paginaDoHistoricoComTotal(numero)
            if (total >= 0) estado.totalConhecido = total
            if (itens.isEmpty()) return@comCache emptyList()
            val vistosAntes = estado.vistosPorPagina.entries
                .filter { it.key < numero }
                .flatMapTo(mutableSetOf()) { it.value }
            val vistosNaPagina = mutableSetOf<String>()
            val entradas = itens.mapNotNull { item ->
                val painel = item.optJSONObject("panel") ?: item
                val episodioId = painel.optString("id").ifBlank { item.optString("id") }
                val serieId = idDaSerie(item)
                if (episodioId.isBlank() || serieId.isBlank()) return@mapNotNull null
                if (!vistosNaPagina.add(episodioId) || episodioId in vistosAntes) return@mapNotNull null
                registrarConhecida(serieId, episodioId, identidade)
                Triple(item, painel, serieId)
            }
            estado.vistosPorPagina[numero] = vistosNaPagina.toList()
            if (entradas.isEmpty()) return@comCache emptyList()
            val completos = animesPorId(entradas.map { it.third }.distinct())
            entradas.mapNotNull { (item, painel, serieId) ->
                val base = completos[serieId] ?: animeDoPainel(painel) ?: return@mapNotNull null
                val anime = comSeloGuardado(base, identidade)
                val episodio = episodioDoHistorico(item, painel, serieId)
                ItemHistoricoEpisodio(anime = anime, episodio = episodio, vistoEm = episodio.vistoEm)
            }
        }
    }

    private fun episodioDoHistorico(item: JSONObject, painel: JSONObject, serieId: String): Episodio {
        val meta = painel.optJSONObject("episode_metadata") ?: JSONObject()
        val episodioId = painel.optString("id").ifBlank { item.optString("id") }
        val duracaoSeg = duracaoDoEpisodio(meta, painel)
        val playhead = item.optLong("playhead", 0).toInt().coerceAtLeast(0)
        val progressoSeg = if (duracaoSeg > 0) playhead.coerceAtMost(duracaoSeg) else playhead
        val terminado = item.optBoolean("fully_watched") || (duracaoSeg > 0 && playhead >= duracaoSeg)
        val numero = meta.optInt("episode_number", 0).takeIf { it > 0 }
            ?: meta.optInt("sequence_number", 0).takeIf { it > 0 }
            ?: painel.optInt("episode_number", 0).takeIf { it > 0 } ?: 0
        val vistoEm = item.optString("date_played")
            .ifBlank { item.optString("last_modified") }
            .takeIf { it.isNotBlank() }
        return Episodio(
            id = episodioId,
            animeId = serieId,
            temporada = temporadaNormalizada(serieId, meta, painel),
            numero = numero,
            titulo = painel.optString("title").ifBlank { if (numero > 0) "Episódio $numero" else "Especial" },
            duracaoSeg = duracaoSeg,
            miniatura = primeiraImagem(painel, "thumbnail", LargurasImagem.CARTAO)
                ?: primeiraImagem(item, "thumbnail", LargurasImagem.CARTAO) ?: "",
            progressoSeg = progressoSeg,
            sinopse = painel.optString("description").takeIf { it.isNotBlank() }?.let(::limparHtml),
            lancamento = meta.optString("episode_air_date").takeIf { it.length >= 10 }?.take(10),
            vistoEm = vistoEm,
            terminado = terminado,
        )
    }

    // ---------------------------------------------------------------- listas da conta

    /** Duração do episódio: o `duration_ms` real vem no `episode_metadata` do painel
     * (mesmo campo que a extensão lê); o painel direto fica como reserva.
     */
    private fun duracaoDoEpisodio(meta: JSONObject, painel: JSONObject): Int {
        val ms = meta.optLong("duration_ms", 0L).takeIf { it > 0 }
            ?: painel.optLong("duration_ms", 0L)
        return (ms / 1000).toInt().coerceAtLeast(0)
    }

    /**
     * Próximo episódio da mesma série via up_next; null quando não há, quando repete o
     * atual ou quando o up_next aponta outra série (não cola episódio errado).
     */
    private suspend fun proximoDoUpNext(episodioId: String, serieId: String): Episodio? {
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/discover/up_next/${episodioId.codificar()}?locale=${locale.codificar()}"),
        )
        val bruto = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data") ?: return null
        val painel = bruto.optJSONObject("panel") ?: bruto
        val meta = painel.optJSONObject("episode_metadata") ?: JSONObject()
        val id = bruto.optString("id").ifBlank { painel.optString("id") }
        if (id.isBlank() || id == episodioId) return null
        val serieDoUpNext = meta.optString("series_id")
            .ifBlank { painel.optString("series_id") }
            .ifBlank { bruto.optString("series_id") }
            .ifBlank { bruto.optString("parent_id") }
        if (serieDoUpNext != serieId) return null
        val numero = meta.optInt("episode_number", painel.optInt("episode_number", 1))
        val duracaoMs = meta.optLong("duration_ms", 0L).takeIf { it > 0 }
            ?: painel.optLong("duration_ms", 0L)
        return Episodio(
            id = id,
            animeId = serieId,
            temporada = temporadaNormalizada(serieId, meta, painel),
            numero = numero,
            titulo = painel.optString("title").ifBlank { "Episódio $numero" },
            duracaoSeg = (duracaoMs / 1000).toInt(),
            miniatura = primeiraImagem(painel, "thumbnail", LargurasImagem.CARTAO) ?: primeiraImagem(bruto, "thumbnail", LargurasImagem.CARTAO) ?: "",
        )
    }

    /** Uma página da watchlist: itens e o total informado (-1 quando a API não manda). */
    private suspend fun paginaDaWatchlist(inicio: Int): Pair<JSONArray, Int> {
        val json = jsonSeguro(
            cliente.getPrincipal(
                "/content/v2/discover/${conta()}/watchlist?n=$tamanhoPagina&start=$inicio&order=desc&locale=${locale.codificar()}",
            ),
        )
        return (json.optJSONArray("data") ?: JSONArray()) to json.optInt("total", -1)
    }

    /**
     * Itens crus da watchlist, paginando por `n`/`start` até acabar (teto de [MAX_PAGINAS_LISTAS]).
     * O item pode ser o episódio em andamento, não a série.
     */
    private suspend fun itensDaWatchlist(): List<JSONObject> {
        val itens = mutableListOf<JSONObject>()
        val vistos = mutableSetOf<String>()
        var inicio = 0
        repeat(MAX_PAGINAS_LISTAS) {
            val (pagina, total) = paginaDaWatchlist(inicio)
            var novos = 0
            for (indice in 0 until pagina.length()) {
                val item = pagina.optJSONObject(indice) ?: continue
                val chave = (item.optJSONObject("panel") ?: item).optString("id")
                if (chave.isNotBlank() && !vistos.add(chave)) continue
                itens += item
                novos++
            }
            if (pagina.length() < tamanhoPagina) return itens
            inicio += pagina.length()
            if (total in 0..inicio) return itens
            // Página repetida (API ignorando start): para em vez de repetir até o teto.
            if (novos == 0) return itens
        }
        return itens
    }

    /** Se o anime está na watchlist, parando na página que o tem (sem baixar o resto). */
    private suspend fun estaNaWatchlist(animeId: String): Boolean {
        var inicio = 0
        repeat(MAX_PAGINAS_LISTAS) {
            val (pagina, total) = paginaDaWatchlist(inicio)
            for (indice in 0 until pagina.length()) {
                val item = pagina.optJSONObject(indice) ?: continue
                if (idDaSerie(item) == animeId) return true
            }
            if (pagina.length() < tamanhoPagina) return false
            inicio += pagina.length()
            if (total in 0..inicio) return false
        }
        return false
    }

    /**
     * Uma página do histórico, do mais recente para o mais antigo.
     * `page_size` por página e `page` a partir de 1 (a API recusa `page=0`).
     * A tela pede a próxima ao rolar: nada é baixado de uma vez.
     */
    private data class PaginaHistorico(val itens: List<JSONObject>, val total: Int)

    private suspend fun paginaDoHistoricoComTotal(pagina: Int): PaginaHistorico {
        val numero = pagina.coerceAtLeast(1)
        val json = jsonSeguro(
            cliente.getPrincipal(
                "/content/v2/${conta()}/watch-history?page_size=$tamanhoPagina&page=$numero&locale=${locale.codificar()}",
            ),
        )
        val lista = json.optJSONArray("data") ?: JSONArray()
        val itens = (0 until lista.length()).mapNotNull { lista.optJSONObject(it) }
        return PaginaHistorico(itens, json.optInt("total", -1))
    }

    private suspend fun paginaDoHistorico(pagina: Int): List<JSONObject> =
        paginaDoHistoricoComTotal(pagina).itens

    /**
     * Um anime por série dos itens (watchlist/histórico). O painel costuma ser o episódio
     * em andamento: a chave é o `series_id` e a série completa vem em lote pelo
     * [animesPorId]; sem ela, o painel vira o reserva (com a miniatura no lugar do pôster).
     */
    private suspend fun animesDeItens(itens: List<JSONObject>): List<Anime> {
        val identidade = identidadeDaSessao()
        // Um item por série, montado uma vez: a busca do reserva não é O(N²).
        val porSerie = LinkedHashMap<String, JSONObject>()
        for (item in itens) {
            val id = idDaSerie(item)
            if (id.isNotBlank()) porSerie.putIfAbsent(id, item)
        }
        if (porSerie.isEmpty()) return emptyList()
        val completos = animesPorId(porSerie.keys.toList())
        return porSerie.keys.mapNotNull { id ->
            val completo = completos[id]
            val painel = porSerie[id]?.let { it.optJSONObject("panel") ?: it }
            val reserva = painel?.let(::animeDoPainel)
            val anime = when {
                completo == null -> reserva
                completo.poster.isNotBlank() || completo.paisagem.isNotBlank() -> completo
                // Falta imagem: herda só ela, sem perder título, ano e gêneros dos objetos.
                reserva != null -> completo.copy(
                    poster = reserva.poster.ifBlank { completo.poster },
                    paisagem = reserva.paisagem.ifBlank { completo.paisagem },
                )
                else -> completo
            }
            // Sem chamada extra: o dado vem do próprio item da lista (ou de cache já confirmado).
            consumirAlteracoesDaSerie(id, identidade)
            val item = porSerie.getValue(id)
            val doItem = vistoDoItem(item, anime)
            if (doItem != null) gravarCache("visto:$id", ResultadoVisto(doItem), identidade = identidade)
            val visto = doItem ?: seloDoCacheSemRede(id, identidade)?.visto
            if (visto != null) anime?.copy(visto = visto) else anime
        }.also {
            // Estas séries estão no histórico ou na Minha lista: só elas podem ter o selo.
            var deEpisodio = 0
            var serieCompleta = 0
            var comSimulcast = 0
            porSerie.forEach { (id, item) ->
                val painel = item.optJSONObject("panel") ?: item
                val episodio = painel.has("episode_metadata")
                if (episodio) deEpisodio++
                if (!episodio && item.optBoolean("fully_watched", false)) serieCompleta++
                if (painel.optJSONObject("series_metadata")?.has("is_simulcast") == true) comSimulcast++
                registrarConhecida(id, if (episodio) painel.optString("id") else "", identidade)
            }
            // Para conferir na TV (sem ids nem corpo): se a lista traz painel de série, fully_watched e is_simulcast.
            runCatching {
                android.util.Log.i(
                    "KrunchyTV",
                    "selo lista series=${porSerie.size} painelEpisodio=$deEpisodio painelSerieFullyWatched=$serieCompleta " +
                        "comIsSimulcast=$comSimulcast comSelo=${it.count { anime -> anime.visto != null }}",
                )
            }
        }
    }

    /**
     * Selo que o próprio item da lista garante. O `fully_watched` vale para o que o painel é:
     * num painel de episódio (a watchlist costuma trazer o episódio em andamento) é do episódio,
     * não da série. Painel de série com fully_watched: COMPLETO se a série não está em
     * lançamento, EM_DIA se está; sem `is_simulcast` na resposta, desconhecido (null).
     */
    private fun vistoDoItem(item: JSONObject, anime: Anime?): Visto? {
        val painel = item.optJSONObject("panel") ?: item
        if (painel.has("episode_metadata")) return null
        if (!item.optBoolean("fully_watched", false)) return null
        val serie = painel.optJSONObject("series_metadata") ?: return null
        if (!serie.has("is_simulcast")) return null
        return if (serie.optBoolean("is_simulcast")) Visto.EM_DIA else Visto.COMPLETO
    }

    /** Id da série de um item de lista: série direta, episódio em andamento ou `parent_id`. */
    private fun idDaSerie(item: JSONObject): String {
        val painel = item.optJSONObject("panel") ?: item
        val meta = painel.optJSONObject("episode_metadata")
        val direto = meta?.optString("series_id").orEmpty()
            .ifBlank { item.optString("parent_id") }
            .ifBlank { painel.optString("series_id") }
        if (direto.isNotBlank()) return direto
        // Episódio sem serieId não vira série (abriria 404); painel de série usa o próprio id.
        return if (meta == null) painel.optString("id") else ""
    }

    /** No máximo 3 lotes de objetos por vez, para não tomar 429 da API. */
    private val limiteDeObjetos = Semaphore(3)

    /**
     * Séries completas por id, em lotes de 50 (limite do endpoint de objetos),
     * com no máximo [limiteDeObjetos] pedidos ao mesmo tempo.
     * Falha de um lote não derruba os outros; quem chamou decide o reserva.
     */
    private suspend fun animesPorId(ids: List<String>): Map<String, Anime> = coroutineScope {
        ids.distinct().chunked(50).map { lote ->
            async {
                limiteDeObjetos.withPermit {
                    runCatchingSemCancelamento {
                        val json = jsonSeguro(
                            cliente.getPrincipal(
                                "/content/v2/cms/${conta()}/objects/${lote.joinToString(",") { it.codificar() }}?locale=${locale.codificar()}",
                            ),
                        )
                        val dados = json.optJSONArray("data") ?: JSONArray()
                        (0 until dados.length()).mapNotNull { indice ->
                            dados.optJSONObject(indice)?.let(::animeDe)?.takeIf { it.id.isNotBlank() }
                        }
                    }.getOrElse { erro ->
                        // Sessão e limite não podem virar "sem imagem": a tela precisa saber.
                        val dadosErro = erro as? ErroDados
                        if (dadosErro?.codigo == CodigoErro.SESSAO || dadosErro?.codigo == CodigoErro.LIMITE ||
                            dadosErro?.status == 429
                        ) {
                            throw erro
                        }
                        emptyList()
                    }
                }
            }
        }.awaitAll().flatten().associateBy { it.id }
    }

    /** Sobe a cada escrita em lista: uma leitura que começou antes de uma escrita não vai para o cache. */
    private val versaoDasListas = java.util.concurrent.atomic.AtomicInteger()

    /** No máximo 2 Crunchylistas lidas ao mesmo tempo (cada uma pode ter várias páginas). */
    private val limiteDeListas = Semaphore(2)

    /** Índice anime -> ids das listas: vale 5x o cache curto, porque a página do anime o consulta a cada abertura. */
    private class IndiceDeListas(val fileiras: List<Fileira>, val porAnime: Map<String, List<String>>)

    /**
     * Lê TODAS as páginas de cada lista, 2 listas por vez. Um 429 (ou sessão vencida) cancela as outras
     * leituras e sobe, sem devolver parcial nem guardar nada. O resultado alimenta o índice de [listasDoAnime].
     */
    private suspend fun indiceDeListas(chave: String): IndiceDeListas {
        val identidade = identidadeDaSessao()
        lerCache<IndiceDeListas>(chave, identidade)?.let { return it }
        val versao = versaoDasListas.get()
        val listas = jsonSeguro(cliente.getPrincipal("/content/v2/${conta()}/custom-lists?locale=${locale.codificar()}"))
            .optJSONArray("data") ?: JSONArray()
        val fileiras = coroutineScope {
            (0 until listas.length()).mapNotNull { indice ->
                val lista = listas.optJSONObject(indice) ?: return@mapNotNull null
                val id = lista.optString("list_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                async {
                    limiteDeListas.withPermit {
                        Fileira(id, lista.optString("title"), JSONArray(maisRecentesPrimeiro(lerItensDaLista(id))).paraAnimes())
                    }
                }
            }.awaitAll()
        }.distinctBy { it.id }
        val porAnime = HashMap<String, MutableList<String>>()
        fileiras.forEach { f -> f.animes.forEach { porAnime.getOrPut(it.id) { mutableListOf() }.add(f.id) } }
        val indice = IndiceDeListas(fileiras, porAnime)
        if (versao == versaoDasListas.get()) {
            gravarCache("indiceListas", indice, multiplo = 5, identidade = identidade)
            gravarCache("crunchylistas", indice, multiplo = 1, identidade = identidade)
        }
        return indice
    }

    /** A tela de listas vê mudanças de outros aparelhos em 1 min; a página do anime, em 5. */
    override suspend fun crunchylistas(): List<Fileira> = indiceDeListas("crunchylistas").fileiras

    override suspend fun listasDoAnime(animeId: String): List<String> = indiceDeListas("indiceListas").porAnime[animeId].orEmpty()

    override suspend fun anime(id: String): Anime {
        assegurarCacheDubladosCarregado()
        val identidade = identidadeDaSessao()
        val base = animeComContagem(id, null)
        val resultado = resultadoDublagemAtual(id)
        if (resultado == null) {
            escopoDeVerificacaoDublados.launch { verificarDublagemDaSerie(id, prioritaria = true) }
        }
        val comDublagem = resultado?.let { aplicarResultadoDublagem(base, it) } ?: base
        return comSeloGuardado(comDublagem, identidade)
    }

    private suspend fun animeComContagem(id: String, aoPedir: (() -> Unit)?): Anime {
        val identidade = identidadeDaSessao()
        val base = comCache("anime:$id") {
            aoPedir?.invoke()
            val json = jsonSeguro(cliente.getPrincipal("/content/v2/cms/series/${id.codificar()}?locale=${locale.codificar()}"))
            val item = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data")
            item?.let(::animeDe) ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        }
        return comSeloGuardado(base, identidade)
    }

    /** Episódio com o áudio da versão da temporada, para escolher na dedupe. */
    private data class EpisodioFonte(
        val audio: String,
        val episodio: Episodio,
        /** Outras dublagens do mesmo episódio (`versions[]`), cada uma com o seu id. */
        val versoes: List<Versao> = emptyList(),
        /** Locale declarado no próprio episódio, sem herdar o da temporada. */
        val audioDeclarado: String = "",
        /** Número explicitamente presente; permite contar o episódio 0 sem contar ausências como 0. */
        val numeroDeclarado: Boolean = false,
    ) {
        /** Flag de `versions[]`; sem `versions[]` (temporada própria por áudio), o japonês. */
        val original: Boolean
            get() = versoes.firstOrNull { it.id == episodio.id }?.original
                ?: audio.equals("ja-JP", ignoreCase = true)
    }

    private data class Versao(val id: String, val audio: String, val original: Boolean)

    /** Especial sem número não colapsa com outro especial. */
    private fun chaveDe(grupo: String, episodio: Episodio): String =
        if (episodio.numero > 0) "${episodio.temporada}:${episodio.numero}" else "id:$grupo"

    private fun versoesDoEpisodio(item: JSONObject): List<Versao> {
        val lista = item.optJSONArray("versions") ?: return emptyList()
        return (0 until lista.length()).mapNotNull { lista.optJSONObject(it) }.mapNotNull { v ->
            val id = v.optString("guid")
            val audio = v.optString("audio_locale")
            if (id.isBlank() || audio.isBlank()) null else Versao(id, audio, v.optBoolean("original"))
        }
    }

    /** Temporada como a API lista: uma por áudio quando a série separa as dublagens. */
    private data class TemporadaApi(
        val id: String,
        /** Número exibido (season_display_number, ou season_number); o mesmo que [Episodio.temporada]. */
        val numero: Int,
        val numeroApi: Int,
        val numeroApiDeclarado: Boolean,
        val tiposConteudo: List<String>,
        val tipoConteudoDeclarado: Boolean,
        val audio: String,
        val audios: List<String>,
        val titulo: String,
        val total: Int,
    )

    /** No máximo 3 temporadas baixando episódios ao mesmo tempo, para não tomar 429. */
    private val limiteDeTemporadas = Semaphore(3)

    /** A estrutura de temporada (sem progresso) vale 10x o cache curto; o progresso nunca é guardado. */
    private val multiploEstrutura = 10

    @Suppress("UNCHECKED_CAST")
    private fun <T> lerCache(chave: String, identidade: String = identidadeDaSessao()): T? {
        if (validadeCacheMs <= 0) return null
        val guardado = cache["$identidade:$chave"] ?: return null
        return if (relogio() < guardado.expiraEm) guardado.valor as T else null
    }

    /**
     * [identidade] é a do INÍCIO do fluxo: se perfil ou conta trocou com a requisição em voo,
     * a resposta do perfil anterior é descartada em vez de ir para a chave do novo.
     */
    private fun gravarCache(chave: String, valor: Any, multiplo: Int = multiploEstrutura, identidade: String = identidadeDaSessao()) {
        if (validadeCacheMs <= 0) return
        if (identidade != identidadeDaSessao()) return
        cache["$identidade:$chave"] = EntradaCache(valor, relogio() + validadeCacheMs * multiplo)
    }

    /** Uma chamada: as temporadas da série, sem episódios. */
    private suspend fun lerTemporadasApi(animeId: String, aoPedir: (() -> Unit)? = null): List<TemporadaApi> {
        aoPedir?.invoke()
        val dados = jsonSeguro(
            cliente.getPrincipal("/content/v2/cms/series/${animeId.codificar()}/seasons?page_size=100&locale=${locale.codificar()}"),
        ).optJSONArray("data") ?: JSONArray()
        return (0 until dados.length()).mapNotNull { dados.optJSONObject(it) }.mapNotNull { t ->
            val id = t.optString("id")
            if (id.isBlank()) return@mapNotNull null
            val numeroApiDeclarado = t.has("season_number")
            val numeroApi = t.optInt("season_number", 1)
            val camposTipo = listOf("content_type", "season_type", "type")
            val tiposConteudo = camposTipo.mapNotNull { campo ->
                t.optString(campo).takeIf { it.isNotBlank() }?.lowercase()
            }
            val audios = (textos(t, "audio_locales") + audiosDeVersoes(t)).distinct()
            TemporadaApi(
                id = id,
                numero = t.optInt("season_display_number", 0).takeIf { it > 0 } ?: numeroApi,
                numeroApi = numeroApi,
                numeroApiDeclarado = numeroApiDeclarado,
                tiposConteudo = tiposConteudo,
                tipoConteudoDeclarado = camposTipo.any(t::has),
                audio = t.optString("audio_locale"),
                audios = audios,
                titulo = t.optString("title"),
                total = t.optInt("number_of_episodes", 0),
            )
        }
    }

    private fun audiosDeVersoes(temporada: JSONObject): List<String> {
        val versoes = temporada.optJSONArray("versions") ?: return emptyList()
        return (0 until versoes.length()).mapNotNull { indice ->
            versoes.optJSONObject(indice)?.optString("audio_locale")?.takeIf { it.isNotBlank() }
        }
    }

    private suspend fun temporadasApi(animeId: String, aoPedir: (() -> Unit)? = null): List<TemporadaApi> {
        val identidade = identidadeDaSessao()
        val chave = "temporadasApi:$animeId"
        val trava = trancasTemporadasApi.computeIfAbsent("$identidade:$animeId") { Mutex() }
        return trava.withLock {
            lerCache<List<TemporadaApi>>(chave, identidade)?.let { return@withLock it }
            lerTemporadasApi(animeId, aoPedir).also {
                if (it.isNotEmpty()) gravarCache(chave, it, identidade = identidade)
            }
        }
    }

    /** Todas as páginas de episódios de uma temporada da API. */
    private suspend fun fontesDaTemporadaApi(
        animeId: String,
        temporada: TemporadaApi,
        aoPedir: (() -> Unit)? = null,
    ): List<EpisodioFonte> =
        limiteDeTemporadas.withPermit {
            val lista = mutableListOf<EpisodioFonte>()
            var inicio = 0
            var total = Int.MAX_VALUE
            while (inicio < total) {
                aoPedir?.invoke()
                val json = jsonSeguro(
                    cliente.getPrincipal(
                        "/content/v2/cms/seasons/${temporada.id.codificar()}/episodes" +
                            "?page_size=$tamanhoPagina&start=$inicio&locale=${locale.codificar()}",
                    ),
                )
                val itens = json.optJSONArray("data") ?: JSONArray()
                total = json.optInt("total", inicio + itens.length())
                for (indiceEp in 0 until itens.length()) {
                    val item = itens.optJSONObject(indiceEp) ?: continue
                    // O número da temporada é o da lista (o mesmo de temporadas()), não o do item.
                    val episodio = episodioDe(item, animeId, temporada.numeroApi).copy(temporada = temporada.numero)
                    if (episodio.id.isBlank()) continue
                    lista += EpisodioFonte(
                        item.optString("audio_locale").ifBlank { temporada.audio },
                        episodio,
                        versoesDoEpisodio(item),
                        item.optString("audio_locale"),
                        item.has("episode_number") || item.has("sequence_number"),
                    )
                }
                if (itens.length() == 0) break
                inicio += itens.length()
            }
            lista
        }

    /**
     * Episódios (sem progresso) das temporadas da API de um grupo. Falha de uma não derruba as
     * outras; só falha de todas propaga. Só o resultado completo entra no cache.
     */
    private suspend fun fontesDe(
        animeId: String,
        grupo: List<TemporadaApi>,
        chaveCache: String? = null,
        aoPedir: (() -> Unit)? = null,
    ): Leitura {
        val identidade = identidadeDaSessao()
        chaveCache?.let { chave -> lerCache<List<EpisodioFonte>>(chave, identidade)?.let { return Leitura(it, true) } }
        val resultados = coroutineScope {
            grupo.map { t -> async { runCatchingSemCancelamento { fontesDaTemporadaApi(animeId, t, aoPedir) } } }.awaitAll()
        }
        val fontes = resultados.flatMap { it.getOrDefault(emptyList()) }
        val falhas = resultados.mapNotNull { it.exceptionOrNull() }
        // Sessão vencida e limite (429) valem para a série toda: não escondem atrás de outra temporada que deu certo.
        falhas.firstOrNull { e ->
            e is OrcamentoEsgotado ||
                (e as? ErroDados)?.let { it.codigo == CodigoErro.SESSAO || it.codigo == CodigoErro.LIMITE || it.status == 429 } == true
        }?.let { throw it }
        val falha = falhas.firstOrNull()
        if (falha != null && fontes.isEmpty()) throw falha
        if (falha == null && chaveCache != null && fontes.isNotEmpty()) gravarCache(chaveCache, fontes, identidade = identidade)
        return Leitura(fontes, falha == null)
    }

    /** [completa] = nenhuma temporada da API falhou: só então a lista vale como "tudo". */
    private data class Leitura(val fontes: List<EpisodioFonte>, val completa: Boolean)

    private suspend fun fontesDaTemporada(
        animeId: String,
        numero: Int,
        aoPedir: (() -> Unit)? = null,
    ): Leitura {
        val grupo = temporadasApi(animeId, aoPedir).filter { it.numero == numero }
        if (grupo.isEmpty()) return Leitura(emptyList(), true)
        return fontesDe(animeId, grupo, "fontes:$animeId:$numero", aoPedir)
    }

    /** Tudo de uma vez (caminho antigo, sem cache). Prefira [temporadas] + [episodiosDaTemporada]. */
    override suspend fun episodios(animeId: String): List<Episodio> {
        val identidade = identidadeDaSessao()
        val temporadas = lerTemporadasApi(animeId)
        val leitura = fontesDe(animeId, temporadas)
        val lista = montar(leitura.fontes)
        if (leitura.completa) registrarProgresso(animeId, temporadas.map { it.numero }.toSet(), lista, identidade = identidade)
        return lista
    }

    override suspend fun temporadas(animeId: String): List<Temporada> =
        temporadasApi(animeId).groupBy { it.numero }.toSortedMap().map { (numero, grupo) ->
            Temporada(
                numero = numero,
                // Dublagem em temporada própria vem com sufixo "(English Dub)": a tela mostra só o nome.
                titulo = limparTituloTemporada(
                    grupo.firstNotNullOfOrNull { it.titulo.takeIf(String::isNotBlank) }.orEmpty(),
                    "Temporada $numero",
                ),
                episodios = grupo.maxOf { it.total },
            )
        }

    override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
        val identidade = identidadeDaSessao()
        val leitura = fontesDaTemporada(animeId, temporada)
        val lista = montar(leitura.fontes)
        if (leitura.completa) {
            registrarProgresso(animeId, temporadasApi(animeId).map { it.numero }.toSet(), lista, temporada, identidade)
        }
        return lista
    }

    /** Temporada que a API informa num painel de episódio (mesma regra de [episodioDe]). */
    private fun temporadaDoPainel(meta: JSONObject, painel: JSONObject): Int =
        meta.optInt("season_display_number", 0).takeIf { it > 0 }
            ?: meta.optInt("season_number", painel.optInt("season_number", 1))

    /**
     * Mesma fonte das telas: o número da temporada na lista normalizada da série (season_id do painel),
     * lida só do cache, sem chamada extra. Sem a lista em cache (série ainda não aberta), cai na regra
     * do painel, que pode diferir quando a série separa dublagens ou renumera temporadas.
     */
    private fun temporadaNormalizada(animeId: String, meta: JSONObject, painel: JSONObject): Int {
        val seasonId = meta.optString("season_id").ifBlank { painel.optString("season_id") }
        val daLista = seasonId.takeIf { it.isNotBlank() }?.let { id ->
            lerCache<List<TemporadaApi>>("temporadasApi:$animeId")?.firstOrNull { it.id == id }?.numero
        }
        return daLista ?: temporadaDoPainel(meta, painel)
    }

    /**
     * Onde o perfil parou, em 1 chamada (a primeira página do histórico) ou 2 (quando o último
     * episódio acabou e o up_next diz o próximo). Série que não está nessa página: null.
     */
    override suspend fun retomada(animeId: String): Retomada? = runCatchingSemCancelamento {
        val item = paginaDoHistorico(1).firstOrNull { idDaSerie(it) == animeId } ?: return@runCatchingSemCancelamento null
        val painel = item.optJSONObject("panel") ?: return@runCatchingSemCancelamento null
        val meta = painel.optJSONObject("episode_metadata") ?: return@runCatchingSemCancelamento null
        val duracao = duracaoDoEpisodio(meta, painel)
        val terminado = item.optBoolean("fully_watched") ||
            (duracao > 0 && item.optLong("playhead", 0) >= duracao)
        val atual = Retomada(painel.optString("id"), temporadaNormalizada(animeId, meta, painel), meta.optInt("episode_number", 0), terminado)
        if (!terminado) return@runCatchingSemCancelamento atual
        val proximo = runCatchingSemCancelamento { proximoDoUpNext(atual.episodioId, animeId) }.getOrNull()
            ?: return@runCatchingSemCancelamento atual
        Retomada(proximo.id, proximo.temporada, proximo.numero, false)
    }.getOrNull() // dica opcional: qualquer falha vira "desconhecido"

    /**
     * Uma chamada por sessão (o resultado, já mascarado, fica 10 minutos em memória; o corpo
     * e o endereço inteiro não são guardados). Falha de rede ou resposta estranha = null:
     * é um enfeite da tela. O JSONException de propósito não vai como causa, porque a mensagem
     * dele traz o corpo inteiro, com o e-mail, e as causas acabam em log.
     */
    override suspend fun emailMascarado(): String? {
        val identidade = identidadeDaSessao()
        lerCache<String>("emailMascarado", identidade)?.let { return it }
        val mascarado = runCatchingSemCancelamento {
            val texto = cliente.getPrincipal("/accounts/v1/me/profile")
            val email = try {
                val raiz = JSONObject(texto)
                raiz.optString("email").ifBlank { raiz.optJSONObject("data")?.optString("email").orEmpty() }
            } catch (_: Exception) {
                ""
            }
            mascararEmail(email)
        }.getOrNull()
        if (mascarado != null) gravarCache("emailMascarado", mascarado, identidade = identidade)
        return mascarado
    }

    /** Pesquisas na Crunchyroll para casar obras do AniList: o teto de uma busca por clique. */
    private val maxCasamentos = 12
    private val limiteDeCasamentos = Semaphore(2)

    override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList): List<ResultadoAniList> {
        val chave = "anilist:$tipo:${normalizarParaComparar(texto)}"
        val identidade = identidadeDaSessao()
        lerCache<List<ResultadoAniList>>(chave, identidade)?.let { return it }
        val brutos = buscaAniList.buscar(texto, tipo)
        // Uma busca na Crunchyroll por título (no máximo 12, 2 ao mesmo tempo); 429 ou sessão
        // vencida param as seguintes, e o que não casou fica sem id (a tela não oferece abrir).
        val titulos = brutos.flatMap { it.obras }.map { it.titulo }.distinct().take(maxCasamentos)
        val parar = java.util.concurrent.atomic.AtomicBoolean(false)
        // null = não procurado (parou antes, ou a consulta falhou): a tela procura no clique, nunca diz "não existe".
        val candidatos = coroutineScope {
            titulos.map { titulo ->
                async {
                    limiteDeCasamentos.withPermit {
                        if (parar.get()) return@withPermit titulo to null
                        titulo to runCatchingSemCancelamento { buscar(titulo) }.getOrElse { erro ->
                            val dados = erro as? ErroDados
                            if (dados?.codigo == CodigoErro.LIMITE || dados?.codigo == CodigoErro.SESSAO || dados?.status == 429) {
                                parar.set(true)
                            }
                            null
                        }
                    }
                }
            }.awaitAll().toMap()
        }
        val resultados = brutos.map { bruto ->
            ResultadoAniList(
                nome = bruto.nome,
                imagem = bruto.imagem,
                animes = bruto.obras.map { obra ->
                    val anime = candidatos[obra.titulo]?.let { casarComCatalogo(obra.nomes, obra.ano, obra.formato, it) }
                    AnimeLigado(obra.titulo, obra.ano, anime?.id, obra.nomes, obra.formato, procurado = candidatos[obra.titulo] != null)
                },
            )
        }
        if (!parar.get()) gravarCache(chave, resultados, identidade = identidade)
        return resultados
    }

    /** Uma procura por clique de cada vez; depois de um 429 nada é enviado por alguns segundos. */
    private val procuraDeObra = Mutex()
    @Volatile
    private var procuraEsperaAte = 0L

    override suspend fun procurarObraAniList(obra: AnimeLigado): AnimeLigado = procuraDeObra.withLock {
        if (relogio() < procuraEsperaAte) throw ErroDados(CodigoErro.LIMITE, null, 429)
        val achados = try {
            buscar(obra.titulo)
        } catch (erro: ErroDados) {
            if (erro.codigo == CodigoErro.LIMITE || erro.status == 429) procuraEsperaAte = relogio() + 5_000
            throw erro
        }
        val anime = casarComCatalogo(obra.nomes.ifEmpty { listOf(obra.titulo) }, obra.ano, obra.formato, achados)
        obra.copy(animeId = anime?.id, procurado = true)
    }

    // ---------------------------------------------------------------- selo "visto"

    /** [confirmadoCom] = total de episódios da série quando o selo foi confirmado pelo progresso de todos eles. */
    private data class ResultadoVisto(val visto: Visto?, val confirmadoCom: Int? = null)

    /** Por temporada: todos os episódios numerados terminados? [todas] = números de temporada da série. */
    private data class ProgressoSerie(val todas: Set<Int>, val feitas: Map<Int, Boolean>)

    /** Séries do histórico/Minha lista da sessão atual, com o último episódio do histórico ("" = só a série). */
    private class Conhecidas(val identidade: String) {
        val ultimoEpisodio = java.util.concurrent.ConcurrentHashMap<String, String>()
    }

    @Volatile
    private var conhecidas = Conhecidas("")

    private fun conhecidasDaSessao(identidade: String = identidadeDaSessao()): Conhecidas {
        // Fluxo que começou na identidade anterior: escreve num descarte, nunca no conjunto do novo perfil.
        if (identidade != identidadeDaSessao()) return Conhecidas(identidade)
        if (conhecidas.identidade != identidade) conhecidas = Conhecidas(identidade)
        return conhecidas
    }

    private fun registrarConhecida(serieId: String, episodioId: String, identidade: String = identidadeDaSessao()) {
        if (serieId.isBlank()) return
        conhecidasDaSessao(identidade).ultimoEpisodio.merge(serieId, episodioId) { antigo, novo -> antigo.ifBlank { novo } }
    }

    /**
     * Aproveita o que o app já baixou: guarda, por temporada, se todos os episódios numerados
     * estão terminados. Leitura de progresso que falhou conta como não terminado.
     */
    private fun registrarProgresso(
        animeId: String,
        todas: Set<Int>,
        lista: List<Episodio>,
        soTemporada: Int? = null,
        identidade: String = identidadeDaSessao(),
        completoExplicito: Boolean? = null,
    ) {
        val numerados = lista.filter { it.numero > 0 }
        val novas = if (soTemporada != null) {
            mapOf(soTemporada to (completoExplicito ?: numerados.all { it.terminado }))
        } else {
            todas.associateWith { numero -> numerados.filter { it.temporada == numero }.all { it.terminado } }
        }
        val chave = "progresso:$animeId"
        val atual = lerCache<ProgressoSerie>(chave, identidade)
        gravarCache(chave, ProgressoSerie(todas, atual?.feitas.orEmpty() + novas), identidade = identidade)
    }

    private val limiteDeVisto = Semaphore(2)

    /** A confirmação pelo progresso lê todas as temporadas: uma série por vez. */
    private val confirmacaoDeVisto = Semaphore(1)

    /** Selo confirmado pelo progresso vale 6x mais (1 h): só cai se o total de episódios mudar. */
    private val multiploConfirmado = 60

    private suspend fun totalDeEpisodios(animeId: String, aoPedir: (() -> Unit)? = null): Int =
        temporadasApi(animeId, aoPedir).sumOf { it.total }

    /**
     * Selo guardado que ainda vale (null = não há ou precisa refazer). O confirmado pelo progresso
     * cai quando entra episódio novo (o total da série muda); sem poder conferir, não afirma nada.
     */
    private suspend fun seloGuardado(
        animeId: String,
        identidade: String,
        orcamento: OrcamentoSelo,
    ): ResultadoVisto? {
        val guardado = lerCache<ResultadoVisto>("visto:$animeId", identidade) ?: return null
        val confirmadoCom = guardado.confirmadoCom ?: return guardado
        // 429 e sessão vencida sobem (quem chamou pausa); outra falha só impede de afirmar.
        val atual = try {
            totalDeEpisodios(animeId, orcamento::contar)
        } catch (_: OrcamentoEsgotado) {
            return ResultadoVisto(null)
        } catch (erro: ErroDados) {
            if (erro.codigo == CodigoErro.LIMITE || erro.codigo == CodigoErro.SESSAO || erro.status == 429) throw erro
            null
        } catch (erro: Exception) {
            if (erro is kotlinx.coroutines.CancellationException) throw erro
            null
        }
        return when (atual) {
            confirmadoCom -> guardado
            null -> ResultadoVisto(null)
            else -> null
        }
    }

    private class OrcamentoEsgotado : RuntimeException()

    /** Janela de [MAX_PEDIDOS_VISTO]: pedidos de confirmação do selo feitos nesta hora, por identidade. */
    private class JanelaDePedidos(val identidade: String, val inicio: Long) {
        val pedidos = java.util.concurrent.atomic.AtomicInteger()
    }

    @Volatile
    private var janelaDePedidos = JanelaDePedidos("", 0L)

    private fun janelaAtual(identidade: String): JanelaDePedidos {
        var janela = janelaDePedidos
        if (janela.identidade != identidade || relogio() - janela.inicio >= 60 * 60_000L) {
            janela = JanelaDePedidos(identidade, relogio()).also { janelaDePedidos = it }
        }
        return janela
    }

    private inner class OrcamentoSelo(val identidade: String) {
        var nestaSerie = 0
        fun podePedir(): Boolean = janelaAtual(identidade).pedidos.get() < MAX_PEDIDOS_VISTO
        fun contar() {
            val janela = janelaAtual(identidade)
            while (true) {
                val atual = janela.pedidos.get()
                if (atual >= MAX_PEDIDOS_VISTO) throw OrcamentoEsgotado()
                if (janela.pedidos.compareAndSet(atual, atual + 1)) break
            }
            nestaSerie++
        }
    }

    private data class ResultadoConfirmacao(
        val completo: Boolean,
        val total: Int,
        val episodios: Int,
        val vistos: Int,
        val maisRecenteMs: Long?,
    )

    private fun dataLancamentoMs(lancamento: String?): Long? {
        if (lancamento.isNullOrBlank()) return null
        return runCatching {
            java.time.LocalDate.parse(lancamento.take(10))
                .atStartOfDay(java.time.ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli()
        }.getOrNull()
    }

    private fun ehFuturo(lancamento: String?, agoraMs: Long): Boolean {
        val ms = dataLancamentoMs(lancamento) ?: return false
        return ms > agoraMs
    }

    private fun estaTerminado(duracaoSeg: Int, p: Playhead?): Boolean =
        p != null && (p.terminado || (duracaoSeg > 0 && p.segundos >= duracaoSeg))

    /**
     * Confirma pelo progresso dos episódios começando pelos mais recentes (sai cedo no primeiro lote
     * com episódio não visto; consulta primeiro o áudio principal e só busca outras dublagens para
     * os episódios que faltarem). Episódio com data futura não conta como faltando.
     */
    private suspend fun confirmarPeloProgresso(
        animeId: String,
        identidade: String,
        orcamento: OrcamentoSelo,
    ): ResultadoConfirmacao? = confirmacaoDeVisto.withPermit {
        val temporadas = temporadasApi(animeId, orcamento::contar)
        val numeros = temporadas.map { it.numero }.distinct().sortedDescending()
        if (numeros.isEmpty()) return@withPermit null
        val agoraMs = relogio()
        var totalEps = 0
        var totalVistos = 0
        var maisRecenteMs: Long? = null
        val todasSet = numeros.toSet()

        for (numero in numeros) {
            val leitura = fontesDaTemporada(animeId, numero, orcamento::contar)
            if (!leitura.completa) return@withPermit null
            val lista = montar(leitura.fontes, lerProgresso = false)
            val lancados = lista.filter { it.numero > 0 && !ehFuturo(it.lancamento, agoraMs) }
                .sortedByDescending { it.numero }
            lancados.mapNotNull { dataLancamentoMs(it.lancamento) }.maxOrNull()?.let { data ->
                maisRecenteMs = maxOf(maisRecenteMs ?: Long.MIN_VALUE, data)
            }
            for (lote in lancados.chunked(50)) {
                val progPrincipal = playheads(lote.map { it.id }, propagarFalha = true, aoPedir = orcamento::contar)
                val faltantes = lote.filter { !estaTerminado(it.duracaoSeg, progPrincipal[it.id]) }
                val idsDubs = faltantes.flatMap { it.outrosIds }.distinct()
                val progDubs = if (idsDubs.isNotEmpty()) {
                    playheads(idsDubs, propagarFalha = true, aoPedir = orcamento::contar)
                } else {
                    emptyMap()
                }
                var vistosNoLote = 0
                for (ep in lote) {
                    val viu = estaTerminado(ep.duracaoSeg, progPrincipal[ep.id]) ||
                        ep.outrosIds.any { estaTerminado(ep.duracaoSeg, progDubs[it]) }
                    if (viu) vistosNoLote++
                }
                totalEps += lote.size
                totalVistos += vistosNoLote
                if (vistosNoLote < lote.size) {
                    registrarProgresso(animeId, todasSet, emptyList(), soTemporada = numero, completoExplicito = false, identidade = identidade)
                    return@withPermit ResultadoConfirmacao(false, 0, totalEps, totalVistos, maisRecenteMs)
                }
            }
            registrarProgresso(animeId, todasSet, emptyList(), soTemporada = numero, completoExplicito = true, identidade = identidade)
        }
        ResultadoConfirmacao(true, temporadas.sumOf { it.total }, totalEps, totalVistos, maisRecenteMs)
    }

    private val vistoPausadoAte = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val versaoSeloSerie = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()

    private fun versaoSeloDaSerie(animeId: String, identidade: String): Int =
        versaoSeloSerie.computeIfAbsent("$identidade:$animeId") { java.util.concurrent.atomic.AtomicInteger(0) }.get()

    private fun invalidarSeloDaSerie(animeId: String, identidade: String? = null) {
        if (identidade != null) {
            cache.remove("$identidade:visto:$animeId")
            cache.remove("$identidade:progresso:$animeId")
            versaoSeloSerie.computeIfAbsent("$identidade:$animeId") { java.util.concurrent.atomic.AtomicInteger(0) }.incrementAndGet()
        } else {
            invalidar("visto:$animeId")
            invalidar("progresso:$animeId")
            versaoSeloSerie.forEach { (chave, contador) ->
                if (chave.endsWith(":$animeId")) contador.incrementAndGet()
            }
        }
    }

    private fun consumirAlteracoesDaSerie(animeId: String, identidade: String) {
        val conjunto = sessao.seriesAlteradas[identidade] ?: return
        var alterou = conjunto.remove(animeId)
        val iter = conjunto.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            if (item.startsWith("ep:") && sessao.serieDoEpisodio[item.removePrefix("ep:")] == animeId) {
                iter.remove()
                alterou = true
            }
        }
        if (alterou) invalidarSeloDaSerie(animeId, identidade)
    }

    /**
     * Selo já guardado que pode ser respondido sem chamada de rede: ou não precisa conferir
     * o total de episódios (`confirmadoCom == null`), ou `temporadasApi` já está no cache com
     * o mesmo total.
     */
    private fun seloDoCacheSemRede(animeId: String, identidade: String): ResultadoVisto? {
        val guardado = lerCache<ResultadoVisto>("visto:$animeId", identidade) ?: return null
        val confirmadoCom = guardado.confirmadoCom ?: return guardado
        val temporadas = lerCache<List<TemporadaApi>>("temporadasApi:$animeId", identidade) ?: return null
        return if (temporadas.sumOf { it.total } == confirmadoCom) guardado else null
    }

    private fun comSeloGuardado(anime: Anime, identidade: String): Anime {
        consumirAlteracoesDaSerie(anime.id, identidade)
        if (anime.visto != null) return anime
        val visto = seloDoCacheSemRede(anime.id, identidade)?.visto ?: return anime
        return anime.copy(visto = visto)
    }

    /**
     * Selo da série. O guardado sem rede (inclusive o confirmado quando a lista de temporadas
     * já está no cache) sai direto, sem disputar o limite de 2 leituras; o restante respeita
     * a pausa de 60 s depois de um 429 e roda sob o limite de 2 leituras.
     */
    override suspend fun visto(animeId: String): Visto? {
        val identidade = identidadeDaSessao()
        val conhecida = conhecidasDaSessao(identidade).ultimoEpisodio[animeId] != null ||
            lerCache<ProgressoSerie>("progresso:$animeId", identidade) != null ||
            lerCache<ResultadoVisto>("visto:$animeId", identidade) != null
        if (!conhecida) return null
        consumirAlteracoesDaSerie(animeId, identidade)
        seloDoCacheSemRede(animeId, identidade)?.let { return it.visto }
        if (relogio() < (vistoPausadoAte[identidade] ?: 0L)) return null
        return limiteDeVisto.withPermit {
            if (relogio() < (vistoPausadoAte[identidade] ?: 0L)) return@withPermit null
            runCatchingSemCancelamento {
                val orcamento = OrcamentoSelo(identidade)
                seloGuardado(animeId, identidade, orcamento)?.let { return@runCatchingSemCancelamento it.visto }
                resolverVisto(animeId, identidade, orcamento)
            }.getOrElse { erro ->
                val dados = erro as? ErroDados
                if (dados?.codigo == CodigoErro.LIMITE || dados?.status == 429) {
                    vistoPausadoAte[identidade] = relogio() + 60_000
                }
                null
            }
        }
    }

    /**
     * 1) o que o app já leu (todas as temporadas carregadas e terminadas, ou alguma com episódio
     * pendente); 2) senão, confirma pelo progresso dos episódios (começando pelos mais recentes).
     * COMPLETO = todos os lançados vistos e último episódio lançado há >= 30 dias (ou is_simulcast=false sem data);
     * EM_DIA = todos os lançados vistos e (último lançado < 30 dias ou is_simulcast=true).
     */
    private suspend fun resolverVisto(
        animeId: String,
        identidade: String,
        orcamento: OrcamentoSelo = OrcamentoSelo(identidade),
    ): Visto? {
        val versaoAntes = versaoSeloDaSerie(animeId, identidade)
        val progresso = lerCache<ProgressoSerie>("progresso:$animeId", identidade)
        var tudo: Boolean? = when {
            progresso == null -> null
            progresso.feitas.values.any { !it } -> false
            progresso.feitas.keys.containsAll(progresso.todas) -> true
            else -> null
        }
        var via = "app"
        var confirmadoCom: Int? = null
        var episodiosLog = 0
        var vistosLog = 0
        var maisRecenteMs: Long? = null
        if (tudo == null) {
            via = "progresso"
            if (!orcamento.podePedir()) return null
            val conf = try {
                confirmarPeloProgresso(animeId, identidade, orcamento)
            } catch (_: OrcamentoEsgotado) {
                return null
            } ?: return null
            tudo = conf.completo
            confirmadoCom = if (conf.completo) conf.total else null
            episodiosLog = conf.episodios
            vistosLog = conf.vistos
            maisRecenteMs = conf.maisRecenteMs
        }
        val emLancamento = if (tudo) {
            try {
                animeComContagem(animeId, orcamento::contar).emLancamento
            } catch (_: OrcamentoEsgotado) {
                return null
            }
        } else {
            null
        }
        val recente = if (tudo && maisRecenteMs != null) (relogio() - maisRecenteMs) < TRINTA_DIAS_MS else null
        val visto = if (!tudo) {
            null
        } else {
            when {
                recente == true -> Visto.EM_DIA
                emLancamento == true -> Visto.EM_DIA
                emLancamento == false || maisRecenteMs != null -> Visto.COMPLETO
                else -> null
            }
        }
        logVisto(via, episodiosLog, vistosLog, orcamento.nestaSerie, emLancamento, recente, visto)
        // Se houve invalidação enquanto o fluxo estava em voo, não grava resultado velho.
        if (versaoSeloDaSerie(animeId, identidade) != versaoAntes) return visto
        val totalConfiavel = confirmadoCom?.takeIf { it > 0 && visto != null }
        gravarCache(
            "visto:$animeId",
            ResultadoVisto(visto, totalConfiavel),
            when {
                visto == null -> 2
                totalConfiavel != null -> multiploConfirmado
                else -> multiploEstrutura
            },
            identidade,
        )
        return visto
    }

    /** Linha para conferir na TV: contagens e decisão, nunca ids, títulos, tokens nem corpo. */
    private fun logVisto(
        via: String,
        episodios: Int,
        vistos: Int,
        pedidos: Int,
        simulcast: Boolean?,
        recente: Boolean?,
        visto: Visto?,
    ) {
        runCatching {
            android.util.Log.i(
                "KrunchyTV",
                "selo via=$via episodios=$episodios vistos=$vistos pedidos=$pedidos " +
                    "simulcast=${simulcast ?: "?"} recente=${recente ?: "?"} -> ${visto ?: "nenhum"}",
            )
        }
    }

    /** Só as dublagens do episódio dado: o progresso é lido apenas para elas. */
    private fun fontesDoGrupo(fontes: List<EpisodioFonte>, ids: Set<String>): List<EpisodioFonte> =
        fontes.filter { fonte -> (fonte.versoes.map { it.id } + fonte.episodio.id).any { it in ids } }

    override suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? {
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/cms/episodes/${episodioId.codificar()}?locale=${locale.codificar()}"),
        )
        val item = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data") ?: return null
        // A temporada vale pela lista: o season_id do item, senão o número do item se a lista o tem (0 = especiais).
        val listadas = temporadasApi(animeId)
        val temporada = listadas.firstOrNull { it.id == item.optString("season_id") }?.numero
            ?: episodioDe(item, animeId, 0).temporada.takeIf { n -> listadas.any { it.numero == n } }
            ?: return null
        val fontes = fontesDoGrupo(fontesDaTemporada(animeId, temporada).fontes, setOf(episodioId))
        return montar(fontes).firstOrNull { it.id == episodioId || episodioId in it.outrosIds }
    }

    override suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? {
        val numeros = temporadasApi(animeId).map { it.numero }.distinct().sorted()
        var fontes = fontesDaTemporada(animeId, atual.temporada).fontes
        // Sem ler progresso: só para achar a ordem; o progresso vem só do episódio escolhido.
        var ordem = montar(fontes, lerProgresso = false)
        val indice = ordem.indexOfFirst { it.id == atual.id || atual.id in it.outrosIds }
        if (indice < 0) return null
        var proximo = ordem.getOrNull(indice + 1)
        if (proximo == null) {
            // Virada de temporada: a primeira com episódios depois desta.
            for (numero in numeros.filter { it > atual.temporada }) {
                fontes = fontesDaTemporada(animeId, numero).fontes
                ordem = montar(fontes, lerProgresso = false)
                proximo = ordem.firstOrNull()
                if (proximo != null) break
            }
        }
        proximo ?: return null
        val ids = proximo.outrosIds.toSet() + proximo.id
        return montar(fontesDoGrupo(fontes, ids)).firstOrNull()
    }

    /**
     * Agrupa as dublagens, escolhe o áudio, lê o progresso e protege a gravação quando ele não
     * foi lido (progressoNaoLido). Com [lerProgresso] falso, só escolhe pelo áudio, sem chamada.
     */
    private suspend fun montar(
        listadas: List<EpisodioFonte>,
        lerProgresso: Boolean = true,
        progressoExterno: Map<String, Playhead>? = null,
    ): List<Episodio> {
        // A série lista um idioma só; os outros vêm em versions[] de cada episódio.
        val audios = listadas.flatMap { fonte -> fonte.versoes.map { it.audio } + fonte.audio }.distinct()
        // Com um áudio só não há o que escolher: nem consulta a preferência.
        val audioPreferido = if (audios.size < 2) {
            AUDIO_PADRAO
        } else {
            audioDoApp() ?: audioDoPerfil() ?: AUDIO_PADRAO
        }
        // Entram todas as dublagens: progresso feito em qualquer uma delas conta.
        val todas = listadas.flatMap { fonte ->
            // Especial sem número é agrupado pelo menor id entre as suas versões.
            val grupo = (fonte.versoes.map { it.id } + fonte.episodio.id).min()
            val outras = fonte.versoes.map { EpisodioFonte(it.audio, fonte.episodio.copy(id = it.id), fonte.versoes) }
            (listOf(fonte) + outras).map { grupo to it }
        }.distinctBy { it.second.episodio.id }
        // Lê o progresso antes de escolher. Série longa não cabe no teto: entram primeiro o
        // que o histórico mostra, a lista, o idioma preferido e a original/pt-BR.
        var ids = if (lerProgresso && progressoExterno == null) todas.map { it.second.episodio.id } else emptyList()
        if (ids.size > MAX_IDS_PROGRESSO) {
            val vistos = runCatchingSemCancelamento { idsDoHistorico() }.getOrDefault(emptySet())
            val daLista = listadas.mapTo(HashSet()) { it.episodio.id }
            ids = todas.map { it.second }.sortedBy {
                when {
                    it.episodio.id in vistos -> 0
                    it.episodio.id in daLista -> 1
                    it.audio.equals(audioPreferido, true) -> 2
                    it.original || it.audio.equals(AUDIO_PADRAO, true) -> 3
                    else -> 4
                }
            }.map { it.episodio.id }
            // shortcut: fora do teto, o progresso não aparece na lista (só é protegido na
            // gravação); se faltar em série longa, guardar as leituras por série.
            ids.drop(MAX_IDS_PROGRESSO).forEach { sessao.progressoNaoLido.add(sessao.chaveDoProgresso(it)) }
            ids = ids.take(MAX_IDS_PROGRESSO)
        }
        val progresso = progressoExterno ?: playheads(ids)
        val escolhidas = LinkedHashMap<String, EpisodioFonte>()
        for ((grupo, fonte) in todas) {
            val episodio = fonte.episodio.copy(progressoSeg = progresso[fonte.episodio.id]?.segundos ?: 0)
            val atualizada = fonte.copy(episodio = episodio)
            val chave = chaveDe(grupo, episodio)
            val atual = escolhidas[chave]
            if (atual == null || preferida(atualizada, atual, audioPreferido)) escolhidas[chave] = atualizada
        }
        runCatching {
            android.util.Log.i(
                "KrunchyTV",
                "episodios audios=$audios preferido=$audioPreferido " +
                    "escolhidos=${escolhidas.values.groupingBy { it.audio }.eachCount()}",
            )
        }
        // Todos os ids de cada episódio, inclusive os que não foram candidatos.
        val idsPorChave = todas.groupBy({ (grupo, fonte) -> chaveDe(grupo, fonte.episodio) }) { (_, fonte) ->
            fonte.versoes.map { it.id } + fonte.episodio.id
        }
        return escolhidas.map { (chave, fonte) ->
            val ids = idsPorChave[chave].orEmpty().flatten().distinct()
            val ultimo = ids.mapNotNull { progresso[it] }.maxByOrNull { it.vistoEm.orEmpty() }
            val duracao = fonte.episodio.duracaoSeg
            for (idVersao in ids) {
                if (fonte.episodio.animeId.isNotBlank()) sessao.serieDoEpisodio[idVersao] = fonte.episodio.animeId
                if (duracao > 0) sessao.duracaoConhecida[idVersao] = duracao
            }
            fonte.episodio.copy(
                outrosIds = ids - fonte.episodio.id,
                vistoEm = ultimo?.vistoEm,
                terminado = ids.any { estaTerminado(duracao, progresso[it]) },
            )
        }
            .sortedWith(compareBy({ it.temporada }, { it.numero }, { it.id }))
    }

    /** Última preferência lida (chave da sessão → áudio, ou null se o perfil não tem). */
    @Volatile
    private var audioLido: Pair<String, String?>? = null

    /**
     * Preferência do perfil autenticado, pela lista do multiprofile. Não use `/me/profile`:
     * ela responde pelo perfil principal da conta. Lida uma vez por sessão e perfil; falha
     * não fica guardada.
     */
    private suspend fun audioDoPerfil(): String? {
        val id = sessao.perfilDoToken ?: return null
        val chave = "${sessao.contaId}/$id/${sessao.geracao}"
        audioLido?.let { (de, audio) -> if (de == chave) return audio }
        return runCatchingSemCancelamento {
            val json = jsonSeguro(cliente.getPrincipal("/accounts/v1/me/multiprofile"))
            val perfis = json.optJSONArray("profiles") ?: json.optJSONArray("data") ?: JSONArray()
            (0 until perfis.length()).mapNotNull { perfis.optJSONObject(it) }
                .firstOrNull { it.optString("profile_id").ifBlank { it.optString("id") } == id }
                ?.optString("preferred_content_audio_language")?.takeIf { it.isNotBlank() }
                .also { audioLido = chave to it }
        }.getOrNull()
    }

    /** Nunca descarta quem tem progresso; depois prefere o áudio do perfil, e então o japonês. */
    private fun preferida(nova: EpisodioFonte, atual: EpisodioFonte, audioPreferido: String): Boolean {
        val novaComProgresso = nova.episodio.progressoSeg > 0
        val atualComProgresso = atual.episodio.progressoSeg > 0
        if (novaComProgresso != atualComProgresso) return novaComProgresso
        fun peso(fonte: EpisodioFonte): Int = when {
            fonte.audio.equals(audioPreferido, ignoreCase = true) -> 3
            fonte.audio.startsWith(audioPreferido.substringBefore('-'), ignoreCase = true) -> 2
            fonte.original -> 1
            else -> 0
        }
        return peso(nova) > peso(atual)
    }

    override suspend fun buscar(texto: String): List<Anime> {
        val alvo = java.net.URLEncoder.encode(texto, "UTF-8")
        // type=series: só séries. Com top_results, a série pode não estar entre os
        // primeiros itens misturados (episódios, filmes, músicas) e some da busca.
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/discover/search?q=$alvo&type=series&limit=24&start=0&locale=${locale.codificar()}"),
        )
        val grupos = json.optJSONArray("data") ?: JSONArray()
        val animes = mutableListOf<Anime>()
        for (indice in 0 until grupos.length()) {
            val grupo = grupos.optJSONObject(indice) ?: continue
            val itens = grupo.optJSONArray("items") ?: continue
            for (posicao in 0 until itens.length()) {
                val item = itens.optJSONObject(posicao) ?: continue
                if (item.optString("type") !in listOf("", "series")) continue
                animeDe(item).takeIf { it.id.isNotBlank() }?.let(animes::add)
            }
        }
        val identidade = identidadeDaSessao()
        return animes.distinctBy { it.id }.map { comSeloGuardado(it, identidade) }
    }

    override suspend fun recomendacoes(): List<Anime> {
        val diretas = runCatchingSemCancelamento {
            val json = jsonSeguro(
                cliente.getPrincipal("/content/v2/discover/${conta()}/recommendations?n=24&start=0&locale=${locale.codificar()}"),
            )
            (json.optJSONArray("data") ?: JSONArray()).paraAnimes()
        }
        diretas.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Sessão vencida não melhora com a reserva.
        diretas.exceptionOrNull()?.let { erro ->
            if ((erro as? ErroDados)?.codigo == CodigoErro.SESSAO) throw erro
        }
        // similar_to de reserva: uma chamada leve ao histórico, sem baixar séries.
        val base = runCatchingSemCancelamento { serieRecente() }.getOrElse { erro ->
            if ((erro as? ErroDados)?.codigo == CodigoErro.SESSAO) throw erro
            null
        }
        if (base.isNullOrBlank()) return diretas.getOrThrow()
        val json = jsonSeguro(
            cliente.getPrincipal(
                "/content/v2/discover/${conta()}/similar_to/${base.codificar()}?n=24&start=0&locale=${locale.codificar()}",
            ),
        )
        return (json.optJSONArray("data") ?: JSONArray()).paraAnimes()
    }

    /** Série do item mais recente do histórico: uma página de 1, sem buscar a série. */
    private suspend fun serieRecente(): String? {
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/${conta()}/watch-history?page_size=1&locale=${locale.codificar()}"),
        )
        val item = (json.optJSONArray("data") ?: JSONArray()).optJSONObject(0) ?: return null
        return idDaSerie(item).takeIf { it.isNotBlank() }
    }

    override suspend fun avaliacao(animeId: String): NotaSerie? =
        comCache("nota:$animeId") { buscarAvaliacao(animeId) }

    private suspend fun buscarAvaliacao(animeId: String): NotaSerie? {
        val json = try {
            jsonSeguro(cliente.getPrincipal("/content-reviews/v2/rating/series/${animeId.codificar()}"))
        } catch (erro: ErroDados) {
            if (erro.codigo == CodigoErro.NAO_ENCONTRADO) return null
            throw erro
        }
        val dados = json.optJSONObject("data") ?: json
        val total = dados.optInt("total", -1).takeIf { it >= 0 } ?: return null
        val media = when (val bruto = dados.opt("average")) {
            is Number -> bruto.toDouble()
            is String -> bruto.replace(',', '.').toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        return NotaSerie(media, total, dados.optString("rating").takeIf { it.isNotBlank() })
    }

    override suspend fun notaAniList(animeId: String): Int? = runCatchingSemCancelamento {
        if (!aniListLigado()) return null
        aniList.nota(animeId) {
            // Em inglês, que é como o AniList conhece a obra; o título da tela vem em pt-BR.
            val json = jsonSeguro(cliente.getPrincipal("/content/v2/cms/series/${animeId.codificar()}?locale=en-US"))
            val item = json.optJSONArray("data")?.optJSONObject(0)
            item?.optString("title").orEmpty() to (item?.optInt("series_launch_year", 0) ?: 0)
        }
    }.getOrNull()

    override suspend fun nomeOriginal(animeId: String, titulo: String, ano: Int): String? =
        runCatchingSemCancelamento {
            nomeOriginalAniList.nomeOriginal(animeId, titulo, ano)
        }.getOrNull()

    override suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio? =
        comCache("notaEpisodio:$episodioId") { buscarAvaliacaoEpisodio(episodioId) }

    private suspend fun buscarAvaliacaoEpisodio(episodioId: String): NotaEpisodio? {
        sessao.accessToken()
        val conta = sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
        val json = try {
            jsonSeguro(cliente.getPrincipal("/content-reviews/v3/user/$conta/rating/episode/${episodioId.codificar()}"))
        } catch (erro: ErroDados) {
            if (erro.codigo == CodigoErro.NAO_ENCONTRADO) return null
            throw erro
        }
        val dados = json.optJSONObject("data") ?: json
        // Formato real (crunchyroll-rs EpisodeRating): up/down são {displayed, unit} e
        // cada episódio tem os próprios números. Episódio sem voto vem com displayed vazio.
        val curtidas = contagemDe(dados, "up", "up_votes", "likes")
        val descurtidas = contagemDe(dados, "down", "down_votes", "dislikes")
        val total = contagemDe(dados, "total")
        if (curtidas == null && descurtidas == null && total == null) return null
        return NotaEpisodio(
            curtidas = curtidas ?: 0,
            descurtidas = descurtidas ?: 0,
            total = total ?: ((curtidas ?: 0) + (descurtidas ?: 0)),
        )
    }

    /** Contagem tolerante: número, texto ou {displayed, unit} (K = mil, M = milhão). */
    private fun contagemDe(objeto: JSONObject, vararg chaves: String): Int? {
        for (chave in chaves) {
            if (!objeto.has(chave)) continue
            val numero: Double = when (val valor = objeto.opt(chave)) {
                is Number -> valor.toDouble()
                is String -> valor.replace(',', '.').toDoubleOrNull() ?: continue
                is JSONObject -> {
                    val exibido = valor.optString("displayed").replace(',', '.').toDoubleOrNull() ?: continue
                    when (valor.optString("unit").uppercase()) {
                        "K" -> exibido * 1_000
                        "M" -> exibido * 1_000_000
                        else -> exibido
                    }
                }
                else -> continue
            }
            return numero.toInt()
        }
        return null
    }

    /** Curtidas do episódio quando a própria resposta já as traz (campo `rating`). */
    private fun curtidasDe(objeto: JSONObject): Int? {
        val rating = objeto.optJSONObject("rating")
            ?: objeto.optJSONObject("episode_metadata")?.optJSONObject("rating")
            ?: return null
        return contagemDe(rating, "up", "up_votes", "likes")
    }

    /**
     * Toda escrita em Crunchylista invalida o cache de listas ANTES e DEPOIS (mesmo com erro): uma
     * leitura que chegue no meio não guarda o estado velho nem o meio-termo.
     */
    private suspend fun <T> escreverLista(listaId: String, bloco: suspend (identidade: String) -> T): T {
        val identidade = identidadeDeEscrita()
        // Uma escrita por lista de cada vez: ler o tamanho e enviar o POST é um passo só.
        return trancasDasListas.getOrPut(listaId) { Mutex() }.withLock {
            exigirIdentidade(identidade) // a espera da trava pode ter atravessado uma troca de perfil
            invalidarListas()
            try {
                bloco(identidade)
            } finally {
                invalidarListas()
            }
        }
    }

    private val trancasDasListas = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /** Chave da trava das criações (o id da lista nova ainda não existe). */
    private val chaveDeCriarLista = "\u0000nova"

    private fun invalidarListas() {
        versaoDasListas.incrementAndGet()
        invalidar("crunchylistas")
        invalidar("indiceListas")
    }

    /** Já não existe (apagado em outro aparelho): numa remoção isso é o resultado que se queria. */
    private inline fun jaNaoExiste(bloco: () -> Unit) {
        try {
            bloco()
        } catch (erro: ErroDados) {
            if (erro.status != 404) throw erro
        }
    }

    /**
     * Todos os itens de uma Crunchylista, página por página (teto de [MAX_PAGINAS_LISTAS]); para quando
     * a página vem curta ou repetida (API que ignora `page`). Erro HTTP, inclusive 404 e 429, sobe.
     */
    private suspend fun lerItensDaLista(listaId: String): List<JSONObject> {
        val itens = mutableListOf<JSONObject>()
        val vistos = mutableSetOf<String>()
        for (pagina in 1..MAX_PAGINAS_LISTAS) {
            val dados = jsonSeguro(
                cliente.get(
                    "$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}" +
                        "?page=$pagina&page_size=$tamanhoPagina&locale=${locale.codificar()}",
                ),
            ).optJSONArray("data") ?: JSONArray()
            var novos = 0
            for (indice in 0 until dados.length()) {
                val item = dados.optJSONObject(indice) ?: continue
                val chave = item.optString("id").ifBlank { (item.optJSONObject("panel") ?: item).optString("id") }
                if (chave.isNotBlank() && !vistos.add(chave)) continue
                itens += item
                novos++
            }
            if (dados.length() < tamanhoPagina || novos == 0) break
        }
        return itens
    }

    /**
     * "Recentes": o item mais novo da lista primeiro, pelo `modified_at` do ITEM (a única data que o item traz, em
     * docs/pesquisa/rotas-f2-f7.md; não há campo próprio de "adicionado em"). Sem `modified_at` no item, fica a ordem
     * da API (não inventamos data); item sem o campo vai ao fim, na ordem da API.
     */
    private fun maisRecentesPrimeiro(itens: List<JSONObject>): List<JSONObject> =
        if (itens.none { instanteDe(it) != null }) itens
        else itens.sortedByDescending { instanteDe(it) ?: Instant.MIN } // instante real (Z ou fuso); inválida = ausente, no fim; o sort é estável

    private fun instanteDe(item: JSONObject): Instant? =
        item.optString("modified_at").takeIf { it.isNotBlank() }?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    /** Ids das Crunchylistas que a conta tem agora (só o índice, sem ler os itens), na conta já conferida da escrita. */
    private suspend fun idsDasListas(identidade: String): List<String> {
        val dados = jsonSeguro(
            cliente.getPrincipal("/content/v2/${contaDaEscrita(identidade)}/custom-lists?locale=${locale.codificar()}"),
        ).optJSONArray("data") ?: JSONArray()
        return (0 until dados.length()).mapNotNull { dados.optJSONObject(it)?.optString("list_id")?.takeIf(String::isNotBlank) }
    }

    /** O id da lista criada: `data` pode vir como objeto ou como array, com `list_id` ou `id`; ou solto na raiz. */
    private fun idDaListaCriada(json: JSONObject): String {
        val dados = json.opt("data")
        val objeto = when (dados) {
            is JSONObject -> dados
            is JSONArray -> dados.optJSONObject(0)
            else -> null
        }
        return objeto?.optString("list_id").orEmpty().ifBlank { objeto?.optString("id").orEmpty() }
            .ifBlank { json.optString("list_id") }.ifBlank { json.optString("id") }
    }

    /**
     * Limite de 10 listas: erro próprio, sem enviar o POST que a Crunchyroll recusaria. Se o POST deu 2xx e o id não veio
     * na resposta, relê os ids e acha a nova pela diferença antes/depois (nunca pelo título, que pode repetir).
     * O POST NUNCA é repetido: repetir criaria duas listas.
     */
    override suspend fun criarLista(titulo: String): String = escreverLista(chaveDeCriarLista) { identidade ->
        val antes = idsDasListas(identidade)
        if (antes.size >= LimitesListas.MAX_LISTAS) throw ErroDados(CodigoErro.LIMITE_LISTAS)
        val json = jsonSeguro(
            cliente.post(
                "$base/content/v2/${contaDaEscrita(identidade)}/custom-lists?locale=${locale.codificar()}",
                JSONObject().put("title", titulo).toString(),
            ),
        )
        idDaListaCriada(json).ifBlank {
            val novas = idsDasListas(identidade) - antes.toSet()
            novas.singleOrNull() ?: throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        }
    }

    override suspend fun renomearLista(listaId: String, titulo: String) = escreverLista(listaId) { identidade ->
        cliente.patch(
            "$base/content/v2/${contaDaEscrita(identidade)}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}",
            JSONObject().put("title", titulo).toString(),
        )
        Unit
    }

    /** Apagar o que já foi apagado (404) é sucesso. */
    override suspend fun apagarLista(listaId: String) = escreverLista(listaId) { identidade ->
        jaNaoExiste {
            cliente.delete("$base/content/v2/${contaDaEscrita(identidade)}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}")
        }
    }

    /**
     * Já estar na lista é sucesso (nada é enviado); lista com 100 séries dá [CodigoErro.LIMITE_SERIES_LISTA]
     * sem enviar o POST. Custa uma leitura da lista (uma página se couber em [tamanhoPagina]).
     */
    override suspend fun adicionarNaLista(listaId: String, animeId: String) = escreverLista(listaId) { identidade ->
        val itens = lerItensDaLista(listaId)
        if (itens.any { idDaSerie(it) == animeId }) return@escreverLista
        if (itens.size >= LimitesListas.MAX_SERIES_POR_LISTA) throw ErroDados(CodigoErro.LIMITE_SERIES_LISTA)
        try {
            cliente.post(
                "$base/content/v2/${contaDaEscrita(identidade)}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}",
                JSONObject().put("content_id", animeId).toString(),
            )
        } catch (erro: ErroDados) {
            if (erro.status != 409) throw erro // 409: já estava na lista, o que se queria
        }
    }

    /**
     * A rota apaga por entryId: procura a entrada do anime paginando a lista. Anime que já saiu,
     * lista que já foi apagada e DELETE com 404 são sucesso (o anime não está mais lá).
     */
    override suspend fun removerDaLista(listaId: String, animeId: String) = escreverLista(listaId) { identidade ->
        jaNaoExiste {
            var entradaId: String? = null
            var pagina = 1
            while (entradaId == null && pagina <= MAX_PAGINAS_LISTAS) {
                val json = jsonSeguro(
                    cliente.get(
                        "$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}" +
                            "?page=$pagina&page_size=$tamanhoPagina&locale=${locale.codificar()}",
                    ),
                )
                val itens = json.optJSONArray("data") ?: JSONArray()
                for (indice in 0 until itens.length()) {
                    val item = itens.optJSONObject(indice) ?: continue
                    if (idDaSerie(item) == animeId) {
                        entradaId = item.optString("id")
                        break
                    }
                }
                if (itens.length() < tamanhoPagina) break
                pagina++
            }
            val id = entradaId?.takeIf { it.isNotBlank() } ?: return@jaNaoExiste
            cliente.delete(
                "$base/content/v2/${contaDaEscrita(identidade)}/custom-lists/${listaId.codificar()}/${id.codificar()}" +
                    "?locale=${locale.codificar()}",
            )
        }
    }

    override suspend fun limparHistorico() {
        val identidade = identidadeDeEscrita()
        cliente.delete("$base/content/v2/${contaDaEscrita(identidade)}/watch-history?locale=${locale.codificar()}")
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            versaoDoHistorico.incrementAndGet()
            cache.keys.removeIf { it.startsWith("$identidade:historicoEpisodios:") }
        }
    }

    override suspend fun calendario(inicioMs: Long, fimMs: Long): List<Lancamento> {
        if (fimMs < inicioMs) return emptyList()
        val saida = LinkedHashMap<String, Lancamento>()
        var inicio = 0
        repeat(MAX_PAGINAS_CALENDARIO) {
            val json = jsonSeguro(
                cliente.getPrincipal(
                    "/content/v2/discover/browse?n=$tamanhoPagina&start=$inicio&type=episode" +
                        "&from_date=$inicioMs&to_date=$fimMs&locale=${locale.codificar()}",
                ),
            )
            val lista = json.optJSONArray("data") ?: JSONArray()
            for (indice in 0 until lista.length()) {
                lista.optJSONObject(indice)?.let(::lancamentoDe)
                    ?.takeIf { it.dataHoraMs in inicioMs..fimMs }
                    ?.let { saida.putIfAbsent(it.episodioId, it) }
            }
            if (lista.length() < tamanhoPagina) return saida.values.toList()
            inicio += lista.length()
            if (json.optInt("total", -1) in 0..inicio) return saida.values.toList()
        }
        return saida.values.toList()
    }

    private fun lancamentoDe(item: JSONObject): Lancamento? {
        val meta = item.optJSONObject("episode_metadata") ?: item
        val episodioId = item.optString("id").ifBlank { meta.optString("id") }
        if (episodioId.isBlank()) return null
        val dataHoraMs = dataParaMs(
            item.optString("episode_air_date").ifBlank { meta.optString("episode_air_date") },
        ) ?: return null
        return Lancamento(
            animeId = item.optString("series_id").ifBlank { meta.optString("series_id") },
            episodioId = episodioId,
            temporada = item.optInt("season_number", meta.optInt("season_number", 1)),
            numero = item.optInt("episode_number", meta.optInt("episode_number", 0)),
            dataHoraMs = dataHoraMs,
            miniatura = primeiraImagem(item, "thumbnail", LargurasImagem.CARTAO) ?: "",
            animeTitulo = item.optString("series_title").ifBlank { meta.optString("series_title") }
                .takeIf { it.isNotBlank() },
        )
    }

    override suspend fun marcarAssistido(episodioId: String) {
        val identidade = identidadeDeEscrita() // a leitura da duração pode atravessar uma troca de perfil
        val (duracao, seriesId) = infoDoEpisodioPorId(episodioId)
        if (duracao <= 0) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        cliente.post(
            "$base/content/v2/${contaDaEscrita(identidade)}/playheads",
            JSONObject().put("content_id", episodioId).put("playhead", duracao).toString(),
        )
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            if (seriesId != null) {
                invalidarSeloDaSerie(seriesId, identidade)
            } else {
                cache.keys.removeIf { it.startsWith("$identidade:visto:") || it.startsWith("$identidade:progresso:") }
            }
            versaoDoHistorico.incrementAndGet()
            cache.keys.removeIf { it.startsWith("$identidade:historicoEpisodios:") }
        }
    }

    /** Duração em segundos e id da série do episódio pela rota de episódios; 0 quando não informam. */
    private suspend fun infoDoEpisodioPorId(episodioId: String): Pair<Int, String?> {
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/cms/episodes/${episodioId.codificar()}?locale=${locale.codificar()}"),
        )
        val item = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data")
            ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        val meta = item.optJSONObject("episode_metadata")
        val ms = item.optLong("duration_ms", 0L).takeIf { it > 0 }
            ?: meta?.optLong("duration_ms", 0L)
            ?: 0L
        val seriesId = item.optString("series_id").ifBlank { meta?.optString("series_id").orEmpty() }
            .takeIf { it.isNotBlank() }
        return (ms / 1000).toInt().coerceAtLeast(0) to seriesId
    }

    /**
     * Até 5 sugestões para a busca, sem repetir e ignorando acento/maiúscula:
     * títulos que começam com o texto, títulos com palavra que começa com ele,
     * títulos que o contêm e, por fim, gêneros. Sem texto, os 5 primeiros de "Em alta".
     */
    override suspend fun sugestoes(texto: String): List<String> {
        val alvo = normalizarParaComparar(texto)
        if (alvo.isEmpty()) {
            val populares = runCatchingSemCancelamento { browse("sort_by=popularity", 5) }
                .getOrDefault(emptyList())
            return populares.map { it.titulo }
                .filter { it.isNotBlank() }
                .distinctBy(::normalizarParaComparar)
                .take(5)
        }

        val saida = LinkedHashMap<String, String>() // normalizado -> original
        fun guardar(rotulo: String) {
            val limpo = rotulo.trim()
            if (limpo.isEmpty()) return
            val chave = normalizarParaComparar(limpo)
            if (chave.isNotEmpty() && !saida.containsKey(chave)) saida[chave] = limpo
        }

        val encontrados = runCatchingSemCancelamento { buscar(texto) }.getOrDefault(emptyList())
        encontrados.filter { normalizarParaComparar(it.titulo).startsWith(alvo) }.forEach { guardar(it.titulo) }
        encontrados.filter { titulo ->
            normalizarParaComparar(titulo.titulo).split(" ").any { it.startsWith(alvo) }
        }.forEach { guardar(it.titulo) }
        encontrados.filter { normalizarParaComparar(it.titulo).contains(alvo) }.forEach { guardar(it.titulo) }

        if (saida.size < 5) {
            val listaGeneros = runCatchingSemCancelamento { generos() }.getOrDefault(emptyList())
            listaGeneros.filter { genero ->
                val nome = normalizarParaComparar(genero.nome)
                nome.startsWith(alvo) || nome.split(" ").any { it.startsWith(alvo) }
            }.forEach { guardar(it.nome) }
        }
        return saida.values.take(5)
    }

    /** Sem acento, minúscula e sem espaços nas pontas, para comparar sugestões. */
    private fun normalizarParaComparar(texto: String): String =
        java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .trim()

    // ---------------------------------------------------------------- apoio

    private suspend fun browse(filtro: String, quantidade: Int, inicio: Int = 0): List<Anime> {
        val json = jsonSeguro(
            cliente.getPrincipal(
                "/content/v2/discover/browse?n=$quantidade&start=$inicio&type=series&$filtro&locale=${locale.codificar()}",
            ),
        )
        return (json.optJSONArray("data") ?: JSONArray()).paraAnimes()
    }

    /** Ids do que o perfil assistiu há pouco (uma página do histórico). */
    private suspend fun idsDoHistorico(): Set<String> {
        val itens = jsonSeguro(
            cliente.getPrincipal("/content/v2/${conta()}/watch-history?page_size=$tamanhoPagina&locale=${locale.codificar()}"),
        ).optJSONArray("data") ?: JSONArray()
        return (0 until itens.length()).mapNotNullTo(HashSet()) { indice ->
            val item = itens.optJSONObject(indice)
            item?.optJSONObject("panel")?.optString("id")?.ifBlank { item.optString("id") }?.takeIf { it.isNotBlank() }
        }
    }

    private data class Playhead(val segundos: Int, val vistoEm: String?, val terminado: Boolean)

    private suspend fun playheads(
        ids: List<String>,
        propagarFalha: Boolean = false,
        aoPedir: (() -> Unit)? = null,
    ): Map<String, Playhead> {
        if (ids.isEmpty()) return emptyMap()
        val mapa = mutableMapOf<String, Playhead>()
        val falhas = mutableListOf<Throwable>()
        // 4 lotes por vez. Agregação dos Result após awaitAll evita corrida na lista de falhas.
        val resultados = ids.chunked(50).chunked(4).flatMap { grupo ->
            coroutineScope {
                grupo.map { lote ->
                    async {
                        val resultado = runCatchingSemCancelamento {
                            aoPedir?.invoke()
                            jsonSeguro(
                                cliente.getPrincipal(
                                    "/content/v2/${conta()}/playheads?content_ids=" +
                                        lote.joinToString(",") { it.codificar() },
                                ),
                            )
                        }
                        lote to resultado
                    }
                }.awaitAll()
            }
        }
        val respostas = mutableListOf<JSONObject>()
        for ((lote, resultado) in resultados) {
            val chaves = lote.map(sessao::chaveDoProgresso)
            if (resultado.isSuccess) {
                sessao.progressoNaoLido.removeAll(chaves.toSet())
                resultado.getOrNull()?.let { respostas += it }
            } else {
                sessao.progressoNaoLido.addAll(chaves)
                resultado.exceptionOrNull()?.let { falhas += it }
            }
        }
        if (propagarFalha && falhas.isNotEmpty()) {
            falhas.firstOrNull { it is OrcamentoEsgotado }?.let { throw it }
            falhas.firstOrNull { e ->
                (e as? ErroDados)?.let { it.codigo == CodigoErro.LIMITE || it.codigo == CodigoErro.SESSAO || it.status == 429 } == true
            }?.let { throw it }
            throw falhas.first()
        }
        for (json in respostas) {
            val itens = json.optJSONArray("data") ?: json.optJSONArray("items") ?: JSONArray()
            for (indice in 0 until itens.length()) {
                val item = itens.optJSONObject(indice) ?: continue
                val id = item.optString("content_id")
                if (id.isBlank()) continue
                mapa[id] = Playhead(
                    item.optLong("playhead", 0).toInt(),
                    item.optString("last_modified").takeIf { it.isNotBlank() },
                    item.optBoolean("fully_watched"),
                )
            }
        }
        return mapa
    }

    private fun String.codificar(): String = java.net.URLEncoder.encode(this, "UTF-8")

    private fun jsonSeguro(texto: String): JSONObject = try {
        JSONObject(texto)
    } catch (erro: Exception) {
        throw ErroDados(CodigoErro.RESPOSTA_INVALIDA, erro)
    }

    /**
     * Painel de episódio (histórico/watchlist) vira a série: id e título da série.
     * Episódio sem `series_id` devolve null: abrir o id do episódio como série dá 404.
     */
    private fun animeDoPainel(painel: JSONObject): Anime? {
        val meta = painel.optJSONObject("episode_metadata")
        val serieId = meta?.optString("series_id").orEmpty()
            .ifBlank { painel.optString("series_id") }
        val base = animeDe(painel, serieId)
        if (serieId.isBlank()) return if (meta == null) base else null
        val tituloSerie = meta?.optString("series_title").orEmpty()
            .ifBlank { painel.optString("series_title") }
        return base.copy(
            id = serieId,
            titulo = tituloSerie.ifBlank { base.titulo },
            arteSemLogo = arteSemLogoDe(serieId),
        )
    }

    private fun animeDe(objeto: JSONObject, idDublagem: String = ""): Anime {
        val meta = objeto.optJSONObject("series_metadata") ?: objeto
        val id = objeto.optString("id").ifBlank { meta.optString("id") }
        val serieId = idDublagem.ifBlank { id }
        val audios = textos(objeto, "audio_locales").ifEmpty { textos(meta, "audio_locales") }
        val resultadoDublagem = resultadoDublagemAtual(serieId)
        val dubladoPtBr = resultadoDublagem?.dublado == true
        // Pôster e paisagem se cobrem: painel de episódio só tem miniatura, e lista
        // personalizada às vezes só tem a wide. Nunca devolver vazio se há uma imagem.
        val poster = melhorImagem(objeto, LargurasImagem.POSTER, "poster_tall")
            ?: melhorImagem(meta, LargurasImagem.POSTER, "poster_tall")
        val paisagem = melhorImagem(objeto, LargurasImagem.BANNER, "poster_wide", "thumbnail")
            ?: melhorImagem(meta, LargurasImagem.BANNER, "poster_wide", "thumbnail")
        return Anime(
            id = id,
            titulo = objeto.optString("title").ifBlank { meta.optString("title") },
            sinopse = limparHtml(objeto.optString("description").ifBlank { meta.optString("description") }),
            ano = anoDe(objeto, meta),
            generos = generosDe(objeto).ifEmpty { generosDe(meta) },
            classificacao = classificacaoDe(objeto, meta),
            dublado = dubladoPtBr,
            episodioNovo = false,
            poster = poster ?: paisagem ?: "",
            paisagem = paisagem ?: poster ?: "",
            audios = (audios + if (dubladoPtBr) listOf("pt-BR") else emptyList())
                .map(::nomeAudio).distinct(),
            legendas = textos(objeto, "subtitle_locales").ifEmpty { textos(meta, "subtitle_locales") }
                .map(::nomeAudio).distinct(),
            estudio = null,
            elenco = emptyList(),
            // Painel de episódio traz o id do episódio, não o da série.
            arteSemLogo = if (objeto.has("episode_metadata")) null else arteSemLogoDe(id),
            emLancamento = when {
                meta.has("is_simulcast") -> meta.optBoolean("is_simulcast")
                objeto.has("is_simulcast") -> objeto.optBoolean("is_simulcast")
                else -> null
            },
            dublagemPtBrVerificada = resultadoDublagem?.dublado,
        )
    }

    private fun episodioDe(objeto: JSONObject, animeId: String, temporada: Int): Episodio {
        val numero = objeto.optInt("episode_number", 0).takeIf { it > 0 }
            ?: objeto.optInt("sequence_number", 0).takeIf { it > 0 } ?: 0
        return Episodio(
            id = objeto.optString("id"),
            animeId = animeId,
            temporada = objeto.optInt("season_display_number", 0).takeIf { it > 0 }
                ?: objeto.optInt("season_number", temporada).takeIf { it > 0 } ?: temporada,
            numero = numero,
            titulo = objeto.optString("title").ifBlank { if (numero > 0) "Episódio $numero" else "Especial" },
            duracaoSeg = (objeto.optLong("duration_ms", 0) / 1000).toInt(),
            miniatura = primeiraImagem(objeto, "thumbnail", LargurasImagem.CARTAO) ?: "",
            sinopse = objeto.optString("description").takeIf { it.isNotBlank() }?.let(::limparHtml),
            lancamento = objeto.optString("episode_air_date").takeIf { it.length >= 10 }?.take(10),
            curtidas = curtidasDe(objeto),
        )
    }

    private fun generosDe(objeto: JSONObject): List<String> {
        val saida = mutableListOf<String>()
        val generos = objeto.optJSONArray("genres") ?: JSONArray()
        for (indice in 0 until generos.length()) {
            when (val item = generos.opt(indice)) {
                is JSONObject -> item.optString("id").ifBlank { item.optString("slug") }.takeIf { it.isNotBlank() }
                is String -> item
                else -> null
            }?.let(saida::add)
        }
        return saida
    }

    private fun classificacaoDe(objeto: JSONObject, meta: JSONObject = objeto): String {
        val bruto = listOf(objeto, meta).firstNotNullOfOrNull { origem ->
            when (val valor = origem.opt("maturity_ratings")) {
                is JSONArray -> if (valor.length() > 0) valor.optString(0) else null
                is String -> valor.takeIf { it.isNotBlank() }
                else -> null
            }
        }.orEmpty().uppercase()
        return when {
            "18" in bruto || "MA" in bruto || "R+" in bruto -> "18"
            "16" in bruto || "17" in bruto -> "16"
            "14" in bruto -> "14"
            "12" in bruto -> "12"
            "10" in bruto || "TV-Y" in bruto || "TV-G" in bruto -> "L"
            else -> "14"
        }
    }

    /** Ano pela data real: season_year, series_launch_year ou a data de lançamento. */
    internal fun anoDe(objeto: JSONObject, meta: JSONObject): Int {
        for (origem in listOf(objeto, meta)) {
            anoValido(origem.optInt("season_year", 0))?.let { return it }
            anoValido(origem.optInt("series_launch_year", 0))?.let { return it }
            val data = origem.optString("premium_available_date")
                .ifBlank { origem.optString("episode_air_date") }
            Regex("(\\d{4})").find(data)?.groupValues?.get(1)?.toIntOrNull()
                ?.let(::anoValido)?.let { return it }
        }
        return 0
    }

    private fun anoValido(ano: Int): Int? = ano.takeIf { it in 1900..2100 }

    internal fun nomeAudio(locale: String): String = nomeIdioma(locale)

    private fun textos(objeto: JSONObject, chave: String): List<String> {
        val lista = objeto.optJSONArray(chave) ?: return emptyList()
        return (0 until lista.length()).mapNotNull { lista.optString(it).takeIf(String::isNotBlank) }
    }

    /** Maior variante https com largura até 1920; prioriza a primeira chave que tiver imagem. */
    internal fun melhorImagem(objeto: JSONObject, vararg chaves: String): String? =
        melhorImagem(objeto, null, *chaves)

    /**
     * Menor variante https com largura >= [alvoPx] (cobre o uso sem baixar imagem
     * enorme); sem nenhuma, a maior. Com [alvoPx] null, a maior até 1920.
     *
     * As chaves têm prioridade, mas uma chave que só tem variante pequena não
     * esconde uma variante maior de outra: a Busca mostrava imagem pixelada porque
     * o `poster_wide` pequeno vencia o `thumbnail` grande.
     */
    internal fun melhorImagem(objeto: JSONObject, alvoPx: Int?, vararg chaves: String): String? {
        val imagens = objeto.optJSONObject("images") ?: objeto
        val porChave = chaves.map { chave ->
            val candidatas = mutableListOf<Pair<Int, String>>()
            coletarImagens(imagens.opt(chave), candidatas)
            candidatas
        }.filter { it.isNotEmpty() }
        if (porChave.isEmpty()) return null
        if (alvoPx == null) {
            val candidatas = porChave.first()
            return (candidatas.filter { it.first in 1..1920 }.maxByOrNull { it.first }
                ?: candidatas.filter { it.first > 1920 }.minByOrNull { it.first }
                ?: candidatas.firstOrNull())?.second
        }
        for (candidatas in porChave) {
            candidatas.filter { it.first >= alvoPx }.minByOrNull { it.first }?.let { return it.second }
        }
        return porChave.flatten().maxByOrNull { it.first }?.second
    }

    private fun coletarImagens(valor: Any?, saida: MutableList<Pair<Int, String>>) {
        when (valor) {
            is JSONArray -> for (indice in 0 until valor.length()) coletarImagens(valor.opt(indice), saida)
            is JSONObject -> {
                val fonte = enderecoDeAsset(valor.optString("source"), null)
                if (fonte != null) {
                    saida += valor.optInt("width", 0) to fonte
                } else {
                    valor.keys().asSequence().forEach { coletarImagens(valor.opt(it as String), saida) }
                }
            }
            is String -> enderecoDeAsset(valor, null)?.let { saida += 0 to it }
        }
    }

    /** Maior variante https da chave (a API manda várias larguras): evita imagem pixelada. */
    private fun primeiraImagem(objeto: JSONObject, chave: String, alvoPx: Int? = null): String? =
        melhorImagem(objeto, alvoPx, chave)

    private fun procurarImagem(valor: Any?): String? = when (valor) {
        is JSONArray -> (0 until valor.length()).firstNotNullOfOrNull { procurarImagem(valor.opt(it)) }
        is JSONObject -> valor.optString("source").takeIf { it.isNotBlank() }?.let { enderecoDeAsset(it, null) }
            ?: valor.keys().asSequence().firstNotNullOfOrNull { procurarImagem(valor.opt(it as String)) }
        is String -> enderecoDeAsset(valor, null)
        else -> null
    }

    private fun limparHtml(texto: String): String =
        texto.replace(Regex("<[^>]{1,100}>"), " ").split(" ").filter { it.isNotBlank() }.joinToString(" ")

    private fun JSONArray.paraAnimes(): List<Anime> {
        val identidade = identidadeDaSessao()
        val animes = mutableListOf<Anime>()
        for (indice in 0 until length()) {
            val item = optJSONObject(indice) ?: continue
            val painel = item.optJSONObject("panel") ?: item
            animeDe(painel).takeIf { it.id.isNotBlank() }?.let { animes.add(comSeloGuardado(it, identidade)) }
        }
        return animes.distinctBy { it.id }
    }
}
