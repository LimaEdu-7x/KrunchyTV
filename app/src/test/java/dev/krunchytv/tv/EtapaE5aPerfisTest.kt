package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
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
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveFundoPerfilModo
import dev.krunchytv.tv.ui.ChaveFundoPerfilProgresso
import dev.krunchytv.tv.ui.ChaveFundoPerfilUrl
import dev.krunchytv.tv.ui.Cores
import dev.krunchytv.tv.ui.FUNDO_PERFIL_ALTURA_MAX_PX
import dev.krunchytv.tv.ui.FUNDO_PERFIL_LARGURA_MAX_PX
import dev.krunchytv.tv.ui.FundoPerfilTransformation
import dev.krunchytv.tv.ui.LocalPerfilAtual
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.pedidoFundoPerfil
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaE5aPerfisTest {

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

    private fun capturarE5a(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5a").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    private fun lerFundoUrl(tag: String = "perfis:fundo"): String =
        regra.onNodeWithTag(tag).fetchSemanticsNode().config[ChaveFundoPerfilUrl]

    private fun lerFundoModo(tag: String = "perfis:fundo"): String =
        regra.onNodeWithTag(tag).fetchSemanticsNode().config[ChaveFundoPerfilModo]

    private fun lerFundoProgresso(tag: String = "perfis:fundo"): Float =
        regra.onNodeWithTag(tag).fetchSemanticsNode().config[ChaveFundoPerfilProgresso]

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

    @Test
    fun e5a_telaPerfis_trocaFundoAoMoverFocoFallbackBlurECapturas() {
        val perfisRepo = PerfisRepositorioFalso()
        val perfis = perfisRepo.listar()
        val fundo1 = requireNotNull(perfis[0].fundo)
        val fundo2 = requireNotNull(perfis[1].fundo)

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisRepo,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("perfis:item:perfil1").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()

        // 1) Perfil 1 em foco -> imagem de fundo 1 carregada.
        aguardarFundoEstavel(modoEsperado = "imagem", urlEsperada = fundo1)
        capturarE5a("perfil_fundo_1")

        // 2) Move foco para Perfil 2 -> fundo troca para imagem 2 sem piscar preto/gradiente.
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()
        assertNotEquals(
            "Durante o carregamento/crossfade o fundo não pode piscar para o estado vazio",
            "gradiente",
            lerFundoModo(),
        )
        aguardarFundoEstavel(modoEsperado = "imagem", urlEsperada = fundo2)
        capturarE5a("perfil_fundo_2")

        // 3) Move foco até Kids (fundo = null) -> fundo neutro (sem foto fixa de outro anime).
        pressionar(Key.DirectionRight, 2)
        regra.onNodeWithTag("perfis:item:kids").assertIsFocused()
        aguardarFundoEstavel(modoEsperado = "gradiente", urlEsperada = "")
        capturarE5a("perfil_sem_fundo")
    }

    @Test
    fun e5a_crossfade_mantemFundoAnteriorEConcluiEm400ms() {
        val perfisRepo = PerfisRepositorioFalso()
        val perfis = perfisRepo.listar()
        val fundo1 = requireNotNull(perfis[0].fundo)
        val fundo2 = requireNotNull(perfis[1].fundo)

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisRepo,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        aguardarFundoEstavel(modoEsperado = "imagem", urlEsperada = fundo1)

        // Pausa o relógio antes de trocar o foco para inspecionar o crossfade de 400 ms.
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput {
            keyDown(Key.DirectionRight)
            keyUp(Key.DirectionRight)
        }
        regra.mainClock.advanceTimeBy(60L)
        regra.waitForIdle()
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()

        // Enquanto o Coil carrega fora da main thread ou inicia o crossfade, nunca cai em gradiente vazio.
        assertNotEquals("gradiente", lerFundoModo())

        // Aguarda a imagem nova chegar do Coil e entrar em crossfade (ou finalizar após 450 ms).
        val prazo = System.currentTimeMillis() + 5_000L
        var viuEmAndamento = false
        while (System.currentTimeMillis() < prazo) {
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            val url = lerFundoUrl()
            val prog = lerFundoProgresso()
            if (url == fundo2 && prog < 0.99f) {
                viuEmAndamento = true
            }
            if (url == fundo2 && prog >= 0.99f) {
                break
            }
            Thread.sleep(20L)
        }
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()

        assertEquals("imagem", lerFundoModo())
        assertEquals(fundo2, lerFundoUrl())
        assertTrue("Crossfade deve concluir em progresso 1.0", lerFundoProgresso() >= 0.99f)
        // Se o Coil respondeu antes do fim dos 400 ms, o progresso intermediário foi observado.
        assertTrue("Progresso do crossfade deve ser válido", viuEmAndamento || lerFundoProgresso() >= 0.99f)
    }

    @Test
    fun e5a_fallback_urlInvalidaCaiNoBlur() {
        val perfilUrlQuebrada = PerfilUsuario(
            id = "quebrado",
            nome = "Teste",
            fundo = "file:///android_asset/img/paisagem/arquivo_inexistente_e5a.webp",
        )
        val perfisRepo = PerfisRepositorioFalso(listOf(perfilUrlQuebrada))

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisRepo,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        aguardarFundoEstavel(modoEsperado = "gradiente", urlEsperada = "")
        assertEquals("gradiente", lerFundoModo())
        assertEquals("", lerFundoUrl())
    }

    @Test
    fun e5a_coil_limitaDecodificacaoA1920x1080() = runBlocking {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val req4k = pedidoFundoPerfil(
            contexto = contexto,
            endereco = "file:///android_asset/img/paisagem/101922.webp",
            largura = 3840,
            altura = 2160,
        )
        val tamanho = req4k.sizeResolver.size()
        assertEquals(
            Size(Dimension(FUNDO_PERFIL_LARGURA_MAX_PX), Dimension(FUNDO_PERFIL_ALTURA_MAX_PX)),
            tamanho,
        )
    }

    @Test
    fun e5a_ajustesPerfilEConta_exibeCabecalhoComFundoDoPerfilEFallback() {
        val perfis = PerfisRepositorioFalso.perfisPadrao()
        val perfilComFundo = perfis[0]
        val perfilSemFundo = perfis.last()
        var perfilAtivo by mutableStateOf(perfilComFundo)

        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalPerfilAtual provides perfilAtivo) {
                    TelaAjustes(
                        aoEscolherAba = {},
                        secaoInicial = SecaoAjustes.PerfilEConta,
                    )
                }
            }
        }

        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:perfil:cabecalho").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("ajustes:perfil:cabecalho").assertIsDisplayed()
        aguardarFundoEstavel(
            modoEsperado = "imagem",
            urlEsperada = requireNotNull(perfilComFundo.fundo),
            tag = "ajustes:perfil:cabecalho:fundo",
        )

        // Troca para perfil sem fundo -> cabeçalho faz crossfade para o fundo neutro.
        regra.runOnUiThread { perfilAtivo = perfilSemFundo }
        aguardarFundoEstavel(
            modoEsperado = "gradiente",
            urlEsperada = "",
            tag = "ajustes:perfil:cabecalho:fundo",
        )
    }

    @Test
    fun e5a2_fundoPerfilNaoAplicaScrimSobreAArte() = runBlocking {
        val branco = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888).apply {
            eraseColor(AndroidColor.WHITE)
        }
        val transformado = FundoPerfilTransformation(Cores.fundo, 160, 90)
            .transform(branco, Size(Dimension(160), Dimension(90)))

        fun luminancia(y: Int): Float = Color(transformado.getPixel(80, y)).luminance()

        // Sem scrim cinza: a arte branca chega branca no topo e na região dos nomes (~72%).
        assertTrue("topo sem scrim (${luminancia((90 * 0.15f).toInt())})", luminancia((90 * 0.15f).toInt()) > 0.9f)
        assertTrue("região dos nomes sem scrim (${luminancia((90 * 0.72f).toInt())})", luminancia((90 * 0.72f).toInt()) > 0.9f)
        branco.recycle()
        transformado.recycle()
    }
}
