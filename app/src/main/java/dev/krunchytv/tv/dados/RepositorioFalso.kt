package dev.krunchytv.tv.dados

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

/**
 * Repositório do protótipo (etapa 4): lê `assets/dados.json` e as imagens citadas nele.
 *
 * O app monta assim, passando o leitor de assets:
 * ```
 * val repositorio = RepositorioFalso { nome ->
 *     context.assets.open(nome).bufferedReader().use { it.readText() }
 * }
 * ```
 *
 * Usa `org.json`, que já existe no Android. Em teste JVM puro, inclua `org.json:json`
 * (ou rode com Robolectric), porque o `android.jar` de teste não traz a implementação.
 *
 * Tudo é lido sob demanda e guardado em memória; [alternarMinhaLista] muda só esta instância.
 */
class RepositorioFalso(private val lerAsset: (String) -> String) : Repositorio {

    private val raiz: JSONObject by lazy { JSONObject(lerAsset("dados.json")) }

    private val listaAnimes: List<Anime> by lazy {
        raiz.getJSONArray("animes").mapa { it.paraAnime() }
    }
    private val animesPorId: Map<String, Anime> by lazy { listaAnimes.associateBy { it.id } }

    private val listaEpisodios: List<Episodio> by lazy {
        raiz.getJSONArray("episodios").mapa { it.paraEpisodio() }
    }
    private val episodiosPorId: Map<String, Episodio> by lazy { listaEpisodios.associateBy { it.id } }
    private val episodiosPorAnime: Map<String, List<Episodio>> by lazy {
        listaEpisodios.groupBy { it.animeId }.mapValues { (_, lista) ->
            lista.sortedWith(compareBy({ it.temporada }, { it.numero }))
        }
    }

    private val listaGeneros: List<Genero> by lazy {
        raiz.getJSONArray("generos").mapa {
            Genero(id = it.getString("id"), nome = it.getString("nome"), imagem = it.getString("imagem"))
        }
    }

    private val fileirasInicioJson: List<Fileira> by lazy {
        raiz.getJSONArray("fileiras").mapa { it.paraFileira() }
    }
    private val crunchylistas: MutableList<Fileira> by lazy {
        raiz.getJSONArray("crunchylistas").mapa { it.paraFileira() }.toMutableList()
    }

    private val continuarJson: MutableList<Continuar> by lazy {
        raiz.getJSONArray("continuar").mapa { item ->
            val animeId = item.getString("animeId")
            val episodioId = item.getString("episodioId")
            Continuar(
                anime = animesPorId[animeId]
                    ?: throw IllegalStateException("Continuar cita anime inexistente: $animeId"),
                episodio = episodiosPorId[episodioId]
                    ?: throw IllegalStateException("Continuar cita episódio inexistente: $episodioId"),
            )
        }.toMutableList()
    }

    private val minhaListaIds: MutableList<String> by lazy {
        raiz.getJSONArray("minhaLista").textos().toMutableList()
    }

    override suspend fun continuar(): List<Continuar> = continuarJson

    override suspend fun historicoEpisodios(pagina: Int): List<ItemHistoricoEpisodio> =
        if (pagina <= 1) continuarJson.map { ItemHistoricoEpisodio(it.anime, it.episodio) } else emptyList()

    override suspend fun fileirasInicio(): List<Fileira> = fileirasInicioJson

    override suspend fun generos(): List<Genero> = listaGeneros

    override suspend fun animesDoGenero(id: String): List<Anime> = listaAnimes.filter { id in it.generos }

    override suspend fun minhaLista(): List<Anime> = minhaListaIds.mapNotNull { animesPorId[it] }

    override suspend fun alternarMinhaLista(animeId: String) {
        if (!minhaListaIds.remove(animeId)) minhaListaIds.add(animeId)
    }

    override suspend fun crunchylistas(): List<Fileira> = crunchylistas

    override suspend fun criarLista(titulo: String): String {
        val id = "falsa-${crunchylistas.size + 1}"
        crunchylistas += Fileira(id, titulo, emptyList())
        return id
    }

    override suspend fun renomearLista(listaId: String, titulo: String) {
        val indice = crunchylistas.indexOfFirst { it.id == listaId }
        if (indice < 0) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        crunchylistas[indice] = crunchylistas[indice].copy(titulo = titulo)
    }

