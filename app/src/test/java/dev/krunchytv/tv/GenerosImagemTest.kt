package dev.krunchytv.tv

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.krunchytv.tv.dados.AesGcmCriptografia
import dev.krunchytv.tv.dados.ArmazenamentoSeguro
import dev.krunchytv.tv.dados.ClienteCrunchyroll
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
 * Imagem dos gêneros (Ajustes 5, etapa 4).
 *
 * O card de Gêneros lê `Genero.imagem`. A rota real (`/content/v2/discover/categories`)
 * devolve `images.background`/`images.low` no formato do crunchyroll-rs/Crawlora, mas
 * quando vem sem arte o card ficava cinza: aqui o gênero cai no pôster do anime mais
 * popular dele, nunca numa string vazia sem tentativa.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GenerosImagemTest {

    private fun resposta(nome: String): String =
        javaClass.classLoader!!.getResourceAsStream("respostas/$nome")!!.bufferedReader().readText()

    private fun json(nome: String) = RespostaHttpCrua(200, resposta(nome).toByteArray())

    private class ArmazenamentoMemoria : ArmazenamentoSeguro {
        val valores = mutableMapOf<String, String>()
        override fun ler(nome: String): String? = valores[nome]
        override fun gravar(nome: String, valor: String) { valores[nome] = valor }
        override fun apagar(nome: String) { valores.remove(nome) }
    }

    /** Responde pela URL: cada trecho cadastrado vale para os pedidos que o contêm. */
    private class TransporteRoteado : TransporteHttp {
        val respostas = linkedMapOf<String, RespostaHttpCrua>()
        val pedidos = mutableListOf<RequisicaoHttp>()
        override suspend fun executar(requisicao: RequisicaoHttp): RespostaHttpCrua {
            pedidos += requisicao
            val chave = respostas.keys.firstOrNull { requisicao.url.contains(it) }
            check(chave != null) { "Sem resposta gravada para ${requisicao.metodo}" }
            return respostas.getValue(chave)
        }
    }

    private val transporte = TransporteRoteado()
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
        transporte.respostas["/auth/v1/token"] = json("auth/token.json")
        sessao.entrarComSenha("pessoa@example.com", "senha-ficticia")
    }

    private fun repositorio() = RepositorioCrunchyroll(ClienteCrunchyroll(transporte, sessao), sessao)

    @Test
    fun generoSemArteNemAssetUsaOPosterDoAnimeMaisPopularDoGenero() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = RespostaHttpCrua(
            200,
            """{"data":[
                {"id":"harem","slug":"harem","localization":{"title":"Harem"}},
                {"id":"mystery","slug":"mystery","localization":{"title":"Mistério"}}
            ]}""".toByteArray(),
        )
        transporte.respostas["categories=harem"] = json("catalogo/browse.json")
        transporte.respostas["categories=mystery"] = json("catalogo/browse_populares.json")

        val generos = repositorio().generos()

        assertEquals(listOf("harem", "mystery"), generos.map { it.id })
        // Nunca string vazia: cada gênero recebe a arte do anime mais popular dele.
        assertTrue(generos.all { it.imagem.startsWith("https://") })
        assertEquals("https://static.crunchyroll.com/assets/wide/serie-2.jpg", generos[0].imagem)
        // Sem wide: cai no pôster do próprio anime.
        assertEquals("https://static.crunchyroll.com/assets/poster/1.jpg", generos[1].imagem)
        assertTrue(
            transporte.pedidos.any { it.url.contains("sort_by=popularity&categories=harem") },
        )
    }

    @Test
    fun generoComArteDoMuseUsaOAssetAntesDoPoster() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = json("auth/categorias_real_sem_art.json")

        val generos = repositorio().generos()

        // action e drama têm arte original em assets/generos/: nada de browse.
        assertEquals("file:///android_asset/generos/action.webp", generos[0].imagem)
        assertEquals("file:///android_asset/generos/drama.webp", generos[1].imagem)
        assertTrue(transporte.pedidos.none { it.url.contains("/discover/browse") })
    }

    @Test
    fun arteOficialVenceOAsset() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = json("auth/categorias_real_com_art.json")

        val generos = repositorio().generos()

        assertEquals("https://static.crunchyroll.com/assets/cat/acao-640.jpg", generos[0].imagem)
    }

    @Test
    fun os16IdsTemAssetWebpDe960x540Valido() {
        val aplicacao = org.robolectric.RuntimeEnvironment.getApplication()
        for (id in dev.krunchytv.tv.dados.ArteGenero.IDS) {
            val bytes = aplicacao.assets.open("generos/$id.webp").use { it.readBytes() }
            assertTrue("$id.webp vazio", bytes.size > 0)
            // RIFF....WEBP
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
            // O Robolectric não decodifica WebP: lê o tamanho do cabeçalho VP8/VP8L/VP8X.
            val (largura, altura) = dimensoesWebp(bytes) ?: error("$id.webp sem tamanho legível")
            assertEquals("$id.webp largura", 960, largura)
            assertEquals("$id.webp altura", 540, altura)
            assertTrue("$id.webp passou de 100 KB", bytes.size <= 100 * 1024)
        }
        assertEquals(16, dev.krunchytv.tv.dados.ArteGenero.IDS.size)
    }

    /** Largura e altura de um WebP, lendo o chunk VP8 (lossy), VP8L (lossless) ou VP8X. */
    private fun dimensoesWebp(bytes: ByteArray): Pair<Int, Int>? {
        fun byte(posicao: Int) = bytes[posicao].toInt() and 0xFF
        var posicao = 12
        while (posicao + 8 <= bytes.size) {
            val tipo = String(bytes, posicao, 4, Charsets.US_ASCII)
            val tamanho = byte(posicao + 4) or (byte(posicao + 5) shl 8) or
                (byte(posicao + 6) shl 16) or (byte(posicao + 7) shl 24)
            val dados = posicao + 8
            when (tipo) {
                "VP8X" -> return (byte(dados + 4) or (byte(dados + 5) shl 8) or
                    (byte(dados + 6) shl 16)) + 1 to
                    (byte(dados + 7) or (byte(dados + 8) shl 8) or (byte(dados + 9) shl 16)) + 1
                "VP8 " -> return ((byte(dados + 6) or (byte(dados + 7) shl 8)) and 0x3FFF) to
                    ((byte(dados + 8) or (byte(dados + 9) shl 8)) and 0x3FFF)
                "VP8L" -> {
                    val bits = byte(dados + 1) or (byte(dados + 2) shl 8) or
                        (byte(dados + 3) shl 16) or (byte(dados + 4) shl 24)
                    return ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
                }
                else -> posicao = dados + tamanho + (tamanho and 1)
            }
        }
        return null
    }

    @Test
    fun generoForaDos16AindaUsaOPoster() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = RespostaHttpCrua(
            200,
            """{"data":[{"id":"harem","slug":"harem","localization":{"title":"Harem"}}]}""".toByteArray(),
        )
        transporte.respostas["categories=harem"] = json("catalogo/browse.json")

        assertEquals(
            "https://static.crunchyroll.com/assets/wide/serie-2.jpg",
            repositorio().generos().single().imagem,
        )
    }

    @Test
    fun generoComArteUsaAMenorVarianteQueCobreOCard() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = json("auth/categorias_real_com_art.json")

        val generos = repositorio().generos()

        // 240 fica abaixo dos 564 px do card; 640 cobre.
        assertEquals("https://static.crunchyroll.com/assets/cat/acao-640.jpg", generos[0].imagem)
        assertEquals("https://static.crunchyroll.com/assets/cat/drama-1280.jpg", generos[1].imagem)
        // Já tinha arte: não gasta chamada de browse.
        assertTrue(transporte.pedidos.none { it.url.contains("/discover/browse") })
    }

    @Test
    fun falhaDoBrowseNaoQuebraNemInventaImagem() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = json("auth/categorias_real_sem_art.json")
        transporte.respostas["categories=action"] = json("catalogo/browse.json")
        transporte.respostas["categories=drama"] = RespostaHttpCrua(500, ByteArray(0))

        val generos = repositorio().generos()

        assertEquals(2, generos.size)
        // Os dois já têm asset: nem chegam ao browse (que falharia).
        assertEquals("file:///android_asset/generos/action.webp", generos[0].imagem)
        assertEquals("file:///android_asset/generos/drama.webp", generos[1].imagem)
    }

    @Test
    fun falhaDoBrowseEmGeneroSemAssetDeixaVazio() = runBlocking {
        entrar()
        transporte.respostas["/discover/categories"] = RespostaHttpCrua(
            200,
            """{"data":[{"id":"harem","slug":"harem","localization":{"title":"Harem"}}]}""".toByteArray(),
        )
        transporte.respostas["categories=harem"] = RespostaHttpCrua(500, ByteArray(0))

        assertEquals("", repositorio().generos().single().imagem)
    }
}
