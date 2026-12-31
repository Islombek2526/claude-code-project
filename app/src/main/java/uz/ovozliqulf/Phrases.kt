package uz.ovozliqulf

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar

/**
 * Kengaytirilgan buyruqlar: eslatma, qayd, SMS, hisob-kitob, valyuta, yoʻl, musiqa va boshqalar.
 * Shubhali gap null qaytaradi va AI ga ketadi: notoʻgʻri amal bajarilgandan koʻra shu yaxshi.
 */
object Phrases {
    class Num(val v: Long, val half: Boolean, var suf: String, val from: Int, var to: Int)

    private val sufs = listOf("ning", "dan", "ni", "ga", "da", "ta")
    private val ones = listOf("nol", "bir", "ikki", "uch", "tort", "besh", "olti", "yetti", "sakkiz", "toqqiz")
    private val tens = listOf("on", "yigirma", "ottiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "toqson")
    private val scale = mapOf("yuz" to 100L, "ming" to 1000L, "million" to 1_000_000L)
    private fun known(t: String) = t in ones || t in tens || t in scale || t == "yarim" || (t.length <= 9 && t.isNotEmpty() && t.all { it.isDigit() })

    /** Gapdagi sonlar: "yigirma besh ming" → 25000, "yetti yarimda" → 7 va yarim. */
    fun nums(w: List<String>): List<Num> {
        val out = ArrayList<Num>(); var total = 0L; var cur = 0L; var from = -1; var literal = false
        fun end(to: Int, suf: String = "") { if (from >= 0) out += Num(total + cur, false, suf, from, to); total = 0; cur = 0; from = -1; literal = false }
        for ((i, t) in w.withIndex()) {
            var b = t; var suf = ""
            if (!known(t)) { suf = sufs.firstOrNull { t.endsWith(it) && known(t.removeSuffix(it)) }.orEmpty(); b = if (suf.isEmpty()) "" else t.removeSuffix(suf) }
            if (b.isEmpty()) { end(i - 1); if (t in sufs) out.lastOrNull()?.let { if (it.to == i - 1 && it.suf.isEmpty()) { it.suf = t; it.to = i } }; continue }
            if (b == "yarim") { end(i - 1); out += Num(30, true, suf, i, i); continue }
            val k = scale[b]
            when {
                k == 100L -> { if (cur > 9) end(i - 1); cur = maxOf(cur, 1) * 100 }
                k != null -> { total += maxOf(cur, 1) * k; cur = 0 }
                b in tens -> { if (cur % 100 != 0L || literal) end(i - 1); cur += (tens.indexOf(b) + 1) * 10 }
                b in ones -> { if (cur % 10 != 0L || literal || b == "nol") end(i - 1); cur += ones.indexOf(b) }
                else -> { if (cur != 0L || literal) end(i - 1); cur = b.toLong(); literal = true }
            }
            if (k != null) literal = false
            if (from < 0) from = i
            if (suf.isNotEmpty()) end(i, suf)
        }
        end(w.size - 1); return out
    }

    /** Soʻzlar va ularning asl matndagi oʻrni: qayd va SMS matni oʻzgarmay saqlanishi uchun. */
    private class Line(raw: String) {
        val tok = raw.trim().replace(Regex("(?<=\\d)[ \u00a0](?=\\d{3}(?!\\d))"), "").split(Regex("\\s+")).filter { it.isNotEmpty() }
        private val all = tok.flatMapIndexed { i, t -> Commands.words(t).map { it to i } }
        private val on = all.drop(all.size - Commands.dropName(all.map { it.first }).size)
        val w = on.map { it.first }; val at = on.map { it.second }
        fun text(words: Iterable<Int>, but: Set<Int> = emptySet()): String {
            val skip = but.map { at[it] }.toSet()
            return words.map { at[it] }.distinct().filter { it !in skip }.joinToString(" ") { tok[it] }.trim { it.isWhitespace() || it in ".,:;-–—\"“”?!" }
        }
    }
    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }
    private fun bare(s: String, vararg x: String) = x.firstOrNull { s.endsWith(it, true) && s.length > it.length + 1 }?.let { s.dropLast(it.length).trimEnd('\'', '’', 'ʼ', '-', ' ') } ?: s

