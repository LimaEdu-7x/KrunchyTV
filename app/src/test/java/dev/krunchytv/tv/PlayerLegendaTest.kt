package dev.krunchytv.tv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.AbaPlayer
import dev.krunchytv.tv.ui.EstiloLegenda
import dev.krunchytv.tv.ui.EstiloLegendaConfig
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.PerfisRepositorioFalso
import dev.krunchytv.tv.ui.PosicaoLegenda
import dev.krunchytv.tv.ui.PreferenciasApp
import dev.krunchytv.tv.ui.TamanhoLegenda
import dev.krunchytv.tv.ui.TelaPlayer
import dev.krunchytv.tv.ui.reposicionarCues
import dev.krunchytv.tv.ui.LARGURA_UTIL_LEGENDA
import dev.krunchytv.tv.ui.linhasDoTexto
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A legenda do player fica ACIMA do degradê (contraste igual com e sem controles), sobe para não encostar
 * nos títulos enquanto os controles aparecem e desce quando somem; em pausa e em busca, com 1 e 2 linhas, Grande.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-television-xhdpi-notouch-dpad")
class PlayerLegendaTest {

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

    private fun quadros(n: Int, ms: Long = 16L) = repeat(n) { regra.mainClock.advanceTimeBy(ms); regra.waitForIdle() }

