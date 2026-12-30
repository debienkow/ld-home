package de.dennis.wombicoon

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

const val EXTRA_ZIEL = "ziel"

val Card = Color(0xFF14254A)
val Blue = Color(0xFF2462D4)
val Soft = Color(0xFFA9C6FF)
val Muted = Color(0xFFC3CCE6)
val Light = Color(0xFFE8EAF0)
val Good = Color(0xFF8FDCB2)
val Warn = Color(0xFFFF9B9B)

private val ZIELE = setOf("einkauf", "sprechen", "termin", "route", "saldo", "ausgabe", "einladungen")

class MainActivity : ComponentActivity() {
    private val ziel = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) take(intent)
        setContent {
            val signedIn by Repo.signedIn.collectAsState()
            if (signedIn) Nav(ziel) else SwipeAway { LoginScreen(remember { Repo.auth.currentUser?.email ?: intent.getStringExtra("mail") ?: "" }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    private fun take(i: Intent?) { ziel.value = i?.getStringExtra(EXTRA_ZIEL)?.takeIf { it in ZIELE } ?: return }
}

@Composable
private fun Nav(ziel: MutableStateFlow<String?>) {
    val nav = rememberSwipeDismissableNavController()
    val target by ziel.collectAsState()
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { Repo.scope.launchSafe { Invites.check(ctx.applicationContext) } }
    LaunchedEffect(Unit) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    SwipeDismissableNavHost(nav, startDestination = "start") {
        composable("start") { SwipeAway { StartScreen(nav) } }
        composable("einkauf") { ShopsScreen(nav) }
        composable("liste/{laden}") { ListScreen(it.arguments?.getString("laden")?.removePrefix("_") ?: "") }
        composable("sprechen") { SpeakScreen() }
        composable("termin") { EventScreen(false) }
        composable("route") { EventScreen(true) }
        composable("einladungen") { InviteScreen() }
        composable("saldo") { MoneyScreen(nav) }
        composable("ausgabe") { ExpenseScreen { nav.popBackStack() } }
        composable("abmelden") { SignOutScreen { nav.popBackStack() } }
    }
    LaunchedEffect(target) {
        val t = target ?: return@LaunchedEffect
        ziel.value = null
        nav.navigate(t) { popUpTo("start") }
    }
}

// --- Bausteine

@Composable
private fun Page(content: ScalingLazyListScope.() -> Unit) {
    val list = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Scaffold(Modifier.background(Color.Black), timeText = { TimeText() }, positionIndicator = { PositionIndicator(scalingLazyListState = list) }) {
        ScalingLazyColumn(
            Modifier.fillMaxSize(), state = list, autoCentering = null, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 30.dp, bottom = 52.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
        )
    }
}

@Composable
private fun T(s: String, size: Int = 15, color: Color = Light, bold: Boolean = false, lines: Int = 3, modifier: Modifier = Modifier) =
    Text(s, modifier, color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.Center, maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
private fun Pill(label: String, modifier: Modifier = Modifier, sub: String? = null, icon: String? = null, bg: Color = Card, enabled: Boolean = true, onTap: () -> Unit) {
    val view = LocalView.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(26.dp)).background(if (enabled) bg else Color(0xFF262D3A))
            .clickable(enabled = enabled) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); onTap() }.padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) Text(icon, fontSize = 20.sp)
        Column(Modifier.weight(1f), horizontalAlignment = if (icon == null && sub == null) Alignment.CenterHorizontally else Alignment.Start) {
            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// --- Anmelden

@Composable
private fun Field(value: String, hint: String, password: Boolean, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 15.sp), cursorBrush = SolidColor(Soft),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (password) KeyboardType.Password else KeyboardType.Email, imeAction = if (password) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp)).background(Card).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = Muted, fontSize = 15.sp)
                inner()
            }
        },
    )
}

