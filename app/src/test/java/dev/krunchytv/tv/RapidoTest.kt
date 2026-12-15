package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.NotaEpisodio
import dev.krunchytv.tv.dados.NotaSerie
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaInicio
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.File

/**
 * Rapidez das telas: medição do primeiro conteúdo útil (Log.i tag KrunchyTV, sem ids) e
 * reexibição do cache ao voltar. Escreve os números em build/medicoes/rapido.txt.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class RapidoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    /** Cada chamada de dados demora [atrasoMs], como a rede. */
    private fun repoLento(atrasoMs: Long = 120L): Repositorio {
        val base = repoFalso()
        return object : Repositorio by base {
            private suspend fun <T> espera(valor: suspend () -> T): T {
                kotlinx.coroutines.delay(atrasoMs)
                return valor()
            }

            override suspend fun continuar(): List<Continuar> = espera { base.continuar() }
            override suspend fun fileirasInicio(): List<Fileira> = espera { base.fileirasInicio() }
            override suspend fun recomendacoes(): List<Anime> = espera { base.recomendacoes() }
            override suspend fun generos(): List<Genero> = espera { base.generos() }
            override suspend fun minhaLista(): List<Anime> = espera { base.minhaLista() }
            override suspend fun anime(id: String): Anime = espera { base.anime(id) }
            override suspend fun episodios(animeId: String): List<Episodio> = espera { base.episodios(animeId) }
            override suspend fun avaliacao(animeId: String): NotaSerie? = espera { base.avaliacao(animeId) }
            override suspend fun avaliacaoEpisodio(episodioId: String): NotaEpisodio? =
                espera { base.avaliacaoEpisodio(episodioId) }
        }
    }

    private fun anotar(linha: String) {
        val pasta = File("build/medicoes").canonicalFile
        pasta.mkdirs()
        File(pasta, "rapido.txt").appendText(linha + "\n")
    }

    private fun logsDeMedicao(): List<String> =
        ShadowLog.getLogs()
            .filter { it.tag == "KrunchyTV" && it.msg.contains("primeiro conteúdo") }
            .map { it.msg }

    private fun comporInicio(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = repo,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
    }

    private fun comporAnime(repo: Repositorio, animeId: String) {
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = repo, animeId = animeId, aoAbrirPlayer = { _, _ -> })
            }
        }
    }

    @Test
    fun medirPrimeiroConteudoDoInicio() {
        val repo = repoLento()
        val inicio = System.nanoTime()
        comporInicio(repo)
        regra.waitUntil(timeoutMillis = 20_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        val ms = (System.nanoTime() - inicio) / 1_000_000
        anotar("Inicio primeiro conteudo: $ms ms")
        anotar("Log Inicio: " + logsDeMedicao().joinToString(" | "))
    }

    @Test
    fun medirPrimeiroConteudoDaPaginaDoAnime() {
        val base = repoFalso()
        val anime = kotlinx.coroutines.runBlocking { base.fileirasInicio() }.first().animes.first()
        val repo = repoLento()
        val inicio = System.nanoTime()
        comporAnime(repo, anime.id)
        regra.waitUntil(timeoutMillis = 20_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        val ms = (System.nanoTime() - inicio) / 1_000_000
        anotar("Anime primeiro conteudo: $ms ms")
        anotar("Log Anime: " + logsDeMedicao().joinToString(" | "))
    }

    @Test
    fun inicioReexibeOCacheNaHoraAoVoltar() {
        val base = repoFalso()
        var falhar = false
        val repo = object : Repositorio by base {
            override suspend fun fileirasInicio(): List<Fileira> {
                if (falhar) throw IllegalStateException("sem rede")
                return base.fileirasInicio()
            }
        }
        var mostrar by mutableStateOf(true)
        regra.setContent {
            KrunchyTVTheme {
                if (mostrar) {
                    TelaInicio(
                        repositorio = repo,
                        abaAtiva = Aba.Inicio,
                        aoEscolherAba = {},
                        aoAbrirAnime = {},
                        aoAbrirGenero = {},
                        aoAbrirPlayer = { _, _ -> },
                    )
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        regra.waitUntil(timeoutMillis = 20_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("O cache do Início deve existir", CacheTelas.inicioPara(repo) != null)

        regra.runOnIdle { falhar = true }
        regra.runOnIdle { mostrar = false }
        regra.waitForIdle()
        // Volta com o repositório falhando: o conteúdo em cache tem de continuar na tela.
        regra.runOnIdle { mostrar = true }
        regra.waitUntil(timeoutMillis = 10_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        anotar("Inicio cache na hora: ok")
    }

    @Test
    fun animeReexibeOCacheNaHoraAoVoltar() {
        val base = repoFalso()
        val anime = kotlinx.coroutines.runBlocking { base.fileirasInicio() }.first().animes.first()
        var falhar = false
        val repo = object : Repositorio by base {
            override suspend fun anime(id: String): Anime {
                if (falhar) throw IllegalStateException("sem rede")
                return base.anime(id)
            }
        }
        var mostrar by mutableStateOf(true)
        regra.setContent {
            KrunchyTVTheme {
                if (mostrar) {
                    TelaAnime(repositorio = repo, animeId = anime.id, aoAbrirPlayer = { _, _ -> })
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }
        regra.waitUntil(timeoutMillis = 20_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue("O cache da página deve existir", CacheTelas.animePara(repo, anime.id) != null)

        regra.runOnIdle { falhar = true }
        regra.runOnIdle { mostrar = false }
        regra.waitForIdle()
        regra.runOnIdle { mostrar = true }
        regra.waitUntil(timeoutMillis = 10_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        anotar("Anime cache na hora: ok")
    }
}
