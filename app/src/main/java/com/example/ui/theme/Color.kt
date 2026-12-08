package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Dark Charcoal Palette (Default)
val CharcoalCanvas = Color(0xFF0F1115)
val CharcoalSurface = Color(0xFF171A21)
val CharcoalSurfaceElevated = Color(0xFF20242E)
val CharcoalBorder = Color(0xFF2B313E)
val CharcoalTextPrimary = Color(0xFFF3F5F8)
val CharcoalTextSecondary = Color(0xFF9AA3B2)

// Light Neutral Palette
val NeutralCanvas = Color(0xFFF6F7F5)
val NeutralSurface = Color(0xFFFFFFFF)
val NeutralSurfaceElevated = Color(0xFFECEEE9)
val NeutralBorder = Color(0xFFDCDFD8)
val NeutralTextPrimary = Color(0xFF14171D)
val NeutralTextSecondary = Color(0xFF5B6472)

// Semantic Digital Wellbeing Accents
val EmeraldDark = Color(0xFF10B981)
val EmeraldContainerDark = Color(0xFF112922)
val EmeraldLight = Color(0xFF059669)
val EmeraldContainerLight = Color(0xFFE6F6F0)

val AmberDark = Color(0xFFF59E0B)
val AmberContainerDark = Color(0xFF2B2212)
val AmberLight = Color(0xFFD97706)
val AmberContainerLight = Color(0xFFFEF3DC)

val RedDark = Color(0xFFEF4444)
val RedContainerDark = Color(0xFF2D1618)
val RedLight = Color(0xFFDC2626)
val RedContainerLight = Color(0xFFFDE8E8)

@Immutable
data class FocusGuardSemanticColors(
    val emerald: Color,
    val emeraldContainer: Color,
    val amber: Color,
    val amberContainer: Color,
    val red: Color,
    val redContainer: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val borderSubtle: Color,
    val textSecondary: Color
)

val DarkSemanticColors = FocusGuardSemanticColors(
    emerald = EmeraldDark,
    emeraldContainer = EmeraldContainerDark,
    amber = AmberDark,
    amberContainer = AmberContainerDark,
    red = RedDark,
    redContainer = RedContainerDark,
    cardSurface = CharcoalSurface,
    elevatedSurface = CharcoalSurfaceElevated,
    borderSubtle = CharcoalBorder,
    textSecondary = CharcoalTextSecondary
)

val LightSemanticColors = FocusGuardSemanticColors(
    emerald = EmeraldLight,
    emeraldContainer = EmeraldContainerLight,
    amber = AmberLight,
    amberContainer = AmberContainerLight,
    red = RedLight,
    redContainer = RedContainerLight,
    cardSurface = NeutralSurface,
    elevatedSurface = NeutralSurfaceElevated,
    borderSubtle = NeutralBorder,
    textSecondary = NeutralTextSecondary
)
