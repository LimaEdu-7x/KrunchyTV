package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.AutenticacaoFalsa
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CatalogoErros
import dev.krunchytv.tv.ui.EstadoAutenticacao
import dev.krunchytv.tv.ui.ModoLogin
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaLogin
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

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR24Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun limparPreferencias() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
    }

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun pressionarAuto(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput { pressKey(tecla) }
            regra.waitForIdle()
        }
    }

    private fun pressionarManual(tecla: Key, vezes: Int = 1, avancarMs: Long = 220L) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(avancarMs)
            regra.waitForIdle()
        }
    }

    private fun capturarR24(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/r24").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    private fun capturarE5b(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/e5b").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
    }

    @Test
    fun r24_opcoes_focoInicialNavegacaoEVoltarParado() {
        val repo = repositorio()
        val auth = AutenticacaoFalsa()
        var saiuDoApp = false

        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = { saiuDoApp = true },
                    autenticacaoRepositorio = auth,
                    iniciarNoLogin = true,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:opcao:codigo").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        regra.onNodeWithTag("login:opcao:codigo").assertIsFocused()
        regra.onNodeWithText("Usamos sua conta só para falar com a Crunchyroll. A senha nunca é salva.")
            .assertIsDisplayed()
        capturarR24("login_opcoes")

        // Direita vai para E-mail, Esquerda volta para Celular.
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("login:opcao:email").assertIsFocused()
        pressionarAuto(Key.DirectionLeft)
        regra.onNodeWithTag("login:opcao:codigo").assertIsFocused()

        // Voltar nas opções fica parado e nunca fecha o app.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        assertFalse("Voltar nas opções do login nunca pode fechar o app", saiuDoApp)
        regra.onNodeWithTag("login:opcoes").assertIsDisplayed()
        regra.onNodeWithTag("login:opcao:codigo").assertIsFocused()
    }

    @Test
    fun r24_codigo_skeletonExibicaoExpiradoGerarEAutorizar() {
        val repo = repositorio()
        var agora = 1_000_000L
        val auth = AutenticacaoFalsa(
            relogio = { agora },
            validadeCodigoMs = 5 * 60_000L,
            consultasAteAutorizar = 1,
            codigo = "AB12CD",
            atrasoMs = 400L,
        )

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = {},
                    perfisRepositorio = PerfisRepositorioFalso(),
                    autenticacaoRepositorio = auth,
                    iniciarNoLogin = true,
                    relogioLogin = { agora },
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        // Confirma "Entrar com o celular" -> mostra skeleton enquanto Carregando.
        regra.onNodeWithTag("login:opcao:codigo").assertIsFocused()
        pressionarManual(Key.DirectionCenter, avancarMs = 100L)
        regra.onNodeWithTag("login:codigo:skeleton").assertIsDisplayed()

        // Avança até o código aparecer.
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()
        regra.onNodeWithTag("login:codigo:valor").assertIsDisplayed()
        regra.onNodeWithTag("login:codigo:url").assertIsDisplayed()
        regra.onNodeWithTag("login:codigo:qrcode").assertIsDisplayed()
        regra.onNodeWithTag("login:codigo:tempo").assertIsDisplayed()
        capturarR24("login_codigo")

        // Avança o relógio além da validade -> estado expirado + botão "Gerar novo código" focado.
        agora += 6 * 60_000L
        regra.mainClock.advanceTimeBy(1_200L)
        regra.waitForIdle()
        regra.onNodeWithTag("login:codigo:expirado").assertIsDisplayed()
        regra.onNodeWithTag("login:codigo:gerar").assertIsFocused()
        capturarR24("login_codigo_expirado")

        // Aperta OK em "Gerar novo código" -> volta a ficar válido e na consulta autoriza -> Quem está assistindo.
        pressionarManual(Key.DirectionCenter, avancarMs = 500L)
        regra.onNodeWithTag("login:codigo:tempo").assertIsDisplayed()

        regra.mainClock.advanceTimeBy(5_500L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        assertEquals(EstadoAutenticacao.Autorizado, auth.estado.value)
        regra.onNodeWithTag("perfis:tela").assertIsDisplayed()
        regra.onNodeWithTag("perfis:item:perfil1").assertIsFocused()

        // Escolhe Perfil 1 -> vai para o Início.
        pressionarManual(Key.DirectionCenter, avancarMs = 600L)
        regra.onNodeWithTag("destaque:principal").assertIsDisplayed()
    }

    @Test
    fun r24_email_tecladoMascaraMostrarSenhaErroELimpezaAoVoltar() {
        val auth = AutenticacaoFalsa(falharEmail = true)

        regra.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Email,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:email:campoEmail").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Foco inicial no campo E-mail; OK abre/vai ao teclado e digita "a@example.com" direto na aba abc.
        regra.onNodeWithTag("login:email:campoEmail").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'

        // Desce direto na aba abc até a linha de atalhos (@, ., _, -, .com) e digita '@'
        pressionarAuto(Key.DirectionDown, 5) // a -> g -> m -> s -> y -> @
        regra.onNodeWithTag("login:tecla:@").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '@'

        // Digita "example" tecla a tecla pela aba abc: e, x, a, m, p, l, e
        pressionarAuto(Key.DirectionUp, 5) // volta para 'a'
        pressionarAuto(Key.DirectionRight, 4) // a -> b -> c -> d -> e
        regra.onNodeWithTag("login:tecla:e").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'e'
        pressionarAuto(Key.DirectionDown, 3) // e -> k -> q -> w
        pressionarAuto(Key.DirectionRight) // w -> x
        regra.onNodeWithTag("login:tecla:x").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'x'
        pressionarAuto(Key.DirectionUp, 3) // x -> r -> l -> f
        pressionarAuto(Key.DirectionLeft, 5) // f -> a
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionDown, 2) // a -> g -> m
        regra.onNodeWithTag("login:tecla:m").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'm'
        pressionarAuto(Key.DirectionRight, 3) // m -> n -> o -> p
        regra.onNodeWithTag("login:tecla:p").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'p'
        pressionarAuto(Key.DirectionUp) // p -> j
        pressionarAuto(Key.DirectionRight, 2) // j -> k -> l
        regra.onNodeWithTag("login:tecla:l").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'l'
        pressionarAuto(Key.DirectionUp) // l -> f
        pressionarAuto(Key.DirectionLeft) // f -> e
        regra.onNodeWithTag("login:tecla:e").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'e'

        // Vai até '.com': volta à coluna 0 (existe em todas as linhas), desce até os atalhos e anda até o '.com'
        pressionarAuto(Key.DirectionLeft, 5) // e -> a (coluna 0)
        pressionarAuto(Key.DirectionDown, 5) // a -> g -> m -> s -> y -> @
        pressionarAuto(Key.DirectionRight, 4) // @ -> . -> _ -> - -> .com
        pressionarAuto(Key.DirectionCenter) // '.com'

        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("a@example.com")

        // Vai para o campo Senha (desce de '.com' direto para Próx.)
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:tecla:proximo").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()

        // Digita senha fictícia "ab" pelo teclado.
        pressionarAuto(Key.DirectionCenter) // vai ao teclado
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionRight) // 'b'
        pressionarAuto(Key.DirectionCenter) // 'b'

        // Senha aparece mascarada com •• e NUNCA em claro.
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("••")
        capturarR24("login_email")

        // Vai ao botão "Mostrar senha" e segura OK -> mostra "ab"; solta OK -> volta para "••".
        pressionarAuto(Key.DirectionRight, 5) // volta ao campoSenha
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:email:mostrarSenha").assertIsFocused()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("ab")

        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("••")

        // Desce para Entrar e confirma -> erro KTV-AUTH-001 via PopupErroTV, senha limpa e nunca repetida.
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:email:entrar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        regra.onNodeWithTag("erro:popup").assertIsDisplayed()
        regra.onNodeWithText(CatalogoErros.CredenciaisInvalidas.id).assertIsDisplayed()
        assertTrue(
            "Mensagem de erro não pode conter a senha digitada",
            regra.onAllNodesWithText("ab", substring = false).fetchSemanticsNodes().isEmpty(),
        )
        capturarR24("login_email_erro")

        // Fecha o popup de erro -> campo de senha já foi limpo.
        pressionarAuto(Key.DirectionCenter) // Tentar de novo fecha e limpa estado
        assertTrue(regra.onAllNodesWithTag("erro:popup").fetchSemanticsNodes().isEmpty())
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("Digite sua senha")

        // Voltar dentro de e-mail volta às opções com foco em "Entrar com e-mail".
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("login:opcoes").assertIsDisplayed()
        regra.onNodeWithTag("login:opcao:email").assertIsFocused()
    }

    @Test
    fun r24_seguranca_senhaNaoPersisteAposRecriacao() {
        val restauracao = StateRestorationTester(regra)
        val auth = AutenticacaoFalsa()

        restauracao.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Email,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:email:campoSenha").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Vai ao campo Senha e digita senha fictícia "aa".
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter, 2)
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("••")

        // Simula recriação de estado salvo (rememberSaveable): a senha NÃO pode sobreviver.
        restauracao.emulateSavedInstanceStateRestore()
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("Digite sua senha")
    }

    @Test
    fun r24_ajustesSairDaContaVoltaParaLogin() {
        val repo = repositorio()
        val auth = AutenticacaoFalsa()
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarSessaoAtiva(contexto, true)

        regra.setContent {
            KrunchyTVTheme {
                App(
                    repositorio = repo,
                    aoSair = {},
                    perfisRepositorio = PerfisRepositorioFalso(),
                    autenticacaoRepositorio = auth,
                    iniciarNoLogin = false,
                    iniciarNaEscolhaDePerfil = false,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // Abre menu com Voltar, navega até Ajustes e abre.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.waitForIdle()
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        pressionarAuto(Key.DirectionDown, 3) // Generos -> MinhaArea -> Ajustes
        regra.onNodeWithTag("menu:Ajustes").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        // Entra em Perfil e conta -> desce até Sair da conta -> abre popup -> confirma.
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:secao:PerfilEConta").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:perfil:atual").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionDown, 2)
        regra.onNodeWithTag("ajustes:perfil:sair").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("ajustes:popup:sair").assertIsDisplayed()

        // Desce para "Sair da conta" e confirma.
        pressionarAuto(Key.DirectionDown)
        pressionarAuto(Key.DirectionCenter)

        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:opcoes").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("login:opcao:codigo").assertIsFocused()
        assertFalse("Sessão deve ficar inativa após sair da conta", PreferenciasApp.lerSessaoAtiva(contexto))
    }

    @Test
    fun r24b_teclado_atalhosAbcEmailESenhaESimbolos123() {
        val auth = AutenticacaoFalsa()

        regra.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Email,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:email:campoEmail").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // No campo E-mail, sem sair da aba abc, digita @, ., _, - e .com.
        regra.onNodeWithTag("login:email:campoEmail").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionDown, 5) // '@'
        regra.onNodeWithTag("login:tecla:@").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '@'
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("login:tecla:.").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '.'
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("login:tecla:_").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '_'
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("login:tecla:-").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '-'
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("login:tecla:.com").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '.com'

        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("@._-.com")

        // Vai para o campo Senha e confirma que a linha de atalhos continua ativa na aba abc.
        pressionarAuto(Key.DirectionDown) // Próx.
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()

        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionDown, 5) // '@'
        regra.onNodeWithTag("login:tecla:@").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // '@'
        pressionarAuto(Key.DirectionRight) // '.'
        pressionarAuto(Key.DirectionCenter) // '.'
        pressionarAuto(Key.DirectionRight) // '_'
        pressionarAuto(Key.DirectionCenter) // '_'
        pressionarAuto(Key.DirectionRight) // '-'
        pressionarAuto(Key.DirectionCenter) // '-'

        // Troca para a aba 123 e digita todos os símbolos comuns: ! # $ % & * ?
        pressionarAuto(Key.DirectionUp, 5) // '-' -> 'v' -> 'p' -> 'j' -> 'd' -> aba 123
        regra.onNodeWithTag("login:teclado:123").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        pressionarAuto(Key.DirectionDown, 5) // '4' (0,3) até '$' (4,3)
        pressionarAuto(Key.DirectionLeft, 3) // '!'
        regra.onNodeWithTag("login:tecla:!").assertIsFocused()
        capturarR24("login_email_123")
        pressionarAuto(Key.DirectionCenter) // '!'
        pressionarAuto(Key.DirectionRight, 2) // '#'
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionRight) // '$'
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionRight) // '%'
        pressionarAuto(Key.DirectionCenter)

        pressionarAuto(Key.DirectionDown) // '(' (5,4)
        pressionarAuto(Key.DirectionLeft, 4) // '&'
        regra.onNodeWithTag("login:tecla:&").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        pressionarAuto(Key.DirectionUp, 3) // '"' (2,0)
        pressionarAuto(Key.DirectionRight, 5) // '*'
        regra.onNodeWithTag("login:tecla:*").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        pressionarAuto(Key.DirectionDown) // '?' (3,5)
        regra.onNodeWithTag("login:tecla:?").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)

        // Vai ao campo Senha -> Mostrar senha (segure OK) e valida todo o conteúdo digitado.
        pressionarAuto(Key.DirectionRight) // campoSenha
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:email:mostrarSenha").assertIsFocused()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("@._-!#$%&*?")
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("•••••••••••")
    }

    @Test
    fun r24b_codigo_urlVemDoRepositorioEUsaMesmoValorNoQr() {
        val urlPersonalizada = "https://ativar.exemplo.tv/dispositivo"
        val auth = AutenticacaoFalsa(
            codigo = "XY98ZT",
            url = urlPersonalizada,
        )

        regra.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Codigo,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:codigo:url").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        regra.onNodeWithTag("login:codigo:url").assertTextEquals("ativar.exemplo.tv/dispositivo")
        regra.onNodeWithContentDescription("QR code para $urlPersonalizada").assertIsDisplayed()
        assertTrue(
            "URL fixa antiga não pode aparecer quando o repositório fornece outra URL",
            regra.onAllNodesWithText("crunchyroll.com/activate", substring = true).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun e5b_teclado_apagarELimparNosCamposEmailESenha() {
        val auth = AutenticacaoFalsa()

        regra.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Email,
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("login:email:campoEmail").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // 1) Campo E-mail: digita "abc", apaga 1 -> "ab", apaga 1 -> "a", digita "b" -> "ab", limpa -> placeholder.
        regra.onNodeWithTag("login:email:campoEmail").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionRight) // 'b'
        pressionarAuto(Key.DirectionCenter) // 'b'
        pressionarAuto(Key.DirectionRight) // 'c'
        pressionarAuto(Key.DirectionCenter) // 'c'
        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("abc")

        // Vai até Apagar: c -> i -> o -> u -> '_' -> Apagar (linha de ações).
        pressionarAuto(Key.DirectionDown, 5)
        regra.onNodeWithTag("login:tecla:apagar").assertIsFocused()

        pressionarAuto(Key.DirectionCenter) // apaga 'c' -> "ab"
        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("ab")
        pressionarAuto(Key.DirectionCenter) // apaga 'b' -> "a"
        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("a")

        // Limpar remove tudo no E-mail.
        pressionarAuto(Key.DirectionRight) // Limpar
        regra.onNodeWithTag("login:tecla:limpar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:email:valorEmail").assertTextEquals("nome@example.com")

        // 2) Campo Senha: vai para Senha via Próx., digita "abc", apaga 1 -> "••" ("ab"), limpa -> placeholder.
        pressionarAuto(Key.DirectionRight, 2) // Shift -> Próx.
        regra.onNodeWithTag("login:tecla:proximo").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()

        pressionarAuto(Key.DirectionCenter) // 'a'
        regra.onNodeWithTag("login:tecla:a").assertIsFocused()
        pressionarAuto(Key.DirectionCenter) // 'a'
        pressionarAuto(Key.DirectionRight) // 'b'
        pressionarAuto(Key.DirectionCenter) // 'b'
        pressionarAuto(Key.DirectionRight) // 'c'
        pressionarAuto(Key.DirectionCenter) // 'c'
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("•••")

        pressionarAuto(Key.DirectionDown, 5) // Apagar
        regra.onNodeWithTag("login:tecla:apagar").assertIsFocused()

        pressionarAuto(Key.DirectionCenter) // apaga 'c' -> "••"
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("••")

        // Confirma via "Mostrar senha" segurando OK que restou exatamente "ab".
        pressionarAuto(Key.DirectionRight, 4) // Limpar -> Shift -> Ir -> campoSenha
        regra.onNodeWithTag("login:email:campoSenha").assertIsFocused()
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("login:email:mostrarSenha").assertIsFocused()
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("ab")
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("••")

        // Volta ao teclado e limpa a senha inteira com Limpar.
        pressionarAuto(Key.DirectionLeft) // 'a'
        pressionarAuto(Key.DirectionDown, 5) // '@'
        pressionarAuto(Key.DirectionDown) // Espaço
        pressionarAuto(Key.DirectionRight, 2) // Limpar
        regra.onNodeWithTag("login:tecla:limpar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("login:email:valorSenha").assertTextEquals("Digite sua senha")
    }

    @Test
    fun e5b_animacaoVoltaParaOpcoes_captura4QuadrosEContornoLimpo() {
        val auth = AutenticacaoFalsa()

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaLogin(
                    autenticacaoRepositorio = auth,
                    aoAutorizar = {},
                    modoInicial = ModoLogin.Email,
                )
            }
        }
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()
        regra.onNodeWithTag("login:email:campoEmail").assertIsFocused()

        // Dispara a volta para as opções e captura 4 quadros ao longo da transição (280 ms + foco 180 ms).
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }

        regra.mainClock.advanceTimeBy(48L)
        regra.waitForIdle()
        capturarE5b("login_volta_1")

        regra.mainClock.advanceTimeBy(96L) // ~144 ms
        regra.waitForIdle()
        capturarE5b("login_volta_2")

        regra.mainClock.advanceTimeBy(112L) // ~256 ms
        regra.waitForIdle()
        capturarE5b("login_volta_3")

        regra.mainClock.advanceTimeBy(280L) // ~536 ms (transição + contorno/escala assentados)
        regra.waitForIdle()
        regra.onNodeWithTag("login:opcoes").assertIsDisplayed()
        regra.onNodeWithTag("login:opcao:email").assertIsFocused()
        capturarE5b("login_volta_4")
    }
}
