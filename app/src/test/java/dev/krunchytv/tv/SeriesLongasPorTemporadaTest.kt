package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Collections

/** Versão 0.9.10, leva 2b, item 1: séries longas lidas temporada por temporada. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class SeriesLongasPorTemporadaTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private class RepoTemporadas(private val base: Repositorio) : Repositorio by base {
        val pedidas: MutableList<Int> = Collections.synchronizedList(mutableListOf())
        val proximos: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var episodiosInteiros = 0
        var segura: CompletableDeferred<Unit>? = null
        var falhasRestantes = mutableMapOf<Int, Int>()

        override suspend fun episodios(animeId: String): List<Episodio> {
            episodiosInteiros++
            return base.episodios(animeId)
        }

        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
            pedidas += temporada
            val falhas = falhasRestantes[temporada] ?: 0
            if (falhas > 0) {
                falhasRestantes[temporada] = falhas - 1
                error("falha da temporada $temporada")
            }
            if (temporada == 1) segura?.await()
            return base.episodios(animeId).filter { it.temporada == temporada }
        }

        override suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? {
            proximos += atual.id
            return base.proximoEpisodio(animeId, atual)
        }
    }

    private fun repo(): RepoTemporadas {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        return RepoTemporadas(base.comRetomadaPeloProgresso())
    }

    private fun abrirAnime(r: Repositorio) {
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty() }
        regra.waitForIdle()
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas/leva-c").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun abreNaTemporadaDaRetomadaESoPedeOutraQuandoOUsuarioVaiAteLa() {
        val r = repo()
        r.segura = CompletableDeferred()
        abrirAnime(r)
        assertTrue("T2 (retomada) pedida", 2 in r.pedidas)
        assertFalse("T1 só quando o usuário vai até ela", 1 in r.pedidas)
        assertEquals("a série inteira nunca é lida", 0, r.episodiosInteiros)
        assertTrue(existe("ep:113415-t2e4"))

        // Vai à aba da T1: esqueleto no lugar, e o foco não pula quando os dados chegam.
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()
        regra.waitUntil(5_000) { 1 in r.pedidas }
        assertTrue("esqueleto enquanto a T1 não chega", existe("anime:temporada:esqueleto"))
        capturar("a_esqueleto_temporada")
        r.segura!!.complete(Unit)
        regra.waitUntil(8_000) { existe("ep:113415-t1e1") }
        regra.onNodeWithTag("temporada:Temporada 1").assertIsFocused()
        assertFalse(existe("anime:temporada:esqueleto"))
    }

    @Test
    fun temporadaQueFalhaMostraTentarDeNovoSoNelaERecarrega() {
        val r = repo()
        r.falhasRestantes[1] = 1
        abrirAnime(r)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.waitUntil(8_000) { existe("anime:temporada:tentar") }
        // A T2 segue inteira e a página não mostrou erro geral.
        assertFalse(existe("erro:tentar"))
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:temporada:tentar").assertIsFocused()
        capturar("b_temporada_com_erro")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitUntil(8_000) { existe("ep:113415-t1e1") }
        assertFalse(existe("anime:temporada:tentar"))
        assertEquals(listOf(2, 1, 1), r.pedidas.filter { it != 2 || r.pedidas.indexOf(it) == 0 }.take(3))
    }

    @Test
    fun playerPedeOProximoAoRepositorioSemLerASerieInteira() {
        val r = repo()
        val ultimoDaT1 = runBlocking { r.episodios("113415") }.filter { it.temporada == 1 }.maxByOrNull { it.numero }!!
        r.episodiosInteiros = 0
        regra.setContent {
            KrunchyTVTheme { TelaPlayer(repositorio = r, animeId = "113415", episodioId = ultimoDaT1.id, posicaoInicialSeg = 10) }
        }
        regra.waitUntil(8_000) { ultimoDaT1.id in r.proximos }
        assertEquals("o player não lê a série inteira", 0, r.episodiosInteiros)
        val proximo = runBlocking { r.proximoEpisodio("113415", ultimoDaT1) }
        assertEquals("a virada de temporada vem do repositório", 2, proximo?.temporada)
    }

    // ------------------------------------------------------------------ item 9: Gêneros

    @Test
    fun trocarDeGeneroFazAGradeSairEEntrarEApertarRapidoAterrissaNoUltimo() {
        val r = repo()
        val generos = runBlocking { r.generos() }
        val primeiro = runBlocking { r.animesDoGenero(generos[0].id) }.first().id
        val ultimoAlvo = generos[3]
        val animesDoAlvo = runBlocking { r.animesDoGenero(ultimoAlvo.id) }.first().id
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.TelaGeneros(
                    repositorio = r, abaAtiva = dev.krunchytv.tv.ui.Aba.Generos, aoEscolherAba = {}, aoAbrirGenero = {},
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        assertTrue(existe("gp:$primeiro"))
        // Três Direitas rápidas: nenhuma animação empilha; a grade termina no gênero em que o foco parou.
        repeat(3) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(40L)
        }
        regra.mainClock.advanceTimeBy(60L)
        capturar("c_generos_meio_da_troca")
        regra.mainClock.advanceTimeBy(1500L)
        regra.waitForIdle()
        assertTrue("grade do gênero final", existe("gp:$animesDoAlvo"))
        assertFalse("a grade antiga saiu", existe("gp:$primeiro") && primeiro != animesDoAlvo)
        regra.onNodeWithTag("g:${ultimoAlvo.id}").assertIsFocused()
        capturar("d_generos_depois_da_troca")
    }
}
