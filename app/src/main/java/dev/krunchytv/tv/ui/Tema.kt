package dev.krunchytv.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import dev.krunchytv.tv.R

/**
 * Tokens do app (estilo Apple TV). Fonte única de cores, formas e textos.
 */
object Cores {
    // Cinza grafite amostrado de uma referência do Apple TV em y=600 entre cartões (#2C2C2E).
    val fundo = Color(0xFF2C2C2E)
    val superficie = Color(0xFF3A3A3D)
    val vidro = Color(0xFF1C1D23).copy(alpha = 0.78f)
    val pilulaNeutra = Color(0xFF2E2F34)
    val vidroPainel = Color(0xFF1C1D23).copy(alpha = 0.96f)
    val bordaVidro = Color.White.copy(alpha = 0.14f)
    val vidroBotao = Color.White.copy(alpha = 0.15f)
    val vidroAtivo = Color.White.copy(alpha = 0.16f)
    val focoFundo = Color(0xFFF5F5F7)
    val focoTexto = Color(0xFF101116)
    val bordaFocoCartao = Color.White.copy(alpha = 0.25f)
    val texto = Color(0xFFF5F5F7)
    val texto72 = texto.copy(alpha = 0.72f)
    val texto60 = texto.copy(alpha = 0.60f)
    val texto40 = texto.copy(alpha = 0.40f)
    val tituloFileiraAtiva = Color(0xFFE6E6E6)
    val tituloFileiraInativa = Color(0xFFA0A0A0)
    val destaque = Color(0xFFFF8133)
    val sobreDestaque = Color(0xFF101116)

    // Compatibilidade temporária para telas ainda nas etapas B-D.
    val superficie1 = superficie
    val superficie2 = Color(0xFF3E3E42)
    val superficie3 = Color(0xFF48484D)
    val texto62 = texto60
}

val CurvaMovimento = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

object Formas {
    val cartao = 9.dp
    val painel = 24.dp
    val botao = 999.dp
    val margemHorizontal = 40.dp
    val margemVertical = 30.dp
    val espacoCartoes = 20.dp
    val espacoFileiras = 28.dp
}

/** Open Runde 1.0.1 (OFL 1.1), pesos 400 a 700. Não tem dígitos de largura fixa: ver [TextoNumerico]. */
val OpenRunde = FontFamily(
    Font(R.font.openrunde_regular, FontWeight.Normal),
    Font(R.font.openrunde_medium, FontWeight.Medium),
    Font(R.font.openrunde_semibold, FontWeight.SemiBold),
    Font(R.font.openrunde_bold, FontWeight.Bold),
)

object Textos {
    val marca = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Bold,
        fontSize = 18.sp, letterSpacing = (-0.01).em,
    )
    val tituloDestaque = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Bold,
        fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.02).em,
    )
    val tituloAnime = tituloDestaque
    val tituloTela = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Bold,
        fontSize = 28.sp, letterSpacing = (-0.01).em,
    )
    val tituloFileira = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp, letterSpacing = (-0.01).em,
    )
    val tituloCartao = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Bold,
        fontSize = 16.sp, letterSpacing = (-0.01).em,
    )
    val corpo = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.01).em,
    )
    val botao = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp, letterSpacing = (-0.01).em,
    )
    val metaDestaque = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = (-0.005).em,
    )
    val sinopseDestaque = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Normal,
        fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = (-0.005).em,
    )
    val apoio = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Medium,
        fontSize = 14.sp, letterSpacing = (-0.005).em,
    )
    val selo = TextStyle(
        fontFamily = OpenRunde, fontWeight = FontWeight.Bold,
        fontSize = 14.sp, letterSpacing = (-0.005).em,
    )
}

@Composable
fun KrunchyTVTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cores.destaque,
            onPrimary = Cores.sobreDestaque,
            background = Cores.fundo,
            onBackground = Cores.texto,
            surface = Cores.superficie,
            onSurface = Cores.texto,
            surfaceVariant = Cores.superficie2,
            onSurfaceVariant = Cores.texto72,
        ),
        content = content,
    )
}
