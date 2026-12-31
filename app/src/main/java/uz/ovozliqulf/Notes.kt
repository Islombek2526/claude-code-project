package uz.ovozliqulf

import android.app.*
import android.content.*
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Eslatmalar (vaqti bor) va qaydlar (vaqti yoʻq, at = 0). Faqat shu telefonda saqlanadi. */
class Note(val id: Int, val at: Long, val text: String)

object Notes {
    @Synchronized fun all(s: Store): List<Note> = runCatching { val a = JSONArray(s.opt("notes", "[]")); (0 until a.length()).map { a.getJSONObject(it).let { o -> Note(o.getInt("id"), o.getLong("at"), o.getString("text")) } } }.getOrDefault(emptyList())
    private fun save(s: Store, l: List<Note>) = s.setOpt("notes", JSONArray().apply { l.forEach { put(JSONObject().put("id", it.id).put("at", it.at).put("text", it.text)) } }.toString())
    fun reminders(s: Store) = all(s).filter { it.at > 0 }.sortedBy { it.at }
    fun notes(s: Store) = all(s).filter { it.at == 0L }

    @Synchronized fun add(c: Context, at: Long, text: String): Note {
        val s = Store(c); val l = all(s); val n = Note((l.maxOfOrNull { it.id } ?: s.opt("noteId", "100").toInt()).coerceAtLeast(s.opt("noteId", "100").toInt()) + 1, at, text.take(500))
        s.setOpt("noteId", n.id.toString()); save(s, l + n); if (at > 0) set(c, n); return n
    }
    @Synchronized fun remove(c: Context, id: Int) { val s = Store(c); save(s, all(s).filter { it.id != id }); alarms(c).cancel(fire(c, id)) }

    private fun alarms(c: Context) = c.getSystemService(AlarmManager::class.java)
    private fun fire(c: Context, id: Int) = PendingIntent.getBroadcast(c, id, Intent(c, NoteReceiver::class.java).setAction("eslat").putExtra("id", id).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun set(c: Context, n: Note) {
        val m = alarms(c); val p = fire(c, n.id)
        // setAlarmClock telefon "uxlab" yotganda ham oʻz vaqtida ishlaydi
        val exact = runCatching { if (Build.VERSION.SDK_INT >= 31 && !m.canScheduleExactAlarms()) false else { m.setAlarmClock(AlarmManager.AlarmClockInfo(n.at, PendingIntent.getActivity(c, 4, Intent(c, AssistActivity::class.java), PendingIntent.FLAG_IMMUTABLE)), p); true } }.getOrDefault(false)
        if (!exact) m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n.at, p)
    }
    /** Qayta yonish, yangilanish yoki majburiy toʻxtatishdan keyin budilniklarni tiklaydi; oʻtib ketgani darhol chiqadi. */
    fun sync(c: Context) = reminders(Store(c)).forEach { set(c, it) }

    fun show(c: Context, n: Note) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("eslatma", "Eslatmalar", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) })
        fun act(a: String) = PendingIntent.getBroadcast(c, n.id, Intent(c, NoteReceiver::class.java).setAction(a).putExtra("id", n.id).putExtra("text", n.text).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val late = System.currentTimeMillis() - n.at > 120_000
        nm.notify(n.id, Notification.Builder(c, "eslatma").setSmallIcon(R.drawable.ic_mic).setContentTitle(if (late) "Eslatma (${whenText(n.at, Calendar.getInstance())} edi)" else "Eslatma").setContentText(n.text).setStyle(Notification.BigTextStyle().bigText(n.text))
            .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, 4, Intent(c, AssistActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(null, "10 daqiqadan keyin", act("keyin")).build()).addAction(Notification.Action.Builder(null, "Bajarildi", act("tamom")).build()).build())
    }
    fun whenText(at: Long, now: Calendar): String {
        val t = Calendar.getInstance().apply { timeInMillis = at }
        fun day(c: Calendar) = (c.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0) }.timeInMillis
        val d = when (Math.round((day(t) - day(now)) / 86_400_000.0).toInt()) { 0 -> "bugun"; 1 -> "ertaga"; -1 -> "kecha"; else -> "${t[Calendar.DAY_OF_MONTH]}-${UzText.months[t[Calendar.MONTH]]}, ${UzText.days[t[Calendar.DAY_OF_WEEK] - 1]}" }
        return "$d soat %02d:%02d".format(t[Calendar.HOUR_OF_DAY], t[Calendar.MINUTE])
    }
}

class NoteReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getIntExtra("id", -1)
        when (i.action) {
            "eslat" -> Notes.all(Store(c)).firstOrNull { it.id == id }?.let { Notes.show(c, it); Notes.remove(c, id) }
            "keyin" -> { c.getSystemService(NotificationManager::class.java).cancel(id); Notes.add(c, System.currentTimeMillis() + 600_000, i.getStringExtra("text").orEmpty()) }
            "tamom" -> c.getSystemService(NotificationManager::class.java).cancel(id)
        }
    }
}
