package app.trackit.core.categorise

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CategoriserTest {
    @Test fun findsVpas() {
        assertEquals("swiggy.food@icici", PayeeKeys.findVpa("Paid to VPA swiggy.food@icici on 11-12-26"))
        assertEquals("swiggy@axl", PayeeKeys.findVpa("UPI/P2M/123456/swiggy@axl"))
        assertEquals("9800000010@ybl", PayeeKeys.findVpa("trf to 9800000010@ybl Ref 1234"))
        assertNull(PayeeKeys.findVpa("mail me at someone@gmail.com"))
        assertNull(PayeeKeys.findVpa("no upi here"))
    }

    @Test fun normalisesNames() {
        assertEquals("swiggy", PayeeKeys.normaliseName("SWIGGY*ORDER 8842"))
        assertEquals("zepto marketplace", PayeeKeys.normaliseName("ZEPTO MARKETPLACE PVT LTD"))
        assertEquals("d mart", PayeeKeys.normaliseName("D-MART"))
        assertEquals("food and drinks", PayeeKeys.normaliseName("Food & Drinks"))
        assertNull(PayeeKeys.normaliseName("  "))
    }

    @Test fun textTemplateIgnoresAmountsDatesAndRefs() {
        val a = PayeeKeys.textTemplate("Rs.486.00 debited from A/c XX1234 on 11-Dec-26 to VPA abc@ybl Ref 6123456789")
        val b = PayeeKeys.textTemplate("Rs.1,250 debited from A/c XX1234 on 02-Jan-27 to VPA abc@ybl Ref 6999999999")
        assertEquals(a, b)
    }

    @Test fun vpaBeatsNameBeatsText() {
        val keys = PayeeKeys.keysFor("Rajesh Kirana", smsBody = "Rs 73 paid to rajesh.kirana@okaxis on 03-01-26")
        assertEquals(listOf(MatchKind.VPA, MatchKind.NAME, MatchKind.TEXT), keys.map { it.kind })
        val rules = mapOf(
            PayeeKey(MatchKind.NAME, "rajesh kirana") to PayeeRule(MatchKind.NAME, "rajesh kirana", 2, emptySet()),
            PayeeKey(MatchKind.VPA, "rajesh.kirana@okaxis") to PayeeRule(MatchKind.VPA, "rajesh.kirana@okaxis", 1, setOf(9)),
        )
        val s = Categoriser.suggest(keys) { rules[it] }
        assertNotNull(s)
        assertEquals(1, s.categoryId)
        assertEquals(setOf(9L), s.tagIds)
        assertEquals(MatchKind.VPA, s.matchedBy.kind)
    }

    @Test fun differentPayeeGetsNothing() {
        val rules = mapOf(PayeeKey(MatchKind.VPA, "rajesh.kirana@okaxis") to PayeeRule(MatchKind.VPA, "rajesh.kirana@okaxis", 1, emptySet()))
        assertNull(Categoriser.suggest(PayeeKeys.keysFor("other@okaxis")) { rules[it] })
    }

    @Test fun latestChoiceWins() {
        val keys = PayeeKeys.keysFor("Swiggy")
        val first = Categoriser.learn(keys, 1, emptySet(), 10) { null }.associateBy { PayeeKey(it.kind, it.key) }
        val second = Categoriser.learn(keys, 5, setOf(3), 20) { first[it] }.associateBy { PayeeKey(it.kind, it.key) }
        val s = Categoriser.suggest(keys) { second[it] }!!
        assertEquals(5, s.categoryId)
        assertEquals(2, second.values.single().uses)
    }
}
