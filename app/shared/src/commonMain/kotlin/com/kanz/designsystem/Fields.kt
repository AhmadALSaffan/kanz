package com.kanz.designsystem

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kanz.resources.*
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

/** Label above a 58 dp box. [error] shows after the field loses focus. */
/** Groups nine digits as 2, 3 and 4; the value itself stays plain digits. */
private val MobileGroups = VisualTransformation { text ->
    val shown = text.text.take(2) + (if (text.length > 2) " " else "") + text.text.drop(2).take(3) + (if (text.length > 5) " " else "") + text.text.drop(5)
    TransformedText(AnnotatedString(shown), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset + (if (offset > 2) 1 else 0) + if (offset > 5) 1 else 0
        override fun transformedToOriginal(offset: Int) = (offset - (if (offset > 2) 1 else 0) - if (offset > 6) 1 else 0).coerceIn(0, text.length)
    })
}

@Composable
fun KanzField(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, hint: String? = null, prefix: String? = null, placeholder: String? = null,
    keyboard: KeyboardType = KeyboardType.Text, ime: ImeAction = ImeAction.Next, onDone: () -> Unit = {}, password: Boolean = false, ltr: Boolean = false, content: ContentType? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None, max: Int = 128, enabled: Boolean = true, selectOnFocus: Boolean = false,
) {
    // A filled field starts with the cursor after the text. With only a String it would start before it.
    var edit by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (edit.text == value) edit else edit.copy(value, TextRange(value.length), null)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    var touched by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    val showError = error != null && touched && value.isNotEmpty() || error != null && error == LocalServerError.current
    val style = Kanz.type.body.copy(fontSize = 17.sp, fontWeight = FontWeight.Medium, color = if (enabled) KanzColors.Ink else KanzColors.Subtle, textDirection = if (ltr || password) TextDirection.Ltr else TextDirection.Content)
    Column(modifier, Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.clearAndSetSemantics { }, color = KanzColors.Subtle, style = Kanz.type.caption)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).background(KanzColors.Mist, KanzShapes.Field)
                .border(2.dp, if (showError) KanzColors.Pomegranate else if (focused) KanzColors.Ink else Color.Transparent, KanzShapes.Field).padding(horizontal = 18.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            val inner: @Composable RowScope.() -> Unit = {
                prefix?.let { Text(it, color = KanzColors.Subtle, style = Kanz.type.body.copy(fontSize = 17.sp)) }
                BasicTextField(
                    shown, { if (it.text.length <= max) { edit = it; if (it.text != value) onChange(it.text) } },
                    Modifier.weight(1f).onFocusChanged { if (it.isFocused) { if (selectOnFocus && !hadFocus) edit = shown.copy(selection = TextRange(0, value.length)); hadFocus = true } else if (hadFocus) touched = true }.semantics { contentDescription = label; if (showError) error(error); content?.let { contentType = it } },
                    enabled = enabled, textStyle = style, singleLine = true, interactionSource = source, cursorBrush = SolidColor(KanzColors.Pomegranate),
                    visualTransformation = if (password && !visible) PasswordVisualTransformation() else if (keyboard == KeyboardType.Phone) MobileGroups else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(capitalization, autoCorrectEnabled = !password && keyboard == KeyboardType.Text, keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ime),
                    keyboardActions = KeyboardActions(onDone = { onDone() }, onSearch = { onDone() }),
                    decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty() && placeholder != null) Text(placeholder, color = KanzColors.Subtle, style = Kanz.type.body); field() } },
                )
            }
            // Numbers, emails and codes keep their left to right order on Arabic screens.
            if (ltr || password) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically, inner) } else inner()
            if (password) Box(Modifier.size(44.dp).press { visible = !visible }.semantics { }, Alignment.Center) {
                KanzIcon(if (visible) KanzIcon.Lock else KanzIcon.Eye, tint = KanzColors.Subtle, label = stringResource(if (visible) Res.string.hide_password else Res.string.show_password))
            }
        }
        if (showError) Text(error, color = KanzColors.Pomegranate, style = Kanz.type.small) else if (hint != null) Text(hint, color = KanzColors.Subtle, style = Kanz.type.small)
    }
}

/** Lets a form show an error that came from the server even before the field lost focus. */
val LocalServerError = compositionLocalOf<String?> { null }

