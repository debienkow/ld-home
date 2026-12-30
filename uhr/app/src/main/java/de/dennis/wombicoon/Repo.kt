package de.dennis.wombicoon

import android.content.Context
import androidx.wear.tiles.TileService
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.AggregateField
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class Shopping(val cats: List<Cat>, val shops: List<Shop>)
data class Money(val cents: Long, val stand: Long)

// Zugriff auf die gemeinsamen Daten. Gelesen wird sparsam, damit das kostenlose Tageskontingent für beide reicht.
object Repo {
    private val USERS = mapOf("In3JXPoEyMPJz2BmUdZBNLJOqHK2" to ("dudi" to "Dudi"), "ImUdo4fdrESRrZ1P1roaebCpqC03" to ("logi" to "Logimann"))
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val signedIn = MutableStateFlow(false)
    private lateinit var ctx: Context
    private lateinit var db: FirebaseFirestore
    lateinit var auth: FirebaseAuth
    private val prefs get() = ctx.getSharedPreferences("wc", Context.MODE_PRIVATE)

    @Synchronized
    fun init(c: Context) {
        if (::ctx.isInitialized) return
        val app = FirebaseApp.initializeApp(
            c.applicationContext,
            FirebaseOptions.Builder().setApiKey("AIzaSyCDS-gvydg_ps8GvivpIlBnwAE2VffvVZ4").setApplicationId("1:314347906849:web:1be3bd459536958458c060")
                .setProjectId("ld-home-84c61").setGcmSenderId("314347906849").build(),
        )
        auth = FirebaseAuth.getInstance(app)
        db = FirebaseFirestore.getInstance(app)
        if (BuildConfig.EMU) {
            auth.useEmulator("10.0.2.2", 9099)
            db.useEmulator("10.0.2.2", 8080)
        }
        ctx = c.applicationContext
        signedIn.value = known()
        auth.addAuthStateListener { signedIn.value = known() }
    }

    private fun known() = auth.currentUser?.uid in USERS
    val uid: String get() = auth.currentUser?.uid ?: ""
    val me: String get() = USERS[uid]?.first ?: "dudi"
    fun nameOf(key: String): String = prefs.getString("name_$key", null) ?: USERS.values.first { it.first == key }.second
    private fun mine(owner: String) = owner.isEmpty() || owner == uid

    suspend fun signIn(mail: String, pw: String): String? = try {
        auth.signInWithEmailAndPassword(mail.trim(), pw).await()
        if (known()) { loadNames(); refreshTiles(); null } else { auth.signOut(); "Dieses Konto gehört nicht zu WombiCoon." }
    } catch (e: com.google.firebase.FirebaseNetworkException) {
        "Keine Verbindung. Bitte Internet prüfen."
    } catch (e: com.google.firebase.FirebaseTooManyRequestsException) {
        "Zu viele Versuche. Bitte kurz warten."
    } catch (e: com.google.firebase.auth.FirebaseAuthException) {
        "E-Mail oder Passwort stimmt nicht."
    } catch (e: Exception) {
        "Das hat nicht geklappt. Bitte nochmal versuchen."
    }

    // Vom Mac abgelegte Anmeldung (E-Mail und Passwort, je eine Zeile); die Datei wird vor der Nutzung gelöscht
    fun takeLogin(c: Context): Pair<String, String>? {
        val f = File(c.filesDir, "anmeldung")
        val l = runCatching { if (f.exists()) f.readLines() else null }.getOrNull() ?: return null
        f.delete()
        return if (l.size >= 2 && l[0].isNotBlank() && l[1].isNotEmpty()) l[0] to l[1] else null
    }

    // Abmelden löscht auch die Zwischenstände auf der Uhr
    suspend fun signOut() {
        auth.signOut()
        prefs.edit().clear().commit()
        file().delete()
        ctx.getSystemService(android.app.NotificationManager::class.java)?.cancelAll()
        refreshTiles()
    }

    fun refreshTiles() = TILES.forEach { runCatching { TileService.getUpdater(ctx).requestUpdate(it) } }

    private suspend fun loadNames() = runCatching {
        USERS.forEach { (id, u) ->
            val n = db.collection("profiles").document(id).get().await().getString("displayName")
            prefs.edit().putString("name_${u.first}", n?.ifBlank { null }).apply()
        }
    }

    // --- Einkauf

    private fun DocumentSnapshot.item(): Item? = itemOf(id, data ?: emptyMap())?.takeIf { mine(it.owner) }

