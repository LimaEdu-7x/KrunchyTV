package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.RegistroErrosRede
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RegistroErrosRedeTest {

    private lateinit var arquivo: File
    private val logs = mutableListOf<String>()

    @Before
    fun preparar() {
        arquivo = File.createTempFile("erros_rede", ".log")
        arquivo.delete()
        logs.clear()
    }

    @After
    fun limpar() {
        arquivo.delete()
    }

    private fun registro(maximo: Int = 50) =
        RegistroErrosRede(arquivo, maximo, { 1_000L }, { logs += it })

    @Test
    fun guardaNoMaximoOsUltimos50() {
        val registro = registro()
        repeat(60) { indice ->
            registro.registrar("GET", "https://www.crunchyroll.com/content/v2/cms/series/G6NQ5DWZ6", 500 + indice)
        }
        val linhas = registro.ultimos()
        assertEquals(50, linhas.size)
        assertTrue(linhas.first().contains("HTTP 510"))
        assertTrue(linhas.last().contains("HTTP 559"))
    }

    @Test
    fun rotaNaoLevaIdTokenNemQuery() {
        val registro = registro()
        registro.registrar(
            "GET",
            "https://www.crunchyroll.com/content/v2/cms/series/G6NQ5DWZ6?locale=pt-BR&token=segredo",
            429,
            null,
            3,
        )
        val linha = registro.ultimos().single()
        assertTrue(linha.contains("/content/v2/cms/series/{id}"))
        assertTrue(linha.contains("HTTP 429"))
        assertTrue(linha.contains("tentativas=3"))
        for (proibido in listOf("G6NQ", "segredo", "locale", "?")) {
            assertFalse("vazou $proibido: $linha", linha.contains(proibido))
        }
    }

    @Test
    fun excecaoViraSoAClasse() {
        val registro = registro()
        registro.registrar(
            "GET",
            "https://www.crunchyroll.com/content/v2/conta-id-1234/watchlist",
            null,
            java.net.UnknownHostException("tv.local"),
            2,
        )
        val linha = registro.ultimos().single()
        assertTrue(linha.contains("UnknownHostException"))
        assertTrue(linha.contains("/content/v2/{id}/watchlist"))
        assertFalse(linha.contains("tv.local"))
    }

    @Test
    fun logaCadaErro() {
        registro().registrar("GET", "https://www.crunchyroll.com/a", null, java.io.IOException(), 1)
        assertEquals(1, logs.size)
        assertTrue(logs.single().contains("IOException"))
    }
}