/** Looks like a field, opens a picker. */
@Composable
fun PickerField(label: String, value: String?, placeholder: String, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) = Column(modifier, Arrangement.spacedBy(8.dp)) {
    Text(label, color = KanzColors.Subtle, style = Kanz.type.caption)
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).press(onClick = onClick).background(KanzColors.Mist, KanzShapes.Field).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        leading?.invoke()
        Text(value ?: placeholder, Modifier.weight(1f), color = if (value == null) KanzColors.Subtle else KanzColors.Ink, style = Kanz.type.body.copy(fontSize = 17.sp, fontWeight = if (value == null) FontWeight.Normal else FontWeight.Medium))
        RowChevron()
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().heightIn(min = 54.dp).background(KanzColors.Mist, RoundedCornerShape(27.dp)).padding(horizontal = 18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        KanzIcon(KanzIcon.Search, tint = KanzColors.Subtle)
        BasicTextField(value, { if (it.length <= 60) onChange(it) }, Modifier.weight(1f).semantics { contentDescription = placeholder }, textStyle = Kanz.type.body.copy(color = KanzColors.Ink), singleLine = true, cursorBrush = SolidColor(KanzColors.Pomegranate),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text(placeholder, color = KanzColors.Subtle, style = Kanz.type.body); field() } })
        if (value.isNotEmpty()) Box(Modifier.size(44.dp).press { onChange("") }, Alignment.Center) { KanzIcon(KanzIcon.Close, size = 18.dp, tint = KanzColors.Subtle, label = stringResource(Res.string.close)) }
    }

/** 4 dp track, 20 dp thumb. Values are whole steps, so money never becomes a fraction. */
@Composable
fun KanzSlider(value: Long, range: LongRange, step: Long, onChange: (Long) -> Unit, label: String, valueText: String, modifier: Modifier = Modifier, onFinished: () -> Unit = {}) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val change by rememberUpdatedState(onChange); val finished by rememberUpdatedState(onFinished)
    val fraction = ((value - range.first).toFloat() / (range.last - range.first)).coerceIn(0f, 1f)
    fun at(x: Float, width: Int, thumb: Float): Long {
        val f = ((x - thumb) / (width - 2 * thumb)).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
        return (range.first + ((range.last - range.first) * f / step).roundToInt() * step).coerceIn(range)
    }
    Box(
        modifier.fillMaxWidth().height(44.dp)
            .pointerInput(range, step, rtl) { detectTapGestures { change(at(it.x, size.width, 10.dp.toPx())); finished() } }
            .pointerInput(range, step, rtl) { detectHorizontalDragGestures(onDragEnd = { finished() }) { c, _ -> c.consume(); change(at(c.position.x, size.width, 10.dp.toPx())) } }
            .semantics { contentDescription = label; stateDescription = valueText; progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f); setProgress { f -> change((range.first + ((range.last - range.first) * f / step).roundToInt() * step).coerceIn(range)); finished(); true } }
            .drawBehind {
                val r = 10.dp.toPx(); val h = 4.dp.toPx(); val cy = size.height / 2; val w = size.width - 2 * r
                val x = r + w * (if (rtl) 1f - fraction else fraction)
                drawRoundRect(KanzColors.TrackNeutral, Offset(0f, cy - h / 2), Size(size.width, h), CornerRadius(h / 2))
                if (rtl) drawRoundRect(KanzColors.Pomegranate, Offset(x, cy - h / 2), Size(size.width - x, h), CornerRadius(h / 2)) else drawRoundRect(KanzColors.Pomegranate, Offset(0f, cy - h / 2), Size(x, h), CornerRadius(h / 2))
                drawCircle(KanzColors.Pomegranate, r, Offset(x, cy))
            },
    )
}

/** A field for riyals. Digits and one point only. */
@Composable
fun AmountField(label: String, value: String, modifier: Modifier = Modifier, hint: String? = null, placeholder: String? = null, ime: ImeAction = ImeAction.Next, onChange: (String) -> Unit) =
    KanzField(label, value, { new -> onChange(new.filter { it in '0'..'9' || it == '.' }) }, modifier, stringResource(Res.string.error_amount).takeIf { value.isNotEmpty() && com.kanz.core.Money.parse(value) == null }, hint, KanzMoney.RIYAL, placeholder, KeyboardType.Decimal, ime, ltr = true, max = 10)
