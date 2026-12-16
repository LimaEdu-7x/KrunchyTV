package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaGenero
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regressão 0.9.8: itens 3, 7, 9 e 12. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class FocoItensTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun estaFocado(tag: String): Boolean {
        val nos = regra.onAllNodesWithTag(tag).fetchSemanticsNodes()
        return nos.any { no -> no.config.any { it.key.name == "Focused" && it.value == true } }
    }

    private fun tagFocada(): String? =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.let { c ->
            if (SemanticsProperties.TestTag in c) c[SemanticsProperties.TestTag] else "(sem tag)"
        }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else null
        }

    private fun avancar(ms: Long) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    // ---------------------------------------------------------------- 7. Voltar exato em TelaGenero

    private fun repoComGeneroLongo(n: Int): Pair<Repositorio, String> {
        val base = repoFalso()
        val generoId = runBlocking { base.generos().first().id }
        val modelo = runBlocking { base.animesDoGenero(generoId) }
        val longos = (0 until n).map { i -> modelo[i % modelo.size].copy(id = "g$i") }
        val repo = object : Repositorio by base {
            override suspend fun animesDoGenero(id: String): List<Anime> = longos
        }
        return repo to generoId
    }

    @Test
    fun voltar_paginaDeUmGeneroMesmoCartaoMesmaRolagem() {
        val (repo, generoId) = repoComGeneroLongo(30)
        var fora by mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                val estado = rememberSaveableStateHolder()
                if (!fora) {
                    estado.SaveableStateProvider("genero") {
                        TelaGenero(
                            generoId = generoId,
                            repositorio = repo,
                            aoAbrirAnime = { fora = true },
                            aoVoltar = {},
                        )
                    }
                } else {
                    estado.SaveableStateProvider("outra") {
                        Box(Modifier.testTag("fora"))
                    }
                }
            }
        }
        regra.waitForIdle()
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("gp:g0").fetchSemanticsNodes().isNotEmpty() }
        regra.waitUntil(8_000) { estaFocado("gp:g0") }
        // Desce duas linhas e anda 2 cartões: o cartão focado exige rolagem.
        pressionar(Key.DirectionDown, 2)
        pressionar(Key.DirectionRight, 2)
        avancar(800)
        val alvo = tagFocada() ?: error("nada focado antes de abrir")
        assertTrue("o cartão alvo é da grade: $alvo", alvo.startsWith("gp:"))
        val antes = regra.onNodeWithTag(alvo).fetchSemanticsNode().positionInRoot
        println("GENERO antes $alvo pos=$antes")

        pressionar(Key.DirectionCenter)
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle { fora = false }
        regra.waitForIdle()
        avancar(1_500)
        println("GENERO depois foco=${tagsFocadas()}")
        assertTrue("Depois de voltar o foco devia estar em $alvo, mas está em ${tagFocada()}", estaFocado(alvo))
        val depois = regra.onNodeWithTag(alvo).fetchSemanticsNode().positionInRoot
        println("GENERO depois $alvo pos=$depois")
        assertEquals("$alvo: x depois de voltar", antes.x, depois.x, 2f)
        assertEquals("$alvo: y depois de voltar (rolagem)", antes.y, depois.y, 2f)
    }

    // ---------------------------------------------------------------- 9. Buscar (sugestão, lista rolada, resposta lenta)

    private fun repoComResultadosLongos(): Repositorio {
        val base = repoFalso()
        val extras: List<Anime> = runBlocking { base.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        return object : Repositorio by base {
            override suspend fun buscar(texto: String): List<Anime> {
                val achados = base.buscar(texto)
                val ids = achados.map { it.id }.toSet()
                return achados + extras.filter { it.id !in ids }
            }
        }
    }

    private fun comporBuscar(repo: Repositorio) {
        PreferenciasApp.limparHistoricoBusca(ApplicationProvider.getApplicationContext())
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = {}, aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("tecla:o").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun digitarBusca(texto: String) {
        for (letra in texto) {
            regra.onNodeWithTag("tecla:$letra").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(2_500L)
        regra.waitForIdle()
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tagsResultados(): List<String> =
        regra.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("bp") { n ->
            SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith("bp:")
        }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }

    @Test
    fun buscar_okNaSugestaoComListaRoladaFocaOPrimeiroCartao() {
        val repo = repoComResultadosLongos()
        comporBuscar(repo)
        digitarBusca("one")
        // Rola a lista de resultados para longe do topo: o 1º cartão deixa de estar composto.
        regra.onNodeWithTag("buscar:resultados").performScrollToIndex(6)
        regra.waitForIdle()
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        val textoSugestao = runBlocking { repo.sugestoes("one") }.first()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(2_500L)
        regra.waitForIdle()
        val esperado = "bp:${runBlocking { repo.buscar(textoSugestao) }.first().id}"
        println("BUSCAR_ROLADA esperado=$esperado foco=${tagsFocadas()} resultados=${tagsResultados().take(4)}")
        assertTrue("Foco esperado em $esperado; focado em ${tagFocada()}; cartões: ${tagsResultados().take(6)}", estaFocado(esperado))
    }

    @Test
    fun buscar_okNaSugestaoComRespostaLentaMuitoLentaFocaOPrimeiroCartao() {
        val base = repoComResultadosLongos()
        val lento = object : Repositorio by base {
            override suspend fun buscar(texto: String): List<Anime> {
                delay(1_500L)
                return base.buscar(texto)
            }
        }
        comporBuscar(lento)
        // Digita com a busca lenta e espera os resultados de "on" chegarem.
        for (letra in "on") {
            regra.onNodeWithTag("tecla:$letra").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionCenter)
        }
        regra.waitUntil(12_000) { tagsResultados().isNotEmpty() }
        regra.waitForIdle()
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        val textoSugestao = runBlocking { base.sugestoes("on") }.first()
        pressionar(Key.DirectionCenter)
        // Espera a busca lenta terminar de verdade (relógio virtual).
        regra.mainClock.advanceTimeBy(4_000L)
        regra.waitForIdle()
        val esperado = "bp:${runBlocking { base.buscar(textoSugestao) }.first().id}"
        println("BUSCAR_LENTA esperado=$esperado foco=${tagsFocadas()} resultados=${tagsResultados().take(4)}")
        assertTrue("Foco esperado em $esperado; focado em ${tagFocada()}; cartões: ${tagsResultados().take(6)}", estaFocado(esperado))
    }

    @Test
    fun buscar_respostaLentaNaoRoubaFocoSeUsuarioJaMudouDeItem() {
        val base = repoFalso()
        val lento = object : Repositorio by base {
            override suspend fun buscar(texto: String): List<Anime> {
                delay(1_500L)
                return base.buscar(texto)
            }
        }
        comporBuscar(lento)
        for (letra in "on") {
            regra.onNodeWithTag("tecla:$letra").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionCenter)
        }
        regra.waitUntil(12_000) { tagsResultados().isNotEmpty() }
        regra.waitForIdle()
        regra.waitUntil(8_000) { regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        // Enquanto a resposta lenta não chega, o usuário sobe de volta para o teclado.
        pressionar(Key.DirectionUp)
        val focoAntes = tagFocada()
        assertTrue("o usuário está no teclado: $focoAntes", focoAntes?.startsWith("tecla:") == true)
        println("BUSCAR_LENTA_USUARIO foco antes=$focoAntes")
        regra.mainClock.advanceTimeBy(4_000L)
        regra.waitForIdle()
        val focoDepois = tagFocada()
        println("BUSCAR_LENTA_USUARIO foco depois=$focoDepois")
        assertEquals("A resposta lenta não pode arrastar o foco depois que o usuário saiu", focoAntes, focoDepois)
    }

    @Test
    fun buscar_okNaSugestaoComListaMuitoRoladaEmQuadrosManuais() {
        val repo = repoComResultadosLongos()
        comporBuscar(repo)
        // Digita com o relógio automático e para antes de escolher a sugestão.
        digitarBusca("one")
        regra.onNodeWithTag("buscar:resultados").performScrollToIndex(6)
        regra.waitForIdle()
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        val textoSugestao = runBlocking { repo.sugestoes("one") }.first()
        val esperado = "bp:${runBlocking { repo.buscar(textoSugestao) }.first().id}"
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        // Avança 250 ms (espera da busca) + 120 quadros (2 s) um a um.
        var quadros = 0
        while (quadros < 140 && !estaFocado(esperado)) {
            if (quadros < 20) regra.mainClock.advanceTimeBy(20L) else regra.mainClock.advanceTimeByFrame()
            regra.waitForIdle()
            quadros++
        }
        val foco = tagsFocadas()
        regra.mainClock.autoAdvance = true
        println("BUSCAR_QUADROS esperado=$esperado foco=$foco quadros=$quadros")
        assertTrue("Foco esperado em $esperado em quadros manuais; foco em $foco (quadros=$quadros)", foco == listOf(esperado))
    }

    // ---------------------------------------------------------------- 3. Barra de temporadas com 15 ou mais

    @Test
    fun temporadas_vinteEUmaTemporadasAtivaCentralizadaESetasSemSobra() {
        val base = repoFalso()
        val repo = object : Repositorio by base {
            override suspend fun episodios(animeId: String): List<Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..21).flatMap { t ->
                    (1..2).map { e -> modelo.copy(id = "t${t}e$e", temporada = t, numero = e, progressoSeg = 0) }
                }
            }
            // `by base` delega também os corpos padrão ao falso; a tela lê estes dois em séries longas.
            override suspend fun temporadas(animeId: String) =
                episodios(animeId).groupBy { it.temporada }.toSortedMap()
                    .map { (n, l) -> dev.krunchytv.tv.dados.Temporada(n, "Temporada $n", l.size) }
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) =
                episodios(animeId).filter { it.temporada == temporada }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        val janela = regra.onNodeWithTag("temporadas:janela").fetchSemanticsNode().boundsInRoot
        fun abaRect(t: Int): Rect {
            val n = regra.onNodeWithTag("temporada:Temporada $t").fetchSemanticsNode()
            val p = n.positionInRoot
            return Rect(p.x, p.y, p.x + n.size.width, p.y + n.size.height)
        }
        println("TEMPS janela=$janela T1=${abaRect(1)} T11=${abaRect(11)} T21=${abaRect(21)}")
        // Foca a temporada 11 pelo teclado a partir da 1.
        regra.onNodeWithTag("temporada:Temporada 1").requestFocus()
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        // Direita x10 entre abas.
        repeat(10) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(350L)
            regra.waitForIdle()
        }
        println("TEMPS foco=${tagsFocadas()} T11=${abaRect(11)} janela=$janela")
        assertEquals("T11 no centro da barra", janela.center.x, abaRect(11).center.x, 2f)
        assertTrue("seta direita existe no meio", regra.onAllNodesWithTag("temporadas:mais").fetchSemanticsNodes().isNotEmpty())
        val seta = regra.onNodeWithTag("temporadas:mais").fetchSemanticsNode().boundsInRoot
        println("TEMPS seta=$seta janela.right=${janela.right}")
        assertTrue("seta não encosta na janela (folga >= 1dp): seta.left=${seta.left}, janela.right=${janela.right}",
            seta.left >= janela.right + regra.density.density * 1f)
        // Vai até a última temporada (21).
        repeat(10) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.mainClock.advanceTimeBy(350L)
            regra.waitForIdle()
        }
        println("TEMPS fim foco=${tagsFocadas()} T21=${abaRect(21)} janela=$janela")
        assertEquals("T21 no fim encosta na borda direita da janela", janela.right - 6f * regra.density.density, abaRect(21).right, 2f)
        assertTrue("sem seta direita no fim", regra.onAllNodesWithTag("temporadas:mais").fetchSemanticsNodes().isEmpty())
    }

    // ---------------------------------------------------------------- 12. Lista de idiomas

    private fun montarAudioELegendas() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        PreferenciasApp.salvarIdiomaAudio(ctx, "Inglês")
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(aoEscolherAba = {}, secaoInicial = SecaoAjustes.AudioELegendas)
            }
        }
        regra.waitForIdle()
        avancar(600)
    }

    @Test
    fun idiomas_esquerdaNaoVazaEFocoVoltaALinhaCerta() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        montarAudioELegendas()
        assertTrue("abre na linha de áudio", estaFocado("ajustes:audio:idioma"))
        pressionar(Key.DirectionCenter); avancar(500)
        assertTrue("lista aberta", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        val opcoes = PreferenciasApp.idiomasAudioDisponiveis
        val atual = opcoes.indexOf("Inglês")
        assertTrue("foco no atual", estaFocado("ajustes:idioma:opcao:$atual"))
        // Esquerda e Direita várias vezes: nada vaza, lista continua aberta e foco fica.
        pressionar(Key.DirectionLeft, 5); avancar(200)
        pressionar(Key.DirectionRight, 5); avancar(200)
        assertTrue("lista continua aberta", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        assertTrue("subtela continua", regra.onAllNodesWithTag("ajustes:subtela:AudioELegendas").fetchSemanticsNodes().isNotEmpty())
        assertTrue("foco continua na opção $atual: ${tagsFocadas()}", estaFocado("ajustes:idioma:opcao:$atual"))
        // Voltar devolve o foco à linha de áudio.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle(); avancar(500)
        assertTrue("lista fechou", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isEmpty())
        assertTrue("foco na linha de áudio: ${tagsFocadas()}", estaFocado("ajustes:audio:idioma"))

        // Agora legenda: desce, abre, Esquerda, Voltar -> linha de legenda.
        pressionar(Key.DirectionDown); avancar(200)
        assertTrue("foco na linha de legenda", estaFocado("ajustes:legenda:idioma"))
        pressionar(Key.DirectionCenter); avancar(500)
        assertTrue("lista de legenda aberta", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        pressionar(Key.DirectionLeft, 4); avancar(200)
        assertTrue("continua na lista de legenda", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle(); avancar(500)
        assertTrue("foco volta à linha de legenda: ${tagsFocadas()}", estaFocado("ajustes:legenda:idioma"))
        assertEquals("um único foco real", 1, tagsFocadas().size)
    }
}
