package com.kanz.feature.common

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.navigation.*
import com.kanz.resources.*
import kotlinx.datetime.*
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** A field that opens a month to pick a day from. */
@Composable
fun DateField(label: String, value: LocalDate?, onChange: (LocalDate) -> Unit, modifier: Modifier = Modifier, past: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    PickerField(label, value?.let { longDate(it) }, stringResource(Res.string.pick_date), { open = true }, modifier)
    if (open) DateSheet(label, value, { open = false }, past) { onChange(it); open = false }
}

/** The week starts on Sunday, as in Saudi Arabia. [past] allows only days up to today. */
@Composable
private fun DateSheet(title: String, value: LocalDate?, onDismiss: () -> Unit, past: Boolean, onPick: (LocalDate) -> Unit) = KanzSheet(onDismiss, title) {
    val today = remember { today() }; val start = value ?: today
    var month by remember { mutableStateOf(LocalDate(start.year, start.month, 1)) }
    val names = stringArrayResource(Res.array.months_long); val letters = stringArrayResource(Res.array.days_letter); val spoken = stringArrayResource(Res.array.days_short)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        RoundButton(KanzIcon.Back, stringResource(Res.string.previous_month), { month = month.minus(1, DateTimeUnit.MONTH) })
        Text("${names.getOrElse(month.month.ordinal) { "" }} ${month.year}", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Kanz.type.section)
        RoundButton(KanzIcon.Chevron, stringResource(Res.string.next_month), { month = month.plus(1, DateTimeUnit.MONTH) })
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        TextAction(stringResource(Res.string.previous_year), { month = month.minus(1, DateTimeUnit.YEAR) }); TextAction(stringResource(Res.string.next_year), { month = month.plus(1, DateTimeUnit.YEAR) })
    }
    val order = listOf(6, 0, 1, 2, 3, 4, 5)
    Row { order.forEach { d -> Text(letters.getOrElse(d) { "" }, Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken.getOrElse(d) { "" } }, KanzColors.Subtle, style = Kanz.type.small, textAlign = TextAlign.Center) } }
    val skip = (month.dayOfWeek.ordinal + 1) % 7; val days = month.daysUntil(month.plus(1, DateTimeUnit.MONTH))
    for (week in 0 until (skip + days + 6) / 7) Row {
        for (column in 0..6) {
            val day = week * 7 + column - skip + 1
            if (day !in 1..days) Spacer(Modifier.weight(1f).height(44.dp))
            else {
                val date = LocalDate(month.year, month.month, day); val chosen = date == value; val allowed = !past || date <= today
                Box(Modifier.weight(1f).height(44.dp).press(allowed, haptic = HapticFeedbackType.SegmentTick) { onPick(date) }.semantics { selected = chosen }, Alignment.Center) {
                    Box(Modifier.size(40.dp).background(if (chosen) KanzColors.Pomegranate else if (date == today) KanzColors.Mist else Color.Transparent, KanzShapes.arch(40.dp)), Alignment.Center) {
                        Text("$day", color = if (chosen) Color.White else if (allowed) KanzColors.Ink else KanzColors.ControlOutline, style = Kanz.type.label)
                    }
                }
            }
        }
    }
}
