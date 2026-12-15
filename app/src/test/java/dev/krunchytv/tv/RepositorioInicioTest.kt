package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.RequisicaoHttp
import dev.krunchytv.tv.dados.RepositorioCrunchyroll
import dev.krunchytv.tv.dados.RespostaHttpCrua
import dev.krunchytv.tv.dados.SessaoCrunchyroll
import dev.krunchytv.tv.dados.SessaoSegura
import dev.krunchytv.tv.dados.TransporteHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioInicioTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String) = RespostaHttpCrua(200, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    private class TransporteGravado : TransporteHttp {
        val respostas = ArrayDeque<RespostaHttpCrua>()
        val pedidos = mutableListOf<RequisicaoHttp>()
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            check(respostas.isNotEmpty()) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.removeFirst()
        }
    }

    private val transporte = TransporteGravado()
    private var agora = 1_000_000L
    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(
            ArmazenamentoMemoria(),
            AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        ),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun repositorio() = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)

    @Test
    fun continuarMontaAnimeEEpisodioComProgresso() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history.json")
        transporte.respostas += json("catalogo/serie.json")
        val item = repositorio().continuar().single()
        assertEquals("serie-1", item.anime.id)
        assertEquals("Anime Fictício", item.anime.titulo)
        assertEquals("Sinopse fictícia do anime.", item.anime.sinopse)
        assertEquals("https://static.crunchyroll.com/assets/wide/serie-1.jpg", item.anime.paisagem)
        assertEquals(300, item.episodio.progressoSeg)
        assertEquals(1440, item.episodio.duracaoSeg)
        assertTrue(transporte.pedidos.last().url.contains("/content/v2/cms/series/serie-1"))
    }

    @Test
    fun continuarUsaDuracaoDoEpisodeMetadataEPulaOsSemProgresso() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_real.json")
        transporte.respostas += json("up_next_vazio.json")
        transporte.respostas += json("catalogo/serie.json")

        val item = repositorio().continuar().single()

        assertEquals(1440, item.episodio.duracaoSeg)
        assertEquals(300, item.episodio.progressoSeg)
        assertEquals(4, item.episodio.numero)
        assertEquals(1, transporte.pedidos.count { it.url.contains("/content/v2/cms/series/") })
    }

    @Test
    fun continuarMostraOProximoEpisodioQuandoOTerminou() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_terminado.json")
        transporte.respostas += json("up_next_serie1.json")
        transporte.respostas += json("catalogo/serie.json")

        val item = repositorio().continuar().single()

        assertEquals("serie-1", item.anime.id)
        assertEquals("ep-2-nova", item.episodio.id)
        assertEquals(0, item.episodio.progressoSeg)
        assertTrue(transporte.pedidos.any { it.url.contains("/up_next/ep-1") })
    }

    @Test
    fun continuarMantemAOrdemDoHistoricoELeJanelaMaior() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_ordem.json")
        transporte.respostas += json("catalogo/serie.json")
        transporte.respostas += json("catalogo/serie_2.json")

        val lista = repositorio().continuar()

        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.anime.id })
        assertTrue(transporte.pedidos.first { it.url.contains("watch-history") }.url.contains("page_size=100"))
    }

    @Test
    fun continuarDeduplicaPorSerie() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_dois.json")
        transporte.respostas += json("catalogo/serie.json")

        val lista = repositorio().continuar()

        assertEquals(1, lista.size)
        assertEquals("serie-1", lista.single().anime.id)
    }

    @Test
    fun continuarNaoMostraUpNextDeOutraSerie() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_terminado.json")
        transporte.respostas += json("up_next_outra_serie.json")

        val lista = repositorio().continuar()

        assertTrue(lista.isEmpty())
        assertTrue(transporte.pedidos.none { it.url.contains("/cms/series/") })
    }

    @Test
    fun continuarNaoMostraUpNextRepetido() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_terminado.json")
        transporte.respostas += json("up_next_repetido.json")

        assertTrue(repositorio().continuar().isEmpty())
    }

    @Test
    fun continuarContaSoCartoesValidos() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_muitos_terminados.json")
        repeat(8) { transporte.respostas += json("up_next_vazio.json") }
        transporte.respostas += json("catalogo/serie_2.json")

        val lista = repositorio().continuar()

        assertEquals(1, lista.size)
        assertEquals("serie-2", lista.single().anime.id)
    }

    @Test
    fun fileirasDaHomeUsamOBrowse() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/home_feed_vazio.json")
        repeat(5) { transporte.respostas += json("catalogo/browse.json") }
        val fileiras = repositorio().fileirasInicio()
        assertEquals(5, fileiras.size)
        assertEquals("Outro Anime", fileiras.first().animes.single().titulo)
        assertTrue(transporte.pedidos.any { it.url.contains("sort_by=popularity") })
    }

    @Test
    fun emAltaSegueOlinkDoHomeFeed() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/home_feed.json")
        repeat(5) { transporte.respostas += json("catalogo/browse.json") }

        val fileiras = repositorio().fileirasInicio()

        assertEquals("em-alta", fileiras.first().id)
        assertTrue(transporte.pedidos.any { it.url.contains("/home_feed") })
        assertTrue(transporte.pedidos.any { it.url.contains("destaque=home") })
    }

    @Test
    fun fileirasPropagamErroQuandoTodasFalham() = runBlocking {
        entrar()
        repeat(5) { transporte.respostas += RespostaHttpCrua(401, ByteArray(0)) }
        val erro = runCatching { repositorio().fileirasInicio() }.exceptionOrNull()
        assertEquals(CodigoErro.SESSAO, (erro as ErroDados).codigo)
    }

    @Test
    fun fileirasMostramParcialQuandoAlgumaFalha() = runBlocking {
        entrar()
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))
        transporte.respostas += json("catalogo/browse.json")
        repeat(3) { transporte.respostas += RespostaHttpCrua(500, ByteArray(0)) }
        assertEquals(1, repositorio().fileirasInicio().size)
    }

    @Test
    fun jsonInvalidoViraRespostaInvalida() = runBlocking {
        entrar()
        repeat(5) { transporte.respostas += RespostaHttpCrua(200, "nao-json".toByteArray()) }
        val erro = runCatching { repositorio().fileirasInicio() }.exceptionOrNull()
        assertEquals(CodigoErro.RESPOSTA_INVALIDA, (erro as ErroDados).codigo)
    }
    @Test
    fun fileirasDeduplicamIdsRepetidos() = runBlocking {
        entrar()
        repeat(5) { transporte.respostas += json("catalogo/browse_repetido.json") }
        val fileiras = repositorio().fileirasInicio()
        assertTrue(fileiras.isNotEmpty())
        assertTrue(fileiras.all { fila -> fila.animes.map { it.id }.distinct().size == fila.animes.size })
    }
    @Test
    fun generosDeduplicamIds() = runBlocking {
        entrar()
        transporte.respostas += json("auth/categorias_repetidas.json")
        assertEquals(1, repositorio().generos().size)
    }

    @Test
    fun generosLeemTituloDALocalizacaoEImagemQueCobreOCard() = runBlocking {
        entrar()
        transporte.respostas += json("auth/categorias.json")

        val generos = repositorio().generos()

        assertEquals(listOf("action", "drama"), generos.map { it.id })
        assertEquals(listOf("Ação", "Drama"), generos.map { it.nome })
        assertEquals(
            "https://static.crunchyroll.com/assets/acao-640.jpg",
            generos.first().imagem,
        )
    }

    @Test
    fun crunchylistasDeduplicamIds() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/custom_lists_repetidas.json")
        transporte.respostas += json("catalogo/custom_list_itens.json")
        transporte.respostas += json("catalogo/custom_list_itens.json")
        assertEquals(1, repositorio().crunchylistas().size)
    }
}