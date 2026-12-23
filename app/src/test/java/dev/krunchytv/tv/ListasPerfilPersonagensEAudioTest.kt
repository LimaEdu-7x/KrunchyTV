package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.AnimeLigado
import dev.krunchytv.tv.dados.ResultadoAniList
import dev.krunchytv.tv.dados.StreamReproducao
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.dados.VersaoAudio
import dev.krunchytv.tv.ui.AudioManualPorSerie
import dev.krunchytv.tv.ui.versaoDoAudioManual
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.TelaBuscar
import dev.krunchytv.tv.ui.TelaMinhasListas
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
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
 * Versão 0.9.10, leva 2b, item 00: abrir um anime a partir de uma lista e voltar devolve a
 * mesma lista, a mesma ordem, o mesmo filtro e o mesmo pôster focado (ou o vizinho, se saiu).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class ListasPerfilPersonagensEAudioTest {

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

    private class RepoComListas(val base: RepositorioFalso, catalogo: List<Anime>) : Repositorio by base {
        val minha = catalogo.take(3).toMutableList()
        val favoritos = catalogo.drop(3).take(14).toMutableList()
        override suspend fun minhaLista(): List<Anime> = minha.toList()
        override suspend fun crunchylistas(): List<Fileira> = listOf(Fileira("favs", "Favoritos", favoritos.toList()))
    }

    private fun repo(): RepoComListas {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val catalogo = runBlocking { base.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        assertTrue(catalogo.size >= 18)
        return RepoComListas(base, catalogo)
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
    private fun esperar(tag: String) = regra.waitUntil(10_000) { existe(tag) }

    private fun focar(tag: String) {
        regra.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        passar()
    }

    private fun focoAtual(): String = regra.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        .fetchSemanticsNodes().joinToString { it.config.getOrNull(SemanticsProperties.TestTag) ?: "?" }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        passar(1200L)
    }

    /** Minha área > Minhas listas > Favoritos, com a lista na tela. */
    private fun abrirFavoritos(r: Repositorio) {
        regra.setContent { KrunchyTVTheme { App(repositorio = r, aoSair = {}) } }
        regra.waitForIdle()
        regra.onNodeWithTag("destaque:principal").performKeyInput { pressKey(Key.DirectionLeft) }
        regra.waitForIdle()
        focar("menu:MinhaArea")
        regra.onNodeWithTag("menu:MinhaArea").performKeyInput { pressKey(Key.DirectionCenter) }
        passar()
        regra.waitUntil(10_000) { existe("menu:pilula") || existe("minhaArea:secao:0") || regra.descerAteExistir("acao:minhaArea:acoes:listas", 1) }
        assertTrue(regra.descerAteFocar("acao:minhaArea:acoes:listas", maxPassos = 40))
        tecla(Key.DirectionCenter)
        esperar("listas:cartao:favs")
        focar("listas:cartao:favs")
        tecla(Key.DirectionCenter)
        esperar("listas:lista:titulo")
        esperar("listas:poster:${r.let { (it as RepoComListas).favoritos.first().id }}")
    }

    @Test
    fun voltarDeUmAnimeDaListaDevolveMesmaListaOrdemEPosterFocado() {
        val r = repo()
        abrirFavoritos(r)
        // Ordem A-Z e um pôster no meio da grade (2ª linha, 3ª coluna).
        focar("listas:ordenar")
        tecla(Key.DirectionCenter)
        esperar("listas:janela:ordenar:Titulo")
        focar("listas:janela:ordenar:Titulo")
        tecla(Key.DirectionCenter)
        val ordenados = r.favoritos.sortedBy { it.titulo.lowercase() }
        focar("listas:poster:${ordenados.first().id}")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionRight, 2)
        val alvo = focoAtual()
        assertTrue("um pôster focado: $alvo", alvo.startsWith("listas:poster:"))

        tecla(Key.DirectionCenter) // abre o anime
        assertTrue("saiu da lista", !existe("listas:lista:titulo"))
        voltar()

        esperar("listas:lista:titulo")
        assertEquals("mesma lista", "Favoritos", textoDe("listas:lista:titulo"))
        regra.waitUntil(5_000) { focoAtual() == alvo }
        assertEquals("mesmo pôster focado", alvo, focoAtual())
        regra.onNodeWithText("Ordenar: A-Z").assertExists()
    }

    @Test
    fun animeRemovidoNoCaminhoDevolveOFocoAoVizinho() {
        val r = repo()
        abrirFavoritos(r)
        val alvo = r.favoritos[1]
        focar("listas:poster:${alvo.id}")
        tecla(Key.DirectionCenter)
        // Sai da lista pelo caminho: o anime some dela enquanto o usuário está na página.
        r.favoritos.remove(alvo)
        voltar()

        esperar("listas:lista:titulo")
        regra.waitUntil(5_000) { focoAtual().startsWith("listas:poster:") }
        assertEquals("o vizinho no mesmo lugar", "listas:poster:${r.favoritos[1].id}", focoAtual())
    }

    // ------------------------------------------------------------------ item 6: e-mail da conta

    private fun abrirPerfilEConta(email: String?) {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val r = object : Repositorio by base {
            override suspend fun emailMascarado(): String? = email
        }
        regra.setContent {
            KrunchyTVTheme {
                TelaAjustes(aoEscolherAba = {}, secaoInicial = SecaoAjustes.PerfilEConta, repositorio = r)
            }
        }
        passar(1200L)
    }

    @Test
    fun perfilEContaMostraOEmailMascarado() {
        abrirPerfilEConta("fu•••@exemplo.com")
        esperar("ajustes:perfil:conta:email")
        assertEquals("fu•••@exemplo.com", textoDe("ajustes:perfil:conta:email"))
    }

    @Test
    fun perfilEContaSemEmailNaoMostraNada() {
        abrirPerfilEConta(null)
        esperar("ajustes:perfil:conta")
        assertTrue(!existe("ajustes:perfil:conta:email"))
    }

    // ------------------------------------------------------------------ item 5: AniList só no clique

    private class RepoAniList(val base: RepositorioFalso, val resposta: () -> List<ResultadoAniList>) : Repositorio by base {
        var chamadas = 0
        var ultimoTipo: TipoBuscaAniList? = null
        override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList): List<ResultadoAniList> {
            chamadas++
            ultimoTipo = tipo
            return resposta()
        }
    }

    private fun abrirBuscaPersonagens(r: Repositorio, aberto: MutableList<String>) {
        regra.setContent {
            KrunchyTVTheme {
                TelaBuscar(
                    repositorio = r, abaAtiva = Aba.Buscar, aoEscolherAba = {},
                    aoAbrirAnime = { aberto += it }, aoAbrirGenero = {},
                )
            }
        }
        regra.waitForIdle()
        regra.onNodeWithTag("buscar:campo").performTextInput("luffy")
        passar(1200L)
        esperar("buscar:cat:Personagens")
        focar("buscar:cat:Personagens")
        tecla(Key.DirectionCenter)
        esperar("buscar:anilist:botao")
    }

    private fun repoAniList(resposta: () -> List<ResultadoAniList>): RepoAniList {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepoAniList(RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }, resposta)
    }

    @Test
    fun personagensNadaEConsultadoAteApertarOBotao() {
        val r = repoAniList {
            listOf(
                ResultadoAniList("Monkey D. Luffy", "https://s4.anilist.co/a.png", listOf(AnimeLigado("One Piece", 1999, "GRMG8ZQZR"))),
                ResultadoAniList("Luffy Sem Id", null, listOf(AnimeLigado("Obra Fora do Catálogo", 2010, null))),
            )
        }
        val aberto = mutableListOf<String>()
        abrirBuscaPersonagens(r, aberto)
        assertEquals("nada consultado antes do clique", 0, r.chamadas)
        capturar("c5_anilist_botao")
        assertTrue(existe("buscar:anilist:origem"))
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        regra.waitUntil(5_000) { r.chamadas == 1 }
        esperar("bal:0")
        assertEquals(TipoBuscaAniList.PERSONAGEM, r.ultimoTipo)
        regra.onNodeWithText("Monkey D. Luffy").assertExists()
        capturar("c5_anilist_resultados")
        // O que tem animeId abre; o que não tem não abre nada.
        focar("bal:1")
        tecla(Key.DirectionCenter)
        assertTrue("sem animeId não abre", aberto.isEmpty())
        focar("bal:0")
        tecla(Key.DirectionCenter)
        assertEquals(listOf("GRMG8ZQZR"), aberto)
    }

    @Test
    fun personagensMostraAMensagemDoErroETentaDeNovo() {
        var falhar = true
        val r = repoAniList {
            if (falhar) throw ErroDados(CodigoErro.LIMITE)
            emptyList()
        }
        abrirBuscaPersonagens(r, mutableListOf())
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("buscar:anilist:erro")
        capturar("c5_anilist_erro")
        assertEquals(CodigoErro.LIMITE.mensagem, textoDe("buscar:anilist:erro"))
        falhar = false
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("buscar:anilist:vazio")
        assertEquals(2, r.chamadas)
    }

    // Purin: o anime não existe na Crunchyroll (animeId null). OK avisa, o foco fica no cartão e nada abre.
    @Test
    fun personagemSemAnimeNaCrunchyrollAvisaENaoAbreNada() {
        val r = repoAniList { listOf(ResultadoAniList("Purin", null, listOf(AnimeLigado("Pokémon", 1997, null)))) }
        val aberto = mutableListOf<String>()
        abrirBuscaPersonagens(r, aberto)
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("bal:0")
        assertTrue("sem aviso antes do OK", !existe("aviso:toast"))
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("aviso:toast")
        regra.onNodeWithText("Não encontrado na Crunchyroll").assertExists()
        assertEquals("foco segue no cartão", "bal:0", focoAtual())
        assertTrue("não abre outro anime", aberto.isEmpty())
        passar(3000L)
        assertTrue("o aviso some sozinho", !existe("aviso:toast"))
    }

    // Procura demorada: o painel indica que está carregando e não há aviso de "não encontrado".
    @Test
    fun personagemComProcuraDemoradaMostraCarregandoSemAviso() {
        val espera = kotlinx.coroutines.CompletableDeferred<Unit>()
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val r = object : Repositorio by base {
            override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList): List<ResultadoAniList> {
                espera.await()
                return listOf(ResultadoAniList("Purin", null, listOf(AnimeLigado("Pokémon", 1997, null))))
            }
        }
        abrirBuscaPersonagens(r, mutableListOf())
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("buscar:anilist:carregando")
        assertTrue(!existe("aviso:toast"))
        espera.complete(Unit)
        esperar("bal:0")
        assertTrue(!existe("buscar:anilist:carregando"))
    }

    // Falha de rede é o erro normal do painel, não o aviso de "não encontrado".
    @Test
    fun personagemComFalhaDeRedeMostraOErroNormalENaoOAviso() {
        val r = repoAniList { throw ErroDados(CodigoErro.ANILIST_INDISPONIVEL) }
        abrirBuscaPersonagens(r, mutableListOf())
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("buscar:anilist:erro")
        assertEquals(CodigoErro.ANILIST_INDISPONIVEL.mensagem, textoDe("buscar:anilist:erro"))
        assertTrue(!existe("aviso:toast"))
        regra.onNodeWithText("Não encontrado na Crunchyroll").assertDoesNotExist()
    }

    // Cartão cuja obra ficou fora do teto de procuras (procurado = false): o OK procura só ela, na hora.
    private class RepoProcura(
        val base: RepositorioFalso,
        val procurar: suspend (AnimeLigado) -> AnimeLigado,
    ) : Repositorio by base {
        var chamadas = 0
        override suspend fun buscarNoAniList(texto: String, tipo: TipoBuscaAniList) = listOf(
            ResultadoAniList("Personagem A", null, listOf(AnimeLigado("Obra 13", 2020, null, procurado = false))),
            ResultadoAniList("Personagem B", null, listOf(AnimeLigado("Obra B", 2020, null))),
        )
        override suspend fun procurarObraAniList(obra: AnimeLigado): AnimeLigado {
            chamadas++
            return procurar(obra)
        }
    }

    private fun repoProcura(procurar: suspend (AnimeLigado) -> AnimeLigado): RepoProcura {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepoProcura(RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }, procurar)
    }

    private fun abrirResultadosProcura(r: Repositorio, aberto: MutableList<String>) {
        abrirBuscaPersonagens(r, aberto)
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("bal:0")
    }

    @Test
    fun obraForaDoTetoQueExisteEProcuradaNoOkECartaoCarregaEDepoisAbre() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val r = repoProcura { gate.await(); it.copy(animeId = "CR13", procurado = true) }
        val aberto = mutableListOf<String>()
        abrirResultadosProcura(r, aberto)
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("bal:0:procurando")
        assertEquals("foco segue no cartão", "bal:0", focoAtual())
        assertTrue(aberto.isEmpty() && !existe("aviso:toast"))
        gate.complete(Unit)
        regra.waitUntil(5_000) { aberto.isNotEmpty() }
        assertEquals(listOf("CR13"), aberto)
        assertTrue(!existe("bal:0:procurando"))
    }

    @Test
    fun obraForaDoTetoQueNaoExisteAvisaENaoProcuraDeNovo() {
        val r = repoProcura { it.copy(procurado = true) }
        val aberto = mutableListOf<String>()
        abrirResultadosProcura(r, aberto)
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("aviso:toast")
        regra.onNodeWithText("Não encontrado na Crunchyroll").assertExists()
        assertEquals("bal:0", focoAtual())
        assertTrue(aberto.isEmpty())
        passar(3000L)
        tecla(Key.DirectionCenter)
        esperar("aviso:toast")
        assertEquals("já procurado: nada é pedido de novo", 1, r.chamadas)
    }

    @Test
    fun procuraComLimite429MostraOErroNormalENovoOkTentaDeNovo() {
        var falhar = true
        val r = repoProcura {
            if (falhar) throw ErroDados(CodigoErro.LIMITE, null, 429)
            it.copy(animeId = "CR13", procurado = true)
        }
        val aberto = mutableListOf<String>()
        abrirResultadosProcura(r, aberto)
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("aviso:toast")
        regra.onNodeWithText(CodigoErro.LIMITE.mensagem).assertExists()
        regra.onNodeWithText("Não encontrado na Crunchyroll").assertDoesNotExist()
        assertTrue(aberto.isEmpty() && !existe("bal:0:procurando"))
        falhar = false
        passar(3000L)
        tecla(Key.DirectionCenter)
        regra.waitUntil(5_000) { aberto.isNotEmpty() }
        assertEquals(listOf("CR13"), aberto)
        assertEquals(2, r.chamadas)
    }

    @Test
    fun okDuploNaProcuraNaoDuplicaOPedido() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val r = repoProcura { gate.await(); it.copy(animeId = "CR13", procurado = true) }
        val aberto = mutableListOf<String>()
        abrirResultadosProcura(r, aberto)
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("bal:0:procurando")
        tecla(Key.DirectionCenter)
        tecla(Key.DirectionCenter)
        assertEquals(1, r.chamadas)
        gate.complete(Unit)
        regra.waitUntil(5_000) { aberto.isNotEmpty() }
        assertEquals(listOf("CR13"), aberto)
    }

    @Test
    fun sairDoCartaoDuranteAProcuraNaoAbreNadaSozinho() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val r = repoProcura { gate.await(); it.copy(animeId = "CR13", procurado = true) }
        val aberto = mutableListOf<String>()
        abrirResultadosProcura(r, aberto)
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("bal:0:procurando")
        focar("bal:1")
        gate.complete(Unit)
        passar(1500L)
        assertTrue("nada abre e nada é avisado", aberto.isEmpty() && !existe("aviso:toast"))
        assertEquals("bal:1", focoAtual())
        // A procura ficou guardada: voltar ao cartão e dar OK abre direto, sem novo pedido.
        focar("bal:0")
        tecla(Key.DirectionCenter)
        assertEquals(listOf("CR13"), aberto)
        assertEquals(1, r.chamadas)
    }

    // ------------------------------------------------------------------ item 4: áudio manual por série

    private fun streamCom(vararg idiomas: String) = StreamReproducao(
        episodioId = "ep", urlManifesto = "https://x", renovarSeg = 60, legendas = emptyList(), audios = idiomas.toList(),
        versoesAudio = idiomas.mapIndexed { i, l -> VersaoAudio("guid-$l", l, l, emUso = i == 0) },
    )

    @Test
    fun audioManualFicaPorSerieEEscolheAVersaoDoIdioma() {
        AudioManualPorSerie.limpar()
        assertEquals(null, AudioManualPorSerie.ler("p1", "serie-a"))
        AudioManualPorSerie.gravar("p1", "serie-a", "ja-JP")
        assertEquals("ja-JP", AudioManualPorSerie.ler("p1", "serie-a"))
        assertEquals("outra série não muda", null, AudioManualPorSerie.ler("p1", "serie-b"))
        assertEquals("guid-ja-JP", versaoDoAudioManual(streamCom("pt-BR", "ja-JP"), "ja-JP")?.episodioId)
        assertEquals("episódio sem esse áudio: null (usa o padrão e avisa)", null, versaoDoAudioManual(streamCom("pt-BR"), "ja-JP"))
        AudioManualPorSerie.limpar()
    }

    // ------------------------------------------------------------------ item 2: selo Completo / Em dia

    @Test
    fun seloAparecePeloVistoEsoQuandoOCartaoAparece() {
        val r = repo()
        val pedidos = mutableListOf<String>()
        val completo = r.favoritos[0].id
        val emDia = r.favoritos[1].id
        val consulta: suspend (String) -> dev.krunchytv.tv.dados.Visto? = { id ->
            pedidos += id
            when (id) {
                completo -> dev.krunchytv.tv.dados.Visto.COMPLETO
                emDia -> dev.krunchytv.tv.dados.Visto.EM_DIA
                else -> null
            }
        }
        regra.setContent {
            KrunchyTVTheme {
                androidx.compose.runtime.CompositionLocalProvider(dev.krunchytv.tv.ui.LocalConsultaVisto provides consulta) {
                    TelaMinhasListas(repositorio = r, aoFechar = {})
                }
            }
        }
        passar(1200L)
        esperar("listas:cartao:favs")
        assertTrue("o hub não pede selo: não tem cartão de anime", pedidos.isEmpty())
        focar("listas:cartao:favs")
        tecla(Key.DirectionCenter)
        esperar("listas:lista:titulo")
        regra.waitUntil(5_000) { existe("selo:completo") && existe("selo:emdia") }
        assertEquals("um Completo e um Em dia; null não mostra nada", 1, regra.onAllNodesWithTag("selo:completo").fetchSemanticsNodes().size)
        assertEquals(1, regra.onAllNodesWithTag("selo:emdia").fetchSemanticsNodes().size)
        assertTrue("só pediu os cartões que apareceram", pedidos.size <= 14 && pedidos.contains(completo))
        capturar("c2_selo_lista")
    }

    // ------------------------------------------------------------------ item 3: arte sem logo e 404

    private fun montarArte(url: String, reserva: String?) {
        regra.setContent {
            KrunchyTVTheme {
                dev.krunchytv.tv.ui.ArteDestaque(
                    url = url, urlProximo = null, altura = 540.dp, urlReserva = reserva,
                )
            }
        }
    }

    private fun arteExibida(): String? = regra.onAllNodesWithTag("destaque:arte").fetchSemanticsNodes().firstOrNull()
        ?.config?.getOrNull(dev.krunchytv.tv.ui.ChaveArteDestaque)

    @Test
    fun arteSemLogo404CaiNaArteAtualEArteBoaFicaComoEsta() {
        val r = repo()
        val atual = runBlocking { r.base.fileirasInicio() }.first().animes.first().paisagem
        val boaSemLogo = runBlocking { r.base.fileirasInicio() }.first().animes[1].paisagem
        montarArte("file:///android_asset/img/nao_existe_sem_logo.jpg", atual)
        regra.waitUntil(8_000) { arteExibida() == atual }
        assertEquals("404: usa a arte atual", atual, arteExibida())
    }

    @Test
    fun arteSemLogoValidaEExibidaSemCairNaReserva() {
        val r = repo()
        val animes = runBlocking { r.base.fileirasInicio() }.first().animes
        val semLogo = animes[1].paisagem
        montarArte(semLogo, animes.first().paisagem)
        regra.waitUntil(8_000) { arteExibida() == semLogo }
        assertEquals(semLogo, arteExibida())
    }

    private fun capturar(nome: String) {
        Thread.sleep(600)
        passar()
        val pasta = java.io.File("../capturas/leva-b").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun textoDe(tag: String): String =
        regra.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }.orEmpty()

    // Personagem sem nenhuma obra ligada: nada foi procurado, então a mensagem não pode dizer "não encontrado".
    @Test
    fun personagemSemObraLigadaAvisaQueNaoHaAnimeLigadoENaoProcuraNada() {
        val r = repoAniList { listOf(ResultadoAniList("Sem Obras", null, emptyList())) }
        val aberto = mutableListOf<String>()
        abrirBuscaPersonagens(r, aberto)
        focar("buscar:anilist:botao")
        tecla(Key.DirectionCenter)
        esperar("bal:0")
        focar("bal:0")
        tecla(Key.DirectionCenter)
        esperar("aviso:toast")
        regra.onNodeWithText("Nenhum anime ligado a este personagem").assertExists()
        regra.onNodeWithText("Não encontrado na Crunchyroll").assertDoesNotExist()
        assertTrue(aberto.isEmpty())
        assertEquals("bal:0", focoAtual())
    }
}
