package dev.krunchytv.tv.dados

/**
 * Contrato entre Backend e Front-end do KrunchyTV (etapa 4).
 *
 * O Front-end consome apenas a interface [Repositorio]; a implementação da etapa 4
 * é [RepositorioFalso], que lê `assets/dados.json`. Na etapa 5 a mesma interface
 * passa a ser servida pela API.
 *
 * Imagens são endereços aceitos pelo Coil: "file:///android_asset/img/..." agora,
 * https na etapa 5.
 *
 * Campos novos têm valor padrão para não quebrar quem já construía os modelos.
 */

data class Pessoa(
    val personagem: String,
    val dublador: String?,
    val imagem: String, // 200x200, rosto visível
)

data class Anime(
    val id: String,
    val titulo: String,
    val sinopse: String,
    val ano: Int,
    val generos: List<String>, // ids de Genero
    val classificacao: String, // "14"
    val dublado: Boolean,
    val episodioNovo: Boolean,
    val poster: String, // 2:3
    val paisagem: String, // 16:9
    val estudio: String? = null,
    val audios: List<String> = emptyList(),
    val legendas: List<String> = emptyList(),
    val elenco: List<Pessoa> = emptyList(),
)

data class Avaliacao(
    val fonte: String, // ex.: "AniList", "MyAnimeList", "IMDb", "Crunchyroll"
    val notaTexto: String, // ex.: "87/100", "8,7/10", "4,9 ★"
)

/** F3: média da comunidade na Crunchyroll e a nota do perfil, quando existir. */
data class NotaSerie(val media: Double, val total: Int, val minhaNota: String?)

/** F3: curtidas/descurtidas de um episódio na Crunchyroll. */
data class NotaEpisodio(val curtidas: Int, val descurtidas: Int, val total: Int)

/** F5: restrição de conteúdo do perfil (M1 = todas as idades, M2 e M3 conforme a API). */
enum class Classificacao { TODAS, M2, M3 }

/** F5: aparelho com sessão ativa na conta. */
data class Dispositivo(
    val id: String,
    val nome: String,
    val tipo: String,
    val ultimoUsoMs: Long?,
    val atual: Boolean,
)

/** F6: um episódio no calendário de lançamentos. */
data class Lancamento(
    val animeId: String,
    val episodioId: String,
    val temporada: Int,
    val numero: Int,
    val dataHoraMs: Long,
    val miniatura: String,
    val animeTitulo: String?,
)

enum class TipoTrechoPular(val rotulo: String) {
    Abertura("Pular abertura"),
    Recapitulacao("Pular recapitulação"),
    Creditos("Pular créditos"),
    Previa("Pular prévia"),
}

data class TrechoPular(
    val tipo: TipoTrechoPular,
    val inicioSeg: Int,
    val fimSeg: Int,
)

data class Episodio(
    val id: String,
    val animeId: String,
    val temporada: Int,
    val numero: Int,
    val titulo: String,
    val duracaoSeg: Int,
    val miniatura: String, // 16:9
    val progressoSeg: Int = 0,
    val sinopse: String? = null,
    val lancamento: String? = null, // AAAA-MM-DD
    val curtidas: Int? = null,
    val avaliacoes: List<Avaliacao> = emptyList(),
    val trechosPular: List<TrechoPular> = emptyList(),
    /** Ids do mesmo episódio em outros áudios: quem pedir um deles recebe este. */
    val outrosIds: List<String> = emptyList(),
    /** Quando foi assistido pela última vez, em qualquer áudio (ISO-8601 UTC); null = nunca. */
    val vistoEm: String? = null,
    /** O último acesso chegou ao fim do episódio. */
    val terminado: Boolean = false,
)

data class Continuar(val anime: Anime, val episodio: Episodio)

data class Fileira(val id: String, val titulo: String, val animes: List<Anime>)

data class Genero(val id: String, val nome: String, val imagem: String) // 16:9

interface Repositorio {
    suspend fun continuar(): List<Continuar>
    suspend fun fileirasInicio(): List<Fileira> // sem "Continuar assistindo"

    /**
     * Uma página do histórico da conta, do mais recente para o mais antigo e um anime
     * por série. Diferente de [continuar], que mostra só o episódio em andamento.
     *
     * A tela carrega ao rolar: comece em [pagina] 1 e peça as próximas conforme
     * precisar, até uma página vir vazia.
     *
     * Tem corpo padrão para implementações antigas (testes de tela) continuarem compilando.
     */
    suspend fun historico(pagina: Int = 1): List<Anime> = continuar().map { it.anime }
    suspend fun generos(): List<Genero>
    suspend fun animesDoGenero(id: String): List<Anime>
    suspend fun minhaLista(): List<Anime>
    suspend fun alternarMinhaLista(animeId: String) // só em memória
    suspend fun crunchylistas(): List<Fileira>
    suspend fun anime(id: String): Anime
    suspend fun episodios(animeId: String): List<Episodio>
    suspend fun buscar(texto: String): List<Anime> // ignora acentos e maiúsculas

    /** F2: recomendações da conta. Padrão vazio para implementações antigas. */
    suspend fun recomendacoes(): List<Anime> = emptyList()

    /** F3: média da série na Crunchyroll (null quando não há nota). */
    suspend fun avaliacao(animeId: String): NotaSerie? = null

    /**
     * Média do AniList (0-100) da série, ou null quando não há casamento seguro ou a rede falha.
     * Só existe por série (1ª temporada), nunca por episódio. Chamar só com a fonte AniList escolhida.
     */
    suspend fun notaAniList(animeId: String): Int? = null

    /** F3: curtidas do episódio na Crunchyroll (null quando não há dado). */
    suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio? = null

    /** F4: cria uma Crunchylista e devolve o id dela. */
    suspend fun criarLista(titulo: String): String = ""

    suspend fun renomearLista(listaId: String, titulo: String) = Unit
    suspend fun apagarLista(listaId: String) = Unit
    suspend fun adicionarNaLista(listaId: String, animeId: String) = Unit
    suspend fun removerDaLista(listaId: String, animeId: String) = Unit

    /** F4: apaga o histórico de exibição da conta (DELETE watch-history). */
    suspend fun limparHistorico() = Unit

    /** F6: episódios que estreiam entre [inicioMs] e [fimMs] (datas em ms). */
    suspend fun calendario(inicioMs: Long, fimMs: Long): List<Lancamento> = emptyList()

    /**
     * Marca o episódio como assistido do jeito que o app oficial faz: playhead no fim
     * da duração. A duração vem do próprio episódio na Crunchyroll.
     */
    suspend fun marcarAssistido(episodioId: String) = Unit

    /**
     * Até 5 sugestões para o campo de busca, sem repetir, ignorando acento e maiúscula:
     * títulos que começam com o texto, títulos com alguma palavra que começa com ele
     * e, por fim, nomes de gênero. Com texto vazio, os 5 primeiros de "Em alta".
     *
     * Tem corpo padrão para implementações antigas (testes de tela) continuarem compilando.
     */
    suspend fun sugestoes(texto: String): List<String> = emptyList()
}
