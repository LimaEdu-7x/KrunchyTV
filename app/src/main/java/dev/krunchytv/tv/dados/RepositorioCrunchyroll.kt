package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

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
) : Repositorio {

    private data class EntradaCache(val valor: Any?, val expiraEm: Long)

    private val cache = java.util.concurrent.ConcurrentHashMap<String, EntradaCache>()

    /** Última geração de sessão vista pelo cache. */
    @Volatile
    private var geracaoDoCache: Long = -1

    /**
     * Cache em memória de validade curta. A chave completa leva conta, perfil e geração:
     * uma requisição em voo do perfil anterior grava numa chave que o novo não lê.
     */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> comCache(chave: String, buscar: suspend () -> T): T {
        if (validadeCacheMs <= 0) return buscar()
        val completa = "${identidadeDaSessao()}:$chave"
        val agora = relogio()
        val guardado = cache[completa]
        if (guardado != null && agora < guardado.expiraEm) return guardado.valor as T
        val valor = buscar()
        cache[completa] = EntradaCache(valor, agora + validadeCacheMs)
        return valor
    }

    /** Conta + perfil + geração; ao mudar, o cache antigo é descartado. */
    private fun identidadeDaSessao(): String {
        val geracao = sessao.geracao
        if (geracao != geracaoDoCache) {
            cache.clear()
            geracaoDoCache = geracao
        }
        return "${sessao.contaId ?: "-"}/${sessao.perfilAtual ?: "-"}/$geracao"
    }

    /** Remove a chave em qualquer identidade (conta/perfil/geração). */
    private fun invalidar(chave: String) {
        cache.keys.removeIf { it == chave || it.endsWith(":$chave") }
    }

    private suspend fun conta(): String {
        sessao.accessToken() // com sessão salva, o refresh preenche o contaId
        return sessao.contaId ?: throw ErroDados(CodigoErro.SESSAO)
    }

    // ---------------------------------------------------------------- contrato

    override suspend fun continuar(): List<Continuar> {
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
                        temporada = meta.optInt("season_number", 1),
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
            escolhidos.keys.map { id -> id to async { runCatchingSemCancelamento { anime(id) }.getOrNull() } }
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

    override suspend fun fileirasInicio(): List<Fileira> = comCache("inicio") {
        coroutineScope {
        val emAltaTarefa = async { runCatchingSemCancelamento { emAlta() } }
        val consultas = listOf(
            ConsultaFileira("novidades", "Novidades", "sort_by=newly_added", 0),
            ConsultaFileira("acao", "Ação sem fôlego", "sort_by=popularity&categories=action", 0),
            ConsultaFileira("dublados", "Dublados em português", "sort_by=popularity&is_dubbed=true", 0),
            ConsultaFileira("maratonar", "Para maratonar", "sort_by=popularity", 14),
        )
        val tarefas = consultas.map { consulta ->
            consulta to async {
                runCatchingSemCancelamento { browse(consulta.filtro, 14, consulta.inicio) }
            }
        }
        val resultados = tarefas.map { (consulta, tarefa) -> consulta to tarefa.await() }
        val emAlta = emAltaTarefa.await()
        val fileiras = buildList {
            emAlta.getOrNull()?.takeIf { it.isNotEmpty() }
                ?.let { add(Fileira("em-alta", "Em alta na Crunchyroll", it.distinctBy { anime -> anime.id })) }
            resultados.forEach { (consulta, resultado) ->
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

    override suspend fun minhaLista(): List<Anime> = comCache("minhaLista") { animesDeItens(itensDaWatchlist()) }

    override suspend fun alternarMinhaLista(animeId: String) {
        val naLista = estaNaWatchlist(animeId)
        if (naLista) {
            cliente.delete("$base/content/v2/${conta()}/watchlist/${animeId.codificar()}")
        } else {
            cliente.post(
                "$base/content/v2/${conta()}/watchlist",
                JSONObject().put("content_id", animeId).toString(),
            )
        }
        invalidar("minhaLista")
    }

    override suspend fun historico(pagina: Int): List<Anime> = animesDeItens(paginaDoHistorico(pagina))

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
            temporada = meta.optInt("season_number", painel.optInt("season_number", 1)),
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
    private suspend fun paginaDoHistorico(pagina: Int): List<JSONObject> {
        val numero = pagina.coerceAtLeast(1)
        val json = jsonSeguro(
            cliente.getPrincipal(
                "/content/v2/${conta()}/watch-history?page_size=$tamanhoPagina&page=$numero&locale=${locale.codificar()}",
            ),
        )
        val lista = json.optJSONArray("data") ?: JSONArray()
        return (0 until lista.length()).mapNotNull { lista.optJSONObject(it) }
    }

    /**
     * Um anime por série dos itens (watchlist/histórico). O painel costuma ser o episódio
     * em andamento: a chave é o `series_id` e a série completa vem em lote pelo
     * [animesPorId]; sem ela, o painel vira o reserva (com a miniatura no lugar do pôster).
     */
    private suspend fun animesDeItens(itens: List<JSONObject>): List<Anime> {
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
            when {
                completo == null -> reserva
                completo.poster.isNotBlank() || completo.paisagem.isNotBlank() -> completo
                // Falta imagem: herda só ela, sem perder título, ano e gêneros dos objetos.
                reserva != null -> completo.copy(
                    poster = reserva.poster.ifBlank { completo.poster },
                    paisagem = reserva.paisagem.ifBlank { completo.paisagem },
                )
                else -> completo
            }
        }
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

    override suspend fun crunchylistas(): List<Fileira> = comCache("crunchylistas") {
        val baseListas = "$base/content/v2/${conta()}/custom-lists"
        val listas = jsonSeguro(cliente.getPrincipal("/content/v2/${conta()}/custom-lists?locale=${locale.codificar()}"))
            .optJSONArray("data") ?: JSONArray()
        (0 until listas.length()).mapNotNull { indice ->
            val lista = listas.optJSONObject(indice) ?: return@mapNotNull null
            val id = lista.optString("list_id")
            if (id.isBlank()) return@mapNotNull null
            val itens = jsonSeguro(cliente.get("$baseListas/${id.codificar()}?locale=${locale.codificar()}")).optJSONArray("data") ?: JSONArray()
            Fileira(id, lista.optString("title"), itens.paraAnimes())
        }.distinctBy { it.id }
    }

    override suspend fun anime(id: String): Anime = comCache("anime:$id") {
        val json = jsonSeguro(cliente.getPrincipal("/content/v2/cms/series/${id.codificar()}?locale=${locale.codificar()}"))
        val item = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data")
        item?.let(::animeDe) ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
    }

    /** Episódio com o áudio da versão da temporada, para escolher na dedupe. */
    private data class EpisodioFonte(
        val audio: String,
        val episodio: Episodio,
        /** Outras dublagens do mesmo episódio (`versions[]`), cada uma com o seu id. */
        val versoes: List<Versao> = emptyList(),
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

    override suspend fun episodios(animeId: String): List<Episodio> {
        val temporadas = jsonSeguro(
            cliente.getPrincipal("/content/v2/cms/series/${animeId.codificar()}/seasons?page_size=100&locale=${locale.codificar()}"),
        ).optJSONArray("data") ?: JSONArray()
        // Temporadas em paralelo; falha de uma não derruba as outras.
        val resultados = coroutineScope {
            (0 until temporadas.length()).mapNotNull { temporadas.optJSONObject(it) }.map { temporada ->
                async {
                    val temporadaId = temporada.optString("id")
                    if (temporadaId.isBlank()) return@async Result.success(emptyList<EpisodioFonte>())
                    runCatchingSemCancelamento {
                        val audio = temporada.optString("audio_locale")
                        val numeroTemporada = temporada.optInt("season_number", 1)
                        val lista = mutableListOf<EpisodioFonte>()
                        var inicio = 0
                        var total = Int.MAX_VALUE
                        while (inicio < total) {
                            val json = jsonSeguro(
                                cliente.getPrincipal(
                                    "/content/v2/cms/seasons/${temporadaId.codificar()}/episodes" +
                                        "?page_size=$tamanhoPagina&start=$inicio&locale=${locale.codificar()}",
                                ),
                            )
                            val itens = json.optJSONArray("data") ?: JSONArray()
                            total = json.optInt("total", inicio + itens.length())
                            for (indiceEp in 0 until itens.length()) {
                                val item = itens.optJSONObject(indiceEp) ?: continue
                                val episodio = episodioDe(item, animeId, numeroTemporada)
                                if (episodio.id.isBlank()) continue
                                lista += EpisodioFonte(
                                    item.optString("audio_locale").ifBlank { audio },
                                    episodio,
                                    versoesDoEpisodio(item),
                                )
                            }
                            if (itens.length() == 0) break
                            inicio += itens.length()
                        }
                        lista
                    }
                }
            }.awaitAll()
        }
        val listadas = resultados.flatMap { it.getOrDefault(emptyList()) }
        if (listadas.isEmpty()) {
            resultados.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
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
        var ids = todas.map { it.second.episodio.id }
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
        val progresso = playheads(ids)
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
            fonte.episodio.copy(
                outrosIds = ids - fonte.episodio.id,
                vistoEm = ultimo?.vistoEm,
                terminado = ultimo?.terminado == true,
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
        return animes.distinctBy { it.id }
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

    override suspend fun criarLista(titulo: String): String {
        val json = jsonSeguro(
            cliente.post(
                "$base/content/v2/${conta()}/custom-lists?locale=${locale.codificar()}",
                JSONObject().put("title", titulo).toString(),
            ),
        )
        val dados = json.optJSONObject("data")
        val id = dados?.optString("list_id").orEmpty()
            .ifBlank { json.optString("list_id") }
            .ifBlank { dados?.optString("id").orEmpty() }
        if (id.isBlank()) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        invalidar("crunchylistas")
        return id
    }

    override suspend fun renomearLista(listaId: String, titulo: String) {
        cliente.patch(
            "$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}",
            JSONObject().put("title", titulo).toString(),
        )
        invalidar("crunchylistas")
    }

    override suspend fun apagarLista(listaId: String) {
        cliente.delete("$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}")
        invalidar("crunchylistas")
    }

    override suspend fun adicionarNaLista(listaId: String, animeId: String) {
        cliente.post(
            "$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}?locale=${locale.codificar()}",
            JSONObject().put("content_id", animeId).toString(),
        )
        invalidar("crunchylistas")
    }

    override suspend fun removerDaLista(listaId: String, animeId: String) {
        // A rota apaga por entryId: procura a entrada do anime paginando a lista.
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
        val id = entradaId?.takeIf { it.isNotBlank() } ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        cliente.delete(
            "$base/content/v2/${conta()}/custom-lists/${listaId.codificar()}/${id.codificar()}" +
                "?locale=${locale.codificar()}",
        )
        invalidar("crunchylistas")
    }

    override suspend fun limparHistorico() {
        cliente.delete("$base/content/v2/${conta()}/watch-history?locale=${locale.codificar()}")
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
        val duracao = duracaoPorId(episodioId)
        if (duracao <= 0) throw ErroDados(CodigoErro.RESPOSTA_INVALIDA)
        cliente.post(
            "$base/content/v2/${conta()}/playheads",
            JSONObject().put("content_id", episodioId).put("playhead", duracao).toString(),
        )
    }

    /** Duração em segundos do episódio pela rota de episódios; 0 quando não informam. */
    private suspend fun duracaoPorId(episodioId: String): Int {
        val json = jsonSeguro(
            cliente.getPrincipal("/content/v2/cms/episodes/${episodioId.codificar()}?locale=${locale.codificar()}"),
        )
        val item = json.optJSONArray("data")?.optJSONObject(0) ?: json.optJSONObject("data")
            ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        val meta = item.optJSONObject("episode_metadata")
        val ms = item.optLong("duration_ms", 0L).takeIf { it > 0 }
            ?: meta?.optLong("duration_ms", 0L)
            ?: 0L
        return (ms / 1000).toInt().coerceAtLeast(0)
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

    private suspend fun playheads(ids: List<String>): Map<String, Playhead> {
        if (ids.isEmpty()) return emptyMap()
        val mapa = mutableMapOf<String, Playhead>()
        // 4 lotes por vez. Lote que falha não derruba os outros.
        val respostas = ids.chunked(50).chunked(4).flatMap { grupo ->
            coroutineScope {
                grupo.map { lote ->
                    async {
                        runCatchingSemCancelamento {
                            jsonSeguro(
                                cliente.getPrincipal(
                                    "/content/v2/${conta()}/playheads?content_ids=" +
                                        lote.joinToString(",") { it.codificar() },
                                ),
                            )
                        }.also { resultado ->
                            val chaves = lote.map(sessao::chaveDoProgresso)
                            if (resultado.isSuccess) {
                                sessao.progressoNaoLido.removeAll(chaves.toSet())
                            } else {
                                sessao.progressoNaoLido.addAll(chaves)
                            }
                        }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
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
        val base = animeDe(painel)
        if (serieId.isBlank()) return if (meta == null) base else null
        val tituloSerie = meta?.optString("series_title").orEmpty()
            .ifBlank { painel.optString("series_title") }
        return base.copy(
            id = serieId,
            titulo = tituloSerie.ifBlank { base.titulo },
        )
    }

    private fun animeDe(objeto: JSONObject): Anime {
        val meta = objeto.optJSONObject("series_metadata") ?: objeto
        val id = objeto.optString("id").ifBlank { meta.optString("id") }
        val audios = textos(objeto, "audio_locales").ifEmpty { textos(meta, "audio_locales") }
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
            dublado = audios.any { it.equals("pt-BR", ignoreCase = true) },
            episodioNovo = false,
            poster = poster ?: paisagem ?: "",
            paisagem = paisagem ?: poster ?: "",
            audios = audios.map(::nomeAudio).distinct(),
            legendas = textos(objeto, "subtitle_locales").ifEmpty { textos(meta, "subtitle_locales") }
                .map(::nomeAudio).distinct(),
            estudio = null,
            elenco = emptyList(),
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
        val animes = mutableListOf<Anime>()
        for (indice in 0 until length()) {
            val item = optJSONObject(indice) ?: continue
            val painel = item.optJSONObject("panel") ?: item
            animeDe(painel).takeIf { it.id.isNotBlank() }?.let(animes::add)
        }
        return animes.distinctBy { it.id }
    }
}
