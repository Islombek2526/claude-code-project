package uz.ovozliqulf

import java.util.Locale

sealed class Cmd {
    data class Alarm(val hour: Int, val minute: Int, val tomorrow: Boolean) : Cmd()
    object ShowAlarms : Cmd()
    data class Timer(val seconds: Int) : Cmd()
    data class Call(val who: String) : Cmd()
    data class Panel(val what: String) : Cmd()
    data class Torch(val on: Boolean) : Cmd()
    data class Volume(val up: Boolean) : Cmd()
    object Storage : Cmd()
    object Battery : Cmd()
    object Time : Cmd()
    object Date : Cmd()
    data class Weather(val city: String, val tomorrow: Boolean) : Cmd()
    data class Search(val query: String) : Cmd()
    data class OpenApp(val name: String) : Cmd()
    /** Tayyor javob: hisob-kitob natijasi yoki aniqlashtiruvchi savol */
    data class Say(val text: String) : Cmd()
    /** part: 0 aytilmagan, 1 ertalab, 2 kechqurun, 3 kechasi; week: 0 = yakshanba */
    data class Remind(val text: String, val sec: Long, val day: Int?, val week: Int?, val hour: Int?, val minute: Int, val part: Int) : Cmd()
    data class Note(val text: String) : Cmd()
    object ShowNotes : Cmd()
    data class Message(val who: String, val text: String, val app: String) : Cmd()
    data class Media(val what: String) : Cmd()
    data class Song(val query: String) : Cmd()
    data class Route(val to: String) : Cmd()
    data class Rate(val code: String, val amount: Long, val fromSom: Boolean) : Cmd()
    data class Ringer(val loud: Boolean) : Cmd()
    object Brief : Cmd()
    object Lock : Cmd()
    object Help : Cmd()
    /** Shaxsiy yozuvlar: bunday suhbat qismi AI ga yuborilmaydi */
    val personal get() = this is Note || this is Remind || this is Message || this === ShowNotes || this === Brief
    /** Boshqa ilovani ochadigan amallar bir nechta buyruq ichida oxirida bajariladi */
    val leaves get() = this is OpenApp || this is Search || this is Call || this is Panel || this is Message || this is Route || this is Song || this === ShowAlarms
}

/** Internetsiz ishlaydigan oʻzbekcha buyruqlar. Tushunilmasa null qaytadi va gap AI ga yuboriladi. */
object Commands {
    private val suffixes = listOf("", "ga", "ka", "qa", "da", "ta", "ni", "dan", "gacha", "dagi", "lar", "larda", "larga")
    private val digits = listOf("nol", "bir", "ikki", "uch", "tort", "besh", "olti", "yetti", "sakkiz", "toqqiz")
    private val tens = mapOf("on" to 10, "yigirma" to 20, "ottiz" to 30, "qirq" to 40, "ellik" to 50)

    private val hi = setOf("hi", "hay", "hey", "xay", "hoy", "xey", "salom", "ey")
    private val marko = setOf("marko", "marco", "margo", "markoo", "marka", "marku")
    /** "Hi Marko, YouTube ni och" → "youtube ni och" */
    fun dropName(w: List<String>) = if (w.size > 1 && w[0] in hi && w[1] in marko) w.drop(2) else if (w.isNotEmpty() && w[0] in setOf("marko", "marco")) w.drop(1) else w
    fun words(raw: String) = UzText.latin(raw).split(' ').filter { it.isNotEmpty() }

    /** Gapdagi sonlar ketma-ketligi; "yarim" = 30 (daqiqa) */
    private fun numbers(w: List<String>): List<Int> {
        val out = ArrayList<Int>(); var ten = 0
        for (t in w) {
            val base = suffixes.firstNotNullOfOrNull { s -> t.removeSuffix(s).takeIf { t.endsWith(s) && (it in digits || it in tens || it == "yarim" || it.toIntOrNull() != null) } }
            if (base != null && ten > 0 && base in digits && base != "nol") { out[out.lastIndex] = ten + digits.indexOf(base); ten = 0; continue }
            ten = 0
            when {
                base == null -> {}
                base in tens -> { ten = tens[base]!!; out += ten }
                base in digits -> out += digits.indexOf(base)
                base == "yarim" -> out += 30
                else -> out += base.toInt()
            }
            if (base != null && base != t) ten = 0 // "oʻnda besh" bitta son emas
        }
        return out
    }

