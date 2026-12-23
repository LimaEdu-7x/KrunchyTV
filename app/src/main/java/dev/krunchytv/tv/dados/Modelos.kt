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
    /**
     * Selo no cartão. null = desconhecido (e também "ainda falta episódio"): a tela só mostra
     * o selo com valor. Hoje a Minha lista e a leitura de séries do histórico/lista preenchem;
     * o resto fica null. Ver [Repositorio.visto].
     */
    val visto: Visto? = null,
    /** A série está em lançamento (series_metadata.is_simulcast). null quando a API não disse. */
    val emLancamento: Boolean? = null,
    /**
     * Arte larga da série sem o logotipo (keyart `-backdrop_wide`, 1280 px). Montada pelo id da
     * série, sem chamada para conferir: pode dar 404 e então a tela usa [paisagem]. null quando
     * não há id de série seguro (painel de episódio, id estranho, dados falsos).
     */
    val arteSemLogo: String? = null,
    /** null = não verificado; true/false = verificação da primeira temporada regular concluída. */
    val dublagemPtBrVerificada: Boolean? = null,
)

/**
 * Série vista até o fim do que existe. [COMPLETO]: terminou e o perfil viu tudo.
 * [EM_DIA]: vistos todos os lançados, mas a série segue em lançamento (volta a faltar episódio).
 */
enum class Visto { COMPLETO, EM_DIA }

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

/** Um episódio assistido no histórico da conta, com a série e a data em ISO-8601 UTC. */
data class ItemHistoricoEpisodio(
    val anime: Anime,
    val episodio: Episodio,
    val vistoEm: String? = episodio.vistoEm,
)

/** Uma temporada na lista rápida; [episodios] = 0 quando a API não informa a quantidade. */
data class Temporada(val numero: Int, val titulo: String, val episodios: Int = 0)

/** Onde o perfil parou numa série: o episódio em andamento ou, se acabou, o próximo. */
data class Retomada(val episodioId: String, val temporada: Int, val numero: Int, val terminado: Boolean)

data class Fileira(val id: String, val titulo: String, val animes: List<Anime>)

data class Genero(val id: String, val nome: String, val imagem: String) // 16:9

/** Limites da Crunchyroll para as listas da conta; a tela pode mostrá-los e desabilitar o que já não cabe. */
object LimitesListas {
    const val MAX_LISTAS = 10
    const val MAX_SERIES_POR_LISTA = 100
}

interface Repositorio {
    suspend fun continuar(): List<Continuar>
    suspend fun fileirasInicio(): List<Fileira> // sem "Continuar assistindo"

    /** Aguarda a verificação de dublagens iniciada pelo Início; a tela pode recarregar as fileiras depois. */
    suspend fun aguardarDubladosProntos() = Unit

    /** A tela do anime pode chamar em segundo plano para atualizar o selo quando a prova estiver pronta. */
    suspend fun verificarDublagemAnime(animeId: String): Boolean? = null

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

    /**
     * Uma página do histórico da conta por EPISÓDIO (não agrupado por série), do mais recente
     * para o mais antigo. Comece em [pagina] 1 e peça as próximas ao rolar até vir vazia.
     */
    suspend fun historicoEpisodios(pagina: Int = 1): List<ItemHistoricoEpisodio> = emptyList()
    suspend fun generos(): List<Genero>
    suspend fun animesDoGenero(id: String): List<Anime>
    suspend fun relacionados(animeId: String, generoFallbackId: String): List<Anime> =
        animesDoGenero(generoFallbackId).filter { it.id != animeId }
    suspend fun minhaLista(): List<Anime>
    suspend fun alternarMinhaLista(animeId: String) // só em memória

    /**
     * Põe o anime na Minha lista. Já estar lá é sucesso (nada é enviado). Escritas do mesmo anime
     * andam uma de cada vez. Corpo padrão para os falsos: lê a lista e só alterna se preciso.
     * Prefira estas duas a [alternarMinhaLista], que decide pelo estado do servidor e não pela intenção.
     */
    suspend fun adicionarNaMinhaLista(animeId: String) {
        if (minhaLista().none { it.id == animeId }) alternarMinhaLista(animeId)
    }

    /** Tira o anime da Minha lista. Já ter saído (inclusive 404) é sucesso. Mesma regra de [adicionarNaMinhaLista]. */
    suspend fun removerDaMinhaLista(animeId: String) {
        if (minhaLista().any { it.id == animeId }) alternarMinhaLista(animeId)
    }
    suspend fun crunchylistas(): List<Fileira>