    fun parse(raw: String): Cmd? {
        val l = Line(raw); val w = l.w; if (w.isEmpty()) return null
        val s = w.joinToString(" ")
        fun any(vararg p: String) = w.any { t -> p.any { t.startsWith(it) } }
        fun has(vararg p: String) = w.any { it in p }
        val app = any("ilova", "dastur")

        sms(l)?.let { return it }
        // Qaydlar roʻyxati
        if (!app && (w.any { it.startsWith("eslatmalar") || it.startsWith("qaydlar") } && (w.size <= 2 || any("korsat", "oqi", "ayt", "ochir", "bor", "qanday")) ||
                s.contains("eslab qolding") || s.contains("yozib qoyding"))) return Cmd.ShowNotes
        remind(l)?.let { return it }
        note(l)?.let { return it }

        if (s.startsWith("xayrli tong") || s.contains("kun xulosasi") || s.contains("bugungi reja")) return Cmd.Brief
        if (Regex("nima(lar)?(ni)? (ish )?qila olasan|nima(lar)? qolingdan keladi|qanday buyruqlar").containsMatchIn(s) || s in listOf("yordam", "yordam ber", "buyruqlar")) return Cmd.Help
        if (w.size <= 3 && has("qulfla", "qulflang", "qulflagin")) return Cmd.Lock

        // Tovush rejimi
        val set = has("qoy", "qoying", "qoygin", "yoq", "yoqing", "qil", "qiling", "otkaz", "otkazing", "ochir", "ochiring")
        if (set && any("tebranish", "vibratsiya", "vibro", "ovozsiz", "jimjit")) return Cmd.Ringer(any("ochir"))
        if (set && s.contains("ovozli rejim")) return Cmd.Ringer(!any("ochir"))

        music(l)?.let { return it }
        route(l)?.let { return it }
        rate(l)?.let { return it }
        return calc(l)
    }

    private val verbs = setOf("yoz", "yozing", "yozgin", "yozib", "yubor", "yuboring", "yuborgin", "yuborib", "jonat", "jonating", "jonatgin", "jonatib")
    private fun sms(l: Line): Cmd? {
        val w = l.w
        fun kind(t: String) = when { t.startsWith("telegram") -> "telegram"; t.startsWith("whatsapp") || t.startsWith("vatsap") || t.startsWith("votsap") -> "whatsapp"; t.startsWith("sms") || t.startsWith("xabar") -> "sms"; else -> null }
        val kinds = w.indices.filter { kind(w[it]) != null }; if (kinds.isEmpty()) return null
        val to = (0 until minOf(4, w.size)).firstOrNull { i -> w[i].length > 3 && (w[i].endsWith("ga") || w[i].endsWith("ka") || w[i].endsWith("qa")) && kind(w[i]) == null } ?: return null
        val who = (0..to).filter { it !in kinds }.map { w[it] }
        if (who.last() in setOf("menga", "bizga", "unga", "ularga", "kimga", "hammaga", "boshqa") || who.size > 3) return null
        val deb = w.lastIndexOf("deb").takeIf { it > to && it + 1 < w.size }
        val body: String
        if (deb != null) {
            if ((deb + 1 until w.size).none { w[it] in verbs }) return null
            body = l.text(to + 1 until deb, kinds.filter { it == to + 1 }.toSet())
        } else {
            var v = (to + 1 until w.size).firstOrNull { w[it] in verbs } ?: return null
            if ((to + 1 until v).any { it !in kinds }) return null // "tabrik xabarini yoz": matnni AI tuzadi
            while (v + 1 < w.size && w[v + 1] in verbs + setOf("ber", "bering", "qoy")) v++
            body = l.text(v + 1 until w.size)
        }
        val name = bare(who.joinToString(" "), "ga", "ka", "qa")
        return Cmd.Message(name, cap(body), kinds.map { kind(w[it])!! }.firstOrNull { it != "sms" } ?: "sms")
    }

