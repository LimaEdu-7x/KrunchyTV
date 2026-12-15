package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.EnvioCrunchyroll
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.ProgressoCrunchyroll
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProgressoCrunchyrollTest {

    private class EnvioGravado : EnvioCrunchyroll {
        val chamadas = mutableListOf<Triple<String, String, String?>>()
        override suspend fun enviar(metodo: String, url: String, corpo: String?): String {
            chamadas += Triple(metodo, url, corpo)
            return "{}"
        }
    }

    private val episodio = Episodio("E1", "113415", 1, 1, "Episódio 1", 1440, "")

    @Test
    fun marcarAssistidoGravaPlayheadNoFim() = runBlocking {
        val envio = EnvioGravado()
        ProgressoCrunchyroll(envio, "conta").marcarAssistido(episodio)
        val (metodo, url, corpo) = envio.chamadas.single()
        assertEquals("POST", metodo)
        assertEquals("https://www.crunchyroll.com/content/v2/conta/playheads", url)
        val json = JSONObject(corpo!!)
        assertEquals("E1", json.getString("content_id"))
        assertEquals(1440, json.getInt("playhead"))
    }

    @Test
    fun marcarNaoAssistidoZeraOPlayhead() = runBlocking {
        val envio = EnvioGravado()
        ProgressoCrunchyroll(envio, "conta").marcarNaoAssistido(episodio)
        assertEquals(0, JSONObject(envio.chamadas.single().third!!).getInt("playhead"))
    }

    @Test
    fun temporadaMarcaCadaEpisodio() = runBlocking {
        val envio = EnvioGravado()
        val outro = episodio.copy(id = "E2", numero = 2)
        ProgressoCrunchyroll(envio, "conta").marcarTemporadaAssistida(listOf(episodio, outro))
        assertEquals(listOf("E1", "E2"), envio.chamadas.map { JSONObject(it.third!!).getString("content_id") })
    }
}
