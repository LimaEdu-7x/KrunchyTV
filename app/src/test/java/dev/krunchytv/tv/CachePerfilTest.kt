package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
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
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CacheTelas
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * O cache de telas é por processo: trocar de perfil não pode mostrar, nem por um quadro,
 * o Início/Minha lista/Continuar do perfil anterior.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CachePerfilTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun trocarDePerfilNaoMostraOInicioDoPerfilAnterior() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val perfis = PerfisRepositorioFalso()
        val idA = perfis.atual().id
        val idB = perfis.listar().first { it.id != idA }.id
        val fileiras = kotlinx.coroutines.runBlocking { base.fileirasInicio() }
        val animeA = fileiras[0].animes.first()
        val animeB = fileiras[1].animes.first()

        val repo = object : Repositorio by base {
            override suspend fun continuar(): List<Continuar> = emptyList()
            override suspend fun recomendacoes(): List<dev.krunchytv.tv.dados.Anime> = emptyList()
            override suspend fun fileirasInicio(): List<Fileira> {
                kotlinx.coroutines.delay(1_000L)
                return if (perfis.atual().id == idA) {
                    listOf(Fileira("fileiraA", "Do A", listOf(animeA)))
                } else {
                    listOf(Fileira("fileiraB", "Do B", listOf(animeB)))
                }
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {}, perfisRepositorio = perfis)
            }
        }
        val tagA = "a:fileiraA:${animeA.id}"
        val tagB = "a:fileiraB:${animeB.id}"
        regra.waitUntil(10_000) { regra.onAllNodesWithTag(tagA).fetchSemanticsNodes().isNotEmpty() }
        org.junit.Assert.assertNotNull("O cache do perfil A deve estar populado", CacheTelas.inicioPara(repo))

        // Voltar no conteúdo abre a pílula (regra R23-7); vai ao perfil e abre o seletor.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("menu:painel").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("menu:perfil").requestFocus()
        regra.waitForIdle()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.waitUntil(5_000) { regra.onAllNodesWithTag("perfis:item:$idB").fetchSemanticsNodes().isNotEmpty() }
        regra.onNodeWithTag("perfis:item:$idA").assertIsFocused()
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        regra.waitForIdle()

        // Troca para B com o relógio parado: o B ainda não carregou, então o que estiver na tela
        // só pode vir do cache. Nada do A pode aparecer.
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(100L)
        regra.waitForIdle()

        assertNull("O cache do perfil anterior tem de ser limpo na troca", CacheTelas.inicioPara(repo))
        assertTrue(
            "Nada do perfil A pode aparecer depois da troca",
            regra.onAllNodesWithTag(tagA).fetchSemanticsNodes().isEmpty(),
        )

        regra.mainClock.autoAdvance = true
        regra.waitUntil(10_000) { regra.onAllNodesWithTag(tagB).fetchSemanticsNodes().isNotEmpty() }
    }
}