    /** "Chiroqni yoq va Telegramni och" → ikkita buyruq. Har bir boʻlagi aniq buyruq boʻlmasa, gap boʻlinmaydi. */
    fun parseAll(raw: String): List<Cmd> {
        val one = parse(raw)
        if (one is Cmd.Message || one is Cmd.Note || one is Cmd.Remind || one is Cmd.Song || one is Cmd.Search) return listOf(one)
        val parts = raw.split(Regex("(?i)\\s+(?:va|keyin|hamda|ва|кейин|ҳамда)\\s+")).filter { it.isNotBlank() }
        if (parts.size in 2..4) { val c = parts.map { parse(it) }; if (c.all { it != null && it !is Cmd.Say }) return c.filterNotNull().sortedBy { it.leaves } }
        return listOfNotNull(one)
    }
    fun parse(raw: String): Cmd? {
        val c = Phrases.parse(raw) ?: basic(raw) ?: return null
        val timed = c is Cmd.Timer || c is Cmd.Remind || c is Cmd.Alarm || c is Cmd.Note || c is Cmd.Message || c is Cmd.Say || c is Cmd.Search
        // "10 daqiqadan keyin musiqani toʻxtat": hozir bajarib yuborilmasin
        return if (!timed && Regex("(soniya|sekund|daqiqa|minut|soat)dan (keyin|song)").containsMatchIn(words(raw).joinToString(" ")))
            Cmd.Say("Amalni keyinroqqa qoldirib bajara olmayman, lekin eslata olaman. Masalan: “10 daqiqadan keyin musiqani toʻxtatishni eslat”.") else c
    }
    private fun basic(raw: String): Cmd? {
        var w = words(raw)
        w = dropName(w)
        while (w.isNotEmpty() && w[0] in setOf("salom", "hey", "ey", "ovoz", "ai", "iltimos") && w.size > 1 && !(w[0] == "ovoz" && w[1] !in setOf("ai", "ey"))) w = w.drop(1)
        if (w.isEmpty()) return null
        val s = w.joinToString(" ")
        fun any(vararg p: String) = w.any { t -> p.any { t.startsWith(it) } }
        val off = any("ochir")
        val open = w.any { it in setOf("och", "oching", "ochib", "ochgin", "ochaqol", "ochsang") }
        val on = open || w.any { it in setOf("yoq", "yoqing", "yoqib", "yoqgin") }
        val tomorrow = any("ertaga", "ertangi")
        if (any("tarjima")) return null

        // Taymer: "10 daqiqaga taymer", "besh minutdan keyin eslat"
        val unit = when { any("soniya", "sekund") -> 1; any("daqiqa", "minut") -> 60; else -> 0 }
        if (any("taymer") || (unit > 0 && any("keyin") && any("eslat", "uygot", "ayt"))) {
            val u = if (unit > 0) unit else if (any("soat")) 3600 else 60
            val sec = (numbers(w).firstOrNull() ?: return null).toLong() * u
            return if (sec in 1..86_400) Cmd.Timer(sec.toInt()) else null
        }
        if (any("budilnik", "uygot")) {
            if (unit > 0 || any("keyin") && !s.contains("tushdan keyin")) return null
            val n = numbers(w)
            if (n.isEmpty()) return if (on || any("korsat")) Cmd.ShowAlarms else null
            var h = n[0]; val m = n.getOrElse(1) { 0 }
            if (h > 23 || m > 59) return null
            if (h in 1..11 && (any("kechqurun", "kechki", "oqshom") || s.contains("tushdan keyin"))) h += 12
            return Cmd.Alarm(h, m, tomorrow)
        }
        if (any("qongiroq") || s.contains("telefon qil") || s.contains("tel qil")) {
            if (!any("qil")) return null
            val name = w.filterNot { t -> listOf("qongiroq", "qil", "telefon", "tel", "ber", "raqam", "iltimos", "menga").any { t.startsWith(it) } }
            val number = Regex("[^\\d]").replace(raw, "")
            if (number.length >= 3) return Cmd.Call((if (raw.contains('+')) "+" else "") + number)
            return if (name.isEmpty()) null else Cmd.Call(strip(name.joinToString(" "), "ga", "ka", "qa"))
        }
        if (any("chiroq", "fonar", "fonus") && (on || off)) return Cmd.Torch(!off)
        if (on || off) when {
            any("bluetooth", "blutuz", "blyutuz", "bluetuz", "blutus") -> return Cmd.Panel("bluetooth")
            any("wifi", "vayfay", "vay") || s.contains("wi fi") -> return Cmd.Panel("wifi")
            any("sozlama") -> return Cmd.Panel("settings")
        }
        if (any("ovoz")) {
            if (any("baland", "kotar", "kuchayt")) return Cmd.Volume(true)
            if (any("past", "pasay", "kamayt")) return Cmd.Volume(false)
        }
        if (any("xotira", "joy") && any("telefon", "xotira") && any("qancha", "qoldi", "bosh")) return Cmd.Storage
        if (any("batareya", "zaryad", "quvvat") && any("qancha", "necha", "foiz", "qoldi")) return Cmd.Battery
        if (s.contains("ob havo") || any("obhavo") || (any("havo") && any("qanday", "qanaqa", "issiq", "sovuq"))) {
            val city = w.firstOrNull { t -> (t.endsWith("da") || t.endsWith("dagi") || t.endsWith("ning")) && t.length > 5 && t !in setOf("bugungida") }
            return Cmd.Weather(city?.let { strip(it, "dagi", "ning", "da") }.orEmpty(), tomorrow)
        }
        if (s.contains("soat nech") || s.contains("vaqt nech") || s.contains("soat qancha")) return Cmd.Time
        if (any("bugun") && (any("sana", "nechanchi", "chislo") || s.contains("qaysi kun") || s.contains("qanaqa kun"))) return Cmd.Date
        if (any("qidir", "izla")) {
            val q = w.filterNot { t -> listOf("qidir", "izla", "internet", "google", "gugl", "menga", "ber").any { t.startsWith(it) } }
            return if (q.isEmpty()) null else Cmd.Search(strip(q.joinToString(" "), "ni"))
        }
        if (open) {
            val name = w.filterNot { it.startsWith("och") || it.startsWith("ilova") || it.startsWith("dastur") || it in setOf("ber", "menga") }
            if (name.isNotEmpty() && name.size <= 4) return Cmd.OpenApp(strip(name.joinToString(" "), "ni"))
        }
        return null
    }
    private fun strip(s: String, vararg suf: String) = suf.firstOrNull { s.endsWith(it) && s.length > it.length + 1 }?.let { s.removeSuffix(it) } ?: s