    override suspend fun apagarLista(listaId: String) {
        if (!crunchylistas.removeAll { it.id == listaId }) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
    }

    override suspend fun adicionarNaLista(listaId: String, animeId: String) {
        val anime = animesPorId[animeId] ?: throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        val indice = crunchylistas.indexOfFirst { it.id == listaId }
        if (indice < 0) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        val lista = crunchylistas[indice]
        if (lista.animes.none { it.id == animeId }) {
            crunchylistas[indice] = lista.copy(animes = lista.animes + anime)
        }
    }

    override suspend fun removerDaLista(listaId: String, animeId: String) {
        val indice = crunchylistas.indexOfFirst { it.id == listaId }
        if (indice < 0) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        val lista = crunchylistas[indice]
        crunchylistas[indice] = lista.copy(animes = lista.animes.filterNot { it.id == animeId })
    }

    override suspend fun limparHistorico() {
        continuarJson.clear()
    }

    override suspend fun marcarAssistido(episodioId: String) {
        continuarJson.removeAll { it.episodio.id == episodioId }
    }

    override suspend fun calendario(inicioMs: Long, fimMs: Long): List<Lancamento> =
        listaEpisodios.mapNotNull { episodio ->
            val ms = dataParaMs(episodio.lancamento) ?: return@mapNotNull null
            if (ms < inicioMs || ms > fimMs) return@mapNotNull null
            Lancamento(
                animeId = episodio.animeId,
                episodioId = episodio.id,
                temporada = episodio.temporada,
                numero = episodio.numero,
                dataHoraMs = ms,
                miniatura = episodio.miniatura,
                animeTitulo = animesPorId[episodio.animeId]?.titulo,
            )
        }

    override suspend fun anime(id: String): Anime =
        animesPorId[id] ?: throw IllegalArgumentException("Anime não encontrado: $id")

    override suspend fun episodios(animeId: String): List<Episodio> =
        episodiosPorAnime[animeId].orEmpty()

    override suspend fun buscar(texto: String): List<Anime> {
        val alvo = texto.semAcento().trim()
        if (alvo.isEmpty()) return emptyList()
        return listaAnimes.filter { it.titulo.semAcento().contains(alvo) }
    }

    override suspend fun recomendacoes(): List<Anime> {
        raiz.optJSONArray("recomendacoes")?.let { lista ->
            return lista.textos().mapNotNull { animesPorId[it] }
        }
        return fileirasInicioJson.firstOrNull { it.id == "em-alta" }?.animes?.take(8)
            ?: listaAnimes.take(8)
    }

    override suspend fun avaliacao(animeId: String): NotaSerie? {
        val anime = animesPorId[animeId] ?: return null
        val semente = kotlin.math.abs(anime.id.hashCode())
        return NotaSerie(
            media = 3.5 + (semente % 15) / 10.0,
            total = 120 + semente % 900,
            minhaNota = null,
        )
    }

    override suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio? {
        val episodio = episodiosPorId[episodioId] ?: return null
        val semente = kotlin.math.abs(episodio.id.hashCode())
        val curtidas = 100 + semente % 400
        val descurtidas = semente % 20
        return NotaEpisodio(curtidas, descurtidas, curtidas + descurtidas)
    }

    override suspend fun sugestoes(texto: String): List<String> {
        val alvo = texto.semAcento().trim()
        if (alvo.isEmpty()) {
            val emAlta = fileirasInicioJson.firstOrNull { it.id == "em-alta" }
                ?: fileirasInicioJson.firstOrNull()
            return emAlta?.animes?.take(5)?.map { it.titulo }.orEmpty()
        }
        val sugestoes = LinkedHashSet<String>()
        fun adicionar(nome: String): Boolean {
            sugestoes.add(nome)
            return sugestoes.size >= 5
        }
        for (anime in listaAnimes) {
            if (anime.titulo.semAcento().startsWith(alvo) && adicionar(anime.titulo)) {
                return sugestoes.toList()
            }
        }
        for (anime in listaAnimes) {
            val palavras = anime.titulo.semAcento().split(" ")
            if (palavras.any { it.startsWith(alvo) } && adicionar(anime.titulo)) {
                return sugestoes.toList()
            }
        }
        for (genero in listaGeneros) {
            val palavras = genero.nome.semAcento().split(" ")
            if (palavras.any { it.startsWith(alvo) } && adicionar(genero.nome)) {
                return sugestoes.toList()
            }
        }
        return sugestoes.toList()
    }

