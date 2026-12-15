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

/**
 * Minha lista e histórico da conta: a watchlist pode trazer o episódio em andamento
 * (não a série), o histórico precisa paginar até o total e as imagens nunca podem
 * ficar vazias quando o painel tem miniatura ou wide.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioContaTest {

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

    private fun repositorio(tamanhoPagina: Int = 100) =
        RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao, tamanhoPagina = tamanhoPagina)

    @Test
    fun minhaListaResolveEpisodioParaSerieComImagem() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val lista = repositorio().minhaLista()

        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.id })
        assertEquals("Anime Fictício", lista.first().titulo)
        assertEquals("https://static.crunchyroll.com/assets/poster/serie-1.jpg", lista.first().poster)
        assertEquals("https://static.crunchyroll.com/assets/wide/serie-1.jpg", lista.first().paisagem)
        assertTrue(lista.all { it.poster.isNotBlank() && it.paisagem.isNotBlank() })
        assertTrue(transporte.pedidos.any { it.url.contains("/content/v2/cms/conta-ficticia/objects/serie-1,serie-2") })
        assertTrue(transporte.pedidos.any { it.url.contains("/objects/") && it.url.contains("locale=pt-BR") })
    }

    @Test
    fun minhaListaUsaPainelQuandoOsObjetosFalham() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val lista = repositorio().minhaLista()

        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.id })
        assertTrue(lista.all { it.poster.isNotBlank() })
    }

    @Test
    fun minhaListaRepassa429DosObjetos() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += RespostaHttpCrua(429, ByteArray(0))

        val erro = runCatching { repositorio().minhaLista() }.exceptionOrNull()

        assertEquals(CodigoErro.LIMITE, (erro as ErroDados).codigo)
    }

    @Test
    fun minhaListaRepassaSessaoExpiradaDosObjetos() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += RespostaHttpCrua(403, ByteArray(0))

        val erro = runCatching { repositorio().minhaLista() }.exceptionOrNull()

        assertEquals(CodigoErro.SESSAO, (erro as ErroDados).codigo)
    }

    @Test
    fun alternarMinhaListaParaNaPaginaQueTemOAnime() = runBlocking {
        entrar()
        // Página 1 cheia, sem o alvo; página 2 tem o alvo: não pode pedir a página 3.
        transporte.respostas += json("catalogo/watchlist_sem_alvo.json")
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio(tamanhoPagina = 2).alternarMinhaLista("serie-1")

        val paginas = transporte.pedidos.filter { it.url.contains("/watchlist?") }
        assertEquals(2, paginas.size)
        assertTrue(paginas[0].url.contains("start=0"))
        assertTrue(paginas[1].url.contains("start=2"))
        assertEquals(1, transporte.pedidos.count { it.metodo == "DELETE" })
    }

    @Test
    fun episodioSemSerieIdNaoViraAnime() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodio_sem_serie.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val lista = repositorio().minhaLista()

        assertEquals(listOf("serie-2"), lista.map { it.id })
    }

    @Test
    fun semImagemHerdaSoAImagemDoPainel() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += json("catalogo/objetos_series_sem_imagem.json")

        val primeiro = repositorio().minhaLista().first { it.id == "serie-1" }

        assertEquals("Anime Fictício", primeiro.titulo)
        assertEquals("https://static.crunchyroll.com/assets/ep/ep-10.jpg", primeiro.poster)
    }

    @Test
    fun watchlistParaNoTetoDePaginas() = runBlocking {
        entrar()
        repeat(10) { indice ->
            val id = "serie-$indice"
            transporte.respostas += RespostaHttpCrua(
                200,
                """{"data":[{"panel":{"id":"$id","title":"Série $id",
                "images":{"poster_tall":[[{"source":"https://static.crunchyroll.com/assets/poster/$id.jpg"}]]}}}]}"""
                    .toByteArray(),
            )
        }
        transporte.respostas += RespostaHttpCrua(200, """{"data":[]}""".toByteArray())

        val lista = repositorio(tamanhoPagina = 1).minhaLista()

        assertEquals(10, transporte.pedidos.count { it.url.contains("/watchlist?") })
        assertEquals(10, lista.size)
    }

    @Test
    fun paginaRepetidaNaoDuplicaNemContinua() = runBlocking {
        entrar()
        repeat(3) { transporte.respostas += json("catalogo/watchlist_episodios.json") }
        transporte.respostas += json("catalogo/objetos_series.json")

        val lista = repositorio(tamanhoPagina = 2).minhaLista()

        assertEquals(2, transporte.pedidos.count { it.url.contains("/watchlist?") })
        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.id })
    }

    @Test
    fun alternarMinhaListaAdicionaQuandoNaoEsta() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_sem_alvo.json")
        transporte.respostas += json("catalogo/watchlist_vazia.json")
        transporte.respostas += RespostaHttpCrua(200, ByteArray(0))

        repositorio(tamanhoPagina = 2).alternarMinhaLista("serie-1")

        assertEquals(1, transporte.pedidos.count { it.metodo == "POST" && it.url.contains("/watchlist") })
    }

    @Test
    fun itemComParentIdUsaASerieDoParent() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_parent.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val historico = repositorio().historico()

        assertEquals(listOf("serie-1"), historico.map { it.id })
        assertEquals("https://static.crunchyroll.com/assets/poster/serie-1.jpg", historico.single().poster)
    }

    @Test
    fun minhaListaVaziaNaoBuscaObjetos() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_vazia.json")

        assertTrue(repositorio().minhaLista().isEmpty())
        assertTrue(transporte.pedidos.none { it.url.contains("/objects/") })
    }

    @Test
    fun minhaListaPaginaAteAPaginaVazia() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watchlist_episodios.json")
        transporte.respostas += json("catalogo/watchlist_vazia.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val lista = repositorio(tamanhoPagina = 2).minhaLista()

        assertEquals(listOf("serie-1", "serie-2"), lista.map { it.id })
        val paginas = transporte.pedidos.filter { it.url.contains("/watchlist?") }
        assertEquals(2, paginas.size)
        assertTrue(paginas[0].url.contains("start=0"))
        assertTrue(paginas[1].url.contains("start=2"))
    }

    @Test
    fun historicoCarregaUmaPaginaPorVez() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_pagina1.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val primeira = repositorio(tamanhoPagina = 2).historico()

        assertEquals(listOf("serie-1", "serie-2"), primeira.map { it.id })
        val paginas = transporte.pedidos.filter { it.url.contains("/watch-history?") }
        assertEquals(1, paginas.size)
        assertTrue(paginas.single().url.contains("page=1"))
        assertEquals("https://static.crunchyroll.com/assets/poster/serie-1.jpg", primeira.first().poster)
    }

    @Test
    fun historicoDaSegundaPaginaPedePage2() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history_pagina2.json")
        transporte.respostas += json("catalogo/objetos_series.json")

        val segunda = repositorio(tamanhoPagina = 2).historico(2)

        assertEquals(listOf("serie-1"), segunda.map { it.id })
        assertTrue(transporte.pedidos.single { it.url.contains("/watch-history?") }.url.contains("page=2"))
    }

    @Test
    fun historicoUsaPainelQuandoOsObjetosFalham() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/watch_history.json")
        transporte.respostas += RespostaHttpCrua(500, ByteArray(0))

        val item = repositorio().historico().single()

        assertEquals("serie-1", item.id)
        assertEquals("https://static.crunchyroll.com/assets/ep/ep-1.jpg", item.poster)
    }

    @Test
    fun crunchylistaUsaWideQuandoNaoTemPoster() = runBlocking {
        entrar()
        transporte.respostas += json("catalogo/custom_lists.json")
        transporte.respostas += json("catalogo/custom_list_itens.json")

        val anime = repositorio().crunchylistas().single().animes.single()

        assertEquals("https://static.crunchyroll.com/assets/wide/serie-2.jpg", anime.poster)
    }

    @Test
    fun generoUsaImagemLowQuandoNaoTemBackground() = runBlocking {
        entrar()
        transporte.respostas += json("auth/categorias_low.json")

        assertEquals(
            "https://static.crunchyroll.com/assets/low/acao.jpg",
            repositorio().generos().single().imagem,
        )
    }
}