    private fun lum(argb: Int): Double {
        fun c(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
        return 0.2126 * c((argb shr 16) and 255) + 0.7152 * c((argb shr 8) and 255) + 0.0722 * c(argb and 255)
    }

    private fun achar(v: View): SubtitleView? {
        if (v is SubtitleView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) achar(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun legenda(): SubtitleView = achar(regra.activity.window.decorView)!!

    private fun capturar(nome: String) {
        val pasta = File("../capturas").canonicalFile
        pasta.mkdirs()
        regra.onRoot().captureRoboImage("${pasta.absolutePath}/$nome.png")
    }

    private class Quadro(val w: Int, val h: Int, val px: IntArray)

    private fun quadro(): Quadro {
        val img = regra.onRoot().captureToImage()
        val px = IntArray(img.width * img.height)
        img.readPixels(px, 0, 0, img.width, img.height, 0, img.width)
        return Quadro(img.width, img.height, px)
    }

    private fun artePura(cor: Int): String {
        val f = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "arte_$cor.png")
        val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        b.eraseColor(cor)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "file:///${f.absolutePath}"
    }

    /** Pior caso para texto: arte toda branca; a caixa preta da legenda é o que se mede. */
    private fun abrir(cues: List<Cue>, posicao: PosicaoLegenda = PosicaoLegenda.Media, aviso: String? = null) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        PreferenciasApp.salvarEstiloLegenda(
            ctx, PerfisRepositorioFalso.perfisPadrao().first().id,
            EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = TamanhoLegenda.Grande, posicao = posicao),
        )
        val b = RepositorioFalso { nome -> ctx.assets.open(nome).bufferedReader().use { it.readText() } }
        val url = artePura(AndroidColor.WHITE)
        val r = object : Repositorio by b {
            override suspend fun episodioPorId(animeId: String, episodioId: String): Episodio? =
                b.episodioPorId(animeId, episodioId)?.copy(miniatura = url)
        }
        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaPlayer(repositorio = r, animeId = "113415", episodioId = "113415-t1e1", posicaoInicialSeg = 300, legendaDeTeste = cues, avisoDeTeste = aviso)
            }
        }
        quadros(60)
    }

    private fun cue(texto: String) = Cue.Builder().setText(texto).build()

    /** Fundo da legenda: região escura (a caixa preta) dentro da faixa baixa, num quadro sem controles. */
    private fun caixa(q: Quadro): IntArray {
        var x0 = q.w; var x1 = 0; var y0 = q.h; var y1 = 0
        for (y in (q.h * 0.55).toInt() until q.h) for (x in 0 until q.w) {
            if (lum(q.px[y * q.w + x]) < 0.05) { x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y) }
        }
        return intArrayOf(x0, y0, x1, y1)
    }

    private fun contraste(q: Quadro, r: IntArray, dy: Int): Double {
        val ls = ArrayList<Double>()
        for (y in (r[1] + dy).coerceAtLeast(0)..(r[3] + dy).coerceAtMost(q.h - 1)) for (x in r[0]..r[2]) ls += lum(q.px[y * q.w + x])
        ls.sort()
        val texto = ls[(ls.size * 0.999).toInt().coerceAtMost(ls.size - 1)]
        val fundo = ls[ls.size / 10]
        return (texto + 0.05) / (fundo + 0.05)
    }

    private fun verificar(cues: List<Cue>, estado: String, aoEstado: () -> Unit) {
        abrir(cues)
        aoEstado()
        quadros(40, 16)
        val sv = legenda()
        val alturaTela = regra.onRoot().fetchSemanticsNode().boundsInRoot.height
        val fracao = PosicaoLegenda.Media.fracaoBase
        val subiu = -sv.translationY
        val baseTexto = sv.height * (1 - fracao) + sv.translationY
        val topoTitulo = regra.onNodeWithTag("player:tituloAnime").fetchSemanticsNode().boundsInRoot.top
        println("LEGENDA $estado linhas=${cues.size} subiu=$subiu baseTexto=$baseTexto topoTitulo=$topoTitulo altura=$alturaTela")
        assertTrue("$estado: a legenda subiu com os controles ($subiu)", subiu > 0f)
        assertTrue("$estado: legenda ($baseTexto) acima do título ($topoTitulo)", baseTexto <= topoTitulo)
        val com = quadro()
        capturar("player_legenda_${estado.replace(", ", "_").replace(' ', '_')}_controles")
        // Sem controles: a legenda desce e a cena fica sem degradê.
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        quadros(60, 16)
        assertEquals("$estado: sem controles a legenda volta à posição do estilo", 0f, legenda().translationY, 0.5f)
        val sem = quadro()
        capturar("player_legenda_${estado.replace(", ", "_").replace(' ', '_')}_sem_controles")
        val r = caixa(sem)
        assertTrue("$estado: achou a caixa da legenda sem controles ${r.toList()}", r[2] > r[0] && r[3] > r[1])
        val cSem = contraste(sem, r, 0)
        val cCom = contraste(com, r, (-subiu).toInt())
        println("LEGENDA $estado contraste sem=$cSem com=$cCom")
        assertTrue("$estado: contraste sem controles $cSem", cSem >= 4.5)
        assertTrue("$estado: contraste igual com e sem controles ($cCom x $cSem)", Math.abs(cCom - cSem) / cSem < 0.05)
    }

    private val umaLinha = listOf(cue("Uma linha de legenda"))
    private val duasLinhas = listOf(cue("Primeira linha da legenda\nSegunda linha da legenda"))

    @Test
    fun avisoDeAudio_comControlesAbertos_ficaForaDoDegradeDosTitulosEBotoes() {
        abrir(duasLinhas, aviso = "Sem áudio em Inglês (EUA) neste episódio. Usando o padrão.")
        fun caixa(tag: String) = regra.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val aviso = caixa("aviso:toast")
        capturar("player_aviso_audio_controles")
        val degrade = caixa("player:degrade")
        assertTrue("aviso acima do degradê: $aviso x $degrade", aviso.bottom <= degrade.top)
        val tags = listOf("player:tituloAnime", "player:tituloEpisodio", "player:barra", "player:pular90", "player:proximo") +
            AbaPlayer.entries.map { "player:aba:${it.name}" }
        tags.forEach { assertTrue("aviso cruza $it: $aviso x ${caixa(it)}", !aviso.overlaps(caixa(it))) }
        // A legenda de rodapé sobe até acima dos títulos, sempre abaixo do primeiro terço da tela.
        assertTrue("aviso na parte de cima: $aviso", aviso.bottom < degrade.bottom / 3f)
    }

    /** O prazo é do próprio aviso: não depende do stream, que pode ser reaberto no meio dos 3,5 s. */
    @Test
    fun avisoDeAudio_somePeloProprioPrazo_semDependerDoStream() {
        abrir(umaLinha, aviso = "Sem áudio em Inglês (EUA) neste episódio. Usando o padrão.")
        fun avisos() = regra.onAllNodesWithTag("aviso:toast", useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("o aviso aparece", avisos() == 1)
        quadros(80, 50L)
        assertTrue("o aviso some", avisos() == 0)
    }

    @Test
    fun umaLinha_controlesAbertos() = verificar(umaLinha, "início, 1 linha") {}

    @Test
    fun duasLinhas_controlesAbertos() = verificar(duasLinhas, "início, 2 linhas") {}

    @Test
    fun duasLinhas_emPausa() = verificar(duasLinhas, "pausa, 2 linhas") {
        regra.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    @Test
    fun umaLinha_emBusca() = verificar(umaLinha, "busca, 1 linha") {
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    }

    @Test
    fun duasLinhas_emBusca() = verificar(duasLinhas, "busca, 2 linhas") {
        regra.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    }

    // ---------------------------------------------------------------- falas no topo

    private fun cueTopo(texto: String) = Cue.Builder().setText(texto)
        .setLine(0.05f, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_START).build()

    /** Linhas com pixel escuro (a caixa da legenda; a arte é branca) na metade de cima da tela. */
    private fun linhasEscurasNoTopo(): Int {
        val q = quadro()
        var linhas = 0
        for (y in 0 until q.h / 2) {
            for (x in 0 until q.w) if (lum(q.px[y * q.w + x]) < 0.05) { linhas++; break }
        }
        return linhas
    }

    private fun todasAsLegendas(v: View = regra.activity.window.decorView): List<SubtitleView> =
        if (v is SubtitleView) listOf(v) else if (v is ViewGroup) (0 until v.childCount).flatMap { todasAsLegendas(v.getChildAt(it)) } else emptyList()

    @Test
    fun falaNoTopo_continuaVisivelComControles() {
        abrir(listOf(cueTopo("Placa no topo")))
        val comControles = linhasEscurasNoTopo()
        assertTrue("a fala do topo não pode sair da tela com os controles (linhas escuras=$comControles)", comControles > 0)
        assertTrue("nenhuma camada de legenda sobe sozinha", todasAsLegendas().all { it.translationY == 0f })
        capturar("player_legenda_topo_controles")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        quadros(60, 16)
        assertEquals("sem controles ela fica onde estava", comControles.toDouble(), linhasEscurasNoTopo().toDouble(), comControles * 0.1 + 2)
    }

    @Test
    fun falaNoTopoEFalaNoRodape_soARodapeSobe() {
        abrir(listOf(cueTopo("Placa no topo"), cue("Fala de baixo")))
        val topoCom = linhasEscurasNoTopo()
        assertTrue("a fala do topo continua na tela ($topoCom)", topoCom > 0)
        val subiram = todasAsLegendas().filter { it.translationY < 0f }
        assertEquals("só a camada do rodapé sobe", 1, subiram.size)
        capturar("player_legenda_topo_e_rodape_controles")
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        quadros(60, 16)
        assertTrue("sem controles todas voltam", todasAsLegendas().all { it.translationY == 0f })
        assertEquals("o topo não mexeu", topoCom.toDouble(), linhasEscurasNoTopo().toDouble(), topoCom * 0.1 + 2)
    }

    // ---------------------------------------------------------------- duas falas ao mesmo tempo

    private fun falaDeRodape(texto: String, linha: Float) = Cue.Builder().setText(texto)
        .setLine(linha, Cue.LINE_TYPE_FRACTION).setLineAnchor(Cue.ANCHOR_TYPE_END).build()

    @Test
    fun duasFalasNoRodape_empilhamNaOrdemNaPosicaoEscolhida() {
        PosicaoLegenda.entries.forEach { pos ->
            TamanhoLegenda.entries.forEach { tam ->
                val cfg = EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = tam, posicao = pos)
                val r = reposicionarCues(listOf(falaDeRodape("primeira", 0.95f), falaDeRodape("segunda", 1f)), cfg)
                assertEquals("a de baixo fica na posição escolhida ($pos)", 1f - pos.fracaoBase, r[1].line, 0.001f)
                assertTrue("a primeira fica acima da segunda ($pos, $tam): ${r.map { it.line }}", r[0].line < r[1].line)
                // 1 linha de 'tam' sem sobrepor: o vão é maior que a altura de uma linha (em fração de 540 dp).
                assertTrue("vão ${r[1].line - r[0].line} cabe a linha", r[1].line - r[0].line >= tam.tamanhoSp / 540f)
            }
        }
        // Mesma linha de origem: a ordem da lista manda (a primeira em cima).
        val iguais = reposicionarCues(
            listOf(falaDeRodape("a", 0.9f), falaDeRodape("b", 0.9f)),
            EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = TamanhoLegenda.Grande, posicao = PosicaoLegenda.Media),
        )
        assertTrue(iguais[0].line < iguais[1].line)
        // Fala de baixo com 2 linhas: a de cima sobe duas linhas.
        val duas = reposicionarCues(
            listOf(falaDeRodape("a", 0.9f), falaDeRodape("b1\nb2", 1f)),
            EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = TamanhoLegenda.Grande, posicao = PosicaoLegenda.Media),
        )
        assertTrue(duas[1].line - duas[0].line >= 2 * TamanhoLegenda.Grande.tamanhoSp / 540f)
        // Uma fala só não muda; o topo não entra na pilha.
        val topo = reposicionarCues(listOf(cueTopo("placa"), falaDeRodape("x", 1f)), EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado))
        assertEquals(0.05f, topo[0].line, 0.001f)
    }

    private fun duasFalas(estado: String, posicao: PosicaoLegenda, segunda: String = "Segunda fala", aoEstado: () -> Unit = {}) {
        abrir(listOf(falaDeRodape("Primeira fala", 0.95f), falaDeRodape(segunda, 1f)), posicao)
        aoEstado()
        quadros(40, 16)
        capturar("player_legenda_duas_falas_${estado}_controles")
        // Cada fala tem a própria caixa escura: duas caixas separadas, sem sobreposição.
        val q = quadro()
        var emCaixa = false; var caixas = 0
        for (y in (q.h * 0.3).toInt() until (q.h * 0.82).toInt()) {
            var escura = false
            for (x in 0 until q.w) if (lum(q.px[y * q.w + x]) < 0.03) { escura = true; break }
            if (escura && !emCaixa) caixas++
            emCaixa = escura
        }
        println("LEGENDA duas falas $estado caixas=$caixas")
        assertTrue("$estado: as duas falas aparecem separadas ($caixas)", caixas >= 2)
        regra.runOnUiThread { regra.activity.onBackPressedDispatcher.onBackPressed() }
        quadros(60, 16)
        capturar("player_legenda_duas_falas_${estado}_sem_controles")
    }

    @Test
    fun duasFalasNoRodape_aparecemSeparadasComEsemControles() {
        duasFalas("media", PosicaoLegenda.Media)
    }

    @Test
    fun duasFalasNoRodape_comSegundaDeDuasLinhasEmPosicaoAlta() {
        duasFalas("alta_2linhas", PosicaoLegenda.Alta, segunda = "Segunda fala, linha um\nSegunda fala, linha dois")
    }

    @Test
    fun falaQueQuebraPelaLarguraContaAsLinhasEntaoAFalaDeCimaNaoSobrepoe() {
        val longa = "Esta é uma fala bem longa que precisa quebrar sozinha em mais de uma linha porque não cabe na largura da tela no tamanho Grande, mesmo sem nenhuma quebra explícita no texto."
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val larguraPx = (960 * ctx.resources.displayMetrics.density * LARGURA_UTIL_LEGENDA).toInt()
        val linhas = linhasDoTexto(longa, TamanhoLegenda.Grande.tamanhoSp, larguraPx, ctx.resources.displayMetrics)
        assertTrue("a medida enxerga a quebra ($linhas)", linhas >= 2)
        val semMedida = reposicionarCues(
            listOf(falaDeRodape("Primeira fala", 0.95f), falaDeRodape(longa, 1f)),
            EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = TamanhoLegenda.Grande, posicao = PosicaoLegenda.Media),
        )
        val comMedida = reposicionarCues(
            listOf(falaDeRodape("Primeira fala", 0.95f), falaDeRodape(longa, 1f)),
            EstiloLegendaConfig(estilo = EstiloLegenda.Personalizado, tamanho = TamanhoLegenda.Grande, posicao = PosicaoLegenda.Media),
            linhasDe = { t -> linhasDoTexto(t, TamanhoLegenda.Grande.tamanhoSp, larguraPx, ctx.resources.displayMetrics) },
        )
        assertTrue("com a medida a de cima sobe mais", comMedida[0].line < semMedida[0].line)
        duasFalas("longa_quebra", PosicaoLegenda.Media, segunda = longa)
    }
}
