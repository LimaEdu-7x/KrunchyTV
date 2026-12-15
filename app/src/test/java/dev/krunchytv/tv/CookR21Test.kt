package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.ArmazenamentoChavesAvaliacaoMemoria
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.CatalogoErros
import dev.krunchytv.tv.ui.CategoriaBusca
import dev.krunchytv.tv.ui.ChaveLinhasSinopse
import dev.krunchytv.tv.ui.ErroHttpCrunchyroll
import dev.krunchytv.tv.ui.LocalArmazenamentoChavesAvaliacao
import dev.krunchytv.tv.ui.LocalRepositorioAssistido
import dev.krunchytv.tv.ui.PreferenciasAvaliacao
import dev.krunchytv.tv.ui.RepositorioAssistidoMemoria
import dev.krunchytv.tv.ui.ResultadoBusca
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaGeneros
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.filtrarResultadosBusca
import dev.krunchytv.tv.ui.mapearErroParaCatalogo
import dev.krunchytv.tv.ui.mascararChaveApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class CookR21Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome ->
            contexto.assets.open(nome).bufferedReader().use { it.readText() }
        }
    }

    private fun capturarR21(nomeArquivoSemExt: String) {
        val pasta = File("../../build/stills/r21").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nomeArquivoSemExt.png")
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

    @Test
    fun r21_a1_a3_a4_a5_a6_paginaAnimeSinopseBoundsPopupsAssistidoEMinhaLista() {
        val repo = repositorio()
        val repoAssistido = RepositorioAssistidoMemoria()
        regra.mainClock.autoAdvance = false

        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalRepositorioAssistido provides repoAssistido) {
                    TelaAnime(
                        animeId = "113415",
                        repositorio = repo,
                        aoEscolherAba = {},
                        aoAbrirAnime = {},
                        aoAbrirPlayer = { _, _ -> },
                    )
                }
            }
        }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
        // Aguarda a arte de fundo do anime carregar para a captura S3_sinopse_foco ficar completa.
        regra.waitUntil(5_000) {
            regra.mainClock.advanceTimeBy(100L)
            val nos = regra.onAllNodesWithTag("anime:arte").fetchSemanticsNodes()
            nos.isNotEmpty() && nos.first().config[dev.krunchytv.tv.ui.ChaveArteDestaque].isNotEmpty()
        }
        regra.waitForIdle()

        // A1: mede bounds e lineCount da sinopse SEM foco.
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        val boundsSemFoco = regra.onNodeWithTag("anime:sinopse:texto").getBoundsInRoot()
        val linhasSemFoco = regra.onNodeWithTag("anime:sinopse:texto")
            .fetchSemanticsNode().config[ChaveLinhasSinopse]

        // Sobe para a sinopse (COM foco) e confere que bounds e lineCount são idênticos!
        pressionarManual(Key.DirectionUp, avancarMs = 260L)
        regra.onNodeWithTag("anime:sinopse").assertIsFocused()
        val boundsComFoco = regra.onNodeWithTag("anime:sinopse:texto").getBoundsInRoot()
        val linhasComFoco = regra.onNodeWithTag("anime:sinopse:texto")
            .fetchSemanticsNode().config[ChaveLinhasSinopse]

        assertEquals("Left do texto da sinopse não pode mudar com foco", boundsSemFoco.left.value, boundsComFoco.left.value, 0.1f)
        assertEquals("Right do texto da sinopse não pode mudar com foco", boundsSemFoco.right.value, boundsComFoco.right.value, 0.1f)
        assertEquals("Top do texto da sinopse não pode mudar com foco", boundsSemFoco.top.value, boundsComFoco.top.value, 0.1f)
        assertEquals("Bottom do texto da sinopse não pode mudar com foco", boundsSemFoco.bottom.value, boundsComFoco.bottom.value, 0.1f)
        assertEquals("Quantidade de linhas da sinopse não pode mudar com foco", linhasSemFoco, linhasComFoco)
        assertTrue("Sinopse deve ter linhas medidas", linhasComFoco > 0)
        capturarR21("S3_sinopse_foco")

        // A6: volta aos botões, vai para Minha lista e alterna (+ -> ✓) com aviso toast.
        pressionarManual(Key.DirectionDown)
        regra.onNodeWithTag("botao:principal").assertIsFocused()
        pressionarManual(Key.DirectionRight)
        regra.onNodeWithTag("botao:minhaLista").assertIsFocused()
        pressionarManual(Key.DirectionCenter, avancarMs = 300L)
        regra.onNodeWithTag("aviso:toast").assertIsDisplayed()
        capturarR21("S3_minha_lista")

        // A3 + A4: dos botões, Baixo vai direto ao episódio a continuar (113415-t2e4, temporada 2), não às abas!
        pressionarManual(Key.DirectionDown, avancarMs = 700L)
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()
        val boundsEp = regra.onNodeWithTag("ep:113415-t2e4").getBoundsInRoot()
        assertTrue("Episódio a continuar deve estar visível na tela", boundsEp.left.value >= 0f && boundsEp.right.value <= 960f)

        // A5 (episódio): segurar OK por 600 ms abre o popup "Marcar como assistido".
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(650L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(260L)
        regra.waitForIdle()

        regra.onNodeWithTag("popup:episodio").assertIsDisplayed()
        regra.onNodeWithText("Marcar como assistido").assertIsDisplayed()
        capturarR21("S3_popup_ep")

        // OK marca o episódio como assistido e fecha o popup.
        pressionarManual(Key.DirectionCenter, avancarMs = 260L)
        assertTrue("Episódio deve ter sido marcado como assistido", repoAssistido.estaAssistido("113415-t2e4"))
        regra.onNodeWithTag("popup:episodio").assertDoesNotExist()
        regra.onNodeWithTag("ep:113415-t2e4").assertIsFocused()

        // A3 + A5 (temporada): sobe do episódio para a aba "Temporada 2" e segura OK 600 ms.
        pressionarManual(Key.DirectionUp, avancarMs = 260L)
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()

        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(650L)
        regra.waitForIdle()
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(260L)
        regra.waitForIdle()

        regra.onNodeWithTag("popup:temporada").assertIsDisplayed()
        regra.onNodeWithText("Marcar temporada como assistida").assertIsDisplayed()
        capturarR21("S3_popup_temp")

        // Voltar fecha o popup e devolve o foco à aba de temporada.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        regra.mainClock.advanceTimeBy(260L)
        regra.waitForIdle()
        regra.onNodeWithTag("popup:temporada").assertDoesNotExist()
        regra.onNodeWithTag("temporada:Temporada 2").assertIsFocused()
    }

    @Test
    fun r21_b1_direitaNoBannerTrocaManualSemDispararTrocaAutoExtra() {
        val repo = repositorio()
        regra.mainClock.autoAdvance = false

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
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()

        fun tituloAtual(): String =
            regra.onNodeWithTag("destaque:titulo").fetchSemanticsNode()
                .config[SemanticsProperties.Text].joinToString("") { it.text }

        val titulo0 = tituloAtual()

        // Avança 4 s no destaque 0, anda para a direita pelos botões (sem resetar o timer!) até destaque:proximo.
        repeat(40) { regra.mainClock.advanceTimeBy(100L) }
        pressionarManual(Key.DirectionRight, 3, avancarMs = 100L)
        regra.onNodeWithTag("destaque:proximo").assertIsFocused()
        assertEquals("Andar nos botões do banner não deve trocar o destaque", titulo0, tituloAtual())

        // Mais um Direita no último botão troca manualmente para o destaque 1 e reinicia 8 s uma única vez.
        pressionarManual(Key.DirectionRight, 1, avancarMs = 100L)
        val titulo1 = tituloAtual()
        assertNotEquals("Direita no último botão deve trocar o destaque manualmente", titulo0, titulo1)

        // Avança 5 s: NÃO pode ter trocado ainda (se tivesse disparado troca extra ou não reiniciado, já teria trocado).
        repeat(50) { regra.mainClock.advanceTimeBy(100L) }
        regra.waitForIdle()
        assertEquals("Após 5 s do novo destaque, não deve ter trocado ainda", titulo1, tituloAtual())

        // Avança mais 3,6 s (total 8,6 s > 400 ms + 8 s): deve avançar exatamente 1 vez para o destaque 2.
        repeat(36) { regra.mainClock.advanceTimeBy(100L) }
        regra.waitForIdle()
        val titulo2 = tituloAtual()
        assertNotEquals("Após 8 s completos, deve avançar automaticamente para o próximo destaque", titulo1, titulo2)
    }

    @Test
    fun r21_b2_reescolherMesmaAbaNoMenuVoltaAoTopoEmTodasAsAbas() {
        val repo = repositorio()
        regra.setContent {
            KrunchyTVTheme {
                App(repositorio = repo, aoSair = {})
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.waitForIdle()

        // 1. Início: desce para fileira, abre um anime, abre pílula -> clica em "Início" -> volta ao topo (banner)!
        pressionarAuto(Key.DirectionDown, 2)
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("botao:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:Inicio").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("destaque:principal").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("destaque:principal").assertIsFocused()

        // 2. Gêneros: vai para Gêneros, muda para 2º gênero, abre menu -> clica em Gêneros -> volta ao 1º gênero!
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        val primeiroGenero = runBlocking { repo.generos().first() }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("g:${primeiroGenero.id}").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionRight)
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:Generos").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitForIdle()
        regra.onNodeWithTag("g:${primeiroGenero.id}").assertIsFocused()

        // 3. Minha área: vai para Minha área, desce para 2ª fileira, abre menu -> clica em Minha área -> volta ao 1º item!
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("menu:MinhaArea").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        val primeiroContinuar = runBlocking { repo.continuar().first() }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("c:${primeiroContinuar.anime.id}").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:MinhaArea").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitForIdle()
        regra.onNodeWithTag("c:${primeiroContinuar.anime.id}").assertIsFocused()

        // 4. Ajustes: vai para Ajustes, desce na lista, abre menu -> clica em Ajustes -> volta ao 1º item!
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionDown)
        regra.onNodeWithTag("menu:Ajustes").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("ajustes:secao:PerfilEConta").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionDown, 2)
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:Ajustes").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:secao:PerfilEConta").assertIsFocused()

        // 5. Buscar: vai para Buscar, move no teclado, abre menu -> clica em Buscar -> volta à 1ª tecla ("a")!
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        pressionarAuto(Key.DirectionUp, 4)
        regra.onNodeWithTag("menu:Buscar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("tecla:a").fetchSemanticsNodes().isNotEmpty()
        }
        pressionarAuto(Key.DirectionRight, 2)
        regra.onNodeWithTag("tecla:c").assertIsFocused()
        regra.onNodeWithTag("menu:pilula").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("menu:Buscar").assertIsFocused()
        pressionarAuto(Key.DirectionCenter)
        regra.waitForIdle()
        regra.onNodeWithTag("tecla:a").assertIsFocused()
    }

    @Test
    fun r21_c2_d1_generosCarregandoSkeletonTimeout60sEPopupErroComId() {
        val repoBase = repositorio()
        val repoLento = object : Repositorio by repoBase {
            override suspend fun generos(): List<Genero> {
                delay(120_000L) // excede o limite de 60 s
                return emptyList()
            }
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaGeneros(
                    repositorio = repoLento,
                    abaAtiva = Aba.Generos,
                    aoEscolherAba = {},
                    aoAbrirGenero = {},
                    timeoutCarregamentoMs = 60_000L,
                )
            }
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        // C2: skeleton visível enquanto carrega.
        regra.onNodeWithTag("grade:carregando").assertIsDisplayed()
        capturarR21("S6_generos_carregando")

        // Estoura o timeout de 60 s -> abre PopupErroTV com ID KTV-NET-002 e "Tentar de novo" focado!
        regra.mainClock.advanceTimeBy(60_500L)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300L)
        regra.waitForIdle()

        regra.onNodeWithTag("erro:popup").assertIsDisplayed()
        regra.onNodeWithText("KTV-NET-002").assertIsDisplayed()
        regra.onNodeWithTag("erro:tentar").assertIsFocused()
        capturarR21("S8_erro")
    }

    @Test
    fun r21_d1_mapeamentoExcecaoParaIdEstavelSemVazarSegredos() {
        assertEquals("KTV-NET-001", mapearErroParaCatalogo(UnknownHostException("api.crunchyroll.com")).id)
        assertEquals("KTV-NET-002", mapearErroParaCatalogo(SocketTimeoutException("timeout")).id)
        assertEquals("KTV-CR-5xx", mapearErroParaCatalogo(ErroHttpCrunchyroll(503, "Bearer secreto123")).id)
        assertEquals("KTV-CR-401", mapearErroParaCatalogo(ErroHttpCrunchyroll(401, "token=abc")).id)
        assertEquals("KTV-CR-403", mapearErroParaCatalogo(ErroHttpCrunchyroll(403, "email=usuario@example.com")).id)
        assertEquals("KTV-APP-002", mapearErroParaCatalogo(JSONException("bad json")).id)
        assertEquals("KTV-APP-001", mapearErroParaCatalogo(RuntimeException("segredo_privado")).id)

        val erro401 = mapearErroParaCatalogo(ErroHttpCrunchyroll(401, "Bearer token_super_secreto"))
        assertFalse(erro401.oQueAconteceu.contains("token_super_secreto"))
        assertTrue(erro401.causas.size in 2..3)
    }

    @Test
    fun r21_e1_e2_e3_buscaFiltrosCoerentesSugestaoFocaPrimeiroResultadoEItemDireitaVisivel() {
        val repo = repositorio()
        val catalogo = runBlocking {
            val todos = LinkedHashMap<String, Anime>()
            repo.fileirasInicio().forEach { f -> f.animes.forEach { todos[it.id] = it } }
            repo.generos().forEach { g -> repo.animesDoGenero(g.id).forEach { todos.putIfAbsent(it.id, it) } }
            todos.values.toList()
        }
        val encontradosA = runBlocking { repo.buscar("a") }

        // E2: coerência pura dos filtros sobre a mesma consulta (R23-6: sem Principais; padrão Animes).
        val soAnimes = filtrarResultadosBusca("a", encontradosA, catalogo, CategoriaBusca.Animes)
        val soPersonagens = filtrarResultadosBusca("a", encontradosA, catalogo, CategoriaBusca.Personagens)
        val soEstudios = filtrarResultadosBusca("a", encontradosA, catalogo, CategoriaBusca.Estudios)

        assertTrue("Filtro Animes deve conter apenas ItemAnime", soAnimes.isNotEmpty() && soAnimes.all { it is ResultadoBusca.ItemAnime })
        assertTrue("Filtro Personagens deve conter apenas ItemPersonagem", soPersonagens.all { it is ResultadoBusca.ItemPersonagem })
        assertTrue("Filtro Estúdios deve conter apenas ItemEstudio", soEstudios.all { it is ResultadoBusca.ItemEstudio })

        // E3 + E1 na UI real: escolhe sugestão embaixo -> foco vai para o 1º resultado (não pílula!).
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = repo,
                    abaAtiva = Aba.Buscar,
                    aoEscolherAba = {},
                    aoAbrirAnime = {},
                    aoAbrirGenero = {},
                )
            }
        }
        regra.waitUntil(5_000) {
            regra.onAllNodesWithTag("sugestao:0").fetchSemanticsNodes().isNotEmpty()
        }
        regra.onNodeWithTag("sugestao:0").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()

        // Foco NÃO está na pílula; está no 1º resultado da busca!
        val primeiroSug = runBlocking { repo.sugestoes("").first() }
        val primeiroAnime = runBlocking { repo.buscar(primeiroSug).first() }
        regra.onNodeWithTag("bp:${primeiroAnime.id}").assertIsFocused()

        // Agora digita "a" para ter múltiplos resultados em 3 colunas, captura S4_busca_filtros e testa E1!
        regra.onNodeWithTag("tecla:limpar").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        regra.onNodeWithTag("buscar:campo").performTextInput("a")
        regra.mainClock.advanceTimeBy(450L)
        regra.waitForIdle()

        val tagCol0 = "bp:${encontradosA[0].id}"
        val tagCol1 = "bp:${encontradosA[1].id}"
        regra.onNodeWithTag(tagCol0).requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionRight, 1)
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        regra.onNodeWithTag(tagCol1).assertIsFocused()
        val boundsCol1 = regra.onNodeWithTag(tagCol1).getBoundsInRoot()
        assertTrue(
            "Item focado da 2ª coluna deve estar inteiro dentro da largura da tela (right=${boundsCol1.right.value})",
            boundsCol1.right.value <= 960f,
        )
        capturarR21("S4_busca_filtros")
    }

    @Test
    fun r21_f1_ajustesAvaliacoesPadraoMalEChavesAnidbTraktMascaradas() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val prefs = contexto.getSharedPreferences("krunchytv_avaliacao_prefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        assertEquals("Crunchyroll", PreferenciasAvaliacao.lerFontePadrao(contexto))
        assertEquals("••••••••9876", mascararChaveApi("anidb-secret-9876"))

        val armazenamento = ArmazenamentoChavesAvaliacaoMemoria()
        armazenamento.salvarChave("anidb", "minha-chave-anidb-4321")

        regra.setContent {
            KrunchyTVTheme {
                CompositionLocalProvider(LocalArmazenamentoChavesAvaliacao provides armazenamento) {
                    TelaAjustes(
                        aoEscolherAba = {},
                        secaoInicial = dev.krunchytv.tv.ui.SecaoAjustes.Avaliacoes,
                    )
                }
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("ajustes:fonte:Crunchyroll:check").assertExists()
        regra.onNodeWithTag("ajustes:chave:anidb:status").assertIsDisplayed()
        regra.onNodeWithTag("ajustes:chave:anidb:remover").assertIsDisplayed()
        capturarR21("S9_ajustes_avaliacoes")

        // Remove a chave do AniDB pelo botão "Remover chave".
        regra.onNodeWithTag("ajustes:chave:anidb:remover").requestFocus()
        regra.waitForIdle()
        pressionarAuto(Key.DirectionCenter)
        assertFalse("Chave do AniDB deve ser removida", armazenamento.temChave("anidb"))
        regra.onNodeWithTag("ajustes:chave:anidb:remover").assertDoesNotExist()
    }
}
