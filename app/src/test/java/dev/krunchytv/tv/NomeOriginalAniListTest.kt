package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.core.app.ApplicationProvider
import dev.krunchytv.tv.dados.CacheNomeOriginalMemoria
import dev.krunchytv.tv.dados.CacheNomeOriginalPrefs
import dev.krunchytv.tv.dados.NomeOriginalAniList
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class NomeOriginalAniListTest {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun respostaAniList(vararg obras: String): String =
        """{"data":{"Page":{"media":[${obras.joinToString(",")}]}}}"""

    private fun obraJson(
        format: String = "TV",
        ano: Int = 2024,
        english: String? = null,
        romaji: String? = null,
        sinonimos: List<String> = emptyList(),
    ): String {
        val tituloObj = JSONObject().apply {
            if (english != null) put("english", english)
            if (romaji != null) put("romaji", romaji)
        }
        return JSONObject()
            .put("format", format)
            .put("startDate", JSONObject().put("year", ano))
            .put("title", tituloObj)
            .put("synonyms", sinonimos)
            .toString()
    }

    @Test
    fun acertaCorrespondenciaPorTituloOuSinonimoEEnviaApenasTitulo() = runBlocking {
        var corpoEnviado: String? = null
        val servico = NomeOriginalAniList(CacheNomeOriginalMemoria()) { corpo ->
            corpoEnviado = corpo
            respostaAniList(
                obraJson(
                    format = "ONA",
                    ano = 2024,
                    english = "Overgeared",
                    romaji = "Tempal: Item no Chikara",
                ),
            )
        }

        val nome = servico.nomeOriginal("id-overgeared", "Overgeared", 2024)
        assertEquals("Tempal: Item no Chikara", nome)

        val jsonEnviado = JSONObject(corpoEnviado!!)
        assertEquals("Overgeared", jsonEnviado.getJSONObject("variables").getString("busca"))
        assertTrue(jsonEnviado.getString("query").contains("type: ANIME"))
    }

    @Test
    fun duvidaComDoisCandidatosOuFormatoInvalidoOuAnoDiferenteNaoMostra() = runBlocking {
        val empata = NomeOriginalAniList(CacheNomeOriginalMemoria()) {
            respostaAniList(
                obraJson(format = "TV", ano = 2024, english = "Solo", romaji = "Solo A"),
                obraJson(format = "TV", ano = 2024, english = "Solo", romaji = "Solo B"),
            )
        }
        assertNull(empata.nomeOriginal("a1", "Solo", 2024))

        val formatoEspecial = NomeOriginalAniList(CacheNomeOriginalMemoria()) {
            respostaAniList(
                obraJson(format = "SPECIAL", ano = 2024, english = "Solo", romaji = "Solo Special"),
            )
        }
        assertNull(formatoEspecial.nomeOriginal("a2", "Solo", 2024))

        val anoLonge = NomeOriginalAniList(CacheNomeOriginalMemoria()) {
            respostaAniList(
                obraJson(format = "TV", ano = 2010, english = "Solo", romaji = "Solo Antigo"),
            )
        }
        assertNull(anoLonge.nomeOriginal("a3", "Solo", 2024))
    }

    @Test
    fun igualAoTituloExibidoNaoRepete() = runBlocking {
        val servico = NomeOriginalAniList(CacheNomeOriginalMemoria()) {
            respostaAniList(
                obraJson(format = "TV", ano = 1999, english = "One Piece", romaji = "ONE PIECE"),
            )
        }

        assertNull(servico.nomeOriginal("op", "One Piece", 1999))
    }

    @Test
    fun falhaDeRedeNaoMostraErroENaoGravaNoCache() = runBlocking {
        var chamadas = 0
        var deveFalhar = true
        val servico = NomeOriginalAniList(CacheNomeOriginalMemoria()) {
            chamadas++
            if (deveFalhar) throw IOException("sem rede")
            respostaAniList(
                obraJson(format = "TV", ano = 2024, english = "Overgeared", romaji = "Tempal: Item no Chikara"),
            )
        }

        assertNull(servico.nomeOriginal("id-1", "Overgeared", 2024))
        deveFalhar = false
        assertEquals("Tempal: Item no Chikara", servico.nomeOriginal("id-1", "Overgeared", 2024))
        assertEquals(2, chamadas)
    }

    @Test
    fun cachePersistenteGuardaResultadoENaoAchouSemRepetirConsulta() = runBlocking {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        contexto.getSharedPreferences("krunchytv.nome_original", Context.MODE_PRIVATE).edit().clear().commit()

        var chamadas = 0
        val primeiro = NomeOriginalAniList(CacheNomeOriginalPrefs(contexto)) { corpo ->
            chamadas++
            val busca = JSONObject(corpo).getJSONObject("variables").getString("busca")
            if (busca == "Overgeared") {
                respostaAniList(obraJson(format = "ONA", ano = 2024, english = "Overgeared", romaji = "Tempal: Item no Chikara"))
            } else {
                respostaAniList() // não achou
            }
        }

        assertEquals("Tempal: Item no Chikara", primeiro.nomeOriginal("serie-1", "Overgeared", 2024))
        assertNull(primeiro.nomeOriginal("serie-2", "Desconhecido", 2024))
        assertEquals(2, chamadas)

        // Nova instância (simulando app reaberto) lê do cache persistente sem chamar a rede de novo.
        val segundo = NomeOriginalAniList(CacheNomeOriginalPrefs(contexto)) {
            chamadas++
            error("Não deveria consultar novamente")
        }
        assertEquals("Tempal: Item no Chikara", segundo.nomeOriginal("serie-1", "Overgeared", 2024))
        assertNull(segundo.nomeOriginal("serie-2", "Desconhecido", 2024))
        assertEquals(2, chamadas)
    }

    @Test
    fun cardInformacoesBuscaSoAoAbrirEMostraNomeOriginalDiscreto() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        var chamadasNomeOriginal = 0
        val repo = object : Repositorio by base {
            override suspend fun nomeOriginal(animeId: String, titulo: String, ano: Int): String {
                chamadasNomeOriginal++
                return "Kimetsu no Yaiba"
            }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    animeId = "113415",
                    repositorio = repo,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // Antes de abrir o card de informações, não busca nome original.
        assertEquals(0, chamadasNomeOriginal)

        // Navega até o botão Informações (Direita 2x a partir do botão principal) e abre o card.
        repeat(2) {
            regra.onRoot().performKeyInput {
                keyDown(Key.DirectionRight)
                keyUp(Key.DirectionRight)
            }
            regra.mainClock.advanceTimeBy(120L)
            regra.waitForIdle()
        }
        regra.onNodeWithTag("botao:detalhes").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        assertEquals(1, chamadasNomeOriginal)
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        regra.onNodeWithTag("anime:detalhes:nome_original").assertIsDisplayed()
        regra.onNodeWithText("Kimetsu no Yaiba").assertIsDisplayed()
        assertTrue(regra.onAllNodesWithTag("anime:detalhes:nome_original").fetchSemanticsNodes().size == 1)
    }

    @Test
    fun cardInformacoesNaoRepeteNomeOriginalIgualAoTituloENaoFalhaQuandoNulo() {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        val base = RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
        val anime = runBlocking { base.anime("113415") }
        val repo = object : Repositorio by base {
            override suspend fun nomeOriginal(animeId: String, titulo: String, ano: Int): String = anime.titulo
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    animeId = "113415",
                    repositorio = repo,
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        repeat(2) {
            regra.onRoot().performKeyInput {
                keyDown(Key.DirectionRight)
                keyUp(Key.DirectionRight)
            }
            regra.mainClock.advanceTimeBy(120L)
            regra.waitForIdle()
        }
        regra.onNodeWithTag("botao:detalhes").performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        regra.mainClock.advanceTimeBy(400L)
        regra.waitForIdle()

        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        assertTrue(regra.onAllNodesWithTag("anime:detalhes:nome_original").fetchSemanticsNodes().isEmpty())
    }
}
