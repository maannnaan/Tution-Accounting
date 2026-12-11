package com.batchledger.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Brand: deep ledger navy. Kept clear of the four financial hues so status never reads as brand.
val Navy10 = Color(0xFF0B1730)
val Navy20 = Color(0xFF1B2B4B)
val Navy30 = Color(0xFF2A3F66)
val Navy40 = Color(0xFF3A5583)
val Navy80 = Color(0xFFB4C6EE)
val Navy90 = Color(0xFFDAE2F9)
val Navy95 = Color(0xFFEDF1FC)

val Ink = Color(0xFF111827)
val Paper = Color(0xFFF7F8FB)
val PaperDark = Color(0xFF0F1420)
val SurfaceDark = Color(0xFF161C2A)

// Financial semantics
val Emerald600 = Color(0xFF059669)
val Emerald300 = Color(0xFF6EE7B7)
val Emerald50 = Color(0xFFE7F8F0)
val Emerald900 = Color(0xFF0B3B2C)

val Amber600 = Color(0xFFD97706)
val Amber300 = Color(0xFFFCD34D)
val Amber50 = Color(0xFFFFF5E0)
val Amber900 = Color(0xFF4A3104)

val Coral600 = Color(0xFFE0483E)
val Coral300 = Color(0xFFFF9A8F)
val Coral50 = Color(0xFFFDECEA)
val Coral900 = Color(0xFF4C1612)

val Indigo600 = Color(0xFF4F46E5)
val Indigo300 = Color(0xFFA5B4FC)
val Indigo50 = Color(0xFFEEF0FF)
val Indigo900 = Color(0xFF26236B)

val Slate500 = Color(0xFF64748B)
val Slate300 = Color(0xFFA6B2C4)
val Slate100 = Color(0xFFEFF2F6)
val Slate800 = Color(0xFF263042)

/** A tone pair for a status: strong foreground + soft container. */
@Immutable
data class Tone(val content: Color, val container: Color)

/**
 * Financial colour semantics used across every screen:
 *  paid / verified = emerald · partial / unmatched = amber · overdue / arrears = coral ·
 *  advance = indigo · neutral = slate.
 */
@Immutable
data class FinanceColors(
    val paid: Tone,
    val partial: Tone,
    val overdue: Tone,
    val advance: Tone,
    val neutral: Tone,
)

val LightFinance = FinanceColors(
    paid = Tone(Emerald600, Emerald50),
    partial = Tone(Amber600, Amber50),
    overdue = Tone(Coral600, Coral50),
    advance = Tone(Indigo600, Indigo50),
    neutral = Tone(Slate500, Slate100),
)

val DarkFinance = FinanceColors(
    paid = Tone(Emerald300, Emerald900),
    partial = Tone(Amber300, Amber900),
    overdue = Tone(Coral300, Coral900),
    advance = Tone(Indigo300, Indigo900),
    neutral = Tone(Slate300, Slate800),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinance }
