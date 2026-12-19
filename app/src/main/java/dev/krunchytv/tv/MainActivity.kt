package dev.krunchytv.tv

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowInsetsCompat
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoPreferencias
import dev.krunchytv.tv.dados.AutenticacaoCrunchyroll
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CrunchyrollReproducao
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.CacheNomeOriginalPrefs
import dev.krunchytv.tv.dados.FonteAniList
import dev.krunchytv.tv.dados.NomeOriginalAniList
import dev.krunchytv.tv.dados.FonteStreamCrunchyroll
import dev.krunchytv.tv.dados.PerfisCrunchyroll
import dev.krunchytv.tv.dados.PerfisGerenciamentoCrunchyroll
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.SessoesAbertas
import dev.krunchytv.tv.dados.apagarChavesAntigas
import dev.krunchytv.tv.dados.baixarTextoDeLegenda
import dev.krunchytv.tv.dados.TransporteHttp
import dev.krunchytv.tv.dados.TransporteHttpUrlConnection
import dev.krunchytv.tv.dados.chaveDoKeystore
import dev.krunchytv.tv.dados.identificadorDoDispositivo
import dev.krunchytv.tv.ui.AutenticacaoFalsa
import dev.krunchytv.tv.ui.AutenticacaoReal
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.IntroKrunchyTV
import dev.krunchytv.tv.ui.PerfisReais
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.PreferenciasAvaliacao

/**
 * Limite de velocidade ao SEGURAR uma seta: das repetições do controle só passa uma a cada
 * [intervaloMs]. Toque novo (repeatCount 0) passa sempre.
 */
internal class LimiteRepeticao(private val intervaloMs: Long = 130L) {
    private var ultima = 0L

    fun descartar(tecla: Int, repeticao: Int, quandoMs: Long): Boolean {
        if (tecla !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return false
        if (repeticao > 0 && quandoMs - ultima < intervaloMs) return true
        ultima = quandoMs
        return false
    }
}

class MainActivity : ComponentActivity() {
    private val limiteRepeticao = LimiteRepeticao()

    /**
     * O Compose consome o DOWN do Voltar (AndroidComposeView.dispatchKeyEventPreIme ->
     * FocusOwnerImpl.dispatchKeyEvent) e limpa o foco sem chamar o OnBackPressedDispatcher.
     * Aqui o Voltar é entregue ao dispatcher antes disso, mantendo a ordem dos back
     * handlers, e o teclado do sistema continua recebendo o Voltar quando está visível.
     */
    private var downDoVoltarFoiTratado = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            limiteRepeticao.descartar(event.keyCode, event.repeatCount, event.eventTime)
        ) {
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            val teclado = tecladoVisivel()
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    downDoVoltarFoiTratado = !teclado
                    if (!teclado) return true
                }

