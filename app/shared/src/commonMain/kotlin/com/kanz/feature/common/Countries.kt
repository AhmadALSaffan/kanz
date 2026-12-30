package com.kanz.feature.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kanz.core.RateDto
import com.kanz.designsystem.*
import com.kanz.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The country's flag. Its name is always written next to it, so screen readers skip the picture. */
@Composable
fun Flag(country: String, modifier: Modifier = Modifier, width: Dp = 40.dp) {
    val flag = Res.allDrawableResources["flag_${country.lowercase()}"] ?: return KanzIcon(KanzIcon.Globe, modifier)
    val shape = RoundedCornerShape(width / 6)
    // Nepal's flag is not a rectangle, so it is never cut.
    Image(painterResource(flag), null, modifier.size(width, width * 0.7f).clip(shape).border(1.dp, KanzColors.Ink.copy(alpha = 0.1f), shape), contentScale = if (country == "NP") ContentScale.Fit else ContentScale.Crop)
}

/** Letters people leave out when they type: accents, and the different forms of alif. */
private fun plain(text: String) = buildString { text.lowercase().forEach { c -> append(when (c) { 'أ', 'إ', 'آ' -> 'ا'; 'ة' -> 'ه'; 'ى' -> 'ي'; 'ô', 'ó', 'ã' -> if (c == 'ã') 'a' else 'o'; 'é' -> 'e'; 'í' -> 'i'; 'ü' -> 'u'; '’' -> '\''; else -> c }) } }

@Composable
fun CountrySheet(countries: List<RateDto>, selected: String?, onDismiss: () -> Unit, onChoose: (String) -> Unit) = KanzSheet(onDismiss, stringResource(Res.string.choose_country), scrolls = false) {
    var search by remember { mutableStateOf("") }
    val named = countries.map { it to countryName(it.country) }
    val sorted = remember(named) { named.sortedBy { plain(it.second) } }
    val found = remember(sorted, search) { val q = plain(search.trim()); if (q.isEmpty()) sorted else sorted.filter { (rate, name) -> q in plain(name) || rate.currency.lowercase().startsWith(q) } }
    SearchField(search, { search = it }, stringResource(Res.string.search_country))
    LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.86f).imePadding(), contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (found.isEmpty()) item { Text(stringResource(Res.string.no_country), Modifier.padding(top = 12.dp), KanzColors.Subtle, style = Kanz.type.body) }
        items(found, key = { it.first.country }) { (rate, name) ->
            ListRow(name, rate.currency, onClick = { onChoose(rate.country) }, leading = { Flag(rate.country, width = 46.dp) }) { if (rate.country == selected) KanzIcon(KanzIcon.Check, tint = KanzColors.Pomegranate) }
        }
    }
}
