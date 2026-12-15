package dev.krunchytv.tv.ui

/**
 * E5c: Avatar disponível para escolha no editor de perfil.
 */
data class AvatarDisponivel(
    val id: String,
    val nome: String,
    val url: String,
)

/**
 * E5c: Fundo 16:9 disponível para escolha no editor de perfil.
 */
data class FundoDisponivel(
    val id: String,
    val nome: String,
    val url: String,
    /** Versão pequena (360x115) para a grade; a [url] grande serve à prévia. */
    val miniatura: String = url,
)

/** Grupo do catálogo da Crunchyroll (uma série ou coleção), na ordem em que ela manda. */
data class CategoriaAvatares(val nome: String, val avatares: List<AvatarDisponivel>)

data class CategoriaFundos(val nome: String, val fundos: List<FundoDisponivel>)

/**
 * E5c: Dados submetidos ao criar ou editar um perfil.
 *
 * [fundoUrl] null significa "Padrão": ao editar, remove o fundo que o perfil tiver. Para manter
 * o fundo atual, mande a URL dele. Já [avatarUrl] null não muda o avatar.
 */
data class DadosPerfilEdicao(
    val nome: String,
    val avatarUrl: String?,
    val fundoUrl: String?,
    val infantil: Boolean = false,
)

/**
 * E5c: Contrato local para gerenciamento de perfis (criar, editar nome/avatar/fundo/infantil,
 * apagar, listar avatares e fundos disponíveis). O Backend ligará a implementação real da API.
 */
interface PerfisGerenciamento {
    val limitePerfis: Int get() = PerfisRepositorio.MAX_PERFIS
    val suportaPerfilInfantil: Boolean get() = true

    /** Retorna false para perfil principal ou atual quando a API não permitir apagar. */
    fun podeApagar(perfil: PerfilUsuario): Boolean = !perfil.principal

    suspend fun listarAvataresDisponiveis(): List<AvatarDisponivel>
    suspend fun listarFundosDisponiveis(): List<FundoDisponivel>

    suspend fun avataresPorCategoria(): List<CategoriaAvatares> =
        listarAvataresDisponiveis().takeIf { it.isNotEmpty() }
            ?.let { listOf(CategoriaAvatares("Todos", it)) }.orEmpty()

    suspend fun fundosPorCategoria(): List<CategoriaFundos> =
        listarFundosDisponiveis().takeIf { it.isNotEmpty() }
            ?.let { listOf(CategoriaFundos("Todos", it)) }.orEmpty()
    suspend fun criarPerfil(dados: DadosPerfilEdicao): PerfilUsuario
    suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao): PerfilUsuario
    suspend fun apagarPerfil(perfilId: String)
}
