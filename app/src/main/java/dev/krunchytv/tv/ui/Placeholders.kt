package dev.krunchytv.tv.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester

/**
 * R20 B4 + R21 F1 + R21b-3: Preferência persistida da fonte principal de avaliação exibida nos cartões de episódio.
 * Padrão: Crunchyroll (AniList desligado até ser escolhido). Só entra na lista fonte com dado real; uma preferência antiga fora dela cai no padrão.
 */
object PreferenciasAvaliacao {
    private const val ARQUIVO = "krunchytv_avaliacao_prefs"
    private const val CHAVE_FONTE = "fonte_padrao"
    const val FONTE_PADRAO: String = "Crunchyroll"
    val fontesDisponiveis: List<String> = listOf("AniList", "Crunchyroll")

    /** Sobe a cada gravação: quem lê a fonte numa composição se redesenha na hora. */
    private var versao by androidx.compose.runtime.mutableIntStateOf(0)

    fun lerFontePadrao(contexto: Context): String {
        versao
        val salva = contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)
            .getString(CHAVE_FONTE, FONTE_PADRAO)
        return if (salva in fontesDisponiveis) salva!! else FONTE_PADRAO
    }

    fun salvarFontePadrao(contexto: Context, fonte: String) {
        val segura = if (fonte in fontesDisponiveis) fonte else FONTE_PADRAO
        contexto.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)
            .edit()
            .putString(CHAVE_FONTE, segura)
            .apply()
        versao++
    }
}

/**
 * R21 F1: Contrato para armazenamento cifrado de chaves opcionais de API (AniDB, Trakt).
 * Na etapa 5 o Backend fornece a implementação cifrada (Android Keystore / EncryptedSharedPreferences).
 * Nunca expõe nem registra a chave completa em texto claro.
 */
interface ArmazenamentoChavesAvaliacao {
    fun temChave(provedor: String): Boolean
    fun chaveMascarada(provedor: String): String?
    fun salvarChave(provedor: String, chave: String)
    fun removerChave(provedor: String)
}

/**
 * Implementação local da etapa 4 (guarda apenas em memória da sessão sem gravar segredo em texto claro).
 */
class ArmazenamentoChavesAvaliacaoMemoria : ArmazenamentoChavesAvaliacao {
    private val chaves = mutableMapOf<String, String>()

    override fun temChave(provedor: String): Boolean = !chaves[provedor].isNullOrBlank()

    override fun chaveMascarada(provedor: String): String? {
        val valor = chaves[provedor]?.takeIf { it.isNotBlank() } ?: return null
        return mascararChaveApi(valor)
    }

    override fun salvarChave(provedor: String, chave: String) {
        val limpa = chave.trim()
        if (limpa.isEmpty()) {
            chaves.remove(provedor)
        } else {
            chaves[provedor] = limpa
        }
    }

    override fun removerChave(provedor: String) {
        chaves.remove(provedor)
    }
}

internal fun mascararChaveApi(chave: String): String {
    val limpa = chave.trim()
    if (limpa.isEmpty()) return ""
    return if (limpa.length <= 4) {
        "••••••••"
    } else {
        "••••••••" + limpa.takeLast(4)
    }
}

val LocalArmazenamentoChavesAvaliacao = staticCompositionLocalOf<ArmazenamentoChavesAvaliacao> {
    ArmazenamentoChavesAvaliacaoMemoria()
}

/** Tela temporária das abas que ainda não foram implementadas. */
@Composable
fun TelaEmConstrucao(
    aba: Aba,
    aoEscolherAba: (Aba) -> Unit,
    titulo: String? = null,
) {
    val focoAtivo = remember { FocusRequester() }
    Chassi(
        abaAtiva = aba,
        aoEscolherAba = aoEscolherAba,
        menuAberto = false,
        aoFecharMenu = {},
        pilulaVisivel = { true },
        focoAbaAtiva = focoAtivo,
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = Formas.margemHorizontal), contentAlignment = Alignment.Center) {
            Texto(titulo ?: "${aba.rotulo} em construção", Textos.tituloTela)
        }
    }
}
