package dev.krunchytv.tv.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * R22 A / E5c: Modelo de perfil de usuário (sem credenciais, senhas ou tokens).
 */
data class PerfilUsuario(
    val id: String,
    val nome: String,
    val avatarUrl: String? = null,
    val inicial: String = nome.firstOrNull()?.uppercase() ?: "?",
    val corInicio: Color = Color(0xFF5A6BFF),
    val corFim: Color = Color(0xFF9C4DFF),
    val fundo: String? = null,
    val infantil: Boolean = false,
    val principal: Boolean = false,
)

/**
 * R22 A / E5c: Contrato de perfis para a tela "Quem está assistindo?".
 * Na etapa 5 o Backend liga aos perfis da conta Crunchyroll (o repositório informa o limite).
 * Nunca expõe senha nem token.
 */
interface PerfisRepositorio {
    val limitePerfis: Int get() = MAX_PERFIS
    fun listar(): List<PerfilUsuario>
    fun atual(): PerfilUsuario
    fun escolher(id: String): PerfilUsuario

    /** Última falha ao falar com a Crunchyroll, para a tela mostrar o popup. */
    val erro: ErroCatalogo? get() = null
    fun tentarDeNovo() {}

    /** Como [tentarDeNovo], mas só volta com a lista já atualizada. */
    suspend fun recarregar() = tentarDeNovo()
    fun limparErro() {}
    fun limpar() {}

    /** Troca de perfil aguardando a resposta; só a tela deve navegar se devolver true. */
    suspend fun escolherEAguardar(id: String): Boolean {
        escolher(id)
        return true
    }

    companion object {
        const val MAX_PERFIS: Int = 5
    }
}

/**
 * Implementação falsa com avatares locais do projeto, iniciais coloridas e gerenciamento em memória.
 */
