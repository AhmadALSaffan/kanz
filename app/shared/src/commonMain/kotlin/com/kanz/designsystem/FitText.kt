package com.kanz.designsystem

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

/** One line that gets smaller when it does not fit, for short labels at large text sizes. */
@Composable
fun FitText(text: String, modifier: Modifier = Modifier, color: Color = LocalContentColor.current, style: TextStyle) =
    Text(text, modifier, color, autoSize = TextAutoSize.StepBased(5.sp, style.fontSize, 0.5.sp), style = style, maxLines = 1, softWrap = false)
