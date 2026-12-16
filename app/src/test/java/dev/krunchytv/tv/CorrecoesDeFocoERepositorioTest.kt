package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTextInput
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
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import dev.krunchytv.tv.ui.TelaMinhasListas
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Versão 0.9.10, revisão (até e94eb40). O ALTO: um LaunchedEffect que zerava a própria chave
 * antes de rolar e focar cancelava a si mesmo. Aqui o alvo só existe MAIS DE UM QUADRO depois do pedido,
 * que é o que a TV faz e o teste síncrono não fazia.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CorrecoesDeFocoERepositorioTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    @OptIn(DelicateCoilApi::class)
    @Before
    fun prepararCoil() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.limparTudo(contexto)
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(contexto).coroutineContext(Dispatchers.Unconfined).build())
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun restaurarCoil() = SingletonImageLoader.reset()

    private fun base(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun passar(ms: Long = 700L) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        passar()
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun focoAtual(): String = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        .fetchSemanticsNodes().joinToString { it.config.getOrNull(SemanticsProperties.TestTag) ?: "?" }

    // ------------------------------------------------------------------ ALTO 1: Listas, o último do filtro

    private class RepoFiltro(val b: RepositorioFalso, val lista: MutableList<Anime>) : Repositorio by b {
        override suspend fun minhaLista(): List<Anime> = emptyList()
        override suspend fun crunchylistas(): List<Fileira> = listOf(Fileira("favs", "Favoritos", lista.toList()))
        override suspend fun removerDaLista(listaId: String, animeId: String) { lista.removeAll { it.id == animeId } }
    }

    @Test
    fun removerOUltimoDoFiltroLevaOFocoAoPrimeiroPosterQuandoAGradeVolta() {
        val b = base()
        val catalogo = runBlocking { b.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        // Um anime com um gênero que nenhum dos outros três tem: filtrar por ele deixa só ele.
        val alvo = catalogo.first { a -> a.generos.any { g -> catalogo.filter { it.id != a.id }.take(12).none { g in it.generos } } }
        val genero = alvo.generos.first { g -> catalogo.filter { it.id != alvo.id }.take(12).none { g in it.generos } }
        val outros = catalogo.filter { it.id != alvo.id }.take(3)
        val r = RepoFiltro(b, (listOf(alvo) + outros).toMutableList())
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        regra.waitUntil(10_000) { existe("listas:cartao:favs") }
        passar()
        focar("listas:cartao:favs")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:lista:titulo") }
        passar()

        focar("listas:filtrar")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("listas:janela:filtrar:$genero") }
        focar("listas:janela:filtrar:$genero")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { !existe("listas:janela:filtrar:todos") }
        passar()
        assertTrue("só o alvo no filtro", existe("listas:poster:${alvo.id}") && !existe("listas:poster:${outros[0].id}"))

        // Segura OK no único pôster e remove: não há vizinho, então o foco tem de ir ao primeiro pôster da grade que volta.
        focar("listas:poster:${alvo.id}")
        regra.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        passar(750L)
        regra.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        passar()
        regra.waitUntil(10_000) { existe("listas:janela:acoes:remover") }
        focar("listas:janela:acoes:remover")
        tecla(Key.DirectionCenter)
        // Quadro a quadro: a grade só volta alguns quadros depois do fade.
        repeat(80) { passar(16L) }
        passar(1200L)
        regra.waitUntil(10_000) { existe("listas:poster:${outros[0].id}") }
        passar(1200L)
        assertTrue("o foco está num pôster da grade (está em [${focoAtual()}])", focoAtual().startsWith("listas:poster:"))
        regra.onNodeWithTag("listas:poster:${outros[0].id}").assertIsFocused()
    }

    // ------------------------------------------------------------------ ALTO 2: Anime, OK numa temporada que ainda carrega

    private class RepoTemporadaLenta(val b: Repositorio, val portao: CompletableDeferred<Unit>) : Repositorio by b {
        override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> {
            if (temporada == 2) portao.await()
            return b.episodios(animeId).filter { it.temporada == temporada }
        }
    }

    @Test
    fun okNaTemporadaQueCarregaFocaOPrimeiroEpisodioQuandoElaChega() {
        val portao = CompletableDeferred<Unit>()
        val r = RepoTemporadaLenta(base(), portao)
        regra.setContent {
            KrunchyTVTheme { TelaAnime(repositorio = r, animeId = "113415", aoAbrirPlayer = { _, _ -> }) }
        }
        regra.waitUntil(10_000) { existe("botao:principal") }
        passar(1200L)
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(10_000) { existe("temporada:Temporada 2") }
        focar("temporada:Temporada 2")
        tecla(Key.DirectionCenter) // OK numa temporada que ainda não chegou
        assertTrue("a T2 ainda carrega: esqueleto", existe("anime:temporada:esqueleto"))
        // Os episódios chegam só agora, bem depois do OK.
        portao.complete(Unit)
        repeat(30) { passar(16L) }
        regra.waitUntil(10_000) { existe("ep:113415-t2e1") }
        passar(1500L)
        assertTrue("o foco foi ao 1º episódio da T2 (está em [${focoAtual()}])", focoAtual() == "ep:113415-t2e1")
    }

    // ------------------------------------------------------------------ MÉDIO 1: áudio manual e perfil

    @Test
    fun audioManualNaoVazaParaOutroPerfilESomeNaTrocaDePerfilOuNaSaida() {
        dev.krunchytv.tv.ui.AudioManualPorSerie.limpar()
        dev.krunchytv.tv.ui.AudioManualPorSerie.gravar("perfilA", "serie-x", "ja-JP")
        org.junit.Assert.assertEquals("ja-JP", dev.krunchytv.tv.ui.AudioManualPorSerie.ler("perfilA", "serie-x"))
        org.junit.Assert.assertNull("outro perfil, mesma série: nada", dev.krunchytv.tv.ui.AudioManualPorSerie.ler("perfilB", "serie-x"))
        dev.krunchytv.tv.ui.CacheTelas.limpar() // é o que a troca de perfil e a saída da conta chamam
        org.junit.Assert.assertNull("depois da troca/saída nada sobra", dev.krunchytv.tv.ui.AudioManualPorSerie.ler("perfilA", "serie-x"))
    }

    // ------------------------------------------------------------------ MÉDIO 2: Assistir no destaque não lê a série inteira

    @Test
    fun assistirNoDestaqueSemRetomadaNaoLeASerieInteira() {
        val b = base()
        val inteiras = mutableListOf<String>()
        val abriu = mutableListOf<Pair<String, String>>()
        val r = object : Repositorio by b {
            override suspend fun continuar() = emptyList<dev.krunchytv.tv.dados.Continuar>()
            override suspend fun episodios(animeId: String): List<Episodio> { inteiras += animeId; return b.episodios(animeId) }
        }
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.TelaInicio(
                    repositorio = r, abaAtiva = dev.krunchytv.tv.ui.Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {},
                    aoAbrirGenero = {}, aoAbrirPlayer = { a, e -> abriu += a to e },
                )
            }
        }
        regra.waitUntil(10_000) { existe("destaque:principal") }
        passar(1200L)
        focar("destaque:principal")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { abriu.isNotEmpty() }
        org.junit.Assert.assertTrue("não leu a série inteira: $inteiras", inteiras.isEmpty())
        val (anime, ep) = abriu.single()
        val esperado = runBlocking { b.temporadas(anime).minBy { it.numero }.let { t -> b.episodiosDaTemporada(anime, t.numero).minBy { it.numero }.id } }
        org.junit.Assert.assertEquals("o 1º episódio da 1ª temporada", esperado, ep)
    }

    // ------------------------------------------------------------------ MÉDIO 3: Busca, voltar de um anime aberto por Personagem

    @Test
    fun voltarDeUmAnimeAbertoPorPersonagemDevolveAListaSemChamadaNova() {
        val b = base()
        var chamadas = 0
        val r = object : Repositorio by b {
            override suspend fun buscarNoAniList(texto: String, tipo: dev.krunchytv.tv.dados.TipoBuscaAniList): List<dev.krunchytv.tv.dados.ResultadoAniList> {
                chamadas++
                return listOf(dev.krunchytv.tv.dados.ResultadoAniList("Monkey D. Luffy", null, listOf(dev.krunchytv.tv.dados.AnimeLigado("One Piece", 1999, "GRMG8ZQZR"))))
            }
        }
        var mostrar by androidx.compose.runtime.mutableStateOf(true)
        val abertos = mutableListOf<String>()
        regra.setContent {
            val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            KrunchyTVTheme {
                if (mostrar) holder.SaveableStateProvider("buscar") {
                    dev.krunchytv.tv.ui.TelaBuscar(
                        repositorio = r, abaAtiva = dev.krunchytv.tv.ui.Aba.Buscar, aoEscolherAba = {},
                        aoAbrirAnime = { abertos += it; mostrar = false }, aoAbrirGenero = {},
                    )
                }
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("luffy")
        passar(1200L)
        regra.waitUntil(10_000) { existe("buscar:cat:Personagens") }
        focar("buscar:cat:Personagens")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("buscar:anilist:botao") }
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("bal:0") }
        focar("bal:0")
        tecla(Key.DirectionCenter) // abre o anime: a tela sai
        org.junit.Assert.assertEquals(listOf("GRMG8ZQZR"), abertos)
        regra.runOnUiThread { mostrar = true } // Voltar
        passar(1200L)
        regra.waitUntil(10_000) { existe("bal:0") }
        org.junit.Assert.assertEquals("nenhuma chamada nova ao voltar", 1, chamadas)
        org.junit.Assert.assertTrue("a lista voltou sem novo toque", existe("bal:0") && !existe("buscar:anilist:botao"))
    }

    // ------------------------------------------------------------------ BAIXO 4: lista criada, adição falhou

    @Test
    fun listaCriadaComAdicaoQueFalhaNaoDuplicaNemDizQueNaoCriou() {
        val b = base()
        val criadas = mutableListOf<String>()
        var falharAdicao = true
        val avisos = mutableListOf<String>()
        val r = object : Repositorio by b {
            override suspend fun minhaLista(): List<dev.krunchytv.tv.dados.Anime> = emptyList()
            override suspend fun crunchylistas() = criadas.map { Fileira(it, it, emptyList()) }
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
        passar(900L)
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
            passar(1500L)
        }
        criarComNome("abc")
        org.junit.Assert.assertEquals("a lista foi criada uma vez", listOf("abc"), criadas)
        org.junit.Assert.assertTrue("o aviso diz que a adição falhou, não que não criou: $avisos", avisos.last().contains("criada"))
        falharAdicao = false
        criarComNome("abc")
        org.junit.Assert.assertEquals("tentar de novo reaproveita a lista criada", listOf("abc"), criadas)
    }
}