@Composable
private fun LoginScreen(first: String) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var mail by rememberSaveable { mutableStateOf(first) }
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go() {
        if (busy || mail.isBlank() || pw.isEmpty()) return
        focus.clearFocus(); keyboard?.hide()
        busy = true; error = null
        scope.launch { error = Repo.signIn(mail, pw); busy = false; if (error != null) pw = "" }
    }
    // Zugangsdaten aus dem Installationsskript: einmal lesen, sofort löschen
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        while (true) {
            val (m, p) = Repo.takeLogin(ctx) ?: run { delay(2_000); null } ?: continue
            busy = true; error = null; mail = m
            error = Repo.signIn(m, p); busy = false
        }
    }
    Page {
        item { T("WombiCoon", 17, bold = true) }
        item { T("Melde dich mit deinem WombiCoon-Konto an.", 13, Muted) }
        item { Field(mail, "E-Mail", false) { mail = it } }
        item { Field(pw, "Passwort", true, { go() }) { pw = it } }
        error?.let { e -> item { T(e, 13, Warn) } }
        item { Pill(if (busy) "Moment …" else "Anmelden", bg = Blue, enabled = !busy && mail.isNotBlank() && pw.isNotEmpty()) { go() } }
    }
}

@Composable
private fun SignOutScreen(back: () -> Unit) {
    Page {
        item { T("Auf der Uhr abmelden?", 16, bold = true) }
        item { T("Zum erneuten Anmelden brauchst du dein Passwort.", 13, Muted) }
        item { Pill("Abmelden", bg = Color(0xFF8E2F35)) { Repo.scope.launchSafe { Repo.signOut() } } }
        item { Pill("Abbrechen", onTap = back) }
    }
}

// --- Start

@Composable
private fun StartScreen(nav: NavHostController) {
    var count by remember { mutableIntStateOf(Repo.itemCount()) }
    var money by remember { mutableStateOf(Repo.money()) }
    var next by remember { mutableStateOf<Event?>(null) }
    var open by remember { mutableStateOf<List<Invite>>(emptyList()) }
    LaunchedEffect(Unit) { runCatching { Repo.loadItems() }; count = Repo.itemCount() }
    LaunchedEffect(Unit) {
        val ev = Repo.events(all = true)
        next = upcoming(ev, Repo.me, LocalDateTime.now()).firstOrNull(); open = invites(ev, Repo.me, LocalDate.now())
    }
    LaunchedEffect(Unit) { Repo.loadMoney(5); money = Repo.money() }
    Page {
        item { T("WombiCoon", 14, Muted) }
        if (open.isNotEmpty()) item {
            Pill(if (open.size == 1) "Einladung" else "${open.size} Einladungen", sub = open.first().e.title, icon = "💌", bg = Blue) { nav.navigate("einladungen") }
        }
        item { Pill("Einkauf", sub = when { count < 0 -> null; count == 0 -> "Nichts auf der Liste"; count == 1 -> "1 Artikel"; else -> "$count Artikel" }, icon = "🛒") { nav.navigate("einkauf") } }
        item { Pill("Einsprechen", sub = "Artikel auf die Liste", icon = "🎤") { nav.navigate("sprechen") } }
        item { Pill("Nächster Termin", sub = next?.title, icon = "📅") { nav.navigate("termin") } }
        item { Pill("Saldo", sub = money?.let { (if (it.cents == 0L) "" else money(kotlin.math.abs(it.cents)) + " · ") + Repo.saldoText(it) }, icon = "💶") { nav.navigate("saldo") } }
        item { Pill("Neue Ausgabe", icon = "🧾") { nav.navigate("ausgabe") } }
        item { Pill("Abmelden", bg = Color.Black) { nav.navigate("abmelden") } }
    }
}

// --- Einkauf

@Composable
private fun ShopsScreen(nav: NavHostController) {
    var set by remember { mutableStateOf<Shopping?>(null) }
    val items by remember { Repo.openItems() }.collectAsState(null)
    LaunchedEffect(Unit) { set = Repo.shopping() }
    val last = remember { Repo.lastShop }
    Page {
        item { T("Wo bist du?", 16, bold = true) }
        val s = set
        if (s == null) { item { T("Lädt …", 14, Muted) }; return@Page }
        val all = s.shops.map { it.id to it.name } + ("" to "Alle Läden")
        items(all.sortedByDescending { it.first == last }, key = { "l" + it.first }) { (id, name) ->
            val n = items?.let { sortForShop(it, s.cats, s.shops.firstOrNull { x -> x.id == id }).size }
            Pill(name, sub = n?.let { if (it == 1) "1 Artikel" else "$it Artikel" }, bg = if (id == last) Blue else Card) { Repo.lastShop = id; nav.navigate("liste/_$id") }
        }
    }
}