    // Offene Artikel in Echtzeit, solange die Ansicht offen ist
    fun openItems(): Flow<List<Item>> = callbackFlow {
        val reg = db.collection("items").whereEqualTo("done", false).addSnapshotListener { s, _ ->
            if (s != null) { val l = s.documents.mapNotNull { it.item() }; keepItems(l); trySend(l) }
        }
        awaitClose { reg.remove(); refreshTiles() }
    }

    private fun keepItems(l: List<Item>) = prefs.edit().putInt("items", l.size).putString("itemNames", JSONArray(l.map { it.name }).toString()).apply()

    fun itemCount(): Int = prefs.getInt("items", -1)
    fun itemNames(): List<String> = runCatching { JSONArray(prefs.getString("itemNames", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())

    suspend fun loadItems() { keepItems(db.collection("items").whereEqualTo("done", false).get().await().documents.mapNotNull { it.item() }) }

    suspend fun shopping(): Shopping {
        val d = config("shopping")
        val cats = (d?.get("categories") as? List<*>)?.mapNotNull { c -> (c as? Map<*, *>)?.let { Cat(it["id"] as? String ?: return@let null, it["name"] as? String ?: "", it["icon"] as? String ?: "") } }.orEmpty().ifEmpty { DEFAULT_CATS }
        val shops = (d?.get("stores") as? List<*>)?.mapNotNull { s -> (s as? Map<*, *>)?.let { Shop(it["id"] as? String ?: return@let null, it["name"] as? String ?: "", (it["order"] as? List<*>)?.filterIsInstance<String>().orEmpty()) } } ?: DEFAULT_SHOPS
        return Shopping(cats, shops)
    }

    // Einstellungen: ohne schnelle Antwort zählt der letzte bekannte Stand
    private suspend fun config(id: String): Map<String, Any?>? {
        val ref = db.collection("config").document(id)
        return withTimeoutOrNull(3_000) { runCatching { ref.get().await().data }.getOrNull() } ?: runCatching { ref.get(Source.CACHE).await().data }.getOrNull()
    }

    var lastShop: String
        get() = prefs.getString("shop", "") ?: ""
        set(v) = prefs.edit().putString("shop", v).apply()

    // Abhaken oder zurückholen; Artikel aus dem Vorrat gelten danach als aufgefüllt
    fun setDone(item: Item, done: Boolean) {
        db.collection("items").document(item.id).update(mapOf("done" to done, "doneAt" to (if (done) System.currentTimeMillis() else 0L)))
        if (Regex("^Vorrat\\b").containsMatchIn(item.qty)) scope.launchSafe { stockBought(catalogId(item.name), done) }
    }

    private suspend fun stockBought(key: String, bought: Boolean) {
        val ref = db.collection("catalog").document(key)
        val s = ref.get().await().get("stock") as? Map<*, *> ?: return
        val patch: Map<String, Any?> = if (bought) {
            if (s["ok"] == true) return
            mapOf("ok" to true, "count" to null, "before" to mapOf("count" to (s["count"] as? Number), "countAt" to ((s["countAt"] as? Number) ?: 0L)))
        } else {
            val b = s["before"] as? Map<*, *> ?: return
            mapOf("ok" to false, "count" to b["count"], "countAt" to ((b["countAt"] as? Number) ?: 0L), "before" to FieldValue.delete())
        }
        ref.set(mapOf("stock" to patch), SetOptions.merge())
    }

    private fun stamp() = mapOf("createdBy" to uid, "createdAt" to System.currentTimeMillis())

    data class Added(val name: String, val qty: String, val id: String?)

    // Gelernte Artikelnamen, höchstens einmal am Tag neu geladen
    private suspend fun learned(): List<String> {
        if (System.currentTimeMillis() - prefs.getLong("wordsAt", 0) > 24 * 3_600_000L) {
            withTimeoutOrNull(5_000) { runCatching { db.collection("catalog").get(Source.SERVER).await() }.getOrNull() }?.let { s ->
                prefs.edit().putString("words", JSONArray(s.documents.mapNotNull { it.getString("name") }).toString()).putLong("wordsAt", System.currentTimeMillis()).apply()
            }
        }
        return runCatching { JSONArray(prefs.getString("words", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
    }

    private suspend fun openNow(): List<Item> = ((withTimeoutOrNull(4_000) { runCatching { db.collection("items").whereEqualTo("done", false).get().await() }.getOrNull() }
        ?: runCatching { db.collection("items").whereEqualTo("done", false).get(Source.CACHE).await() }.getOrNull())?.documents?.mapNotNull { it.item() }).orEmpty()

    // Gesprochene Artikel eintragen; was schon offen auf der Liste steht, bleibt unverändert
    suspend fun addSpoken(text: String): List<Added> {
        val open = openNow()
        return add(parseSpoken(text, Words(BUILTIN.keys, learned(), open.map { it.name })), open)
    }

    // Einen zusammengefassten Eintrag durch einzelne ersetzen
    suspend fun split(a: Added): List<Added> {
        val id = a.id ?: return listOf(a)
        db.collection("items").document(id).delete()
        val names = splitWords(a.name)
        return add(names.mapIndexed { i, s -> if (i == 0) s.copy(qty = a.qty) else s }, openNow().filter { it.id != id })
    }

    private suspend fun add(list: List<Spoken>, open: List<Item>): List<Added> {
        val out = list.map { sp ->
            if (open.any { norm(it.name) == norm(sp.name) }) return@map Added(sp.name, sp.qty, null)
            val learned = withTimeoutOrNull(2_500) { runCatching { db.collection("catalog").document(catalogId(sp.name)).get().await() }.getOrNull() }
            val known = learned?.getString("name")?.let { it to (learned.getString("categoryId") ?: "sonstiges") } ?: BUILTIN[norm(sp.name)]
            val ref = db.collection("items").document()
            val name = known?.first ?: sp.name
            ref.set(mapOf("name" to name, "qty" to sp.qty, "categoryId" to (known?.second ?: "sonstiges"), "store" to null, "owner" to "", "done" to false, "doneAt" to 0L) + stamp())
            Added(name, sp.qty, ref.id)
        }
        refreshTiles()
        return out
    }

    fun removeItems(ids: List<String>) { ids.forEach { db.collection("items").document(it).delete() }; refreshTiles() }

    // --- Termine

    private val evLock = Mutex()
    @Volatile private var events: List<Event>? = null

    // Alle kommenden Termine nur, wenn die Ansicht offen ist; für Kachel und Prüfung reichen die nächsten
    suspend fun events(all: Boolean = false, maxAgeMin: Long = 10): List<Event> = evLock.withLock {
        val at = prefs.getLong(if (all) "evAllAt" else "evAt", 0)
        val q = db.collection("events").whereGreaterThanOrEqualTo("start", LocalDate.now().minusDays(21).toString()).orderBy("start").limit(if (all) 200L else 40L)
        val fresh = System.currentTimeMillis() - at < maxAgeMin * 60_000
        val snap = (if (fresh) null else withTimeoutOrNull(6_000) { runCatching { q.get(Source.SERVER).await() }.getOrNull() })
        if (snap != null) prefs.edit().apply { putLong("evAt", System.currentTimeMillis()); if (all) putLong("evAllAt", System.currentTimeMillis()) }.apply()
        val s = snap ?: runCatching { q.get(Source.CACHE).await() }.getOrNull() ?: return@withLock events.orEmpty()
        s.documents.filter { mine(it.getString("owner") ?: "") }.mapNotNull { eventOf(it.id, it.data ?: emptyMap()) }.also { events = it }
    }

    fun answer(ids: List<String>, value: String) {
        val series = ids.size > 1 && value.isNotEmpty()
        ids.chunked(400).forEach { part ->
            val b = db.batch()
            part.forEach { b.set(db.collection("events").document(it), mapOf("rsvp" to mapOf(me to value), "rsvpMoved" to mapOf(me to false), "rsvpSeries" to mapOf(me to series)), SetOptions.merge()) }
            b.commit()
        }
        refreshTiles()
    }

    // Wartet kurz, bis Geschriebenes beim Server ist
    suspend fun flush() { withTimeoutOrNull(8_000) { runCatching { db.waitForPendingWrites().await() } } }

    fun seen(): Set<String> = prefs.getStringSet("seen", null) ?: emptySet()
    fun keepSeen(s: Set<String>) = prefs.edit().putStringSet("seen", s).apply()

    // --- Finanzen: eigener Zwischenstand, neu geladen wird nur, was sich geändert hat

    private val finLock = Mutex()
    private fun file() = File(ctx.filesDir, "finanzen.json")

    private fun readEntries(): Map<String, Entry> = runCatching {
        val a = JSONArray(file().readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Entry(it.getString("i"), it.getString("t"), it.getString("p"), if (it.has("c")) it.getLong("c") else null, it.optBoolean("n"), it.optBoolean("g"), it.optBoolean("v"), it.optLong("a"))
        }.associateBy { it.id }
    }.getOrDefault(emptyMap())

    private fun writeEntries(l: Collection<Entry>) {
        val a = JSONArray()
        l.forEach { e -> a.put(JSONObject().put("i", e.id).put("t", e.type).put("p", e.payer).put("n", e.noSplit).put("g", e.planned).put("v", e.valid).put("a", e.createdAt).also { o -> e.cents?.let { o.put("c", it) } }) }
        val tmp = File(ctx.filesDir, "finanzen.tmp")
        tmp.writeText(a.toString()); tmp.renameTo(file())
    }

    fun money(): Money? = if (prefs.contains("saldo")) Money(prefs.getLong("saldo", 0), prefs.getLong("saldoAt", 0)) else null

    private fun keepMoney(l: Collection<Entry>) = prefs.edit().putLong("saldo", balance(l)).putLong("saldoAt", System.currentTimeMillis()).commit()

    private suspend fun serverPrint(): Print {
        val c = db.collection("fin_entries")
        val main = c.aggregate(AggregateField.count(), AggregateField.sum("cents")).get(AggregateSource.SERVER).await()
        suspend fun n(k: String, v: Any) = c.whereEqualTo(k, v).count().get(AggregateSource.SERVER).await().count
        return Print(main.count, (main.get(AggregateField.sum("cents")) as? Number)?.toLong() ?: 0L, n("payer", "dudi"), n("planned", true), n("noSplit", true), n("type", "settlement"))
    }

    // Liefert false ohne Verbindung; der alte Stand bleibt dann stehen
    suspend fun loadMoney(maxAgeMin: Long = 0): Boolean = finLock.withLock {
        val old = money()
        if (old != null && System.currentTimeMillis() - old.stand < maxAgeMin * 60_000) return@withLock true
        withTimeoutOrNull(25_000) {
            runCatching {
                val want = serverPrint()
                val have = readEntries().toMutableMap()
                val col = db.collection("fin_entries")
                fun ok() = printOf(have.values) == want
                if (!ok() && have.isNotEmpty()) {
                    col.whereGreaterThan("createdAt", have.values.maxOf { it.createdAt }).get(Source.SERVER).await().documents.forEach { have[it.id] = entryOf(it.id, it.data ?: emptyMap()) }
                }
                if (!ok()) {
                    val all = col.get(Source.SERVER).await().documents
                    have.clear()
                    all.forEach { have[it.id] = entryOf(it.id, it.data ?: emptyMap()) }
                }
                writeEntries(have.values)
                keepMoney(have.values)
                true
            }.getOrDefault(false)
        } ?: false
    }

    data class Booking(val presets: List<Preset>, val rules: List<Pair<String, String>>)

    suspend fun booking(): Booking {
        val d = config("finance")
        val presets = (d?.get("presets") as? List<*>)?.mapNotNull { p -> (p as? Map<*, *>)?.let { Preset(it["title"] as? String ?: return@let null, it["categoryId"] as? String) } } ?: DEFAULT_PRESETS
        val rules = (d?.get("rules") as? List<*>)?.mapNotNull { r -> (r as? Map<*, *>)?.let { (it["match"] as? String ?: return@let null) to (it["categoryId"] as? String ?: "") } } ?: DEFAULT_RULES
        return Booking(presets, rules)
    }

    // Ausgabe, von mir bezahlt und geteilt
    suspend fun addExpense(title: String, categoryId: String, cents: Long): String = finLock.withLock {
        val ref = db.collection("fin_entries").document()
        val data = mapOf(
            "type" to "expense", "title" to title, "cents" to cents, "date" to LocalDate.now().toString(), "time" to LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
            "payer" to me, "categoryId" to categoryId, "noSplit" to false, "planned" to false, "note" to "",
        ) + stamp()
        ref.set(data)
        if (money() != null) { val l = readEntries() + (ref.id to entryOf(ref.id, data)); writeEntries(l.values); keepMoney(l.values) }
        refreshTiles()
        ref.id
    }

    suspend fun removeExpense(id: String) = finLock.withLock {
        db.collection("fin_entries").document(id).delete()
        if (money() != null) { val l = readEntries() - id; writeEntries(l.values); keepMoney(l.values) }
        refreshTiles()
    }

    fun saldoText(m: Money): String = when {
        m.cents == 0L -> "Alles ausgeglichen"
        m.cents > 0 -> "${nameOf("logi")} schuldet ${nameOf("dudi")}"
        else -> "${nameOf("dudi")} schuldet ${nameOf("logi")}"
    }
}