    private val eslat = setOf("eslat", "eslatib", "eslatgin", "eslating", "eslatma", "eslatsang", "eslatishni")
    private fun remind(l: Line): Cmd? {
        val w = l.w; val trig = w.indexOfLast { it in eslat }; if (trig < 0) return null
        val used = hashSetOf(trig)
        var k = trig + 1; while (k < w.size && w[k] in setOf("qoy", "qoygin", "qoying", "ber", "bering", "qil", "yubor", "menga", "iltimos")) used += k++
        if (trig > 0 && w[trig - 1] == "deb") used += trig - 1
        w.indices.filter { w[it] in setOf("menga", "iltimos") }.forEach { used += it }
        val n = nums(w)
        // Nisbiy vaqt: "20 daqiqadan keyin", "bir yarim soatdan soʻng", "3 kundan keyin"
        fun unit(t: String) = when { t.startsWith("soniya") || t.startsWith("sekund") -> 1L; t.startsWith("daqiqa") || t.startsWith("minut") -> 60L; t in setOf("soat", "soatdan") -> 3600L; t in setOf("kun", "kundan") -> 86400L; t in setOf("hafta", "haftadan") -> 604800L; else -> 0L }
        val later = setOf("keyin", "song", "kegin")
        val u = w.indices.firstOrNull { unit(w[it]) > 0 && w.getOrNull(it + 1) in later }
        var sec = 0L
        if (u != null) {
            used += u; used += u + 1; var i: Int = u
            while (i >= 0 && unit(w[i]) > 0) {
                var a = n.firstOrNull { it.to == i - 1 } ?: break; val un = unit(w[i]); used += i; used += a.from..a.to; i = a.from - 1
                if (a.half) { sec += un / 2; a = n.firstOrNull { it.to == i } ?: break; used += a.from..a.to; i = a.from - 1 }
                sec += a.v * un
            }
            if (sec !in 1..366 * 86400L) return null
        }
        // Kun
        var day: Int? = null; var week: Int? = null
        for ((i, t) in w.withIndex()) {
            val d = when (t) { "bugun" -> 0; "ertaga" -> 1; "indin", "indinga" -> 2; else -> null }
            val wd = UzText.days.indexOfFirst { t == it || t == it + "da" }
            if (d != null) { day = d; used += i } else if (wd >= 0) { week = wd; used += i; if (w.getOrNull(i + 1) == "kuni") used += i + 1 }
        }
        if (sec >= 86400 && sec % 86400 == 0L) { day = (sec / 86400).toInt(); sec = 0 }
        // Soat
        var hour: Int? = null; var min = 0
        if (sec == 0L) (n.firstOrNull { it.from > 0 && w[it.from - 1] == "soat" && it.from !in used } ?: n.firstOrNull { it.suf == "da" && !it.half && it.from !in used })?.let { a ->
            if (a.v > 23) return null
            hour = a.v.toInt(); used += a.from..a.to; if (a.from > 0 && w[a.from - 1] == "soat") used += a.from - 1
            if (a.suf.isEmpty()) n.firstOrNull { it.from == a.to + 1 && it.v < 60 && it.suf != "ta" }?.let { m -> min = m.v.toInt(); used += m.from..m.to }
        }
        var part = 0
        for ((i, t) in w.withIndex()) when {
            t == "ertalab" || t == "tongda" -> { part = 1; used += i }
            t in setOf("kechqurun", "kechki", "oqshom", "oqshomda") -> { part = 2; used += i }
            t == "tushdan" && w.getOrNull(i + 1) in later -> { part = 2; used += i; used += i + 1 }
            t == "kechasi" -> { part = 3; used += i }
        }
        val body = l.text(w.indices, used).let { if (trig > 0 && it.length > 4) bare(it, "ni", "ни") else it }
        if (sec == 0L && hour == null && (day == null || day == 0) && week == null)
            return if (trig == 0 || used.max() == w.size - 1 && trig >= w.size - 2) Cmd.Say("Qachon eslatay? Masalan: “soat 6 da non olishni eslat” yoki “20 daqiqadan keyin eslat”.") else null
        if (body.isEmpty() && sec in 1..86399) return null // oddiy taymer
        return Cmd.Remind(cap(body.ifEmpty { "Eslatma" }), sec, day, week, hour, min, part)
    }

