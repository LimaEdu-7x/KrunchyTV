package dev.krunchytv.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.size.Scale

/** Uma imagem a pré-carregar, já no tamanho em que o card vai desenhá-la. */
internal data class ImagemPrecarga(val url: String, val largura: Dp, val altura: Dp)

/**
 * Pré-carrega imagens no cache do Coil (memória e disco) no tamanho exato do destino,
 * para o card aparecer pronto quando entrar na tela. Nunca baixa resolução maior que a usada.
 */
@Composable
internal fun PrecarregarImagens(imagens: List<ImagemPrecarga>) {
    if (imagens.isEmpty()) return
    val contexto = LocalContext.current
    val carregador = remember(contexto) { SingletonImageLoader.get(contexto) }
    val densidade = LocalDensity.current
    LaunchedEffect(imagens, densidade) {
        imagens.forEach { imagem ->
            if (imagem.url.isBlank()) return@forEach
            val larguraPx = with(densidade) { imagem.largura.roundToPx().coerceAtLeast(1) }
            val alturaPx = with(densidade) { imagem.altura.roundToPx().coerceAtLeast(1) }
            carregador.enqueue(
                ImageRequest.Builder(contexto)
                    .data(imagem.url)
                    .size(larguraPx, alturaPx)
                    // Os cards desenham com ContentScale.Crop; a pré-carga repete o mesmo pedido.
                    .scale(Scale.FILL)
                    .build(),
            )
        }
    }
}
