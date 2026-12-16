package dev.krunchytv.tv

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Na TV o cartão antigo apagava o registro do novo: todo `registro.remover` passa o FocusRequester do próprio cartão. */
class RegistroFocoRemoverTest {
    @Test
    fun nenhumRegistroRemoverNaUiSemORequesterDoProprioCartao() {
        val pasta = File("src/main/java/dev/krunchytv/tv/ui")
        assertTrue("pasta da UI não encontrada: ${pasta.absolutePath}", pasta.isDirectory)
        val semRequester = Regex("""\.remover\([^,\n]+\)""")
        val achados = pasta.walkTopDown().filter { it.extension == "kt" }.flatMap { arq ->
            arq.readLines().mapIndexedNotNull { i, linha ->
                if (linha.contains("registro.remover(") && semRequester.containsMatchIn(linha)) "${arq.name}:${i + 1}" else null
            }
        }.toList()
        assertTrue("registro.remover sem requester em $achados", achados.isEmpty())
    }
}
