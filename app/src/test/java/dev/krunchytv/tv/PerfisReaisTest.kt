package dev.krunchytv.tv

import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Perfil
import dev.krunchytv.tv.dados.PerfisConta
import dev.krunchytv.tv.ui.PerfisReais
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfisReaisTest {

    private class PerfisFake : PerfisConta {
        var chamadas = 0
        var falhar = false
        override val limitePerfis: Int = 4
        override suspend fun listar(): List<Perfil> {
            chamadas++
            if (falhar) throw ErroDados(CodigoErro.SESSAO)
            return listOf(Perfil("1", "Um"), Perfil("2", "Dois"))
        }
        override suspend fun escolher(id: String): Perfil = Perfil(id, "Perfil $id")
        override suspend fun atual(): Perfil? = null
    }

    @Test
    fun naoCarregaNoInitECarregaSobDemanda() = runBlocking {
        val fake = PerfisFake()
        val repositorio = PerfisReais(fake, this)
        assertEquals(0, fake.chamadas)
        repositorio.tentarDeNovo()
        withTimeout(2_000) { while (repositorio.listar().isEmpty()) delay(10) }
        assertEquals(1, fake.chamadas)
        assertEquals(2, repositorio.listar().size)
        assertEquals(4, repositorio.limitePerfis)
    }

    @Test
    fun falhaViraErroESemListaFalsa() = runBlocking {
        val fake = PerfisFake().apply { falhar = true }
        val repositorio = PerfisReais(fake, this)
        repositorio.tentarDeNovo()
        withTimeout(2_000) { while (repositorio.erro == null) delay(10) }
        assertTrue(repositorio.listar().isEmpty())
        assertNotNull(repositorio.erro)
    }

    @Test
    fun escolherComIdVazioNaoChamaARede() = runBlocking {
        val fake = PerfisFake()
        val repositorio = PerfisReais(fake, this)
        assertFalse(repositorio.escolherEAguardar(""))
        assertEquals(0, fake.chamadas)
    }
}