    private fun episodio(id: String): Episodio =
        episodiosPorId[id] ?: throw IllegalArgumentException("Episódio não encontrado: $id")

    private fun JSONObject.paraFileira(): Fileira {
        val id = getString("id")
        return Fileira(
            id = id,
            titulo = getString("titulo"),
            animes = getJSONArray("animes").textos().map { animeId ->
                animesPorId[animeId]
                    ?: throw IllegalStateException("Fileira $id cita anime inexistente: $animeId")
            },
        )
    }
}

private val MARCAS = Regex("\\p{M}+")

private fun String.semAcento(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(MARCAS, "").lowercase()

private fun JSONArray.textos(): List<String> = (0 until length()).map { getString(it) }

private inline fun <T> JSONArray.mapa(transform: (JSONObject) -> T): List<T> =
    (0 until length()).map { transform(getJSONObject(it)) }

private fun JSONObject.paraAnime(): Anime = Anime(
    id = getString("id"),
    titulo = getString("titulo"),
    sinopse = getString("sinopse"),
    ano = getInt("ano"),
    generos = getJSONArray("generos").textos(),
    classificacao = getString("classificacao"),
    dublado = getBoolean("dublado"),
    episodioNovo = getBoolean("episodioNovo"),
    poster = getString("poster"),
    paisagem = getString("paisagem"),
    estudio = textoOuNulo("estudio"),
    audios = listaDeTextos("audios"),
    legendas = listaDeTextos("legendas"),
    elenco = optJSONArray("elenco")?.mapa {
        Pessoa(
            personagem = it.getString("personagem"),
            dublador = it.textoOuNulo("dublador"),
            imagem = it.getString("imagem"),
        )
    } ?: emptyList(),
)

private fun JSONObject.paraEpisodio(): Episodio {
    val id = getString("id")
    val numero = getInt("numero")
    val duracao = getInt("duracaoSeg")
    val seed = kotlin.math.abs(id.hashCode())
    val curtidasPadrao = 3_400 + (seed % 18_500)
    val notaAniList = 78 + (seed % 18) // 78..95
    val notaMal = (notaAniList / 10.0)
    val notaImdb = ((notaAniList - 2).coerceAtLeast(70) / 10.0)
    val notaCr = (4.5 + (seed % 5) * 0.1).coerceAtMost(4.9)
    val avaliacoesPadrao = listOf(
        Avaliacao("AniList", "$notaAniList/100"),
        Avaliacao("MyAnimeList", "%.1f/10".format(notaMal).replace('.', ',')),
        Avaliacao("IMDb", "%.1f/10".format(notaImdb).replace('.', ',')),
        Avaliacao("Crunchyroll", "%.1f ★".format(notaCr).replace('.', ',')),
    )
    val trechosPadrao = buildList {
        if (duracao >= 240) {
            if (numero >= 3) add(TrechoPular(TipoTrechoPular.Recapitulacao, 5, 25))
            add(TrechoPular(TipoTrechoPular.Abertura, 30, 120))
            val inicioCreditos = (duracao - 105).coerceAtLeast(130)
            val fimCreditos = (duracao - 15).coerceAtLeast(inicioCreditos + 10)
            add(TrechoPular(TipoTrechoPular.Creditos, inicioCreditos, fimCreditos))
            if (duracao - fimCreditos >= 10) {
                add(TrechoPular(TipoTrechoPular.Previa, fimCreditos, duracao))
            }
        }
    }
    return Episodio(
        id = id,
        animeId = getString("animeId"),
        temporada = getInt("temporada"),
        numero = numero,
        titulo = getString("titulo"),
        duracaoSeg = duracao,
        miniatura = getString("miniatura"),
        progressoSeg = optInt("progressoSeg", 0),
        sinopse = textoOuNulo("sinopse"),
        lancamento = textoOuNulo("lancamento"),
        curtidas = if (has("curtidas") && !isNull("curtidas")) optInt("curtidas") else curtidasPadrao,
        avaliacoes = avaliacoesPadrao,
        trechosPular = trechosPadrao,
    )
}

private fun JSONObject.textoOuNulo(chave: String): String? =
    if (has(chave) && !isNull(chave)) getString(chave) else null

private fun JSONObject.listaDeTextos(chave: String): List<String> =
    optJSONArray(chave)?.textos() ?: emptyList()
