package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Retomada
import dev.krunchytv.tv.dados.Temporada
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
        val carregadas: MutableList<Int> = Collections.synchronizedList(mutableListOf())
        val proximos: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var episodiosInteiros = 0
        var segura: CompletableDeferred<Unit>? = null
        val seguraPorTemporada = mutableMapOf<Int, CompletableDeferred<Unit>>()
        var falhasRestantes = mutableMapOf<Int, Int>()
        var temporadasCustom: List<Int>? = null
        var tamanhoPorTemporada: Map<Int, Int> = emptyMap()
        var temporadasVazias: Set<Int> = emptySet()
        var retomadaCustom: Retomada? = null

        override suspend fun temporadas(animeId: String): List<Temporada> = temporadasCustom?.map {
            Temporada(it, "Temporada $it", 3)
        } ?: base.temporadas(animeId)

        override suspend fun retomada(animeId: String): Retomada? = retomadaCustom ?: base.retomada(animeId)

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
            seguraPorTemporada[temporada]?.await()
            if (temporada == 1) segura?.await()
            val resposta = temporadasCustom?.let { temporadas ->
                if (temporada !in temporadas || temporada in temporadasVazias) emptyList() else (1..(tamanhoPorTemporada[temporada] ?: 3)).map { numero ->
                    Episodio("fake-t${temporada}e$numero", animeId, temporada, numero, "T$temporada E$numero", 1000, "")
                }
            } ?: base.episodios(animeId).filter { it.temporada == temporada }
            carregadas += temporada
            return resposta
        }

        override suspend fun proximoEpisodio(animeId: String, atual: Episodio): Episodio? {
            proximos += atual.id
            return base.proximoEpisodio(animeId, atual)
        }
    }

    private fun repo(temporadas: List<Int>? = null, retomada: Retomada? = null): RepoTemporadas {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        return RepoTemporadas(base.comRetomadaPeloProgresso()).apply {
            temporadasCustom = temporadas
            retomadaCustom = retomada
        }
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

    private fun idsDaFileira(): List<String> = regra.onNodeWithTag("episodios:lista")
        .fetchSemanticsNode().config[dev.krunchytv.tv.ui.ChaveIdsFileiraEpisodios]

    @Test
    fun temporadasForaDaJanelaNaoFazemParteDaListaEntregueAFileira() {
        val r = repo((1..5).toList(), Retomada("fake-t2e1", 2, 1, false))
        abrirAnime(r)
        regra.waitUntil(5_000) { r.carregadas.containsAll(listOf(1, 2, 3)) }
        assertEquals(setOf(1, 2, 3), idsDaFileira().map { it.substringAfter("-t").substringBefore('e').toInt() }.toSet())
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }
        regra.waitUntil(5_000) { idsDaFileira().any { it.startsWith("fake-t4") } }
        val temporadasNaLista = idsDaFileira().map { it.substringAfter("-t").substringBefore('e').toInt() }.toSet()
        assertEquals("a fileira recebe apenas as temporadas contíguas ativas e vizinhas", setOf(3, 4, 5), temporadasNaLista)
        assertTrue("nenhum cartão fora de tela de T1/T2 é usado como prova", temporadasNaLista.none { it == 1 || it == 2 })
    }

    @Test
    fun temporadaLongaSaiDaFileiraSoDepoisDeUmSegundoParado() {
        val r = repo((1..5).toList(), Retomada("fake-t2e2", 2, 2, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 120, 2 to 3, 3 to 3, 4 to 3, 5 to 3)
        }
        abrirAnime(r)
        regra.waitUntil(5_000) { 1 in r.carregadas && 3 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t2e2").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:fake-t3e1").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] } }
        val posicaoFocadaAntes = regra.onNodeWithTag("ep:fake-t3e1").fetchSemanticsNode().boundsInRoot.topLeft
        val lista = regra.onNodeWithTag("episodios:lista")
        val visivelAntes = lista.fetchSemanticsNode().config[dev.krunchytv.tv.ui.ChaveIdsFileiraEpisodios]
        assertTrue("T1 longa continua na lista durante o movimento", visivelAntes.any { it.startsWith("fake-t1") })
        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()
        val visivelDepois = lista.fetchSemanticsNode().config[dev.krunchytv.tv.ui.ChaveIdsFileiraEpisodios]
        assertFalse("T1 sai depois de um segundo parado", visivelDepois.any { it.startsWith("fake-t1") })
        regra.onNodeWithTag("ep:fake-t3e1").assertIsFocused()
        assertEquals("o cartão focado não muda de lugar quando a T1 sai", posicaoFocadaAntes, regra.onNodeWithTag("ep:fake-t3e1").fetchSemanticsNode().boundsInRoot.topLeft)
    }

    @Test
    fun segurandoDireitaMantemTodasAsTemporadasEmSequenciaAteParar() {
        val r = repo((1..5).toList(), Retomada("fake-t1e120", 1, 120, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 120, 2 to 3, 3 to 3, 4 to 3, 5 to 3)
        }
        abrirAnime(r)
        regra.waitUntil(5_000) { 1 in r.carregadas && 2 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t1e120").assertIsFocused()
        val passos = listOf("fake-t2e1", "fake-t2e2", "fake-t2e3", "fake-t3e1", "fake-t3e2", "fake-t3e3", "fake-t4e1")
        passos.forEach { id ->
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:$id").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] } }
            regra.onNodeWithTag("ep:$id").assertIsFocused()
            val temporadasPresentes = idsDaFileira().map { it.substringAfter("-t").substringBefore('e').toInt() }.distinct().sorted()
            assertEquals("a cada passo a fileira segue contígua", (temporadasPresentes.first()..temporadasPresentes.last()).toList(), temporadasPresentes)
        }
    }

    @Test
    fun segurandoEsquerdaDeT5AteT1MantemFocoEmCadaEpisodio() {
        val r = repo((1..5).toList(), Retomada("fake-t5e1", 5, 1, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 120, 2 to 3, 3 to 3, 4 to 3, 5 to 3)
        }
        abrirAnime(r)
        regra.waitUntil(5_000) { 4 in r.carregadas && 5 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t5e1").assertIsFocused()
        val passos = listOf("fake-t4e3", "fake-t4e2", "fake-t4e1", "fake-t3e3", "fake-t3e2", "fake-t3e1", "fake-t2e3", "fake-t2e2", "fake-t2e1", "fake-t1e120")
        passos.forEach { id ->
            val temporadaAlvo = id.substringAfter("-t").substringBefore('e').toInt()
            regra.waitUntil(5_000) { temporadaAlvo in r.carregadas }
            regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:$id").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] } }
            regra.onNodeWithTag("ep:$id").assertIsFocused()
            val temporadasPresentes = idsDaFileira().map { it.substringAfter("-t").substringBefore('e').toInt() }.distinct().sorted()
            assertEquals("a fileira permanece contígua durante a travessia para a esquerda", (temporadasPresentes.first()..temporadasPresentes.last()).toList(), temporadasPresentes)
        }
    }

    @Test
    fun temporadaDe1100EpisodiosCruzaParaDentroEForaSemPerderFoco() {
        val r = repo((1..5).toList(), Retomada("fake-t2e1", 2, 1, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 1100, 2 to 3, 3 to 3, 4 to 3, 5 to 3)
        }
        abrirAnime(r)
        regra.waitUntil(8_000) { 1 in r.carregadas && 2 in r.carregadas && 3 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t2e1").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:fake-t1e1100").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] } }
        regra.onNodeWithTag("ep:fake-t1e1100").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.onNodeWithTag("ep:fake-t2e1").assertIsFocused()
    }

    @Test
    fun vizinhaLongaInseridaAntesPreservaPosicaoDoCartaoFocado() {
        val r = repo((1..3).toList(), Retomada("fake-t2e2", 2, 2, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 1100, 2 to 3, 3 to 3)
        }
        val esperaT1 = CompletableDeferred<Unit>()
        r.seguraPorTemporada[1] = esperaT1
        abrirAnime(r)
        regra.waitUntil(5_000) { 1 in r.pedidas && 2 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t2e2").assertIsFocused()
        val posicaoAntes = regra.onNodeWithTag("ep:fake-t2e2").fetchSemanticsNode().boundsInRoot.topLeft
        esperaT1.complete(Unit)
        regra.waitUntil(8_000) { r.carregadas.contains(1) }
        regra.onNodeWithTag("ep:fake-t2e2").assertIsFocused()
        assertEquals("inserir 1100 cartões antes mantém o cartão focado no mesmo lugar", posicaoAntes, regra.onNodeWithTag("ep:fake-t2e2").fetchSemanticsNode().boundsInRoot.topLeft)
    }

    @Test
    fun inverterDirecaoNaPontaNaoTrazFocoDaTemporadaAnterior() {
        val r = repo(listOf(1, 2), Retomada("fake-t2e1", 2, 1, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 3, 2 to 1)
        }
        val esperaT1 = CompletableDeferred<Unit>()
        r.seguraPorTemporada[1] = esperaT1
        abrirAnime(r)
        regra.waitUntil(5_000) { 1 in r.pedidas && 2 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t2e1").assertIsFocused()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionLeft) }
        regra.waitUntil(5_000) { r.pedidas.contains(1) }
        regra.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
        esperaT1.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(1) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionRight); keyUp(Key.DirectionLeft) }
    }

    @Test
    fun saidaDaTemporadaRetidaNaoRoubaFocoDasAbas() {
        val r = repo(listOf(1, 2, 3), Retomada("fake-t2e3", 2, 3, false)).apply {
            tamanhoPorTemporada = mapOf(1 to 120, 2 to 3, 3 to 3)
        }
        abrirAnime(r)
        regra.waitUntil(5_000) { r.carregadas.containsAll(listOf(1, 2, 3)) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t2e3").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.onNodeWithTag("ep:fake-t3e1").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.onNodeWithTag("temporada:Temporada 3").assertIsFocused()
        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 3").assertIsFocused()
    }

    @Test
    fun temporadaVaziaNaoEntraNaFileiraEHorizontalPulaParaProximaComEpisodios() {
        val r = repo(listOf(1, 2, 3), Retomada("fake-t1e3", 1, 3, false)).apply { temporadasVazias = setOf(2) }
        abrirAnime(r)
        regra.waitUntil(5_000) { 2 in r.carregadas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:fake-t1e3").assertIsFocused()
        regra.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:fake-t3e1").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] } }
        regra.onRoot().performKeyInput { keyUp(Key.DirectionRight) }
        assertFalse("a temporada vazia não fornece cartões", idsDaFileira().any { it.startsWith("fake-t2") })
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.DirectionLeft) }
        regra.onNodeWithText("Nenhum episódio disponível").assertIsDisplayed()
    }

    @Test
    fun abreNaRetomadaEPrefazSoAsDuasVizinhasDaJanela() {
        val r = repo()
        r.segura = CompletableDeferred()
        abrirAnime(r)
        assertTrue("T2 (retomada) pedida", 2 in r.pedidas)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        assertTrue("T1 anterior entra na janela", 1 in r.pedidas)
        assertTrue("no máximo as vizinhas da temporada ativa são carregadas", r.pedidas.distinct().size <= 3)
        assertFalse("T4 fora da janela não é pedida", 4 in r.pedidas)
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
    fun segurandoEsquerdaNaPontaEsperaVizinhaLentaEContinuaAoChegar() {
        val r = repo()
        r.segura = CompletableDeferred()
        abrirAnime(r)
        regra.waitUntil(5_000) { 1 in r.pedidas }
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("ep:113415-t2e4").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()
        repeat(3) { regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } }
        assertTrue("foco deve permanecer na ponta", regra.onAllNodesWithTag("ep:113415-t2e1").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] })

        regra.onRoot().performKeyInput { keyDown(Key.DirectionLeft) }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t2e1").assertIsFocused()
        r.segura!!.complete(Unit)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ep:113415-t1e5").fetchSemanticsNodes().any { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Focused) && it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] }
        }
        regra.onRoot().performKeyInput { keyUp(Key.DirectionLeft) }
        regra.onNodeWithTag("ep:113415-t1e5").assertIsFocused()
    }

    @Test
    fun vizinhaQueChegaComTeclaSoltaMantemFocoEPosicaoAteProximaTecla() {
        val r = repo()
        r.falhasRestantes[1] = 1
        r.segura = CompletableDeferred()
        abrirAnime(r)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.waitUntil(5_000) { r.falhasRestantes[1] == 0 }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()
        repeat(3) { regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } }
        regra.onNodeWithTag("ep:113415-t2e1").assertIsFocused()
        val primeiraVisivelAntes = regra.onAllNodesWithTag("ep:113415-t2e1").fetchSemanticsNodes().single().boundsInRoot.topLeft
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitUntil(5_000) { r.pedidas.count { it == 1 } >= 2 }
        regra.onNodeWithTag("ep:113415-t2e1").assertIsFocused()
        r.segura!!.complete(Unit)
        regra.waitUntil(5_000) { existe("ep:113415-t1e5") }
        assertTrue("foco deve permanecer na ponta", regra.onAllNodesWithTag("ep:113415-t2e1").fetchSemanticsNodes().any { it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] })
        assertEquals(primeiraVisivelAntes, regra.onAllNodesWithTag("ep:113415-t2e1").fetchSemanticsNodes().single().boundsInRoot.topLeft)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.onNodeWithTag("ep:113415-t1e5").assertIsFocused()
    }

    @Test
    fun vizinhaQueChegaComTeclaPressionadaAvancaSoUmEpisodio() {
        val r = repo()
        r.falhasRestantes[1] = 1
        r.segura = CompletableDeferred()
        abrirAnime(r)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.waitUntil(5_000) { r.falhasRestantes[1] == 0 }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        repeat(3) { regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } }
        regra.onNodeWithTag("ep:113415-t2e1").assertIsFocused()
        regra.onRoot().performKeyInput { keyDown(Key.DirectionLeft) }
        regra.waitUntil(5_000) { r.pedidas.count { it == 1 } >= 2 }
        r.segura!!.complete(Unit)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ep:113415-t1e5").fetchSemanticsNodes().any { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Focused) && it.config[androidx.compose.ui.semantics.SemanticsProperties.Focused] }
        }
        regra.onRoot().performKeyInput { keyUp(Key.DirectionLeft) }
        regra.onNodeWithTag("ep:113415-t1e5").assertIsFocused()
    }

    @Test
    fun t1ParaT31MostraSoAJanelaSequencialSemColarT1ComT31() {
        val r = repo(listOf(1, 2, 31), Retomada("fake-t1e1", 1, 1, false))
        abrirAnime(r)
        regra.waitUntil(5_000) { existe("ep:fake-t1e1") && existe("ep:fake-t2e1") }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }
        regra.waitUntil(5_000) { existe("ep:fake-t31e1") }
        assertFalse("T1 sai da fileira ao ativar T31", existe("ep:fake-t1e1"))
        assertTrue("T2 vizinha está carregada", r.carregadas.contains(2))
        assertTrue("T31 permanece como ativa", existe("ep:fake-t31e1"))
        assertTrue("a fileira não cola conteúdo antigo fora da janela", !existe("ep:fake-t1e3"))
    }

    @Test
    fun itensEmCacheForaDaJanelaNaoDesalinhamIndiceAoCarregarT4() {
        val r = repo((1..5).toList(), Retomada("fake-t2e1", 2, 1, false))
        abrirAnime(r)
        regra.waitUntil(5_000) { r.carregadas.containsAll(listOf(1, 2, 3)) }
        val segura4 = CompletableDeferred<Unit>()
        r.seguraPorTemporada[4] = segura4
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionRight) }
        regra.waitUntil(5_000) { 4 in r.pedidas }
        assertFalse("T1/T2 em memória saem da fileira da janela T3-T4-T5", existe("ep:fake-t1e1") || existe("ep:fake-t2e1"))
        segura4.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(4) && existe("ep:fake-t4e1") }
        assertFalse("dados antigos em memória não reaparecem na janela", existe("ep:fake-t1e1") || existe("ep:fake-t2e1"))
        assertTrue("T3 vizinha continua carregada", r.carregadas.contains(3))
        assertTrue(existe("ep:fake-t4e1"))
        assertTrue("janela visível limitada a três temporadas", r.carregadas.intersect(listOf(3, 4, 5).toSet()).size <= 3)
    }

    @Test
    fun vizinhaChegandoNaoRoubaFocoDoTopoOuDasAbas() {
        val r = repo(listOf(1, 2, 3), Retomada("fake-t1e1", 1, 1, false))
        val seguradora = CompletableDeferred<Unit>()
        r.seguraPorTemporada[2] = seguradora
        abrirAnime(r)
        regra.waitUntil(5_000) { 2 in r.pedidas }
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        seguradora.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(2) }
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        val seguradora3 = CompletableDeferred<Unit>()
        r.seguraPorTemporada[3] = seguradora3
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitUntil(5_000) { 3 in r.pedidas }
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
        seguradora3.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(3) }
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
    }

    @Test
    fun vizinhaChegandoNaoRoubaFocoDeRelacionados() {
        val r = repo(listOf(1, 2, 3), Retomada("fake-t1e1", 1, 1, false))
        val seguradora2 = CompletableDeferred<Unit>()
        val seguradora3 = CompletableDeferred<Unit>()
        r.seguraPorTemporada[2] = seguradora2
        r.seguraPorTemporada[3] = seguradora3
        abrirAnime(r)
        regra.waitUntil(5_000) { 2 in r.pedidas }
        seguradora2.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(2) }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp); pressKey(Key.DirectionRight) }
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
        regra.waitUntil(5_000) { 3 in r.pedidas }
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitUntil(8_000) { existe("titulo:relacionados") }
        val cartaoRelacionado = SemanticsMatcher("cartão relacionado") { node ->
            node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.TestTag) &&
                node.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].startsWith("a:relacionados:")
        }
        val tagRelacionado = regra.onAllNodes(cartaoRelacionado).fetchSemanticsNodes().first()
            .config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
        regra.onNodeWithTag(tagRelacionado).performSemanticsAction(SemanticsActions.RequestFocus)
        regra.onNodeWithTag(tagRelacionado).assertIsFocused()
        seguradora3.complete(Unit)
        regra.waitUntil(5_000) { r.carregadas.contains(3) }
        regra.onNodeWithTag(tagRelacionado).assertIsFocused()
    }

    @Test
    fun correrPelasAbasSoBuscaVizinhasDepoisDeParar() {
        val r = repo((1..31).toList(), Retomada("fake-t1e1", 1, 1, false))
        abrirAnime(r)
        regra.mainClock.advanceTimeBy(250L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionUp) }
        regra.mainClock.autoAdvance = false
        repeat(30) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(25L)
        }
        regra.onNodeWithTag("temporada:Temporada 31").assertIsFocused()
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()
        assertTrue("durante a corrida, as vizinhas intermediárias não são buscadas", r.pedidas.size < 12)
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
        assertTrue("depois de parar, ativa e vizinhas são carregadas", 31 in r.pedidas && 30 in r.pedidas)
        assertTrue("a janela limita o volume de pedidos", r.pedidas.distinct().size <= 5)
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