    private val appAlias = mapOf("yutub" to "youtube", "yutup" to "youtube", "telegramm" to "telegram", "instagramm" to "instagram", "vatsap" to "whatsapp",
        "votsap" to "whatsapp", "xrom" to "chrome", "hrom" to "chrome", "tiktok" to "tiktok", "tik tok" to "tiktok", "feysbuk" to "facebook", "xarita" to "maps")
    /** Ilova yoki kontakt nomlari ichidan eng yaqinini topadi, boʻlmasa -1. */
    fun best(query: String, names: List<String>): Int {
        val q = UzText.normalize(appAlias[UzText.latin(query)] ?: query); if (q.isEmpty()) return -1
        val n = names.map { UzText.normalize(it) }
        n.indexOf(q).let { if (it >= 0) return it }
        if (q.length >= 3) names.indexOfFirst { name -> words(name).any { UzText.normalize(it) == q } }.let { if (it >= 0) return it }
        if (q.length >= 3) n.indexOfFirst { it.startsWith(q) }.let { if (it >= 0) return it }
        if (q.length >= 4) n.indexOfFirst { UzText.distance(it, q) <= q.length / 5 + (if (q.length < 5) 1 else 0) }.let { if (it >= 0) return it }
        return -1
    }
    private val kin = listOf(listOf("ona", "onajon", "oyi", "oyijon", "aya", "mama"), listOf("ota", "dada", "dadajon", "adajon", "ada", "papa"),
        listOf("aka", "akajon"), listOf("opa", "opajon"), listOf("uka", "ukajon"), listOf("singil", "singlim"))
    /** "onam" → onam, ona, oyi… */
    fun contactQueries(who: String): List<String> {
        val base = UzText.latin(who); val root = if (base.length > 3 && base.endsWith("m")) base.dropLast(1) else base
        return (listOf(base, root) + kin.filter { root in it || base in it }.flatten().flatMap { listOf(it, it + "m") }).distinct()
    }
}