    /**
     * Ids das Crunchylistas em que o anime está (a Minha lista não entra: use [minhaLista]). Feito
     * para a página do anime: usa o que já foi lido das listas e só relê quando o cache vence
     * ou depois de uma escrita em lista; abrir a página de novo não repete as leituras.
     * Corpo padrão para os falsos: deriva de [crunchylistas].
     */
    suspend fun listasDoAnime(animeId: String): List<String> =
        crunchylistas().filter { lista -> lista.animes.any { it.id == animeId } }.map { it.id }
    suspend fun anime(id: String): Anime
    suspend fun episodios(animeId: String): List<Episodio>

    /**
     * Leitura gradual de séries longas (as quatro abaixo). Corpo padrão deriva de [episodios],
     * para os falsos dos testes de tela continuarem compilando.
     *
     * Lista de temporadas em uma chamada, sem episódios, em ordem de número.
     */
    suspend fun temporadas(animeId: String): List<Temporada> =
        episodios(animeId).groupBy { it.temporada }.toSortedMap()
            .map { (numero, lista) -> Temporada(numero, "Temporada $numero", lista.size) }

    /** Episódios de UMA temporada, já com progresso e dublagens agrupadas. Vazio se o número não existe. */
    suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> =
        episodios(animeId).filter { it.temporada == temporada }

    /**
     * Onde o perfil parou, para abrir na temporada certa. null = desconhecido (série fora
     * do histórico recente, sem rede, sem sessão): a tela abre na primeira temporada.
     */
    suspend fun retomada(animeId: String): Retomada? = null

    /** O episódio [episodioId] (ou uma dublagem dele) com o contexto de temporada; null se não é desta série. */
    suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? =
        episodios(animeId).firstOrNull { it.id == episodioId || episodioId in it.outrosIds }

    /**
     * E-mail da conta logada já mascarado (ex.: "fu•••@exemplo.com"), ou null quando não dá para
     * saber. O endereço inteiro nunca sai da camada de dados. Corpo padrão para os falsos.
     */
    suspend fun emailMascarado(): String? = null

    /**
     * Personagens ou estúdios do AniList que casam com [texto], só quando a tela chama (o usuário
     * clicou). Só o texto sai do app. Cada anime ligado traz [AnimeLigado.animeId] apenas quando
     * casa com segurança (título e ano) com o catálogo da Crunchyroll; sem id, a tela não oferece
     * abrir. Falha sai como ErroDados com mensagem legível (KTV-NET-04 a 07). Padrão: vazio.
     */
    suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList): List<ResultadoAniList> = emptyList()

    /**
     * Procura na Crunchyroll só esta obra (uma por vez, com o mesmo casamento seguro de
     * [buscarNoAniList]) e devolve com [AnimeLigado.procurado] verdadeiro. Falha (429, rede) sai
     * como ErroDados e nada é marcado como procurado. Padrão: sem catálogo, "procurado e não achado".
     */
    suspend fun procurarObraAniList(obra: AnimeLigado): AnimeLigado = obra.copy(procurado = true)

    /**
     * Selo da série: [Visto.COMPLETO], [Visto.EM_DIA] ou null (desconhecido ou ainda falta ver).
     * Só séries que o app já viu no histórico ou na Minha lista (as outras não foram vistas e
     * voltam null sem chamada). Chamar sob demanda, quando o cartão aparece: guarda o resultado,
     * faz no máximo 2 leituras ao mesmo tempo e para depois de um 429. Padrão: null.
     */
    suspend fun visto(animeId: String): Visto? = null

    /** O episódio depois de [atual], atravessando a virada de temporada; null no último da série. */
    suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? {
        val lista = episodios(animeId).sortedWith(compareBy({ it.temporada }, { it.numero }))
        val indice = lista.indexOfFirst { it.id == atual.id || atual.id in it.outrosIds }
        return lista.getOrNull(indice + 1).takeIf { indice >= 0 }
    }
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

    /**
     * Nome original (romaji) vindo da consulta pública do AniList (ligado por padrão só para isso,
     * enviando apenas o título). null quando não há correspondência confiável, é igual ao título
     * exibido ou a rede falha.
     */
    suspend fun nomeOriginal(animeId: String, titulo: String, ano: Int = 0): String? = null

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
