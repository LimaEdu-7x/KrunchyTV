package dev.krunchytv.tv

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey

private fun ComposeTestRule.focado(tag: String): Boolean {
    val no = onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull() ?: return false
    return no.config.any { it.key.name == "Focused" && it.value == true }
}

private fun ComposeTestRule.existe(tag: String): Boolean =
    onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

/**
 * Desce com DPAD_DOWN até o nó de [tag] existir e estar focado.
 *
 * Os testes do Início não devem depender da ordem/posição das fileiras: quando uma
 * fileira nova entra (ex.: "Recomendados para você"), achar por tag mantém o teste
 * válido sem recontar Downs.
 */
fun ComposeTestRule.descerAteFocar(tag: String, maxPassos: Int = 8): Boolean {
    repeat(maxPassos) {
        if (focado(tag)) return true
        onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
    }
    return focado(tag)
}

/** Desce até o nó de [tag] existir (composto), sem exigir foco. */
fun ComposeTestRule.descerAteExistir(tag: String, maxPassos: Int = 8): Boolean {
    repeat(maxPassos) {
        if (existe(tag)) return true
        onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        waitForIdle()
    }
    return existe(tag)
}

/** Sobe com DPAD_UP até o nó de [tag] estar focado. */
fun ComposeTestRule.subirAteFocar(tag: String, maxPassos: Int = 8): Boolean {
    repeat(maxPassos) {
        if (focado(tag)) return true
        onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        waitForIdle()
    }
    return focado(tag)
}
