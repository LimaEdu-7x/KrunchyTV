package dev.krunchytv.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.RepositorioFalso
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioFalsoTest {

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    @Test
    fun textoVazioDevolveOsCincoPrimeirosDeEmAlta() = runBlocking {
        val repositorio = repositorio()
        val emAlta = repositorio.fileirasInicio().first { it.id == "em-alta" }
        assertEquals(emAlta.animes.take(5).map { it.titulo }, repositorio.sugestoes(""))
    }

    @Test
    fun tituloQueComecaComOTextoVemPrimeiro() = runBlocking {
        val repositorio = repositorio()
        assertEquals("One Piece", repositorio.sugestoes("one").first())
    }

    @Test
    fun ignoraAcentoEMaiuscula() = runBlocking {
        val repositorio = repositorio()
        assertEquals(repositorio.sugestoes("jujutsu"), repositorio.sugestoes("JUJUTSU"))
        assertTrue(repositorio.sugestoes("boticaria").contains("Os Diários da Boticária"))
    }

    @Test
    fun palavraNoMeioDoTituloConta() = runBlocking {
        val repositorio = repositorio()
        assertTrue(repositorio.sugestoes("level").contains("Solo Leveling"))
    }

    @Test
    fun generoApareceDepoisDosTitulos() = runBlocking {
        val repositorio = repositorio()
        assertTrue(repositorio.sugestoes("esporte").contains("Esporte"))
    }

    @Test
    fun noMaximoCincoSemRepetir() = runBlocking {
        val repositorio = repositorio()
        for (texto in listOf("", "a", "o", "s", "one", "jujutsu", "dr")) {
            val sugestoes = repositorio.sugestoes(texto)
            assertTrue(sugestoes.size <= 5)
            assertEquals(sugestoes.size, sugestoes.toSet().size)
        }
    }

    @Test
    fun buscaAchaPorPrefixoParcialAcentoEMaiuscula() = runBlocking {
        val repositorio = repositorio()
        assertTrue(repositorio.buscar("one").any { it.titulo == "One Piece" })
        assertEquals(repositorio.buscar("one"), repositorio.buscar("ONE"))
        assertTrue(repositorio.buscar("piece").any { it.titulo == "One Piece" })
        assertTrue(repositorio.buscar("boticaria").any { it.titulo == "Os Diários da Boticária" })
    }

    @Test
    fun minhaListaTemImagemEmTodosOsItens() = runBlocking {
        val minhaLista = repositorio().minhaLista()
        assertTrue(minhaLista.isNotEmpty())
        assertTrue(minhaLista.all { it.poster.isNotBlank() && it.paisagem.isNotBlank() })
    }

    @Test
    fun recomendacoesFuncionamSemRede() = runBlocking {
        assertTrue(repositorio().recomendacoes().isNotEmpty())
    }

    @Test
    fun avaliacoesDoFalsoFuncionamSemRede() = runBlocking {
        val repositorio = repositorio()
        assertNotNull(repositorio.avaliacao("113415"))
        val episodio = repositorio.episodios("113415").first()
        assertNotNull(repositorio.avaliacaoEpisodio(episodio.id))
    }

    @Test
    fun listasDoFalsoSaoEditaveisSemRede() = runBlocking {
        val repositorio = repositorio()
        val antes = repositorio.crunchylistas().size

        val id = repositorio.criarLista("Teste")
        repositorio.adicionarNaLista(id, "113415")
        assertEquals(1, repositorio.crunchylistas().first { it.id == id }.animes.size)

        repositorio.renomearLista(id, "Teste 2")
        assertEquals("Teste 2", repositorio.crunchylistas().first { it.id == id }.titulo)

        repositorio.removerDaLista(id, "113415")
        assertTrue(repositorio.crunchylistas().first { it.id == id }.animes.isEmpty())

        repositorio.apagarLista(id)
        assertEquals(antes, repositorio.crunchylistas().size)

        assertTrue(repositorio.continuar().isNotEmpty())
        repositorio.limparHistorico()
        assertTrue(repositorio.continuar().isEmpty())
    }

    @Test
    fun calendarioDoFalsoFuncionaSemRede() = runBlocking {
        val lancamentos = repositorio().calendario(0, Long.MAX_VALUE)
        assertTrue(lancamentos.isNotEmpty())
        assertTrue(lancamentos.all { it.episodioId.isNotBlank() && it.animeTitulo != null })
    }

    @Test
    fun camposNovosDoAnimeEEpisodioSaoLidos() = runBlocking {
        val repositorio = repositorio()
        val anime = repositorio.anime("113415")
        assertNotNull(anime.estudio)
        assertTrue(anime.audios.isNotEmpty())
        assertTrue(anime.elenco.isNotEmpty())
        assertTrue(anime.elenco.all { it.imagem.isNotBlank() })
        val episodio = repositorio.episodios("113415").first()
        assertTrue(episodio.lancamento != null || episodio.sinopse != null)
    }
}
