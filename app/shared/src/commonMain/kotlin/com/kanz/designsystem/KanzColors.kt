package com.kanz.designsystem

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

object KanzColors {
    val Ink = Color(0xFF1C1014)
    val Subtle = Color(0xFF6B5B60)
    val Mist = Color(0xFFF6F2F1)
    val Line = Color(0xFFEAE3E1)
    val Pomegranate = Color(0xFF8E1A2E)
    val Deep = Color(0xFF2B0710)
    val Palm = Color(0xFF12332D)
    val Mint = Color(0xFFCFE6DC)
    val Saffron = Color(0xFFF4C34E)
    val Peach = Color(0xFFFBE3D6)
    val Ember = Color(0xFFF0854A)
    val IncomeGreen = Color(0xFF1A6B52)
    val SwitchOff = Color(0xFFA79A9D)
    val ControlOutline = Color(0xFF8D7D82)
    val TrackNeutral = Color(0xFFDDD3D1)
    val TrackOver = Color(0xFFF0C5B4)
    val ChartRestOnDark = Color(0xFFA9505C)
    val ChartRestOnLight = Color(0xFFB9D3C8)
    val ScanSurface = Color(0xFF3A2A30)
}

/** So stock Material components inherit the brand instead of Material defaults. */
val KanzColorScheme = lightColorScheme(
    primary = KanzColors.Pomegranate,
    onPrimary = Color.White,
    primaryContainer = KanzColors.Peach,
    onPrimaryContainer = KanzColors.Deep,
    secondary = KanzColors.Palm,
    onSecondary = Color.White,
    secondaryContainer = KanzColors.Mint,
    onSecondaryContainer = KanzColors.Palm,
    tertiary = KanzColors.Saffron,
    onTertiary = KanzColors.Deep,
    background = Color.White,
    onBackground = KanzColors.Ink,
    surface = Color.White,
    onSurface = KanzColors.Ink,
    surfaceVariant = KanzColors.Mist,
    onSurfaceVariant = KanzColors.Subtle,
    outline = KanzColors.ControlOutline,
    outlineVariant = KanzColors.Line,
    error = KanzColors.Pomegranate,
    onError = Color.White,
)
