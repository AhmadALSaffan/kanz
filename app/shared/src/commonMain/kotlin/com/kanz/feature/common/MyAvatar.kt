package com.kanz.feature.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kanz.designsystem.*

/** The checked picture of the signed-in person. */
val LocalMyPhoto = staticCompositionLocalOf<ImageBitmap?> { null }

/** The signed-in person: their picture, or their initials. */
@Composable
fun MyAvatar(name: String, modifier: Modifier = Modifier, size: Dp = 44.dp, fontSize: Int = 14) {
    val photo = LocalMyPhoto.current
    if (photo == null) Avatar(name, Tone.Saffron, modifier, size, fontSize)
    else Image(photo, null, modifier.size(size).clip(KanzShapes.arch(size)), contentScale = ContentScale.Crop)
}
