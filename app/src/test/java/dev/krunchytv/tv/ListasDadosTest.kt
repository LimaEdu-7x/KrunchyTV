package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.ErroDados
import dev.krunchytv.tv.dados.LimitesListas
import dev.krunchytv.tv.dados.avisoDeErro
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Camada de dados das listas: Minha lista explícita, Crunchylistas completas, limites e 404. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ListasDadosTest {

    private val conta = ContaFalsaListas()

    private fun codigoDe(bloco: () -> Unit): CodigoErro? =
        (runCatching(bloco).exceptionOrNull() as? ErroDados)?.codigo

    // ---------------------------------------------------------------- M1: Minha lista explícita

    @Test
    fun adicionarOQueJaEstaEhSucessoSemEnviarNada() = runBlocking {
        conta.entrar()
        conta.watchlist += "serie-1"

        conta.repositorio().adicionarNaMinhaLista("serie-1")

        assertEquals(listOf("serie-1"), conta.watchlist)
        assertEquals(0, conta.contar("POST", "/watchlist"))
    }

    @Test
    fun adicionarOQueNaoEstaEnviaUmPost() = runBlocking {
        conta.entrar()

        conta.repositorio().adicionarNaMinhaLista("serie-1")

        assertEquals(listOf("serie-1"), conta.watchlist)
        assertEquals(1, conta.contar("POST", "/watchlist"))
    }

    @Test
    fun removerOQueJaSaiuEhSucessoSemEnviarNada() = runBlocking {
        conta.entrar()

        conta.repositorio().removerDaMinhaLista("serie-1")

        assertEquals(0, conta.contar("DELETE", "/watchlist"))
    }

    @Test
    fun removerOQueEstaEnviaUmDelete() = runBlocking {
        conta.entrar()
        conta.watchlist += "serie-1"

        conta.repositorio().removerDaMinhaLista("serie-1")

        assertTrue(conta.watchlist.isEmpty())
        assertEquals(1, conta.contar("DELETE", "/watchlist/serie-1"))
    }

    @Test
    fun removerComDelete404DepoisDeVerNaListaEhSucesso() = runBlocking {
        conta.entrar()
        conta.watchlist += "serie-1"
        // Outro aparelho tirou a série entre a leitura e o DELETE.
        conta.falhar = { if (it.metodo == "DELETE") 404 else null }

        conta.repositorio().removerDaMinhaLista("serie-1")
    }

    @Test
    fun doisAdicionarsSeguidosDoMesmoAnimeEnviamUmPostSo() = runBlocking {
        conta.entrar()
        val repositorio = conta.repositorio()
        val portao = CompletableDeferred<Unit>()
        // A primeira leitura da watchlist fica presa: sem serializar, o segundo pedido leria "ausente" também.
        conta.antes = { if (it.metodo == "GET" && it.url.contains("/watchlist")) portao.await() }

        val chamadas = listOf(
            async { repositorio.adicionarNaMinhaLista("serie-1") },
            async { repositorio.adicionarNaMinhaLista("serie-1") },
        )
        kotlinx.coroutines.yield()
        portao.complete(Unit)
        chamadas.awaitAll()

        assertEquals(listOf("serie-1"), conta.watchlist)
        assertEquals(1, conta.contar("POST", "/watchlist"))
    }

    @Test
    fun adicionarERemoverRapidosTerminamNaOrdemPedida() = runBlocking {
        conta.entrar()
        val repositorio = conta.repositorio()
        val portao = CompletableDeferred<Unit>()
        conta.antes = { if (it.metodo == "GET" && it.url.contains("/watchlist")) portao.await() }

        val chamadas = listOf(
            async { repositorio.adicionarNaMinhaLista("serie-1") },
            async { repositorio.removerDaMinhaLista("serie-1") },
        )
        kotlinx.coroutines.yield()
        portao.complete(Unit)
        chamadas.awaitAll()

        // Marcou e desmarcou: o servidor tem de terminar sem a série.
        assertTrue(conta.watchlist.isEmpty())
    }

    @Test
    fun animesDiferentesNaoEsperamUmPeloOutro() = runBlocking {
        conta.entrar()
        val repositorio = conta.repositorio()

        listOf("a", "b", "c").map { async { repositorio.adicionarNaMinhaLista(it) } }.awaitAll()

        assertEquals(setOf("a", "b", "c"), conta.watchlist.toSet())
    }

    // ---------------------------------------------------------------- B1: 404 é sucesso, cache invalidado

    @Test
    fun apagarListaQueJaFoiApagadaEhSucesso() = runBlocking {
        conta.entrar()

        conta.repositorio().apagarLista("lista-que-sumiu")

        assertEquals(1, conta.contar("DELETE", "/custom-lists/lista-que-sumiu"))
    }

    @Test
    fun apagarListaOutrosErrosContinuamErros() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        conta.falhar = { if (it.metodo == "DELETE") 500 else null }

        val codigo = codigoDe { runBlocking { conta.repositorio().apagarLista("l1") } }

        assertEquals(CodigoErro.SERVIDOR, codigo)
    }

    @Test
    fun removerItemQueJaSaiuDaListaEhSucessoSemDelete() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")

        conta.repositorio().removerDaLista("l1", "outro")

        assertEquals(0, conta.contar("DELETE", "/custom-lists/l1/"))
    }

    @Test
    fun removerItemComDelete404EhSucesso() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        conta.falhar = { if (it.metodo == "DELETE") 404 else null }

        conta.repositorio().removerDaLista("l1", "a")
    }

    @Test
    fun removerItemDeListaApagadaEmOutroAparelhoEhSucesso() = runBlocking {
        conta.entrar()

        conta.repositorio().removerDaLista("lista-que-sumiu", "a")
    }

    @Test
    fun apagarERemoverInvalidamOCacheNoInicioMesmoComErro() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        val repositorio = conta.repositorio()
        repositorio.crunchylistas()
        repositorio.crunchylistas() // do cache
        val leiturasAntes = conta.contar("GET", "/custom-lists")

        conta.falhar = { if (it.metodo == "DELETE") 500 else null }
        runCatching { repositorio.apagarLista("l1") }
        conta.falhar = { null }
        repositorio.crunchylistas()

        assertTrue(conta.contar("GET", "/custom-lists") > leiturasAntes)
    }

    @Test
    fun escritasDeListaInvalidamOCacheNoFim() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        val repositorio = conta.repositorio()
        assertEquals(listOf("a"), repositorio.crunchylistas().single().animes.map { it.id })

        repositorio.adicionarNaLista("l1", "b")
        assertEquals(listOf("a", "b"), repositorio.crunchylistas().single().animes.map { it.id })

        repositorio.removerDaLista("l1", "a")
        assertEquals(listOf("b"), repositorio.crunchylistas().single().animes.map { it.id })

        repositorio.renomearLista("l1", "Outro nome")
        assertEquals("Outro nome", repositorio.crunchylistas().single().titulo)
    }

    // ---------------------------------------------------------------- B2: limites com erro próprio

    @Test
    fun asConstantesDosLimitesFicamParaATela() {
        assertEquals(10, LimitesListas.MAX_LISTAS)
        assertEquals(100, LimitesListas.MAX_SERIES_POR_LISTA)
    }

    @Test
    fun criarListaNoLimiteDeDezDaErroProprioSemEnviarPost() = runBlocking {
        conta.entrar()
        repeat(LimitesListas.MAX_LISTAS) { conta.lista("l$it") }

        val erro = runCatching { conta.repositorio().criarLista("Mais uma") }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.LIMITE_LISTAS, erro.codigo)
        assertEquals(0, conta.contar("POST", "/custom-lists"))
        assertTrue(avisoDeErro(erro).contains("10 listas"))
    }

    @Test
    fun criarListaComNoveListasFunciona() = runBlocking {
        conta.entrar()
        repeat(LimitesListas.MAX_LISTAS - 1) { conta.lista("l$it") }

        val id = conta.repositorio().criarLista("A décima")

        assertEquals(LimitesListas.MAX_LISTAS, conta.listas.size)
        assertTrue(id in conta.listas)
    }

    @Test
    fun adicionarNaListaCheiaDaErroProprioSemEnviarPost() = runBlocking {
        conta.entrar()
        conta.lista("cheia", *Array(LimitesListas.MAX_SERIES_POR_LISTA) { "s$it" })

        val erro = runCatching { conta.repositorio().adicionarNaLista("cheia", "nova") }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.LIMITE_SERIES_LISTA, erro.codigo)
        assertEquals(0, conta.contar("POST", "/custom-lists/cheia"))
        assertTrue(avisoDeErro(erro).contains("100 séries"))
    }

    @Test
    fun listaCheiaContaTodasAsPaginasEAdicionarOQueJaEstaEhSucesso() = runBlocking {
        conta.entrar()
        conta.lista("cheia", *Array(LimitesListas.MAX_SERIES_POR_LISTA) { "s$it" })
        // Páginas de 20: o anime pedido está na última, e já estar lá é sucesso mesmo com a lista cheia.
        conta.repositorio(tamanhoPagina = 20).adicionarNaLista("cheia", "s99")

        assertEquals(0, conta.contar("POST", "/custom-lists/cheia"))
        assertEquals(LimitesListas.MAX_SERIES_POR_LISTA, conta.listas.getValue("cheia").size)
    }

    @Test
    fun adicionarNaListaComNoventaENoveFunciona() = runBlocking {
        conta.entrar()
        conta.lista("quase", *Array(LimitesListas.MAX_SERIES_POR_LISTA - 1) { "s$it" })

        conta.repositorio().adicionarNaLista("quase", "nova")

        assertEquals(LimitesListas.MAX_SERIES_POR_LISTA, conta.listas.getValue("quase").size)
    }

    // ---------------------------------------------------------------- B3/B4: leitura completa, 2 por vez, índice

    private fun semear(n: Int, itensPorLista: Int = 3) {
        (1..n).forEach { i -> conta.lista("l$i", *Array(itensPorLista) { "l$i-s$it" }) }
    }

    @Test
    fun crunchylistasLeTodasAsPaginasDeCadaLista() = runBlocking {
        conta.entrar()
        conta.lista("grande", *Array(45) { "s$it" })

        val listas = conta.repositorio(tamanhoPagina = 20).crunchylistas()

        assertEquals(45, listas.single().animes.size)
        assertEquals(3, conta.contar("GET", "/custom-lists/grande"))
    }

    @Test
    fun crunchylistasLeNoMaximoDuasListasAoMesmoTempo() = runBlocking {
        conta.entrar()
        semear(6)

        val listas = conta.repositorio().crunchylistas()

        assertEquals(6, listas.size)
        assertEquals(2, conta.maxEmVoo)
    }

    @Test
    fun crunchylistasParaNo429EDeixaDeLerAsOutras() = runBlocking {
        conta.entrar()
        semear(6)
        conta.falhar = { if (it.metodo == "GET" && it.url.contains("/custom-lists/l2")) 429 else null }
        val repositorio = conta.repositorio()

        val erro = runCatching { repositorio.crunchylistas() }.exceptionOrNull() as ErroDados

        assertEquals(CodigoErro.LIMITE, erro.codigo)
        assertTrue(conta.contar("GET", "/custom-lists/l") <= 2)
        // Nada guardado: passado o limite, a próxima chamada lê de novo e termina.
        conta.falhar = { null }
        assertEquals(6, repositorio.crunchylistas().size)
    }

    @Test
    fun listasDoAnimeUsaOQueJaFoiLidoSemNovasLeituras() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a", "b")
        conta.lista("l2", "c")
        conta.lista("l3", "a")
        val repositorio = conta.repositorio()
        repositorio.crunchylistas()
        val leituras = conta.pedidos.size

        assertEquals(listOf("l1", "l3"), repositorio.listasDoAnime("a"))
        assertEquals(emptyList<String>(), repositorio.listasDoAnime("zzz"))
        assertEquals(leituras, conta.pedidos.size)
    }

    @Test
    fun abrirAPaginaDeNovoNaoReleTudoMasORelogioVenceOCache() = runBlocking {
        conta.entrar()
        semear(4)
        val repositorio = conta.repositorio()

        repositorio.listasDoAnime("l1-s0")
        val primeira = conta.pedidos.size
        conta.agora += 61_000 // o cache curto das listas já venceu, o índice ainda não
        repositorio.listasDoAnime("l2-s0")
        repositorio.listasDoAnime("l3-s0")
        assertEquals(primeira, conta.pedidos.size)

        conta.agora += 300_000
        repositorio.listasDoAnime("l1-s0")
        assertTrue(conta.pedidos.size > primeira)
    }

    @Test
    fun escritaEmListaInvalidaOIndice() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        conta.lista("l2")
        val repositorio = conta.repositorio()
        assertEquals(listOf("l1"), repositorio.listasDoAnime("a"))

        repositorio.adicionarNaLista("l2", "a")
        assertEquals(listOf("l1", "l2"), repositorio.listasDoAnime("a"))

        repositorio.removerDaLista("l1", "a")
        assertEquals(listOf("l2"), repositorio.listasDoAnime("a"))

        repositorio.apagarLista("l2")
        assertEquals(emptyList<String>(), repositorio.listasDoAnime("a"))
    }

    @Test
    fun leituraEmVooQueTerminaDepoisDeUmaEscritaNaoGuardaOEstadoVelho() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a")
        conta.lista("l2")
        val repositorio = conta.repositorio()
        val portao = CompletableDeferred<Unit>()
        var preso = false
        conta.depois = {
            if (!preso && it.metodo == "GET" && it.url.contains("/custom-lists/l2")) {
                preso = true
                portao.await() // l2 já foi lida (vazia) e a entrega está presa
            }
        }

        val leitura = async { repositorio.crunchylistas() }
        while (!preso) kotlinx.coroutines.yield()
        repositorio.adicionarNaLista("l2", "a") // a escrita começa e termina com a leitura presa
        portao.complete(Unit)
        leitura.await()

        // A leitura que voltou depois da escrita não pode ter ido para o cache: esta lê de novo.
        assertEquals(listOf("a"), repositorio.crunchylistas().first { it.id == "l2" }.animes.map { it.id })
        assertEquals(listOf("l1", "l2"), repositorio.listasDoAnime("a"))
    }

    // ---------------------------------------------------------------- escritas de lista serializadas por lista

    @Test
    fun duasAdicoesDoMesmoAnimeNaMesmaListaEnviamUmPostSo() = runBlocking {
        conta.entrar()
        conta.lista("l1")
        val repositorio = conta.repositorio()

        listOf(async { repositorio.adicionarNaLista("l1", "a") }, async { repositorio.adicionarNaLista("l1", "a") }).awaitAll()

        assertEquals(1, conta.contar("POST", "/custom-lists/l1"))
        assertEquals(listOf("a"), conta.listas.getValue("l1"))
    }

    @Test
    fun duasAdicoesJuntasNaoFuramOLimiteDeCem() = runBlocking {
        conta.entrar()
        conta.lista("l1", *Array(LimitesListas.MAX_SERIES_POR_LISTA - 1) { "s$it" })
        val repositorio = conta.repositorio()

        val r = listOf("novo1", "novo2").map { id -> async { runCatching { repositorio.adicionarNaLista("l1", id) } } }.awaitAll()

        assertEquals(LimitesListas.MAX_SERIES_POR_LISTA, conta.listas.getValue("l1").size)
        assertEquals(1, r.count { it.isSuccess })
        assertEquals(CodigoErro.LIMITE_SERIES_LISTA, (r.single { it.isFailure }.exceptionOrNull() as ErroDados).codigo)
    }

    @Test
    fun listasDiferentesNaoEsperamUmaPelaOutra() = runBlocking {
        // Tempo limite: se a l2 ficar atrás da l1 o teste FALHA em 10 s em vez de travar a suíte
        // (o escopo do withTimeout também cancela a escrita presa na l1).
        withTimeout(10_000) {
            conta.entrar()
            conta.lista("l1")
            conta.lista("l2")
            val repositorio = conta.repositorio()
            val portao = CompletableDeferred<Unit>()
            conta.antes = { if (it.metodo == "GET" && it.url.contains("/custom-lists/l1")) portao.await() }

            val presa = async { repositorio.adicionarNaLista("l1", "a") }
            kotlinx.coroutines.yield()
            repositorio.adicionarNaLista("l2", "b") // não pode ficar atrás da l1
            portao.complete(Unit)
            presa.await()

            assertEquals(listOf("b"), conta.listas.getValue("l2"))
        }
    }

    @Test
    fun adicionarComPost409EhSucesso() = runBlocking {
        conta.entrar()
        conta.lista("l1")
        conta.falhar = { if (it.metodo == "POST") 409 else null }

        conta.repositorio().adicionarNaLista("l1", "a")
    }

    @Test
    fun adicionarComOutroErroNoPostContinuaErro() = runBlocking {
        conta.entrar()
        conta.lista("l1")
        conta.falhar = { if (it.metodo == "POST") 500 else null }

        assertEquals(CodigoErro.SERVIDOR, codigoDe { runBlocking { conta.repositorio().adicionarNaLista("l1", "a") } })
    }

    @Test
    fun duasCriacoesJuntasNaoFuramOLimiteDeDez() = runBlocking {
        conta.entrar()
        repeat(LimitesListas.MAX_LISTAS - 1) { conta.lista("l$it") }
        val repositorio = conta.repositorio()

        val r = listOf("A", "B").map { t -> async { runCatching { repositorio.criarLista(t) } } }.awaitAll()

        assertEquals(LimitesListas.MAX_LISTAS, conta.listas.size)
        assertEquals(1, r.count { it.isSuccess })
    }

    // ---------------------------------------------------------------- Minha lista: leitura em voo não repovoa o cache velho

    @Test
    fun leituraDaMinhaListaEmVooQueTerminaDepoisDeUmaEscritaNaoGuardaOEstadoVelho() = runBlocking {
        conta.entrar()
        conta.watchlist += "a"
        val repositorio = conta.repositorio()
        val portao = CompletableDeferred<Unit>()
        var preso = false
        conta.depois = {
            if (!preso && it.metodo == "GET" && it.url.contains("/watchlist")) {
                preso = true
                portao.await() // a resposta já saiu com o estado velho (só "a") e a entrega está parada aqui
            }
        }

        val leitura = async { repositorio.minhaLista() }
        while (!preso) kotlinx.coroutines.yield()
        repositorio.adicionarNaMinhaLista("b") // a escrita começa e termina com a leitura presa
        portao.complete(Unit)
        leitura.await()

        // O estado velho que a leitura trouxe não pode estar no cache: esta lê de novo e vê "b".
        assertEquals(listOf("a", "b"), repositorio.minhaLista().map { it.id }.sorted())
    }

    @Test
    fun recentes_itemMaisNovoPeloModifiedAtVemPrimeiro() = runBlocking {
        conta.entrar()
        conta.lista("l1", "primeiro", "segundo", "sem-data")
        conta.datas["primeiro"] = "2026-12-10T10:00:00Z"
        conta.datas["segundo"] = "2026-12-11T10:00:00Z"

        val ids = conta.repositorio().crunchylistas().first { it.id == "l1" }.animes.map { it.id }

        assertEquals(listOf("segundo", "primeiro", "sem-data"), ids)
    }

    @Test
    fun recentes_semDataNoItemMantemAOrdemDaApi() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a", "b", "c")

        val ids = conta.repositorio().crunchylistas().first { it.id == "l1" }.animes.map { it.id }

        assertEquals(listOf("a", "b", "c"), ids)
    }

    @Test
    fun recentes_dataInvalidaContaComoAusenteEVaiParaOFimNaOrdemDaApi() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a", "b", "c", "d")
        conta.datas["a"] = "2026-12-10T10:00:00Z"
        conta.datas["b"] = "data-invalida"
        conta.datas["c"] = "2026-12-11T10:00:00Z"
        conta.datas["d"] = "outra-invalida"

        val ids = conta.repositorio().crunchylistas().first { it.id == "l1" }.animes.map { it.id }

        assertEquals(listOf("c", "a", "b", "d"), ids)
    }

    @Test
    fun recentes_comparaPeloInstanteMesmoComFusoEFracaoDeSegundo() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a", "b", "c")
        conta.datas["a"] = "2026-12-11T10:00:00Z"
        conta.datas["b"] = "2026-12-11T11:30:00+02:00" // 09:30Z: mais antigo que a, apesar de "11:30" > "10:00" como texto
        conta.datas["c"] = "2026-12-11T10:00:00.500Z" // 0,5 s depois de a

        val ids = conta.repositorio().crunchylistas().first { it.id == "l1" }.animes.map { it.id }

        assertEquals(listOf("c", "a", "b"), ids)
    }

    @Test
    fun recentes_datasIguaisMantemAOrdemDaApi() = runBlocking {
        conta.entrar()
        conta.lista("l1", "a", "b", "c")
        conta.datas["a"] = "2026-12-11T10:00:00Z"
        conta.datas["b"] = "2026-12-11T12:00:00+02:00" // mesmo instante de a
        val ids = conta.repositorio().crunchylistas().first { it.id == "l1" }.animes.map { it.id }
        assertEquals(listOf("a", "b", "c"), ids)
    }
}
