package dev.krunchytv.tv

import android.net.Uri
import android.view.KeyEvent
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.ui.executarSeekEncaminhado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MidiaContinuarTest {
    @Test
    fun comandosDeMidiaMapeiamPlayPauseSeekENext() {
        assertEquals(ComandoTeclaMidia.PLAY_PAUSE, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(ComandoTeclaMidia.PLAY, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(ComandoTeclaMidia.PAUSE, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(ComandoTeclaMidia.AVANCAR, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
        assertEquals(ComandoTeclaMidia.VOLTAR, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals(ComandoTeclaMidia.PROXIMO, comandoTeclaMidia(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertNull(comandoTeclaMidia(KeyEvent.KEYCODE_DPAD_CENTER))
    }

    @Test
    fun deepLinkAceitaSomenteContratoKrunchyTvAssistir() {
        assertEquals("ep 42", episodioDoDeepLink(Uri.parse("krunchytv://assistir?episodio=ep%2042")))
        assertNull(episodioDoDeepLink(Uri.parse("https://assistir?episodio=ep1")))
        assertNull(episodioDoDeepLink(Uri.parse("krunchytv://outro?episodio=ep1")))
        assertNull(episodioDoDeepLink(Uri.parse("krunchytv://assistir")))
    }

    @Test
    fun deeplinkResolveAnimeEpisodioPeloHistoricoDoPerfil() {
        val anime = Anime("anime-1", "Série", "", 2026, emptyList(), "14", false, false, "", "")
        val episodio = Episodio("ep-2", anime.id, 1, 2, "Dois", 1200, "", progressoSeg = 318)
        val anterior = Episodio("ep-1", anime.id, 1, 1, "Um", 1200, "")

        assertEquals("player:anime-1:ep-2", destinoPlayerDoEpisodio("ep-2", listOf(anime to anterior, anime to episodio)))
        assertNull(destinoPlayerDoEpisodio("ausente", listOf(anime to episodio)))
    }

    @Test
    fun deeplinkEsperaLoginESelecaoDePerfilAntesDeAbrir() {
        assertEquals(false, podeResolverDeepLink(mostrarLogin = true, mostrarEscolhaPerfil = false))
        assertEquals(false, podeResolverDeepLink(mostrarLogin = false, mostrarEscolhaPerfil = true))
        assertEquals(true, podeResolverDeepLink(mostrarLogin = false, mostrarEscolhaPerfil = false))
    }

    @Test
    fun intentNovoSubstituiSolicitacaoMesmoComActivityAtiva() {
        val primeira = proximaSolicitacaoDeepLink(
            SolicitacaoDeepLink(null, 0),
            Uri.parse("krunchytv://assistir?episodio=ep-1"),
        )
        val segunda = proximaSolicitacaoDeepLink(
            primeira,
            Uri.parse("krunchytv://assistir?episodio=ep-2"),
        )

        assertEquals("ep-2", segunda.episodioId)
        assertEquals(primeira.sequencia + 1, segunda.sequencia)
        assertEquals("player:anime-2:ep-2", destinoPlayerDoEpisodio("ep-2", listOf(animeComId("anime-2") to episodioComIds("anime-2", "ep-2"))))
    }

    @Test
    fun seekRecebidoPelaSessaoExecutaLogicaUmaVezSemReencaminhar() {
        var quantidadeBuscas = 0
        var alvo = -1L
        val futuro = executarSeekEncaminhado(17_000L) { posicao ->
            quantidadeBuscas++
            alvo = posicao
        }

        assertEquals(1, quantidadeBuscas)
        assertEquals(17_000L, alvo)
        assertEquals(true, futuro.isDone)
    }

    private fun animeComId(id: String) = Anime(id, "Série", "", 2026, emptyList(), "14", false, false, "", "")
    private fun episodioComIds(animeId: String, episodioId: String) = Episodio(episodioId, animeId, 1, 2, "Dois", 1200, "", progressoSeg = 318)
}
