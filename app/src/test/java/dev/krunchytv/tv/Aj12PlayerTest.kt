package dev.krunchytv.tv

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.Continuar
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Fileira
import dev.krunchytv.tv.dados.Genero
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.TipoTrechoPular
import dev.krunchytv.tv.dados.TrechoPular
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.ContagemBotao
import dev.krunchytv.tv.ui.TelaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * v0.9.6, parte 1: Pular (5 s), Próximo (12 s) e o prazo de 4 s após pular créditos só correm com o
 * player limpo (controles ocultos e nenhum menu aberto), com o relógio da composição controlado.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Aj12PlayerTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repo(trechos: List<TrechoPular>): Repositorio {
        val anime = Anime(
            id = "tempo-anime", titulo = "Tempo na Tela", sinopse = "Teste.", ano = 2024,
            generos = listOf("acao"), classificacao = "14", dublado = true, episodioNovo = false,
            poster = "file:///android_asset/img/poster/101922.webp",
            paisagem = "file:///android_asset/img/paisagem/101922.webp",
        )
        fun ep(n: Int) = Episodio(
            id = "tempo-ep$n", animeId = anime.id, temporada = 1, numero = n, titulo = "Episódio $n",
            duracaoSeg = 1440, miniatura = "file:///android_asset/img/episodio/1-t1e1.webp",
            trechosPular = trechos,
        )
        val eps = listOf(ep(1), ep(2))
        return object : Repositorio {
            override suspend fun continuar() = emptyList<Continuar>()
            override suspend fun fileirasInicio() = emptyList<Fileira>()
            override suspend fun generos() = emptyList<Genero>()
            override suspend fun animesDoGenero(id: String) = emptyList<Anime>()
            override suspend fun minhaLista() = emptyList<Anime>()
            override suspend fun alternarMinhaLista(animeId: String) {}
            override suspend fun crunchylistas() = emptyList<Fileira>()
            override suspend fun anime(id: String) = anime
            override suspend fun episodios(animeId: String) = eps
            override suspend fun buscar(texto: String) = emptyList<Anime>()
        }
    }

    private val abertura = listOf(TrechoPular(TipoTrechoPular.Abertura, inicioSeg = 30, fimSeg = 300))
    private val creditos = listOf(TrechoPular(TipoTrechoPular.Creditos, inicioSeg = 1300, fimSeg = 1390))

    private fun montar(trechos: List<TrechoPular>, posicaoSeg: Int) {
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(
                    repositorio = repo(trechos), animeId = "tempo-anime", episodioId = "tempo-ep1",
                    posicaoInicialSeg = posicaoSeg,
                )
            }
        }
        avancar(400)
    }

    private fun avancar(ms: Long) {
        regra.mainClock.advanceTimeBy(ms)
        regra.waitForIdle()
    }

    private fun tecla(k: Key, vezes: Int = 1) = repeat(vezes) {
        regra.onRoot().performKeyInput { pressKey(k) }
        avancar(500)
    }

    private fun existe(tag: String) = regra.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun pular() = existe("player:pularTrecho")
    private fun pularContando() = existe("player:pularTrecho:progresso")
    private fun proximo() = existe("player:cardProximo")

    /** Abre o menu Legendas (a partir de controles ocultos) e o fecha; devolve com controles visíveis. */
    private fun abrirEFecharMenu(segundosAberto: Long) {
        tecla(Key.DirectionUp)
        tecla(Key.DirectionRight)
        tecla(Key.DirectionCenter)
        assertTrue("o menu devia abrir", existe("player:painelAba"))
        avancar(segundosAberto * 1000)
        tecla(Key.DirectionUp, 2)
        assertFalse("o menu devia fechar", existe("player:painelAba"))
    }

    // Unidade: só corre limpo, congela e retoma, esgota uma vez.
    @Test
    fun contagemSoCorreComPlayerLimpo() {
        val c = ContagemBotao(5_000L)
        repeat(50) { c.avancar(32, playerLimpo = true) }
        val antes = c.decorridoMs
        repeat(500) { c.avancar(32, playerLimpo = false) }
        assertEquals(antes, c.decorridoMs)
        assertTrue(c.visivel(interfaceAberta = false))
        repeat(200) { c.avancar(32, playerLimpo = true) }
        assertTrue(c.esgotada)
        assertEquals(1f, c.progresso, 0f)
        assertFalse(c.visivel(interfaceAberta = false))
        assertTrue(c.visivel(interfaceAberta = true))
    }

    // Com os controles abertos o Pular não corre; some só depois de 5 s com o player limpo.
    @Test
    fun pularNaoCorreComControlesAbertosEDepoisSome() {
        montar(abertura, 40)
        avancar(2_000)
        assertTrue("controles ainda abertos: o Pular não deve ter corrido nem sumido", pularContando())
        avancar(3_200) // controles somem aos 5 s; 0,2 s limpo
        avancar(4_000)
        assertTrue("4,2 s limpos: ainda há tempo", pularContando())
        avancar(1_500)
        assertFalse("5,7 s limpos: o Pular some", pular())
    }

    // Abrir e fechar a engrenagem no meio não reinicia a contagem.
    @Test
    fun engrenagemNoMeioNaoReiniciaOPular() {
        montar(abertura, 40)
        avancar(5_200)
        avancar(2_000) // ~2,6 s limpos
        abrirEFecharMenu(10)
        assertTrue("o Pular volta ao fechar o menu, com tempo ainda", pularContando())
        avancar(5_200) // controles somem; ~2,8 s
        avancar(1_000)
        assertTrue("~3,8 s: ainda há tempo", pularContando())
        avancar(2_400)
        assertFalse("~6,2 s no total: some (sem recomeçar do zero)", pular())
    }

    // A barra aberta (pausa) por mais de 5 s também congela.
    @Test
    fun barraAbertaPorMaisDe5sCongelaOPular() {
        montar(abertura, 40)
        avancar(5_200)
        tecla(Key.DirectionUp)
        tecla(Key.DirectionDown) // vai ao Pular
        tecla(Key.DirectionDown) // vai à barra
        tecla(Key.DirectionCenter) // pausa
        avancar(8_000)
        assertTrue("pausado com a barra aberta: o Pular continua com tempo", pularContando())
        tecla(Key.DirectionCenter) // volta a tocar
        avancar(5_200)
        avancar(3_000)
        assertTrue("~3,8 s limpos no total: ainda há tempo", pularContando())
        avancar(2_400)
        assertFalse(pular())
    }

    // Esgotado: reaparece com a interface aberta (sem progresso), some ao fechar e não conta de novo.
    @Test
    fun esgotadoReapareceComInterfaceAbertaESomeAoFechar() {
        montar(abertura, 40)
        avancar(5_200)
        avancar(5_600)
        assertFalse(pular())
        tecla(Key.DirectionUp)
        avancar(500)
        assertTrue("interface aberta: o Pular reaparece", pular())
        assertFalse("sem nova contagem", pularContando())
        avancar(5_200)
        assertFalse("interface fechou: some", pular())
        avancar(6_000)
        assertFalse("e não volta a contar", pular())
    }

    // Trecho novo recomeça a contagem.
    @Test
    fun trechoNovoRecomeca() {
        val dois = listOf(
            TrechoPular(TipoTrechoPular.Abertura, inicioSeg = 30, fimSeg = 60),
            TrechoPular(TipoTrechoPular.Recapitulacao, inicioSeg = 60, fimSeg = 400),
        )
        montar(dois, 40)
        avancar(5_200)
        avancar(5_600)
        assertFalse("a abertura esgotou", pular())
        tecla(Key.DirectionRight, 5) // abre os controles e avança para dentro da recapitulação
        assertTrue("trecho novo: o Pular volta, contando", pularContando())
        avancar(5_200) // controles somem
        avancar(2_500)
        assertTrue("~3 s limpos no trecho novo: ainda há tempo", pularContando())
        avancar(3_000)
        assertFalse("~6 s: some", pular())
    }

    // Próximo: 12 s só com o player limpo; a engrenagem no meio não reinicia.
    @Test
    fun proximoNaoReiniciaComEngrenagem() {
        montar(creditos, 1310)
        avancar(5_200)
        avancar(8_000) // 8,2 s limpos
        assertTrue(proximo())
        abrirEFecharMenu(10)
        assertTrue("o Próximo volta ao fechar o menu", proximo())
        avancar(5_200) // 8,4 s
        avancar(2_000)
        assertTrue("10,4 s: ainda há tempo", proximo())
        avancar(2_400)
        assertFalse("12,8 s no total: some (sem recomeçar do zero)", proximo())
    }

    // Próximo esgotado: reaparece com a interface aberta e some ao fechar.
    @Test
    fun proximoEsgotadoReapareceComInterfaceAberta() {
        montar(creditos, 1310)
        avancar(5_200)
        avancar(12_600)
        assertFalse(proximo())
        tecla(Key.DirectionUp)
        avancar(500)
        assertTrue("interface aberta: o Próximo reaparece", proximo())
        avancar(5_200)
        assertFalse("interface fechou: some", proximo())
    }

    // Prazo de 4 s após pular créditos: congela com a interface aberta.
    @Test
    fun prazoDe4sAposPularCongelaComInterfaceAberta() {
        montar(creditos, 1310)
        avancar(5_200)
        tecla(Key.DirectionDown) // do Próximo para o Pular créditos
        tecla(Key.DirectionCenter) // pula os créditos
        avancar(2_000) // 2 s limpos do prazo
        tecla(Key.DirectionUp) // interface aberta
        avancar(6_000) // 5 s abertos (congelado) e ~1 s limpo: 3 s no prazo
        assertTrue("prazo congelado: o Próximo ainda está", proximo())
        avancar(2_000)
        assertFalse("passou dos 4 s limpos: some", proximo())
    }

    private fun voltar() {
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        avancar(500)
    }

    // Esgotado + foco na barra: a interface fecha sozinha, o botão some e o foco volta à raiz.
    @Test
    fun pularEsgotadoComFocoNaBarraDevolveOFocoAORaiz() {
        montar(abertura, 40)
        avancar(5_200)
        avancar(5_600)
        assertFalse(pular())
        tecla(Key.DirectionUp)
        tecla(Key.DirectionDown) // Pular (reaparece com a interface aberta)
        tecla(Key.DirectionDown) // barra
        regra.onNodeWithTag("player:barra").assertIsFocused()
        avancar(5_600)
        assertFalse(existe("player:controles"))
        assertFalse(pular())
        regra.onNodeWithTag("player:raiz").assertIsFocused()
    }

    @Test
    fun proximoEsgotadoComFocoNasAbasDevolveOFocoARaiz() {
        montar(creditos, 1310)
        avancar(5_200)
        avancar(12_600)
        assertFalse(proximo())
        tecla(Key.DirectionUp)
        avancar(5_600)
        assertFalse(existe("player:controles"))
        assertFalse(proximo())
        regra.onNodeWithTag("player:raiz").assertIsFocused()
    }

    // Pausado com os controles escondidos por Voltar: a contagem não corre.
    @Test
    fun pausadoComControlesEscondidosCongelaOPular() {
        montar(abertura, 40)
        avancar(5_200)
        tecla(Key.DirectionUp)
        tecla(Key.DirectionDown) // Pular
        tecla(Key.DirectionDown) // barra
        tecla(Key.DirectionCenter) // pausa
        voltar() // esconde os controles
        assertFalse(existe("player:controles"))
        avancar(9_000)
        assertTrue("pausado: o Pular segue com tempo", pularContando())
        tecla(Key.DirectionCenter) // play: a contagem retoma de onde parou
        avancar(5_200) // controles somem
        avancar(6_000)
        assertFalse("tocando e limpo: a contagem retomou e esgotou", pular())
    }

    // Sair do trecho e voltar a ele por seek reinicia a contagem (o usuário reabriu o trecho).
    @Test
    fun voltarAoMesmoTrechoDepoisDeSairReiniciaAContagem() {
        montar(abertura, 40)
        avancar(5_200)
        avancar(5_600)
        assertFalse("a abertura esgotou", pular())
        tecla(Key.DirectionLeft, 6) // sai da abertura (antes dos 30 s)
        assertFalse("fora do trecho", pular())
        tecla(Key.DirectionRight, 5) // volta para dentro dela
        assertTrue("reabriu o trecho: conta de novo", pularContando())
    }

    // Troca de episódio no meio da contagem: o Próximo velho não vaza para o episódio novo.
    @Test
    fun trocaDeEpisodioNoMeioDaContagemComecaDoZero() {
        montar(listOf(TrechoPular(TipoTrechoPular.Abertura, inicioSeg = 0, fimSeg = 300)) + creditos, 1310)
        avancar(5_200)
        avancar(6_000) // ~6 s do Próximo
        assertTrue(proximo())
        tecla(Key.DirectionCenter) // Próximo: abre o episódio 2 do começo
        avancar(1_000)
        assertFalse("episódio novo: sem Próximo antes dos créditos", proximo())
        assertTrue("abertura do episódio novo conta do zero", pularContando())
        avancar(2_000) // controles do episódio novo ainda abertos: congelado
        assertTrue("a contagem só corre limpa", pularContando())
        avancar(3_500) // controles somem; ~0,5 s limpo
        avancar(2_000)
        assertTrue("~2,5 s limpos: ainda há tempo", pularContando())
        avancar(3_500)
        assertFalse("passou dos 5 s limpos: some", pular())
    }
}
