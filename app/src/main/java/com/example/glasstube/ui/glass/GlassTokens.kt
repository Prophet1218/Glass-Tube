package com.example.glasstube.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * The single source of truth for the liquid glass look (Kyant's Backdrop library), shared by all
 * of the apps. Change the look here, never in a screen.
 */
object GlassTokens {

    // corner radii: bars and buttons are capsules (height / 2), cards and sheets use this
    val cardRadius = 28.dp

    // blur stays small, the lens does the "liquid" work
    val blur = 4.dp
    val buttonBlur = 2.dp

    // refraction of a glass surface (bars, panels) – as in Kyant's button
    val refractionHeight = 12.dp
    val refractionAmount = 24.dp

    // icon buttons: only a thin bend at the rim, so the icon inside stays crisp
    val iconRefractionHeight = 8.dp
    val iconRefractionAmount = 12.dp

    // a pressed capsule turns into a clear, magnifying drop of glass
    val pressRefractionHeight = 12.dp
    val pressRefractionAmount = 20.dp

    // the soft blur under the status bar
    val topBlur = 12.dp

    // surface tint: keeps text on glass readable
    fun surfaceTint(night: Boolean): Color =
        if (night) Color(0xFF121212).copy(alpha = 0.45f) else Color(0xFFFAFAFA).copy(alpha = 0.5f)

    // plain plate for devices without blur (Android 11 and older)
    fun fallbackTint(night: Boolean): Color =
        if (night) Color(0xFF1B1E26).copy(alpha = 0.92f) else Color(0xFFF8F9FB).copy(alpha = 0.92f)

    fun topTint(night: Boolean): Color =
        if (night) Color(0xFF0E1016).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.55f)

    const val highlightAlpha = 1f
    val shadowRadius = 16.dp
    const val shadowAlpha = 0.08f
}
