package com.kanz.feature.common

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.transfers.account
import com.kanz.navigation.*
import com.kanz.resources.*
import org.jetbrains.compose.resources.stringResource

/** Where a payment comes from: an account, or a card of the main account. */
data class PaySource(val account: AccountDto, val card: CardDto? = null) { val key get() = card?.id ?: account.id }

/** Accounts the person may spend from. A family member with "view only" cannot. */
fun paySources(home: HomeDto?, cards: List<CardDto>?): List<PaySource> {
    if (home == null) return emptyList()
    val family = home.family?.takeIf { it.myRole != FamilyRole.VIEW }
    return listOfNotNull(PaySource(home.main), family?.let { PaySource(it.account) }) + cards.orEmpty().filter { it.status == CardStatus.ACTIVE }.map { PaySource(home.main, it) }
}
fun List<PaySource>.chosen(key: String?) = find { it.key == key } ?: firstOrNull()

@Composable
fun sourceName(source: PaySource) = source.card?.let { cardName(it) + " " + KanzMoney.ltr("•• ${it.last4}") } ?: (accountName(source.account) + (source.account.last4?.let { " " + KanzMoney.ltr("•• $it") } ?: ""))

/** One line with the source. Tapping it lets the person choose another one. */
@Composable
fun PayFromRow(sources: List<PaySource>, chosen: PaySource?, onChoose: (PaySource) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    if (chosen == null) return
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).press(sources.size > 1) { open = true }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(stringResource(Res.string.pay_with), color = KanzColors.Subtle, style = Kanz.type.label)
        Text(sourceName(chosen), Modifier.weight(1f), style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.End)
        if (sources.size > 1) RowChevron()
    }
    if (open) KanzSheet({ open = false }, stringResource(Res.string.pay_with)) { Rows { sources.forEach { s ->
        ListRow(sourceName(s), if (s.card == null) money(s.account.balance) else stringResource(Res.string.card_used), onClick = { onChoose(s); open = false }, leading = { if (s.card != null) ArchTile(KanzIcon.Card, Tone.Mist) else if (s.account.kind == AccountKind.FAMILY) ArchTile(KanzIcon.People, Tone.Mint) else ArchTile(KanzIcon.Cash, Tone.Saffron) }) { if (s.key == chosen.key) KanzIcon(KanzIcon.Check, tint = KanzColors.Palm) }
    } } }
}
