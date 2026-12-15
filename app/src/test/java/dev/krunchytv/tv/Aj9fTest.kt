package dev.krunchytv.tv

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CatalogoErros
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import dev.krunchytv.tv.ui.ErroCatalogo
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorio
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ajustes 9: salvar e apagar perfil com rede lenta ou recarga que falha. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj9fTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private class PerfisLentos(private val falso: PerfisRepositorioFalso) :
        PerfisRepositorio by falso, PerfisGerenciamento by falso {
        var rede: CompletableDeferred<Unit>? = null
        var recarga: CompletableDeferred<Unit>? = null
        var falhar = false
        var gravacoes = 0
        private var copia by mutableStateOf(falso.listar())
        private var falha by mutableStateOf<ErroCatalogo?>(null)
        override val limitePerfis: Int get() = falso.limitePerfis
        override val erro: ErroCatalogo? get() = falha
        override fun listar(): List<PerfilUsuario> = copia
        override fun tentarDeNovo() {
            copia = if (falhar) emptyList() else falso.listar()
            falha = if (falhar) CatalogoErros.TempoEsgotado else null
        }
        override suspend fun recarregar() {
            recarga?.await()
            tentarDeNovo()
        }
        override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao): PerfilUsuario {
            rede?.await()
            gravacoes++
            return falso.editarPerfil(perfilId, dados)
        }
        override suspend fun apagarPerfil(perfilId: String) {
            rede?.await()
            gravacoes++
            falso.apagarPerfil(perfilId)
        }
    }

    private fun passar(ms: Long = 900L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar()
    }

    private fun focarEConfirmar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        tecla(Key.DirectionCenter)
    }

    private fun esperar(tag: String) = regra.waitUntil(10_000) {
        regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun abrirEditor(perfis: PerfisLentos, item: Int = 0) {
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(perfisRepositorio = perfis, telaInicial = true, aoEscolherPerfil = {}, aoVoltar = {})
            }
        }
        esperar("perfis:item:perfil1")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("perfis:gerenciar:tela")
        repeat(item) { tecla(Key.DirectionRight) }
        tecla(Key.DirectionCenter)
        esperar("perfil:editar:tela")
    }

    private fun insistirEmSair(ondeEstou: String) {
        voltar()
        assertEquals("$ondeEstou: Voltar não sai", true, existe("perfil:editar:tela"))
        focarEConfirmar("perfil:editar:cancelar")
        assertEquals("$ondeEstou: Cancelar não sai", true, existe("perfil:editar:tela"))
    }

    @Test
    fun salvandoComRedeLentaVoltarECancelarNaoFazemNada() {
        val perfis = PerfisLentos(PerfisRepositorioFalso())
        abrirEditor(perfis)
        val rede = CompletableDeferred<Unit>().also { perfis.rede = it }
        val recarga = CompletableDeferred<Unit>().also { perfis.recarga = it }
        focarEConfirmar("perfil:editar:salvar")
        insistirEmSair("gravando")
        rede.complete(Unit)
        passar()
        insistirEmSair("recarregando")
        recarga.complete(Unit)
        passar()
        esperar("perfis:gerenciar:tela")
        assertEquals(1, perfis.gravacoes)
    }

    @Test
    fun apagandoEsperaARecargaEVoltarECancelarNaoFazemNada() {
        val perfis = PerfisLentos(PerfisRepositorioFalso())
        abrirEditor(perfis, item = 1)
        val recarga = CompletableDeferred<Unit>().also { perfis.recarga = it }
        focarEConfirmar("perfil:editar:apagar")
        esperar("perfil:apagar:popup")
        focarEConfirmar("perfil:apagar:confirmar")
        insistirEmSair("apagando")
        recarga.complete(Unit)
        passar()
        esperar("perfis:gerenciar:tela")
        assertEquals(false, existe("perfis:gerenciar:item:perfil2"))
        assertEquals(1, perfis.gravacoes)
    }

    @Test
    fun recargaQueFalhaMostraErroETentarDeNovoTrazALista() {
        val perfis = PerfisLentos(PerfisRepositorioFalso())
        abrirEditor(perfis)
        perfis.falhar = true
        focarEConfirmar("perfil:editar:salvar")
        esperar("erro:popup")
        assertEquals(false, existe("perfil:editar:tela"))
        perfis.falhar = false
        focarEConfirmar("erro:tentar")
        esperar("perfis:item:perfil1")
        assertEquals(1, perfis.gravacoes)
    }
}
