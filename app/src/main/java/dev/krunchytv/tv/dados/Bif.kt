package dev.krunchytv.tv.dados

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Leitor do BIF (Binary Image Format, da Roku): cabeçalho, índice e JPEGs.
 *
 * Layout comum, tudo big-endian:
 * - 8 bytes de magia (`0x89 'B' 'I' 'F' 0x0D 0x0A 0x1A 0x0A`), versão,
 *   quantidade de imagens e deslocamento do índice (uint32);
 * - índice com (tempo em ms, deslocamento, tamanho) por imagem;
 * - JPEGs no restante do arquivo.
 *
 * Se o índice não bate com o arquivo, tenta parear os tempos válidos com os
 * JPEGs achados pelos marcadores SOI/EOI, sem inventar tempo.
 */
internal class Bif(private val bytes: ByteArray) {

    data class Quadro(val tempoMs: Long, val inicio: Int, val tamanho: Int)

    private val quadros: List<Quadro> = runCatching { ler() }.getOrDefault(emptyList())

    val quantidade: Int get() = quadros.size

    /** JPEG do quadro mais próximo antes (ou em) [posicaoMs]; null se não há. */
    fun jpegEm(posicaoMs: Long): ByteArray? {
        if (quadros.isEmpty()) return null
        val quadro = quadros.lastOrNull { it.tempoMs <= posicaoMs } ?: quadros.first()
        // Em Long: deslocamento + tamanho de um BIF malformado estoura Int.
        val inicio = quadro.inicio.toLong()
        val fim = inicio + quadro.tamanho.toLong()
        if (inicio < 0 || quadro.tamanho <= 0 || fim > bytes.size) return null
        return bytes.copyOfRange(inicio.toInt(), fim.toInt())
    }

    private fun ler(): List<Quadro> {
        if (bytes.size < 20) return emptyList()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        // Cabeçalho de 20 bytes: 8 de magia + versão + quantidade + deslocamento do índice.
        var quantidade = buffer.getInt(12).toLong() and 0xFFFFFFFFL
        var inicioIndice = buffer.getInt(16).toLong() and 0xFFFFFFFFL
        if (!cabecalhoValido(inicioIndice, quantidade)) {
            // Variante sem a magia estendida (4 bytes a menos).
            quantidade = buffer.getInt(4).toLong() and 0xFFFFFFFFL
            inicioIndice = buffer.getInt(8).toLong() and 0xFFFFFFFFL
        }
        if (!cabecalhoValido(inicioIndice, quantidade)) return emptyList()

        val porIndice = (0 until quantidade.toInt()).mapNotNull { indice ->
            val base = inicioIndice + indice * 12L
            if (base + 12L > bytes.size) return@mapNotNull null
            val baseInt = base.toInt()
            val tempo = buffer.getInt(baseInt).toLong() and 0xFFFFFFFFL
            val deslocamento = buffer.getInt(baseInt + 4)
            val tamanho = buffer.getInt(baseInt + 8)
            if (deslocamento <= 0 || tamanho <= 8 ||
                deslocamento.toLong() + tamanho.toLong() > bytes.size
            ) {
                Quadro(tempo, -1, -1)
            } else {
                Quadro(tempo, deslocamento, tamanho)
            }
        }
        if (porIndice.isNotEmpty() && porIndice.all { it.inicio >= 0 }) return porIndice

        // Índice com endereços ruins: pareia os tempos com os JPEGs reais, em ordem.
        val tempos = porIndice.map { it.tempoMs }
        val jpegs = varrerJpegs()
        if (tempos.size != jpegs.size) return emptyList()
        return tempos.zip(jpegs) { tempo, (inicio, tamanho) -> Quadro(tempo, inicio, tamanho) }
    }

    private fun cabecalhoValido(inicio: Long, quantidade: Long): Boolean =
        quantidade in 1..100_000 && inicio >= 20 && inicio + quantidade * 12 <= bytes.size

    private fun varrerJpegs(): List<Pair<Int, Int>> {
        val saida = mutableListOf<Pair<Int, Int>>()
        var i = 0
        while (i + 3 < bytes.size) {
            if (bytes[i] != 0xFF.toByte() || bytes[i + 1] != 0xD8.toByte()) {
                i++
                continue
            }
            var j = i + 2
            while (j + 1 < bytes.size &&
                !(bytes[j] == 0xFF.toByte() && bytes[j + 1] == 0xD9.toByte())
            ) {
                j++
            }
            // Sem EOI daqui para frente: não adianta procurar outro SOI (evita O(n²)).
            if (j + 1 >= bytes.size) break
            saida += i to (j + 2 - i)
            i = j + 2
        }
        return saida
    }
}
