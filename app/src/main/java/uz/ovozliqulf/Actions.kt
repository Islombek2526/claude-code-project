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
import java.util.Calendar

/** Buyruqni bajaradi. leave = boshqa ilova ochildi (davom etib tinglash kerak emas). */
class Reply(val text: String, val leave: Boolean = false, val needContacts: Boolean = false)

object Actions {
    fun run(a: Activity, s: Store, c: Cmd, done: (Reply) -> Unit) {
        if (c is Cmd.Weather) {
            val city = c.city.ifEmpty { s.opt("city", "Toshkent") }
            Net.run({ Ai.weather(city, c.tomorrow) }) { r -> done(Reply(r.getOrElse { "Ob-havoni olib boʻlmadi. Internetni tekshiring." })) }
        } else done(runCatching { now(a, c) }.getOrElse { Reply("Bu amalni bajara oladigan ilova telefonda topilmadi.") })
    }
    private fun two(n: Int) = "%02d".format(n)
    private fun now(a: Activity, c: Cmd): Reply = when (c) {
        is Cmd.Alarm -> {
            val n = Calendar.getInstance(); val laterToday = c.hour * 60 + c.minute > n[Calendar.HOUR_OF_DAY] * 60 + n[Calendar.MINUTE]
            // Android budilnikni eng yaqin vaqtga qoʻyadi; "ertaga" bunga toʻgʻri kelmasa, kunni foydalanuvchi tanlaydi
            val manual = c.tomorrow && laterToday; val t = "${two(c.hour)}:${two(c.minute)}"
            a.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, c.hour).putExtra(AlarmClock.EXTRA_MINUTES, c.minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Ovoz AI").putExtra(AlarmClock.EXTRA_SKIP_UI, !manual))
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
        is Cmd.Weather -> error("async")
    }
    private fun gb(b: Long) = Math.round(b / 1e9)

    private fun call(a: Activity, who: String): Reply {
        fun dial(n: String) = a.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)))
        if (who.any { it.isDigit() }) { dial(who); return Reply("Raqam terildi. Yashil tugmani bosing.", true) }
        if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return Reply("Kontaktni topish uchun Kontaktlar ruxsatini bering, keyin buyruqni takrorlang.", needContacts = true)
        val list = ArrayList<Pair<String, String>>()
        a.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
            while (it.moveToNext()) list += it.getString(0).orEmpty() to it.getString(1).orEmpty() }
        for (q in Commands.contactQueries(who)) {
            val i = Commands.best(q, list.map { it.first })
            if (i >= 0) { dial(list[i].second); return Reply("${list[i].first}: raqam terildi. Yashil tugmani bosing.", true) }
        }
        return Reply("“$who” kontaktlarda topilmadi.")
    }
}
