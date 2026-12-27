package uz.ovozliqulf

import java.util.Locale

/** Oʻzbekcha nutqdan olingan matnni solishtirish: lotin/kirill, oʻ/gʻ belgilari, raqamlar va mayda xatolar. */
object UzText {
    private val cyr = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "j",
        'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o",
        'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "x", 'ц' to "s",
        'ч' to "ch", 'ш' to "sh", 'щ' to "sh", 'ъ' to "", 'ы' to "i", 'ь' to "", 'э' to "e", 'ю' to "yu",
        'я' to "ya", 'ў' to "o", 'қ' to "q", 'ғ' to "g", 'ҳ' to "h")
    private val ones = listOf("", "bir", "ikki", "uch", "tort", "besh", "olti", "yetti", "sakkiz", "toqqiz")
    private val tens = listOf("", "on", "yigirma", "ottiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "toqson")

    fun number(n: Long): String = when {
        n == 0L -> "nol"
        n < 10 -> ones[n.toInt()]
        n < 100 -> (tens[(n / 10).toInt()] + " " + ones[(n % 10).toInt()]).trim()
        n < 1000 -> join(if (n / 100 == 1L) "yuz" else ones[(n / 100).toInt()] + " yuz", n % 100)
        n < 1_000_000 -> join(if (n / 1000 == 1L) "ming" else number(n / 1000) + " ming", n % 1000)
        else -> n.toString().map { number((it - '0').toLong()) }.joinToString(" ")
    }
    private fun join(head: String, rest: Long) = if (rest == 0L) head else head + " " + number(rest)

    /** Kichik lotin harflari va raqamlar; oʻ→o, gʻ→g, qolgan belgilar boʻshliq. */
    fun latin(raw: String): String {
        val b = StringBuilder()
        for (c in raw.lowercase(Locale.ROOT)) b.append(cyr[c] ?: when (c) { in 'a'..'z', in '0'..'9' -> c.toString()
            'ʻ', 'ʼ', '\'', '`', '‘', '’', '´', '\u0307' -> ""; else -> " " })
        return b.toString().trim().replace(Regex(" +"), " ")
    }

    /** Solishtirish uchun kanonik shakl: kichik harflar, boʻshliq va belgilarsiz. */
    fun normalize(raw: String): String {
        val lat = StringBuilder()
        for (c in raw.lowercase(Locale.ROOT)) lat.append(cyr[c] ?: c.toString())
        val words = Regex("\\d+").replace(lat) { m ->
            val v = m.value
            val spoken = if (v.length > 6 || (v.length > 1 && v[0] == '0'))
                v.map { number((it - '0').toLong()) }.joinToString(" ") else number(v.toLong())
            " $spoken "
        }
        // ʻ ʼ ' ` belgilarini tashlaymiz; "x" va "h" nutqda koʻp chalkashadi
        return words.filter { it in 'a'..'z' }
            .replace("sh", "\u0001").replace("ch", "\u0002").replace('x', 'h')
    }

    fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length)
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }

    const val MIN_LETTERS = 6
    fun longEnough(phrase: String) = normalize(phrase).length >= MIN_LETTERS

    /** Har 8 harfga 1 ta xatoga yoʻl qoʻyiladi, koʻpi bilan 3 ta. */
    fun matches(saved: String, heard: String): Boolean {
        val a = normalize(saved); val b = normalize(heard)
        if (a.length < MIN_LETTERS || b.isEmpty()) return false
        return distance(a, b) <= minOf(a.length / 8, 3)
    }

    /** Tiklash savolining javobi: aniq, lekin yozuv turiga sezgir emas. */
    fun answerKey(s: String) = normalize(s).ifEmpty { s.trim().lowercase(Locale.ROOT) }

    val months = listOf("yanvar", "fevral", "mart", "aprel", "may", "iyun", "iyul", "avgust", "sentabr", "oktabr", "noyabr", "dekabr")
    val days = listOf("yakshanba", "dushanba", "seshanba", "chorshanba", "payshanba", "juma", "shanba")
}
