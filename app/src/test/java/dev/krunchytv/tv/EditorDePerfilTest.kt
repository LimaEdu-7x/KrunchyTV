package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.ChaveAvatarPreviaUrl
import dev.krunchytv.tv.ui.ChaveFundoPerfilUrl
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.semantics.getOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Versão 0.9.10, parte A: editor de perfil no layout da Crunchyroll (painel esquerdo fixo, foto redonda,
 * catálogos com contagem). Teclas reais, tudo por tag; tela de 960x540 dp a 2x (1920x1080 px).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EditorDePerfilTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun prepararCoil() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        // Coil síncrono: a foto e o fundo decodificam no mesmo turno, sem depender de relógio real.
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(contexto).coroutineContext(Dispatchers.Unconfined).build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarCoil() {
        SingletonImageLoader.reset()
    }

    private fun passar(ms: Long = 900L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(k) }
            passar()
        }
    }

    /** Com o relógio parado, avança em quadros de 16 ms (a troca de tela leva um ou dois quadros para começar). */
    private fun passoAPasso(ms: Long) {
        var t = 0L
        while (t < ms) {
            regra.mainClock.advanceTimeBy(16L)
            regra.waitForIdle()
            t += 16L
        }
        regra.waitForIdle()
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun esperar(tag: String) = regra.waitUntil(10_000) { existe(tag) }

    private fun focado(tag: String) = regra.onNodeWithTag(tag).assertIsFocused()

    private fun no(tag: String): SemanticsNode = regra.onNodeWithTag(tag).fetchSemanticsNode()

    private fun focarPorTag(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }
    /** Fotografa o quadro atual, sem avançar o relógio (para pegar o meio de uma transição). */
    private fun capturarAgora(nome: String) {
        val pasta = File("../capturas/versao-0910").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }


    /** As miniaturas carregam fora do relógio do Compose: espera um pouco antes de fotografar. */
    private fun capturar(nome: String) {
        Thread.sleep(800)
        passar()
        val pasta = File("../capturas/versao-0910").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun porCategoria(
        falso: PerfisRepositorioFalso,
        avataresPorLinha: Int = 8,
        fundosPorLinha: Int = 5,
    ) = object : PerfisGerenciamento by falso {
        override suspend fun avataresPorCategoria() = falso.listarAvataresDisponiveis().chunked(avataresPorLinha)
            .mapIndexed { i, itens -> CategoriaAvatares("Coleção ${i + 1}", itens) }

        override suspend fun fundosPorCategoria() = falso.listarFundosDisponiveis().chunked(fundosPorLinha)
            .mapIndexed { i, itens -> CategoriaFundos("Série ${i + 1}", itens) }
    }

    private fun abrirEditor(
        falso: PerfisRepositorioFalso = PerfisRepositorioFalso(),
        gerenciamento: PerfisGerenciamento = porCategoria(falso),
        reduzirMovimento: Boolean = false,
        perfilNaLista: Int = 0,
    ) {
        regra.setContent {
            CompositionLocalProvider(LocalReduzirMovimento provides reduzirMovimento) {
                KrunchyTVTheme {
                    TelaEscolherPerfil(
                        perfisRepositorio = falso,
                        perfisGerenciamento = gerenciamento,
                        telaInicial = true,
                        aoEscolherPerfil = {},
                        aoVoltar = {},
                    )
                }
            }
        }
        esperar("perfis:item:perfil1")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("perfis:gerenciar:tela")
        if (perfilNaLista > 0) tecla(Key.DirectionRight, perfilNaLista)
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:tela")
        passar()
    }

    private fun abrirCatalogo(tipo: String) {
        focarPorTag("perfil:editar:$tipo")
        tecla(Key.DirectionCenter)
        esperar("perfil:$tipo:grade")
        passar()
    }

    private val larguraRaiz get() = no("perfil:editar:tela").size.width.toFloat()
    private val alturaRaiz get() = no("perfil:editar:tela").size.height.toFloat()

    // ------------------------------------------------------------------ painel esquerdo

    @Test
    fun painelFixoTemOs43PorCentoDaLarguraEATelaInteiraEIgualNasTresTelas() {
        abrirEditor()
        val raizL = larguraRaiz
        val raizA = alturaRaiz
        fun conferir(onde: String) {
            val p = no("perfil:editar:painel").boundsInRoot
            assertEquals("$onde: encostado à esquerda", 0f, p.left, 1f)
            assertEquals("$onde: encostado em cima", 0f, p.top, 1f)
            assertEquals("$onde: altura inteira", raizA, p.height, 1f)
            assertEquals("$onde: 43% da largura", raizL * 0.43f, p.width, 2f)
        }
        conferir("preferências")
        capturar("a_preferencias")
        abrirCatalogo("avatar")
        conferir("avatar")
        voltar()
        abrirCatalogo("fundo")
        conferir("fundo")
        voltar()
        focarPorTag("perfil:editar:nome")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:subtela_nome")
        conferir("nome")
    }

    @Test
    fun fotoRedondaDe190dpFicaUmPoucoAcimaDoCentroComONomeEmbaixo() {
        abrirEditor()
        val painel = no("perfil:editar:painel").boundsInRoot
        val foto = no("perfil:editar:previa").boundsInRoot
        val nome = no("perfil:editar:previa:nome").boundsInRoot
        assertEquals("190 dp = 380 px de largura", 380f, foto.width, 2f)
        assertEquals("redonda: altura igual à largura", foto.width, foto.height, 1f)
        assertEquals("centrada no painel", painel.center.x, foto.center.x, 2f)
        assertTrue("acima do centro da tela", foto.center.y < painel.center.y)
        assertTrue("só um pouco: perto do meio", foto.center.y > painel.height * 0.30f)
        assertTrue("nome logo abaixo da foto", nome.top >= foto.bottom - 1f && nome.top - foto.bottom < 60f)
        assertEquals("nome centrado", painel.center.x, nome.center.x, 2f)
        regra.onNodeWithTag("perfil:editar:previa:nome", useUnmergedTree = true).assertTextEquals("Perfil 1")
    }

    @Test
    fun painelMudaAoVivoComOFocoDoCatalogoDeAvataresEVoltaAoSairSemEscolher() {
        val falso = PerfisRepositorioFalso()
        val avatares = runBlocking { falso.listarAvataresDisponiveis() }
        abrirEditor(falso)
        val original = no("perfil:editar:previa").config[ChaveAvatarPreviaUrl]
        assertEquals(falso.listar()[0].avatarUrl, original)

        abrirCatalogo("avatar")
        focado("perfil:avatar:item:av1")
        tecla(Key.DirectionRight)
        focado("perfil:avatar:item:av2")
        regra.onNodeWithTag("perfil:editar:previa").assert(SemanticsMatcher.expectValue(ChaveAvatarPreviaUrl, avatares[1].url))
        tecla(Key.DirectionRight, 2)
        regra.onNodeWithTag("perfil:editar:previa").assert(SemanticsMatcher.expectValue(ChaveAvatarPreviaUrl, avatares[3].url))
        capturar("a_avatar_painel_ao_vivo")

        voltar()
        focado("perfil:editar:avatar")
        regra.onNodeWithTag("perfil:editar:previa").assert(SemanticsMatcher.expectValue(ChaveAvatarPreviaUrl, original))
        // Reabrir devolve o foco ao avatar atual, não ao que foi visitado.
        tecla(Key.DirectionCenter)
        esperar("perfil:avatar:grade")
        passar()
        focado("perfil:avatar:item:av1")
    }

    @Test
    fun fundoDoPainelMudaAoVivoComOFocoDoCatalogoDeFundos() {
        val falso = PerfisRepositorioFalso()
        val fundos = runBlocking { falso.listarFundosDisponiveis() }
        abrirEditor(falso)
        val original = no("perfil:editar:fundo_preview").config[ChaveFundoPerfilUrl]

        abrirCatalogo("fundo")
        focarPorTag("perfil:fundo:item:fn3")
        passar(1_200L)
        regra.onNodeWithTag("perfil:editar:fundo_preview")
            .assert(SemanticsMatcher.expectValue(ChaveFundoPerfilUrl, fundos[2].url))
        capturar("a_fundo_painel_ao_vivo")

        voltar()
        focado("perfil:editar:fundo")
        passar(1_200L)
        regra.onNodeWithTag("perfil:editar:fundo_preview")
            .assert(SemanticsMatcher.expectValue(ChaveFundoPerfilUrl, original))
    }

    // ------------------------------------------------------------------ tela 1

    @Test
    fun preferenciasTemAsOpcoesDaReferenciaEMantemAsQueJaExistiam() {
        abrirEditor(perfilNaLista = 1)
        regra.onNodeWithText("Preferências de perfil").assertExists()
        regra.onNodeWithText("Nome").assertExists()
        regra.onNodeWithText("Mudar avatar").assertExists()
        regra.onNodeWithText("Mudar plano de fundo").assertExists()
        regra.onNodeWithText("Pronto").assertExists()
        // O que já existia continua.
        regra.onNodeWithText("Perfil infantil").assertExists()
        regra.onNodeWithText("Cancelar").assertExists()
        regra.onNodeWithText("Apagar perfil").assertExists()
        focado("perfil:editar:nome")
        // Ordem de foco, de cima para baixo, e Pronto no canto de baixo à direita.
        tecla(Key.DirectionDown, 4)
        focado("perfil:editar:salvar")
        val pronto = no("perfil:editar:salvar").boundsInRoot
        val cancelar = no("perfil:editar:cancelar").boundsInRoot
        val apagar = no("perfil:editar:apagar").boundsInRoot
        assertTrue("Pronto à direita de Cancelar", pronto.left > cancelar.right)
        assertTrue("Cancelar à direita de Apagar", cancelar.left > apagar.right)
        tecla(Key.DirectionLeft)
        focado("perfil:editar:cancelar")
        tecla(Key.DirectionLeft)
        focado("perfil:editar:apagar")
    }

    // ------------------------------------------------------------------ telas 2 e 3

    @Test
    fun avataresTemContagemFotosDe110dpEQuaseQuatroPorLinhaComAPontaDoProximo() {
        abrirEditor()
        abrirCatalogo("avatar")
        regra.onNodeWithTag("perfil:avatar:categoria:0", useUnmergedTree = true).assertTextEquals("Coleção 1 (8)")
        regra.onNodeWithTag("perfil:avatar:categoria:1", useUnmergedTree = true).assertTextEquals("Coleção 2 (8)")
        val itens = (1..8).mapNotNull { regra.onAllNodesWithTag("perfil:avatar:item:av$it").fetchSemanticsNodes().firstOrNull() }
        assertEquals("110 dp = 220 px", 220f, itens[0].size.width.toFloat(), 1f)
        assertEquals("redondo", itens[0].size.width, itens[0].size.height)
        val inteiros = itens.count { it.boundsInRoot.width >= it.size.width - 2 && it.boundsInRoot.width > 0 }
        val pela_ponta = itens.count { it.boundsInRoot.width in 1f..(it.size.width - 3f) }
        assertEquals("quatro fotos inteiras por linha", 4, inteiros)
        assertTrue("a ponta do próximo aparece", pela_ponta >= 1)
        capturar("a_avatar_catalogo")
    }

    @Test
    fun avatarEmFocoFicaInteiroSemCortarNemPassarPorBaixoDoTitulo() {
        abrirEditor()
        abrirCatalogo("avatar")
        val titulo = no("perfil:avatar:titulo").boundsInRoot
        fun conferir(passo: String) {
            val grade = no("perfil:avatar:grade").boundsInRoot
            val emFoco = (1..16).mapNotNull { regra.onAllNodesWithTag("perfil:avatar:item:av$it").fetchSemanticsNodes().firstOrNull() }
                .firstOrNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused) == true }
            assertTrue("$passo: há um avatar em foco", emFoco != null)
            val b = emFoco!!.boundsInRoot
            assertTrue("$passo: inteiro na grade ($b em $grade)", b.left >= grade.left - 1 && b.right <= grade.right + 1)
            assertTrue("$passo: inteiro na tela", b.top >= 0f && b.bottom <= alturaRaiz)
            assertTrue("$passo: abaixo do título ($b, título $titulo)", b.top >= titulo.bottom - 1f)
            assertEquals("$passo: ampliado 1,08 sem deformar", b.width, b.height, 1.5f)
        }
        conferir("início")
        for (i in 1..7) { tecla(Key.DirectionRight); conferir("direita $i") }
        tecla(Key.DirectionDown)
        conferir("categoria 2")
        for (i in 1..7) { tecla(Key.DirectionLeft); conferir("esquerda $i") }
        tecla(Key.DirectionUp)
        conferir("de volta à categoria 1")
        capturar("a_avatar_foco_borda")
    }

    @Test
    fun avatarDeBordaBrancaTemAroVisivelNoFoco() {
        // Foto de borda branca: o aro claro só aparece se houver a faixa escura por baixo dele.
        abrirEditor()
        abrirCatalogo("avatar")
        tecla(Key.DirectionRight)
        capturar("a_avatar_aro")
        focado("perfil:avatar:item:av2")
    }

    @Test
    fun fundosTemContagemMiniaturaInteira16por9EDoisCartoesPorLinhaComAPonta() {
        abrirEditor()
        abrirCatalogo("fundo")
        regra.onNodeWithTag("perfil:fundo:categoria:0", useUnmergedTree = true).assertTextEquals("Padrão (1)")
        regra.onNodeWithTag("perfil:fundo:categoria:1", useUnmergedTree = true).assertTextEquals("Série 1 (5)")
        regra.onNodeWithTag("perfil:fundo:categoria:2", useUnmergedTree = true).assertTextEquals("Série 2 (5)")

        // Sem foco: 205 dp de largura (410 px) e proporção exata 16:9.
        val sem = no("perfil:fundo:item:fn2")
        assertEquals("205 dp = 410 px", 410f, sem.size.width.toFloat(), 1f)
        assertEquals("16:9", 16f / 9f, sem.size.width.toFloat() / sem.size.height, 0.02f)

        // Duas inteiras e a ponta da terceira.
        val linha = (1..5).mapNotNull { regra.onAllNodesWithTag("perfil:fundo:item:fn$it").fetchSemanticsNodes().firstOrNull() }
        val inteiros = linha.count { it.boundsInRoot.width >= it.size.width - 2 && it.boundsInRoot.width > 0 }
        val pelaPonta = linha.count { it.boundsInRoot.width in 1f..(it.size.width - 3f) }
        assertEquals("dois cartões inteiros por linha", 2, inteiros)
        assertTrue("a ponta do próximo aparece", pelaPonta >= 1)

        // Em foco: a miniatura continua 16:9 inteira (o cartão todo cresce junto, a arte não é recortada).
        focarPorTag("perfil:fundo:item:fn2")
        val com = no("perfil:fundo:item:fn2").boundsInRoot
        assertEquals("em foco continua 16:9", 16f / 9f, com.width / com.height, 0.02f)
        assertTrue("em foco cresce", com.width > sem.size.width + 10f)
        capturar("a_fundo_catalogo")
    }

    @Test
    fun fundoEmFocoFicaInteiroSemCortarNemPassarPorBaixoDoTitulo() {
        abrirEditor()
        abrirCatalogo("fundo")
        val titulo = no("perfil:fundo:titulo").boundsInRoot
        val ids = (1..12).map { "fn$it" }
        fun conferir(passo: String) {
            val grade = no("perfil:fundo:grade").boundsInRoot
            val emFoco = (ids + "padrao").mapNotNull { id ->
                regra.onAllNodesWithTag("perfil:fundo:item:$id").fetchSemanticsNodes().firstOrNull()
            }.firstOrNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Focused) == true }
            assertTrue("$passo: há um fundo em foco", emFoco != null)
            val b = emFoco!!.boundsInRoot
            assertTrue("$passo: inteiro na grade ($b em $grade)", b.left >= grade.left - 1 && b.right <= grade.right + 1)
            assertTrue("$passo: inteiro na tela", b.top >= 0f && b.bottom <= alturaRaiz)
            assertTrue("$passo: abaixo do título ($b, título $titulo)", b.top >= titulo.bottom - 1f)
        }
        conferir("início")
        tecla(Key.DirectionDown)
        conferir("primeira série")
        for (i in 1..4) { tecla(Key.DirectionRight); conferir("direita $i") }
        tecla(Key.DirectionDown, 2)
        conferir("terceira série")
        for (i in 1..4) { tecla(Key.DirectionLeft); conferir("esquerda $i") }
        tecla(Key.DirectionUp, 3)
        conferir("de volta ao Padrão")
        capturar("a_fundo_foco_borda")
    }

    // ------------------------------------------------------------------ nome

    @Test
    fun nomeUsaOTecladoNaAreaDaDireitaEOPainelMostraOQueSeDigita() {
        abrirEditor()
        focarPorTag("perfil:editar:nome")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:subtela_nome")
        passar()
        focado("perfil:nome:tecla:a")
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("perfil:nome:valor").assertTextEquals("Perfil 1a")
        regra.onNodeWithTag("perfil:editar:previa:nome", useUnmergedTree = true).assertTextEquals("Perfil 1a")
        capturar("a_nome")
        voltar()
        focado("perfil:editar:nome")
    }

    // ------------------------------------------------------------------ transições

    @Test
    fun trocaDeTelaEFadeNoMeioAsDuasAparecemENaoTrocaNaHora() {
        abrirEditor()
        focarPorTag("perfil:editar:avatar")
        val painelAntes = no("perfil:editar:painel").boundsInRoot
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passoAPasso(32L)
        assertTrue("no meio da troca a tela antiga ainda está", existe("perfil:editar:avatar"))
        assertEquals("o painel esquerdo não participa da troca", painelAntes, no("perfil:editar:painel").boundsInRoot)
        assertTrue("no meio da troca a nova já está", existe("perfil:editar:subtela_avatar"))
        passoAPasso(48L)
        capturarAgora("a_transicao_meio")
        regra.mainClock.autoAdvance = true
        passar()
        assertFalse("depois da troca a antiga sai", existe("perfil:editar:avatar"))
        assertTrue(existe("perfil:editar:subtela_avatar"))
    }

    @Test
    fun comReduzirMovimentoATrocaEImediataSemTransicao() {
        abrirEditor(reduzirMovimento = true)
        focarPorTag("perfil:editar:avatar")
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passoAPasso(96L)
        assertFalse("sem movimento: a antiga já saiu", existe("perfil:editar:avatar"))
        assertTrue(existe("perfil:editar:subtela_avatar"))
        regra.mainClock.autoAdvance = true
    }

    @Test
    fun voltarDeCadaTelaDevolveOFocoAoPontoExato() {
        abrirEditor()
        for (tipo in listOf("avatar", "fundo")) {
            abrirCatalogo(tipo)
            tecla(Key.DirectionRight)
            tecla(Key.DirectionDown)
            voltar()
            focado("perfil:editar:$tipo")
        }
        focarPorTag("perfil:editar:nome")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:subtela_nome")
        voltar()
        focado("perfil:editar:nome")
        // Escolher também devolve ao mesmo ponto, e o painel guarda a escolha.
        abrirCatalogo("avatar")
        tecla(Key.DirectionRight)
        tecla(Key.DirectionCenter)
        focado("perfil:editar:avatar")
        assertNotEquals(
            PerfisRepositorioFalso().listar()[0].avatarUrl,
            no("perfil:editar:previa").config[ChaveAvatarPreviaUrl],
        )
    }

    @Test
    fun apagarPerfilContinuaPedindoConfirmacaoComOPainelAoFundo() {
        abrirEditor(perfilNaLista = 1)
        focarPorTag("perfil:editar:apagar")
        tecla(Key.DirectionCenter)
        esperar("perfil:apagar:popup")
        passar()
        focado("perfil:apagar:cancelar")
        capturar("a_apagar")
        assertTrue(abs(no("perfil:editar:painel").boundsInRoot.width - larguraRaiz * 0.43f) < 2f)
    }
}
