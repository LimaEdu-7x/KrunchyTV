package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as CorAndroid
import android.graphics.Paint
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.ArteDestaqueTransformation
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.Cores
import dev.krunchytv.tv.ui.RegistroFoco
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaATest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun comporApp(repo: Repositorio = repositorio()): Repositorio {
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
        return repo
    }

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun arteAtualExibida(): String {
        val nos = regra.onAllNodesWithTag("destaque:arte").fetchSemanticsNodes()
        return nos.firstOrNull()?.config?.getOrNull(ChaveArteDestaque).orEmpty()
    }

    private fun esperarArteDestaque(urlEsperada: String? = null) {
        regra.waitUntil(timeoutMillis = 8_000) {
            val atual = arteAtualExibida()
            if (urlEsperada != null) atual == urlEsperada else atual.isNotEmpty()
        }
        regra.waitForIdle()
    }

    @Test
    fun destaqueExibeArteNaAberturaEAposTrocarNoBotao() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first().anime
        val segundo = runBlocking { repo.fileirasInicio() }
            .flatMap { it.animes }
            .first { it.id != primeiro.id }

        comporApp(repo)
        esperarArteDestaque(primeiro.paisagem)
        assertEquals(primeiro.paisagem, arteAtualExibida())

        regra.onNodeWithTag("destaque:proximo").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        esperarArteDestaque(segundo.paisagem)
        assertEquals(segundo.paisagem, arteAtualExibida())
    }

    @Test
    fun okAoAbrirRetomaPrimeiroContinuar() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        comporApp(repo)

        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        regra.onNodeWithText("Continuar T${primeiro.episodio.temporada} E${primeiro.episodio.numero}").assertIsDisplayed()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithText("T${primeiro.episodio.temporada} E${primeiro.episodio.numero} · ${primeiro.episodio.titulo}")
            .assertIsDisplayed()
    }

    @Test
    fun abrirEFecharMenuComEsquerdaDireitaEVoltarDevolveAoMesmoItem() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        comporApp(repo)

        // Esquerda no botão principal abre o menu e Direita fecha voltando ao botão principal.
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.onNodeWithTag("menu:Inicio").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // R20 A4: Voltar com o menu aberto fecha o menu e devolve foco ao destaque (sem sair do app).
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // Esquerda no primeiro cartão de Continuar abre o menu; Direita devolve ao mesmo cartão;
        // OK na aba ativa (R21 B2) leva ao topo da aba (banner).
        regra.onNodeWithTag("c:${primeiro.anime.id}").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()

        regra.onNodeWithTag("c:${primeiro.anime.id}").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()

        regra.onNodeWithTag("menu:Inicio").performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()

        regra.onNodeWithTag("c:${primeiro.anime.id}").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertDoesNotExist()
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
    }

    @Test
    fun trocarDestaquePeloBotaoMantemFocoEVoltaAoPrimeiro() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }
        val fileiras = runBlocking { repo.fileirasInicio() }
        val primeiroTitulo = continuar.first().anime.titulo
        val segundoTitulo = fileiras.flatMap { it.animes }.first { it.id != continuar.first().anime.id }.titulo

        comporApp(repo)
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(primeiroTitulo)

        regra.onNodeWithTag("destaque:proximo").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:proximo").assertIsFocused()

        regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:proximo").assertIsFocused()
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(segundoTitulo)
        assertNotEquals(primeiroTitulo, segundoTitulo)

        // Avança mais 5 vezes (total de 6 destaques) e volta ao primeiro.
        repeat(5) {
            regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
            regra.waitForIdle()
        }
        regra.onNodeWithTag("destaque:proximo").assertIsFocused()
        regra.onNodeWithTag("destaque:titulo").assertTextEquals(primeiroTitulo)
    }

    @Test
    fun baixoECimaEntreDestaqueEFileiras() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        comporApp(repo)

        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()

        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()

        regra.descerAteFocar("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}")
        regra.onNodeWithTag("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}").assertIsFocused()

        regra.subirAteFocar("c:${primeiro.anime.id}")
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()

        regra.subirAteFocar("destaque:principal")
        regra.onNodeWithTag("destaque:principal").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").assertIsDisplayed()
    }

    @Test
    fun destaqueEmContinuarMostraContinuarERetomaEpisodioCerto() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }
        val onePieceContinuar = continuar.first { "One Piece" in it.anime.titulo }
        comporApp(repo)

        regra.onNodeWithTag("destaque:proximo").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithTag("destaque:titulo").assertTextEquals(onePieceContinuar.anime.titulo)
        val rotuloEsperado = "Continuar T${onePieceContinuar.episodio.temporada} E${onePieceContinuar.episodio.numero}"
        regra.onNodeWithText(rotuloEsperado).assertIsDisplayed()

        regra.onNodeWithTag("destaque:principal").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()

        regra.onNodeWithText(
            "T${onePieceContinuar.episodio.temporada} E${onePieceContinuar.episodio.numero} · ${onePieceContinuar.episodio.titulo}",
        ).assertIsDisplayed()
    }

    private fun luminancia(r: Int, g: Int, b: Int): Double {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    private fun contrasteWcag(l1: Double, l2: Double): Double =
        (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)

    private fun contrasteTextoSobreFundo(bgPixel: Int, alphaTexto: Double): Double {
        val bgR = CorAndroid.red(bgPixel)
        val bgG = CorAndroid.green(bgPixel)
        val bgB = CorAndroid.blue(bgPixel)
        val fgR = (245 * alphaTexto + bgR * (1.0 - alphaTexto)).toInt()
        val fgG = (245 * alphaTexto + bgG * (1.0 - alphaTexto)).toInt()
        val fgB = (247 * alphaTexto + bgB * (1.0 - alphaTexto)).toInt()
        return contrasteWcag(luminancia(fgR, fgG, fgB), luminancia(bgR, bgG, bgB))
    }

    @Test
    fun contrasteSobreArteBrancaLisaAtendeMinimoEPreservaCoresOriginais() {
        val branco = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888).apply {
            eraseColor(CorAndroid.WHITE)
        }
        val transformado = runBlocking {
            ArteDestaqueTransformation(Cores.fundo, 1920, 1080).transform(branco, coil3.size.Size(1920, 1080))
        }
        branco.recycle()

        // Região do título (x: 40..380 dp -> 80..760 px; y: 205..285 dp -> 410..570 px)
        var minContrasteTitulo = Double.MAX_VALUE
        for (y in 410..570 step 16) {
            for (x in 80..760 step 16) {
                val c = contrasteTextoSobreFundo(transformado.getPixel(x, y), 1.0)
                if (c < minContrasteTitulo) minContrasteTitulo = c
            }
        }

        // Região da sinopse (x: 40..380 dp -> 80..760 px; y: 315..365 dp -> 630..730 px)
        var minContrasteSinopse = Double.MAX_VALUE
        for (y in 630..730 step 16) {
            for (x in 80..760 step 16) {
                val c = contrasteTextoSobreFundo(transformado.getPixel(x, y), 0.72)
                if (c < minContrasteSinopse) minContrasteSinopse = c
            }
        }

        // Metade superior e lado direito permanecem com as cores originais (branco puro).
        val topoDir = transformado.getPixel(1440, 270)
        val meioDir = transformado.getPixel(1632, 540)
        transformado.recycle()

        println(
            "CONTRASTE_BRANCO: titulo_min=%.2f:1 sinopse_min=%.2f:1 topoDir=(%d,%d,%d) meioDir=(%d,%d,%d)".format(
                minContrasteTitulo,
                minContrasteSinopse,
                CorAndroid.red(topoDir),
                CorAndroid.green(topoDir),
                CorAndroid.blue(topoDir),
                CorAndroid.red(meioDir),
                CorAndroid.green(meioDir),
                CorAndroid.blue(meioDir),
            ),
        )
        assertTrue("Contraste mínimo do título ($minContrasteTitulo) deve ser >= 3.0", minContrasteTitulo >= 3.0)
        assertTrue("Contraste mínimo da sinopse ($minContrasteSinopse) deve ser >= 4.5", minContrasteSinopse >= 4.5)
        assertTrue("Topo direito deve preservar cor original", CorAndroid.red(topoDir) >= 250)
        assertTrue("Lado direito deve preservar cor original", CorAndroid.red(meioDir) >= 250)
    }

    @Test
    fun capturaAInicioDestaque() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first().anime
        comporApp(repo)
        esperarArteDestaque(primeiro.paisagem)
        capturar("a_inicio_destaque")
    }

    @Test
    fun capturaAInicioDestaqueArteClara() {
        val base = repositorio()
        val frieren = runBlocking { base.continuar() }.first { "Frieren" in it.anime.titulo }
        val urlClara = frieren.episodio.miniatura
        val repoClaro = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> =
                listOf(frieren.copy(anime = frieren.anime.copy(paisagem = urlClara))) +
                    base.continuar().filter { it.anime.id != frieren.anime.id }
        }
        comporApp(repoClaro)
        esperarArteDestaque(urlClara)
        capturar("a_inicio_destaque_arte_clara")
    }

    @Test
    fun capturaADestaqueSegundo() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first().anime
        val segundo = runBlocking { repo.fileirasInicio() }
            .flatMap { it.animes }
            .first { it.id != primeiro.id }
        comporApp(repo)
        esperarArteDestaque(primeiro.paisagem)

        regra.onNodeWithTag("destaque:proximo").requestFocus()
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        esperarArteDestaque(segundo.paisagem)
        capturar("a_destaque_segundo")
    }

    @Test
    fun capturaAMenuAberto() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first().anime
        comporApp(repo)
        esperarArteDestaque(primeiro.paisagem)
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300)
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        capturar("a_menu_aberto")
    }

    @Test
    fun capturaAContinuarFoco() {
        val repo = repositorio()
        val primeiro = runBlocking { repo.continuar() }.first()
        comporApp(repo)
        esperarArteDestaque(primeiro.anime.paisagem)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        regra.onNodeWithTag("c:${primeiro.anime.id}").assertIsFocused()
        capturar("a_continuar_foco")
    }

    @Test
    fun capturaAFileiraFoco() {
        val repo = repositorio()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        comporApp(repo)
        regra.descerAteFocar("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}")
        regra.mainClock.advanceTimeBy(400)
        regra.waitForIdle()
        regra.onNodeWithTag("a:${primeiraFileira.id}:${primeiraFileira.animes.first().id}").assertIsFocused()
        capturar("a_fileira_foco")
    }

    @Test
    fun capturaADestaquesTodos() {
        val repo = repositorio()
        val continuar = runBlocking { repo.continuar() }
        val fileiras = runBlocking { repo.fileirasInicio() }
        val destaquesEsperados = buildList {
            val vistos = mutableSetOf<String>()
            continuar.firstOrNull()?.anime?.let { add(it); vistos.add(it.id) }
            for (f in fileiras) {
                for (a in f.animes) {
                    if (size >= 6) break
                    if (vistos.add(a.id)) add(a)
                }
                if (size >= 6) break
            }
        }
        comporApp(repo)

        val quadros = mutableListOf<Bitmap>()
        destaquesEsperados.forEachIndexed { indice, anime ->
            esperarArteDestaque(anime.paisagem)
            quadros += regra.onRoot().captureToImage().asAndroidBitmap()
            if (indice < destaquesEsperados.lastIndex) {
                if (indice == 0) {
                    regra.onNodeWithTag("destaque:proximo").requestFocus()
                    regra.waitForIdle()
                }
                regra.onNodeWithTag("destaque:proximo").performKeyInput { pressKey(Key.DirectionCenter) }
                regra.waitForIdle()
            }
        }

        val colW = 960
        val rowH = 540
        val folha = Bitmap.createBitmap(colW * 2, rowH * 3, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(folha)
        canvas.drawColor(CorAndroid.rgb(22, 23, 28))
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        quadros.forEachIndexed { i, bmp ->
            val col = i % 2
            val row = i / 2
            val dst = Rect(col * colW, row * rowH, (col + 1) * colW, (row + 1) * rowH)
            canvas.drawBitmap(bmp, null, dst, paint)
            bmp.recycle()
        }
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        FileOutputStream(File(pasta, "a_destaques_todos.png")).use { out ->
            folha.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        folha.recycle()
    }

    @Test
    fun registroFocoDevolveFalseQuandoFocoNaoEObtido() {
        val registro = RegistroFoco()
        val naoAnexado = FocusRequester()
        val bloqueado = FocusRequester()
        registro.registrar("solto", naoAnexado)
        registro.registrar("bloqueado", bloqueado)

        regra.setContent {
            KrunchyTVTheme {
                Box(Modifier.focusProperties { canFocus = false }) {
                    Box(Modifier.focusRequester(bloqueado).focusable())
                }
            }
        }
        regra.waitForIdle()

        assertFalse("FocusRequester não anexado deve devolver false", registro.focar("solto"))
        assertFalse("FocusRequester bloqueado por canFocus=false deve devolver false", registro.focar("bloqueado"))
    }

    @Test
    fun navegacaoRepetidaEntreInicioAnimeEAbasMantemSempreUmItemEmFoco() {
        val repo = repositorio()
        val primeiraFileira = runBlocking { repo.fileirasInicio() }.first()
        val animeAlvo = primeiraFileira.animes.first()
        comporApp(repo)

        // 3 ciclos de Início -> página do anime -> Voltar
        repeat(3) {
            regra.onNodeWithTag("destaque:info").requestFocus()
            regra.waitForIdle()
            regra.onNodeWithTag("destaque:info").performKeyInput { pressKey(Key.DirectionCenter) }
            regra.waitForIdle()
            regra.onNode(isFocused()).assertExists()

            regra.activity.onBackPressedDispatcher.onBackPressed()
            regra.waitForIdle()
            regra.onNode(isFocused()).assertExists()
            regra.onNodeWithTag("destaque:info").assertIsFocused()
        }

        // Também indo por um cartão de fileira -> anime -> Voltar
        regra.descerAteFocar("a:${primeiraFileira.id}:${animeAlvo.id}")
        regra.onNodeWithTag("a:${primeiraFileira.id}:${animeAlvo.id}").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNode(isFocused()).assertExists()

        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNode(isFocused()).assertExists()
        regra.onNodeWithTag("a:${primeiraFileira.id}:${animeAlvo.id}").assertIsFocused()

        // R23-7: Voltar no conteúdo abre o menu; trocar de abas várias vezes conferindo foco a cada tela.
        val abas = listOf("menu:Generos", "menu:MinhaArea", "menu:Buscar", "menu:Inicio")
        regra.activity.onBackPressedDispatcher.onBackPressed()
        regra.waitForIdle()
        regra.onNodeWithTag("menu:painel").assertIsDisplayed()
        regra.onNode(isFocused()).assertExists()

        for ((idxAba, tagAba) in abas.withIndex()) {
            if (idxAba > 0) {
                regra.onNodeWithTag("menu:pilula").requestFocus()
                regra.waitForIdle()
                regra.onNodeWithTag("menu:pilula").performKeyInput { pressKey(Key.DirectionCenter) }
                regra.waitForIdle()
                regra.onNodeWithTag("menu:painel").assertIsDisplayed()
                regra.onNode(isFocused()).assertExists()
            }

            regra.onNodeWithTag(tagAba).requestFocus()
            regra.waitForIdle()
            regra.onNodeWithTag(tagAba).performKeyInput { pressKey(Key.DirectionCenter) }
            regra.waitForIdle()
            regra.onNode(isFocused()).assertExists()
        }
        regra.onNode(isFocused()).assertExists()
    }
}