@Composable
private fun ListScreen(shopId: String) {
    val view = LocalView.current
    var set by remember { mutableStateOf<Shopping?>(null) }
    val open by remember { Repo.openItems() }.collectAsState(null)
    // Abgehaktes bleibt bis zum Verlassen an seiner Stelle, damit nichts unter dem Finger wegrutscht
    val ticked = remember { mutableStateMapOf<String, Item>() }
    LaunchedEffect(Unit) { set = Repo.shopping() }
    val s = set
    val now = open
    val shop = s?.shops?.firstOrNull { it.id == shopId }
    val rows = if (s == null || now == null) emptyList() else sortForShop(now.filter { it.id !in ticked } + ticked.values, s.cats, shop)
    val left = rows.count { it.id !in ticked }
    Page {
        item { T(shop?.name ?: "Alle Läden", 16, Soft, bold = true) }
        item { T(if (s == null || now == null) "Lädt …" else if (left == 0) (if (rows.isEmpty()) "Nichts auf der Liste" else "Alles erledigt") else "noch $left Artikel", 13, if (left == 0 && rows.isNotEmpty()) Good else Muted) }
        items(rows, key = { it.id }) { i ->
            val done = i.id in ticked
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(26.dp)).background(if (done) Color(0xFF0C1426) else Card)
                    .clickable {
                        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        if (done) ticked.remove(i.id) else ticked[i.id] = i
                        Repo.setDone(i, !done)
                    }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(if (done) Color(0xFF1D7F4F) else Color(0xFF0A1530)), contentAlignment = Alignment.Center) {
                    Text(if (done) "✓" else s?.cats?.firstOrNull { it.id == i.categoryId }?.icon ?: "🛒", fontSize = 15.sp, color = Color.White)
                }
                Text(
                    i.name, Modifier.weight(1f), color = if (done) Muted else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                if (i.qty.isNotBlank()) Text(i.qty, color = Soft, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SpeakScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var heard by rememberSaveable { mutableStateOf("") }
    var started by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<List<Repo.Added>?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    fun take(text: String) {
        heard = text; busy = true; info = null
        scope.launch { added = Repo.addSpoken(text); busy = false }
    }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val t = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !t.isNullOrBlank()) take(t) else if (added == null) info = "Nichts verstanden."
    }
    fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE").putExtra(RecognizerIntent.EXTRA_PROMPT, "Was braucht ihr?")
        runCatching { mic.launch(i) }.onFailure { info = "Spracheingabe ist auf dieser Uhr nicht verfügbar." }
    }
    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        started = true
        val test = if (BuildConfig.EMU) (ctx as? Activity)?.intent?.getStringExtra("text") else null
        if (test != null) take(test) else listen()
    }
    Page {
        item { T("Einkauf", 14, Muted) }
        if (heard.isNotEmpty()) item { T("„$heard“", 15, bold = true) }
        if (busy) item { T("Moment …", 13, Muted) }
        info?.let { t -> item { T(t, 14, Warn) } }
        added?.let { l ->
            val n = l.count { it.id != null }
            item { T(if (n == 0) "Steht schon auf der Liste" else if (n == 1) "1 Artikel ergänzt" else "$n Artikel ergänzt", 14, Good, bold = true) }
            items(l) { a ->
                // Mehrere Wörter in einem Eintrag lassen sich mit einem Tipp trennen
                if (a.id != null && ' ' in a.name.trim()) Pill(a.name + (if (a.qty.isNotBlank()) " · ${a.qty}" else ""), sub = "Antippen zum Trennen", icon = "✂️", enabled = !busy) {
                    busy = true
                    scope.launch { val neu = Repo.split(a); added = added.orEmpty().flatMap { if (it.id == a.id) neu else listOf(it) }; busy = false }
                } else T((if (a.id == null) "✓ " else "+ ") + a.name + (if (a.qty.isNotBlank()) " · ${a.qty}" else "") + (if (a.id == null) " (schon drauf)" else ""), 14, if (a.id == null) Muted else Light)
            }
            if (n > 0) item { Pill("Rückgängig") { Repo.removeItems(l.mapNotNull { it.id }); added = null; heard = ""; info = "Wieder entfernt." } }
        }
        item { Pill(if (added == null) "Sprechen" else "Noch etwas", icon = "🎤", bg = Blue, enabled = !busy) { listen() } }
    }
}

