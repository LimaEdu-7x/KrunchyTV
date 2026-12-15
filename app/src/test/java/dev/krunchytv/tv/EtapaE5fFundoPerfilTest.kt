package dev.krunchytv.tv

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.size.Dimension
import coil3.size.Size
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveFundoPerfilModo
import dev.krunchytv.tv.ui.ChaveFundoPerfilProgresso
import dev.krunchytv.tv.ui.ChaveFundoPerfilUrl
import dev.krunchytv.tv.ui.Cores
import dev.krunchytv.tv.ui.FundoDisponivel
import dev.krunchytv.tv.ui.FundoPerfilTransformation
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaE5fFundoPerfilTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limparPreferencias() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun aguardarTag(tag: String, timeoutMs: Long = 5_000L) {
        regra.waitUntil(timeoutMs) {
            regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()
    }

    private fun aguardarFundoEstavel(
        modoEsperado: String,
        urlEsperada: String,
        tag: String = "perfis:fundo",
    ) {
        regra.waitUntil(8_000) {
            val nos = regra.onAllNodesWithTag(tag).fetchSemanticsNodes()
            if (nos.isEmpty()) return@waitUntil false
            val cfg = nos.first().config
            cfg[ChaveFundoPerfilModo] == modoEsperado &&
                cfg[ChaveFundoPerfilUrl] == urlEsperada &&
                cfg[ChaveFundoPerfilProgresso] >= 0.99f
        }
        regra.waitForIdle()
    }

    private fun capturarE5f(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5f").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    /**
     * Gera uma faixa de teste 1920x400 colorida e nítida (sem imagem real da Crunchyroll)
     * com degradê vibrante, formas geométricas nítidas e silhuetas para evidenciar a faixa
     * nítida no alto e o desfoque colorido abaixo.
     */
    private fun gerarFaixa1920x400(
        contexto: Context,
        nomeArquivo: String,
        coresFundo: IntArray,
        corDestaque: Int,
        corSecundaria: Int,
    ): String {
        val largura = 1920
        val altura = 400
        val bmp = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val grad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, largura.toFloat(), altura.toFloat(),
                coresFundo,
                null,
                Shader.TileMode.CLAMP,
            )
        }
        c.drawRect(0f, 0f, largura.toFloat(), altura.toFloat(), grad)

        // Sol / disco luminoso e anéis nítidos.
        val pSol = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = corDestaque }
        c.drawCircle(largura * 0.22f, altura * 0.44f, 115f, pSol)

        val pAnel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(180, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawCircle(largura * 0.22f, altura * 0.44f, 148f, pAnel)
        c.drawCircle(largura * 0.78f, altura * 0.36f, 92f, pAnel)

        // Faixas diagonais geométricas coloridas à direita.
        val pDiag = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = corSecundaria }
        for (i in 0 until 5) {
            val baseX = largura * 0.56f + i * 145f
            val path = Path().apply {
                moveTo(baseX, 0f)
                lineTo(baseX + 68f, 0f)
                lineTo(baseX - 42f, altura.toFloat())
                lineTo(baseX - 110f, altura.toFloat())
                close()
            }
            c.drawPath(path, pDiag)
        }

        // Silhueta de montanhas nítidas na base da faixa.
        val pMontanha = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AndroidColor.argb(190, 20, 16, 42)
        }
        val montanhas = Path().apply {
            moveTo(0f, altura.toFloat())
            lineTo(0f, altura * 0.72f)
            lineTo(240f, altura * 0.45f)
            lineTo(480f, altura * 0.70f)
            lineTo(780f, altura * 0.38f)
            lineTo(1060f, altura * 0.72f)
            lineTo(1380f, altura * 0.42f)
            lineTo(1660f, altura * 0.68f)
            lineTo(1920f, altura * 0.50f)
            lineTo(1920f, altura.toFloat())
            close()
        }
        c.drawPath(montanhas, pMontanha)

        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        bmp.recycle()
        val b64 = Base64.getEncoder().encodeToString(baos.toByteArray())
        return "data:image/png;base64,$b64"
    }

    @Test
    fun e5f_transformacao_cobreTelaInteiraNitidaEComContraste() = runBlocking {
        // Imagem 1920x1080 com listras verticais alternadas laranja vivo e ciano vivo (80 px cada).
        val arte = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(arte)
        val laranja = AndroidColor.rgb(255, 110, 30)
        val ciano = AndroidColor.rgb(20, 210, 255)
        val p = Paint()
        for (x in 0 until 1920 step 80) {
            p.color = if ((x / 80) % 2 == 0) laranja else ciano
            c.drawRect(x.toFloat(), 0f, (x + 80).toFloat(), 1080f, p)
        }

        val saida = FundoPerfilTransformation(Cores.fundo, 1920, 1080)
            .transform(arte, Size(Dimension(1920), Dimension(1080)))

        fun diferencaCor(c1: Int, c2: Int): Int {
            val dr = abs(AndroidColor.red(c1) - AndroidColor.red(c2))
            val dg = abs(AndroidColor.green(c1) - AndroidColor.green(c2))
            val db = abs(AndroidColor.blue(c1) - AndroidColor.blue(c2))
            return dr + dg + db
        }

        // 1) No topo (y = 100), listras laranja e ciano mantêm nitidez.
        val deltaTopo = diferencaCor(saida.getPixel(40, 100), saida.getPixel(120, 100))
        assertTrue(
            "Topo do fundo deve permanecer nítido (deltaTopo=$deltaTopo)",
            deltaTopo > 150,
        )

        // 2) Na metade inferior (y = 820), a imagem continua cobrindo a tela inteira (sem scrim).
        val deltaBaixo = diferencaCor(saida.getPixel(40, 820), saida.getPixel(120, 820))
        assertTrue(
            "Metade inferior deve exibir o fundo cobrindo a tela inteira (deltaBaixo=$deltaBaixo)",
            deltaBaixo > 60,
        )

        // 3) O fundo não é escurecido por faixa: a mesma arte chega nítida em cima e embaixo.
        val topo = Color(saida.getPixel(400, 120)).luminance()
        val baixo = Color(saida.getPixel(400, 900)).luminance()
        assertTrue(
            "sem scrim: brilho do topo ($topo) e da base ($baixo) próximos",
            kotlin.math.abs(topo - baixo) < 0.15f,
        )
    }

    @Test
    fun e5f_capturasPerfisGerenciarEEditarFundoComFaixa1920x400() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val faixa1 = gerarFaixa1920x400(
            contexto = contexto,
            nomeArquivo = "faixa_aurora.png",
            coresFundo = intArrayOf(
                AndroidColor.rgb(255, 92, 54),
                AndroidColor.rgb(255, 176, 59),
                AndroidColor.rgb(46, 178, 224),
                AndroidColor.rgb(42, 62, 168),
            ),
            corDestaque = AndroidColor.rgb(255, 240, 170),
            corSecundaria = AndroidColor.argb(120, 255, 255, 255),
        )
        val faixa2 = gerarFaixa1920x400(
            contexto = contexto,
            nomeArquivo = "faixa_neon.png",
            coresFundo = intArrayOf(
                AndroidColor.rgb(186, 44, 162),
                AndroidColor.rgb(102, 58, 214),
                AndroidColor.rgb(24, 168, 176),
                AndroidColor.rgb(28, 186, 118),
            ),
            corDestaque = AndroidColor.rgb(255, 196, 242),
            corSecundaria = AndroidColor.argb(110, 120, 255, 230),
        )
        val faixa3 = gerarFaixa1920x400(
            contexto = contexto,
            nomeArquivo = "faixa_crepusculo.png",
            coresFundo = intArrayOf(
                AndroidColor.rgb(224, 46, 86),
                AndroidColor.rgb(248, 134, 48),
                AndroidColor.rgb(244, 208, 72),
                AndroidColor.rgb(52, 118, 232),
            ),
            corDestaque = AndroidColor.rgb(255, 248, 200),
            corSecundaria = AndroidColor.argb(115, 255, 225, 120),
        )

        val perfisIniciais = listOf(
            PerfilUsuario(
                id = "perfil1",
                nome = "Perfil 1",
                corInicio = Color(0xFFFF8133),
                corFim = Color(0xFFFF5E3A),
                principal = true,
                fundo = faixa1,
            ),
            PerfilUsuario(
                id = "perfil2",
                nome = "Perfil 2",
                corInicio = Color(0xFF4F8CFF),
                corFim = Color(0xFF8B5CFF),
                fundo = faixa2,
            ),
            PerfilUsuario(
                id = "perfil3",
                nome = "Perfil 3",
                corInicio = Color(0xFF2CC98F),
                corFim = Color(0xFF1F8FFF),
                fundo = faixa3,
            ),
            PerfilUsuario(
                id = "kids",
                nome = "Kids",
                corInicio = Color(0xFFFFB547),
                corFim = Color(0xFFFF6B9E),
                infantil = true,
                fundo = null,
            ),
        )

        val perfisBase = PerfisRepositorioFalso(perfisIniciais = perfisIniciais)
        val fundosTeste = listOf(
            FundoDisponivel("fn1", "Aurora", faixa1),
            FundoDisponivel("fn2", "Neon", faixa2),
            FundoDisponivel("fn3", "Crepúsculo", faixa3),
        )
        val gerenciamento = object : PerfisGerenciamento by perfisBase {
            override suspend fun fundosPorCategoria() = listOf(CategoriaFundos("Teste", fundosTeste))
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisBase,
                    perfisGerenciamento = gerenciamento,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        // 1) Quem está assistindo com faixa 1920x400 colorida no topo.
        aguardarTag("perfis:item:perfil1")
        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()
        aguardarFundoEstavel("imagem", faixa1, "perfis:fundo")
        capturarE5f("perfis")

        // 2) Move para Perfil 2 (crossfade para faixa 2) e abre Gerenciar perfis.
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()
        aguardarFundoEstavel("imagem", faixa2, "perfis:fundo")

        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfis:gerenciar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfis:gerenciar:tela")
        regra.onNodeWithTag("perfis:gerenciar:item:perfil2").assertIsFocused()
        aguardarFundoEstavel("imagem", faixa2, "perfis:fundo")
        capturarE5f("gerenciar")

        // 3) Abre Editar perfil -> Escolher fundo -> move foco para faixa 3 (prévia ao vivo).
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:tela")
        pressionar(Key.DirectionDown, 2) // Nome -> Avatar -> Fundo
        regra.onNodeWithTag("perfil:editar:fundo").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:fundo:grade")
        regra.onNodeWithTag("perfil:fundo:item:fn2").assertIsFocused()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfil:fundo:item:fn3").assertIsFocused()
        regra.onNodeWithTag("perfil:catalogo:fundo", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(ChaveFundoPerfilUrl, faixa3))
        capturarE5f("editar_fundo")
    }
}
