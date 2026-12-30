package com.kanz.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kanz.resources.*
import org.jetbrains.compose.resources.Font


@Immutable
data class KanzType(
    val amountHero: TextStyle,
    val amountHome: TextStyle,
    val amountLarge: TextStyle,
    val amountMedium: TextStyle,
    val total: TextStyle,
    val welcome: TextStyle,
    val title: TextStyle,
    val tabTitle: TextStyle,
    val topBar: TextStyle,
    val section: TextStyle,
    val button: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val small: TextStyle,
)

fun kanzType(isArabic: Boolean, family: FontFamily): KanzType {
    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: TextUnit = 0.em) =
        TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing)
    // Amounts are always numbers, so tight spacing is safe in both languages.
    fun amount(size: Int, line: Int, spacing: TextUnit) =
        style(size, line, FontWeight.Medium, spacing)
    return KanzType(
        amountHero = amount(62, 76, (-0.035).em),
        amountHome = amount(50, 60, (-0.035).em),
        amountLarge = amount(42, 58, (-0.02).em),
        amountMedium = amount(34, 46, (-0.02).em),
        total = amount(28, 36, 0.em),
        // Never apply negative spacing to Arabic words: it breaks the joined letters.
        welcome = style(38, 46, FontWeight.Medium, if (isArabic) 0.em else (-0.03).em),
        title = style(27, 34, FontWeight.Medium),
        tabTitle = style(26, 34, FontWeight.Medium),
        topBar = style(17, 24, FontWeight.Medium),
        section = style(17, 24, FontWeight.Medium),
        button = style(16, 22, FontWeight.Medium),
        body = style(15, 22),
        bodyStrong = style(15, 22, FontWeight.Medium),
        label = style(14, 20),
        caption = style(13, 19),
        small = style(12, 17),
    )
}

val LocalKanzType = staticCompositionLocalOf { kanzType(isArabic = false, family = FontFamily.Default) }

/** Both families contain the riyal sign (U+20C1). */
@Composable
fun kanzLatin() = FontFamily(
    Font(Res.font.kanz_latin_light, FontWeight.Light),
    Font(Res.font.kanz_latin_regular, FontWeight.Normal),
    Font(Res.font.kanz_latin_medium, FontWeight.Medium),
    Font(Res.font.kanz_latin_semibold, FontWeight.SemiBold),
)

@Composable
fun kanzArabic() = FontFamily(
    Font(Res.font.kanz_arabic_light, FontWeight.Light),
    Font(Res.font.kanz_arabic_regular, FontWeight.Normal),
    Font(Res.font.kanz_arabic_medium, FontWeight.Medium),
    Font(Res.font.kanz_arabic_semibold, FontWeight.SemiBold),
)
