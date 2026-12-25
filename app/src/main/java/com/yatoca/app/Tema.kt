package com.yatoca.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// El amarillo marca lo que espera respuesta, salvo que la persona haya elegido otro color para ese recordatorio.
private val claro = lightColorScheme(
    primary = Color(0xFF1F3A5F), onPrimary = Color.White,
    primaryContainer = Color(0xFFD9E4F2), onPrimaryContainer = Color(0xFF12263F),
    secondaryContainer = Color(0xFFD9E4F2), onSecondaryContainer = Color(0xFF12263F),
    tertiaryContainer = Color(0xFFFFD666), onTertiaryContainer = Color(0xFF2B2000),
    background = Color(0xFFF2F5F8), onBackground = Color(0xFF17202A),
    surface = Color(0xFFF2F5F8), onSurface = Color(0xFF17202A),
    surfaceVariant = Color(0xFFE3E9EF), onSurfaceVariant = Color(0xFF4A5868),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    outline = Color(0xFF6B7989), outlineVariant = Color(0xFFCBD4DD),
    error = Color(0xFFA32020),
)

private val oscuro = darkColorScheme(
    primary = Color(0xFFA9C7EE), onPrimary = Color(0xFF0F2440),
    primaryContainer = Color(0xFF28415F), onPrimaryContainer = Color(0xFFDCE8F7),
    secondaryContainer = Color(0xFF28415F), onSecondaryContainer = Color(0xFFDCE8F7),
    tertiaryContainer = Color(0xFFF2C64B), onTertiaryContainer = Color(0xFF2B2000),
    background = Color(0xFF10161D), onBackground = Color(0xFFE4EAF0),
    surface = Color(0xFF10161D), onSurface = Color(0xFFE4EAF0),
    surfaceVariant = Color(0xFF26313D), onSurfaceVariant = Color(0xFFAFBCC9),
    surfaceContainerLow = Color(0xFF1A232D), surfaceContainer = Color(0xFF1A232D), surfaceContainerHigh = Color(0xFF222D38),
    outline = Color(0xFF8796A5), outlineVariant = Color(0xFF394654),
    error = Color(0xFFFFB3AC),
)

private val letra = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
)

val ColorRecordatorio.fuerte get() = Color(argb)
val TEXTO_SOBRE_COLOR = Color(0xFF1C1B1F)

/** Fondo suave de las tarjetas de la lista; se mezcla con el fondo para servir de día y de noche. */
@Composable
fun fondoTarjeta(c: ColorRecordatorio?): Color = MaterialTheme.colorScheme.surfaceContainerLow.let { base ->
    if (c == null) base else c.fuerte.copy(alpha = if (isSystemInDarkTheme()) .20f else .35f).compositeOver(base)
}

@Composable
fun TemaYaToca(contenido: @Composable () -> Unit) =
    MaterialTheme(if (isSystemInDarkTheme()) oscuro else claro, typography = letra, content = contenido)