class PerfisRepositorioFalso(
    perfisIniciais: List<PerfilUsuario> = perfisPadrao(),
    perfilInicialId: String? = null,
    override val limitePerfis: Int = PerfisRepositorio.MAX_PERFIS,
    override val suportaPerfilInfantil: Boolean = true,
    private val permiteApagarPrincipal: Boolean = false,
    private val permiteApagarAtual: Boolean = false,
    private val atrasoRecursosMs: Long = 0L,
    private val atrasoOperacaoMs: Long = 0L,
    private val erroAoListarAvatares: Throwable? = null,
    private val erroAoListarFundos: Throwable? = null,
    private val erroAoSalvar: Throwable? = null,
    private val erroAoApagar: Throwable? = null,
    private val avataresCustom: List<AvatarDisponivel>? = null,
    private val fundosCustom: List<FundoDisponivel>? = null,
) : PerfisRepositorio, PerfisGerenciamento {

    private val lista = mutableStateListOf<PerfilUsuario>().apply {
        addAll(
            perfisIniciais
                .take(limitePerfis.coerceAtLeast(1))
                .ifEmpty { perfisPadrao().take(limitePerfis.coerceAtLeast(1)) },
        )
    }

    private var selecionado by mutableStateOf(
        lista.firstOrNull { it.id == perfilInicialId } ?: lista.first(),
    )

    private var proximoSeq = lista.size + 1

    override fun listar(): List<PerfilUsuario> = lista.toList()

    override fun atual(): PerfilUsuario = selecionado

    override fun escolher(id: String): PerfilUsuario {
        val encontrado = lista.firstOrNull { it.id == id } ?: selecionado
        selecionado = encontrado
        return encontrado
    }

    override fun podeApagar(perfil: PerfilUsuario): Boolean {
        if (lista.size <= 1) return false
        if (!permiteApagarPrincipal && perfil.principal) return false
        if (!permiteApagarAtual && perfil.id == selecionado.id) return false
        return true
    }

    override suspend fun listarAvataresDisponiveis(): List<AvatarDisponivel> {
        if (atrasoRecursosMs > 0L) kotlinx.coroutines.delay(atrasoRecursosMs)
        erroAoListarAvatares?.let { throw it }
        return avataresCustom ?: avataresPadrao()
    }

    override suspend fun listarFundosDisponiveis(): List<FundoDisponivel> {
        if (atrasoRecursosMs > 0L) kotlinx.coroutines.delay(atrasoRecursosMs)
        erroAoListarFundos?.let { throw it }
        return fundosCustom ?: fundosPadrao()
    }

    override suspend fun criarPerfil(dados: DadosPerfilEdicao): PerfilUsuario {
        if (atrasoOperacaoMs > 0L) kotlinx.coroutines.delay(atrasoOperacaoMs)
        erroAoSalvar?.let { throw it }
        val nomeLimpo = dados.nome.trim()
        require(nomeLimpo.isNotEmpty()) { "Nome do perfil não pode ser vazio." }
        if (lista.size >= limitePerfis) {
            throw IllegalStateException("Limite de perfis atingido.")
        }
        val paleta = PALETAS_PERFIL[(proximoSeq - 1) % PALETAS_PERFIL.size]
        val novo = PerfilUsuario(
            id = "perfil_${proximoSeq++}",
            nome = nomeLimpo,
            avatarUrl = dados.avatarUrl,
            inicial = nomeLimpo.firstOrNull()?.uppercase() ?: "?",
            corInicio = paleta.first,
            corFim = paleta.second,
            fundo = dados.fundoUrl,
            infantil = if (suportaPerfilInfantil) dados.infantil else false,
            principal = false,
        )
        lista.add(novo)
        return novo
    }

    override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao): PerfilUsuario {
        if (atrasoOperacaoMs > 0L) kotlinx.coroutines.delay(atrasoOperacaoMs)
        erroAoSalvar?.let { throw it }
        val nomeLimpo = dados.nome.trim()
        require(nomeLimpo.isNotEmpty()) { "Nome do perfil não pode ser vazio." }
        val indice = lista.indexOfFirst { it.id == perfilId }
        if (indice < 0) throw IllegalArgumentException("Perfil não encontrado.")
        val existente = lista[indice]
        val atualizado = existente.copy(
            nome = nomeLimpo,
            avatarUrl = dados.avatarUrl,
            inicial = nomeLimpo.firstOrNull()?.uppercase() ?: existente.inicial,
            fundo = dados.fundoUrl,
            infantil = if (suportaPerfilInfantil) dados.infantil else existente.infantil,
        )
        lista[indice] = atualizado
        if (selecionado.id == atualizado.id) {
            selecionado = atualizado
        }
        return atualizado
    }

    override suspend fun apagarPerfil(perfilId: String) {
        if (atrasoOperacaoMs > 0L) kotlinx.coroutines.delay(atrasoOperacaoMs)
        erroAoApagar?.let { throw it }
        val perfil = lista.firstOrNull { it.id == perfilId }
            ?: throw IllegalArgumentException("Perfil não encontrado.")
        if (!podeApagar(perfil)) {
            throw IllegalStateException("Este perfil não pode ser apagado.")
        }
        lista.removeAll { it.id == perfilId }
        if (selecionado.id == perfilId && lista.isNotEmpty()) {
            selecionado = lista.first()
        }
    }

    companion object {
        private val PALETAS_PERFIL = listOf(
            Color(0xFF5A6BFF) to Color(0xFF9C4DFF),
            Color(0xFFFF6B6B) to Color(0xFFFF9E44),
            Color(0xFF2EC4B6) to Color(0xFF3A86FF),
            Color(0xFFFF9F1C) to Color(0xFFE71D36),
            Color(0xFF7B61FF) to Color(0xFF00C2FF),
        )

        fun avataresPadrao(): List<AvatarDisponivel> = listOf(
            AvatarDisponivel("av1", "Avatar 1", "file:///android_asset/img/pessoa/101922-1.webp"),
            AvatarDisponivel("av2", "Avatar 2", "file:///android_asset/img/pessoa/101922-2.webp"),
            AvatarDisponivel("av3", "Avatar 3", "file:///android_asset/img/pessoa/101922-3.webp"),
            AvatarDisponivel("av4", "Avatar 4", "file:///android_asset/img/pessoa/101922-4.webp"),
            AvatarDisponivel("av5", "Avatar 5", "file:///android_asset/img/pessoa/1-1.webp"),
            AvatarDisponivel("av6", "Avatar 6", "file:///android_asset/img/pessoa/1-2.webp"),
            AvatarDisponivel("av7", "Avatar 7", "file:///android_asset/img/pessoa/1-3.webp"),
            AvatarDisponivel("av8", "Avatar 8", "file:///android_asset/img/pessoa/1-4.webp"),
            AvatarDisponivel("av9", "Avatar 9", "file:///android_asset/img/pessoa/105310-1.webp"),
            AvatarDisponivel("av10", "Avatar 10", "file:///android_asset/img/pessoa/105310-2.webp"),
            AvatarDisponivel("av11", "Avatar 11", "file:///android_asset/img/pessoa/105310-3.webp"),
            AvatarDisponivel("av12", "Avatar 12", "file:///android_asset/img/pessoa/105310-4.webp"),
            AvatarDisponivel("av13", "Avatar 13", "file:///android_asset/img/pessoa/105333-1.webp"),
            AvatarDisponivel("av14", "Avatar 14", "file:///android_asset/img/pessoa/105333-2.webp"),
            AvatarDisponivel("av15", "Avatar 15", "file:///android_asset/img/pessoa/105333-3.webp"),
            AvatarDisponivel("av16", "Avatar 16", "file:///android_asset/img/pessoa/105333-4.webp"),
        )

        fun fundosPadrao(): List<FundoDisponivel> = listOf(
            FundoDisponivel("fn1", "Fundo 1", "file:///android_asset/img/paisagem/101922.webp"),
            FundoDisponivel("fn2", "Fundo 2", "file:///android_asset/img/paisagem/1.webp"),
            FundoDisponivel("fn3", "Fundo 3", "file:///android_asset/img/paisagem/105310.webp"),
            FundoDisponivel("fn4", "Fundo 4", "file:///android_asset/img/paisagem/105333.webp"),
            FundoDisponivel("fn5", "Fundo 5", "file:///android_asset/img/paisagem/113415.webp"),
            FundoDisponivel("fn6", "Fundo 6", "file:///android_asset/img/paisagem/11757.webp"),
            FundoDisponivel("fn7", "Fundo 7", "file:///android_asset/img/paisagem/127230.webp"),
            FundoDisponivel("fn8", "Fundo 8", "file:///android_asset/img/paisagem/136.webp"),
            FundoDisponivel("fn9", "Fundo 9", "file:///android_asset/img/paisagem/137822.webp"),
            FundoDisponivel("fn10", "Fundo 10", "file:///android_asset/img/paisagem/140960.webp"),
            FundoDisponivel("fn11", "Fundo 11", "file:///android_asset/img/paisagem/142770.webp"),
            FundoDisponivel("fn12", "Fundo 12", "file:///android_asset/img/paisagem/150672.webp"),
        )

        fun perfisPadrao(): List<PerfilUsuario> = listOf(
            PerfilUsuario(
                id = "perfil1",
                nome = "Perfil 1",
                avatarUrl = "file:///android_asset/img/pessoa/101922-1.webp",
                inicial = "1",
                corInicio = Color(0xFF5A6BFF),
                corFim = Color(0xFF9C4DFF),
                fundo = "file:///android_asset/img/paisagem/101922.webp",
                principal = true,
            ),
            PerfilUsuario(
                id = "perfil2",
                nome = "Perfil 2",
                avatarUrl = "file:///android_asset/img/pessoa/1-2.webp",
                inicial = "2",
                corInicio = Color(0xFFFF6B6B),
                corFim = Color(0xFFFF9E44),
                fundo = "file:///android_asset/img/paisagem/1.webp",
            ),
            PerfilUsuario(
                id = "perfil3",
                nome = "Perfil 3",
                avatarUrl = "file:///android_asset/img/pessoa/105310-1.webp",
                inicial = "3",
                corInicio = Color(0xFF2EC4B6),
                corFim = Color(0xFF3A86FF),
                fundo = "file:///android_asset/img/paisagem/105310.webp",
            ),
            PerfilUsuario(
                id = "kids",
                nome = "Kids",
                avatarUrl = null,
                inicial = "K",
                corInicio = Color(0xFFFF9F1C),
                corFim = Color(0xFFE71D36),
                fundo = null,
                infantil = true,
            ),
        )
    }
}