// --- Termine

@Composable
private fun EventScreen(route: Boolean) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Event>?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    fun go(e: Event) {
        val i = routeIntent(e) ?: return
        runCatching { ctx.startActivity(i) }.onFailure { info = "Google Maps fehlt auf der Uhr." }
    }
    LaunchedEffect(Unit) {
        val l = upcoming(Repo.events(all = true), Repo.me, LocalDateTime.now())
        list = l
        if (route) l.firstOrNull()?.let { go(it) }
    }
    Page {
        val l = list
        val e = l?.firstOrNull()
        if (l == null) item { T("Lädt …", 14, Muted) }
        else if (e == null) item { T("Keine Termine geplant", 16, bold = true) }
        else {
            item { T(e.title, 18, bold = true, lines = 2) }
            if (!e.allDay && e.startTime.isNotBlank()) item { T(e.startTime, 40, Soft, bold = true) }
            item { T(untilText(e, LocalDateTime.now()), 14) }
            if (e.location.isNotBlank()) item { T(e.location, 13, Muted, lines = 3) }
            info?.let { t -> item { T(t, 13, Warn) } }
            if (routeIntent(e) != null) item { Pill("Route", icon = "🧭", bg = Blue) { go(e) } }
            val rest = l.drop(1).take(4)
            if (rest.isNotEmpty()) item { T("Danach", 13, Muted) }
            items(rest) { n -> T("${n.title}\n${whenText(n, LocalDate.now())}", 14, lines = 3, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).padding(8.dp)) }
        }
    }
}

@Composable
private fun InviteScreen() {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Invite>?>(null) }
    var last by remember { mutableStateOf<Pair<Invite, String>?>(null) }
    LaunchedEffect(Unit) { list = invites(Repo.events(all = true, maxAgeMin = 1), Repo.me, LocalDate.now()) }
    fun answer(i: Invite, v: String, text: String) {
        Repo.answer(i.ids, v)
        last = i to text
        list = list?.filter { it.ids != i.ids }
        ctx.getSystemService(android.app.NotificationManager::class.java)?.let { nm -> nm.activeNotifications.filter { n -> n.tag?.startsWith((if (i.e.series) i.e.gid else i.e.id) + "@") == true }.forEach { nm.cancel(it.tag, it.id) } }
    }
    Page {
        last?.let { (i, text) ->
            item { T("$text: ${i.e.title}", 14, Good, bold = true) }
            item { Pill("Rückgängig") { Repo.answer(i.ids, ""); list = listOf(i) + list.orEmpty(); last = null } }
        }
        val l = list
        val i = l?.firstOrNull()
        if (l == null) item { T("Lädt …", 14, Muted) }
        else if (i == null) item { T(if (last == null) "Keine offenen Einladungen" else "Das war die letzte.", 14, Muted) }
        else {
            item { T(if (i.e.moved[Repo.me] == true) "Termin verschoben" else if (l.size > 1) "Einladung 1 von ${l.size}" else "Einladung", 13, Muted) }
            item { T(i.e.title, 19, bold = true, lines = 2) }
            item { T((if (i.ids.size > 1) "${i.ids.size}× ab " else "") + whenText(i.e, LocalDate.now()), 14, Soft) }
            if (i.e.location.isNotBlank()) item { T(i.e.location, 13, Muted) }
            item { Pill("Zusagen", bg = Blue) { answer(i, "yes", "Zugesagt") } }
            item { Pill("Vielleicht") { answer(i, "maybe", "Vielleicht") } }
            item { Pill("Absagen") { answer(i, "no", "Abgesagt") } }
        }
    }
}

