package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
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
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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
 * Versão 0.9.10, parte B: Minha lista. Hub, tela de uma lista, ações, "+" da página do anime.
 * Teclas reais, tudo por tag; tela de 960x540 dp a 2x (1920x1080 px).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class MinhasListasTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun prepararCoil() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(contexto).coroutineContext(Dispatchers.Unconfined).build(),
        )
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarCoil() {
        SingletonImageLoader.reset()
    }

    // ------------------------------------------------------------------ repositório de teste

    /** Listas em memória: Minha lista (3), "Favoritos" (8), "Vazia" (0); pode falhar ou segurar a carga. */
    private class RepoListas(base: RepositorioFalso, catalogo: List<Anime>, val todos: List<Anime>) : Repositorio by base {
        val minha = catalogo.take(3).toMutableList()
        val favoritos = catalogo.drop(3).take(8).toMutableList()
        val vazia = mutableListOf<Anime>()
        var criadas = 0
        var falharEscrita = false
        var falharCarga = false
        var portao: CompletableDeferred<Unit>? = null

        private suspend fun entrada() {
            portao?.await()
            if (falharCarga) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        }

        private fun saida() {
            if (falharEscrita) throw ErroDados(CodigoErro.NAO_ENCONTRADO)
        }

        private val extras = mutableListOf<Pair<String, MutableList<Anime>>>()
        private val nomes = mutableMapOf("favs" to "Favoritos", "vazia" to "Vazia")

        override suspend fun minhaLista(): List<Anime> { entrada(); return minha.toList() }

        override suspend fun alternarMinhaLista(animeId: String) {
            saida()
            if (!minha.removeAll { it.id == animeId }) todos.firstOrNull { it.id == animeId }?.let { minha += it }
        }

        override suspend fun adicionarNaMinhaLista(animeId: String) {
            saida()
            if (minha.none { it.id == animeId }) todos.firstOrNull { it.id == animeId }?.let { minha += it }
        }

        override suspend fun removerDaMinhaLista(animeId: String) {
            saida()
            minha.removeAll { it.id == animeId }
        }

        override suspend fun listasDoAnime(animeId: String): List<String> =
            crunchylistas().filter { l -> l.animes.any { it.id == animeId } }.map { it.id }

        override suspend fun crunchylistas(): List<Fileira> {
            entrada()
            return listOf(
                Fileira("favs", nomes.getValue("favs"), favoritos.toList()),
                Fileira("vazia", nomes.getValue("vazia"), vazia.toList()),
            ) + extras.map { (id, itens) -> Fileira(id, nomes.getValue(id), itens.toList()) }
        }

        private fun alvo(id: String): MutableList<Anime>? =
            when (id) { "favs" -> favoritos; "vazia" -> vazia; else -> extras.firstOrNull { it.first == id }?.second }

        override suspend fun criarLista(titulo: String): String {
            saida()
            val id = "nova-${++criadas}"
            extras += id to mutableListOf()
            nomes[id] = titulo
            return id
        }

        override suspend fun renomearLista(listaId: String, titulo: String) {
            saida()
            nomes[listaId] = titulo
        }

        override suspend fun apagarLista(listaId: String) {
            saida()
            when (listaId) {
                "favs" -> favoritos.clear().also { nomes.remove("favs") }
                else -> extras.removeAll { it.first == listaId }
            }
        }

        override suspend fun adicionarNaLista(listaId: String, animeId: String) {
            saida()
            val anime = todos.firstOrNull { it.id == animeId } ?: return
            val lista = alvo(listaId) ?: return
            if (lista.none { it.id == animeId }) lista += anime
        }

        override suspend fun removerDaLista(listaId: String, animeId: String) {
            saida()
            alvo(listaId)?.removeAll { it.id == animeId }
        }
    }

    private fun repoFalso(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun repo(): RepoListas {
        val base = repoFalso()
        val catalogo = runBlocking { base.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
            .filter { it.id != ID_ANIME }
        assertTrue("o catálogo falso precisa de animes para as listas", catalogo.size >= 12)
        val doAnime = runBlocking { base.anime(ID_ANIME) }
        return RepoListas(base, catalogo, catalogo + doAnime)
    }

    // ------------------------------------------------------------------ ajudantes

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

    private fun sumiu(tag: String) = regra.waitUntil(10_000) { !existe(tag) }

    private fun quemTemFoco(): String = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        .fetchSemanticsNodes().joinToString { it.config.getOrNull(SemanticsProperties.TestTag) ?: "?" }

    private fun focado(tag: String) {
        try {
            regra.onNodeWithTag(tag).assertIsFocused()
        } catch (e: AssertionError) {
            throw AssertionError("esperava foco em $tag, mas está em [${quemTemFoco()}]", e)
        }
    }

    private fun no(tag: String): SemanticsNode = regra.onNodeWithTag(tag).fetchSemanticsNode()

    private fun focarPorTag(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun texto(tag: String): String =
        no(tag).config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

    private fun capturar(nome: String) {
        Thread.sleep(800)
        passar()
        capturarAgora(nome)
    }

    private fun capturarAgora(nome: String) {
        val pasta = File("../capturas/versao-0910").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private var abriuAnime: String? = null
    private var foiParaInicio = false
    private var fechou = false

    private fun abrirListas(r: RepoListas = repo(), reduzirMovimento: Boolean = false, esperarHub: Boolean = true): RepoListas {
        regra.setContent {
            CompositionLocalProvider(LocalReduzirMovimento provides reduzirMovimento) {
                KrunchyTVTheme {
                    TelaMinhasListas(
                        repositorio = r,
                        aoFechar = { fechou = true },
                        aoAbrirAnime = { abriuAnime = it },
                        aoIrParaInicio = { foiParaInicio = true },
                    )
                }
            }
        }
        if (esperarHub) {
            esperar("listas:cartao:minha_lista")
            passar()
        }
        return r
    }

    private fun abrirLista(id: String) {
        focarPorTag("listas:cartao:$id")
        tecla(Key.DirectionCenter)
        esperar("listas:lista:titulo")
        passar()
    }

    private fun digitar(texto: String) {
        texto.forEach { c ->
            focarPorTag("listas:nome:tecla:$c")
            tecla(Key.DirectionCenter)
        }
    }

    /** Pôsteres compostos da lista (id, caixa), na ordem de leitura. A linha vem do centro (o foco amplia o cartão). */
    private fun postersVisiveis(): List<Pair<String, androidx.compose.ui.geometry.Rect>> {
        val brutos = regra.onAllNodes(
            SemanticsMatcher("poster") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("listas:poster:") == true },
        ).fetchSemanticsNodes().mapNotNull { n ->
            val tag = n.config.getOrNull(SemanticsProperties.TestTag) ?: return@mapNotNull null
            if (tag.count { it == ':' } != 2) null else tag.removePrefix("listas:poster:") to n.boundsInRoot
        }
        val minimo = brutos.minOfOrNull { it.second.center.y } ?: return emptyList()
        return brutos.sortedWith(compareBy({ ((it.second.center.y - minimo + 227f) / 454f).toInt() }, { it.second.center.x }))
    }

    private fun mantemRemovidoNoRepo(r: RepoListas, id: String) = r.favoritos.none { it.id == id }

    // ------------------------------------------------------------------ hub

    @Test
    fun hubMostraMinhaListaPrimeiroCriarListaPorUltimoComTresPostersInteiros() {
        abrirListas()
        val minha = no("listas:cartao:minha_lista").boundsInRoot
        val favs = no("listas:cartao:favs").boundsInRoot
        val vazia = no("listas:cartao:vazia").boundsInRoot
        val criar = no("listas:criar").boundsInRoot
        assertTrue("Minha lista é a primeira (esquerda e em cima)", minha.left < favs.left && abs(minha.center.y - favs.center.y) < 12f)
        assertTrue("as listas seguem a ordem", favs.left < vazia.left)
        assertTrue("Criar lista vem depois de todas", criar.top > minha.top || criar.left > vazia.left)

        // 3 pôsteres lado a lado, cada um inteiro (2:3) e dentro do cartão.
        val poster = (0..2).map { no("listas:cartao:minha_lista:poster:$it") }
        poster.forEach { p ->
            assertEquals("pôster 2:3 sem corte", 2f / 3f, p.size.width.toFloat() / p.size.height, 0.02f)
            assertTrue("dentro do cartão", p.boundsInRoot.left >= minha.left && p.boundsInRoot.right <= minha.right)
        }
        assertTrue(poster[0].boundsInRoot.right <= poster[1].boundsInRoot.left + 1f)
        assertTrue(poster[1].boundsInRoot.right <= poster[2].boundsInRoot.left + 1f)
        assertFalse("o cartão vazio não inventa pôster", existe("listas:cartao:vazia:poster:0"))
        assertEquals("3 listas · 11 animes", texto("listas:resumo"))
        capturar("b_hub")
    }

    @Test
    fun hubFocaOPrimeiroCartaoSetasAndamEOkAbreComFocoNoPrimeiroPoster() {
        abrirListas()
        focado("listas:cartao:minha_lista")
        tecla(Key.DirectionRight)
        focado("listas:cartao:favs")
        tecla(Key.DirectionLeft)
        focado("listas:cartao:minha_lista")
        tecla(Key.DirectionCenter)
        esperar("listas:lista:grade")
        passar()
        val primeiro = texto("listas:lista:titulo")
        assertEquals("Minha lista", primeiro)
        val ids = postersVisiveis()
        focado("listas:poster:${ids.first().first}")
    }

    @Test
    fun voltarDaListaDevolveOFocoAoCartaoQueAbriu() {
        abrirListas()
        abrirLista("favs")
        voltar()
        esperar("listas:cartao:favs")
        passar()
        focado("listas:cartao:favs")
        voltar()
        assertTrue("Voltar no hub fecha a tela", fechou)
    }

    @Test
    fun voltarDeUmaListaDaSegundaFileiraDevolveOFocoAoMesmoCartao() {
        val r = repo()
        // O hub tem 3 colunas: Minha lista, Favoritos e Vazia ocupam a 1ª fileira; a nova cai na 2ª.
        val nova = runBlocking { r.criarLista("Segunda fileira") }
        runBlocking { r.adicionarNaLista(nova, r.todos.first().id) }
        abrirListas(r)
        esperar("listas:cartao:$nova")
        passar()
        val cartao = "listas:cartao:$nova"
        assertTrue(
            "a lista nova está numa fileira abaixo da de Favoritos",
            no(cartao).boundsInRoot.top > no("listas:cartao:favs").boundsInRoot.bottom - 1f,
        )
        abrirLista(nova)
        voltar()
        esperar(cartao)
        passar()
        focado(cartao)
    }

    @Test
    fun cartoesCrescemNoFocoSemSairDaTelaENaoSeMexemOsVizinhos() {
        abrirListas()
        val vizinhoAntes = no("listas:cartao:favs").boundsInRoot
        focado("listas:cartao:minha_lista")
        val foco = no("listas:cartao:minha_lista").boundsInRoot
        assertTrue("o cartão em foco está inteiro na tela", foco.left >= 0f && foco.top >= 0f)
        assertEquals("o vizinho não anda", vizinhoAntes, no("listas:cartao:favs").boundsInRoot)
    }

    // ------------------------------------------------------------------ uma lista

    @Test
    fun listaTemSeisColunasDePosterDe130Por195() {
        abrirListas()
        abrirLista("favs")
        val posters = postersVisiveis()
        assertTrue("a lista tem 8 animes e aparecem ao menos 7", posters.size >= 7)
        val primeiraLinha = posters.filter { abs(it.second.center.y - posters.first().second.center.y) < 40f }
        assertEquals("seis por linha", 6, primeiraLinha.size)
        assertTrue("o sétimo cai na linha de baixo", posters[6].second.center.y > posters[0].second.center.y + 200f)
        val p = no("listas:poster:${posters.first().first}")
        assertEquals("largura 130 dp (260 px) ou 130*1,08 em foco", true, p.size.width in 258..264)
        assertEquals("altura 195 dp (390 px)", true, p.size.height in 388..394)
        capturar("b_lista")
    }

    @Test
    fun ordenarAZEFiltrarPorGeneroUsamSoDadoReal() {
        val r = abrirListas(repo())
        abrirLista("favs")
        val recentes = postersVisiveis().map { it.first }
        focarPorTag("listas:ordenar")
        tecla(Key.DirectionCenter)
        esperar("listas:janela:ordenar")
        assertFalse("não existe 'mais assistidos'", existe("listas:janela:ordenar:Assistidos"))
        focado("listas:janela:ordenar:Recentes")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        sumiu("listas:janela:ordenar")
        passar()
        focado("listas:ordenar")
        val az = postersVisiveis().map { it.first }
        val titulosEsperados = r.favoritos.sortedBy { it.titulo.lowercase() }.map { it.id }.take(az.size)
        assertEquals("A-Z ordena pelo título", titulosEsperados, az)
        assertNotEquals(recentes, az)

        focarPorTag("listas:filtrar")
        tecla(Key.DirectionCenter)
        esperar("listas:janela:filtrar")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        sumiu("listas:janela:filtrar")
        passar()
        assertTrue("a contagem mostra o filtro", texto("listas:lista:contagem").contains("no filtro"))
        capturar("b_lista_filtrada")
    }

    @Test
    fun segurarOkAbrePainelDeAcoesEBackDevolveOFocoAoPoster() {
        val r = abrirListas(repo())
        abrirLista("favs")
        val alvo = r.favoritos[1].id
        focarPorTag("listas:poster:$alvo")
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        passar(750L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        esperar("listas:janela:acoes")
        assertEquals(null, abriuAnime)
        capturar("b_acoes")
        voltar()
        sumiu("listas:janela:acoes")
        passar()
        focado("listas:poster:$alvo")
    }

    @Test
    fun okCurtoNoPosterAbreOAnime() {
        val r = abrirListas(repo())
        abrirLista("favs")
        val alvo = r.favoritos[0].id
        focarPorTag("listas:poster:$alvo")
        tecla(Key.DirectionCenter)
        assertEquals(alvo, abriuAnime)
    }

    private fun segurarOkNoPoster(id: String) {
        focarPorTag("listas:poster:$id")
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        passar(750L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        esperar("listas:janela:acoes")
    }

    @Test
    fun removerFazFadeReorganizaOsOutrosEOFocoVaiAoVizinho() {
        val r = abrirListas(repo())
        abrirLista("favs")
        val removido = r.favoritos[1].id
        val vizinho = r.favoritos[2].id
        val seguinte = r.favoritos[3].id
        segurarOkNoPoster(removido)
        focarPorTag("listas:janela:acoes:remover")
        val antes = no("listas:poster:$seguinte").boundsInRoot

        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passoAPasso(64L)
        assertTrue("no meio do fade o cartão ainda está lá", existe("listas:poster:$removido"))
        assertEquals("e os outros ainda não se mexeram", antes, no("listas:poster:$seguinte").boundsInRoot)
        capturarAgora("b_remover_fade")
        passoAPasso(260L)
        val meio = no("listas:poster:$seguinte").boundsInRoot
        capturarAgora("b_remover_meio")
        passoAPasso(500L)
        regra.mainClock.autoAdvance = true
        passar()
        assertFalse("depois do fade o cartão saiu", existe("listas:poster:$removido"))
        val depois = no("listas:poster:$seguinte").boundsInRoot
        assertNotEquals("os outros se reorganizam", antes, depois)
        assertNotEquals("aos 48 ms a reorganização ainda não terminou", meio, depois)
        focado("listas:poster:$vizinho")
        assertTrue("o aviso aparece", existe("aviso:toast"))
        assertTrue("o repositório foi atualizado", mantemRemovidoNoRepo(r, removido))
        assertEquals("7 animes", texto("listas:lista:contagem"))
        capturar("b_remover_depois")
    }

    @Test
    fun removerSemRedeDesfazEAvisa() {
        val r = abrirListas(repo())
        abrirLista("favs")
        val alvo = r.favoritos[0].id
        r.falharEscrita = true
        segurarOkNoPoster(alvo)
        focarPorTag("listas:janela:acoes:remover")
        tecla(Key.DirectionCenter)
        passar(1200L)
        esperar("listas:poster:$alvo")
        assertTrue("o aviso de erro aparece", existe("aviso:toast"))
        assertEquals("8 animes", texto("listas:lista:contagem"))
        assertFalse("nada saiu do repositório", mantemRemovidoNoRepo(r, alvo))
    }

    @Test
    fun removerOUltimoLevaAoEstadoVazioComBotaoParaOInicio() {
        val r = repo()
        r.favoritos.subList(1, r.favoritos.size).clear()
        abrirListas(r)
        abrirLista("favs")
        segurarOkNoPoster(r.favoritos[0].id)
        focarPorTag("listas:janela:acoes:remover")
        tecla(Key.DirectionCenter)
        esperar("listas:vazio")
        passar()
        focado("listas:vazio:botao")
        tecla(Key.DirectionCenter)
        assertTrue(foiParaInicio)
    }

    @Test
    fun listaVaziaMostraEstadoVazioEOBotaoLevaAoInicio() {
        abrirListas()
        abrirLista("vazia")
        esperar("listas:vazio")
        passar()
        focado("listas:vazio:botao")
        tecla(Key.DirectionCenter)
        assertTrue(foiParaInicio)
        capturar("b_vazio")
    }

    @Test
    fun editarListaApagaComConfirmacaoEFocoNoCancelar() {
        val r = abrirListas(repo())
        abrirLista("favs")
        focarPorTag("listas:editar")
        tecla(Key.DirectionCenter)
        esperar("listas:janela:editar")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("listas:janela:apagar")
        passar()
        focado("listas:janela:apagar:nao")
        capturar("b_apagar")
        // Voltar cancela a confirmação e volta ao painel de editar.
        voltar()
        sumiu("listas:janela:apagar")
        esperar("listas:janela:editar")
        assertTrue("nada foi apagado", r.favoritos.isNotEmpty())
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        esperar("listas:janela:apagar")
        passar()
        tecla(Key.DirectionRight)
        focado("listas:janela:apagar:sim")
        tecla(Key.DirectionCenter)
        esperar("listas:cartao:minha_lista")
        sumiu("listas:cartao:favs")
        passar()
        focado("listas:cartao:minha_lista")
        assertTrue(r.favoritos.isEmpty())
    }


    @Test
    fun minhaListaNaoTemEditarListaERenomearMudaOTitulo() {
        abrirListas()
        abrirLista("minha_lista")
        assertFalse("a Minha lista não se renomeia nem se apaga", existe("listas:editar"))
        voltar()
        esperar("listas:cartao:favs")
        abrirLista("favs")
        focarPorTag("listas:editar")
        tecla(Key.DirectionCenter)
        esperar("listas:janela:editar")
        tecla(Key.DirectionCenter) // Renomear
        esperar("listas:nome:tela")
        focarPorTag("listas:nome:tecla:x")
        tecla(Key.DirectionCenter)
        focarPorTag("listas:nome:concluir")
        tecla(Key.DirectionCenter)
        esperar("listas:lista:grade")
        passar()
        assertEquals("Favoritosx", texto("listas:lista:titulo"))
    }

    @Test
    fun criarListaPeloHubDigitandoNoTecladoEFocaOCartaoNovo() {
        val r = abrirListas(repo())
        focarPorTag("listas:criar")
        tecla(Key.DirectionCenter)
        esperar("listas:nome:tela")
        capturar("b_criar_nome")
        digitar("ab")
        assertEquals("ab", texto("listas:nome:valor"))
        focarPorTag("listas:nome:concluir")
        tecla(Key.DirectionCenter)
        esperar("listas:cartao:nova-1")
        passar()
        focado("listas:cartao:nova-1")
        assertEquals(1, r.criadas)
    }

    @Test
    fun carregandoMostraEsqueletoEErroTemTentarDeNovo() {
        val r = repo()
        r.portao = CompletableDeferred()
        abrirListas(r, esperarHub = false)
        esperar("listas:esqueleto")
        capturar("b_carregando")
        r.falharCarga = true
        r.portao!!.complete(Unit)
        esperar("listas:tentar")
        passar()
        focado("listas:tentar")
        capturar("b_erro")
        r.falharCarga = false
        tecla(Key.DirectionCenter)
        esperar("listas:cartao:minha_lista")
        passar()
        focado("listas:cartao:minha_lista")
    }

    @Test
    fun trocaDoHubParaAListaFazFadeNoMeio() {
        abrirListas()
        focado("listas:cartao:minha_lista")
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        passoAPasso(64L)
        assertTrue("no meio da troca o hub ainda está", existe("listas:cartao:favs"))
        assertTrue("no meio da troca a lista já está", existe("listas:lista:grade"))
        capturarAgora("b_transicao_meio")
        regra.mainClock.autoAdvance = true
        passar()
        assertFalse(existe("listas:cartao:favs"))
    }

    // ------------------------------------------------------------------ "+" na página do anime

    private fun abrirAnime(r: RepoListas): RepoListas {
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(repositorio = r, animeId = ID_ANIME, aoAbrirPlayer = { _, _ -> })
            }
        }
        esperar("botao:adicionarLista")
        passar()
        return r
    }

    private fun abrirPainelMais() {
        focarPorTag("botao:adicionarLista")
        tecla(Key.DirectionCenter)
        esperar("listas:painel")
        passar()
    }

    private fun icone() = if (existe("icone:minhaLista:confirmado")) "confirmado" else "mais"

    @Test
    fun paginaDoAnimeTemUmSoBotaoDeListaQueViraCheckComAlgumaListaMarcada() {
        val r = abrirAnime(repo())
        assertFalse("o coração antigo saiu", existe("botao:minhaLista"))
        assertEquals("mais", icone())
        abrirPainelMais()
        // Foco inicial: a primeira lista (o anime não está em nenhuma).
        focado("listas:alternar:minha_lista")
        capturar("b_mais_painel")

        tecla(Key.DirectionCenter) // marca Minha lista
        assertTrue(existe("listas:alternar:minha_lista:marca"))
        assertTrue("o painel continua aberto", existe("listas:painel"))
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter) // marca Favoritos também
        assertTrue(existe("listas:alternar:favs:marca"))
        assertTrue(r.minha.any { it.id == ID_ANIME } && r.favoritos.any { it.id == ID_ANIME })
        capturar("b_mais_marcado")

        voltar()
        sumiu("listas:painel")
        passar(600L)
        focado("botao:adicionarLista")
        assertEquals("confirmado", icone())
        capturar("b_mais_check")

        // Desmarca tudo e o "+" volta.
        abrirPainelMais()
        tecla(Key.DirectionCenter)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        voltar()
        sumiu("listas:painel")
        passar(600L)
        assertEquals("mais", icone())
    }

    @Test
    fun painelDoMaisPrendeOFocoDentroEOUltimoItemCriaListaMarcada() {
        val r = abrirAnime(repo())
        abrirPainelMais()
        tecla(Key.DirectionUp)
        focado("listas:alternar:minha_lista")
        focarPorTag("listas:criar")
        tecla(Key.DirectionDown)
        focado("listas:criar")
        tecla(Key.DirectionCenter)
        esperar("listas:nome:tela")
        digitar("zz")
        focarPorTag("listas:nome:concluir")
        tecla(Key.DirectionCenter)
        esperar("listas:alternar:nova-1")
        passar()
        focado("listas:alternar:nova-1")
        assertTrue("a lista nova já nasce com o anime", existe("listas:alternar:nova-1:marca"))
        assertTrue(r.todos.isNotEmpty() && r.criadas == 1)
        voltar()
        sumiu("listas:painel")
        passar(600L)
        assertEquals("confirmado", icone())
    }

    @Test
    fun marcarSemRedeDesfazAMarcaEAvisa() {
        val r = abrirAnime(repo())
        abrirPainelMais()
        r.falharEscrita = true
        tecla(Key.DirectionCenter)
        passar(800L)
        assertFalse("a marca voltou", existe("listas:alternar:minha_lista:marca"))
        assertTrue("o aviso de erro aparece", existe("aviso:toast"))
        voltar()
        sumiu("listas:painel")
        passar(600L)
        assertEquals("o botão continua '+'", "mais", icone())
    }

    @Test
    fun voltarFechaOPainelEDevolveOFocoAoBotao() {
        abrirAnime(repo())
        abrirPainelMais()
        voltar()
        sumiu("listas:painel")
        passar()
        focado("botao:adicionarLista")
    }

    @Test
    fun painelDoMaisAbreNaListaQueJaTemOAnime() {
        val r = repo()
        r.favoritos += r.todos[0].copy(id = ID_ANIME)
        abrirAnime(r)
        abrirPainelMais()
        focado("listas:alternar:favs")
        assertTrue(existe("listas:alternar:favs:marca"))
    }

    private companion object {
        const val ID_ANIME = "113415"
    }
}
