package uz.ovozliqulf

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.view.KeyEvent
import org.json.JSONArray
import java.math.BigDecimal
import java.util.Calendar

/** Buyruqni bajaradi. leave = boshqa ilova ochildi (davom etib tinglash kerak emas). */
class Reply(val text: String, val leave: Boolean = false, val needContacts: Boolean = false, val needNotify: Boolean = false)

object Actions {
    fun run(a: Activity, s: Store, c: Cmd, done: (Reply) -> Unit) {
        if (c is Cmd.Weather) {
            val city = c.city.ifEmpty { s.opt("city", "Toshkent") }
            Net.run({ Ai.weather(city, c.tomorrow) }) { r -> done(Reply(r.getOrElse { "Ob-havoni olib boʻlmadi. Internetni tekshiring." })) }
        } else if (c is Cmd.Rate) Net.run({ rate(s, c) }) { r -> done(Reply(r.getOrElse { "Valyuta kursini olib boʻlmadi. Internetni tekshiring." })) }
        else if (c === Cmd.Brief) Net.run({ brief(s) }) { r -> done(Reply(r.getOrElse { "Xulosani tayyorlab boʻlmadi. Qaytadan urinib koʻring." })) }
        else done(runCatching { now(a, c) }.getOrElse { Reply("Bu amalni bajara oladigan ilova telefonda topilmadi.") })
    }
    private fun two(n: Int) = "%02d".format(n)
    private fun now(a: Activity, c: Cmd): Reply = when (c) {
        is Cmd.Alarm -> {
            val n = Calendar.getInstance(); val laterToday = c.hour * 60 + c.minute > n[Calendar.HOUR_OF_DAY] * 60 + n[Calendar.MINUTE]
            // Android budilnikni eng yaqin vaqtga qoʻyadi; "ertaga" bunga toʻgʻri kelmasa, kunni foydalanuvchi tanlaydi
            val manual = c.tomorrow && laterToday; val t = "${two(c.hour)}:${two(c.minute)}"
            a.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, c.hour).putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Marko").putExtra(AlarmClock.EXTRA_SKIP_UI, !manual))
            if (manual) Reply("Soat $t bugun hali kelmagan. Ochilgan oynada ertangi kunni tanlab saqlang.", true)
            else Reply("Budilnik ${if (laterToday) "bugun" else "ertaga"} soat $t ga oʻrnatildi.")
        }
        Cmd.ShowAlarms -> { a.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)); Reply("Budilniklar ochildi.", true) }
        is Cmd.Timer -> {
            a.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, c.seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            Reply((if (c.seconds % 60 == 0) "${c.seconds / 60} daqiqaga" else "${c.seconds} soniyaga") + " taymer qoʻyildi.")
        }
        is Cmd.Call -> call(a, c.who)
        is Cmd.Panel -> {
            val i = when (c.what) { "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS; "wifi" -> if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS; else -> Settings.ACTION_SETTINGS }
            a.startActivity(Intent(i))
            Reply(when (c.what) { "bluetooth" -> "Android ilovaga Bluetooth ni oʻzi yoqishga ruxsat bermaydi. Sozlamani ochdim, tugmani bosing."; "wifi" -> "Wi-Fi oynasini ochdim, tugmani bosing."; else -> "Sozlamalar ochildi." }, true)
        }
        is Cmd.Torch -> {
            val m = a.getSystemService(CameraManager::class.java)
            val id = m.cameraIdList.firstOrNull { m.getCameraCharacteristics(it)[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true }
            if (id == null) Reply("Telefonda chiroq topilmadi.") else { m.setTorchMode(id, c.on); Reply(if (c.on) "Chiroq yoqildi." else "Chiroq oʻchirildi.") }
        }
        is Cmd.Volume -> {
            val m = a.getSystemService(AudioManager::class.java)
            repeat(3) { m.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (c.up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
            Reply(if (c.up) "Ovoz balandlatildi." else "Ovoz pasaytirildi.")
        }
        Cmd.Storage -> StatFs(Environment.getDataDirectory().path).let { Reply("Telefonda ${gb(it.availableBytes)} gigabayt boʻsh joy qoldi, jami ${gb(it.totalBytes)} gigabayt.") }
        Cmd.Battery -> a.getSystemService(BatteryManager::class.java).let { Reply("Batareya ${it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} foiz" + if (it.isCharging) ", quvvat olmoqda." else ".") }
        Cmd.Time -> Calendar.getInstance().let { Reply("Hozir soat ${two(it[Calendar.HOUR_OF_DAY])}:${two(it[Calendar.MINUTE])}.") }
        Cmd.Date -> Calendar.getInstance().let { Reply("Bugun ${it[Calendar.YEAR]}-yil ${it[Calendar.DAY_OF_MONTH]}-${UzText.months[it[Calendar.MONTH]]}, ${UzText.days[it[Calendar.DAY_OF_WEEK] - 1]}.") }
        is Cmd.Search -> {
            runCatching { a.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, c.query)) }
                .onFailure { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Net.enc(c.query)))) }
            Reply("“${c.query}” boʻyicha qidiryapman.", true)
        }
        is Cmd.OpenApp -> {
            val pm = a.packageManager; val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val names = apps.map { it.loadLabel(pm).toString() }; val i = Commands.best(c.name, names)
            if (i < 0) Reply("“${c.name}” ilovasi topilmadi.") else {
                val x = apps[i].activityInfo
                a.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(x.packageName, x.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Reply("${names[i]} ochildi.", true)
            }
        }
        is Cmd.Say -> Reply(c.text)
        is Cmd.Remind -> {
            val now = Calendar.getInstance(); val at = Phrases.time(c, now)
            if (at == null) Reply("Bu vaqt bugun oʻtib ketgan. Boshqa vaqt ayting.")
            else { val n = Notes.add(a, at, c.text); Reply("Xoʻp, ${Notes.whenText(n.at, now)} da eslataman: ${n.text}.", needNotify = true) }
        }
        is Cmd.Note -> { Notes.add(a, 0, c.text); Reply("Yozib qoʻydim: ${c.text}.") }
        Cmd.ShowNotes -> {
            val s = Store(a); val now = Calendar.getInstance(); val r = Notes.reminders(s); val n = Notes.notes(s)
            if (r.isEmpty() && n.isEmpty()) Reply("Hozircha eslatma ham, qayd ham yoʻq.")
            else Reply((if (r.isEmpty()) "" else "Eslatmalar:\n" + r.take(5).joinToString("\n") { "${Notes.whenText(it.at, now)}: ${it.text}." } + "\n") +
                (if (n.isEmpty()) "" else "Qaydlar:\n" + n.takeLast(7).joinToString("\n") { it.text + "." } + "\n") + "Hammasi va oʻchirish: Sozlamalar, Eslatma va qaydlar.")
        }
        is Cmd.Message -> message(a, c)
        is Cmd.Media -> {
            val k = when (c.what) { "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE; "next" -> KeyEvent.KEYCODE_MEDIA_NEXT; "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS; else -> KeyEvent.KEYCODE_MEDIA_PLAY }
            val m = a.getSystemService(AudioManager::class.java); m.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); m.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
            Reply("Pleyerga buyruq yubordim: " + when (c.what) { "pause" -> "toʻxtatish."; "next" -> "keyingi qoʻshiq."; "previous" -> "oldingi qoʻshiq."; else -> "ijro." })
        }
        is Cmd.Song -> { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Net.enc(c.query + " qoʻshiq")))); Reply("YouTube da “${c.query}” ni qidirdim. Keraklisini tanlang.", true) }
        is Cmd.Route -> {
            val q = Net.enc(c.to)
            runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))) }.onFailure { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$q"))) }
            Reply("Xaritada “${c.to}” ni ochdim. Yoʻl uchun marshrut tugmasini bosing.", true)
        }
        is Cmd.Ringer -> { a.getSystemService(AudioManager::class.java).ringerMode = if (c.loud) AudioManager.RINGER_MODE_NORMAL else AudioManager.RINGER_MODE_VIBRATE
            Reply(if (c.loud) "Qoʻngʻiroq ovozi yoqildi." else "Telefon tebranish rejimiga oʻtdi.") }
        Cmd.Lock -> { val s = Store(a); val l = LockService.instance
            if (!s.enabled || l == null) Reply("Smart Lock oʻchirilgan. Sozlamalarda uni yoqing, keyin “telefonni qulfla” ishlaydi.") else { s.locked = true; l.guard(); Reply("Qulflandi.", true) } }
        Cmd.Help -> Reply(HELP)
        is Cmd.Weather, is Cmd.Rate, Cmd.Brief -> error("async")
    }
    private const val HELP = "Mana baʼzi buyruqlar:\n“Soat 6 da non olishni eslat”\n“Eslab qol: mashina kaliti tortmada”\n“Azizga kech qolaman deb SMS yoz”\n“100 dollar necha soʻm”\n“25 karra 4”\n“Xayrli tong” (kun xulosasi)\n“Chorsuga yoʻl koʻrsat”\n“Keyingi qoʻshiq”\n“Chiroqni yoq va Telegramni och”\nBudilnik, taymer, qoʻngʻiroq va ob-havo ham bor. Boshqa savollarga AI javob beradi."

    private val names = mapOf("USD" to "AQSh dollari", "EUR" to "yevro", "RUB" to "rubl", "KZT" to "tenge", "CNY" to "yuan", "GBP" to "funt sterling", "TRY" to "turk lirasi")
    /** Markaziy bank kursi. Internet boʻlmasa, oxirgi olingan kurs sanasi bilan aytiladi. */
    fun rate(s: Store, c: Cmd.Rate): String {
        val got = runCatching { val t = Net.call("https://cbu.uz/uz/arkhiv-kursov-valyut/json/").toString(Charsets.UTF_8); JSONArray(t); s.setOpt("rates", t) }
        val a = JSONArray(s.opt("rates").ifEmpty { throw got.exceptionOrNull() ?: java.io.IOException() })
        var date = ""
        fun one(code: String) = (0 until a.length()).map { a.getJSONObject(it) }.first { it.getString("Ccy") == code }.let { date = it.getString("Date"); BigDecimal(it.getString("Rate")).divide(BigDecimal(it.optString("Nominal", "1")), 6, java.math.RoundingMode.HALF_UP) }
        val x = BigDecimal(c.amount)
        val t = if (c.code.isEmpty()) listOf("USD", "EUR", "RUB").joinToString(", ") { "1 ${names[it]} ${Phrases.show(one(it))} soʻm" }
            else if (c.fromSom) "${Phrases.show(x)} soʻm ${Phrases.show(x.divide(one(c.code), 4, java.math.RoundingMode.HALF_UP))} ${names[c.code]}" else "${Phrases.show(x)} ${names[c.code]} ${Phrases.show(x * one(c.code))} soʻm"
        return "$t. Markaziy bankning $date kursi" + (if (got.isFailure) ", internet yoʻqligi uchun eskirgan boʻlishi mumkin." else ".")
    }
    private fun brief(s: Store): String {
        val n = Calendar.getInstance(); val h = n[Calendar.HOUR_OF_DAY]
        val hi = if (h in 4..10) "Xayrli tong!" else if (h in 11..17) "Xayrli kun!" else "Xayrli kech!"
        val today = Notes.reminders(s).filter { Notes.whenText(it.at, n).startsWith("bugun") }
        return listOfNotNull("$hi Bugun ${n[Calendar.DAY_OF_MONTH]}-${UzText.months[n[Calendar.MONTH]]}, ${UzText.days[n[Calendar.DAY_OF_WEEK] - 1]}.",
            runCatching { Ai.weather(s.opt("city", "Toshkent"), false) }.getOrNull(), runCatching { rate(s, Cmd.Rate("USD", 1, false)) }.getOrNull(),
            if (today.isEmpty()) "Bugunga eslatma yoʻq." else "Bugungi eslatmalar: " + today.joinToString("; ") { "%tH:%<tM ".format(it.at) + it.text } + ".").joinToString("\n")
    }
    private fun gb(b: Long) = Math.round(b / 1e9)

    private fun call(a: Activity, who: String): Reply {
        fun dial(n: String) = a.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)))
        if (who.any { it.isDigit() }) { dial(who); return Reply("Raqam terildi. Yashil tugmani bosing.", true) }
        if (!contactsOk(a)) return askContacts
        val x = find(a, who) ?: return Reply("“$who” kontaktlarda topilmadi.")
        dial(x.second); return Reply("${x.first}: raqam terildi. Yashil tugmani bosing.", true)
    }
    private fun contactsOk(a: Activity) = a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    private val askContacts = Reply("Kontaktni topish uchun Kontaktlar ruxsatini bering, keyin buyruqni takrorlang.", needContacts = true)
    /** Xabar tayyorlanadi, yuborish tugmasini doim foydalanuvchining oʻzi bosadi. */
    private fun message(a: Activity, c: Cmd.Message): Reply {
        if (c.app != "sms") {
            val pkg = if (c.app == "telegram") "org.telegram.messenger" else "com.whatsapp"; val name = if (c.app == "telegram") "Telegram" else "WhatsApp"
            if (runCatching { a.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, c.text)) }.isFailure) return Reply("$name topilmadi. SMS yozishni soʻrashingiz mumkin.")
            return Reply("Xabar tayyor. $name da ${c.who.replaceFirstChar { it.uppercase() }} ni tanlab yuboring.", true)
        }
        if (!contactsOk(a)) return askContacts
        val x = find(a, c.who) ?: return Reply("“${c.who}” kontaktlarda topilmadi.")
        a.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", x.second, null)).putExtra("sms_body", c.text))
        return Reply("${x.first} uchun SMS tayyor. Tekshirib, yuborish tugmasini bosing.", true)
    }
    private fun find(a: Activity, who: String): Pair<String, String>? {
        val list = ArrayList<Pair<String, String>>()
        a.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
            while (it.moveToNext()) list += it.getString(0).orEmpty() to it.getString(1).orEmpty() }
        for (q in Commands.contactQueries(who)) {
            val i = Commands.best(q, list.map { it.first })
            if (i >= 0) return list[i]
        }
        return null
    }
}
