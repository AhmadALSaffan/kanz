package com.kanz.feature.profile

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.BuildSettings
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.Sharing
import com.kanz.platform.StatusBarIcons
import com.kanz.platform.rememberPhotoPicker
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Every demo visit gets its own copy of the account under a private address; people know it by this one. */
private const val DEMO_EMAIL = "demo@kanz.test"

// ---- 36 Profile ----

data class ProfileState(val user: UserDto? = null, val unread: Int = 0, val busy: Boolean = false)
sealed interface PhotoEffect { data object Saved : PhotoEffect; data object Removed : PhotoEffect; data class Failed(val problem: Problem) : PhotoEffect }
class ProfileViewModel(private val session: SessionRepository, accounts: AccountRepository, private val photos: PhotoRepository) : ViewModel() {
    private val busy = MutableStateFlow(false); private val done = Channel<PhotoEffect>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    val state: StateFlow<ProfileState> = combine(session.state, accounts.home.snapshot, busy) { s, h, b -> ProfileState(s.userOrNull, h?.value?.unread ?: 0, b) }.stateIn(viewModelScope, SharingStarted.Eagerly, ProfileState(session.state.value.userOrNull))
    fun refresh() { viewModelScope.launch { session.refreshUser() } }
    fun savePhoto(jpeg: ByteArray) = photo(PhotoEffect.Saved) { photos.save(jpeg) }
    fun removePhoto() = photo(PhotoEffect.Removed) { photos.remove() }
    private fun photo(success: PhotoEffect, run: suspend () -> Outcome<Unit>) { if (busy.value) return; busy.value = true; viewModelScope.launch { val r = run(); busy.value = false; done.send(r.problemOrNull?.let { PhotoEffect.Failed(it) } ?: success) } }
    fun signOut() { viewModelScope.launch { session.signOut() } }
}

