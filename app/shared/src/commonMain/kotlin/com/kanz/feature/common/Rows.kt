package com.kanz.feature.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kanz.core.*
import com.kanz.designsystem.*

@Composable
fun TransactionTile(t: TransactionDto) = when {
    t.kind == TxKind.TRANSFER -> Avatar(t.title, Tone.of(t.counterpartyId ?: t.title))
    t.kind == TxKind.ABROAD -> ArchTile(KanzIcon.Globe, Tone.Mint)
    t.icon != null -> ArchTile(t.icon!!.icon, t.icon!!.tone)
    t.category == Category.TRANSPORT -> ArchTile(KanzIcon.Fuel, Tone.Saffron)
    else -> ArchTile(t.category.icon, t.category.tone)
}

@Composable
fun TransactionRow(t: TransactionDto, onClick: () -> Unit, modifier: Modifier = Modifier, time: Boolean = false, by: Boolean = false) {
    val whenText = if (time) clockTime(t.at) else dateTime(t.at)
    ListRow(transactionTitle(t), if (by && t.byName != null) firstName(t.byName!!) + KanzMoney.NBSP + "·" + KanzMoney.NBSP + whenText else whenText, modifier, onClick, { TransactionTile(t) }) { SignedAmount(t.amount) }
}

@Composable
fun CenterText(text: String, style: TextStyle = Kanz.type.body, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = KanzColors.Subtle) = Text(text, modifier.fillMaxWidth(), color, style = style, textAlign = TextAlign.Center)

/** Vertical list of rows with the usual 14 dp gap. */
@Composable
fun Rows(modifier: Modifier = Modifier, gap: Int = 14, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(gap.dp), content = content)

/** A label and choices that wrap onto more lines. */
@Composable
fun <T> ChipGroup(label: String, options: List<T>, selected: T?, name: @Composable (T) -> String, onSelect: (T) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(label, color = KanzColors.Subtle, style = Kanz.type.caption)
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { o -> Chip(name(o), o == selected, { onSelect(o) }) } }
}
