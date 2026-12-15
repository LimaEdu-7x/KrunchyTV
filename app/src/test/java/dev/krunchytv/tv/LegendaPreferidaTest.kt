package dev.krunchytv.tv

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.VersaoAudio
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.audioEmUso
import dev.krunchytv.tv.ui.versaoEmUso
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import dev.krunchytv.tv.dados.LegendaStream
import dev.krunchytv.tv.ui.LegendaPedida
import dev.krunchytv.tv.ui.legendaDe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegendaPreferidaTest {
    private val letreiros = LegendaStream("pt-BR", "a", "ass", nome = "PT (só letreiros)", soLetreiros = true)
    private val cc = LegendaStream("pt-BR", "b", "vtt", tipo = "cc")
    private val original = LegendaStream("pt-BR", "c", "ass", doOriginal = true)
    private val ingles = LegendaStream("en-US", "d", "ass")
    private val todas = listOf(letreiros, cc, original, ingles)

    @Test
    fun preferenciaIgnoraLetreirosEPrefereLegendaAoCc() {
        assertEquals(original, legendaDe(todas, LegendaPedida("pt-BR")))
        assertEquals(cc, legendaDe(listOf(letreiros, cc), LegendaPedida("pt-BR")))
        assertNull(legendaDe(listOf(letreiros), LegendaPedida("pt-BR")))
    }

    @Test
    fun desligadaOuIdiomaAusenteNaoLigaNada() {
        assertNull(legendaDe(todas, LegendaPedida(null)))
        assertNull(legendaDe(todas, LegendaPedida("es-419")))
    }

    @Test
    fun audioNoIdiomaDaLegendaLigaSoOsLetreiros() {
        val pedida = LegendaPedida("pt-BR")
        assertEquals(letreiros, legendaDe(todas, pedida, audio = "pt-BR"))
        assertNull(legendaDe(listOf(cc, original, ingles), pedida, audio = "pt-BR"))
        assertEquals(original, legendaDe(todas, pedida, audio = "ja-JP"))
        // Escolha manual vale mesmo com o áudio no mesmo idioma.
        assertEquals(original, legendaDe(todas, LegendaPedida("pt-BR", manual = true), audio = "pt-BR"))
    }

    @Test
    fun espanholValeNasDuasVariantesPreferindoAPedida() {
        val espanha = LegendaStream("es-ES", "e", "ass")
        val latina = LegendaStream("es-419", "f", "ass")
        assertEquals(latina, legendaDe(listOf(espanha, latina), LegendaPedida("es-419")))
        assertEquals(espanha, legendaDe(listOf(espanha), LegendaPedida("es-419")))
        assertNull(legendaDe(listOf(espanha), LegendaPedida("es-419"), audio = "es-419"))
    }

    @Test
    fun escolhaManualMantemOTipo() {
        assertEquals(cc, legendaDe(todas, LegendaPedida("pt-BR", "cc")))
        assertEquals(letreiros, legendaDe(todas, LegendaPedida("pt-BR", soLetreiros = true, manual = true)))
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AudioEmUsoEPreferenciaTest {
    @Test
    fun legendaSalvaViraLocale() {
        val contexto = ApplicationProvider.getApplicationContext<Application>()
        assertEquals("pt-BR", PreferenciasApp.localeLegendaSalva(contexto))
        listOf("Inglês" to "en-US", "Espanhol" to "es-419", "Desativadas" to null).forEach { (nome, locale) ->
            PreferenciasApp.salvarIdiomaLegenda(contexto, nome)
            assertEquals(locale, PreferenciasApp.localeLegendaSalva(contexto))
        }
    }

    @Test
    fun semVersaoMarcadaOuSemIdiomaValeOAudioLocale() {
        fun versao(idioma: String, emUso: Boolean) = VersaoAudio(idioma, idioma, idioma, emUso, original = false)
        fun stream(vararg versoes: VersaoAudio) = StreamReproducao(
            "ep", "u", 60, emptyList(), emptyList(), versoesAudio = versoes.toList(), audioLocale = "pt-BR",
        )

        val semMarca = stream(versao("ja-JP", false), versao("pt-BR", false))
        assertEquals("pt-BR", versaoEmUso(semMarca)?.idioma)
        assertEquals("pt-BR", audioEmUso(semMarca))
        assertEquals("pt-BR", audioEmUso(stream(versao("", true))))
        assertEquals("ja-JP", audioEmUso(stream(versao("ja-JP", true))))
    }
}
