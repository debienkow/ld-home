package de.dennis.wombicoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private val d = LocalDate.of(2026, 12, 30)
    private val known = Words(BUILTIN.keys, listOf("Blaue Tonne", "Brot Eier Milch Käse", "Griechischer Joghurt", "Kinderriegel"), listOf("Eier Milch Käse"))
    private fun s(t: String) = parseSpoken(t, known).map { it.name to it.qty }

    @Test fun sprechen() {
        assertEquals(listOf("Milch" to "", "Brot" to ""), s("Milch und Brot"))
        assertEquals(listOf("Butter" to "2 Pck", "Hackfleisch" to "500 g"), s("zwei Packungen Butter, 500 Gramm Hackfleisch"))
        assertEquals(listOf("Milch" to "", "Brot" to "", "Butter" to ""), s("milch brot butter"))
        assertEquals(listOf("Crème fraîche" to ""), s("Crème fraîche"))
        assertEquals(listOf("Tomaten gehackt" to ""), s("Tomaten gehackt"))
        assertEquals(listOf("Eier" to "10x", "Mais" to "1 Dose"), s("zehn Eier und eine Dose Mais."))
        assertEquals(listOf("Bunte Servietten" to ""), s("bunte Servietten"))
        assertEquals(listOf("Mehl" to "500 g"), s("500g Mehl"))
        assertEquals(emptyList<Pair<String, String>>(), s("  "))
    }

    private fun n(t: String) = parseSpoken(t, known).map { listOf(it.qty, it.name).filter { x -> x.isNotEmpty() }.joinToString(" ") }

    @Test fun aufzaehlungOhneUnd() {
        assertEquals(listOf("Brot", "Eier", "Milch", "Käse"), n("Brot Eier Milch Käse"))
        assertEquals(listOf("Brot", "Servietten", "Milch", "Luftballons", "Käse"), n("Brot Servietten Milch Luftballons Käse"))
        assertEquals(listOf("Dinkelbrot", "Ei", "Vollmilch", "Bergkäse"), n("Dinkelbrot Ei Vollmilch Bergkäse"))
        assertEquals(listOf("Brot", "Laktosefreie Milch", "Eier"), n("Brot laktosefreie Milch Eier"))
        assertEquals(listOf("Brot", "2x Milch", "3 Pck Butter", "Käse"), n("Brot zwei Milch drei Packungen Butter Käse"))
        assertEquals(listOf("Brot vom Bäcker", "Milch"), n("Brot vom Bäcker Milch"))
        assertEquals(listOf("Milch", "Philadelphia Frischkäse", "Brot"), n("Milch Philadelphia Frischkäse Brot"))
        assertEquals(listOf("Milch 3,5 %", "Brot"), n("Milch 3,5 % Brot"))
        assertEquals(listOf("Gurke", "Apfel", "Tomate"), n("Gurke Apfel Tomate"))
        assertEquals(listOf("Griechischer Joghurt", "Kinderriegel", "Blaue Tonne"), n("Griechischer Joghurt Kinderriegel Blaue Tonne"))
        assertEquals(listOf("Milch", "Eier"), n("wir brauchen noch Milch und bitte Eier"))
    }

    @Test fun zusammengehoerigesBleibt() {
        for (t in listOf("Cola Zero", "Pizza Salami", "Philadelphia Frischkäse", "Chips mit Paprika", "Passierte Tomaten", "Saure Sahne", "Laktosefreie Milch", "Eis Vanille")) assertEquals(listOf(t), n(t))
        assertEquals(listOf("1 l Cola"), n("Cola 1 Liter"))
        assertEquals(listOf("Brot", "Eier"), splitWords("Brot Eier").map { it.name })
    }

    private fun e(type: String, payer: String, c: Long, no: Boolean = false, plan: Boolean = false) = Entry("$type$payer$c", type, payer, c, no, plan, true, 0)

    // Dieselben Beispiele wie in der Demo der Web-App
    @Test fun saldo() {
        val l = listOf(
            e("expense", "dudi", 4520), e("expense", "logi", 2310), e("expense", "dudi", 2400), e("expense", "logi", 3000, no = true), e("income", "dudi", 250000, no = true),
            e("income", "dudi", 5000), e("settlement", "dudi", 500), e("expense", "", 36540, plan = true), e("expense", "dudi", 1299, plan = true),
        )
        assertEquals(-2695, balance(l))
        assertEquals("26,95 €", money(2695))
        assertEquals(1, balance(listOf(e("expense", "dudi", 1))))
        assertEquals(0, balance(listOf(e("expense", "logi", 1))))
    }

    private fun ev(id: String, start: String, extra: Map<String, Any?> = emptyMap()) = eventOf(id, mapOf("title" to id, "start" to start, "end" to start, "allDay" to true) + extra)!!

    @Test fun termine() {
        val timed = mapOf("allDay" to false, "startTime" to "19:30")
        val l = listOf(
            ev("spät", "2027-01-09"), ev("kino", "2026-12-30", timed), ev("frist", "2026-12-30", mapOf("kind" to "deadline")), ev("nein", "2026-12-30", mapOf("rsvp" to mapOf("dudi" to "no"))),
            ev("s1", "2027-01-02", mapOf("gser" to true, "gid" to "x")), ev("s2", "2027-01-09", mapOf("gser" to true, "gid" to "x")), ev("alt", "2026-12-01"),
        )
        assertEquals(listOf("kino", "s1", "spät", "s2"), upcoming(l, "dudi", d.atTime(14, 0)).map { it.id })
        assertEquals("s1", upcoming(l, "dudi", d.atTime(21, 0)).first().id)
        assertEquals("heute, in 6 Std.", untilText(l[1], d.atTime(14, 0)))
        assertEquals("in 20 Min.", untilText(l[1], d.atTime(19, 10)))
        assertEquals("läuft gerade", untilText(l[1], d.atTime(19, 40)))
        assertEquals("Morgen, 19:30", whenText(ev("a", "2026-12-31", timed), d))
        val inv = invites(l, "dudi", d)
        assertEquals(listOf(1, 2, 1), inv.map { it.ids.size })
        assertNull(eventOf("x", mapOf("start" to "bald")))
    }

    @Test fun ladenReihenfolge() {
        val budni = DEFAULT_SHOPS.last()
        val l = listOf(Item("1", "Milch", categoryId = "milch"), Item("2", "Seife", categoryId = "drogerie"), Item("3", "Nur Lidl", store = "lidl"), Item("4", "Unklar", categoryId = "weg"))
        assertEquals(listOf("Seife", "Milch", "Unklar"), sortForShop(l, DEFAULT_CATS, budni).map { it.name })
        assertEquals(4, sortForShop(l, DEFAULT_CATS, null).size)
    }

    @Test fun betragUndKategorie() {
        assertEquals(2347, listOf(2, 3, 4, 7).fold(0L) { c, x -> pushDigit(c, x) })
        assertEquals("supermarkt", suggestCategory("Lidl", DEFAULT_RULES))
        assertEquals("toilettenpapier", catalogId(" Toilettenpapier "))
        assertTrue(catalogId("..").startsWith("x-"))
    }
}
