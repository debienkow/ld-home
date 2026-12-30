package de.dennis.wombicoon

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// Rechen- und Textlogik, gleich wie in der Web-App

data class Cat(val id: String, val name: String, val icon: String)
data class Shop(val id: String, val name: String, val order: List<String>)
data class Item(val id: String, val name: String, val qty: String = "", val categoryId: String = "sonstiges", val store: String? = null, val owner: String = "")
data class Entry(val id: String, val type: String, val payer: String, val cents: Long?, val noSplit: Boolean, val planned: Boolean, val valid: Boolean, val createdAt: Long)
data class Preset(val title: String, val categoryId: String?)
data class Event(
    val id: String, val title: String, val start: LocalDate, val end: LocalDate, val allDay: Boolean, val startTime: String, val endTime: String,
    val location: String, val lat: Double?, val lon: Double?, val categoryId: String, val kind: String, val participants: List<String>,
    val rsvp: Map<String, String>, val moved: Map<String, Boolean>, val gid: String, val series: Boolean, val createdBy: String, val createdAt: Long,
) {
    val from: LocalDateTime get() = start.atTime(hm(startTime) ?: LocalTime.MIDNIGHT)
    // Ende eines Termins ohne Endzeit: eine Stunde nach Beginn
    val until: LocalDateTime get() = if (allDay || hm(startTime) == null) end.plusDays(1).atStartOfDay()
        else hm(endTime)?.let { end.atTime(it) }?.takeIf { it.isAfter(from) } ?: maxOf(from.plusHours(1), if (end.isAfter(start)) end.plusDays(1).atStartOfDay() else from)
}

