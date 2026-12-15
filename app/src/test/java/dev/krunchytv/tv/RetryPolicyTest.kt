package dev.krunchytv.tv

import dev.krunchytv.tv.dados.CodigoErro
import dev.krunchytv.tv.dados.esperaDeRetry
import dev.krunchytv.tv.dados.podeRepetir
import dev.krunchytv.tv.dados.segundosDeRetryAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {

    @Test
    fun escritaNuncaRepete() {
        assertFalse(
            podeRepetir("POST", "https://www.crunchyroll.com/license/v1/license/widevine", CodigoErro.SEM_CONEXAO, null, 0, 3),
        )
        assertFalse(
            podeRepetir("DELETE", "https://www.crunchyroll.com/content/v2/x", CodigoErro.TEMPO_ESGOTADO, null, 0, 3),
        )
        assertFalse(podeRepetir("POST", "https://www.crunchyroll.com/x", null, 429, 0, 3))
    }

    @Test
    fun leituraTransitoriaRepete() {
        assertTrue(podeRepetir("GET", "https://www.crunchyroll.com/content/v2/x", CodigoErro.SEM_CONEXAO, null, 0, 3))
        assertTrue(podeRepetir("HEAD", "https://www.crunchyroll.com/x", CodigoErro.FALHA_REDE, null, 0, 3))
        assertTrue(podeRepetir("GET", "https://www.crunchyroll.com/x", null, 429, 0, 3))
        assertTrue(podeRepetir("GET", "https://www.crunchyroll.com/x", null, 503, 0, 3))
        assertFalse(podeRepetir("GET", "https://www.crunchyroll.com/x", null, 404, 0, 3))
        assertFalse(podeRepetir("GET", "https://www.crunchyroll.com/x", CodigoErro.SESSAO, null, 0, 3))
        assertFalse(podeRepetir("GET", "https://www.crunchyroll.com/x", CodigoErro.SEM_CONEXAO, null, 2, 3))
    }

    @Test
    fun enderecoBarradoOuPlayNaoRepete() {
        assertFalse(podeRepetir("GET", "https://cdn.exemplo.com/x", CodigoErro.SEM_CONEXAO, null, 0, 3))
        assertFalse(podeRepetir("GET", "http://www.crunchyroll.com/x", CodigoErro.SEM_CONEXAO, null, 0, 3))
        assertFalse(
            podeRepetir(
                "GET",
                "https://cr-play-service.prd.crunchyrollsvc.com/v3/ep-1/tv/android_tv/play",
                CodigoErro.SEM_CONEXAO,
                null,
                0,
                3,
            ),
        )
    }

    @Test
    fun retryAfterTemTeto() {
        assertEquals(5_000L, esperaDeRetry(0, 10))
        assertEquals(2_000L, esperaDeRetry(0, 2))
        assertEquals(300L, esperaDeRetry(0, null))
        assertEquals(600L, esperaDeRetry(1, null))
        assertEquals(4_000L, esperaDeRetry(5, null))
    }

    @Test
    fun retryAfterAceitaNumeroOuData() {
        assertEquals(3L, segundosDeRetryAfter("3"))
        val agora = java.time.OffsetDateTime.parse("2026-12-11T18:00:00Z").toInstant().toEpochMilli()
        assertEquals(60L, segundosDeRetryAfter("Fri, 11 Dec 2026 18:01:00 GMT", agora))
        assertNull(segundosDeRetryAfter(""))
        assertNull(segundosDeRetryAfter("amanha"))
    }
}
