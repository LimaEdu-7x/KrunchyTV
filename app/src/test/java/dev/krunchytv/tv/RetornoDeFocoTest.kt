package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaInicio
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import dev.krunchytv.tv.dados.Episodio
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import dev.krunchytv.tv.ui.TelaBuscar
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.semantics.SemanticsProperties
import dev.krunchytv.tv.App
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhaArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Versão 0.9.8: bugs do retorno do usuário. Teclas reais, tudo por tag. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class RetornoDeFocoTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    /** Continuar com [n] itens distintos (mais do que cabem na tela). */
    private fun repoComContinuarLongo(n: Int): Pair<Repositorio, List<Continuar>> {
        val base = repoFalso()
        val modelo = runBlocking { base.continuar() }
        val longos = (0 until n).map { i ->
            val c = modelo[i % modelo.size]
            Continuar(c.anime.copy(id = "v$i"), c.episodio.copy(id = "ve$i"))
        }
        return object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> = longos
        } to longos
    }

    private fun comporInicio(repo: Repositorio, primeiroTag: String) {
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
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag(primeiroTag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun estaFocado(tag: String): Boolean {
        val no = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull() ?: return false
        return no.config.any { it.key.name == "Focused" && it.value == true }
    }

    private fun esperarFocado(tag: String, timeoutMs: Long = 8_000) {
        regra.waitUntil(timeoutMillis = timeoutMs) { estaFocado(tag) }
        regra.waitForIdle()
    }

    /** Cards do Continuar com foco real: nunca mais de um. */
    private fun focadosContinuar(): List<String> =
        (0 until 8).map { "c:v$it" }.filter { estaFocado(it) }

    private fun focadosTodos(): List<String> =
        (focadosContinuar() + listOf("destaque:principal", "menu:pilula", "menu:painel").filter { estaFocado(it) })

    // ------------------------------------------------------------ 1. Continuar assistindo

    @Test
    fun continuar_doUltimoCardDescerESubirDevolveFocoRealAoMesmoCard() {
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().id()}")
        esperarFocado("destaque:principal")
        regra.descerAteFocar("c:${itens.first().id()}")
        pressionar(Key.DirectionRight, itens.size - 1)
        val ultimo = "c:${itens.last().id()}"
        esperarFocado(ultimo)

        for (fileiras in 1..4) {
            pressionar(Key.DirectionDown, fileiras)
            assertTrue("Descer sai do último card", !estaFocado(ultimo))
            pressionar(Key.DirectionUp, fileiras)
            regra.mainClock.advanceTimeBy(600L)
            regra.waitForIdle()
            assertTrue(
                "Ao subir $fileiras fileira(s) o foco real volta ao último card; foco em ${focadosTodos()}",
                focadosContinuar() == listOf(ultimo),
            )
        }
    }

    @Test
    fun continuar_daPilulaBaixoChegaAoCardComFocoReal() {
        val (repo, itens) = repoComContinuarLongo(8)
        val primeiro = "c:${itens.first().id()}"
        comporInicio(repo, primeiro)
        esperarFocado("destaque:principal")
        pressionar(Key.DirectionUp)
        esperarFocado("menu:pilula")
        // Baixo da pílula passa pelo destaque e chega ao card, sempre com um único foco real.
        pressionar(Key.DirectionDown)
        esperarFocado("destaque:principal")
        pressionar(Key.DirectionDown)
        esperarFocado(primeiro)
        assertTrue("Só o primeiro card tem foco: ${focadosTodos()}", focadosTodos() == listOf(primeiro))
    }

    // ------------------------------------------------------------ 2. Tamanho do card

    @Test
    fun cardContinuar_inicio25PorCentoMaiorSemCorteNoFoco() {
        val (repo, itens) = repoComContinuarLongo(8)
        comporInicio(repo, "c:${itens.first().id()}")
        val (l, a) = tamanhoDp("c:${itens.first().id()}")
        assertEquals("largura Início", 205f * 1.25f, l, 1f)
        assertEquals("altura Início", 115f * 1.25f, a, 1f)
    }

    @Test
    fun cardContinuar_minhaArea45PorCentoMaior() {
        val (repo, itens) = repoComContinuarLongo(8)
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = repo,
                    abaAtiva = Aba.MinhaArea,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("c:${itens.first().id()}").fetchSemanticsNodes().isNotEmpty()
        }
        val (l, a) = tamanhoDp("c:${itens.first().id()}")
        assertEquals("largura Minha área", 205f * 1.45f, l, 1f)
        assertEquals("altura Minha área", 115f * 1.45f, a, 1f)
    }

    // ------------------------------------------------------------ 3. Temporadas que não cabem

    private fun comporAnimeComTemporadas(n: Int) {
        val base = repoFalso()
        val repo = object : Repositorio by base {
            override suspend fun temporadas(animeId: String) = temporadasDe(episodios(animeId))
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) = episodios(animeId).filter { it.temporada == temporada }
            override suspend fun episodioPorId(animeId: String, episodioId: String) = episodios(animeId).firstOrNull { it.id == episodioId }
            override suspend fun episodios(animeId: String): List<Episodio> {
                val modelo = base.episodios(animeId).first()
                return (1..n).flatMap { t ->
                    (1..2).map { e -> modelo.copy(id = "t${t}e$e", temporada = t, numero = e, progressoSeg = 0) }
                }
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = repo, animeId = "113415", aoAbrirPlayer = { _, _ -> }) } }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        regra.onNodeWithTag("botao:episodios").requestFocus()
        regra.onNodeWithTag("botao:episodios").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
    }

    private fun focarTemporada(t: Int) {
        regra.onNodeWithTag("temporada:Temporada $t").requestFocus()
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
    }

    private fun janela(): Rect = regra.onNodeWithTag("temporadas:janela").fetchSemanticsNode().boundsInRoot

    /** Retângulo da aba sem recorte da janela (posição + tamanho de layout). */
    private fun abaRect(t: Int): Rect {
        val n = regra.onNodeWithTag("temporada:Temporada $t").fetchSemanticsNode()
        val p = n.positionInRoot
        return Rect(p.x, p.y, p.x + n.size.width, p.y + n.size.height)
    }

    @Test
    fun temporadas_ativaCentralizadaNoMeioEEncostaNasPontas() {
        comporAnimeComTemporadas(16)
        val j = janela()
        focarTemporada(8)
        val c8 = abaRect(8).center.x
        assertEquals("T8 no centro da barra", j.center.x, c8, 2f)
        focarTemporada(1)
        val margem = 6f * regra.density.density // padding do contêiner das abas
        assertEquals("T1 encosta na borda esquerda", j.left + margem, abaRect(1).left, 2f)
        focarTemporada(16)
        assertEquals("T16 encosta na borda direita", j.right - margem, abaRect(16).right, 2f)
    }

    @Test
    fun temporadas_poucasTemporadasFicamComoEstavam() {
        comporAnimeComTemporadas(3)
        assertTrue("sem setas", regra.onAllNodesWithTag("temporadas:mais").fetchSemanticsNodes().isEmpty())
        assertTrue("sem setas", regra.onAllNodesWithTag("temporadas:menos").fetchSemanticsNodes().isEmpty())
        val j = janela()
        assertEquals("T1 no começo da janela", j.left + 6f * regra.density.density, abaRect(1).left, 2f)
    }

    // ------------------------------------------------------------ 4. Voltar cai onde estava

    private fun tagFocada(): String? =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().firstOrNull()?.config?.let { c -> if (SemanticsProperties.TestTag in c) c[SemanticsProperties.TestTag] else null }

    private fun posicao(tag: String): Pair<Float, Float> {
        val p = regra.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot
        return p.x to p.y
    }

    private fun voltar() {
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()
    }

    private fun comporApp(repo: Repositorio) {
        regra.setContent { KrunchyTVTheme { App(repositorio = repo, aoSair = {}) } }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
    }

    /** OK no item focado abre outra tela; Voltar devolve o mesmo item, na mesma posição da tela. */
    private fun assertVoltaIgual(tag: String, depoisDoOk: () -> Unit) {
        esperarFocado(tag)
        val antes = posicao(tag)
        pressionar(Key.DirectionCenter)
        depoisDoOk()
        voltar()
        val rels = regra.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("rel") { n -> SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith("a:relacionados:") }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }
        assertTrue("Depois de voltar o foco devia estar em $tag, mas está em ${tagFocada()}; compostos: $rels", estaFocado(tag))
        val depois = posicao(tag)
        assertEquals("$tag: x depois de voltar", antes.first, depois.first, 2f)
        assertEquals("$tag: y depois de voltar", antes.second, depois.second, 2f)
    }

    @Test
    fun voltar_inicioFileiraFundoMesmoCardMesmaPosicao() {
        val repo = repoFalso()
        val fileiras = runBlocking { repo.fileirasInicio() }
        val f = fileiras[minOf(2, fileiras.lastIndex)]
        val anime = f.animes[minOf(3, f.animes.lastIndex)]
        val tag = "a:${f.id}:${anime.id}"
        comporApp(repo)
        regra.descerAteFocar("a:${f.id}:${f.animes.first().id}", maxPassos = 14)
        pressionar(Key.DirectionRight, f.animes.indexOf(anime))
        assertVoltaIgual(tag) { esperarFocado("botao:principal") }
    }

    @Test
    fun voltar_relacionadosMesmoCardMesmaPosicao() {
        val repo = repoFalso()
        val animeId = runBlocking { repo.fileirasInicio() }.first().animes.first().id
        val relacionados = runBlocking {
            val a = repo.anime(animeId)
            repo.animesDoGenero(a.generos.first()).filter { it.id != animeId }.take(12)
        }
        assertTrue("precisa de 3 relacionados", relacionados.size >= 3)
        regra.setContent {
            KrunchyTVTheme { App(repositorio = repo, aoSair = {}) }
        }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        val fileira0 = runBlocking { repo.fileirasInicio() }.first()
        regra.descerAteFocar("a:${fileira0.id}:$animeId", maxPassos = 14)
        pressionar(Key.DirectionCenter)
        esperarFocado("botao:principal")
        val alvo = "a:relacionados:${relacionados[2].id}"
        assertTrue("desce até os relacionados", regra.descerAteExistir(alvo, maxPassos = 12))
        regra.descerAteFocar("a:relacionados:${relacionados.first().id}", maxPassos = 6)
        pressionar(Key.DirectionRight, 2)
        assertVoltaIgual(alvo) {
            // A página do outro anime abriu.
            esperarFocado("botao:principal")
        }
    }

    /**
     * Mesmo molde do App: a tela some da composição (como ao abrir um anime) e volta com o estado salvo.
     * Anda com [preparar], guarda o item focado e a posição, abre, volta e compara.
     */
    private fun testarVolta(
        tela: @androidx.compose.runtime.Composable (abrir: () -> Unit) -> Unit,
        esperaTela: String,
        preparar: () -> String,
        depois: (String) -> Unit = {},
    ) {
        var fora by androidx.compose.runtime.mutableStateOf(false)
        regra.setContent {
            KrunchyTVTheme {
                val estado = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (!fora) {
                    estado.SaveableStateProvider("tela") { tela { fora = true } }
                } else {
                    estado.SaveableStateProvider("outra") {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier.testTag("fora"),
                        )
                    }
                }
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag(esperaTela).fetchSemanticsNodes().isNotEmpty() }
        val tag = preparar()
        esperarFocado(tag)
        val antes = posicao(tag)
        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("fora").fetchSemanticsNodes().isNotEmpty() }
        regra.runOnIdle { fora = false }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
        assertTrue("Depois de voltar o foco devia estar em $tag, mas está em ${tagFocada()}", estaFocado(tag))
        val depoisPos = posicao(tag)
        assertEquals("$tag: x", antes.first, depoisPos.first, 2f)
        assertEquals("$tag: y", antes.second, depoisPos.second, 2f)
        depois(tag)
    }

    @Test
    fun voltar_minhaAreaMesmoItemMesmaPosicao() {
        val repo = repoFalso()
        testarVolta(
            tela = { abrir ->
                TelaMinhaArea(
                    repositorio = repo, abaAtiva = Aba.MinhaArea, aoEscolherAba = {},
                    aoAbrirAnime = { abrir() }, aoAbrirPlayer = { _, _ -> abrir() },
                )
            },
            esperaTela = "c:${runBlocking { repo.continuar() }.first().anime.id}",
            preparar = {
                regra.descerAteFocar("c:${runBlocking { repo.continuar() }.first().anime.id}", maxPassos = 6)
                pressionar(Key.DirectionDown, 2)
                pressionar(Key.DirectionRight)
                tagFocada() ?: error("nada focado")
            },
        )
    }

    @Test
    fun voltar_generosMesmoGeneroMesmaPosicao() {
        val repo = repoFalso()
        testarVolta(
            tela = { abrir ->
                dev.krunchytv.tv.ui.TelaGeneros(
                    repositorio = repo, abaAtiva = Aba.Generos, aoEscolherAba = {},
                    aoAbrirGenero = { abrir() }, aoAbrirAnime = { abrir() },
                )
            },
            esperaTela = "g:${runBlocking { repo.generos() }.first().id}",
            preparar = {
                regra.onNodeWithTag("g:${runBlocking { repo.generos() }.first().id}").requestFocus()
                regra.waitForIdle()
                pressionar(Key.DirectionDown, 2)
                pressionar(Key.DirectionRight)
                tagFocada() ?: error("nada focado")
            },
        )
    }

    @Test
    fun voltar_buscarMantemTextoResultadosEFoco() {
        val repo = repoFalso()
        testarVolta(
            tela = { abrir ->
                TelaBuscar(
                    repositorio = repo, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = { abrir() }, aoAbrirGenero = { abrir() },
                )
            },
            esperaTela = "tecla:o",
            preparar = {
                for (letra in listOf("o", "n", "e")) {
                    regra.onNodeWithTag("tecla:$letra").requestFocus()
                    regra.waitForIdle()
                    pressionar(Key.DirectionCenter)
                }
                regra.mainClock.advanceTimeBy(1_500L)
                regra.waitForIdle()
                regra.waitUntil(timeoutMillis = 8_000) {
                    regra.onAllNodesWithTag("buscar:resultados").fetchSemanticsNodes().isNotEmpty()
                }
                val primeiro = regra.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("bp") { n ->
                    SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith("bp:")
                }).fetchSemanticsNodes().first().config[SemanticsProperties.TestTag]
                regra.onNodeWithTag(primeiro).requestFocus()
                regra.waitForIdle()
                pressionar(Key.DirectionRight)
                tagFocada() ?: error("nada focado")
            },
            depois = {
                assertTrue(
                    "A busca continua com os resultados",
                    regra.onAllNodesWithTag("buscar:resultados").fetchSemanticsNodes().isNotEmpty(),
                )
            },
        )
    }

    // ------------------------------------------------------------ 5. Buscar

    private fun comporBuscar(repo: Repositorio) {
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = {}, aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("tecla:o").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun digitar(texto: String) {
        for (letra in texto) {
            regra.onNodeWithTag("tecla:$letra").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(1_500L)
        regra.waitForIdle()
    }

    private fun tagsResultados(): List<String> =
        regra.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("bp") { n ->
            SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith("bp:")
        }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }

    @Test
    fun buscar_okNaSugestaoLevaOFocoAoPrimeiroResultado() {
        comporBuscar(repoFalso())
        digitar("on")
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(2_000L)
        regra.waitForIdle()
        val primeiro = tagsResultados().firstOrNull()
        assertTrue("há resultados", primeiro != null)
        assertTrue("Foco no 1º resultado ($primeiro), não em ${tagFocada()}", estaFocado(primeiro!!))
    }

    @Test
    fun buscar_okNaSugestaoComRedeLentaLevaOFocoAoPrimeiroResultado() {
        val base = repoFalso()
        val lento = object : Repositorio by base {
            override suspend fun buscar(termo: String): List<dev.krunchytv.tv.dados.Anime> {
                kotlinx.coroutines.delay(700L)
                return base.buscar(termo)
            }
        }
        comporBuscar(lento)
        digitar("on")
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(3_000L)
        regra.waitForIdle()
        val primeiro = tagsResultados().firstOrNull()
        assertTrue("há resultados", primeiro != null)
        assertTrue("Foco no 1º resultado ($primeiro), não em ${tagFocada()}", estaFocado(primeiro!!))
    }

    /** Abre o menu lateral pela pílula e escolhe a aba (OK no item). */
    private fun irParaAba(aba: Aba) {
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("menu:${aba.name}").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("menu:${aba.name}").requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
    }

    private fun comporAppEmBuscar() {
        regra.setContent { KrunchyTVTheme { App(repositorio = repoFalso(), aoSair = {}) } }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        irParaAba(Aba.Buscar)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("tecla:o").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun buscar_trocarDeAbaEVoltarLimpaTextoEResultados() {
        comporAppEmBuscar()
        digitar("one")
        regra.waitUntil(timeoutMillis = 8_000) { tagsResultados().isNotEmpty() }
        irParaAba(Aba.Inicio)
        irParaAba(Aba.Buscar)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("tecla:o").fetchSemanticsNodes().isNotEmpty() }
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
        assertTrue("Os resultados somem ao voltar à aba", tagsResultados().isEmpty())
        assertTrue("O campo volta vazio", regra.onAllNodesWithText("one").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun buscar_voltarDeUmAnimeAbertoPelaBuscaMantemABusca() {
        comporAppEmBuscar()
        digitar("one")
        regra.waitUntil(timeoutMillis = 8_000) { tagsResultados().isNotEmpty() }
        val primeiro = tagsResultados().first()
        regra.onNodeWithTag(primeiro).requestFocus()
        regra.waitForIdle()
        pressionar(Key.DirectionCenter)
        esperarFocado("botao:principal")
        voltar()
        assertTrue("Os resultados continuam", tagsResultados().isNotEmpty())
        assertTrue("O texto continua", regra.onAllNodesWithText("one").fetchSemanticsNodes().isNotEmpty())
    }

    // ------------------------------------------------------------ 6. Ajustes recomeça do início

    @Test
    fun ajustes_sairDaAbaEVoltarComecaDoInicio() {
        regra.setContent { KrunchyTVTheme { App(repositorio = repoFalso(), aoSair = {}) } }
        regra.waitForIdle()
        esperarFocado("destaque:principal")
        irParaAba(Aba.Ajustes)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("ajustes:lista").fetchSemanticsNodes().isNotEmpty() }
        val primeiraLinha = tagFocada()
        pressionar(Key.DirectionDown, 3)
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()
        assertTrue("entrou numa subtela", tagsComPrefixo("ajustes:subtela:").isNotEmpty())
        irParaAba(Aba.Inicio)
        irParaAba(Aba.Ajustes)
        regra.waitUntil(timeoutMillis = 8_000) { regra.onAllNodesWithTag("ajustes:lista").fetchSemanticsNodes().isNotEmpty() }
        regra.mainClock.advanceTimeBy(1_000L)
        regra.waitForIdle()
        assertTrue("voltou à lista, sem subtela", tagsComPrefixo("ajustes:subtela:").isEmpty())
        assertEquals("foco na primeira linha", primeiraLinha, tagFocada())
    }

    private fun tagsComPrefixo(prefixo: String): List<String> =
        regra.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("p") { n ->
            SemanticsProperties.TestTag in n.config && n.config[SemanticsProperties.TestTag].startsWith(prefixo)
        }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }

    // ------------------------------------------------------------ 7. Lista de idiomas padrão

    private fun montarAudioELegendas() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        dev.krunchytv.tv.ui.PreferenciasApp.limparTudo(ctx)
        dev.krunchytv.tv.ui.PreferenciasApp.salvarIdiomaAudio(ctx, "Inglês")
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.TelaAjustes(
                    aoEscolherAba = {}, secaoInicial = dev.krunchytv.tv.ui.SecaoAjustes.AudioELegendas,
                )
            }
        }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    private fun avancar() {
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
    }

    private fun voltarAjustes() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        avancar()
    }

    @Test
    fun idiomas_listaAbreComOkMarcaOAtualFocaNeleEsquerdaNaoSaiEVoltarDevolveAFoco() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        montarAudioELegendas()
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()

        pressionar(Key.DirectionCenter); avancar()
        assertTrue("a lista abriu", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        val opcoes = dev.krunchytv.tv.ui.PreferenciasApp.idiomasAudioDisponiveis
        val atual = opcoes.indexOf("Inglês")
        assertTrue("o foco vai ao item atual", estaFocado("ajustes:idioma:opcao:$atual"))
        assertTrue(
            "o atual tem check",
            regra.onAllNodesWithTag("ajustes:idioma:opcao:$atual:check", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )

        // Esquerda e Direita não saem da tela nem mexem na lista.
        pressionar(Key.DirectionLeft); avancar()
        assertTrue("Esquerda não fecha a lista", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        assertTrue("o foco continua no item", estaFocado("ajustes:idioma:opcao:$atual"))
        assertTrue("a subtela continua", regra.onAllNodesWithTag("ajustes:subtela:AudioELegendas").fetchSemanticsNodes().isNotEmpty())

        // Desce e escolhe com OK: salva e move o check.
        pressionar(Key.DirectionDown); avancar()
        pressionar(Key.DirectionCenter); avancar()
        assertEquals(opcoes[atual + 1], dev.krunchytv.tv.ui.PreferenciasApp.lerIdiomaAudio(ctx))
        assertTrue(
            "o check acompanha a escolha",
            regra.onAllNodesWithTag("ajustes:idioma:opcao:${atual + 1}:check", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty(),
        )

        // Voltar fecha a lista e devolve o foco à linha.
        voltarAjustes()
        assertTrue("a lista fechou", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("ajustes:audio:idioma").assertIsFocused()
    }

    @Test
    fun idiomas_legendaTambemAbreEmLista() {
        montarAudioELegendas()
        pressionar(Key.DirectionDown); avancar()
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
        pressionar(Key.DirectionCenter); avancar()
        assertTrue("a lista abriu", regra.onAllNodesWithTag("ajustes:idioma:lista").fetchSemanticsNodes().isNotEmpty())
        voltarAjustes()
        regra.onNodeWithTag("ajustes:legenda:idioma").assertIsFocused()
    }

    @Test
    fun buscar_gradeAlcancavelPorInteiroVindoDoTeclado() {
        comporBuscar(repoFalso())
        digitar("o")
        regra.waitUntil(timeoutMillis = 8_000) { tagsResultados().size >= 4 }
        val todos = tagsResultados()
        val visitados = linkedSetOf<String>()
        fun anota() { tagFocada()?.let { if (it.startsWith("bp:")) visitados += it } }
        // Entra na grade pela direita de cada linha do teclado.
        for (tecla in listOf("f", "l", "r", "x")) {
            regra.onNodeWithTag("tecla:$tecla").requestFocus()
            regra.waitForIdle()
            pressionar(Key.DirectionRight)
            anota()
            // Percorre: direita, baixo, esquerda, baixo...
            repeat(3) {
                pressionar(Key.DirectionRight); anota()
                pressionar(Key.DirectionDown); anota()
                pressionar(Key.DirectionLeft); anota()
                pressionar(Key.DirectionDown); anota()
            }
        }
        val naoAlcancados = todos.take(8).filter { it !in visitados }
        assertTrue("Itens não alcançados com as setas: $naoAlcancados (visitados=$visitados)", naoAlcancados.isEmpty())
    }

    /** Tamanho de layout (sem a escala de foco e sem o recorte da tela) em dp. */
    private fun tamanhoDp(tag: String): Pair<Float, Float> {
        val n = regra.onNodeWithTag(tag).fetchSemanticsNode()
        val d = regra.density.density
        return (n.size.width / d) to (n.size.height / d)
    }

    private fun Continuar.id() = anime.id
}
