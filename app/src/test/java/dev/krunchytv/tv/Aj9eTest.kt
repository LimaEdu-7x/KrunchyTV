package dev.krunchytv.tv

import org.junit.Assert.assertTrue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertEquals
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ajustes 9, etapa 4: avatar e fundo por categoria, com prévia do perfil. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9eTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun passar(ms: Long = 900L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun esperar(tag: String) = regra.waitUntil(10_000) {
        regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun focado(tag: String) = regra.onNodeWithTag(tag).assertIsFocused()

    private fun capturar(nome: String) {
        // As miniaturas carregam fora do relógio do Compose.
        Thread.sleep(800)
        passar()
        val pasta = File("../../build/stills/aj9").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun porCategoria(falso: PerfisRepositorioFalso) = object : PerfisGerenciamento by falso {
        override suspend fun avataresPorCategoria() = falso.listarAvataresDisponiveis().chunked(6)
            .mapIndexed { i, itens -> CategoriaAvatares("Coleção ${i + 1}", itens) }

        override suspend fun fundosPorCategoria() = falso.listarFundosDisponiveis().chunked(4)
            .mapIndexed { i, itens -> CategoriaFundos("Série ${i + 1}", itens) }
    }

    private fun abrirEditor(
        falso: PerfisRepositorioFalso = PerfisRepositorioFalso(),
        gerenciamento: PerfisGerenciamento = porCategoria(falso),
    ) {
        regra.setContent {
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
        esperar("perfis:item:perfil1")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("perfis:gerenciar:tela")
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:tela")
    }

    @Test
    fun avataresNavegamPorCategoriaEEscolhem() {
        abrirEditor()
        regra.onNodeWithTag("perfil:editar:avatar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        esperar("perfil:avatar:grade")
        passar()
        focado("perfil:avatar:item:av1")
        tecla(Key.DirectionRight)
        tecla(Key.DirectionDown)
        focado("perfil:avatar:item:av7")
        tecla(Key.DirectionRight)
        focado("perfil:avatar:item:av8")
        tecla(Key.DirectionUp)
        focado("perfil:avatar:item:av2")
        tecla(Key.DirectionUp)
        focado("perfil:avatar:item:av2")
        tecla(Key.DirectionDown)
        focado("perfil:avatar:item:av8")
        repeat(5) { tecla(Key.DirectionRight) }
        focado("perfil:avatar:item:av12")
        capturar("perfil_avatares")
        tecla(Key.DirectionCenter)
        focado("perfil:editar:avatar")
        // Reabrir volta ao escolhido.
        tecla(Key.DirectionCenter)
        esperar("perfil:avatar:grade")
        passar()
        focado("perfil:avatar:item:av12")
    }

    @Test
    fun fundosMostramPadraoECategoriasEOUltimoFicaVisivel() {
        abrirEditor()
        regra.onNodeWithTag("perfil:editar:fundo").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        esperar("perfil:fundo:grade")
        passar()
        focado("perfil:fundo:item:fn1")
        tecla(Key.DirectionUp)
        focado("perfil:fundo:item:padrao")
        repeat(3) { tecla(Key.DirectionDown) }
        focado("perfil:fundo:item:fn9")
        repeat(2) { tecla(Key.DirectionDown) }
        focado("perfil:fundo:item:fn9")
        tecla(Key.DirectionRight)
        focado("perfil:fundo:item:fn10")
        capturar("perfil_fundos")
    }

    private fun abrirCatalogo(tipo: String) {
        regra.onNodeWithTag("perfil:editar:$tipo").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        esperar("perfil:$tipo:grade")
        passar()
    }

    /**
     * Depois de cada passo, o cartão em foco (já ampliado) está inteiro dentro da grade e da tela. Os outros
     * podem aparecer só pela ponta, na borda direita: é a dica de que há mais itens.
     */
    private fun cartoesInteiros(passo: String) {
        val grade = regra.onNodeWithTag("perfil:fundo:grade").fetchSemanticsNode().boundsInRoot
        val cartao = SemanticsMatcher("cartão de fundo") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("perfil:fundo:item:") == true
        }
        val emFoco = regra.onAllNodes(cartao).fetchSemanticsNodes().filter {
            it.config.getOrNull(SemanticsProperties.Focused) == true
        }
        assertEquals("$passo: exatamente um cartão em foco", 1, emFoco.size)
        val visivel = emFoco.single().boundsInRoot
        assertTrue(
            "$passo: cartão em foco cortado ($visivel em $grade)",
            visivel.left >= grade.left - 1 && visivel.right <= grade.right + 1 &&
                visivel.top >= grade.top - 1 && visivel.bottom <= grade.bottom + 1,
        )
    }

    @Test
    fun fileiraDoCatalogoNuncaParaComCapaCortada() {
        val falso = PerfisRepositorioFalso()
        val longas = object : PerfisGerenciamento by falso {
            override suspend fun fundosPorCategoria(): List<CategoriaFundos> {
                val base = falso.listarFundosDisponiveis()
                return listOf(CategoriaFundos("Sete", (0 until 7).map { base[it % base.size].copy(id = "s$it") }))
            }
        }
        abrirEditor(falso, longas)
        abrirCatalogo("fundo")
        tecla(Key.DirectionDown)
        cartoesInteiros("início")
        for (i in 1..6) { tecla(Key.DirectionRight); cartoesInteiros("direita $i") }
        focado("perfil:fundo:item:s6")
        for (i in 5 downTo 0) { tecla(Key.DirectionLeft); cartoesInteiros("esquerda $i") }
        focado("perfil:fundo:item:s0")
    }

    @Test
    fun com83CategoriasCadaCimaEBaixoMoveOFocoNaPrimeiraTecla() {
        val falso = PerfisRepositorioFalso()
        val muitas = object : PerfisGerenciamento by falso {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> {
                val base = falso.listarAvataresDisponiveis().take(6)
                return (0 until 83).map { c -> CategoriaAvatares("Coleção $c", base.map { it.copy(id = "c$c-${it.id}") }) }
            }
        }
        abrirEditor(falso, muitas)
        abrirCatalogo("avatar")
        repeat(5) { tecla(Key.DirectionRight) }
        focado("perfil:avatar:item:c0-av6")
        for (c in 1..82) {
            tecla(Key.DirectionDown)
            focado("perfil:avatar:item:c$c-av1")
        }
        // Volta para colunas lembradas que já saíram da tela.
        for (c in 81 downTo 1) {
            tecla(Key.DirectionUp)
            focado("perfil:avatar:item:c$c-av1")
        }
        tecla(Key.DirectionUp)
        focado("perfil:avatar:item:c0-av6")
    }

    @Test
    fun painelMostraOFundoEmTodasAsTelasENadaGravaAteSalvar() {
        val falso = PerfisRepositorioFalso()
        val gravacoes = mutableListOf<String>()
        val categorias = porCategoria(falso)
        val contando = object : PerfisGerenciamento by categorias {
            override suspend fun avataresPorCategoria() = categorias.avataresPorCategoria()
            override suspend fun fundosPorCategoria() = categorias.fundosPorCategoria()
            override suspend fun criarPerfil(dados: DadosPerfilEdicao) =
                falso.criarPerfil(dados).also { gravacoes += "criar" }
            override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao) =
                falso.editarPerfil(perfilId, dados).also { gravacoes += "editar" }
            override suspend fun apagarPerfil(perfilId: String) {
                gravacoes += "apagar"
            }
        }
        abrirEditor(falso, contando)
        abrirCatalogo("avatar")
        assertEquals(1, regra.onAllNodesWithTag("perfil:editar:fundo_preview").fetchSemanticsNodes().size)
        tecla(Key.DirectionRight)
        tecla(Key.DirectionCenter)
        abrirCatalogo("fundo")
        assertEquals(1, regra.onAllNodesWithTag("perfil:editar:fundo_preview").fetchSemanticsNodes().size)
        tecla(Key.DirectionRight)
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:fundo_preview")
        assertEquals(emptyList<String>(), gravacoes)
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
        assertEquals(listOf("editar"), gravacoes)
    }
}
