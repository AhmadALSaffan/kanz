package com.kanz.designsystem

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kanz.resources.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** [mirrored] icons point somewhere, so they flip in Arabic. Done here, so both platforms behave the same. */
enum class KanzIcon(val res: DrawableResource, val mirrored: Boolean = false) {
    Add(Res.drawable.ic_add), Minus(Res.drawable.ic_minus), Back(Res.drawable.ic_back, true), Backspace(Res.drawable.ic_backspace, true), Bell(Res.drawable.ic_bell),
    Bill(Res.drawable.ic_bill), Cafe(Res.drawable.ic_cafe), Car(Res.drawable.ic_car), Card(Res.drawable.ic_card), Cash(Res.drawable.ic_cash),
    Chat(Res.drawable.ic_chat, true), Check(Res.drawable.ic_check), Chevron(Res.drawable.ic_chevron, true), Clock(Res.drawable.ic_clock), Close(Res.drawable.ic_close),
    Copy(Res.drawable.ic_copy), Delete(Res.drawable.ic_delete), Donate(Res.drawable.ic_donate), Education(Res.drawable.ic_education), Electricity(Res.drawable.ic_electricity),
    Eye(Res.drawable.ic_eye), Fingerprint(Res.drawable.ic_fingerprint), Freeze(Res.drawable.ic_freeze), Fuel(Res.drawable.ic_fuel), Globe(Res.drawable.ic_globe),
    Government(Res.drawable.ic_government), Groceries(Res.drawable.ic_groceries), Home(Res.drawable.ic_home), IdCard(Res.drawable.ic_id_card), Insights(Res.drawable.ic_insights),
    Key(Res.drawable.ic_key), Lock(Res.drawable.ic_lock), More(Res.drawable.ic_more), Passport(Res.drawable.ic_passport), People(Res.drawable.ic_people),
    Phone(Res.drawable.ic_phone), Plane(Res.drawable.ic_plane, true), Profile(Res.drawable.ic_profile), Request(Res.drawable.ic_request, true), Scan(Res.drawable.ic_scan),
    Search(Res.drawable.ic_search), Send(Res.drawable.ic_send, true), Settings(Res.drawable.ic_settings), Share(Res.drawable.ic_share), Shield(Res.drawable.ic_shield),
    Shopping(Res.drawable.ic_shopping), SignOut(Res.drawable.ic_sign_out, true), Torch(Res.drawable.ic_torch), Water(Res.drawable.ic_water), Wifi(Res.drawable.ic_wifi),
}

@Composable
fun KanzIcon(icon: KanzIcon, modifier: Modifier = Modifier, size: Dp = 20.dp, tint: Color = LocalContentColor.current, label: String? = null) {
    val flip = icon.mirrored && LocalLayoutDirection.current == LayoutDirection.Rtl
    Icon(painterResource(icon.res), label, modifier.size(size).graphicsLayer { scaleX = if (flip) -1f else 1f }, tint)
}
