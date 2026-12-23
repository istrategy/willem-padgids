package za.co.itinnovate.willempadgids.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SlateBg = Color(0xFF0F172A)
val SlateCard = Color(0xFF1E293B)
val SlateCardAlt = Color(0xFF263449)
val KarooAmber = Color(0xFFF59E0B)
val KarooGold = Color(0xFFFBBF24)
val EmeraldActive = Color(0xFF10B981)
val CoralStop = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

private val WillemDarkScheme = darkColorScheme(
    primary = KarooAmber,
    onPrimary = Color(0xFF111827),
    secondary = EmeraldActive,
    onSecondary = Color(0xFF052E16),
    background = SlateBg,
    onBackground = TextPrimary,
    surface = SlateCard,
    onSurface = TextPrimary,
    surfaceVariant = SlateCardAlt,
    onSurfaceVariant = TextSecondary,
    error = CoralStop,
)

@Composable
fun WillemPadgidsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WillemDarkScheme,
        content = content,
    )
}
