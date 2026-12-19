package dev.krunchytv.tv

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.Anime
import dev.krunchytv.tv.dados.BuscaAniList
import dev.krunchytv.tv.dados.Episodio
import dev.krunchytv.tv.dados.Repositorio
import dev.krunchytv.tv.dados.RepositorioFalso
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.TipoBuscaAniList
import dev.krunchytv.tv.ui.KrunchyTVTheme
import dev.krunchytv.tv.ui.TelaAnime
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-xhdpi")
class Ui0912Lote3Test {

    @get:Rule
    val regra = createAndroidComposeRule<ComponentActivity>()

    private fun repositorio(): RepositorioFalso {
        val contexto = ApplicationProvider.getApplicationContext<Context>()
        return RepositorioFalso { nome -> contexto.assets.open(nome).bufferedReader().use { it.readText() } }
    }

    private fun pressionar(tecla: Key, vezes: Int = 1) {
        repeat(vezes) {
            regra.onRoot().performKeyInput {
                keyDown(tecla)
                keyUp(tecla)
            }
            regra.mainClock.advanceTimeBy(80L)
            regra.waitForIdle()
            regra.mainClock.advanceTimeBy(260L)
            regra.waitForIdle()
        }
    }

    @Test
    fun item1_cardDeInformacoesSempreMostraDescricaoDaSerieENaoDoEpisodio() {
        val base = repositorio()
        val sinopseSerie = "SINOPSE_DA_SERIE_ONE_PIECE_OFICIAL"
        val sinopseEpisodio = "SINOPSE_DO_EPISODIO_1180_NAO_DEVE_APARECER_NA_SERIE"
        val repo = object : Repositorio by base {
            override suspend fun anime(id: String): Anime =
                base.anime(id).copy(sinopse = sinopseSerie)

            override suspend fun episodios(animeId: String): List<Episodio> =
                base.episodios(animeId).mapIndexed { i, ep ->
                    if (i == 0) ep.copy(progressoSeg = 300, sinopse = sinopseEpisodio) else ep
                }

            override suspend fun episodiosDaTemporada(animeId: String, temporada: Int): List<Episodio> =
                episodios(animeId).filter { it.temporada == temporada }
        }

        regra.mainClock.autoAdvance = false
        regra.setContent {
            KrunchyTVTheme {
                TelaAnime(
                    repositorio = repo,
                    animeId = "113415",
                    aoAbrirPlayer = { _, _ -> },
                )
            }
        }
        regra.mainClock.advanceTimeBy(800L)
        regra.waitForIdle()

        // 1) Abre o Card de informações (botão detalhes) e verifica que mostra a sinopse da SÉRIE.
        pressionar(Key.DirectionRight, vezes = 2)
        regra.onNodeWithTag("botao:detalhes").assertIsFocused()
        pressionar(Key.DirectionCenter)
        regra.onNodeWithTag("anime:detalhes").assertIsDisplayed()
        val dentroDetalhes = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("anime:detalhes"))
        assertTrue(
            "Descrição da série deve aparecer no Card de informações",
            regra.onAllNodes(androidx.compose.ui.test.hasText(sinopseSerie) and dentroDetalhes).fetchSemanticsNodes().isNotEmpty(),
        )
        assertTrue(
            "Descrição do episódio não deve substituir a da série no Card de informações",
            regra.onAllNodes(androidx.compose.ui.test.hasText(sinopseEpisodio) and dentroDetalhes).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun item2_buscaPersonagensPorAnimeTrazPrincipaisMainPrimeiroESemDadosPessoais() = runBlocking {
        var corpoEnviado = ""
        val respostaJson = JSONObject()
            .put(
                "data",
                JSONObject()
                    .put(
                        "Page",
                        JSONObject().put(
                            "characters",
                            org.json.JSONArray()
                                .put(
                                    JSONObject()
                                        .put("name", JSONObject().put("full", "Edward Newgate"))
                                        .put("image", JSONObject().put("large", "https://s4.anilist.co/file/wb.png"))
                                        .put(
                                            "media",
                                            JSONObject().put(
                                                "edges",
                                                org.json.JSONArray().put(
                                                    JSONObject()
                                                        .put("characterRole", "SUPPORTING")
                                                        .put(
                                                            "node",
                                                            JSONObject()
                                                                .put("format", "TV")
                                                                .put("startDate", JSONObject().put("year", 1999))
                                                                .put("title", JSONObject().put("english", "One Piece").put("romaji", "ONE PIECE")),
                                                        ),
                                                ),
                                            ),
                                        ),
                                ),
                        ),
                    )
                    .put(
                        "obras",
                        JSONObject().put(
                            "media",
                            org.json.JSONArray().put(
                                JSONObject()
                                    .put("format", "TV")
                                    .put("startDate", JSONObject().put("year", 1999))
                                    .put("title", JSONObject().put("english", "One Piece").put("romaji", "ONE PIECE"))
                                    .put(
                                        "characters",
                                        JSONObject().put(
                                            "edges",
                                            org.json.JSONArray()
                                                .put(
                                                    JSONObject()
                                                        .put("role", "SUPPORTING")
                                                        .put(
                                                            "node",
                                                            JSONObject()
                                                                .put("name", JSONObject().put("full", "Shanks"))
                                                                .put("image", JSONObject().put("large", "https://s4.anilist.co/file/shanks.png")),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("role", "MAIN")
                                                        .put(
                                                            "node",
                                                            JSONObject()
                                                                .put("name", JSONObject().put("full", "Monkey D. Luffy"))
                                                                .put("image", JSONObject().put("large", "https://s4.anilist.co/file/luffy.png")),
                                                        ),
                                                )
                                                .put(
                                                    JSONObject()
                                                        .put("role", "MAIN")
                                                        .put(
                                                            "node",
                                                            JSONObject()
                                                                .put("name", JSONObject().put("full", "Roronoa Zoro"))
                                                                .put("image", JSONObject().put("large", "https://s4.anilist.co/file/zoro.png")),
                                                        ),
                                                ),
                                        ),
                                    ),
                            ),
                        ),
                    ),
            )
            .toString()

        val busca = BuscaAniList(
            transporte = { corpo ->
                corpoEnviado = corpo
                RespostaHttpCrua(200, respostaJson.toByteArray())
            },
        )

        val resultados = busca.buscar("One Piece", TipoBuscaAniList.PERSONAGEM)

        // Verifica consulta pública com ordenação por ROLE e FAVOURITES_DESC, sem dado pessoal.
        val reqJson = JSONObject(corpoEnviado)
        val query = reqJson.getString("query")
        assertTrue(query.contains("ROLE"))
        assertTrue(query.contains("FAVOURITES_DESC"))
        assertEquals("One Piece", reqJson.getJSONObject("variables").getString("busca"))

        // MAIN da obra vêm primeiro, depois SUPPORTING da obra, depois o restante.
        assertEquals(
            listOf("Monkey D. Luffy", "Roronoa Zoro", "Shanks", "Edward Newgate"),
            resultados.map { it.nome },
        )
    }
}