val LocalPerfilAtual = staticCompositionLocalOf<PerfilUsuario> {
    PerfisRepositorioFalso.perfisPadrao().first()
}

val LocalAbrirEscolherPerfil = staticCompositionLocalOf<() -> Unit> { {} }

val LocalSairDaConta = staticCompositionLocalOf<() -> Unit> { {} }

val LocalReduzirMovimento = staticCompositionLocalOf { false }

val LocalAoMudarReduzirMovimento = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/**
 * R22 B: Tamanho da legenda exibido nos Ajustes (com prévia) e lido pelo player.
 */
enum class TamanhoLegenda(val rotulo: String, val tamanhoSp: Float) {
    Pequeno("Pequeno", 14f),
    Medio("Médio", 18f),
    Grande("Grande", 23f),
    ;

    companion object {
        fun deNome(nome: String?): TamanhoLegenda =
            entries.firstOrNull { it.name == nome } ?: Medio
    }
}

/**
 * Ajustes 6: estilo de legenda no app (2 opções, sem libass).
 * Tv = segue o que a pessoa configurou na TV (CaptioningManager); Personalizado = cores,
 * fundo, contorno, tamanho e posição escolhidos aqui.
 */
enum class EstiloLegenda(val rotulo: String) {
    Tv("Seguir a TV"),
    Personalizado("Personalizado"),
}

