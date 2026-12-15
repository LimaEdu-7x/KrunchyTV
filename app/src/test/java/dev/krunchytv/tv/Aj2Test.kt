package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import coil3.size.Dimension
import coil3.size.Size
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.FaixaVideo
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.FonteStream
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.nomeIdioma
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ControleFaixasPlayerFalso
import dev.krunchytv.tv.ui.ChaveFundoPerfilModo
import dev.krunchytv.tv.ui.Cores
import dev.krunchytv.tv.ui.FundoPerfilTransformation
import dev.krunchytv.tv.ui.ControladorPlayerReal
import dev.krunchytv.tv.ui.FundoPerfil
import dev.krunchytv.tv.ui.InfoReproducaoPlayer
import dev.krunchytv.tv.ui.IntroKrunchyTV
import dev.krunchytv.tv.ui.MotorPlayer
import dev.krunchytv.tv.ui.PreviewSeek
import dev.krunchytv.tv.ui.SecaoFileira
import dev.krunchytv.tv.ui.TelaComFileiras
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.URL_FUNDO_BLUR_PADRAO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * AJ2: ajustes depois de testar na TV.
 * Capturas em build/stills/aj2/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj2Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun capturar(nome: String) {
        val pasta = File("../../build/stills/aj2").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun pixelsClaros(): Int {
        val mapa = regra.onRoot().captureToImage().toPixelMap()
        var total = 0
        for (y in 0 until mapa.height) {
            for (x in 0 until mapa.width) {
                val c = mapa[x, y]
                if ((c.red + c.green + c.blue) / 3f > 0.8f) total++
            }
        }
        return total
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.mainClock.advanceTimeBy(220L)
            regra.waitForIdle()
        }
    }

    private fun comporPlayer(controleFaixas: ControleFaixasPlayerFalso = ControleFaixasPlayerFalso()) {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    controleFaixas = controleFaixas,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
    }

    // 1) Subir do menu de Legendas para a aba fecha o menu.
    @Test
    fun subirDoMenuDeLegendasFechaOPainel() {
        comporPlayer()
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("player:aba:Info").assertExists()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("player:aba:Legendas").assertExists()
        pressionar(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag("player:legenda:0").assertExists()
        capturar("menu_legendas_aberto")

        // Ajustes 6: o menu de legendas tem o ajuste temporário acima da lista; sobe duas vezes.
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionUp)
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()
        regra.onAllNodesWithTag("player:painelAba").fetchSemanticsNodes().let {
            assertTrue("o painel deve fechar ao subir para a aba: ${it.size}", it.isEmpty())
        }
        regra.onNodeWithTag("player:aba:Legendas").assertExists()
    }

    // 2) Qualidade mostra só o que o controle (faixas do ExoPlayer) informa, mais Automática.
    @Test
    fun qualidadeMostraSoAsFaixasExistentesMaisAutomatica() {
        comporPlayer(
            ControleFaixasPlayerFalso(
                qualidadesDisponiveis = listOf("Automática", "1080p", "720p"),
            ),
        )
        pressionar(Key.DirectionUp)
        pressionar(Key.DirectionRight, 3)
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("player:qualidade:0").assertExists()
        regra.onNodeWithTag("player:qualidade:1").assertExists()
        regra.onNodeWithTag("player:qualidade:2").assertExists()
        regra.onAllNodesWithTag("player:qualidade:3").fetchSemanticsNodes().let {
            assertTrue("não deve existir qualidade além das faixas: ${it.size}", it.isEmpty())
        }
        capturar("qualidade_faixas")
    }

    // 2 e 3) O controlador lê as faixas e o buffer do motor, e reage quando as Tracks mudam.
    @Test
    fun controladorLeFaixasEBufferDoMotor() {
        val motor = MotorFaixasFalso()
        val controlador = ControladorPlayerReal(
            fonteStream = FonteStreamNula,
            motor = motor,
            escopo = CoroutineScope(Dispatchers.Unconfined),
        )
        val menu = listOf("Automática", "1080p", "720p", "480p", "360p")
        assertEquals(menu, controlador.qualidadesDisponiveis)
        assertEquals(setOf("480p", "360p"), controlador.qualidadesIndisponiveis)
        assertEquals(480, controlador.posicaoBufferSeg)

        motor.faixasVideo = listOf(FaixaVideo(1080, 1920, 4_500_000, "avc1"))
        motor.aoMudarFaixas?.invoke()
        assertEquals(menu, controlador.qualidadesDisponiveis)
        assertEquals(setOf("720p", "480p", "360p"), controlador.qualidadesIndisponiveis)

        motor.buffer = 0
        assertNull(controlador.posicaoBufferSeg)
    }

    // 4) Nada de foto fixa (Tanjiro) atrás das telas de perfil/login.
    @Test
    fun fundoDePerfilNaoUsaImagemFixa() {
        assertEquals("", URL_FUNDO_BLUR_PADRAO)
        regra.setContent {
            KrunchyTVTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF0B0C10))) {
                    FundoPerfil(urlFundo = null, urlFundoBlur = URL_FUNDO_BLUR_PADRAO)
                }
            }
        }
        regra.waitForIdle()
        val claros = pixelsClaros()
        assertTrue("fundo sem foto: $claros pixels claros", claros < 1_000)
        capturar("fundo_perfil_sem_foto")
    }

    // 1) O wallpaper cobre a tela inteira (center-crop) na resolução da tela.
    @Test
    fun fundoPerfilCobreATelaComCrop() = runBlocking {
        val wallpaper = wallpaperDetalhado(1920, 400)
        val transformado = FundoPerfilTransformation(Cores.fundo, 1920, 1080)
            .transform(wallpaper, Size(Dimension(1920), Dimension(1080)))

        // Mesmo mapeamento do center-crop usado na transformação.
        val escala = maxOf(1920 / 1920f, 1080 / 400f)
        val larguraSrc = (1920 / escala).toInt()
        val esqSrc = (1920 - larguraSrc) / 2
        val xSrc = esqSrc + (960 * larguraSrc / 1920)
        val ySrc = 540 * 400 / 1080
        val esperado = wallpaper.getPixel(xSrc, ySrc)
        val obtido = transformado.getPixel(960, 540)
        val diferenca = abs(android.graphics.Color.red(esperado) - android.graphics.Color.red(obtido)) +
            abs(android.graphics.Color.green(esperado) - android.graphics.Color.green(obtido)) +
            abs(android.graphics.Color.blue(esperado) - android.graphics.Color.blue(obtido))
        assertTrue("centro deve ser o crop da arte (esperado=$esperado obtido=$obtido)", diferenca < 40)

        wallpaper.recycle()
        transformado.recycle()
    }

    // 5) Abertura em vídeo: some quando o vídeo termina, quando falha e no limite de 5 s.
    // O player é falso e conta as liberações: tem de ser exatamente uma, em qualquer caminho.
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private class PlayerFalso : androidx.media3.common.ForwardingPlayer(
        object : androidx.media3.common.SimpleBasePlayer(android.os.Looper.getMainLooper()) {
            override fun getState() = State.Builder().build()
        },
    ) {
        var liberacoes = 0
        val ouvintes = mutableListOf<androidx.media3.common.Player.Listener>()

        override fun addListener(listener: androidx.media3.common.Player.Listener) {
            ouvintes += listener
        }

        override fun release() {
            liberacoes++
        }
    }

    private class DonoFalso : androidx.lifecycle.LifecycleOwner {
        val registro = androidx.lifecycle.LifecycleRegistry.createUnsafe(this)
        override val lifecycle: androidx.lifecycle.Lifecycle get() = registro
    }

    private val dono = DonoFalso()

    private fun comporIntro(player: PlayerFalso, limiteMs: Long = 5_000L) {
        regra.mainClock.autoAdvance = false
        regra.runOnUiThread { dono.registro.currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        regra.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.lifecycle.compose.LocalLifecycleOwner provides dono,
            ) { KrunchyTVTheme { IntroKrunchyTV(limiteMs, criarPlayer = { player }) } }
        }
        regra.mainClock.advanceTimeBy(100L)
    }

    private fun introNaTela() =
        regra.onAllNodesWithTag("intro:fundo").fetchSemanticsNodes().isNotEmpty()

    private fun videoNaTela() =
        regra.onAllNodesWithTag("intro:video").fetchSemanticsNodes().isNotEmpty()

    @Test
    fun introSomeQuandoOVideoTermina() {
        val player = PlayerFalso()
        comporIntro(player)
        assertTrue("a abertura começa na tela", introNaTela())
        regra.mainClock.advanceTimeBy(2_000L)
        assertTrue("sem fim do vídeo, continua", introNaTela())
        assertEquals(0, player.liberacoes)
        regra.runOnUiThread { player.ouvintes.forEach { it.onPlaybackStateChanged(androidx.media3.common.Player.STATE_ENDED) }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        regra.mainClock.advanceTimeBy(50L)
        assertEquals("libera antes do fade acabar", 1, player.liberacoes)
        regra.mainClock.advanceTimeBy(500L)
        assertTrue("deve sumir após o fim do vídeo", !introNaTela())
        regra.mainClock.advanceTimeBy(6_000L)
        assertEquals("limite não libera de novo", 1, player.liberacoes)
    }

    @Test
    fun introMostraALogoSeOVideoFalhaEDepoisSome() {
        val player = PlayerFalso()
        comporIntro(player)
        assertTrue(videoNaTela())
        regra.runOnUiThread {
            player.ouvintes.forEach {
                it.onPlayerError(
                    androidx.media3.common.PlaybackException(
                        "falha", null, androidx.media3.common.PlaybackException.ERROR_CODE_UNSPECIFIED,
                    ),
                )
            }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        regra.mainClock.advanceTimeBy(200L)
        regra.onNodeWithTag("intro:logo").assertExists()
        assertTrue("o vídeo sai da composição no erro", !videoNaTela())
        assertEquals(1, player.liberacoes)
        regra.mainClock.advanceTimeBy(1_500L)
        assertTrue("deve sumir depois da logo parada", !introNaTela())
        assertEquals("fim da logo não libera de novo", 1, player.liberacoes)
    }

    @Test
    fun introSomeNoLimiteDeCincoSegundos() {
        val player = PlayerFalso()
        comporIntro(player)
        regra.mainClock.advanceTimeBy(4_500L)
        assertTrue("antes de 5 s ainda aparece", introNaTela())
        assertEquals(0, player.liberacoes)
        regra.mainClock.advanceTimeBy(1_000L)
        assertTrue("no limite deve sumir", !introNaTela())
        assertEquals(1, player.liberacoes)
    }

    @Test
    fun introLiberaOPlayerUmaVezAoSairDaTela() {
        val player = PlayerFalso()
        comporIntro(player)
        regra.runOnUiThread { dono.registro.currentState = androidx.lifecycle.Lifecycle.State.CREATED }
        regra.mainClock.advanceTimeBy(50L)
        assertEquals("ON_PAUSE e ON_STOP liberam uma única vez", 1, player.liberacoes)
        regra.mainClock.advanceTimeBy(6_000L)
        assertEquals(1, player.liberacoes)
    }

    @Test
    fun introNaoRepeteAposRecriarAActivity() {
        regra.mainClock.autoAdvance = false
        var registro by androidx.compose.runtime.mutableStateOf(
            androidx.compose.runtime.saveable.SaveableStateRegistry(null) { true },
        )
        var noAr by androidx.compose.runtime.mutableStateOf(true)
        regra.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.runtime.saveable.LocalSaveableStateRegistry provides registro,
            ) { if (noAr) KrunchyTVTheme { IntroKrunchyTV(criarPlayer = { PlayerFalso() }) } }
        }
        regra.mainClock.advanceTimeBy(100L)
        assertTrue("a primeira abertura aparece", introNaTela())
        // recriação da Activity: a composição morre e volta com o estado salvo
        val salvo = registro.performSave()
        regra.runOnUiThread { noAr = false; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        regra.mainClock.advanceTimeBy(600L)
        regra.runOnUiThread {
            registro = androidx.compose.runtime.saveable.SaveableStateRegistry(salvo) { true }
            noAr = true
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        regra.mainClock.advanceTimeBy(100L)
        assertTrue("não deve repetir", !introNaTela())
    }

    // 6) Durante o carregamento a pílula fica fechada (sem menu lateral aberto).
    @Test
    fun carregandoNaoAbreOMenuLateral() {
        val base = repoFalso()
        val lento = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> {
                delay(10_000)
                return base.continuar()
            }

            override suspend fun fileirasInicio(): List<Fileira> {
                delay(10_000)
                return base.fileirasInicio()
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = lento,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        regra.onNodeWithTag("inicio:focoCarregando").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsNotFocused()
        regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().let {
            assertTrue("menu lateral não pode abrir ao carregar: ${it.size}", it.isEmpty())
        }
        capturar("carregando_pilula_fechada")

        // Termina o carregamento para não deixar coroutine pendente.
        regra.mainClock.advanceTimeBy(11_000L)
        regra.waitForIdle()
    }

    // 7) Em alta sem os números do top 10.
    @Test
    fun emAltaSemNumerosDoTop10() {
        val repo = repoFalso()
        val animes = runBlocking { repo.fileirasInicio() }.first().animes.take(3)
        regra.setContent {
            KrunchyTVTheme {
                TelaComFileiras(
                    ativa = true,
                    abaAtiva = Aba.Inicio,
                    aoEscolherAba = {},
                    carregando = false,
                    erro = null,
                    aoTentar = {},
                    secoes = listOf(SecaoFileira.Animes(Fileira("em-alta", "Em alta", animes))),
                    nomesGeneros = emptyMap(),
                    mensagemVazia = "",
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitForIdle()
        animes.forEachIndexed { indice, anime ->
            val raiz = regra.onNodeWithTag("a:em-alta:${anime.id}", useUnmergedTree = true)
                .fetchSemanticsNode()
            val numero = (indice + 1).toString()
            assertTrue(
                "o card não pode mostrar o número do ranking ($numero)",
                !temTexto(raiz, numero),
            )
        }
        capturar("em_alta_sem_numeros")
    }

    private fun temTexto(no: SemanticsNode, texto: String): Boolean =
        no.config.getOrNull(SemanticsProperties.Text)?.any { it.text == texto } == true ||
            no.children.any { temTexto(it, texto) }

    // Nomes de idiomas do contrato novo (locales da Crunchyroll -> nome do app oficial).
    @Test
    fun nomesDeIdiomasDoContrato() {
        assertEquals("Português (Brasil)", nomeIdioma("pt-BR"))
        assertEquals("Inglês (EUA)", nomeIdioma("en-US"))
        assertEquals("Espanhol (América Latina)", nomeIdioma("es-419"))
        assertEquals("Japonês", nomeIdioma("ja-JP"))
    }

    // Trickplay: preview do seek com o tempo (e a miniatura só quando existe).
    @Test
    fun previewSeekMostraTempoESoMiniaturaQuandoExiste() {
        regra.setContent {
            KrunchyTVTheme {
                PreviewSeek(posicaoSeg = 125, miniatura = null, modifier = Modifier.width(180.dp))
            }
        }
        regra.onNodeWithTag("player:previewSeek").assertExists()
        regra.onNodeWithTag("player:previewSeek:tempo").assertTextEquals("2:05")
        regra.onAllNodesWithTag("player:previewSeek:miniatura").fetchSemanticsNodes().let {
            assertTrue("sem miniatura, só o tempo: ${it.size}", it.isEmpty())
        }
    }

    @Test
    fun previewSeekComMiniatura() {
        val bmp = android.graphics.Bitmap.createBitmap(160, 90, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.rgb(200, 40, 40))
        regra.setContent {
            KrunchyTVTheme {
                PreviewSeek(
                    posicaoSeg = 65,
                    miniatura = bmp.asImageBitmap(),
                    modifier = Modifier.width(180.dp),
                )
            }
        }
        regra.onNodeWithTag("player:previewSeek:miniatura").assertExists()
        regra.onNodeWithTag("player:previewSeek:tempo").assertTextEquals("1:05")
        capturar("trickplay_preview")
    }

    // Ao mexer na barra com Left, o preview aparece com o tempo (sem miniatura quando a fonte não tem BIF).
    @Test
    fun mexerNaBarraMostraPreviewDoSeek() {
        val repo = repoFalso()
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo,
                    animeId = "113415",
                    episodioId = "113415-t1e1",
                    posicaoInicialSeg = 100,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("player:barra").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        regra.mainClock.advanceTimeBy(200L)
        regra.waitForIdle()
        // Ajustes 4 (P2): sem BIF não há tempo flutuante; o tempo da barra mostra o seek.
        org.junit.Assert.assertTrue(
            "Sem BIF o preview flutuante não aparece",
            regra.onAllNodesWithTag("player:previewSeek").fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithTag("player:tempoDecorrido").assertTextEquals("1:30")
        capturar("trickplay_preview_tempo")
    }

    // Captura da TELA REAL do seletor de perfil com um wallpaper 4,8:1 detalhado.
    @Test
    fun capturaTelaDoSeletorDePerfilComWallpaper() {
        val bmp = wallpaperDetalhado(1920, 400)
        val baos = java.io.ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, baos)
        val dataUri = "data:image/png;base64," +
            android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
        val perfis = listOf(
            PerfilUsuario(id = "p1", nome = "Ana", fundo = dataUri),
            PerfilUsuario(id = "p2", nome = "perfil 2"),
            PerfilUsuario(id = "p3", nome = "Kids", infantil = true),
        )
        val repo = PerfisRepositorioFalso(perfis)
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = repo,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }
        regra.waitUntil(20_000) {
            val nos = regra.onAllNodesWithTag("perfis:fundo").fetchSemanticsNodes()
            nos.isNotEmpty() && nos.first().config[ChaveFundoPerfilModo] == "imagem"
        }
        regra.waitForIdle()
        capturar("fundo_perfil_depois")
    }

    private fun wallpaperDetalhado(
        w: Int,
        h: Int,
        esquerda: Int? = null,
        direita: Int? = null,
    ): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint()
        p.shader = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(
                android.graphics.Color.rgb(20, 40, 90),
                android.graphics.Color.rgb(90, 30, 80),
                android.graphics.Color.rgb(200, 120, 40),
            ),
            null,
            android.graphics.Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        for (i in 0 until 12) {
            p.color = android.graphics.Color.argb(90, 255, 255, 255)
            c.drawCircle((i * 173 % w).toFloat(), (i * 61 % h).toFloat(), 20f + (i % 5) * 15f, p)
        }
        p.color = android.graphics.Color.rgb(10, 10, 20)
        var x = 0
        while (x < w) {
            c.drawRect(x.toFloat(), h * 0.7f, x + 60f, h.toFloat(), p)
            x += 160
        }
        if (esquerda != null) {
            p.color = esquerda
            c.drawRect(0f, 0f, 120f, h.toFloat(), p)
        }
        if (direita != null) {
            p.color = direita
            c.drawRect(w - 120f, 0f, w.toFloat(), h.toFloat(), p)
        }
        return bmp
    }

    private class MotorFaixasFalso : MotorPlayer {
        override var posicaoAtualSeg: Int = 100
        override var duracaoSeg: Int = 1_440
        override var tocando: Boolean = true
        override var faixasVideo: List<FaixaVideo> = listOf(
            FaixaVideo(1080, 1920, 4_500_000, "avc1"),
            FaixaVideo(720, 1280, 2_200_000, "avc1"),
        )
        override var infoReproducao: InfoReproducaoPlayer = InfoReproducaoPlayer()
        override var aoMudarFaixas: (() -> Unit)? = null
        var buffer: Int = 480
        override val posicaoBufferSeg: Int get() = buffer

        override fun preparar(stream: StreamReproducao, posicaoInicialSeg: Int, aoErro: (Throwable) -> Unit) {}
        override fun pausar() {}
        override fun retomar() {}
        override fun buscarPara(posicaoSeg: Int) {}
        override fun aplicarQualidade(qualidade: String) {}
        override fun aplicarLegenda(idioma: String?, rotulo: String?) {}
        override fun aplicarAudio(idioma: String) {}
        override fun parar() {}
        override fun liberar() {}
    }

    private object FonteStreamNula : FonteStream {
        override suspend fun abrirStream(episodioId: String): StreamReproducao =
            error("não usado no teste")
        override suspend fun obterLicenca(stream: StreamReproducao, challenge: ByteArray): ByteArray =
            error("não usado no teste")
        override fun cabecalhosParaHost(host: String): Map<String, String> = emptyMap()
        override suspend fun manterVivo(stream: StreamReproducao, posicaoSeg: Int) {}
        override suspend fun encerrarStream(stream: StreamReproducao) {}
        override suspend fun salvarProgresso(episodioId: String, posicaoSeg: Int) {}
    }
}