@Composable
fun ProfileScreen(go: Navigator, onLanguage: (AppLanguage) -> Unit) {
    val vm = koinViewModel<ProfileViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val clipboard = LocalClipboardManager.current; val messages = LocalMessages.current; val copied = stringResource(Res.string.copied); val language = LocalLanguage.current; var leaving by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); RefreshOnResume(vm::refresh); val u = state.user ?: return
    var choosing by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<Problem?>(null) }; val bad = stringResource(Res.string.photo_bad); val saved = stringResource(Res.string.photo_saved); val removed = stringResource(Res.string.photo_removed)
    val pick = rememberPhotoPicker { if (it == null) messages.show(bad) else vm.savePhoto(it) }
    LaunchedEffect(Unit) { vm.effects.collect { e -> problem = (e as? PhotoEffect.Failed)?.problem; if (e == PhotoEffect.Saved) messages.show(saved) else if (e == PhotoEffect.Removed) messages.show(removed) } }
    val failed = problemText(problem); LaunchedEffect(failed) { failed?.let { messages.show(it); problem = null } }
    Page(bottomSpace = BottomBarSpace + bottomInset()) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            PhotoButton(u.name, state.busy) { if (u.photo == null) pick() else choosing = true }; Text(u.name, Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() }, style = Kanz.type.title.copy(fontSize = 24.sp, lineHeight = 32.sp), textAlign = TextAlign.Center); Text(KanzMoney.ltr(if (u.isDemo) DEMO_EMAIL else u.email), color = KanzColors.Subtle, style = Kanz.type.label)
            if (u.isDemo) Box(Modifier.padding(top = 10.dp).background(KanzColors.Saffron, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 5.dp)) { Text(stringResource(Res.string.demo), color = KanzColors.Deep, style = Kanz.type.small.copy(fontWeight = FontWeight.Medium)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 20.dp).background(KanzColors.Palm, KanzShapes.Card).padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(stringResource(Res.string.your_kanz_id), color = KanzColors.Mint, style = Kanz.type.small); Text(KanzMoney.ltr(u.kanzId), color = Color.White, style = Kanz.type.bodyStrong) }
            RoundButton(KanzIcon.Scan, stringResource(Res.string.my_code), { go.to(Route.Scan(myCode = true)) }, back = Color.White.copy(alpha = 0.14f), front = Color.White)
            RoundButton(KanzIcon.Copy, stringResource(Res.string.copy_kanz_id), { clipboard.setText(AnnotatedString(u.kanzId)); messages.show(copied) }, back = Color.White.copy(alpha = 0.14f), front = Color.White)
        }
        Group { ProfileRow(KanzIcon.Profile, Res.string.personal_details, stringResource(Res.string.personal_details_text)) { go.to(Route.PersonalDetails) }
            ProfileRow(KanzIcon.Shield, Res.string.security, stringResource(Res.string.security_text)) { go.to(Route.Security) }
            // The other language is written in its own script and font.
            val other = if (language == AppLanguage.Arabic) "English" else "العربية"; val font = LocalOtherFont.current; val start = stringResource(Res.string.language_text)
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).press { onLanguage(if (language == AppLanguage.Arabic) AppLanguage.English else AppLanguage.Arabic) }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { ArchTile(KanzIcon.Globe, Tone.White); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(stringResource(Res.string.language), style = Kanz.type.bodyStrong); Text(buildAnnotatedString { append("$start "); withStyle(SpanStyle(fontFamily = font)) { append(other) } }, color = KanzColors.Subtle, style = Kanz.type.small) }; RowChevron() }
        }
        Group { ProfileRow(KanzIcon.Bell, Res.string.notifications, if (state.unread == 0) stringResource(Res.string.no_new) else pluralStringResource(Res.plurals.new_notices, state.unread, state.unread)) { go.to(Route.Notifications) }; ProfileRow(KanzIcon.Chat, Res.string.help, stringResource(Res.string.help_text)) { go.to(Route.Help) }; ProfileRow(KanzIcon.SignOut, Res.string.sign_out, null) { leaving = true } }
        CenterText(stringResource(Res.string.concept_line), Kanz.type.small, Modifier.padding(top = 18.dp))
    }
    if (choosing) KanzSheet({ choosing = false }, stringResource(Res.string.photo_title), stringResource(Res.string.photo_text)) { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KanzButton(stringResource(Res.string.photo_change), { choosing = false; pick() }); KanzButton(stringResource(Res.string.photo_remove), { choosing = false; vm.removePhoto() }, look = ButtonLook.Mist)
    } }
    if (leaving) ConfirmSheet(stringResource(Res.string.sign_out_title), stringResource(Res.string.sign_out_text), stringResource(Res.string.sign_out), { leaving = false; vm.signOut() }, { leaving = false })
}
/** The picture with a small plus: the way to add or change it. */
@Composable
private fun PhotoButton(name: String, busy: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (LocalMyPhoto.current == null) Res.string.photo_add else Res.string.photo_title)
    val dim by animateFloatAsState(if (busy) 0.45f else 1f, tween(KanzMotion.Base))
    Box(Modifier.press(enabled = !busy, onClick = onClick).semantics { contentDescription = label; role = Role.Button }) {
        MyAvatar(name, Modifier.graphicsLayer { alpha = dim }, size = 92.dp, fontSize = 28)
        Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(34.dp).background(Color.White, RoundedCornerShape(13.dp)).padding(3.dp).background(KanzColors.Pomegranate, RoundedCornerShape(10.dp)), Alignment.Center) { KanzIcon(KanzIcon.Add, size = 16.dp, tint = Color.White) }
    }
}
@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(KanzColors.Mist, KanzShapes.Card).padding(14.dp), Arrangement.spacedBy(12.dp), content = content)
@Composable
private fun ProfileRow(icon: KanzIcon, title: StringResource, text: String?, onClick: () -> Unit) = ListRow(stringResource(title), text, onClick = onClick, leading = { ArchTile(icon, Tone.White) }) { RowChevron() }

// ---- Personal details (not in the handoff) ----

