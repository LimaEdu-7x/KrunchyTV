package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Temporada
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Regressão do commit 2e5d19d: os efeitos que zeravam a própria chave
 * antes de focar. Mesmo método do Continuar/Buscar: teclas de verdade, quadro a quadro e foco real
 * (sem pedir foco direto no cartão alvo depois do gatilho).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class FocoAnimeEListaCriadaTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun preparar() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(ctx)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ctx).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurar() = SingletonImageLoader.reset()

    private fun base(): RepositorioFalso {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun passar(ms: Long = 700L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun quadros(n: Int, ms: Long = 16L) {
        repeat(n) {
            regra.mainClock.advanceTimeBy(ms)
            regra.waitForIdle()
        }
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun tagsFocadas(): List<String> =
        regra.onAllNodes(isFocused()).fetchSemanticsNodes().mapNotNull { n ->
            if (SemanticsProperties.TestTag in n.config) n.config[SemanticsProperties.TestTag] else null
        }

    // ------------------------------------------------------------------ Listas: remover o último do filtro

    private class RepoFiltro(val b: RepositorioFalso, val lista: MutableList<Anime>) : Repositorio by b {
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> = listOf(Fileira("favs", "Favoritos", lista.toList()))
        override suspend fun removerDaLista(listaId: String, animeId: String) {
            lista.removeAll { it.id == animeId }
        }
    }

    @Test
    fun listas_removerUltimoDoFiltroDevolveFocoExatoAoPrimeiroPoster() {
        val b = base()
        val catalogo = runBlocking { b.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        val generos = runBlocking { b.generos() }.map { it.id }.toSet()
        // Animes de várias fileiras: um alvo com gênero que nenhum dos outros da lista tem.
        val outros = catalogo.take(9)
        val alvo = catalogo.drop(9).first { a ->
            a.generos.any { g -> g in generos && outros.none { g in it.generos } }
        }
        val genero = alvo.generos.first { g -> g in generos && outros.none { g in it.generos } }
        // O alvo vem PRIMEIRO na lista: antes do filtro o foco inicial era nele, não no pôster que volta.
        val lista = (listOf(alvo) + outros).toMutableList()
        val r = RepoFiltro(b, lista)
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:cartao:favs") }
        passar(900)
        focar("listas:cartao:favs")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:lista:titulo") }
        passar(900)
        // Rola a grade para longe do topo antes de filtrar: ao voltar, o 1º pôster exige scrollToItem(0).
        regra.onNodeWithTag("listas:lista:grade").performScrollToIndex(6)
        passar(900)

        focar("listas:filtrar")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:janela:filtrar:$genero") }
        focar("listas:janela:filtrar:$genero")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { !existe("listas:janela:filtrar:todos") }
        passar(900)
        assertTrue("só o alvo no filtro", existe("listas:poster:${alvo.id}") && !existe("listas:poster:${outros[0].id}"))

        // Segura OK no único pôster do filtro e remove pelo painel de ações.
        focar("listas:poster:${alvo.id}")
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        passar(750)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        regra.waitUntil(10_000) { existe("listas:janela:acoes:remover") }
        focar("listas:janela:acoes:remover")

        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        // Fade de saída (180 ms) e volta da grade: quadros manuais, como na TV.
        quadros(70)
        repeat(1) { regra.mainClock.advanceTimeBy(1); regra.waitForIdle() }
        regra.mainClock.autoAdvance = true
        passar(1500)
        regra.waitUntil(10_000) { existe("listas:poster:${outros[0].id}") }
        passar(1200)
        println("LISTAS foco=${tagsFocadas()} esperado=listas:poster:${outros[0].id}")
        assertEquals(
            "o foco deve ir ao primeiro pôster da grade que volta",
            listOf("listas:poster:${outros[0].id}"),
            tagsFocadas(),
        )
    }

    // ------------------------------------------------------------------ Listas: pedido de foco pendente não rouba o foco

    @Test
    fun listas_pedidoDeFocoPendenteNaoRoubaOFocoSeUsuarioMexeDuranteOFade() {
        val b = base()
        val catalogo = runBlocking { b.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        val outros = catalogo.take(8)
        val r = RepoFiltro(b, outros.toMutableList())
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:cartao:favs") }
        passar(900)
        focar("listas:cartao:favs")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:lista:titulo") }
        passar(900)
        val a = outros[0].id
        val bId = outros[1].id
        val cId = outros[2].id
        focar("listas:poster:$a")
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        passar(750)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        regra.waitUntil(10_000) { existe("listas:janela:acoes:remover") }
        focar("listas:janela:acoes:remover")

        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        // Aguarda a saída animada de 160 ms da janela de ações antes de navegar na grade.
        quadros(12)
        println("LISTAS_PENDENTE 12 quadros foco=${tagsFocadas()}")
        // Volta o foco para a grade e anda dois pôsteres antes de o fade de 180 ms terminar.
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        quadros(1)
        println("LISTAS_PENDENTE right1 foco=${tagsFocadas()}")
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        quadros(1)
        println("LISTAS_PENDENTE right2 foco=${tagsFocadas()}")
        quadros(40)
        regra.mainClock.autoAdvance = true
        passar(1200)
        regra.waitUntil(10_000) { !existe("listas:poster:$a") }
        val foco = tagsFocadas()
        println("LISTAS_PENDENTE depois do fade foco=$foco (A=$a B=$bId C=$cId)")
        assertEquals(
            "o usuário foi para C; o pedido pendente de B não pode roubar o foco",
            listOf("listas:poster:$cId"),
            foco,
        )
    }

    // ------------------------------------------------------------------ Listas: lista criada com adição falha não duplica

    @Test
    fun listas_listaCriadaComAdicaoQueFalhaNaoDuplicaNemDizQueNaoCriou() {
        val b = base()
        val criadas = mutableListOf<String>()
        var falharAdicao = true
        val avisos = mutableListOf<String>()
        val r = object : Repositorio by b {
            override suspend fun minhaLista(): List<Anime> = emptyList()
            override suspend fun crunchylistas(): List<Fileira> = criadas.map { Fileira(it, it, emptyList()) }
            override suspend fun criarLista(titulo: String): String { criadas += titulo; return titulo }
            override suspend fun adicionarNaLista(listaId: String, animeId: String) {
                if (falharAdicao) throw dev.krunchytv.tv.dados.ErroDados(dev.krunchytv.tv.dados.CodigoErro.FALHA_REDE)
            }
        }
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.PainelAdicionarALista(
                    repositorio = r, animeId = "113415", tituloAnime = "Teste", aoFechar = {}, aoMudou = {}, aoAviso = { avisos += it },
                )
            }
        }
        regra.waitUntil(10_000) { existe("listas:criar") }
        passar(900)
        fun criarComNome(nome: String) {
            focar("listas:criar")
            tecla(Key.DirectionCenter)
            nome.forEach { c ->
                regra.waitUntil(10_000) { existe("listas:nome:tecla:$c") }
                focar("listas:nome:tecla:$c")
                tecla(Key.DirectionCenter)
            }
            focar("listas:nome:concluir")
            tecla(Key.DirectionCenter)
            passar(1500)
        }
        criarComNome("abc")
        assertEquals("a lista foi criada uma vez", listOf("abc"), criadas)
        assertTrue("o aviso diz que a adição falhou, não que não criou: $avisos", avisos.last().contains("criada"))
        falharAdicao = false
        criarComNome("abc")
        assertEquals("tentar de novo reaproveita a lista criada", listOf("abc"), criadas)
    }

    // ------------------------------------------------------------------ Anime: OK numa temporada que ainda carrega

    private class RepoTemporadaLenta(
        val b: Repositorio,
        val portao: CompletableDeferred<Unit>,
        val totalT1: Int,
    ) : Repositorio by b {
        override suspend fun anime(id: String): Anime = b.anime(id).let { a ->
            if (id == "113415") a else a
        }

        override suspend fun temporadas(animeId: String): List<Temporada> {
            val modelo = b.temporadas(animeId)
            return listOf(Temporada(1, "Temporada 1", totalT1), Temporada(2, "Temporada 2", 4)).ifEmpty { modelo }
        }

        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
            val modelo = b.episodios(animeId).first()
            if (temporada == 2) portao.await()
            val total = if (temporada == 1) totalT1 else 4
            return (1..total).map { n ->
                modelo.copy(
                    id = "$animeId-t${temporada}e$n",
                    animeId = animeId,
                    temporada = temporada,
                    numero = n,
                    progressoSeg = 0,
                )
            }
        }
    }

    @Test
    fun anime_okEmTemporadaCarregandoFocaOPrimeiroEpisodioQuandoElaChega() {
        val portao = CompletableDeferred<Unit>()
        val r = RepoTemporadaLenta(base(), portao, totalT1 = 30)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        var passos = 0
        while (!existe("botao:principal") && passos++ < 200) quadros(1)
        assertTrue("abriu o anime", existe("botao:principal"))
        quadros(40)
        while (!tagsFocadas().contains("botao:principal") && passos++ < 400) quadros(1)
        assertTrue("foco inicial no principal: ${tagsFocadas()}", tagsFocadas().contains("botao:principal"))

        // Desce aos episódios (primeiro episódio da T1), sobe à aba ativa e anda para a T2.
        tecla(Key.DirectionDown)
        quadros(30)
        assertTrue("Baixo chegou à fileira: ${tagsFocadas()}", tagsFocadas().isNotEmpty())
        tecla(Key.DirectionUp)
        quadros(20)
        regra.waitUntil(5_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        quadros(10)
        assertTrue("foco na T2: ${tagsFocadas()}", tagsFocadas().contains("temporada:Temporada 2"))
        tecla(Key.DirectionCenter) // OK na temporada que ainda carrega
        quadros(10)
        assertTrue("a T2 ainda carrega: esqueleto", existe("anime:temporada:esqueleto"))

        // Os episódios chegam bem depois do OK; roda quadro a quadro como a TV.
        portao.complete(Unit)
        quadros(120)
        regra.mainClock.autoAdvance = true
        passar(1500)
        regra.waitUntil(10_000) { existe("ep:113415-t2e1") }
        println("ANIME foco=${tagsFocadas()} esperado=ep:113415-t2e1")
        assertEquals(
            "o foco deve ir ao 1º episódio da T2 quando ela chega",
            listOf("ep:113415-t2e1"),
            tagsFocadas(),
        )
    }

    // ------------------------------------------------------------------ Anime: pedido não atendido não rouba o foco depois

    private class RepoQuatroTemporadas(
        val b: Repositorio,
        val g3: CompletableDeferred<Unit>,
        val g4: CompletableDeferred<Unit>,
        val pediuG4: CompletableDeferred<Unit>,
        val carregouG3: CompletableDeferred<Unit>,
        val carregouG4: CompletableDeferred<Unit>,
    ) : Repositorio by b {
        override suspend fun temporadas(animeId: String): List<Temporada> = listOf(
            Temporada(1, "Temporada 1", 3), Temporada(2, "Temporada 2", 3),
            Temporada(3, "Temporada 3", 3), Temporada(4, "Temporada 4", 3),
        )

        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
            val modelo = b.episodios(animeId).first()
            when (temporada) {
                3 -> g3.await()
                4 -> { pediuG4.complete(Unit); g4.await() }
            }
            val episodiosNovos = (1..3).map { n ->
                modelo.copy(
                    id = "$animeId-t${temporada}e$n", animeId = animeId, temporada = temporada, numero = n, progressoSeg = 0,
                )
            }
            if (temporada == 3) carregouG3.complete(Unit)
            if (temporada == 4) carregouG4.complete(Unit)
            return episodiosNovos
        }

        override suspend fun episodios(animeId: String): List<Episodio> {
            // A tela nunca deve chamar a série inteira.
            throw AssertionError("não deveria ler a série inteira")
        }
    }

    @Test
    fun anime_okEmTemporadaCarregando_naoRoubaFocoDepoisQueUsuarioSaiuDaAba() {
        val g3 = CompletableDeferred<Unit>()
        val g4 = CompletableDeferred<Unit>()
        val pediuG4 = CompletableDeferred<Unit>()
        val carregouG3 = CompletableDeferred<Unit>()
        val carregouG4 = CompletableDeferred<Unit>()
        val r = RepoQuatroTemporadas(base(), g3, g4, pediuG4, carregouG3, carregouG4)
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        var passos = 0
        while (!existe("botao:principal") && passos++ < 200) quadros(1)
        assertTrue("abriu o anime", existe("botao:principal"))
        quadros(40)
        while (!tagsFocadas().contains("botao:principal") && passos++ < 400) quadros(1)
        // Desce aos episódios, sobe à aba da T1 e vai para a T3 (carregando).
        tecla(Key.DirectionDown)
        quadros(30)
        tecla(Key.DirectionUp)
        quadros(20)
        regra.waitUntil(5_000) { existe("temporada:Temporada 3") }
        focar("temporada:Temporada 3")
        quadros(10)
        tecla(Key.DirectionCenter) // OK na T3 que ainda carrega (pedido pendente = 3, focarAoChegar = true)
        quadros(5)
        // Usuário sai para a T2 (já carregada). O pedido da T3 fica pendente no código antigo.
        focar("temporada:Temporada 2")
        quadros(10)
        assertTrue("foco na T2: ${tagsFocadas()}", tagsFocadas().contains("temporada:Temporada 2"))
        // A T3 chega enquanto o foco está na T2.
        g3.complete(Unit)
        regra.waitUntil(5_000) { carregouG3.isCompleted }
        assertTrue("foco permanece na T2 quando T3 chega", tagsFocadas().contains("temporada:Temporada 2"))
        // Usuário volta o foco para a T3 (já carregada), sem OK; a T4 (vizinha, carregando) chega depois.
        focar("temporada:Temporada 3")
        quadros(10)
        assertTrue("foco na T3: ${tagsFocadas()}", tagsFocadas().contains("temporada:Temporada 3"))
        regra.waitUntil(5_000) { pediuG4.isCompleted }
        g4.complete(Unit)
        quadros(120)
        regra.mainClock.autoAdvance = true
        passar(1500)
        regra.waitUntil(10_000) { carregouG4.isCompleted }
        println("ANIME_PENDENTE foco=${tagsFocadas()}")
        assertEquals(
            "o pedido antigo (OK na T3) não pode roubar o foco para o episódio quando a T4 chega",
            listOf("temporada:Temporada 3"),
            tagsFocadas(),
        )
    }
}
