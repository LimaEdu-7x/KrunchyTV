package dev.krunchytv.tv.dados

import androidx.tvprovider.media.tv.TvContractCompat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PublicadorWatchNextTest {
    @Test fun mapeiaRetomadaParaWatchNextContinue() {
        val program = publicador().mapear(item(episodio(terminado = false)))
        val values = program.toContentValues()
        assertEquals("Anime exemplo", values.getAsString(TvContractCompat.WatchNextPrograms.COLUMN_TITLE))
        assertEquals("T2 E4 · Episódio", values.getAsString(TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_TITLE))
        assertEquals(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE))
        assertEquals(600_000, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_DURATION_MILLIS))
        assertEquals(90_000, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS))
        assertEquals("ep-4", values.getAsString(TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID))
        assertEquals(TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE, values.getAsInteger(TvContractCompat.PreviewPrograms.COLUMN_TYPE))
        assertEquals(2, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER))
        assertEquals(4, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER))
        assertEquals("intent://assistir?episodio=ep-4#Intent;scheme=krunchytv;component=dev.krunchytv.tv/.MainActivity;end", values.getAsString(TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI))
        assertEquals(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_16_9, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_ASPECT_RATIO))
    }

    @Test fun episodioTerminadoUsaTipoNext() {
        val values = publicador().mapear(item(episodio(terminado = true))).toContentValues()
        assertEquals(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE))
    }

    @Test fun proximoEpisodioUsaTipoNext() {
        val values = publicador().mapear(item(episodio(terminado = false)), proximo = true).toContentValues()
        assertEquals(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT, values.getAsInteger(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE))
    }

    @Test fun reconciliacaoDecideInserirAtualizarRemoverOuPreservarOculto() {
        assertEquals(AcaoWatchNext.INSERIR_OU_ATUALIZAR, decidirAcaoWatchNext(null, true))
        assertEquals(AcaoWatchNext.INSERIR_OU_ATUALIZAR, decidirAcaoWatchNext(true, true))
        assertEquals(AcaoWatchNext.REMOVER, decidirAcaoWatchNext(true, false))
        assertEquals(AcaoWatchNext.PRESERVAR_REMOVIDO, decidirAcaoWatchNext(false, true))
    }

    private fun publicador() = PublicadorWatchNext(androidx.test.core.app.ApplicationProvider.getApplicationContext(), RepositorioFalso { "{}" }, { 1234L })

    private fun item(ep: Episodio) = Continuar(anime(), ep)
    private fun episodio(terminado: Boolean) = Episodio("ep-4", "a-1", 2, 4, "Episódio", 600, "https://img.test/landscape.jpg", 90, terminado = terminado)
    private fun anime() = Anime("a-1", "Anime exemplo", "", 2024, emptyList(), "14", false, false, "", "")
}
