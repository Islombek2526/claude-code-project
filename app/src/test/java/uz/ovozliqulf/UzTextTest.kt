package uz.ovozliqulf

import org.junit.Assert.*
import org.junit.Test

class UzTextTest {
    private fun ok(a: String, b: String) = assertTrue("$a ~ $b", UzText.matches(a, b))
    private fun no(a: String, b: String) = assertFalse("$a !~ $b", UzText.matches(a, b))

    @Test fun apostrophes() { ok("Oʻzbekiston gʻolib", "o'zbekiston g‘olib"); ok("Oʻzbekiston", "ozbekiston") }
    @Test fun cyrillic() { ok("telefonni och", "телефонни оч"); ok("qulfni och do'stim", "Қулфни оч, дўстим!") }
    @Test fun numbers() {
        ok("bir ikki uch", "1 2 3"); ok("yigirma besh olma", "25 olma"); ok("ming toʻqqiz yuz toʻqson bir", "1991")
        ok("nol nol yetti", "007")
    }
    @Test fun smallMistakes() { ok("salom telefonim ochil", "salom telefonim ochl"); ok("xayrli tong", "hayrli tong") }
    @Test fun wrongPhrases() {
        no("salom telefon", "salom"); no("telefonni och", "telefonni yop"); no("mening uyim", ""); no("salom telefon", "xayr telefon")
        no("bir ikki uch", "bir ikki besh"); no("telefonni och", "iltimos telefonni och tezroq")
    }
    @Test fun shortRejected() { assertFalse(UzText.longEnough("och")); no("och", "och") }
    @Test fun secrets() {
        val h = Secret.hash("1234"); assertTrue(Secret.check("1234", h)); assertFalse(Secret.check("1235", h))
        assertFalse(Secret.check("1234", null)); assertNotEquals(h, Secret.hash("1234"))
    }
}