fun hm(s: String?): LocalTime? = runCatching { LocalTime.parse(s!!.padStart(5, '0')) }.getOrNull()
private fun day(v: Any?): LocalDate? = (v as? String)?.takeIf { Regex("\\d{4}-\\d{2}-\\d{2}").matches(it) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
private fun Map<String, Any?>.str(k: String) = (this[k] as? String) ?: ""

fun itemOf(id: String, m: Map<String, Any?>): Item? =
    m.str("name").ifBlank { null }?.let { Item(id, it, m.str("qty"), m.str("categoryId").ifBlank { "sonstiges" }, m.str("store").ifBlank { null }, m.str("owner")) }

fun entryOf(id: String, m: Map<String, Any?>): Entry =
    Entry(id, m.str("type"), m.str("payer"), (m["cents"] as? Number)?.toLong(), m["noSplit"] == true, m["planned"] == true, day(m["date"]) != null, (m["createdAt"] as? Number)?.toLong() ?: 0)

@Suppress("UNCHECKED_CAST")
fun eventOf(id: String, m: Map<String, Any?>): Event? {
    val start = day(m["start"]) ?: return null
    val end = day(m["end"])?.takeIf { !it.isBefore(start) } ?: start
    return Event(
        id, m.str("title").ifBlank { "(ohne Titel)" }, start, end, m["allDay"] != false, m.str("startTime"), m.str("endTime"), m.str("location"),
        (m["lat"] as? Number)?.toDouble(), (m["lon"] as? Number)?.toDouble(), m.str("categoryId"), m.str("kind"),
        (m["participants"] as? List<*>)?.filterIsInstance<String>() ?: PEOPLE,
        (m["rsvp"] as? Map<String, Any?>)?.mapValues { it.value as? String ?: "" } ?: emptyMap(),
        (m["rsvpMoved"] as? Map<String, Any?>)?.mapValues { it.value == true } ?: emptyMap(),
        m.str("gid"), m["gser"] == true, m.str("createdBy"), (m["createdAt"] as? Number)?.toLong() ?: 0,
    )
}

val PEOPLE = listOf("dudi", "logi")

// Positiv = Logi schuldet Dudi, negativ = Dudi schuldet Logi (in Cent)
fun balance(entries: Collection<Entry>): Long {
    var twice = 0L
    for (e in entries) {
        val c = e.cents ?: continue
        if (e.planned || !e.valid) continue
        if (e.type == "income") { if (!e.noSplit) twice += (if (e.payer == "dudi") -1 else 1) * c; continue }
        twice += (if (e.payer == "dudi") 1 else -1) * (if (e.noSplit || e.type == "settlement") 2 * c else c)
    }
    return Math.round(twice / 2.0)
}

// Kennzahlen, an denen eine Änderung der Finanzen erkennbar ist, ohne alles neu zu laden
data class Print(val n: Long, val cents: Long, val dudi: Long, val planned: Long, val noSplit: Long, val settlement: Long)

fun printOf(l: Collection<Entry>) = Print(
    l.size.toLong(), l.sumOf { it.cents ?: 0L }, l.count { it.payer == "dudi" }.toLong(), l.count { it.planned }.toLong(),
    l.count { it.noSplit }.toLong(), l.count { it.type == "settlement" }.toLong(),
)

fun money(cents: Long): String = String.format(Locale.GERMANY, "%,.2f €", cents / 100.0)

fun norm(s: String) = s.trim().lowercase()
fun catalogId(name: String): String {
    val id = norm(name).replace("/", "-").take(200)
    return if (id.isEmpty() || Regex("^\\.+$|^__.*__$").containsMatchIn(id)) "x-$id" else id
}

// Artikel des Ladens in der Reihenfolge des Ladens; unbekannte Kategorien zählen wie die letzte
fun sortForShop(items: List<Item>, cats: List<Cat>, shop: Shop?): List<Item> {
    val order = (shop?.order ?: emptyList()).filter { id -> cats.any { it.id == id } }.let { o -> o + cats.map { it.id }.filter { it !in o } }
    fun pos(i: Item) = order.indexOf(if (cats.any { it.id == i.categoryId }) i.categoryId else cats.last().id)
    return items.filter { shop == null || it.store == null || it.store == shop.id }.sortedWith(compareBy<Item> { pos(it) }.thenBy { it.name.lowercase() })
}

private val NUMBERS = mapOf(
    "ein" to 1, "eine" to 1, "einen" to 1, "eins" to 1, "zwei" to 2, "drei" to 3, "vier" to 4, "fünf" to 5, "sechs" to 6, "sieben" to 7, "acht" to 8, "neun" to 9, "zehn" to 10, "zwölf" to 12,
)
private val UNITS = mapOf(
    "gramm" to "g", "g" to "g", "kilo" to "kg", "kilogramm" to "kg", "kg" to "kg", "liter" to "l", "l" to "l", "milliliter" to "ml", "ml" to "ml",
    "packung" to "Pck", "packungen" to "Pck", "päckchen" to "Pck", "flasche" to "Fl", "flaschen" to "Fl", "dose" to "Dosen", "dosen" to "Dosen",
    "stück" to "Stk", "becher" to "Becher", "beutel" to "Beutel", "glas" to "Gläser", "gläser" to "Gläser", "bund" to "Bund", "tüte" to "Tüten", "tüten" to "Tüten", "kasten" to "Kasten", "kästen" to "Kästen",
)

data class Spoken(val name: String, val qty: String)

private fun cap(s: String) = s.replaceFirstChar { it.titlecase(Locale.GERMANY) }

private fun parseOne(raw: String): Spoken? {
    val w = raw.trim().trimEnd('.', '!', '?').split(Regex("\\s+")).filter { it.isNotBlank() }.toMutableList()
    if (w.isEmpty()) return null
    Regex("^(\\d+)(g|kg|l|ml)$", RegexOption.IGNORE_CASE).matchEntire(w[0])?.let { m -> if (w.size > 1) { w[0] = m.groupValues[1]; w.add(1, m.groupValues[2]) } }
    val n = w[0].lowercase().trimEnd('x').let { t -> NUMBERS[t] ?: t.toIntOrNull() }
    if (n == null || w.size == 1) return Spoken(cap(w.joinToString(" ")), "")
    w.removeAt(0)
    if (w.size > 1 && w[0].lowercase() == "x") w.removeAt(0)
    val unit = if (w.size > 1) UNITS[w[0].lowercase()] else null
    if (unit != null) {
        w.removeAt(0)
        val u = if (n == 1) mapOf("Dosen" to "Dose", "Gläser" to "Glas", "Tüten" to "Tüte")[unit] ?: unit else unit
        return Spoken(cap(w.joinToString(" ")), "$n $u")
    }
    return Spoken(cap(w.joinToString(" ")), if (n > 1) "${n}x" else "")
}

// Bekannte Artikel: Einzelwörter (auch in anderer Form oder als Wortende) und feste Wortfolgen
class Words(builtin: Set<String>, learned: Collection<String> = emptyList(), open: Collection<String> = emptyList()) {
    private val singles = (builtin + (learned + open).map(::norm)).filter { ' ' !in it && it.length > 1 }.toSet() + EXTRA
    private val stems = singles.map(::stem).toSet()
    private val heads = singles.filter { it.length >= 4 }
    // Früher als ein Eintrag gelandete Aufzählungen zählen nicht als feste Wortfolge
    private val phrases = builtin.filter { ' ' in it }.toSet() + PHRASES +
        learned.map(::norm).filter { p -> ' ' in p && p.split(' ').let { w -> w.size < 3 || !w.all(::item) } }

    fun phrase(w: List<String>) = norm(w.joinToString(" ")) in phrases
    fun item(w: String): Boolean { val n = norm(w); return n in singles || (n.length >= 4 && stem(n) in stems) || heads.any { n.length > it.length + 2 && n.endsWith(it) } }

    private fun stem(w: String): String {
        val n = w.replace('ä', 'a').replace('ö', 'o').replace('ü', 'u')
        return listOf("en", "er", "n", "e", "s").firstOrNull { n.endsWith(it) && n.length - it.length >= 4 }?.let { n.removeSuffix(it) } ?: n
    }

    private companion object {
        val EXTRA = setOf("ei", "servietten", "blumen", "katzenfutter", "hundefutter", "katzenstreu", "windeln", "feuchttücher", "klopapier", "zewa", "oliven", "nudelsoße", "remoulade", "aioli", "hummus", "tofu", "apfelmus", "brezeln", "prosecco", "aperol", "eiswürfel", "strohhalme", "zahnstocher", "ibuprofen", "kaugummi")
        val PHRASES = setOf("pizza salami", "pizza margherita", "pizza schinken", "chips paprika", "coca cola", "cola zero", "cola light", "saure sahne", "stilles wasser")
    }
}

private val BRANDS = setOf("bio", "tk", "philadelphia", "barilla", "haribo", "milka", "ritter", "dr.", "oetker", "iglo", "frosch", "persil", "nivea", "alpro", "oatly", "müller", "kerrygold", "rama", "knorr", "maggi", "heinz", "funny", "lätta", "ehrmann", "weihenstephan", "mondamin", "wagner", "rügenwalder", "gerolsteiner", "volvic", "jacobs", "dallmayr", "krombacher", "always", "tempo", "ariel", "lenor", "pril", "fairy", "somat")
private val JOIN = setOf("mit", "ohne", "für", "vom", "von", "aus", "zum", "zur", "in", "im", "der", "die", "das", "den", "am", "à")
private val FILL = setOf("bitte", "noch", "dann", "auch", "äh", "ähm", "etwas")
private val NUMBER = Regex("\\d+([.,]\\d+)?")

private fun isNumber(w: String) = w.lowercase().trimEnd('x').let { it in NUMBERS || it.toIntOrNull() != null } || Regex("(?i)\\d+(g|kg|l|ml)").matches(w)

// Teilt eine Wortfolge ohne Komma und „und“ in einzelne Artikel
private fun splitRun(w: List<String>, known: Words): List<String> {
    if (w.size < 2) return listOf(w.joinToString(" "))
    if (known.phrase(w)) return listOf(w.joinToString(" "))
    data class Part(val words: MutableList<String>, var noun: Boolean, val sure: Boolean, val brand: Boolean = false)
    val parts = ArrayList<Part>()
    var i = 0
    var join = false
    while (i < w.size) {
        val len = (minOf(4, w.size - i) downTo 2).firstOrNull { known.phrase(w.subList(i, i + it)) }
        val words = w.subList(i, i + (len ?: 1)).toMutableList()
        i += words.size
        val x = words[0]
        val sure = len != null || known.item(x)
        val last = parts.lastOrNull()
        when {
            join && last != null -> { last.words += words; join = !sure && x[0].isLowerCase() }
            !sure && x.lowercase() in JOIN && last != null -> { last.words += words; join = true }
            // „laktosefreie“ gehört zum nächsten Wort, „gehackt“ zum vorigen
            !sure && x[0].isLowerCase() && last != null && last.noun && (i == w.size || !Regex(".*(e|er|es|en|em)$").matches(x)) -> last.words += words
            last != null && !last.noun -> { last.words += words; last.noun = sure || !x[0].isLowerCase() }
            else -> parts += Part(words, sure || !x[0].isLowerCase(), sure, x.lowercase() in BRANDS)
        }
    }
    // Marken gehören zum folgenden Artikel
    var k = 0
    while (k < parts.size - 1) if (parts[k].brand && parts[k].words.size == 1) { parts[k + 1].words.addAll(0, parts[k].words); parts.removeAt(k) } else k++
    // Zwei Wörter, von denen eines unbekannt ist, sind eher ein Artikel wie „Cola Zero“
    if (parts.size == 2 && parts.any { !it.sure && !known.item(it.words.last()) }) return listOf(w.joinToString(" "))
    return parts.map { it.words.joinToString(" ") }
}

// Gesprochenes in Artikel zerlegen: an Komma, „und“ und Mengen, sonst über die bekannten Artikel
fun parseSpoken(text: String, known: Words): List<Spoken> {
    val clean = text.trim().replace(Regex("(?i)^(wir brauchen|ich brauche|wir bräuchten|kaufe?|setze?)\\s+"), "")
    val parts = clean.replace(Regex("(?i)\\s+(und|sowie|plus|außerdem)\\s+"), ";").split(Regex(",(?!\\d)|[;\\n]")).map { it.trim().trimEnd('.', '!', '?') }.filter { it.isNotEmpty() }
    return parts.flatMap { p ->
        val w = p.split(Regex("\\s+")).filter { it.lowercase() !in FILL }
        // Vor jeder Menge beginnt ein neuer Artikel; „1 Liter“ oder „3,5 %“ am Ende gehört zum vorigen
        val runs = ArrayList<MutableList<String>>()
        val tail = ArrayList<String>()
        var i = 0
        while (i < w.size) {
            val pct = NUMBER.matches(w[i]) && i + 1 < w.size && w[i + 1].lowercase() in setOf("%", "prozent")
            if ((pct || Regex("\\d+([.,]\\d+)?%").matches(w[i])) && runs.isNotEmpty()) {
                runs.last() += if (pct) "${w[i]} %" else w[i].replace("%", " %"); i += if (pct) 2 else 1
                if (i < w.size) runs += mutableListOf<String>()
                continue
            }
            if (isNumber(w[i]) && i > 0) {
                val unitLast = i + 2 == w.size && w[i + 1].lowercase() in UNITS
                if (unitLast && runs.isNotEmpty()) { tail += w.subList(i, i + 2); i += 2; continue }
                if (runs.lastOrNull()?.isNotEmpty() == true) runs += mutableListOf<String>()
            }
            if (runs.isEmpty()) runs += mutableListOf<String>()
            runs.last() += w[i]; i++
        }
        val out = runs.filter { it.isNotEmpty() }.flatMap { r ->
            // Menge und Einheit bleiben beim ersten Artikel
            val head = if (!isNumber(r[0]) || r.size == 1) 0 else if (r.size > 2 && r[1].lowercase() in UNITS) 2 else 1
            val names = splitRun(r.drop(head), known)
            listOf((r.take(head) + names.first()).joinToString(" ")) + names.drop(1)
        }
        if (tail.isEmpty() || out.isEmpty()) out else out.dropLast(1) + (tail + out.last()).joinToString(" ")
    }.mapNotNull(::parseOne).distinctBy { norm(it.name) }
}

// Zusammengefassten Eintrag Wort für Wort trennen
fun splitWords(name: String): List<Spoken> = name.split(Regex("\\s+")).filter { it.isNotBlank() }.map { Spoken(cap(it), "") }.distinctBy { norm(it.name) }

fun needsAnswer(e: Event, me: String, today: LocalDate): Boolean =
    e.kind != "deadline" && e.categoryId != "arbeitsurlaub" && !e.end.isBefore(today) && me in e.participants && e.rsvp[me].isNullOrEmpty()

data class Invite(val e: Event, val ids: List<String>)

private val ORDER = compareBy<Event>({ it.start }, { it.startTime })

// Offene Einladungen; eine Google-Serie zählt als eine
fun invites(events: List<Event>, me: String, today: LocalDate): List<Invite> =
    events.filter { needsAnswer(it, me, today) }.sortedWith(ORDER).groupBy { if (it.series) it.gid else it.id }.values.map { l -> Invite(l.first(), l.map { it.id }) }

// Kommende Termine ohne Fristen, Arbeitsurlaub und Abgesagtes
fun upcoming(events: List<Event>, me: String, now: LocalDateTime): List<Event> =
    events.filter { it.kind != "deadline" && it.categoryId != "arbeitsurlaub" && it.until.isAfter(now) && it.rsvp[me] != "no" }.sortedWith(ORDER)

fun dayText(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
    0L -> "heute"
    1L -> "morgen"
    else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EE, d. MMM" else "EE, d. MMM yy", Locale.GERMANY))
}

fun whenText(e: Event, today: LocalDate): String =
    dayText(e.start, today).replaceFirstChar { it.titlecase(Locale.GERMANY) } + (if (e.end.isAfter(e.start)) " bis ${dayText(e.end, today)}" else "") + (if (!e.allDay && e.startTime.isNotBlank()) ", ${e.startTime}" else "")

fun untilText(e: Event, now: LocalDateTime): String {
    val d = dayText(e.start, now.toLocalDate())
    if (!e.from.isAfter(now)) return if (e.allDay) (if (e.end.isAfter(now.toLocalDate())) "läuft bis ${dayText(e.end, now.toLocalDate())}" else "heute") else "läuft gerade"
    if (e.allDay || hm(e.startTime) == null) return d
    val min = Duration.between(now, e.from).toMinutes()
    return when {
        min < 1 -> "jetzt gleich"
        min < 60 -> "in $min Min."
        min < 12 * 60 -> "$d, in ${Math.round(min / 60.0)} Std."
        else -> d
    }
}

fun suggestCategory(title: String, rules: List<Pair<String, String>>): String = rules.firstOrNull { it.first.isNotEmpty() && title.lowercase().contains(it.first.lowercase()) }?.second ?: ""

// Betrag wie an der Kasse: Ziffern füllen von rechts auf
fun pushDigit(cents: Long, digit: Int): Long = if (cents > 99_999) cents else cents * 10 + digit

val DEFAULT_PRESETS = listOf(Preset("Lidl", "supermarkt"), Preset("REWE", "supermarkt"), Preset("Penny", "supermarkt"), Preset("Budni", "drogerie"), Preset("Rossmann", "drogerie"))