    /** Eslatma vaqti (ms). Vaqt oʻtib ketgan boʻlsa null. */
    fun time(c: Cmd.Remind, now: Calendar): Long? {
        if (c.sec > 0) return now.timeInMillis + c.sec * 1000
        var h = c.hour ?: 9; var add = c.day ?: 0
        if (c.part == 2 && h in 1..11 || c.part == 3 && h in 7..11) h += 12
        if (c.part == 3 && h == 12) { h = 0; add++ }
        fun at(d: Int, hh: Int) = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, d); set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, c.minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        val t = now.timeInMillis
        if (c.week != null) { val d = (c.week + 1 - now[Calendar.DAY_OF_WEEK] + 7) % 7; return at(d, h).takeIf { it > t } ?: at(d + 7, h) }
        if (c.day != null && c.day > 0) return at(add, h)
        // Kun aytilmagan "soat 6 da": eng yaqin mos vaqt (kunduzi aytilsa, kechki 18:00)
        at(add, h).let { if (it > t) return it }
        if (c.part == 0 && h in 1..11) at(0, h + 12).let { if (it > t) return it }
        return if (c.day == 0) null else at(add + 1, h)
    }

    private fun note(l: Line): Cmd? {
        val w = l.w
        val i = (0 until w.size - 1).firstOrNull { val a = w[it]; val b = w[it + 1]
            a == "eslab" && b in setOf("qol", "qolgin", "qoling") || a == "yodda" && b in setOf("tut", "tutgin", "tuting", "saqla") || a == "yozib" && b in setOf("qoy", "qoygin", "qoying") || a == "qayd" && b in setOf("qil", "qilgin", "et") }
        if (i != null) {
            val used = hashSetOf(i, i + 1); if (i > 0 && w[i - 1] == "deb") used += i - 1
            w.indices.filter { w[it] in setOf("menga", "iltimos") || it == 0 && w[it] in setOf("shuni", "buni") || it == i + 2 && w[it] in setOf("shuni", "buni") }.forEach { used += it }
            val b = l.text(w.indices, used)
            return if (b.isEmpty()) Cmd.Say("Nimani yozib qoʻyay? Masalan: “eslab qol: mashina kaliti stol tortmasida”.") else Cmd.Note(cap(b))
        }
        val list = w.indexOfFirst { it in setOf("royxatga", "royxatiga", "xaridga", "bozorlikka") }; val add = w.indexOfFirst { it in setOf("qosh", "qoshgin", "qoshing", "yoz") }
        if (list >= 0 && add >= 0) {
            val b = l.text(w.indices, w.indices.filter { it == list || it == add || w[it] in setOf("xarid", "xaridlar", "menga", "ber") }.toSet())
            return if (b.isEmpty()) null else Cmd.Note("Xarid: " + bare(b, "ni"))
        }
        return null
    }

    private fun music(l: Line): Cmd? {
        val w = l.w; fun any(vararg p: String) = w.any { t -> p.any { t.startsWith(it) } }
        val m = w.indexOfFirst { t -> listOf("musiqa", "qoshiq", "qoshig", "trek").any { t.startsWith(it) } }; if (m < 0 || any("ilova", "dastur")) return null
        if (any("toxtatma", "ochirma")) return null
        if (w.size <= 5) {
            if (any("toxtat", "pauza", "ochir")) return Cmd.Media("pause")
            if (any("keyingi")) return Cmd.Media("next")
            if (any("oldingi", "avvalgi")) return Cmd.Media("previous")
            if (any("davom")) return Cmd.Media("play")
        }
        val v = w.indexOfLast { it in setOf("qoy", "qoyib", "qoying", "qoygin", "eshittir", "ijro") }; if (v <= m) return null
        val q = l.text(0 until m, w.indices.filter { w[it] in setOf("menga", "bitta", "bir") }.toSet())
        return if (q.isEmpty()) (if (w.size <= 4) Cmd.Media("play") else null) else Cmd.Song(bare(q, "ning", "dan"))
    }

    private val places = listOf("dorixona", "shifoxona", "kasalxona", "bankomat", "bank", "masjid", "restoran", "kafe", "oshxona", "zapravka", "metro", "dokon", "supermarket", "bekat", "mehmonxona", "bozor", "maktab", "novvoyxona", "sartaroshxona")
    private fun route(l: Line): Cmd? {
        val w = l.w; val s = w.joinToString(" "); fun any(vararg p: String) = w.any { t -> p.any { t.startsWith(it) } }
        if (any("yaqin") && any("qayer", "kerak", "top", "korsat", "bormi")) places.firstOrNull { p -> w.any { it.startsWith(p) } }?.let { return Cmd.Route(it) }
        val i = w.indexOfFirst { it in setOf("yol", "yolni", "yolini") }
        val end = if (i > 0 && any("korsat", "top", "och", "chiz")) i else if (Regex("qanday (qilib )?bor(aman|iladi|sam)").containsMatchIn(s)) w.indexOf("qanday") else -1
        if (end <= 0) return null
        val q = l.text(0 until end, (0 until end).filter { w[it].endsWith("dan") || w[it] in setOf("menga", "eng", "yaqin") }.toSet())
        val last = w[end - 1]
        return if (q.isEmpty() || !(last.endsWith("ga") || last.endsWith("ka") || last.endsWith("qa"))) null else Cmd.Route(bare(q, "ga", "ka", "qa"))
    }

    private val money = mapOf("dollar" to "USD", "yevro" to "EUR", "evro" to "EUR", "rubl" to "RUB", "tenge" to "KZT", "yuan" to "CNY", "funt" to "GBP", "lira" to "TRY")
    private fun rate(l: Line): Cmd? {
        val w = l.w; fun any(vararg p: String) = w.any { t -> p.any { t.startsWith(it) } }
        val m = w.indexOfFirst { t -> money.keys.any { t.startsWith(it) } }
        if (any("nega", "nima", "qachon", "kecha", "ertaga", "otgan", "yili")) return null
        val kurs = any("kurs") && w.size <= 6
        if (m < 0) return if (kurs && any("valyuta")) Cmd.Rate("", 1, false) else null
        val code = money.entries.first { w[m].startsWith(it.key) }.value; val n = nums(w)
        if (n.size > 1 || w.size > 7) return null
        if (n.size == 1 && any("necha", "qancha", "hisobla", "som")) {
            if (n[0].to == m - 1 && any("som")) return Cmd.Rate(code, n[0].v, false)
            if (w.getOrNull(n[0].to + 1)?.startsWith("som") == true) return Cmd.Rate(code, n[0].v, true)
            return null
        }
        return if (n.isEmpty() && (kurs || w.size <= 4 && any("necha", "qancha") && any("som"))) Cmd.Rate(code, 1, false) else null
    }

    fun show(x: BigDecimal): String {
        val p = x.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().split('.')
        val neg = p[0].startsWith("-"); val i = p[0].removePrefix("-").reversed().chunked(3).joinToString(" ").reversed()
        return (if (neg) "minus " else "") + i + if (p.size > 1) "," + p[1] else ""
    }
    private fun calc(l: Line): Cmd? {
        val w = l.w; if (w.isEmpty()) return null
        val plain = l.tok.drop(l.at[0]).joinToString(" ").lowercase()
        Regex("^(\\d{1,12}(?:\\s*[-+*/×÷xх:]\\s*\\d{1,12})+)\\s*(=|\\?|necha.*|qancha.*)?\\s*$").find(plain)?.let { m ->
            if (Regex("^\\d{1,2}:\\d{2}$").matches(m.groupValues[1])) return null
            return eval(m.groupValues[1])?.let { Cmd.Say("Javob: ${show(it)}.") } ?: Cmd.Say("Nolga boʻlib boʻlmaydi.")
        }
        if (Regex("\\d[.,]\\d").containsMatchIn(plain)) return null
        val n = nums(w); if (n.size != 2 || n.any { it.half }) return null
        val inside = n.flatMap { it.from..it.to }.toSet(); val rest = w.indices.filter { it !in inside }.map { w[it] }
        val fill = setOf("necha", "nechi", "qancha", "boladi", "hisobla", "hisoblab", "ber", "teng", "nechchi", "marta", "menga", "ayt")
        val op = rest.mapNotNull { t -> when {
            t == "karra" || t.startsWith("kopaytir") -> '*'; t in setOf("bol", "bolsa", "bolsak", "bolinsa", "bolgin", "boling", "bolib") -> '/'
            t in setOf("qosh", "qoshsa", "qoshsak", "qoshilsa", "qoshgin", "qoshing", "plyus") -> '+'; t.startsWith("ayir") || t == "minus" -> '-'; t.startsWith("foiz") || t.startsWith("protsent") -> '%'
            t in fill -> null; else -> return null } }
        if (op.size != 1) return null
        var a = BigDecimal(n[0].v); var b = BigDecimal(n[1].v)
        when (op[0]) {
            '-' -> if (n[1].suf == "dan") { val t = a; a = b; b = t }
            '/' -> if (n[0].suf == "ga" && n[1].suf == "ni") { val t = a; a = b; b = t }
            '%' -> if (n[0].suf != "ning" && n[0].suf != "dan") return null
        }
        val r = when (op[0]) { '*' -> a * b; '+' -> a + b; '-' -> a - b; '%' -> a * b / BigDecimal(100)
            else -> if (b.signum() == 0) return Cmd.Say("Nolga boʻlib boʻlmaydi.") else a.divide(b, 10, RoundingMode.HALF_UP) }
        return Cmd.Say("Javob: ${show(r)}.")
    }
    private fun eval(e: String): BigDecimal? {
        val n = Regex("\\d+").findAll(e).map { BigDecimal(it.value) }.toMutableList(); val o = Regex("[-+*/×÷xх:]").findAll(e).map { it.value[0] }.toMutableList()
        var i = 0
        while (i < o.size) if (o[i] in "*×xх/÷:") {
            val r = if (o[i] in "*×xх") n[i] * n[i + 1] else if (n[i + 1].signum() == 0) return null else n[i].divide(n[i + 1], 10, RoundingMode.HALF_UP)
            n[i] = r; n.removeAt(i + 1); o.removeAt(i)
        } else i++
        var r = n[0]; o.forEachIndexed { k, c -> r = if (c == '+') r + n[k + 1] else r - n[k + 1] }
        return r
    }
}
