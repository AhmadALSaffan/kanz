package com.kanz.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object KanzShapes {
    val Field = RoundedCornerShape(20.dp)
    val Tile = RoundedCornerShape(22.dp)
    val Row = RoundedCornerShape(24.dp)
    val BankCard = RoundedCornerShape(26.dp)
    val Card = RoundedCornerShape(28.dp)
    val Panel = RoundedCornerShape(30.dp)
    val Button = RoundedCornerShape(29.dp)
    val NavBar = RoundedCornerShape(32.dp)
    val HeroBottom = RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)

    /** The Kanz arch: avatars, icon tiles, checks, PIN dots, switch thumbs. */
    fun arch(width: Dp) = RoundedCornerShape(
        topStart = width / 2, topEnd = width / 2,
        bottomStart = width * 0.3f, bottomEnd = width * 0.3f,
    )

    /** Goal photos: height is width * 52 / 46. */
    fun archPhoto(width: Dp) = RoundedCornerShape(
        topStart = width / 2, topEnd = width / 2,
        bottomStart = width * 0.22f, bottomEnd = width * 0.22f,
    )
}