enum class CorTextoLegenda(val rotulo: String, val cor: Long) {
    Branco("Branco", 0xFFFFFFFF),
    Amarelo("Amarelo", 0xFFFFEB3B),
    Ciano("Ciano", 0xFF80DEEA),
}

enum class FundoLegenda(val rotulo: String, val cor: Long, val alfa: Float) {
    Preto80("Preto 80%", 0xFF000000, 0.80f),
    Preto50("Preto 50%", 0xFF000000, 0.50f),
    Cinza60("Cinza 60%", 0xFF333333, 0.60f),
    Nenhum("Sem fundo", 0x00000000, 0f),
}

enum class ContornoLegenda(val rotulo: String) {
    Nenhum("Sem contorno"),
    Contorno("Contorno preto"),
    Sombra("Sombra"),
}

enum class PosicaoLegenda(val rotulo: String, val fracaoBase: Float) {
    Baixa("Baixa", 0.04f),
    Media("Média", 0.10f),
    Alta("Alta", 0.18f),
}

/** Estilo efetivo da legenda; guardado por perfil (Ajustes 6). */
data class EstiloLegendaConfig(
    val estilo: EstiloLegenda = EstiloLegenda.Tv,
    val tamanho: TamanhoLegenda = TamanhoLegenda.Medio,
    val corTexto: CorTextoLegenda = CorTextoLegenda.Branco,
    val fundo: FundoLegenda = FundoLegenda.Preto80,
    val contorno: ContornoLegenda = ContornoLegenda.Contorno,
    val posicao: PosicaoLegenda = PosicaoLegenda.Media,
)

/**
 * R22 B: Preferências persistidas do app (SharedPreferences).
 * Compartilha os valores de avançar e retroceder diretamente com [PreferenciasPlayer].
 */
object PreferenciasApp {
    private const val ARQUIVO = "krunchytv_app_prefs"

    private const val CHAVE_QUALIDADE = "qualidade_padrao"
    private const val CHAVE_PROXIMO_AUTO = "reproduzir_proximo_auto"
    private const val CHAVE_PULAR_ABERTURA_AUTO = "pular_abertura_auto"
    private const val CHAVE_AUDIO_IDIOMA = "idioma_audio"
    private const val CHAVE_LEGENDA_IDIOMA = "idioma_legenda"
    private const val CHAVE_LEGENDA_TAMANHO = "tamanho_legenda"
    private const val CHAVE_REDUZIR_MOVIMENTO = "reduzir_movimento"
    private const val CHAVE_PERFIL_ID = "perfil_atual_id"
    private const val CHAVE_SESSAO_ATIVA = "sessao_ativa"
    private const val CHAVE_HISTORICO_BUSCA = "historico_busca"
    private const val MAX_HISTORICO_BUSCA = 8

    val qualidadesDisponiveis: List<String> = listOf("Automática", "1080p", "720p", "480p")
    val opcoesPuloAjustesSeg: List<Int> = listOf(10, 30)
    /** Padrão dos Ajustes: o app não força idioma, vale o do perfil. */
    const val AUDIO_SEGUIR_PERFIL = "Seguir o perfil"
    val idiomasAudioDisponiveis: List<String> = listOf(
        AUDIO_SEGUIR_PERFIL,
        "Japonês",
        "Português (Brasil)",
        "Inglês",
        "Espanhol",
    )
    val idiomasLegendaDisponiveis: List<String> = listOf(
        "Português (Brasil)",
        "Inglês",
        "Espanhol",
        "Desativadas",
    )

    private fun prefs(contexto: Context) =
        contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    fun lerQualidadePadrao(contexto: Context): String {
        val salva = prefs(contexto).getString(CHAVE_QUALIDADE, "Automática")
        return if (salva in qualidadesDisponiveis) salva!! else "Automática"
    }

