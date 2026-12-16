package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v0.9.9: capturas do Continuar em 1,25 (Início) e 1,45 (Minha área), no primeiro, meio e último,
 * com os limites medidos: o card ampliado (escala de foco 1,1) não pode ser cortado nem cobrir texto.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CapturasContinuarTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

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

    private fun capturar(nome: String) {
        val pasta = java.io.File("../capturas/v099").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    /** Confere os limites do card focado com a escala de foco (1,1x em volta do centro). */
    private fun medir(tag: String, tela: String, tituloTag: String?) {
        val densidade = regra.density
        val card = regra.onNodeWithTag(tag).getBoundsInRoot()
        val esquerdaCard = with(densidade) { card.left.toPx() }
        val topoCard = with(densidade) { card.top.toPx() }
        val direitaCard = with(densidade) { card.right.toPx() }
        val baseCard = with(densidade) { card.bottom.toPx() }
        val alturaAmpliada = (baseCard - topoCard) * 0.05f
        val larguraAmpliada = (direitaCard - esquerdaCard) * 0.05f
        val telaLargura = with(densidade) { 960.dp.toPx() }
        val telaAltura = with(densidade) { 540.dp.toPx() }
        val esquerda = esquerdaCard - larguraAmpliada
        val direita = direitaCard + larguraAmpliada
        val topo = topoCard - alturaAmpliada
        val base = baseCard + alturaAmpliada
        println(
            "MEDIDA $tela $tag: card=$esquerdaCard,$topoCard,$direitaCard,$baseCard " +
                "ampliado=$esquerda,$topo,$direita,$base tela=${telaLargura}x${telaAltura}",
        )
        assertTrue("$tela $tag: corte à esquerda ($esquerda)", esquerda >= -0.5f)
        assertTrue("$tela $tag: corte à direita ($direita)", direita <= telaLargura + 0.5f)
        assertTrue("$tela $tag: corte em cima ($topo)", topo >= -0.5f)
        assertTrue("$tela $tag: corte embaixo ($base)", base <= telaAltura + 0.5f)
        if (tituloTag != null) {
            val titulo = regra.onNodeWithTag(tituloTag).getBoundsInRoot()
            val tituloBase = with(densidade) { titulo.bottom.toPx() }
            println("MEDIDA $tela $tituloTag: base=$tituloBase")
            assertTrue(
                "$tela $tag: o card ampliado cobre o texto do título (topo=$topo, titulo=$tituloBase)",
                topo >= tituloBase - 0.5f,
            )
        }
    }

    private fun focarECapturar(tag: String, nome: String, tela: String, tituloTag: String?) {
        regra.onNodeWithTag(tag).requestFocus()
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        medir(tag, tela, tituloTag)
        capturar(nome)
    }

    private fun direita(vezes: Int) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            regra.waitForIdle()
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    /** Foca o primeiro, captura; anda com as setas até o meio e o último (a LazyRow compõe ao rolar). */
    private fun primeiroMeioUltimo(itens: List<Continuar>, tela: String) {
        val primeiro = "c:${itens.first().anime.id}"
        regra.onNodeWithTag(primeiro).requestFocus()
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        medir(primeiro, tela, "titulo:continuar")
        capturar("continuar_${tela.lowercase()}_primeiro")

        direita(3)
        val meio = "c:${itens[3].anime.id}"
        medir(meio, tela, "titulo:continuar")
        capturar("continuar_${tela.lowercase()}_meio")

        direita(itens.size - 1 - 3)
        val ultimo = "c:${itens.last().anime.id}"
        medir(ultimo, tela, "titulo:continuar")
        capturar("continuar_${tela.lowercase()}_ultimo")
    }

    @Test
    fun continuarInicioPrimeiroMeioUltimo() {
        val (repo, itens) = repoComContinuarLongo(8)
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
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        primeiroMeioUltimo(itens, "Inicio")
    }

    @Test
    fun continuarMinhaAreaPrimeiroMeioUltimo() {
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
        regra.waitForIdle()
        regra.waitUntil(timeoutMillis = 8_000) {
            regra.onAllNodesWithTag("c:${itens.first().anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        primeiroMeioUltimo(itens, "MinhaArea")
    }
}
