package dev.krunchytv.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anime, Buscar, Cartoes, Player, Inicio, EditarPerfil, Componentes e Listas: toda animação (tween, spring, animateScroll*, rolarSuavePara) menciona
 * Reduzir movimento na própria chamada (ou usa tweenMov), mesmo quando a chamada se estende por várias linhas.
 */
class ReduzirMovimentoFontesTest {
    private val pasta = File("src/main/java/dev/krunchytv/tv/ui")
    private val arquivos = listOf("Anime.kt", "Buscar.kt", "Cartoes.kt", "Player.kt", "Inicio.kt", "EditarPerfil.kt", "Componentes.kt", "Listas.kt")
    private val chamada = Regex("""(?<![A-Za-z_])(tween|spring|animateScrollTo|animateScrollToItem|animateScrollBy)\(|\.rolarSuavePara\(""")

    /** Texto do começo da linha até o parêntese que fecha a chamada que abre em [abre]. */
    private fun trecho(texto: String, ini: Int, abre: Int): String {
        var nivel = 0
        var i = abre
        while (i < texto.length) {
            if (texto[i] == '(') nivel++
            if (texto[i] == ')' && --nivel == 0) break
            i++
        }
        return texto.substring(texto.lastIndexOf('\n', ini) + 1, minOf(i + 1, texto.length))
    }

    private fun recuo(l: String) = l.length - l.trimStart().length

    /** A chamada fica no bloco `{ }` de um `if (reduz...)`/`else` dele: uma linha de `if (reduz...) {` acima, com recuo menor. */
    private fun dentroDoRamoDeReduzir(linhas: List<String>, linha: Int): Boolean {
        val alvo = linhas[linha - 1]
        return (linha - 2 downTo maxOf(0, linha - 12)).any { k ->
            linhas[k].contains(Regex("""\bif \(!?reduz\w*\)""")) && linhas[k].trimEnd().endsWith("{") && recuo(linhas[k]) < recuo(alvo)
        }
    }

    /** `val nome = ... animate...(` cujo valor só é usado numa linha com reduz logo depois (ex.: `if (reduzir) -1f else nome`). */
    private fun valorGuardadoPorReduzir(linhas: List<String>, linha: Int): Boolean {
        val decl = (linha - 1 downTo maxOf(0, linha - 12)).firstOrNull { linhas[it].trimStart().matches(Regex("""val \w+ by .*""")) } ?: return false
        val nome = Regex("""val (\w+) by""").find(linhas[decl])!!.groupValues[1]
        return (linha until minOf(linhas.size, linha + 15)).any { linhas[it].contains("reduz", ignoreCase = true) && Regex("""\b$nome\b""").containsMatchIn(linhas[it]) }
    }

    private fun semReduzir(origem: String): List<String> = arquivos.flatMap { nome ->
        val texto = File(pasta, nome).readText().lines().joinToString("\n") { it.substringBefore("//") }
        chamada.findAll(texto).mapNotNull { m ->
            val t = trecho(texto, m.range.first, m.range.last)
            val linha = texto.substring(0, m.range.first).count { it == '\n' } + 1
            val tratada = t.contains("reduz", ignoreCase = true) || t.contains("tweenMov") ||
                t.contains("duracaoAbrirMenu") || t.contains("duracaoFecharMenu") ||
                dentroDoRamoDeReduzir(texto.lines(), linha) || valorGuardadoPorReduzir(texto.lines(), linha)
            if (tratada) null else "$nome:$linha"
        }.toList()
    }

    @Test
    fun nenhumaAnimacaoIgnoraReduzirMovimento() {
        val achados = semReduzir("")
        assertTrue("animação sem Reduzir movimento em $achados", achados.isEmpty())
    }

    @Test
    fun oTesteNaoAceitaReduzirSoPorPerto() {
        // "reduz" nas linhas de cima, mas a animação está fora do ramo: não vale.
        val longe = listOf("if (reduzirMovimento) {", "    snap()", "}", "val x = 1", "algo(tween(100))")
        assertTrue(!dentroDoRamoDeReduzir(longe, 5))
        val dentro = listOf("if (reduzirMovimento) {", "    snap()", "} else {", "    algo(tween(100))", "}")
        // O else do mesmo if é o ramo "sem Reduzir movimento": a animação mora ali.
        assertTrue(dentroDoRamoDeReduzir(dentro, 4))
        assertTrue(dentroDoRamoDeReduzir(listOf("if (reduzirMovimento) {", "    algo(tween(100))", "}"), 2))
    }

    @Test
    fun oTesteDePegaSpringEChamadaEmVariasLinhas() {
        // A própria regex enxerga os dois casos que a versão antiga deixava passar.
        val multilinha = "x.animateScrollTo(\n  1,\n  spring(dampingRatio = 0.85f),\n)"
        val achados = chamada.findAll(multilinha).map { trecho(multilinha, it.range.first, it.range.last) }.toList()
        assertEquals(2, achados.size)
        assertTrue(achados.none { it.contains("reduz", ignoreCase = true) })
        val tweenEmVarias = "animationSpec = tween(\n  180,\n  easing = CurvaMovimento,\n)"
        assertTrue(chamada.findAll(tweenEmVarias).count() == 1)
    }
}