    fun salvarQualidadePadrao(contexto: Context, qualidade: String) {
        val segura = if (qualidade in qualidadesDisponiveis) qualidade else "Automática"
        prefs(contexto).edit().putString(CHAVE_QUALIDADE, segura).apply()
    }

    /** F2: últimos termos buscados, do mais recente para o mais antigo. */
    fun lerHistoricoBusca(contexto: Context): List<String> =
        prefs(contexto).getString(CHAVE_HISTORICO_BUSCA, "")
            .orEmpty()
            .split("\n")
            .filter { it.isNotBlank() }

    fun registrarBusca(contexto: Context, termo: String) {
        val limpo = termo.trim()
        if (limpo.isEmpty()) return
        val atual = lerHistoricoBusca(contexto).filterNot { it.equals(limpo, ignoreCase = true) }
        val novo = (listOf(limpo) + atual).take(MAX_HISTORICO_BUSCA)
        prefs(contexto).edit().putString(CHAVE_HISTORICO_BUSCA, novo.joinToString("\n")).apply()
    }

    fun limparHistoricoBusca(contexto: Context) {
        prefs(contexto).edit().remove(CHAVE_HISTORICO_BUSCA).apply()
    }

    fun lerAvancarSeg(contexto: Context): Int = PreferenciasPlayer.lerAvancarSeg(contexto)
    fun salvarAvancarSeg(contexto: Context, segundos: Int) =
        PreferenciasPlayer.salvarAvancarSeg(contexto, segundos)

    fun lerRetrocederSeg(contexto: Context): Int = PreferenciasPlayer.lerRetrocederSeg(contexto)

    fun salvarRetrocederSeg(contexto: Context, segundos: Int) =
        PreferenciasPlayer.salvarRetrocederSeg(contexto, segundos)

    fun lerReproduzirProximoAuto(contexto: Context): Boolean =
        prefs(contexto).getBoolean(CHAVE_PROXIMO_AUTO, true)

    fun salvarReproduzirProximoAuto(contexto: Context, ativo: Boolean) {
        prefs(contexto).edit().putBoolean(CHAVE_PROXIMO_AUTO, ativo).apply()
    }

    fun lerPularAberturaAuto(contexto: Context): Boolean =
        prefs(contexto).getBoolean(CHAVE_PULAR_ABERTURA_AUTO, false)

    fun salvarPularAberturaAuto(contexto: Context, ativo: Boolean) {
        prefs(contexto).edit().putBoolean(CHAVE_PULAR_ABERTURA_AUTO, ativo).apply()
    }

    /** Locale do idioma escolhido nos Ajustes; null em [AUDIO_SEGUIR_PERFIL] ou sem nada salvo. */
    fun localeAudioSalvo(contexto: Context): String? =
        prefs(contexto).getString(CHAVE_AUDIO_IDIOMA, null)?.let(localesPorNome::get)

    /** Nome da tela → locale da Crunchyroll. */
    private val localesPorNome = mapOf(
        "Japonês" to "ja-JP",
        "Português (Brasil)" to "pt-BR",
        "Inglês" to "en-US",
        "Espanhol" to "es-419",
    )

    fun lerIdiomaAudio(contexto: Context): String {
        val salvo = prefs(contexto).getString(CHAVE_AUDIO_IDIOMA, null)
        return if (salvo in idiomasAudioDisponiveis) salvo!! else AUDIO_SEGUIR_PERFIL
    }

    fun salvarIdiomaAudio(contexto: Context, idioma: String) {
        val seguro = if (idioma in idiomasAudioDisponiveis) idioma else AUDIO_SEGUIR_PERFIL
        prefs(contexto).edit().putString(CHAVE_AUDIO_IDIOMA, seguro).apply()
    }

    fun lerIdiomaLegenda(contexto: Context): String {
        val salvo = prefs(contexto).getString(CHAVE_LEGENDA_IDIOMA, "Português (Brasil)")
        return if (salvo in idiomasLegendaDisponiveis) salvo!! else "Português (Brasil)"
    }

    /** Locale da legenda preferida; nulo = "Desativadas". */
    fun localeLegendaSalva(contexto: Context): String? =
        localesPorNome[lerIdiomaLegenda(contexto)]

    /** Sobe a cada gravação do idioma da legenda: o player aberto relê sem consultar o disco a cada redesenho. */
    var versaoLegenda by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun salvarIdiomaLegenda(contexto: Context, idioma: String) {
        val seguro = if (idioma in idiomasLegendaDisponiveis) idioma else "Português (Brasil)"
        prefs(contexto).edit().putString(CHAVE_LEGENDA_IDIOMA, seguro).apply()
        versaoLegenda++
    }

