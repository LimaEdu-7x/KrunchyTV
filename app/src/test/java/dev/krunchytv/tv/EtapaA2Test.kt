package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.TelaAnime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaA2Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun tagFocada(): String {
        val nos = regra.onAllNodes(isFocused()).fetchSemanticsNodes()
        return nos.firstOrNull()?.config?.getOrNull(SemanticsProperties.TestTag).orEmpty()
    }

    @Test
    fun baixoDosBotoesChegaAEpisodioEmTodosOs40Animes() {
        val repo = repositorio()
        val todosIds = runBlocking {
            val ids = linkedSetOf<String>()
            repo.continuar().forEach { ids.add(it.anime.id) }
            repo.fileirasInicio().forEach { f -> f.animes.forEach { ids.add(it.id) } }
            repo.generos().forEach { g -> repo.animesDoGenero(g.id).forEach { ids.add(it.id) } }
            ids.toList()
        }
        assertTrue("Esperado ao menos 40 animes no catálogo, achou ${todosIds.size}", todosIds.size >= 40)

        var animeIdAtual by mutableStateOf(todosIds.first())
        regra.setContent {
            KrunchyTVTheme {
                androidx.compose.runtime.key(animeIdAtual) {
                    TelaAnime(repo, animeIdAtual, aoAbrirPlayer = { _, _ -> })
                }
            }
        }

        for (id in todosIds) {
            animeIdAtual = id
            regra.waitForIdle()
            regra.waitUntil(timeoutMillis = 3_000) {
                regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
            }
            regra.waitForIdle()
            regra.onNodeWithTag("botao:principal").assertIsFocused()

            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            val focada = tagFocada()
            assertTrue("Anime $id: Baixo dos botões deveria focar um episódio, mas focou '$focada'", focada.startsWith("ep:"))
        }
    }

    @Test
    fun baixoChegaAoEpisodioDepoisDeRolarAteOFimEVoltarAosBotoes() {
        val repo = repositorio()
        val eps = runBlocking { repo.episodios("21") }
        val ultimoEp = eps.filter { it.temporada == eps.first().temporada }.last()

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repo, "21", aoAbrirPlayer = { _, _ -> })
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        assertTrue("Deveria estar em um episódio", tagFocada().startsWith("ep:"))

        // Anda com Direita até o último episódio da temporada
        repeat(eps.size + 2) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        val ultimoFocado = tagFocada()
        assertTrue("Deveria estar no último episódio (${ultimoEp.id}), mas está em '$ultimoFocado'", ultimoFocado == "ep:${ultimoEp.id}")

        // Sobe até os botões (Cima; se houver abas, mais um Cima)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        if (tagFocada().startsWith("temporada:")) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        // Baixo dos botões volta ao último episódio focado
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        assertTrue("Baixo deveria voltar ao episódio focado, mas focou '${tagFocada()}'", tagFocada() == "ep:${ultimoEp.id}")
    }

    @Test
    fun baixoChegaAEpisodioDepoisDeTrocarDeTemporadaEmTodosComVariasTemporadas() {
        val repo = repositorio()
        val multiTemporada = runBlocking {
            val ids = linkedSetOf<String>()
            repo.generos().forEach { g -> repo.animesDoGenero(g.id).forEach { ids.add(it.id) } }
            ids.filter { id -> repo.episodios(id).map { it.temporada }.distinct().size > 1 }
        }
        assertTrue("Esperado animes com mais de uma temporada", multiTemporada.isNotEmpty())

        var animeIdAtual by mutableStateOf(multiTemporada.first())
        regra.setContent {
            KrunchyTVTheme {
                androidx.compose.runtime.key(animeIdAtual) {
                    TelaAnime(repo, animeIdAtual, aoAbrirPlayer = { _, _ -> })
                }
            }
        }

        for (id in multiTemporada) {
            animeIdAtual = id
            regra.waitForIdle()
            regra.waitUntil(timeoutMillis = 3_000) {
                regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
            }
            regra.waitForIdle()

            // Desce para episódio, sobe para aba da temporada, vai para Direita e aperta OK para trocar temporada
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            regra.waitForIdle()
            assertTrue("Anime $id: Cima do episódio deve focar aba de temporada, focou '${tagFocada()}'", tagFocada().startsWith("temporada:"))

            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
            regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            regra.waitForIdle()

            // Agora aperta Baixo da aba para ir a um episódio da nova temporada
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            val focada = tagFocada()
            assertTrue("Anime $id após trocar temporada: Baixo deveria focar episódio, focou '$focada'", focada.startsWith("ep:"))
        }
    }

    @Test
    fun fileiraAcompanhaFocoAteOUltimoItemEVoltaComTeclas() {
        val repo = repositorio()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Desce do destaque até a 1ª fileira de animes (mais itens que cabem na tela), achando por tag.
        val primeiroTag = "a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}"
        val ultimoTag = "a:${primeiraFileira.id}:${primeiraFileira.animes.last().id}"
        regra.descerAteFocar(primeiroTag)

        regra.onNodeWithTag(primeiroTag).assertIsFocused()

        // Anda com Direita até o último item, conferindo a cada tecla que o cartão ampliado está inteiro na tela
        for (i in 1 until primeiraFileira.animes.size) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
            val esperado = "a:${primeiraFileira.id}:${primeiraFileira.animes[i].id}"
            regra.onNodeWithTag(esperado).assertIsFocused()
            val b = regra.onNodeWithTag(esperado).getBoundsInRoot()
            assertTrue("Ida idx=$i: left=${b.left.value} fora da margem", b.left.value >= 30f)
            assertTrue("Ida idx=$i: right=${b.right.value} fora da tela", b.right.value <= 930f)
        }
        regra.onNodeWithTag(ultimoTag).assertIsFocused()

        // Volta com Esquerda até o primeiro item, conferindo a cada tecla que o cartão está inteiro na tela
        for (i in (primeiraFileira.animes.size - 2) downTo 0) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
            regra.waitForIdle()
            val esperado = "a:${primeiraFileira.id}:${primeiraFileira.animes[i].id}"
            regra.onNodeWithTag(esperado).assertIsFocused()
            val b = regra.onNodeWithTag(esperado).getBoundsInRoot()
            assertTrue("Volta idx=$i: left=${b.left.value} fora da margem", b.left.value >= 30f)
            assertTrue("Volta idx=$i: right=${b.right.value} fora da tela", b.right.value <= 930f)
        }
        regra.onNodeWithTag(primeiroTag).assertIsFocused()
    }

    private fun avancarRelogioMs(ms: Long) {
        val passo = 100L
        var restante = ms
        while (restante > 0L) {
            val agora = minOf(passo, restante)
            ShadowLooper.idleMainLooper(agora, TimeUnit.MILLISECONDS)
            regra.mainClock.advanceTimeBy(agora)
            restante -= agora
        }
        regra.waitForIdle()
    }

    @Test
    fun carrosselDestaqueGiraEm8sPausaForaRecomecaComTeclaNaoMexeFocoEOk500msValeAnterior() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        val fileiras = runBlocking { repo.fileirasInicio() }
        val segundoAnime = fileiras.flatMap { it.animes }.first { it.id != primeiro.anime.id }
        val terceiroAnime = fileiras.flatMap { it.animes }.first { it.id != primeiro.anime.id && it.id != segundoAnime.id }

        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:titulo").assertTextEquals(primeiro.anime.titulo)
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // 1) Pausa fora do destaque: avança 4s, desce para a fileira, espera 10s (não pode girar!), volta e espera 4.5s -> gira!
        avancarRelogioMs(4_000L)
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(primeiro.anime.titulo)

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        avancarRelogioMs(10_000L)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(primeiro.anime.titulo)

        // 2) R21 B1: andar entre os botões do banner (Direita -> destaque:lista) NÃO zera os 8 s;
        // como já haviam passado 4 s, avançando mais 4.2 s ele gira para o segundo mantendo o foco em destaque:lista.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        avancarRelogioMs(4_600L)
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(segundoAnime.titulo)
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        // 4) Volta foco para destaque:principal, avança até a troca automática para terceiro
        // com relógio travado para não adiantar os 600ms do crossfade, e aperta OK 100ms após a troca -> vale o anterior!
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        regra.mainClock.autoAdvance = false
        var avancado = 0L
        while (avancado < 9_000L) {
            val tituloAtual = regra.onNodeWithTag("destaque:titulo").fetchSemanticsNode()
                .config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
            if (tituloAtual == terceiroAnime.titulo) break
            ShadowLooper.idleMainLooper(100L, TimeUnit.MILLISECONDS)
            regra.mainClock.advanceTimeBy(100L)
            avancado += 100L
        }
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(terceiroAnime.titulo)
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // Avança 150 ms após a troca automática (ainda dentro dos 500 ms) e aperta OK
        ShadowLooper.idleMainLooper(150L, TimeUnit.MILLISECONDS)
        regra.mainClock.advanceTimeBy(150L)

        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        regra.mainClock.autoAdvance = true
        regra.waitForIdle()
        // Abriu o player no episódio de segundoAnime (One Piece), não terceiroAnime!
        val epSegundo = runBlocking { repo.continuar() }.first { it.anime.id == segundoAnime.id }.episodio
        val textoEsperado = "T${epSegundo.temporada} E${epSegundo.numero} · ${epSegundo.titulo}"
        regra.onNodeWithText(textoEsperado).assertIsDisplayed()
    }

    @Test
    fun pilulaSempreVisivelRecebeFocoAbreMenuVoltaAoOrigemEFileiraFicaEm82DpOuAbaixo() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Vai ao botão "+" para testar que a volta devolve ao item exato de origem.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        // Cima leva à pílula; Baixo volta ao item de origem.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        // Cima leva à pílula; Direita também volta ao item de origem.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        // OK na pílula abre o menu lateral.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        // Fecha menu com Direita -> volta para destaque:lista.
        regra.onNodeWithTag("menu:Inicio").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:lista").assertIsFocused()

        // Esquerda na pílula também abre o menu lateral.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()

        // Fecha o menu e desce pelas fileiras: pílula sempre visível e título da fileira em y >= 82 dp.
        regra.onNodeWithTag("menu:Inicio").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()

        repeat(3) { indice ->
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
            val topoSecao = regra.onNodeWithTag("secao:$indice").getBoundsInRoot().top.value
            assertTrue(
                "secao:$indice parou em y=$topoSecao dp (deve ser >= 82 dp para não passar sob a pílula)",
                topoSecao >= 81.5f,
            )
        }
    }

    @Test
    fun pilulaNaPaginaDoAnimeAbreMenuETrocarAbaFechaPaginaDoAnime() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Abre a página do anime via botão info do destaque.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:info").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Pílula visível na página do anime; Cima nos botões leva à sinopse e Cima de novo à pílula.
        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:sinopse").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("anime:sinopse").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("botao:principal").assertIsFocused()

        // Abre o menu pela pílula e escolhe Gêneros -> fecha a página do anime e vai para Gêneros.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("botao:principal").assertDoesNotExist()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("menu:pilula").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun esperarArteDestaque(urlEsperada: String) {
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("destaque:arte")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(ChaveArteDestaque) == urlEsperada
        }
        regra.waitForIdle()
    }

    @Test
    fun capturaA2DestaqueBarraMetade() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)
        // Recomeça com tecla para zerar o tempo gasto carregando a imagem, depois avança 4s (metade de 8s).
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        avancarRelogioMs(4_000L)
        capturar("a2_destaque_barra_metade")
    }

    @Test
    fun capturaA2RolagemMeioEPrimeiraFileira() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        // Captura no meio da rolagem de 650 ms do destaque para a primeira fileira.
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionDown)
            keyUp(Key.DirectionDown)
        }
        regra.mainClock.advanceTimeBy(150L)
        capturar("a2_rolagem_meio")

        // Termina a rolagem e captura a primeira fileira em foco.
        regra.mainClock.autoAdvance = true
        regra.waitForIdle()
        capturar("a2_primeira_fileira")
    }

    @Test
    fun capturaA2UltimoCartaoEPilulaRolada() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        val continuar = runBlocking { repo.continuar() }
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)
        regra.onNodeWithTag("menu:veuTopo").assertDoesNotExist()

        // Desce para Continuar assistindo e caminha com teclas até o último cartão.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        repeat(continuar.size - 1) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        capturar("a2_ultimo_cartao")

        // Desce mais duas fileiras para mostrar a pílula sempre visível sobre o véu no topo.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:veuTopo").assertIsDisplayed()
        capturar("a2_pilula_rolada")
    }

    @Test
    fun capturaA2PilulaEmFocoNoInicio() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        esperarArteDestaque(primeiro.anime.paisagem)

        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").assertIsFocused()
        capturar("a2_pilula_foco")
    }

    @Test
    fun capturaA2AnimeSemProgressoComEpisodioEmFoco() {
        val repo = repositorio()
        val idsContinuar = runBlocking { repo.continuar() }.map { it.anime.id }.toSet()
        val animeSemProgresso = runBlocking { repo.fileirasInicio() }
            .flatMap { it.animes }
            .first { it.id !in idsContinuar }

        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = animeSemProgresso.id,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Baixo a partir dos botões chega no primeiro episódio (ainda sem rolar -> sem véu).
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:veuTopo").assertDoesNotExist()
        capturar("a2_anime_sem_progresso_episodio")

        // Rola a lista de episódios para a direita -> véu no topo atrás da pílula aparece.
        repeat(5) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("anime:topoBlur").assertIsDisplayed()
        capturar("a2_anime_rolado")
    }
}
