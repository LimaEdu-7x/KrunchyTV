package dev.krunchytv.tv

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.withFrameNanos
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import dev.krunchytv.tv.dados.ExtrasReproducao
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.PublicadorWatchNext
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.AutenticacaoFalsa
import dev.krunchytv.tv.ui.AutenticacaoRepositorio
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.CurvaMovimento
import dev.krunchytv.tv.ui.LocalAbrirEscolherPerfil
import dev.krunchytv.tv.ui.LocalConsultaVisto
import dev.krunchytv.tv.ui.LocalAoMudarReduzirMovimento
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.LocalSairDaConta
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorio
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaEmConstrucao
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.TelaGenero
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaLogin
import dev.krunchytv.tv.ui.TelaMinhaArea
import androidx.compose.runtime.rememberCoroutineScope
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.launch

@Composable
fun App(
    repositorio: Repositorio,
    aoSair: () -> Unit,
    perfisRepositorio: PerfisRepositorio = remember { PerfisRepositorioFalso() },
    perfisGerenciamento: PerfisGerenciamento? = perfisRepositorio as? PerfisGerenciamento,
    iniciarNaEscolhaDePerfil: Boolean = false,
    autenticacaoRepositorio: AutenticacaoRepositorio = remember { AutenticacaoFalsa() },
    iniciarNoLogin: Boolean = false,
    relogioLogin: () -> Long = System::currentTimeMillis,
    aoSairDaConta: () -> Unit = {},
    fonteStream: FonteStream? = null,
    extrasReproducao: ExtrasReproducao? = null,
    episodioSolicitado: String? = null,
    sequenciaDeepLink: Int = 0,
    publicadorWatchNext: PublicadorWatchNext? = null,
) {
    val contexto = LocalContext.current
    val escopoApp = rememberCoroutineScope()
    var aba by rememberSaveable { mutableStateOf(Aba.Inicio) }
    var pilhaTexto by rememberSaveable { mutableStateOf("") }
    val pilha = remember(pilhaTexto) {
        if (pilhaTexto.isEmpty()) emptyList() else pilhaTexto.split("|")
    }

    var mostrarLogin by rememberSaveable { mutableStateOf(iniciarNoLogin) }
    var episodioPendente by rememberSaveable { mutableStateOf(episodioSolicitado) }
    var ultimaSolicitacaoProcessada by remember { mutableIntStateOf(-1) }
    var mostrarEscolhaPerfil by rememberSaveable { mutableStateOf(!iniciarNoLogin && iniciarNaEscolhaDePerfil) }
    var escolhaPerfilEhInicial by rememberSaveable { mutableStateOf(!iniciarNoLogin && iniciarNaEscolhaDePerfil) }
    var perfilAtual by remember(perfisRepositorio) { mutableStateOf(perfisRepositorio.atual()) }
    var transicaoEntradaSeq by remember { mutableIntStateOf(0) }
    var reduzirMovimento by remember(contexto) {
        mutableStateOf(PreferenciasApp.lerReduzirMovimento(contexto))
    }

    val estadoTelas = rememberSaveableStateHolder()
    // R21 B2: contador por aba incrementado quando o usuário escolhe no menu a aba em que já está
    // (inclusive voltando de um anime/gênero para a mesma aba), levando ao topo e ao 1º item/banner.
    val sinalTopoPorAba = remember { mutableStateMapOf<Aba, Int>() }

    // R22 A: transição leve (fade + escala 200 ms, como A2) ao entrar no Início após escolher perfil.
    val entradaConteudo = remember { Animatable(1f) }
    LaunchedEffect(transicaoEntradaSeq, reduzirMovimento) {
        if (transicaoEntradaSeq > 0) {
            if (reduzirMovimento) {
                entradaConteudo.snapTo(1f)
            } else {
                entradaConteudo.snapTo(0f)
                entradaConteudo.animateTo(1f, tween(200, easing = CurvaMovimento))
            }
        }
    }

    LaunchedEffect(sequenciaDeepLink, episodioSolicitado, episodioPendente, mostrarLogin, mostrarEscolhaPerfil, perfilAtual.id, repositorio) {
        if (sequenciaDeepLink != ultimaSolicitacaoProcessada) {
            ultimaSolicitacaoProcessada = sequenciaDeepLink
            episodioPendente = episodioSolicitado
        }
        val id = episodioPendente ?: return@LaunchedEffect
        if (!podeResolverDeepLink(mostrarLogin, mostrarEscolhaPerfil)) return@LaunchedEffect
        val itens = buildList {
            runCatching { repositorio.continuar() }.getOrDefault(emptyList())
                .forEach { add(it.anime to it.episodio) }
            for (pagina in 1..10) {
                val historico = runCatching { repositorio.historicoEpisodios(pagina) }.getOrDefault(emptyList())
                if (historico.isEmpty()) break
                addAll(historico.map { it.anime to it.episodio })
                if (any { it.second.id == id }) break
            }
        }
        val destino = destinoPlayerDoEpisodio(id, itens)
        if (destino != null) {
            aba = Aba.Inicio
            pilhaTexto = destino
        }
        episodioPendente = null
    }

    val fadePagina = lembrarFadeDePagina(pilhaTexto to aba, reduzirMovimento)

    fun empilhar(destino: String) {
        pilhaTexto = if (pilhaTexto.isEmpty()) destino else "$pilhaTexto|$destino"
    }

    fun desempilhar() {
        if (pilha.isNotEmpty()) {
            estadoTelas.removeState("pilha:${pilha.lastIndex}:${pilha.last()}")
        }
        pilhaTexto = if ("|" in pilhaTexto) pilhaTexto.substringBeforeLast("|") else ""
    }

    fun abrirAnimeFechandoPlayer(animeId: String) {
        val alvo = "anime:$animeId"
        val anterior = if (pilha.size >= 2) pilha[pilha.lastIndex - 1] else null
        desempilhar()
        if (anterior != alvo) {
            empilhar(alvo)
        }
    }

    fun limparPilha() {
        pilha.forEachIndexed { indice, destino ->
            estadoTelas.removeState("pilha:$indice:$destino")
        }
        pilhaTexto = ""
    }

    fun escolherAba(novaAba: Aba) {
        if (novaAba == aba) {
            sinalTopoPorAba[novaAba] = (sinalTopoPorAba[novaAba] ?: 0) + 1
        } else if (aba == Aba.Buscar || aba == Aba.Ajustes) {
            // Sair da aba Buscar ou Ajustes e voltar começa do zero (texto, resultados,
            // rolagem). Abrir um anime pela busca não passa por aqui, então Voltar mantém a busca.
            estadoTelas.removeState("aba:${aba.name}")
        }
        aba = novaAba
        limparPilha()
    }

    val abrirEscolhaPerfil: () -> Unit = {
        escolhaPerfilEhInicial = false
        mostrarEscolhaPerfil = true
    }

    val sairDaConta: () -> Unit = {
        autenticacaoRepositorio.cancelar()
        perfisRepositorio.limpar()
        aoSairDaConta()
        PreferenciasApp.salvarSessaoAtiva(contexto, false)
        // O cache de telas é do perfil que saiu: nada dele pode aparecer no próximo login.
        CacheTelas.limpar()
        limparPilha()
        aba = Aba.Inicio
        mostrarEscolhaPerfil = false
        escolhaPerfilEhInicial = false
        mostrarLogin = true
    }

    BackHandler(enabled = !mostrarLogin && !mostrarEscolhaPerfil) {
        when {
            pilha.isNotEmpty() -> desempilhar()
            aba != Aba.Inicio -> aba = Aba.Inicio
            // R20 A4: Voltar nunca fecha o app na raiz do Início; sair só com botão Home.
            else -> Unit
        }
    }

    CompositionLocalProvider(
        LocalConsultaVisto provides remember(repositorio) { { id: String -> repositorio.visto(id) } },
        LocalPerfilAtual provides perfilAtual,
        LocalAbrirEscolherPerfil provides abrirEscolhaPerfil,
        LocalSairDaConta provides sairDaConta,
        LocalReduzirMovimento provides reduzirMovimento,
        LocalAoMudarReduzirMovimento provides { ativo ->
            reduzirMovimento = ativo
            PreferenciasApp.salvarReduzirMovimento(contexto, ativo)
        },
    ) {
        // R15-1 + R18-10: cada tela/Chassi já desenha Cores.fundo; apenas a tela visível no topo
        // fica composta, soltando bitmaps e listas das telas fora de cena enquanto SaveableStateHolder
        // preserva o foco e a rolagem para voltar ao mesmo lugar.
        Box(Modifier.fillMaxSize()) {
            if (mostrarLogin) {
                TelaLogin(
                    autenticacaoRepositorio = autenticacaoRepositorio,
                    relogio = relogioLogin,
                    aoAutorizar = {
                        PreferenciasApp.salvarSessaoAtiva(contexto, true)
                        mostrarLogin = false
                        escolhaPerfilEhInicial = true
                        mostrarEscolhaPerfil = true
                    },
                )
            } else if (mostrarEscolhaPerfil) {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisRepositorio,
                    perfisGerenciamento = perfisGerenciamento,
                    telaInicial = escolhaPerfilEhInicial,
                    aoEscolherPerfil = { escolhido ->
                        escopoApp.launch {
                            // Só navega depois que a troca de perfil deu certo.
                            if (perfisRepositorio.escolherEAguardar(escolhido.id)) {
                                if (escolhaPerfilEhInicial) {
                                    publicadorWatchNext?.aoAbrirApp()
                                } else {
                                    publicadorWatchNext?.aoTrocarPerfil()
                                }
                                // Troca de perfil: o cache de telas do perfil anterior não pode aparecer.
                                CacheTelas.limpar()
                                perfilAtual = perfisRepositorio.atual()
                                PreferenciasApp.salvarPerfilAtualId(contexto, perfilAtual.id)
                                mostrarEscolhaPerfil = false
                                escolhaPerfilEhInicial = false
                                limparPilha()
                                aba = Aba.Inicio
                                transicaoEntradaSeq++
                            }
                        }
                    },
                    aoAtualizarPerfilAtual = { atualizado ->
                        perfilAtual = atualizado
                        PreferenciasApp.salvarPerfilAtualId(contexto, atualizado.id)
                    },
                    aoVoltar = {
                        if (!escolhaPerfilEhInicial) {
                            mostrarEscolhaPerfil = false
                        }
                    },
                    aoIrParaLogin = sairDaConta,
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = entradaConteudo.value
                            alpha = p * fadePagina.value
                            val s = if (reduzirMovimento) 1f else 0.98f + 0.02f * p
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    if (pilha.isEmpty()) {
                        estadoTelas.SaveableStateProvider("aba:${aba.name}") {
                            TelaDaAba(
                                aba = aba,
                                ativa = true,
                                repositorio = repositorio,
                                sinalVoltarAoTopo = sinalTopoPorAba[aba] ?: 0,
                                aoEscolherAba = ::escolherAba,
                                aoAbrirAnime = { empilhar("anime:$it") },
                                aoAbrirGenero = { empilhar("genero:$it") },
                                aoAbrirPlayer = { animeId, episodioId -> empilhar("player:$animeId:$episodioId") },
                            )
                        }
                    } else {
                        val indiceTopo = pilha.lastIndex
                        val destinoTopo = pilha[indiceTopo]
                        estadoTelas.SaveableStateProvider("pilha:$indiceTopo:$destinoTopo") {
                            TelaDaPilha(
                                destino = destinoTopo,
                                ativa = true,
                                abaAtiva = aba,
                                repositorio = repositorio,
                                aoEscolherAba = ::escolherAba,
                                aoAbrirAnime = { empilhar("anime:$it") },
                                aoAbrirAnimeDoPlayer = ::abrirAnimeFechandoPlayer,
                                aoAbrirPlayer = { animeId, episodioId -> empilhar("player:$animeId:$episodioId") },
                                aoVoltar = ::desempilhar,
                                fonteStream = fonteStream,
                                extrasReproducao = extrasReproducao,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun podeResolverDeepLink(mostrarLogin: Boolean, mostrarEscolhaPerfil: Boolean): Boolean =
    !mostrarLogin && !mostrarEscolhaPerfil

internal fun destinoPlayerDoEpisodio(
    episodioId: String,
    itens: Iterable<Pair<dev.krunchytv.tv.dados.Anime, dev.krunchytv.tv.dados.Episodio>>,
): String? = itens.firstOrNull { it.second.id == episodioId }
    ?.let { "player:${it.first.id}:${it.second.id}" }

/**
 * Fade entre páginas. A página nova já nasce transparente e a animação espera a 1ª composição
 * (pesada no Início): antes ela piscava opaca e o fade era consumido pelo quadro longo.
 */
@Composable
internal fun lembrarFadeDePagina(pagina: Any, reduzirMovimento: Boolean): Animatable<Float, AnimationVector1D> {
    var primeiraPagina by remember { mutableStateOf(true) }
    val fade = remember(pagina, reduzirMovimento) {
        Animatable(if (primeiraPagina || reduzirMovimento) 1f else 0f)
    }
    LaunchedEffect(fade) {
        primeiraPagina = false
        if (fade.value < 1f) {
            withFrameNanos {}
            withFrameNanos {}
            fade.animateTo(1f, tween(250, easing = CurvaMovimento))
        }
    }
    return fade
}

@Composable
private fun TelaDaAba(
    aba: Aba,
    ativa: Boolean,
    repositorio: Repositorio,
    sinalVoltarAoTopo: Int,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirGenero: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
) {
    when (aba) {
        Aba.Buscar -> TelaBuscar(
            repositorio = repositorio,
            ativa = ativa,
            abaAtiva = aba,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
            aoEscolherAba = aoEscolherAba,
            aoAbrirAnime = aoAbrirAnime,
            aoAbrirGenero = aoAbrirGenero,
        )

        Aba.Inicio -> TelaInicio(
            repositorio = repositorio,
            ativa = ativa,
            abaAtiva = aba,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
            aoEscolherAba = aoEscolherAba,
            aoAbrirAnime = aoAbrirAnime,
            aoAbrirGenero = aoAbrirGenero,
            aoAbrirPlayer = aoAbrirPlayer,
        )

        Aba.Generos -> TelaGeneros(
            repositorio = repositorio,
            ativa = ativa,
            abaAtiva = aba,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
            aoEscolherAba = aoEscolherAba,
            aoAbrirGenero = aoAbrirGenero,
            aoAbrirAnime = aoAbrirAnime,
        )

        Aba.MinhaArea -> TelaMinhaArea(
            repositorio = repositorio,
            ativa = ativa,
            abaAtiva = aba,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
            aoEscolherAba = aoEscolherAba,
            aoAbrirAnime = aoAbrirAnime,
            aoAbrirPlayer = aoAbrirPlayer,
        )

        Aba.Ajustes -> TelaAjustes(
            repositorio = repositorio,
            abaAtiva = aba,
            ativa = ativa,
            sinalVoltarAoTopo = sinalVoltarAoTopo,
            aoEscolherAba = aoEscolherAba,
        )
    }
}

@Composable
private fun TelaDaPilha(
    destino: String,
    ativa: Boolean,
    abaAtiva: Aba,
    repositorio: Repositorio,
    aoEscolherAba: (Aba) -> Unit,
    aoAbrirAnime: (String) -> Unit,
    aoAbrirAnimeDoPlayer: (String) -> Unit,
    aoAbrirPlayer: (String, String) -> Unit,
    aoVoltar: () -> Unit,
    fonteStream: FonteStream? = null,
    extrasReproducao: ExtrasReproducao? = null,
) {
    when {
        destino.startsWith("genero:") -> TelaGenero(
            generoId = destino.removePrefix("genero:"),
            repositorio = repositorio,
            ativa = ativa,
            aoAbrirAnime = aoAbrirAnime,
            aoVoltar = aoVoltar,
        )

        destino.startsWith("anime:") -> TelaAnime(
            repositorio = repositorio,
            animeId = destino.removePrefix("anime:"),
            aoAbrirPlayer = aoAbrirPlayer,
            aoAbrirAnime = aoAbrirAnime,
            abaAtiva = abaAtiva,
            aoEscolherAba = aoEscolherAba,
            ativa = ativa,
        )

        destino.startsWith("player:") -> {
            val partes = destino.removePrefix("player:").split(":")
            if (partes.size >= 2) {
                TelaPlayer(
                    repositorio = repositorio,
                    animeId = partes[0],
                    episodioId = partes[1],
                    aoAbrirAnime = aoAbrirAnimeDoPlayer,
                    fonteStream = fonteStream,
                    extrasReproducao = extrasReproducao,
                )
            }
        }

        else -> TelaEmConstrucao(aba = Aba.Inicio, aoEscolherAba = {}, titulo = destino)
    }
}