// --- Finanzen

@Composable
private fun MoneyScreen(nav: NavHostController) {
    var m by remember { mutableStateOf(Repo.money()) }
    var state by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { state = if (Repo.loadMoney()) 1 else 2; m = Repo.money() }
    Page {
        item { T("Saldo", 14, Muted) }
        val v = m
        if (v == null) item { T(if (state == 2) "Der Saldo konnte nicht geladen werden. Bitte Verbindung prüfen." else "Lädt …", 14, Muted) }
        else {
            item { T(Repo.saldoText(v), 15) }
            if (v.cents != 0L) item { T(money(kotlin.math.abs(v.cents)), 32, bold = true, lines = 1) }
            if (state == 0) item { T("wird aktualisiert …", 12, Muted) }
            if (state == 2) item { T("Keine Verbindung, letzter bekannter Stand", 12, Muted) }
        }
        item { Pill("Neue Ausgabe", bg = Blue) { nav.navigate("ausgabe") } }
    }
}

@Composable
private fun ExpenseScreen(back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var set by remember { mutableStateOf<Repo.Booking?>(null) }
    var pick by remember { mutableStateOf<Preset?>(null) }
    var cents by remember { mutableLongStateOf(0L) }
    var saved by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { set = Repo.booking() }
    val p = pick
    val id = saved
    if (p == null) Page {
        item { T("Wo hast du bezahlt?", 15, bold = true) }
        val s = set
        if (s == null) item { T("Lädt …", 14, Muted) }
        else {
            items(s.presets) { x -> Pill(x.title) { pick = x } }
            item { Pill("Sonstiges") { pick = Preset("Ausgabe", "") } }
        }
    } else if (id == null) Keypad(p.title, cents, busy, { cents = it }) {
        busy = true
        scope.launch {
            saved = Repo.addExpense(p.title, p.categoryId ?: suggestCategory(p.title, set?.rules ?: DEFAULT_RULES), cents); busy = false
        }
    } else Page {
        item { T("Eingetragen", 14, Good, bold = true) }
        item { T(money(cents), 32, bold = true) }
        item { T("${p.title}, geteilt: je ${money(Math.round(cents / 2.0))}", 14, Muted) }
        item { Pill("Fertig", bg = Blue, onTap = back) }
        item { Pill("Rückgängig") { scope.launch { Repo.removeExpense(id); saved = null } } }
    }
}

// Zifferntasten, die auf ein rundes Display passen
@Composable
private fun Keypad(title: String, cents: Long, busy: Boolean, onChange: (Long) -> Unit, onSave: () -> Unit) {
    val view = LocalView.current
    // Auf der kleineren Uhr entsprechend kleinere Tasten
    val k = (LocalConfiguration.current.screenWidthDp / 227f).coerceIn(0.8f, 1.1f)
    @Composable
    fun Key(s: String, bg: Color = Card, enabled: Boolean = true, onTap: () -> Unit) = Box(
        Modifier.width((48 * k).dp).height((33 * k).dp).clip(RoundedCornerShape(16.dp)).background(if (enabled) bg else Color(0xFF262D3A))
            .clickable(enabled = enabled) { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onTap() },
        contentAlignment = Alignment.Center,
    ) { Text(s, color = Color.White, fontSize = (17 * k).sp, fontWeight = FontWeight.SemiBold) }
    Column(Modifier.fillMaxSize().background(Color.Black), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        T(title, 12, Muted, lines = 1, modifier = Modifier.width(100.dp))
        T(money(cents), (24 * k).toInt(), if (cents == 0L) Muted else Color.White, bold = true, lines = 1)
        Column(Modifier.padding(top = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            for (r in listOf(1..3, 4..6, 7..9)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { r.forEach { d -> Key("$d") { onChange(pushDigit(cents, d)) } } }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Key("⌫") { onChange(cents / 10) }
                Key("0") { onChange(pushDigit(cents, 0)) }
                Key("✓", Blue, cents > 0 && !busy, onSave)
            }
        }
    }
}
