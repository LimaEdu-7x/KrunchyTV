package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.FundoDisponivel
import dev.krunchytv.tv.ui.LocalConsultaVisto
import dev.krunchytv.tv.ui.lembrarVisto
import dev.krunchytv.tv.ui.DadosPerfilEdicao
import dev.krunchytv.tv.ui.PerfilUsuario
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.TelaEditarPerfil
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PainelAdicionarALista
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

/** Versão 0.9.10: correções da leva 2a (revisão): M2 a M5 e os baixos. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CorrecoesListasEditorSeloTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun prepararCoil() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(contexto).coroutineContext(Dispatchers.Unconfined).build())
    }

    @After
    fun restaurarCoil() = SingletonImageLoader.reset()

    /** Listas em memória: Minha lista + [quantas] Crunchylists; operações podem falhar ou ficar presas. */
    private class RepoListas(val base: RepositorioFalso, val catalogo: List<Anime>, quantas: Int) : Repositorio by base {
        val minha = mutableListOf<Anime>()
        val listas = (1..quantas).associate { "l$it" to mutableListOf<Anime>() }.toMutableMap()
        val titulos = (1..quantas).associate { "l$it" to "Lista $it" }.toMutableMap()
        val falhar = mutableSetOf<String>()
        val presas = mutableMapOf<String, CompletableDeferred<Unit>>()
        val chamadas = mutableListOf<String>()
        var listasLidas = 0

        override suspend fun minhaLista(): List<Anime> = minha.toList()
        override suspend fun crunchylistas(): List<Fileira> {
            listasLidas++
            return listas.map { (id, animes) -> Fileira(id, titulos.getValue(id), animes.toList()) }
        }
        override suspend fun adicionarNaLista(listaId: String, animeId: String) {
            chamadas += "add:$listaId"
            presas[listaId]?.await()
            if (listaId in falhar) throw ErroDados(CodigoErro.FALHA_REDE)
            listas.getValue(listaId) += catalogo.first { it.id == animeId }
        }
        override suspend fun removerDaLista(listaId: String, animeId: String) {
            chamadas += "rem:$listaId"
            presas[listaId]?.await()
            if (listaId in falhar) throw ErroDados(CodigoErro.FALHA_REDE)
            listas.getValue(listaId).removeAll { it.id == animeId }
        }
        override suspend fun alternarMinhaLista(animeId: String) {
            chamadas += "alt:minha(não devia)"
            if (minha.any { it.id == animeId }) minha.removeAll { it.id == animeId } else minha += catalogo.first { it.id == animeId }
        }
        override suspend fun adicionarNaMinhaLista(animeId: String) {
            chamadas += "add:minha"
            if (minha.none { it.id == animeId }) minha += catalogo.first { it.id == animeId }
        }
        override suspend fun removerDaMinhaLista(animeId: String) {
            chamadas += "rem:minha"
            minha.removeAll { it.id == animeId }
        }
        override suspend fun criarLista(nome: String): String {
            chamadas += "criar:$nome"
            if ("criar" in falhar) throw ErroDados(CodigoErro.FALHA_REDE)
            val id = "l${listas.size + 1}"
            listas[id] = mutableListOf(); titulos[id] = nome
            return id
        }
        override suspend fun renomearLista(listaId: String, nome: String) {
            chamadas += "ren:$listaId"
            if ("renomear" in falhar) throw ErroDados(CodigoErro.FALHA_REDE)
            titulos[listaId] = nome
        }
        override suspend fun apagarLista(listaId: String) {
            chamadas += "apg:$listaId"
            if ("apagar" in falhar) throw ErroDados(CodigoErro.FALHA_REDE)
            listas.remove(listaId); titulos.remove(listaId)
        }
    }

    private fun repo(quantas: Int): RepoListas {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val catalogo = runBlocking { base.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        return RepoListas(base, catalogo, quantas)
    }

    private fun passar(ms: Long = 400L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun esperar(tag: String) = regra.waitUntil(10_000) { existe(tag) }
    private fun focoAtual(): String = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        .fetchSemanticsNodes().joinToString { it.config.getOrNull(SemanticsProperties.TestTag) ?: "?" }

    private fun abrirPainel(r: Repositorio, avisos: MutableList<String> = mutableListOf()) {
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(
                    repositorio = r, animeId = (r as RepoListas).catalogo.first().id, tituloAnime = "Anime de teste",
                    aoFechar = {}, aoMudou = {}, aoAviso = { avisos += it },
                )
            }
        }
        regra.waitForIdle()
        esperar("listas:painel:lista")
        passar(800)
    }

    // ------------------------------------------------------------------ M2

    @Test
    fun m2_falhaDeUmaMarcaDesfazSoEssaEMantemAsOutras() {
        val r = repo(3)
        val avisos = mutableListOf<String>()
        r.falhar += "l2"
        val trava = CompletableDeferred<Unit>()
        r.presas["l2"] = trava
        abrirPainel(r, avisos)
        // Marca l2 primeiro (fica pendente e vai falhar), depois l3 e a Minha lista.
        regra.onNodeWithTag("listas:alternar:l2").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("listas:alternar:l3").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        regra.onNodeWithTag("listas:alternar:minha_lista").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(800)
        assertTrue(existe("listas:alternar:l2:marca") && existe("listas:alternar:l3:marca") && existe("listas:alternar:minha_lista:marca"))
        trava.complete(Unit)
        passar(1200)
        assertFalse("só a marca que falhou voltou", existe("listas:alternar:l2:marca"))
        assertTrue("a marca de l3 continua", existe("listas:alternar:l3:marca"))
        assertTrue("a marca da Minha lista continua", existe("listas:alternar:minha_lista:marca"))
        assertTrue("o aviso diz o que falhou: ${avisos.lastOrNull()}", avisos.last().startsWith("Não foi possível adicionar o anime à lista"))
    }

    @Test
    fun m2_okNaLinhaComOperacaoPendenteNaoFazNada() {
        val r = repo(2)
        val trava = CompletableDeferred<Unit>()
        r.presas["l1"] = trava
        abrirPainel(r)
        regra.onNodeWithTag("listas:alternar:l1").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter, 3)
        assertEquals("só um pedido em andamento por lista", 1, r.chamadas.count { it == "add:l1" })
        trava.complete(Unit)
        passar(800)
    }

    // ------------------------------------------------------------------ M3

    @Test
    fun m3_painelComOnzeListasFocaALinhaForaDaTelaEFocoNuncaVazaParaTras() {
        val r = repo(11)
        val anime = r.catalogo.first()
        r.listas.getValue("l9") += anime
        abrirPainel(r)
        assertEquals("a linha l9 (fora da tela) recebe o foco", "listas:alternar:l9", focoAtual())
        tecla(Key.DirectionDown, 4)
        assertTrue("o foco fica no painel: ${focoAtual()}", focoAtual().startsWith("listas:"))
        tecla(Key.DirectionDown, 2)
        assertTrue("ao fim da lista continua no painel: ${focoAtual()}", focoAtual().startsWith("listas:"))
    }

    @Test
    fun m3_hubComOnzeListasVoltaAoCartaoDaQuartaLinhaEmDiante() {
        val r = repo(11)
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        tecla(Key.DirectionDown, 3)
        val cartao = focoAtual()
        assertTrue("foco num cartão da 4ª linha: $cartao", cartao.startsWith("listas:cartao:"))
        tecla(Key.DirectionCenter)
        esperar("listas:lista:titulo")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar(1200)
        assertEquals("o foco volta ao mesmo cartão", cartao, focoAtual())
    }

    // ------------------------------------------------------------------ baixos

    @Test
    fun baixo_criarListaAvisaOLimiteDe10SemAbrirOTeclado() {
        val r = repo(10)
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        var passos = 0
        while (focoAtual() != "listas:criar" && passos++ < 12) tecla(if (passos <= 3) Key.DirectionDown else Key.DirectionRight)
        assertEquals("listas:criar", focoAtual())
        tecla(Key.DirectionCenter)
        assertTrue("avisa o limite", existe("aviso:toast"))
        assertFalse("não abre o teclado", existe("listas:nome:tela"))
    }

    @Test
    fun baixo_concluirComNomeVazioExplica() {
        val r = repo(1)
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        regra.onNodeWithTag("listas:criar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:nome:tela")
        regra.onNodeWithTag("listas:nome:concluir").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        assertTrue("explica por que não concluiu", existe("listas:nome:dica"))
        assertTrue(existe("listas:nome:tela"))
    }

    @Test
    fun baixo_errosDeCriarRenomearEApagarTemTextoProprio() {
        val rede = ErroDados(CodigoErro.FALHA_REDE)
        val criar = dev.krunchytv.tv.ui.avisoDaLista("criar a lista", rede)
        val renomear = dev.krunchytv.tv.ui.avisoDaLista("renomear a lista", rede)
        val apagar = dev.krunchytv.tv.ui.avisoDaLista("apagar a lista", rede)
        assertTrue(criar, criar.startsWith("Não foi possível criar a lista"))
        assertTrue(renomear, renomear.startsWith("Não foi possível renomear a lista"))
        assertTrue(apagar, apagar.startsWith("Não foi possível apagar a lista"))
        val limite = dev.krunchytv.tv.ui.avisoDaLista("criar a lista", ErroDados(CodigoErro.LIMITE_LISTAS))
        assertTrue("o limite diz o que fazer: $limite", limite.contains("${dev.krunchytv.tv.dados.LimitesListas.MAX_LISTAS}") && limite.contains("Apague"))
    }

    @Test
    fun baixo_abrirOPainelDeOutraListaNaoRecarregaATelaEVoltarFocaAdicionarAOutra() {
        val r = repo(2)
        val anime = r.catalogo.first()
        r.listas.getValue("l1") += anime
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        regra.onNodeWithTag("listas:cartao:l1").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:poster:${anime.id}")
        passar(800)
        // Segura OK no pôster: abre as ações.
        regra.onNodeWithTag("listas:poster:${anime.id}").performKeyInput { keyDown(Key.DirectionCenter) }
        passar(900)
        regra.onNodeWithTag("listas:poster:${anime.id}").performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        esperar("listas:janela:acoes")
        regra.onNodeWithTag("listas:janela:acoes:outra").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        val antes = r.listasLidas
        tecla(Key.DirectionCenter)
        esperar("listas:painel")
        passar(800)
        assertEquals("só o painel leu as listas; a tela de trás não recarregou", antes + 1, r.listasLidas)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar(1000)
        assertEquals("listas:janela:acoes:outra", focoAtual())
    }

    // ------------------------------------------------------------------ M4 e remover

    @Test
    fun m4_removerOUltimoDeUmFiltroDevolveOFocoParaUmPoster() {
        val r = repo(1)
        val generos = runBlocking { r.generos() }.associate { it.id to it.nome }
        val tres = r.catalogo.take(3)
        val unico = tres[0].generos.firstOrNull { g -> tres.drop(1).none { g in it.generos } && g in generos }
        org.junit.Assume.assumeTrue("catálogo com um gênero só do 1º anime", unico != null)
        r.listas.getValue("l1").addAll(tres)
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        regra.onNodeWithTag("listas:cartao:l1").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:lista:titulo")
        passar(800)
        regra.onNodeWithTag("listas:filtrar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:janela:filtrar")
        regra.onNodeWithTag("listas:janela:filtrar:$unico").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(800)
        assertTrue(existe("listas:poster:${tres[0].id}") && !existe("listas:poster:${tres[1].id}"))
        // Segura OK no único pôster do filtro e remove.
        regra.onNodeWithTag("listas:poster:${tres[0].id}").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        regra.onNodeWithTag("listas:poster:${tres[0].id}").performKeyInput { keyDown(Key.DirectionCenter) }
        passar(900)
        regra.onNodeWithTag("listas:poster:${tres[0].id}").performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        esperar("listas:janela:acoes")
        regra.onNodeWithTag("listas:janela:acoes:remover").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(1500)
        assertTrue("o foco voltou para um pôster: ${focoAtual()}", focoAtual().startsWith("listas:poster:"))
    }

    // ------------------------------------------------------------------ renomear mantém Ordenar e Filtrar

    @Test
    fun baixo_ordenarSobreviveARenomear() {
        val r = repo(1)
        r.listas.getValue("l1").addAll(r.catalogo.take(3))
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}, aoAbrirAnime = {}) } }
        esperar("listas:grade")
        passar(800)
        regra.onNodeWithTag("listas:cartao:l1").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:ordenar")
        passar(800)
        regra.onNodeWithTag("listas:ordenar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:janela:ordenar")
        regra.onNodeWithTag("listas:janela:ordenar:Titulo").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(600)
        regra.onNodeWithText("Ordenar: A-Z").assertExists()
        regra.onNodeWithTag("listas:editar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:janela:editar")
        regra.onNodeWithTag("listas:janela:editar:renomear").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:nome:tela")
        regra.onNodeWithTag("listas:nome:concluir").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("listas:ordenar")
        passar(800)
        regra.onNodeWithText("Ordenar: A-Z").assertExists()
    }

    // ------------------------------------------------------------------ Minha lista pela intenção (merge das listas)

    @Test
    fun minhaListaUsaAdicionarERemoverExplicitosNuncaAlternar() {
        val r = repo(1)
        abrirPainel(r)
        tecla(Key.DirectionCenter)                  // 1ª linha: Minha lista, marca
        passar(600)
        tecla(Key.DirectionCenter)                  // desmarca
        passar(600)
        assertEquals(listOf("add:minha", "rem:minha"), r.chamadas.filter { it.endsWith(":minha") || it.contains("alt") })
    }

    // ------------------------------------------------------------------ editor: avatarMudou/fundoMudou e criar

    private class GerRecorde(val falso: PerfisRepositorioFalso) : PerfisGerenciamento by falso {
        val edicoes = mutableListOf<Pair<String, DadosPerfilEdicao>>()
        val criacoes = mutableListOf<DadosPerfilEdicao>()
        override suspend fun criarPerfil(dados: DadosPerfilEdicao): PerfilUsuario {
            criacoes += dados
            return PerfilUsuario("novo-1", dados.nome, dados.avatarUrl, fundo = dados.fundoUrl)
        }
        override suspend fun editarPerfil(perfilId: String, dados: DadosPerfilEdicao): PerfilUsuario {
            edicoes += perfilId to dados
            return PerfilUsuario(perfilId, dados.nome, dados.avatarUrl, fundo = dados.fundoUrl)
        }
    }

    @Test
    fun editor_salvarSemMexerEmAvatarEFundoEnviaMudouFalso() {
        val g = GerRecorde(PerfisRepositorioFalso())
        val perfil = PerfilUsuario("p1", "Eu", "avatar.png", fundo = "fundo.png")
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(perfilInicial = perfil, gerenciamento = g, aoSalvarComSucesso = { _, _ -> },
                    aoApagarComSucesso = { _, _ -> }, aoCancelar = {})
            }
        }
        esperar("perfil:editar:salvar")
        passar(800)
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(800)
        val dados = g.edicoes.single().second
        assertFalse("avatar igual ao de antes", dados.avatarMudou)
        assertFalse("fundo igual ao de antes", dados.fundoMudou)
    }

    @Test
    fun editor_criarPerfilQueFalhouAoRecarregarTentaComEditarPerfilNuncaCriarDeNovo() {
        val g = GerRecorde(PerfisRepositorioFalso())
        var falharRecarga = true
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(perfilInicial = null, gerenciamento = g,
                    aoSalvarComSucesso = { _, _ -> if (falharRecarga) { falharRecarga = false; error("recarregar") } },
                    aoApagarComSucesso = { _, _ -> }, aoCancelar = {})
            }
        }
        esperar("perfil:editar:nome")
        passar(800)
        regra.onNodeWithTag("perfil:editar:nome").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        esperar("perfil:nome:tecla:a")
        regra.onNodeWithTag("perfil:nome:tecla:a").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar(900)
        regra.onNodeWithTag("perfil:editar:salvar").performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
        tecla(Key.DirectionCenter)
        passar(900)
        assertEquals(1, g.criacoes.size)
        // O popup de erro tem o foco no "Tentar de novo".
        tecla(Key.DirectionCenter)
        passar(900)
        assertEquals("o Tentar não cria outro perfil", 1, g.criacoes.size)
        assertEquals("novo-1", g.edicoes.single().first)
    }

    // ------------------------------------------------------------------ item 6: selo só para quem fica na tela

    @Test
    fun selo_consultaQuemFicaNaTelaECancelaQuemSai() {
        val consultas = mutableListOf<String>()
        val canceladas = mutableListOf<String>()
        val trava = CompletableDeferred<Visto?>()
        val mostrar = androidx.compose.runtime.mutableStateOf(true)
        val anime = runBlocking { repo(1).base.fileirasInicio() }.first().animes.first().copy(visto = null)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            CompositionLocalProvider(LocalConsultaVisto provides { id: String ->
                consultas += id
                try { trava.await() } catch (e: kotlinx.coroutines.CancellationException) { canceladas += id; throw e }
            }) {
                if (mostrar.value) {
                    lembrarVisto(anime)
                }
            }
        }
        // Fica na tela: consulta uma vez; sair no meio da consulta cancela.
        regra.mainClock.advanceTimeBy(600)
        assertEquals("consultou uma vez: $consultas", 1, consultas.size)
        regra.runOnUiThread { mostrar.value = false }
        regra.mainClock.advanceTimeBy(300)
        regra.waitForIdle()
        regra.mainClock.advanceTimeBy(300)
        assertEquals("cancelou ao sair: $canceladas", 1, canceladas.size)
        assertEquals(listOf(anime.id), canceladas)
    }

    // ------------------------------------------------------------------ M5

    @OptIn(DelicateCoilApi::class)
    @Test
    fun m5_miniaturasDeFundoEsperamARolagemEPedemNoMaximoTres() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val pedidos = java.util.concurrent.atomic.AtomicInteger()
        val ativos = java.util.concurrent.atomic.AtomicInteger()
        val maximo = java.util.concurrent.atomic.AtomicInteger()
        val contador = object : coil3.intercept.Interceptor {
            override suspend fun intercept(chain: coil3.intercept.Interceptor.Chain): coil3.request.ImageResult {
                if (!chain.request.data.toString().contains("1920x1080")) return chain.proceed()
                pedidos.incrementAndGet()
                val agora = ativos.incrementAndGet()
                maximo.updateAndGet { maxOf(it, agora) }
                try {
                    kotlinx.coroutines.delay(150)
                    return chain.proceed()
                } finally {
                    ativos.decrementAndGet()
                }
            }
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(contexto).components { add(contador) }.build())
        val fundos = (1..15).map { FundoDisponivel("f$it", "Fundo $it", "https://x/assets/wallpaper/360x115/$it.jpg") }
        val g = object : PerfisGerenciamento by PerfisRepositorioFalso() {
            override suspend fun fundosPorCategoria() = listOf(CategoriaFundos("Série 1", fundos))
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaEditarPerfil(perfilInicial = PerfilUsuario("p1", "Eu"), gerenciamento = g,
                    aoSalvarComSucesso = { _, _ -> }, aoApagarComSucesso = { _, _ -> }, aoCancelar = {})
            }
        }
        regra.mainClock.advanceTimeBy(600)
        regra.onNodeWithTag("perfil:editar:fundo").performSemanticsAction(SemanticsActions.RequestFocus)
        regra.mainClock.advanceTimeBy(100)
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        regra.mainClock.advanceTimeBy(80)
        regra.waitForIdle()
        assertEquals("rolando/abrindo: nada baixa antes de ~150 ms", 0, pedidos.get())
        repeat(30) {
            regra.mainClock.advanceTimeBy(100)
            Thread.sleep(40)
        }
        assertTrue("depois de parar, baixa: ${pedidos.get()}", pedidos.get() >= 2)
        assertTrue("no máximo 3 ao mesmo tempo: ${maximo.get()}", maximo.get() <= 3)
    }
}
