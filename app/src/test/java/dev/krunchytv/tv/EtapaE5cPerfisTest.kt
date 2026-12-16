package dev.krunchytv.tv

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ChaveFundoPerfilModo
import dev.krunchytv.tv.ui.ChaveFundoPerfilProgresso
import dev.krunchytv.tv.ui.ChaveFundoPerfilUrl
import dev.krunchytv.tv.ui.ErroHttpCrunchyroll
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.UnknownHostException

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class EtapaE5cPerfisTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun limparPreferencias() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        // Coil síncrono (Dispatchers.Unconfined): decodifica e transforma no mesmo turno sem
        // depender de threads IO/relógio real, tornando o teste 100% determinístico.
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(contexto)
                .coroutineContext(Dispatchers.Unconfined)
                .build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarImageLoader() {
        SingletonImageLoader.reset()
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
    }

    private fun aguardarTag(tag: String) {
        regra.waitForIdle()
        if (regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            regra.mainClock.advanceTimeBy(300L)
            regra.waitForIdle()
        }
        assertTrue(
            "Esperava encontrar nó com tag '$tag'",
            regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty(),
        )
    }

    private fun aguardarFundoEstavel(
        modoEsperado: String,
        urlEsperada: String,
        tag: String = "perfis:fundo",
    ) {
        regra.waitForIdle()
        // Avança o relógio virtual além do crossfade do FundoPerfil (280 ms) sem esperar relógio real.
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
        val nos = regra.onAllNodesWithTag(tag).fetchSemanticsNodes()
        assertTrue("Esperava nó de fundo '$tag'", nos.isNotEmpty())
        val cfg = nos.first().config
        assertEquals("Modo do fundo '$tag'", modoEsperado, cfg[ChaveFundoPerfilModo])
        assertEquals("URL do fundo '$tag'", urlEsperada, cfg[ChaveFundoPerfilUrl])
        assertTrue(
            "Progresso do fundo '$tag' deveria estar completo, mas era ${cfg[ChaveFundoPerfilProgresso]}",
            cfg[ChaveFundoPerfilProgresso] >= 0.99f,
        )
    }

    private fun capturarE5c(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5c").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    @Test
    fun e5c_fluxoCompletoCapturasEFocoDeRetorno() {
        val perfisRepo = PerfisRepositorioFalso()
        val perfis = perfisRepo.listar()
        val fundo1 = requireNotNull(perfis[0].fundo)
        val fundo2 = requireNotNull(perfis[1].fundo)
        val fundo3 = requireNotNull(perfis[2].fundo)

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

        // 1) Quem está assistindo com Adicionar perfil (< limite) e Gerenciar perfis.
        aguardarTag("perfis:item:perfil1")
        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()
        regra.onNodeWithTag("perfis:adicionar").assertIsDisplayed()
        regra.onNodeWithTag("perfis:gerenciar").assertIsDisplayed()
        aguardarFundoEstavel("imagem", fundo1, "perfis:fundo")
        capturarE5c("perfis_com_adicionar")

        // Move para Perfil 2, desce para Gerenciar perfis e entra em Gerenciar.
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfis:gerenciar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // 2) Gerenciar perfis com lápis sobre cada avatar, foco mantido no Perfil 2.
        aguardarTag("perfis:gerenciar:tela")
        regra.onNodeWithTag("perfis:gerenciar:item:perfil2").assertIsFocused()
        regra.onNodeWithTag("perfis:gerenciar:lapis:perfil1", useUnmergedTree = true).assertIsDisplayed()
        regra.onNodeWithTag("perfis:gerenciar:lapis:perfil2", useUnmergedTree = true).assertIsDisplayed()
        aguardarFundoEstavel("imagem", fundo2, "perfis:fundo")
        capturarE5c("gerenciar")

        // 3) OK abre Editar perfil (Perfil 2 — não principal, pode apagar).
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:tela")
        regra.onNodeWithTag("perfil:editar:nome").assertIsFocused()
        regra.onNodeWithTag("perfil:editar:infantil").assertIsDisplayed()
        regra.onNodeWithTag("perfil:editar:apagar").assertIsDisplayed()
        aguardarFundoEstavel("imagem", fundo2, "perfil:editar:fundo_preview")
        capturarE5c("editar")

        // 4) Abre grade de avatares.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfil:editar:avatar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:avatar:grade")
        regra.onNodeWithTag("perfil:avatar:item:av6").assertIsFocused()
        capturarE5c("editar_avatar")

        // Volta para o formulário (foco devolvido para Avatar).
        voltar()
        aguardarTag("perfil:editar:avatar")
        regra.onNodeWithTag("perfil:editar:avatar").assertIsFocused()

        // 5) Abre grade de fundos 16:9 e navega para testar prévia ao vivo atrás da tela.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfil:editar:fundo").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:fundo:grade")
        regra.onNodeWithTag("perfil:fundo:item:fn2").assertIsFocused()
        // Move para Fundo 3 -> prévia ao vivo muda para fundo3!
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfil:fundo:item:fn3").assertIsFocused()
        // O painel esquerdo mostra o fundo em foco ao vivo (espera 140 ms de foco parado).
        aguardarFundoEstavel("imagem", fundo3, "perfil:editar:fundo_preview")
        capturarE5c("editar_fundo")

        // Volta sem confirmar -> fundo volta para fundo2 e foco em Fundo.
        voltar()
        aguardarTag("perfil:editar:fundo")
        regra.onNodeWithTag("perfil:editar:fundo").assertIsFocused()
        aguardarFundoEstavel("imagem", fundo2, "perfil:editar:fundo_preview")

        // 6) Navega até Apagar perfil -> abre popup de confirmação com foco inicial em Cancelar.
        pressionar(Key.DirectionDown, 2) // Infantil -> Salvar
        regra.onNodeWithTag("perfil:editar:salvar").assertIsFocused()
        pressionar(Key.DirectionLeft, 2) // Pronto -> Cancelar -> Apagar perfil
        regra.onNodeWithTag("perfil:editar:apagar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        aguardarTag("perfil:apagar:popup")
        regra.onNodeWithTag("perfil:apagar:cancelar").assertIsFocused()
        // Focus trap: Cima/Baixo/Esquerda não escapam do popup.
        pressionar(Key.DirectionUp)
        regra.onNodeWithTag("perfil:apagar:cancelar").assertIsFocused()
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfil:apagar:cancelar").assertIsFocused()
        capturarE5c("apagar_confirmar")

        // Voltar fecha o popup e devolve o foco ao botão Apagar perfil.
        voltar()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()
        assertTrue(regra.onAllNodesWithTag("perfil:apagar:popup").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("perfil:editar:apagar").assertIsFocused()

        // Voltar em Editar -> volta para Gerenciar com foco no Perfil 2.
        voltar()
        aguardarTag("perfis:gerenciar:tela")
        regra.onNodeWithTag("perfis:gerenciar:item:perfil2").assertIsFocused()

        // Voltar em Gerenciar -> volta para Quem está assistindo com foco no Perfil 2.
        voltar()
        aguardarTag("perfis:tela")
        regra.onNodeWithTag("perfis:item:perfil2").assertIsFocused()
    }

    @Test
    fun e5c_limiteDePerfisOcultaAdicionarPerfil() {
        val cincoPerfis = (1..5).map { idx ->
            PerfilUsuario(id = "p$idx", nome = "Perfil $idx", principal = idx == 1)
        }
        val perfisRepo = PerfisRepositorioFalso(perfisIniciais = cincoPerfis, limitePerfis = 5)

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

        aguardarTag("perfis:item:p1")
        assertTrue(
            "Com 5 perfis (limite 5), Adicionar perfil não deve aparecer",
            regra.onAllNodesWithTag("perfis:adicionar").fetchSemanticsNodes().isEmpty(),
        )
        regra.onNodeWithTag("perfis:gerenciar").assertIsDisplayed()
    }

    @Test
    fun e5c_novoPerfilNomeVazioDesabilitaSalvarECriaComToast() {
        val perfisRepo = PerfisRepositorioFalso()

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

        aguardarTag("perfis:item:perfil1")
        // Vai até Adicionar perfil (4 perfis -> 4 cliques para a direita).
        pressionar(Key.DirectionRight, 4)
        regra.onNodeWithTag("perfis:adicionar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // Em Novo perfil: nome vazio -> Salvar desabilitado, sem botão Apagar.
        aguardarTag("perfil:editar:tela")
        regra.onNodeWithTag("perfil:editar:salvar").assertIsNotEnabled()
        assertTrue(regra.onAllNodesWithTag("perfil:editar:apagar").fetchSemanticsNodes().isEmpty())

        // Abre teclado do Nome e digita "ab".
        regra.onNodeWithTag("perfil:editar:nome").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:subtela_nome")
        regra.onNodeWithTag("perfil:nome:tecla:a").assertIsFocused()
        pressionar(Key.DirectionCenter) // 'a'
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfil:nome:tecla:b").assertIsFocused()
        pressionar(Key.DirectionCenter) // 'b'
        regra.onNodeWithTag("perfil:nome:valor").assertTextEquals("ab")

        // Conclui edição do nome (Voltar devolve ao formulário com foco em Nome).
        voltar()
        aguardarTag("perfil:editar:nome")
        regra.onNodeWithTag("perfil:editar:nome:valor", useUnmergedTree = true).assertTextEquals("ab")

        // Alterna Perfil infantil e salva.
        pressionar(Key.DirectionDown, 3) // Avatar -> Fundo -> Infantil
        regra.onNodeWithTag("perfil:editar:infantil").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("perfil:editar:infantil:estado", useUnmergedTree = true).assertTextEquals("Ativado")

        pressionar(Key.DirectionDown) // Salvar
        regra.onNodeWithTag("perfil:editar:salvar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // Volta para Quem está assistindo com toast "Perfil criado" e 5 perfis (Adicionar some).
        aguardarTag("perfis:tela")
        assertEquals(5, perfisRepo.listar().size)
        val criado = perfisRepo.listar().last()
        assertEquals("ab", criado.nome)
        assertTrue(criado.infantil)
        regra.onNodeWithTag("aviso:toast").assertIsDisplayed()
        regra.onNodeWithText("Perfil criado").assertIsDisplayed()
        assertTrue(regra.onAllNodesWithTag("perfis:adicionar").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun e5c_naoPermiteApagarPerfilPrincipalEApagaPerfilComumComToast() {
        val perfisRepo = PerfisRepositorioFalso()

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

        aguardarTag("perfis:item:perfil1")
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionCenter)
        aguardarTag("perfis:gerenciar:tela")

        // Perfil 1 é o principal/atual -> botão Apagar perfil não deve aparecer.
        regra.onNodeWithTag("perfis:gerenciar:item:perfil1").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:tela")
        assertTrue(regra.onAllNodesWithTag("perfil:editar:apagar").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("perfil:editar:nao_apagavel").assertIsDisplayed()

        // Volta para Gerenciar e abre Perfil 3 para apagar.
        voltar()
        aguardarTag("perfis:gerenciar:tela")
        pressionar(Key.DirectionRight, 2)
        regra.onNodeWithTag("perfis:gerenciar:item:perfil3").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:tela")

        pressionar(Key.DirectionDown, 4) // Avatar -> Fundo -> Infantil -> Salvar
        pressionar(Key.DirectionLeft, 2) // Pronto -> Cancelar -> Apagar
        regra.onNodeWithTag("perfil:editar:apagar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        // Popup abre com foco em Cancelar; move para Apagar e confirma.
        aguardarTag("perfil:apagar:popup")
        regra.onNodeWithTag("perfil:apagar:cancelar").assertIsFocused()
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("perfil:apagar:confirmar").assertIsFocused()
        pressionar(Key.DirectionCenter)

        aguardarTag("perfis:gerenciar:tela")
        assertFalse(perfisRepo.listar().any { it.id == "perfil3" })
        regra.onNodeWithTag("aviso:toast").assertIsDisplayed()
        regra.onNodeWithText("Perfil apagado").assertIsDisplayed()
    }

    @Test
    fun e5c_skeletonNaGradeEErroComPopupErroTVESemSuporteInfantil() {
        val portaAvatares = CompletableDeferred<Unit>()
        val perfisBase = PerfisRepositorioFalso(
            suportaPerfilInfantil = false,
            erroAoListarFundos = UnknownHostException("sem rede"),
            erroAoSalvar = ErroHttpCrunchyroll(503),
        )
        val gerenciamentoControlado = object : PerfisGerenciamento by perfisBase {
            override suspend fun avataresPorCategoria(): List<CategoriaAvatares> {
                portaAvatares.await()
                return perfisBase.avataresPorCategoria()
            }
        }

        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = perfisBase,
                    perfisGerenciamento = gerenciamentoControlado,
                    telaInicial = true,
                    aoEscolherPerfil = {},
                    aoVoltar = {},
                )
            }
        }

        aguardarTag("perfis:item:perfil1")
        pressionar(Key.DirectionDown)
        pressionar(Key.DirectionCenter)
        aguardarTag("perfis:gerenciar:tela")
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:tela")

        // Sem suporte a perfil infantil -> linha não aparece.
        assertTrue(regra.onAllNodesWithTag("perfil:editar:infantil").fetchSemanticsNodes().isEmpty())

        // Abre Avatar com carregamento pausado via CompletableDeferred -> skeleton visível.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfil:editar:avatar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:avatar:skeleton")
        regra.onNodeWithTag("perfil:avatar:skeleton").assertIsDisplayed()

        // Libera o carregamento -> grade de avatares substitui o skeleton.
        portaAvatares.complete(Unit)
        aguardarTag("perfil:avatar:grade")
        voltar()
        aguardarTag("perfil:editar:avatar")

        // Abre Fundo (configurado para falhar) -> abre PopupErroTV.
        pressionar(Key.DirectionDown)
        regra.onNodeWithTag("perfil:editar:fundo").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("erro:popup")
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
        // Fecha o popup de erro -> volta ao formulário.
        pressionar(Key.DirectionRight)
        regra.onNodeWithTag("erro:fechar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("perfil:editar:fundo")

        // Tenta salvar (configurado para erro 503) -> abre PopupErroTV.
        pressionar(Key.DirectionDown) // direto para Salvar (sem Infantil)
        regra.onNodeWithTag("perfil:editar:salvar").assertIsFocused()
        pressionar(Key.DirectionCenter)
        aguardarTag("erro:popup")
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
    }
}
