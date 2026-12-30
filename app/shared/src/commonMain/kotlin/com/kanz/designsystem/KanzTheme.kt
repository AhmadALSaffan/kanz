package com.kanz.designsystem

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection

/** The language chosen in the app. It sets the font, the texts and the layout direction together. */
enum class AppLanguage(val code: String) {
    English("en"), Arabic("ar");
    val direction get() = if (this == Arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val other get() = if (this == Arabic) English else Arabic
    companion object { fun of(code: String?) = if (code?.startsWith("ar") == true) Arabic else English }
}
val LocalLanguage = staticCompositionLocalOf { AppLanguage.English }
/** For the one word of Arabic on English screens, and the other way round. */
val LocalOtherFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun KanzTheme(language: AppLanguage, reduceMotion: Boolean, content: @Composable () -> Unit) {
    val latin = kanzLatin(); val arabic = kanzArabic()
    val isArabic = language == AppLanguage.Arabic
    val type = remember(isArabic, latin, arabic) { kanzType(isArabic, if (isArabic) arabic else latin) }
    MaterialTheme(colorScheme = KanzColorScheme) {
        CompositionLocalProvider(
            LocalLanguage provides language, LocalKanzType provides type, LocalOtherFont provides if (isArabic) latin else arabic,
            LocalLayoutDirection provides language.direction, LocalReduceMotion provides reduceMotion,
            LocalTextStyle provides type.body, LocalContentColor provides KanzColors.Ink, LocalRippleConfiguration provides null,
            content = content,
        )
    }
}

object Kanz {
    val type: KanzType
        @Composable @ReadOnlyComposable get() = LocalKanzType.current
}
