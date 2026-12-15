package dev.krunchytv.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioComTempoLimite
import dev.krunchytv.tv.dados.RepositorioFalso
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TempoLimiteTest {

    private fun base(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    @Test
    fun generosEstouraNoLimite() = runBlocking {
        val lento = object : Repositorio by base() {
            override suspend fun generos(): List<Genero> {
                delay(500)
                return emptyList()
            }
        }
        val erro = runCatching { RepositorioComTempoLimite(lento, limiteMs = 50).generos() }.exceptionOrNull()
        assertTrue(erro is TimeoutCancellationException)
    }

    @Test
    fun animesDoGeneroEstouraNoLimite() = runBlocking {
        val lento = object : Repositorio by base() {
            override suspend fun animesDoGenero(id: String): List<Anime> {
                delay(500)
                return emptyList()
            }
        }
        val erro = runCatching { RepositorioComTempoLimite(lento, limiteMs = 50).animesDoGenero("acao") }.exceptionOrNull()
        assertTrue(erro is TimeoutCancellationException)
    }

    @Test
    fun foraDaAbaGenerosNaoTemLimite() = runBlocking {
        val lento = object : Repositorio by base() {
            override suspend fun buscar(texto: String): List<Anime> {
                delay(200)
                return emptyList()
            }
        }
        assertEquals(emptyList<Anime>(), RepositorioComTempoLimite(lento, limiteMs = 20).buscar("x"))
    }

    @Test
    fun comDadosRapidosRespondeNormal() = runBlocking {
        val repo = RepositorioComTempoLimite(base(), limiteMs = 5_000)
        assertTrue(repo.generos().isNotEmpty())
        assertTrue(repo.animesDoGenero("acao").isNotEmpty())
    }
}
