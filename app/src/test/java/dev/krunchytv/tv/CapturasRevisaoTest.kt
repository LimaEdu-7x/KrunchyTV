package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isFocused
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.Visto
import dev.krunchytv.tv.ui.ChaveArteDestaque
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TelaAnime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.ui.Aba
import dev.krunchytv.tv.ui.CategoriaAvatares
import dev.krunchytv.tv.ui.CategoriaFundos
import dev.krunchytv.tv.ui.LocalReduzirMovimento
import dev.krunchytv.tv.ui.PainelAdicionarALista
import dev.krunchytv.tv.ui.PerfisGerenciamento
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.SecaoAjustes
import dev.krunchytv.tv.ui.TelaAjustes
import dev.krunchytv.tv.ui.TelaEscolherPerfil
import dev.krunchytv.tv.ui.TelaInicio
import dev.krunchytv.tv.ui.TelaMinhaArea
import dev.krunchytv.tv.ui.TelaMinhasListas
import dev.krunchytv.tv.ui.TelaPlayer
import androidx.compose.runtime.CompositionLocalProvider

/** Versão 0.9.10, capturas "d": olhar tudo que foi pedido e ninguém viu. Só gera imagens em ../capturas/revisao-d. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class CapturasRevisaoTest {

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

    private fun capturar(nome: String) {
        Thread.sleep(600)
        passar()
        val pasta = java.io.File("../capturas/revisao-d").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun arteExibida(): String =
        regra.onAllNodesWithTag("destaque:arte").fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(ChaveArteDestaque).orEmpty()

    // ------------------------------------------------------------------ 1. Início: arte sem logo + título em texto

    /** Repositório cujo destaque (1º do Continuar) é o anime [id] com a arte sem logo [semLogo]. */
    private fun repoDestaque(id: String, semLogo: (Anime) -> String?): Pair<Repositorio, Anime> {
        val b = base()
        val todos = runBlocking { b.continuar() }
        val alvo = runBlocking { b.anime(id) }
        val episodio = (todos.firstOrNull { it.anime.id == id } ?: todos.first()).episodio
        val anime = alvo.copy(arteSemLogo = semLogo(alvo))
        val r = object : Repositorio by b {
            override suspend fun continuar(): List<Continuar> =
                listOf(Continuar(anime, episodio.copy(animeId = id))) + todos.filter { it.anime.id != id }
            override suspend fun anime(id: String): Anime = if (id == anime.id) anime else b.anime(id)
        }
        return r to anime
    }

    private fun abrirInicio(r: Repositorio, esperada: String) {
        regra.setContent { KrunchyTVTheme { App(repositorio = r, aoSair = {}) } }
        regra.waitForIdle()
        regra.waitUntil(8_000) { existe("destaque:principal") }
        regra.waitUntil(8_000) { arteExibida() == esperada }
        regra.waitForIdle()
    }

    @Test
    fun a1_inicioTituloCurto() {
        val (r, a) = repoDestaque("269") { it.paisagem }
        abrirInicio(r, a.arteSemLogo!!)
        capturar("a1_inicio_titulo_curto")
    }

    @Test
    fun a2_inicioTituloLongoDuasLinhas() {
        val (r, a) = repoDestaque("156415") { it.paisagem }
        abrirInicio(r, a.arteSemLogo!!)
        capturar("a2_inicio_titulo_longo")
    }

    @Test
    fun a3_inicioArteClara() {
        val b = base()
        val frieren = runBlocking { b.continuar() }.first { "Frieren" in it.anime.titulo }
        val clara = frieren.episodio.miniatura
        val (r, _) = repoDestaque(frieren.anime.id) { clara }
        abrirInicio(r, clara)
        capturar("a3_inicio_arte_clara")
    }

    @Test
    fun a4_inicioQuedaParaArteAtual404() {
        val (r, a) = repoDestaque("21") { "file:///android_asset/img/paisagem/nao_existe_sem_logo.webp" }
        abrirInicio(r, a.paisagem)
        capturar("a4_inicio_404_arte_atual")
    }

    // ------------------------------------------------------------------ 2. Cabeçalho da página do anime, com selo

    private fun repoAnime(id: String, semLogo: (Anime) -> String?, visto: Visto? = Visto.COMPLETO): Repositorio {
        val b = base()
        return object : Repositorio by b {
            override suspend fun anime(id: String): Anime = b.anime(id).copy(arteSemLogo = semLogo(b.anime(id)), visto = visto)
            override suspend fun visto(animeId: String): Visto? = visto
        }
    }

    private fun abrirAnime(r: Repositorio, id: String) {
        regra.setContent { KrunchyTVTheme { TelaAnime(repositorio = r, animeId = id, aoAbrirPlayer = { _, _ -> }) } }
        regra.waitUntil(8_000) { existe("botao:principal") }
        regra.waitForIdle()
        passar(1200L)
    }

    @Test
    fun b1_animeTituloCurto() {
        abrirAnime(repoAnime("269", { it.paisagem }), "269")
        capturar("b1_anime_titulo_curto_selo")
    }

    @Test
    fun b2_animeTituloLongo() {
        abrirAnime(repoAnime("156415", { it.paisagem }, Visto.EM_DIA), "156415")
        capturar("b2_anime_titulo_longo_selo")
    }

    @Test
    fun b3_animeArteClara() {
        val b = base()
        val clara = runBlocking { b.episodios("154587") }.first().miniatura
        abrirAnime(repoAnime("154587", { clara }), "154587")
        capturar("b3_anime_arte_clara")
    }

    @Test
    fun b4_anime404() {
        abrirAnime(repoAnime("21", { "file:///android_asset/img/paisagem/nao_existe_sem_logo.webp" }), "21")
        capturar("b4_anime_404_arte_atual")
    }

    // ------------------------------------------------------------------ 3. Série longa: 20 temporadas

    private fun repoLonga(): Repositorio {
        val b = base()
        val eps = (1..20).flatMap { t ->
            (1..3).map { n ->
                Episodio(
                    id = "21-t${t}e$n", animeId = "21", temporada = t, numero = n,
                    titulo = "Episódio $n da temporada $t", duracaoSeg = 1400,
                    miniatura = "file:///android_asset/img/paisagem/21.webp",
                )
            }
        }
        return object : Repositorio by b {
            override suspend fun episodios(animeId: String): List<Episodio> = if (animeId == "21") eps else b.episodios(animeId)
            // A delegação manda os métodos com corpo padrão para o falso: as duas leituras por temporada saem das 20.
            override suspend fun temporadas(animeId: String) =
                if (animeId == "21") (1..20).map { dev.krunchytv.tv.dados.Temporada(it, "Temporada $it", 3) } else b.temporadas(animeId)
            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int) =
                if (animeId == "21") eps.filter { it.temporada == temporada } else b.episodiosDaTemporada(animeId, temporada)
        }
    }

    private fun abrirLonga() {
        abrirAnime(repoLonga(), "21")
        // As abas ficam na faixa de episódios: desce e sobe, como o usuário, até a barra existir.
        tecla(Key.DirectionDown)
        tecla(Key.DirectionUp)
        regra.waitUntil(8_000) { existe("temporada:Temporada 1") }
        focar("temporada:Temporada 1")
    }

    @Test
    fun c1_temporadasComeco() {
        abrirLonga()
        capturar("c1_temporadas_comeco")
    }

    @Test
    fun c2_temporadasMeio() {
        abrirLonga()
        tecla(Key.DirectionRight, 10)
        capturar("c2_temporadas_meio")
    }

    @Test
    fun c3_temporadasFim() {
        abrirLonga()
        tecla(Key.DirectionRight, 19)
        capturar("c3_temporadas_fim")
    }

    // ------------------------------------------------------------------ 4. Perfil e conta, Ajustes, Sobre

    private fun abrirAjustes(secao: SecaoAjustes?, email: String? = null) {
        val b = base()
        val r = object : Repositorio by b { override suspend fun emailMascarado(): String? = email }
        regra.setContent { KrunchyTVTheme { TelaAjustes(aoEscolherAba = {}, secaoInicial = secao, repositorio = r) } }
        passar(1200L)
    }

    @Test
    fun d1_perfilEmailMascarado() {
        abrirAjustes(SecaoAjustes.PerfilEConta, "ed•••@example.com")
        regra.waitUntil(8_000) { existe("ajustes:perfil:conta:email") }
        capturar("d1_perfil_email_mascarado")
    }

    @Test
    fun d2_ajustesLista() {
        abrirAjustes(null)
        capturar("d2_ajustes_lista")
    }

    @Test
    fun d3_sobreDoComecoAoFim() {
        abrirAjustes(SecaoAjustes.Sobre)
        capturar("d3_sobre_comeco")
        tecla(Key.DirectionDown)
        capturar("d3_sobre_meio")
        repeat(3) { if (!focoEm("ajustes:sobre:licencas")) tecla(Key.DirectionDown) }
        capturar("d3_sobre_fim")
    }

    private fun focoEm(tag: String) = runCatching { regra.onNodeWithTag(tag).assertIsFocused() }.isSuccess

    // ------------------------------------------------------------------ 5. Editor de perfil

    private fun porCategoria(falso: PerfisRepositorioFalso) = object : PerfisGerenciamento by falso {
        override suspend fun avataresPorCategoria() = falso.listarAvataresDisponiveis().chunked(8)
            .mapIndexed { i, itens -> CategoriaAvatares("Coleção ${i + 1}", itens) }
        override suspend fun fundosPorCategoria() = falso.listarFundosDisponiveis().chunked(5)
            .mapIndexed { i, itens -> CategoriaFundos("Série ${i + 1}", itens) }
    }

    private fun abrirEditor() {
        val falso = PerfisRepositorioFalso()
        regra.setContent {
            KrunchyTVTheme {
                TelaEscolherPerfil(
                    perfisRepositorio = falso, perfisGerenciamento = porCategoria(falso),
                    telaInicial = true, aoEscolherPerfil = {}, aoVoltar = {},
                )
            }
        }
        regra.waitUntil(10_000) { existe("perfis:item:perfil1") }
        tecla(Key.DirectionDown)
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("perfis:gerenciar:tela") }
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("perfil:editar:tela") }
        passar()
    }

    private fun abrirCatalogoEditor(tipo: String) {
        focar("perfil:editar:$tipo")
        tecla(Key.DirectionCenter)
        regra.waitUntil(10_000) { existe("perfil:$tipo:grade") }
        passar()
    }

    @Test
    fun e1_editorFormulario() {
        abrirEditor()
        capturar("e1_editor_formulario")
    }

    @Test
    fun e2_editorAvatarComAro() {
        abrirEditor()
        abrirCatalogoEditor("avatar")
        tecla(Key.DirectionRight)
        capturar("e2_editor_avatar_aro")
        tecla(Key.DirectionDown)
        capturar("e2_editor_avatar_segunda_colecao")
    }

    @Test
    fun e3_editorFundoInteiro() {
        abrirEditor()
        abrirCatalogoEditor("fundo")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionRight, 2)
        capturar("e3_editor_fundo_foco")
        tecla(Key.DirectionDown)
        tecla(Key.DirectionRight, 2)
        capturar("e3_editor_fundo_foco_serie3")
    }

    @Test
    fun e4_editorMeioDaTransicao() {
        abrirEditor()
        focar("perfil:editar:avatar")
        regra.mainClock.autoAdvance = false
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        repeat(5) { regra.mainClock.advanceTimeBy(16L); regra.waitForIdle() }
        val pasta = java.io.File("../capturas/revisao-d").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/e4_editor_meio_da_transicao.png")
        regra.mainClock.autoAdvance = true
    }

    // ------------------------------------------------------------------ 6. Listas

    private class RepoListas(val b: RepositorioFalso, quantas: Int, comAnimes: Boolean = true) : Repositorio by b {
        val catalogo = runBlocking { b.fileirasInicio() }.flatMap { it.animes }.distinctBy { it.id }
        val listas = (1..quantas).map { i ->
            Fileira("l$i", if (i % 4 == 0) "Para ver no fim de semana com a família toda reunida" else "Lista $i",
                if (comAnimes) catalogo.drop(i).take(if (i % 3 == 0) 0 else 3 + i % 5) else emptyList())
        }
        override suspend fun minhaLista() = if (listas.isEmpty()) emptyList() else catalogo.take(4)
        override suspend fun crunchylistas() = listas
        override suspend fun listasDoAnime(animeId: String): List<String> = listas.take(2).map { it.id }
    }

    private fun abrirHub(r: Repositorio) {
        regra.setContent { KrunchyTVTheme { TelaMinhasListas(repositorio = r, aoFechar = {}) } }
        passar(1200L)
    }

    @Test
    fun f1_hubComOnzeListas() {
        abrirHub(RepoListas(base(), 11))
        regra.waitUntil(8_000) { existe("listas:cartao:l1") }
        capturar("f1_hub_11_listas")
        tecla(Key.DirectionDown, 2)
        capturar("f1_hub_11_listas_rolado")
        tecla(Key.DirectionDown, 3)
        capturar("f1_hub_11_listas_fim")
        passar(2000L)
        capturar("f1_hub_11_listas_fim_assentado")
    }

    @Test
    fun f2_hubVazio() {
        abrirHub(RepoListas(base(), 0))
        capturar("f2_hub_vazio")
    }

    @Test
    fun f3_listaVazia() {
        val r = RepoListas(base(), 3, comAnimes = false)
        abrirHub(r)
        regra.waitUntil(8_000) { existe("listas:cartao:l1") }
        focar("listas:cartao:l1")
        tecla(Key.DirectionCenter)
        regra.waitUntil(8_000) { existe("listas:lista:titulo") }
        capturar("f3_lista_vazia")
    }

    @Test
    fun f4_painelMais6Listas() {
        val r = RepoListas(base(), 6)
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(
                    repositorio = r, animeId = r.catalogo.first().id, tituloAnime = r.catalogo.first().titulo,
                    aoFechar = {}, aoMudou = {}, aoAviso = {},
                )
            }
        }
        regra.waitUntil(8_000) { existe("listas:painel:lista") }
        passar(900L)
        capturar("f4_painel_mais_6_listas")
        tecla(Key.DirectionDown, 4)
        capturar("f4_painel_mais_6_listas_rolado")
    }

    // ------------------------------------------------------------------ Faixa esmaecida x item em foco

    /** O item em foco fica inteiro e fora das faixas esmaecidas (as que existem agora, conforme a rolagem). */
    private fun foraDaFaixaEsmaecida(tagRolagem: String, topo: Float, base: Float, passo: String) {
        val no = regra.onNodeWithTag(tagRolagem)
        val c = no.getBoundsInRoot()
        val r = no.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        val f = regra.onNode(isFocused()).getBoundsInRoot()
        if (f.right <= c.left || f.left >= c.right) return // o foco saiu da área rolável (ex.: pílula de voltar)
        assertTrue("$passo: item cortado ($f fora de $c)", f.top >= c.top && f.bottom <= c.bottom)
        if (r.value() > 0f) assertTrue("$passo: item sob o esmaecido de cima ($f, $c)", f.top >= c.top + topo.dp)
        if (r.value() < r.maxValue()) assertTrue("$passo: item sob o esmaecido de baixo ($f, $c)", f.bottom <= c.bottom - base.dp)
    }

    @Test
    fun itemEmFocoNuncaFicaNaFaixaEsmaecida_hub() {
        abrirHub(RepoListas(base(), 11))
        regra.waitUntil(8_000) { existe("listas:cartao:l1") }
        repeat(6) { i -> foraDaFaixaEsmaecida("listas:grade", 24f, 24f, "hub desce $i"); tecla(Key.DirectionDown) }
        repeat(5) { i -> foraDaFaixaEsmaecida("listas:grade", 24f, 24f, "hub sobe $i"); tecla(Key.DirectionUp) }
    }

    @Test
    fun itemEmFocoNuncaFicaNaFaixaEsmaecida_painelMais() {
        val r = RepoListas(base(), 6)
        regra.setContent {
            KrunchyTVTheme {
                PainelAdicionarALista(
                    repositorio = r, animeId = r.catalogo.first().id, tituloAnime = r.catalogo.first().titulo,
                    aoFechar = {}, aoMudou = {}, aoAviso = {},
                )
            }
        }
        regra.waitUntil(8_000) { existe("listas:painel:lista") }
        passar(900L)
        repeat(8) { i -> foraDaFaixaEsmaecida("listas:painel:lista", 20f, 30f, "painel desce $i"); tecla(Key.DirectionDown) }
        repeat(7) { i -> foraDaFaixaEsmaecida("listas:painel:lista", 20f, 30f, "painel sobe $i"); tecla(Key.DirectionUp) }
    }

    @Test
    fun itemEmFocoNuncaFicaNaFaixaEsmaecida_ajustesESobre() {
        abrirAjustes(null)
        repeat(12) { i -> foraDaFaixaEsmaecida("ajustes:rolagem", 28f, 28f, "ajustes desce $i"); tecla(Key.DirectionDown) }
    }

    @Test
    fun itemEmFocoNuncaFicaNaFaixaEsmaecida_sobre() {
        abrirAjustes(SecaoAjustes.Sobre)
        repeat(5) { i -> foraDaFaixaEsmaecida("ajustes:rolagem", 28f, 28f, "sobre desce $i"); tecla(Key.DirectionDown) }
        repeat(4) { i -> foraDaFaixaEsmaecida("ajustes:rolagem", 28f, 28f, "sobre sobe $i"); tecla(Key.DirectionUp) }
    }

    /** O hub assentado mostra os textos do cartão Criar lista e da fileira de cima (captura f1_fim ficou no meio da animação). */
    @Test
    fun hubAssentadoNoFimMostraOsTextosDosCartoes() {
        abrirHub(RepoListas(base(), 11))
        regra.waitUntil(8_000) { existe("listas:cartao:l1") }
        tecla(Key.DirectionDown, 5)
        passar(2000L)
        regra.onNodeWithTag("listas:criar").assertIsFocused()
        regra.onNodeWithText("Criar lista").assertExists()
        regra.onNodeWithText("Lista 11").assertExists()
        capturar("f1_hub_11_listas_fim")
    }

    // ------------------------------------------------------------------ 7. Player (números em Open Runde)

    private fun abrirPlayer(posicao: Int = 300) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = base(), animeId = "113415", episodioId = "113415-t1e1", posicaoInicialSeg = posicao)
            }
        }
        regra.mainClock.advanceTimeBy(600L)
        regra.waitForIdle()
    }

    private fun capturarPlayer(nome: String) {
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()
        val pasta = java.io.File("../capturas/revisao-d").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private fun teclaPlayer(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        regra.mainClock.advanceTimeBy(500L)
        regra.waitForIdle()
    }

    @Test
    fun g1_playerControlesERelogio() {
        abrirPlayer(300)
        capturarPlayer("g1_player_controles_relogio")
    }

    @Test
    fun g2_playerInfoDoEpisodio() {
        abrirPlayer(300)
        teclaPlayer(Key.DirectionUp)
        capturarPlayer("g2_player_aba_info")
    }

    @Test
    fun g3_playerMenuAudio() {
        abrirPlayer(300)
        teclaPlayer(Key.DirectionUp)
        teclaPlayer(Key.DirectionRight, 2)
        teclaPlayer(Key.DirectionCenter)
        capturarPlayer("g3_player_menu_audio")
    }

    // ------------------------------------------------------------------ 8. Continuar assistindo

    private fun idsContinuar() = runBlocking { base().continuar() }.map { it.anime.id }

    @Test
    fun h1_continuarNoInicio() {
        val r = base()
        val ids = idsContinuar()
        regra.setContent {
            KrunchyTVTheme {
                TelaInicio(
                    repositorio = r, abaAtiva = Aba.Inicio, aoEscolherAba = {}, aoAbrirAnime = {},
                    aoAbrirGenero = {}, aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(8_000) { existe("c:${ids.first()}") }
        passar(900L)
        focar("c:${ids.first()}"); capturar("h1_inicio_continuar_primeiro")
        tecla(Key.DirectionRight, ids.size / 2); capturar("h1_inicio_continuar_meio")
        tecla(Key.DirectionRight, ids.size); capturar("h1_inicio_continuar_ultimo")
    }

    @Test
    fun h2_continuarNaMinhaArea() {
        val r = base()
        val ids = idsContinuar()
        regra.setContent {
            KrunchyTVTheme {
                TelaMinhaArea(
                    repositorio = r, abaAtiva = Aba.MinhaArea, aoEscolherAba = {},
                    aoAbrirAnime = {}, aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.waitUntil(8_000) { existe("c:${ids.first()}") }
        passar(900L)
        focar("c:${ids.first()}"); capturar("h2_minhaarea_continuar_primeiro")
        tecla(Key.DirectionRight, ids.size / 2); capturar("h2_minhaarea_continuar_meio")
        tecla(Key.DirectionRight, ids.size); capturar("h2_minhaarea_continuar_ultimo")
    }
}
