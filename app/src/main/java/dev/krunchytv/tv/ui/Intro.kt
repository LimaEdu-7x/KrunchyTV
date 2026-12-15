package dev.krunchytv.tv.ui

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.exoplayer.ExoPlayer
import dev.krunchytv.tv.R
import kotlinx.coroutines.delay

/** Quanto a logo parada fica na tela quando o vídeo falha. */
private const val LOGO_APOS_FALHA_MS = 1_000L

/**
 * Abertura ao abrir o app: vídeo de 2,8 s (com som) sobre o fundo do app, depois fade de 400 ms.
 * Regra única: a abertura acabou, por qualquer caminho (fim, limite, erro, ON_PAUSE/ON_STOP), o
 * player é liberado na hora, uma só vez, sem esperar o fade (em segundo plano o Compose não anima).
 * Erro: o vídeo sai da composição e a logo aparece parada por 1 s. Não repete ao recriar a
 * Activity nem ao voltar do segundo plano. [criarPlayer] existe para os testes.
 */
@OptIn(UnstableApi::class)
@Composable
fun IntroKrunchyTV(
    limiteMs: Long = 5_000L,
    criarPlayer: (Context) -> Player = ::playerDeAbertura,
) {
    val contexto = LocalContext.current
    val dono = LocalLifecycleOwner.current
    var consumida by rememberSaveable { mutableStateOf(false) }
    var visivel by remember { mutableStateOf(!consumida) }
    var falhou by remember { mutableStateOf(false) }
    val abertura = remember { if (visivel) AberturaPlayer(criarPlayer(contexto)) else null }
    val textura = remember { TextureView(contexto) }
    fun encerrar() {
        abertura?.liberar()
        visivel = false
    }
    LaunchedEffect(Unit) { consumida = true }
    LaunchedEffect(Unit) {
        delay(limiteMs)
        encerrar()
    }
    LaunchedEffect(falhou) {
        if (falhou) {
            delay(LOGO_APOS_FALHA_MS)
            encerrar()
        }
    }
    if (abertura != null) {
        DisposableEffect(abertura) {
            val player = abertura.player
            val ouvinte = object : Player.Listener {
                override fun onPlaybackStateChanged(estado: Int) {
                    if (estado == Player.STATE_ENDED) encerrar()
                }

                override fun onPlayerError(erro: PlaybackException) {
                    abertura.liberar()
                    falhou = true
                }
            }
            // Sair da tela: o som para e o decodificador volta já, sem depender da animação.
            val observador = LifecycleEventObserver { _, evento ->
                if (evento == Lifecycle.Event.ON_PAUSE || evento == Lifecycle.Event.ON_STOP) encerrar()
            }
            player.addListener(ouvinte)
            player.setVideoTextureView(textura)
            player.prepare()
            player.play()
            dono.lifecycle.addObserver(observador)
            onDispose {
                dono.lifecycle.removeObserver(observador)
                abertura.liberar()
            }
        }
    }
    AnimatedVisibility(
        visible = visivel,
        exit = fadeOut(tween(400)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Cores.fundo)
                .testTag("intro:fundo"),
            contentAlignment = Alignment.Center,
        ) {
            // TextureView (SurfaceView ignora o alpha do fade; PlayerView pinta obturador preto).
            // Antes do 1º quadro é transparente: aparece o fundo. Depois da liberação o último
            // quadro pode ou não ficar durante o fade: conferir na TV.
            // shortcut: preenche a tela (vídeo 16:9, TV é 16:9); em outra proporção esticaria.
            if (!falhou) AndroidView(factory = { textura }, modifier = Modifier.fillMaxSize().testTag("intro:video"))
            if (falhou) LogoKrunchyTV(Modifier.testTag("intro:logo"))
        }
    }
}

/** Libera o player no máximo uma vez, qualquer que seja o caminho que acabou a abertura. */
private class AberturaPlayer(val player: Player) {
    private var liberado = false

    fun liberar() {
        if (!liberado) {
            liberado = true
            player.release()
        }
    }
}

@OptIn(UnstableApi::class)
private fun playerDeAbertura(contexto: Context): Player =
    ExoPlayer.Builder(contexto).build().apply {
        setMediaItem(MediaItem.fromUri(RawResourceDataSource.buildRawResourceUri(R.raw.abertura_krunchytv)))
        repeatMode = Player.REPEAT_MODE_OFF
    }

/** Logo do app (vetor pronto em res/drawable). */
@Composable
fun LogoKrunchyTV(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.logo_krunchytv),
        contentDescription = "KrunchyTV",
        modifier = modifier,
    )
}
