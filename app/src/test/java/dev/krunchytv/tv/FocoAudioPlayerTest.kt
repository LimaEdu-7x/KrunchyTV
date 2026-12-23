package dev.krunchytv.tv

import android.content.Context
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import dev.krunchytv.tv.ui.configuracaoFocoDeAudioDeVideo
import dev.krunchytv.tv.ui.configurarFocoDeAudioDeVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocoAudioPlayerTest {
    @Test
    fun playerRealUsaFocoAutomaticoPermanenteParaAudioDeFilme() {
        val contexto = org.robolectric.RuntimeEnvironment.getApplication() as Context
        val player = ExoPlayer.Builder(contexto).build()
        try {
            val config = configuracaoFocoDeAudioDeVideo()
            configurarFocoDeAudioDeVideo(player)

            assertTrue("o ExoPlayer precisa gerenciar foco ao iniciar/parar", config.tratarFocoAutomaticamente)
            assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
            assertEquals(C.AUDIO_CONTENT_TYPE_MOVIE, player.audioAttributes.contentType)
        } finally {
            player.release()
        }
    }
}