    fun lerTamanhoLegenda(contexto: Context): TamanhoLegenda =
        TamanhoLegenda.deNome(prefs(contexto).getString(CHAVE_LEGENDA_TAMANHO, TamanhoLegenda.Medio.name))

    fun salvarTamanhoLegenda(contexto: Context, tamanho: TamanhoLegenda) {
        prefs(contexto).edit().putString(CHAVE_LEGENDA_TAMANHO, tamanho.name).apply()
    }

    /** Ajustes 6: chaves por perfil (cada perfil tem o seu estilo de legenda). */
    private fun sufixoPerfil(perfilId: String?): String =
        perfilId?.takeIf { it.isNotBlank() }?.let { ":$it" }.orEmpty()

    fun lerEstiloLegenda(contexto: Context, perfilId: String?): EstiloLegendaConfig {
        val p = prefs(contexto)
        val s = sufixoPerfil(perfilId)
        fun texto(chave: String, padrao: String): String =
            p.getString("$chave$s", padrao) ?: padrao
        return EstiloLegendaConfig(
            estilo = EstiloLegenda.entries.firstOrNull {
                it.name == texto("legenda_estilo", EstiloLegenda.Tv.name)
            } ?: EstiloLegenda.Tv,
            tamanho = TamanhoLegenda.deNome(texto("legenda_tamanho_perfil", lerTamanhoLegenda(contexto).name)),
            corTexto = CorTextoLegenda.entries.firstOrNull {
                it.name == texto("legenda_cor_texto", CorTextoLegenda.Branco.name)
            } ?: CorTextoLegenda.Branco,
            fundo = FundoLegenda.entries.firstOrNull {
                it.name == texto("legenda_fundo", FundoLegenda.Preto80.name)
            } ?: FundoLegenda.Preto80,
            contorno = ContornoLegenda.entries.firstOrNull {
                it.name == texto("legenda_contorno", ContornoLegenda.Contorno.name)
            } ?: ContornoLegenda.Contorno,
            posicao = PosicaoLegenda.entries.firstOrNull {
                it.name == texto("legenda_posicao", PosicaoLegenda.Media.name)
            } ?: PosicaoLegenda.Media,
        )
    }

    fun salvarEstiloLegenda(contexto: Context, perfilId: String?, config: EstiloLegendaConfig) {
        val s = sufixoPerfil(perfilId)
        prefs(contexto).edit()
            .putString("legenda_estilo$s", config.estilo.name)
            .putString("legenda_tamanho_perfil$s", config.tamanho.name)
            .putString("legenda_cor_texto$s", config.corTexto.name)
            .putString("legenda_fundo$s", config.fundo.name)
            .putString("legenda_contorno$s", config.contorno.name)
            .putString("legenda_posicao$s", config.posicao.name)
            .apply()
    }

    /** Avisa a cada preferência gravada; devolve como parar de ouvir. */
    fun observar(contexto: Context, aoMudar: () -> Unit): () -> Unit {
        val p = prefs(contexto)
        val ouvinte = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> aoMudar() }
        p.registerOnSharedPreferenceChangeListener(ouvinte)
        return { p.unregisterOnSharedPreferenceChangeListener(ouvinte) }
    }

    fun lerReduzirMovimento(contexto: Context): Boolean =
        prefs(contexto).getBoolean(CHAVE_REDUZIR_MOVIMENTO, false)

    fun salvarReduzirMovimento(contexto: Context, ativo: Boolean) {
        prefs(contexto).edit().putBoolean(CHAVE_REDUZIR_MOVIMENTO, ativo).apply()
    }

    fun lerPerfilAtualId(contexto: Context): String? =
        prefs(contexto).getString(CHAVE_PERFIL_ID, null)

    fun salvarPerfilAtualId(contexto: Context, perfilId: String) {
        prefs(contexto).edit().putString(CHAVE_PERFIL_ID, perfilId).apply()
    }

    fun lerSessaoAtiva(contexto: Context): Boolean =
        prefs(contexto).getBoolean(CHAVE_SESSAO_ATIVA, false)

    fun salvarSessaoAtiva(contexto: Context, ativa: Boolean) {
        prefs(contexto).edit().putBoolean(CHAVE_SESSAO_ATIVA, ativa).apply()
    }

    fun limparTudo(contexto: Context) {
        prefs(contexto).edit().clear().commit()
    }
}