data class DetailsState(val user: UserDto? = null, val name: String = "", val phone: String = "", val busy: Boolean = false, val problem: Problem? = null) { val changed get() = name.trim() != user?.name || phone != user.phone.orEmpty(); val valid get() = Rules.isName(name) && (phone.isEmpty() || Rules.isMobile(phone)) }
sealed interface DetailsEvent { data class Name(val text: String) : DetailsEvent; data class Phone(val text: String) : DetailsEvent; data object Save : DetailsEvent; data class Delete(val password: String) : DetailsEvent }
class DetailsViewModel(private val session: SessionRepository) : ViewModel() {
    private val form: MutableStateFlow<DetailsState>; val state: StateFlow<DetailsState>; private val saved = Channel<Unit>(Channel.BUFFERED); val effects = saved.receiveAsFlow()
    init { val u = session.state.value.userOrNull; form = MutableStateFlow(DetailsState(u, u?.name.orEmpty(), u?.phone.orEmpty())); state = combine(form, session.state) { f, s -> f.copy(user = s.userOrNull) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value) }
    fun onEvent(event: DetailsEvent) { when (event) {
        is DetailsEvent.Name -> form.update { it.copy(name = event.text) }; is DetailsEvent.Phone -> form.update { it.copy(phone = event.text.filter { c -> c in '0'..'9' }.removePrefix("0").take(9)) }
        DetailsEvent.Save -> work { session.updateUser(UpdateUserRequest(name = form.value.name.trim(), phone = form.value.phone)).also { it.onOk { saved.send(Unit) } } }
        is DetailsEvent.Delete -> work { session.deleteAccount(event.password) }
    } }
    private fun work(run: suspend () -> Outcome<Unit>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}
@Composable
fun DetailsScreen(go: Navigator) {
    val vm = koinViewModel<DetailsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; val messages = LocalMessages.current; val saved = stringResource(Res.string.saved); var deleting by remember { mutableStateOf(false) }; StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { messages.show(saved); go.back() } }
    val u = state.user ?: return
    Page(top = { TopBar(stringResource(Res.string.personal_details), go::back) }, bottom = { if (!deleting) ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.save), { on(DetailsEvent.Save) }, enabled = state.changed && state.valid, loading = state.busy && !deleting) }) {
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.full_name), state.name, { on(DetailsEvent.Name(it)) }, error = stringResource(Res.string.error_name).takeIf { !Rules.isName(state.name) }, max = Rules.NAME_MAX, capitalization = KeyboardCapitalization.Words)
            KanzField(stringResource(Res.string.email), if (u.isDemo) DEMO_EMAIL else u.email, { }, hint = stringResource(Res.string.email_fixed), enabled = false, ltr = true)
            KanzField(stringResource(Res.string.mobile_number), state.phone, { on(DetailsEvent.Phone(it)) }, error = stringResource(Res.string.error_mobile).takeIf { state.phone.isNotEmpty() && !Rules.isMobile(state.phone) }, hint = stringResource(Res.string.mobile_text), prefix = "+966", placeholder = stringResource(Res.string.optional), keyboard = KeyboardType.Phone, ltr = true, ime = ImeAction.Done)
            if (!u.isDemo) { KanzButton(stringResource(Res.string.change_password), { go.to(Route.ChangePassword) }, look = ButtonLook.Mist, icon = KanzIcon.Key); Box(Modifier.fillMaxWidth(), Alignment.Center) { TextAction(stringResource(Res.string.delete_account), { deleting = true }, color = KanzColors.Pomegranate) } }
        }
    }
    if (deleting) { var password by remember { mutableStateOf("") }
        KanzSheet({ deleting = false }, stringResource(Res.string.delete_account), stringResource(Res.string.delete_account_text)) { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { KanzField(stringResource(Res.string.password), password, { password = it }, password = true, ime = ImeAction.Done, max = Rules.PASSWORD_MAX); ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.delete_account), { on(DetailsEvent.Delete(password)) }, enabled = password.isNotEmpty(), loading = state.busy) } }
    }
}

// ---- 35 Help: questions and an email, no made-up chat ----

@Composable
fun HelpScreen(go: Navigator) {
    val sharing = koinInject<Sharing>(); var open by rememberSaveable { mutableIntStateOf(-1) }; StatusBarIcons(light = false); val subject = stringResource(Res.string.app_name)
    val questions = listOf(Res.string.faq_real_q to Res.string.faq_real_a, Res.string.faq_server_q to Res.string.faq_server_a, Res.string.faq_send_q to Res.string.faq_send_a, Res.string.faq_wrong_q to Res.string.faq_wrong_a, Res.string.faq_card_q to Res.string.faq_card_a, Res.string.faq_pin_q to Res.string.faq_pin_a)
    Page(top = { TopBar(stringResource(Res.string.help), go::back) }, bottom = if (BuildSettings.SUPPORT_EMAIL.isEmpty()) null else { { KanzButton(stringResource(Res.string.email_us), { sharing.email(BuildSettings.SUPPORT_EMAIL, subject) }, look = ButtonLook.Ink, icon = KanzIcon.Chat) } }) {
        Text(stringResource(Res.string.help_title), Modifier.padding(top = 24.dp, bottom = 18.dp).semantics { heading() }, style = Kanz.type.title)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { questions.forEachIndexed { i, (q, a) -> val shown = open == i; val turn by animateFloatAsState(if (shown) 90f else 0f, if (LocalReduceMotion.current) snap() else KanzMotion.settle()); val rtl = LocalLanguage.current == AppLanguage.Arabic
            Column(Modifier.fillMaxWidth().appear(i, 12f).press { open = if (shown) -1 else i }.background(KanzColors.Mist, KanzShapes.Row).padding(18.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Text(stringResource(q), Modifier.weight(1f), style = Kanz.type.bodyStrong); KanzIcon(KanzIcon.Chevron, Modifier.graphicsLayer { rotationZ = if (rtl) -turn else turn }, size = 18.dp, tint = KanzColors.Subtle) }
                AnimatedVisibility(shown) { Text(stringResource(a), Modifier.padding(top = 10.dp), KanzColors.Subtle, style = Kanz.type.body.copy(lineHeight = 23.sp)) } }
        } }
    }
}
