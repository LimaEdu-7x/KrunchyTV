package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CapturasTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): dev.krunchytv.tv.dados.Repositorio {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }.comRetomadaPeloProgresso()
    }

    private fun comporInicio(): dev.krunchytv.tv.dados.Repositorio {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("secao:0").fetchSemanticsNodes().isNotEmpty()
        }
        return repo
    }

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    @Test
    fun voltarDoConteudoRolaAoTopoEFocaOMenu() {
        val repo = comporInicio()
        val primeira = runBlocking { repo.continuar() }.first()
        regra.onNodeWithTag("c:${primeira.anime.id}").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()

        // R23-7: 1º Voltar no conteúdo abre a pílula/menu; 2º Voltar fecha e devolve o foco sem sair do app.
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("secao:1").assertIsDisplayed()
    }

    @Test
    fun descerDeFileiraFocaOPrimerItem() {
        val repo = comporInicio()
        val continua = runBlocking { repo.continuar() }.first()
        val fileira = runBlocking { repo.fileirasInicio() }.first()
        val tag = "a:${fileira.id}:${fileira.animes.first().id}"
        regra.onNodeWithTag("c:${continua.anime.id}").requestFocus()
        regra.waitForIdle()

        org.junit.Assert.assertTrue("Descer deveria chegar na primeira fileira de animes", regra.descerAteFocar(tag))

        regra.onNodeWithTag(tag).assertIsFocused()
    }

    @Test
    fun fileiraEmFocoFicaSempreNaMesmaAltura() {
        val repo = comporInicio()
        val continua = runBlocking { repo.continuar() }.first()
        val fileiras = runBlocking { repo.fileirasInicio() }
        regra.onNodeWithTag("c:${continua.anime.id}").requestFocus()
        regra.waitForIdle()

        val alturas = mutableListOf<Float>()
        repeat(3) { indice ->
            val fileira = fileiras[indice]
            regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            regra.waitForIdle()
            alturas += regra.onNodeWithTag("a:${fileira.id}:${fileira.animes.first().id}").getBoundsInRoot().top.value
        }
        alturas.drop(1).forEach { assertEquals("altura das fileiras de animes em foco", alturas.first(), it, 0.5f) }
    }

    @Test
    fun espacoDoTextoFicaReservadoComFocoNoMenu() {
        val repo = comporInicio()
        val fileira = runBlocking { repo.fileirasInicio() }.first()
        val tagFoco = "a:${fileira.id}:${fileira.animes.first().id}"
        val tagMedida = "a:${fileira.id}:${fileira.animes[1].id}"
        regra.descerAteFocar(tagFoco)
        regra.waitForIdle()
        val antes = regra.onNodeWithTag(tagMedida).getBoundsInRoot().top.value
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        val depois = regra.onNodeWithTag(tagMedida).getBoundsInRoot().top.value
        assertEquals("o conteúdo não pode se mover ao abrir o menu lateral", antes, depois, 0.5f)
    }

    @Test
    fun voltarDaPaginaDoAnimeDevolveFocoAoMesmoCartao() {
        val repo = comporInicio()
        val continua = runBlocking { repo.continuar() }.first()
        val fileira = runBlocking { repo.fileirasInicio() }.first()
        val alvo = fileira.animes[1]
        regra.onNodeWithTag("c:${continua.anime.id}").requestFocus()
        regra.waitForIdle()
        regra.descerAteFocar("a:${fileira.id}:${fileira.animes.first().id}")
        regra.mainClock.advanceTimeBy(700L)
        regra.waitForIdle()
        regra.onNodeWithTag("a:${fileira.id}:${alvo.id}").requestFocus()
        regra.waitForIdle()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("a:${fileira.id}:${alvo.id}").assertIsFocused()
    }

    @Test
    fun capturaInicioAberto() {
        comporInicio()
        capturar("jvm_inicio_aberto")
    }

    @Test
    fun capturaInicioCartaoExpandido() {
        val repo = comporInicio()
        val continua = runBlocking { repo.continuar() }.first()
        regra.onNodeWithTag("c:${continua.anime.id}").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600)
        capturar("jvm_inicio_cartao_expandido")
    }

    @Test
    fun descerDoBotaoVaiDiretoAoEpisodioECimaChegaNaAbaAtiva() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", { _, _ -> }) } }
        regra.waitForIdle()

        regra.onNodeWithTag("botao:principal").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()
    }

    /** Conta pixels claros da tela inteira: o contorno e o fundo de foco são claros. */
    private fun pixelsClaros(): Int {
        val mapa = regra.onRoot().captureToImage().toPixelMap()
        var total = 0
        for (y in 0 until mapa.height) {
            for (x in 0 until mapa.width) {
                val c = mapa[x, y]
                val luminancia = (c.red + c.green + c.blue) / 3f
                if (luminancia > 0.8f) total++
            }
        }
        return total
    }

    @Test
    fun focoMudaOsPixelsDoBotaoMinhaLista() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", { _, _ -> }) } }
        regra.waitForIdle()
        val semFoco = pixelsClaros()
        regra.onNodeWithTag("botao:adicionarLista").requestFocus()
        regra.waitForIdle()
        val comFoco = pixelsClaros()
        assertNotEquals("o botão precisa mudar de aparência em foco", semFoco, comFoco)
        capturar("jvm_anime_minha_lista_foco")
    }

    @Test
    fun focoMudaOsPixelsDoEpisodio() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", { _, _ -> }) } }
        regra.waitForIdle()
        val semFoco = pixelsClaros()
        regra.onNodeWithTag("ep:113415-t2e4").requestFocus()
        regra.waitForIdle()
        val comFoco = pixelsClaros()
        assertNotEquals("o episódio precisa mudar de aparência em foco", semFoco, comFoco)
        capturar("jvm_anime_episodio_foco")
    }

    private class RepositorioLento(
        private val base: dev.krunchytv.tv.dados.Repositorio,
        private val atraso: Long,
    ) : dev.krunchytv.tv.dados.Repositorio by base {
        override suspend fun generos(): List<dev.krunchytv.tv.dados.Genero> {
            kotlinx.coroutines.delay(atraso)
            return base.generos()
        }
    }

    @Test
    fun entrarEmBuscarFocaOCampoMesmoComGenerosLentos() {
        val repo = RepositorioLento(repositorio(), 1_500)
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitForIdle()
        // Durante o carregamento o foco fica no conteúdo; a pílula só ganha foco por Up.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:pilula").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Buscar").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("tecla:a").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("tecla:a").assertIsFocused()
    }

    @Test
    fun entrarEmGenerosFocaOPrimeiroCartao() {
        comporInicio()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("g:acao").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
        regra.onNodeWithTag("g:acao").assertIsFocused()
    }

    @Test
    fun teclaDuranteRestauracaoDeGenerosVence() {
        comporInicio()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("g:acao").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("g:acao").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        // R23-7: Voltar no conteúdo de Gêneros abre o menu; Voltar fecha e devolve o foco ao conteúdo.
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
    }

    @Test
    fun voltarDaGradeDeGeneroDevolveFocoAoCartaoDeGenero() {
        comporInicio()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Generos").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("g:acao").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("g:acao").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag("menu:Generos").assertIsFocused()
    }

    @Test
    fun voltarDoGeneroAbertoPeloAtalhoDaBuscaDevolveFocoAoAtalho() {
        val repo = repositorio()
        val primeiroEmAlta = runBlocking { repo.fileirasInicio() }.first().animes.first()
        val tagCartao = "emAlta:${primeiroEmAlta.id}"
        comporInicio()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Buscar").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag(tagCartao).fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag(tagCartao).requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()

        regra.onNodeWithTag(tagCartao).assertIsFocused()
    }

    @Test
    fun capturaPaginaAnime() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "21", { _, _ -> }) } }
        regra.waitForIdle()
        capturar("jvm_pagina_anime")
    }

    @Test
    fun capturaPaginaAnimeDuasTemporadas() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "113415", { _, _ -> }) } }
        regra.waitForIdle()
        capturar("jvm_pagina_anime_2_temporadas")
    }

    @Test
    fun capturaPaginaAnimeTituloLongo() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaAnime(repo, "156415", { _, _ -> }) } }
        regra.waitForIdle()
        capturar("jvm_pagina_anime_titulo_longo")
    }

    @Test
    fun capturaPlayerControles() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaPlayer(repo, "21", "21-t1e126") } }
        regra.waitForIdle()
        regra.onNodeWithTag("player:controles").assertExists()
        capturar("jvm_player_controles")
    }

    @Test
    fun capturaPlayerPausado() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaPlayer(repo, "21", "21-t1e126") } }
        regra.waitForIdle()
        regra.onNodeWithTag("player:controles").assertExists()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        capturar("jvm_player_pausado")
    }

    @Test
    fun playerAbreComRetomandoEControlesPorDoisSegundos() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false
        regra.setContent { KrunchyTVTheme { TelaPlayer(repo, "21", "21-t1e128") } }
        regra.mainClock.advanceTimeBy(600)

        regra.onNodeWithTag("player:retomando").assertExists()
        regra.onNodeWithTag("player:controles").assertExists()
        capturar("jvm_player_retomando")

        regra.mainClock.advanceTimeBy(2_000)
        regra.onNodeWithTag("player:retomando").assertDoesNotExist()
        regra.onNodeWithTag("player:controles").assertExists()

        regra.mainClock.advanceTimeBy(3_500)
        regra.onNodeWithTag("player:controles").assertDoesNotExist()
    }

    @Test
    fun playerPausadoMantemOsControles() {
        val repo = repositorio()
        regra.setContent { KrunchyTVTheme { TelaPlayer(repo, "21", "21-t1e128") } }
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.mainClock.advanceTimeBy(6_000)
        regra.onNodeWithTag("player:controles").assertExists()
        capturar("jvm_player_pausado_controles")
    }
}
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class NavegacaoTeclaTest {

    private val regra = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val cadeia: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(
            object : org.junit.rules.TestWatcher() {
                override fun starting(description: org.junit.runner.Description?) {
                    val contexto = ApplicationProvider.getApplicationContext<android.content.Context>()
                    dev.krunchytv.tv.ui.PreferenciasApp.salvarSessaoAtiva(contexto, true)
                }
            },
        )
        .around(regra)

    private fun abrirInicio() {
        regra.waitForIdle()
        // R22 A: MainActivity abre na tela "Quem está assistindo?"; confirma o perfil atual para entrar no Início.
        if (regra.onAllNodesWithTag("perfis:tela").fetchSemanticsNodes().isNotEmpty()) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            regra.waitForIdle()
        }
        regra.waitUntil(timeoutMillis = 5_000) {
            regra.onAllNodesWithTag("secao:0").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
    }

    @Test
    fun primeiraTeclaVoltarLevaFocoAoMenuNaActivityReal() {
        abrirInicio()
        regra.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        regra.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        regra.waitForIdle()

        // R23-7: Voltar na raiz do Início abre a pílula/menu sem fechar o app.
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
    }

    @Test
    fun upSozinhoNaoNavega() {
        abrirInicio()
        regra.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_BACK))
        regra.waitForIdle()

        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }

    @Test
    fun upCanceladoNaoNavega() {
        abrirInicio()
        regra.activity.dispatchKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_BACK))
        val cancelado = android.view.KeyEvent(
            0L, 0L,
            android.view.KeyEvent.ACTION_UP,
            android.view.KeyEvent.KEYCODE_BACK,
            0, 0, -1, 0,
            android.view.KeyEvent.FLAG_CANCELED,
        )
        regra.activity.dispatchKeyEvent(cancelado)
        regra.waitForIdle()

        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }
}

