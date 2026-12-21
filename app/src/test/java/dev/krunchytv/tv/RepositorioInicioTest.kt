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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.crypto.spec.SecretKeySpec

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RepositorioInicioTest {

    private val escopoTeste = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun cancelarVerificacoesDoTeste() { escopoTeste.cancel() }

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
        var interceptar: (suspend (RequisicaoHttp) -> RespostaHttpCrua?)? = null
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            interceptar?.invoke(requisicao)?.let { return it }
            check(respostas.isNotEmpty()) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.removeFirst()
        }
    }

    private val transporte = TransporteGravado()
    private val armazenamento = ArmazenamentoMemoria()
    private var agora = 1_000_000L
    private val sessao = SessaoCrunchyroll(
        transporte,
        SessaoSegura(
            armazenamento,
            AesGcmCriptografia(SecretKeySpec(ByteArray(16) { (it + 1).toByte() }, "AES")),
        ),
        "credencial-ficticia", "aparelho-ficticio", { agora }, userAgent = "Teste/1.0",
    )

    private suspend fun entrar() {
        transporte.respostas += json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private suspend fun entrarNoPerfil(perfil: String) {
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"access_token":"acesso-$perfil","refresh_token":"refresh-$perfil","expires_in":600,"account_id":"conta-ficticia","profile_id":"$perfil"}""".toByteArray(),
        )
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun repositorio() = RepositorioCrunchyroll(
        ClienteCrunchyroll(transporte, sessao), sessao, relogio = { agora },
        escopoDeVerificacaoDublados = escopoTeste,
    )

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
        assertEquals(4, fileiras.size)
        assertTrue(fileiras.none { it.id == "dublados" })
        assertEquals("Outro Anime", fileiras.first().animes.single().titulo)
        assertTrue(transporte.pedidos.any { it.url.contains("sort_by=popularity") })
    }

    @Test
    fun inicioRetornaAntesDaChecagemEExpõeSinalDeConclusao() = runBlocking {
        entrar()
        val iniciouTemporadas = CompletableDeferred<Unit>()
        val liberarTemporadas = CompletableDeferred<Unit>()
        transporte.interceptar = { pedido ->
            when {
                pedido.url.contains("/home_feed") -> json("catalogo/home_feed_vazio.json")
                pedido.url.contains("/seasons?") -> {
                    iniciouTemporadas.complete(Unit)
                    liberarTemporadas.await()
                    json("catalogo/temporadas_especial_ptbr.json")
                }
                pedido.url.contains("/discover/browse") -> json("catalogo/browse.json")
                else -> null
            }
        }
        val repo = repositorio()

        val iniciais = withTimeout(1_000) { repo.fileirasInicio() }
        val esperaPronta = async { repo.aguardarDubladosProntos() }
        withTimeout(1_000) { iniciouTemporadas.await() }
        assertFalse(esperaPronta.isCompleted)
        assertEquals(4, iniciais.size)

        liberarTemporadas.complete(Unit)
        withTimeout(1_000) { esperaPronta.await() }
    }

    @Test
    fun aguardarAntesDaPrimeiraCargaEsperaOInicioReal() = runBlocking {
        entrar()
        val repo = repositorio()
        val espera = async { repo.aguardarDubladosProntos() }
        assertFalse(espera.isCompleted)

        transporte.respostas += json("catalogo/home_feed_vazio.json")
        repeat(5) { transporte.respostas += json("catalogo/browse.json") }
        repo.fileirasInicio()

        withTimeout(3_000) { espera.await() }
    }

    @Test
    fun falhaNaVerificacaoVoltaNaProximaCargaDepoisDeCincoMinutos() = runBlocking {
        entrar()
        var tentativasTemporada = 0
        transporte.interceptar = { pedido ->
            when {
                pedido.url.contains("/home_feed") -> json("catalogo/home_feed_vazio.json")
                pedido.url.contains("/discover/browse") -> json("catalogo/browse.json")
                pedido.url.contains("/series/serie-2/seasons") -> {
                    tentativasTemporada++
                    if (tentativasTemporada == 1) RespostaHttpCrua(500, ByteArray(0))
                    else json("catalogo/temporadas_audio_ja_primeira.json")
                }
                pedido.url.contains("/seasons/") -> json("catalogo/episodios_versions.json")
                else -> null
            }
        }
        val repo = repositorio()

        repo.fileirasInicio()
        withTimeout(3_000) { repo.aguardarDubladosProntos() }
        assertEquals(1, tentativasTemporada)

        repo.fileirasInicio()
        repo.aguardarDubladosProntos()
        assertEquals(1, tentativasTemporada)

        agora += 5L * 60_000 + 1
        repo.fileirasInicio()
        repo.aguardarDubladosProntos()
        assertEquals(2, tentativasTemporada)
        transporte.interceptar = null
    }

    @Test
    fun cachePersistidoMontaDubladosNaAberturaAntesDeMaratonar() = runBlocking {
        entrar()
        val candidato = dev.krunchytv.tv.dados.Anime(
            id = "serie-2", titulo = "Outro Anime", sinopse = "", ano = 0, generos = emptyList(),
            classificacao = "", dublado = false, episodioNovo = false, poster = "", paisagem = "",
        )
        transporte.respostas += json("catalogo/temporadas_audio_ja_primeira.json")
        transporte.respostas += json("catalogo/episodios_versions.json")
        repositorio().verificarCandidatosDublados(listOf(candidato))
        transporte.respostas += json("catalogo/home_feed_vazio.json")
        repeat(5) { transporte.respostas += json("catalogo/browse.json") }

        val fileiras = RepositorioCrunchyroll(
            ClienteCrunchyroll(transporte, sessao), sessao, relogio = { agora },
            escopoDeVerificacaoDublados = escopoTeste,
        ).fileirasInicio()

        assertTrue(fileiras.any { it.id == "dublados" && it.animes.any { anime -> anime.id == "serie-2" } })
        assertTrue(fileiras.indexOfFirst { it.id == "dublados" } < fileiras.indexOfFirst { it.id == "maratonar" })
    }

    @Test
    fun inicioBuscaSoUmaPaginaAdicionalQuandoAprovadosSaoMenosDeOito() = runBlocking {
        entrar()
        var paginaDois = 0
        transporte.interceptar = { pedido ->
            when {
                pedido.url.contains("/home_feed") -> json("catalogo/home_feed_vazio.json")
                pedido.url.contains("is_dubbed=true") && pedido.url.contains("start=28") -> {
                    paginaDois++
                    json("catalogo/browse.json")
                }
                pedido.url.contains("/discover/browse") -> json("catalogo/browse.json")
                pedido.url.contains("/seasons?") -> json("catalogo/temporadas_audio_ja_primeira.json")
                pedido.url.contains("/episodes?") -> json("catalogo/episodios_so_en_primeira.json")
                else -> null
            }
        }
        val repo = repositorio()

        repo.fileirasInicio()
        repo.aguardarDubladosProntos()
        repo.fileirasInicio()
        repo.aguardarDubladosProntos()

        assertEquals(1, paginaDois)
        transporte.interceptar = null
    }

    @Test
    fun trocaDePerfilDuranteOLoteLiberaOAnteriorEConcluiONovo() = runBlocking {
        entrarNoPerfil("perfil-a")
        val primeiraTemporadaIniciada = CompletableDeferred<Unit>()
        var pedidosTemporada = 0
        transporte.interceptar = { pedido ->
            when {
                pedido.url.contains("/home_feed") -> json("catalogo/home_feed_vazio.json")
                pedido.url.contains("/discover/browse") -> json("catalogo/browse.json")
                pedido.url.contains("/cms/series/serie-nova?") -> RespostaHttpCrua(
                    200,
                    """{"data":[{"id":"serie-nova","title":"Série nova"}]}""".toByteArray(),
                )
                pedido.url.contains("/series/serie-nova/seasons") -> RespostaHttpCrua(
                    200, """{"data":[]}""".toByteArray(),
                )
                pedido.url.contains("/series/serie-2/seasons") -> {
                    pedidosTemporada++
                    if (pedidosTemporada == 1) {
                        primeiraTemporadaIniciada.complete(Unit)
                        kotlinx.coroutines.awaitCancellation()
                    } else json("catalogo/temporadas_audio_ja_primeira.json")
                }
                pedido.url.contains("/seasons/temporada-regular/episodes") -> json("catalogo/episodios_versions.json")
                else -> null
            }
        }
        val repo = repositorio()

        repo.fileirasInicio()
        withTimeout(2_000) { primeiraTemporadaIniciada.await() }
        val loteAntigo = repo.javaClass.getDeclaredField("jobLoteDublados").apply { isAccessible = true }
            .get(repo) as kotlinx.coroutines.Job
        transporte.respostas += RespostaHttpCrua(
            200,
            """{"access_token":"acesso-perfil-b","refresh_token":"refresh-perfil-b","expires_in":600,"account_id":"conta-ficticia","profile_id":"perfil-b"}""".toByteArray(),
        )
        sessao.trocarPerfil("perfil-b")
        assertEquals("serie-nova", withTimeout(2_000) { repo.anime("serie-nova").id })
        withTimeout(2_000) { while (!loteAntigo.isCompleted) kotlinx.coroutines.delay(5) }
        withTimeout(3_000) { repo.aguardarDubladosProntos() }

        assertEquals(1, pedidosTemporada)
        transporte.interceptar = null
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
