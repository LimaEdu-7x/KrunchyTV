package dev.krunchytv.tv

import dev.krunchytv.tv.dados.Bif
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BifTest {

    private val jpeg1 = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 5, 6, 7, 8, 0xFF.toByte(), 0xD9.toByte(),
    )
    private val jpeg2 = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 9, 10, 11, 12, 13, 14, 15, 16, 0xFF.toByte(), 0xD9.toByte(),
    )

    /** Monta um BIF do formato Roku: cabeçalho de 20 bytes, índice e JPEGs. */
    private fun bif(vararg jpegs: ByteArray): ByteArray {
        val cabecalho = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN)
        cabecalho.put(byteArrayOf(0x89.toByte(), 'B'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        cabecalho.putInt(0)
        cabecalho.putInt(jpegs.size)
        cabecalho.putInt(20)
        val indice = ByteBuffer.allocate(12 * jpegs.size).order(ByteOrder.BIG_ENDIAN)
        var deslocamento = 20 + 12 * jpegs.size
        jpegs.forEachIndexed { posicao, jpeg ->
            indice.putInt(posicao * 1000)
            indice.putInt(deslocamento)
            indice.putInt(jpeg.size)
            deslocamento += jpeg.size
        }
        return cabecalho.array() + indice.array() + jpegs.reduce { a, b -> a + b }
    }

    @Test
    fun leIndiceEEntregaOJpegDaPosicao() {
        val bif = Bif(bif(jpeg1, jpeg2))
        assertEquals(2, bif.quantidade)
        assertArrayEquals(jpeg1, bif.jpegEm(0))
        assertArrayEquals(jpeg1, bif.jpegEm(999))
        assertArrayEquals(jpeg2, bif.jpegEm(1000))
        assertArrayEquals(jpeg2, bif.jpegEm(60_000))
    }

    @Test
    fun arquivoCurtoNaoQuebra() {
        assertNull(Bif(ByteArray(10)).jpegEm(0))
    }

    @Test
    fun indiceComEnderecoRuimPareiaTemposComJpegs() {
        val bytes = bif(jpeg1, jpeg2).copyOf()
        // Corrompe o deslocamento do 1º quadro no índice (posição 20 + 4).
        bytes[24] = 0x7F
        val bif = Bif(bytes)
        assertEquals(2, bif.quantidade)
        assertArrayEquals(jpeg1, bif.jpegEm(0))
        assertArrayEquals(jpeg2, bif.jpegEm(1500))
    }

    @Test
    fun bifTruncadoNaoQuebra() {
        val bif = Bif(bif(jpeg1, jpeg2).copyOf(25))
        assertEquals(0, bif.quantidade)
        assertNull(bif.jpegEm(0))
    }

    @Test
    fun indiceComDeslocamentoEstouradoNaoQuebra() {
        val bytes = bif(jpeg1)
        // deslocamento + tamanho estouraria Int; tem de cair na varredura, sem exceção.
        java.nio.ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN).putInt(24, Int.MAX_VALUE - 2)
        val bif = Bif(bytes)
        assertEquals(1, bif.quantidade)
        assertArrayEquals(jpeg1, bif.jpegEm(0))
    }
}