                KeyEvent.ACTION_UP -> {
                    val tratar = downDoVoltarFoiTratado && !event.isCanceled
                    downDoVoltarFoiTratado = false
                    if (tratar) {
                        onBackPressedDispatcher.onBackPressed()
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun tecladoVisivel(): Boolean {
        // Janela ainda não anexada: trata como teclado fechado.
        val raiz = window.decorView.rootWindowInsets ?: return false
        val insets = WindowInsetsCompat.toWindowInsetsCompat(raiz, window.decorView)
        return insets.isVisible(WindowInsetsCompat.Type.ime())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KrunchyTVTheme {
                val contexto = LocalContext.current
                val escopo = rememberCoroutineScope()
                // Interruptor de build: no debug voltam os dados falsos; no release (TV)
                // usam-se os repositorios reais. O catalogo segue falso ate a E5b.
                val usarFalsos = BuildConfig.DEBUG

                val sessao = remember {
                    if (usarFalsos) {
                        null
                    } else {
                        val armazenamento = ArmazenamentoPreferencias(contexto)
                        apagarChavesAntigas(armazenamento)
                        SessaoCrunchyroll(
                            transporte = TransporteHttpUrlConnection(),
                            sessaoSegura = SessaoSegura(armazenamento, AesGcmCriptografia(chaveDoKeystore())),
                            clientAuth = BuildConfig.CLIENT_AUTH,
                            deviceId = identificadorDoDispositivo(armazenamento),
                            travaPerfil = BuildConfig.PERFIL_TESTE.ifBlank { null },
                        )
                    }
                }

                val repositorio: Repositorio = remember(sessao) {
                    if (usarFalsos || sessao == null) {
                        RepositorioFalso { nome ->
                            contexto.assets.open(nome).bufferedReader().use { it.readText() }
                        }
                    } else {
                        RepositorioCrunchyroll(
                            ClienteCrunchyroll(TransporteHttpUrlConnection(), sessao),
                            sessao,
                            audioDoApp = { PreferenciasApp.localeAudioSalvo(contexto) },
                            aniListLigado = { PreferenciasAvaliacao.lerFontePadrao(contexto) == "AniList" },
                            nomeOriginalAniList = NomeOriginalAniList(
                                cache = CacheNomeOriginalPrefs(contexto),
                            ),
                        )
                    }
                }

                val perfisRepositorio = remember {
                    if (usarFalsos || sessao == null) {
                        PerfisRepositorioFalso(perfilInicialId = PreferenciasApp.lerPerfilAtualId(contexto))
                    } else {
                        PerfisReais(PerfisCrunchyroll(ClienteCrunchyroll(TransporteHttpUrlConnection(), sessao), sessao), escopo)
                    }
                }

                val autenticacaoRepositorio = remember {
                    if (usarFalsos || sessao == null) {
                        AutenticacaoFalsa()
                    } else {
                        AutenticacaoReal(AutenticacaoCrunchyroll(sessao), escopo)
                    }
                }

                val temSessao = remember {
                    if (usarFalsos || sessao == null) {
                        PreferenciasApp.lerSessaoAtiva(contexto)
                    } else {
                        sessao.temSessao()
                    }
                }

                val perfisGerenciamento = remember(sessao) {
                    if (usarFalsos || sessao == null) {
                        null
                    } else {
                        PerfisGerenciamentoCrunchyroll(
                            ClienteCrunchyroll(TransporteHttpUrlConnection(), sessao),
                            limiteDaConta = { perfisRepositorio.limitePerfis },
                            perfilAtivo = { perfisRepositorio.atual().id },
                        )
                    }
                }

                val fonteStream = remember(sessao) {
                    if (usarFalsos || sessao == null) {
                        null
                    } else {
                        FonteStreamCrunchyroll(
                            ClienteCrunchyroll(TransporteHttpUrlConnection(), sessao),
                            sessao,
                            abertas = SessoesAbertas(
                                ArmazenamentoPreferencias(contexto),
                                AesGcmCriptografia(chaveDoKeystore()),
                            ),
                            baixarLegenda = ::baixarTextoDeLegenda,
                        )
                    }
                }

                val extrasReproducao = remember(sessao) {
                    criarExtrasReproducao(sessao, usarFalsos)
                }

                App(
                    repositorio = repositorio,
                    aoSair = { finish() },
                    perfisRepositorio = perfisRepositorio,
                    iniciarNaEscolhaDePerfil = temSessao,
                    iniciarNoLogin = !temSessao,
                    autenticacaoRepositorio = autenticacaoRepositorio,
                    perfisGerenciamento = perfisGerenciamento,
                    fonteStream = fonteStream,
                    extrasReproducao = extrasReproducao,
                    aoSairDaConta = {
                        sessao?.sair()
                        perfisGerenciamento?.limpar()
                    },
                )
                // Intro curta de abertura; puramente visual, não bloqueia o foco do app.
                IntroKrunchyTV()
            }
        }
    }
}

internal fun criarExtrasReproducao(
    sessao: SessaoCrunchyroll?,
    usarFalsos: Boolean,
    transporte: TransporteHttp = TransporteHttpUrlConnection(),
): ExtrasReproducao? {
    if (usarFalsos || sessao == null) return null
    val cliente = ClienteCrunchyroll(transporte, sessao)
    return CrunchyrollReproducao(
        crunchyroll = cliente::get,
        anilist = FonteAniList { "{}" },
    )
}
