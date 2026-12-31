package uz.ovozliqulf

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray

/** Bosh sahifa: suhbat va katta mikrofon. Standart yordamchi sifatida chaqirilganda darhol tinglaydi. */
class AssistActivity : Activity(), Voice.Callback {
    private val accent = 0xFF8C7CFF.toInt(); private val dim = 0xFFA9ADC8.toInt()
    private lateinit var store: Store; private lateinit var speaker: Speaker
    private var voice: Voice? = null
    private lateinit var mic: MicView; private lateinit var status: TextView; private lateinit var list: LinearLayout; private lateinit var scroll: ScrollView
    private lateinit var chips: View
    /** true = foydalanuvchi */
    private val chat = ArrayList<Pair<Boolean, String>>()
    /** AI ga yuborilmaydigan xabarlar (chat ichidagi oʻsha obyektlar) */
    private val hidden = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Pair<Boolean, String>, Boolean>())
    private var busy = 0; private var byVoice = false; private var visible = false; private var listenOnResume = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); store = Store(this); speaker = Speaker(this, store).apply { notice = { bubble(false, it) } }
        runCatching { val a = JSONArray(store.chat); for (i in 0 until a.length()) a.getJSONArray(i).let { val m = it.getBoolean(0) to it.getString(1); chat += m; if (it.optBoolean(2)) hidden += m } }
        build(); if (b == null) summoned(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); summoned(i); if (visible && listenOnResume) { listenOnResume = false; listen() } }
    private fun summoned(i: Intent) { listenOnResume = i.action in listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND) || i.getBooleanExtra("tingla", false) }

    private fun build() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(getColor(R.color.bg)) }
        val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(8), dp(8), dp(4)) }
        head.addView(text("Marko", 24f, bold = true), lp(0, WRAP, 1f))
        head.addView(text("Sozlamalar", 15f, accent).apply { gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0); setOnClickListener { startActivity(Intent(context, MainActivity::class.java)) } }, lp(WRAP, dp(48)))
        root.addView(head)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        scroll = ScrollView(this).apply { addView(list) }; root.addView(scroll, lp(MATCH, 0, 1f))
        val row = LinearLayout(this).apply { setPadding(dp(12), 0, dp(12), 0) }
        for (s in listOf("Nimalar qila olasan?", "Xayrli tong", "Bugun ob-havo qanday?", "Eslatmalarni koʻrsat", "Dollar kursi qancha?", "Chiroqni yoq"))
            row.addView(text(s, 14f).apply { gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0); background = ripple(round(0xFF262B4F.toInt(), dp(20).toFloat())); setOnClickListener { byVoice = false; ask(s) } },
                lp(WRAP, dp(40)).apply { setMargins(dp(4), 0, dp(4), 0) })
        chips = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }; root.addView(chips)
        mic = MicView(this, accent).apply { setOnClickListener { listen() } }
        root.addView(mic, lp(dp(150), dp(150)).apply { gravity = Gravity.CENTER })
        status = text("Mikrofonni bosing va gapiring", 15f, dim).apply { gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), dp(8)) }; root.addView(status, lp(MATCH, WRAP))
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(14), dp(12)) }
        val input = EditText(this).apply { hint = "Yoki yozing…"; setTextColor(-1); setHintTextColor(dim); textSize = 16f; maxLines = 4; imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = round(0xFF1B1F3B.toInt(), dp(24).toFloat()); setPadding(dp(18), dp(12), dp(18), dp(12)) }
        fun send() { val s = input.text.toString().trim(); if (s.isNotEmpty()) { input.setText(""); byVoice = false; ask(s) } }
        input.setOnEditorActionListener { _, _, _ -> send(); true }
        bar.addView(input, lp(0, WRAP, 1f))
        bar.addView(text("➤", 20f).apply { gravity = Gravity.CENTER; contentDescription = "Yuborish"; background = ripple(round(0xFF5B4BFF.toInt(), 999f)); setOnClickListener { send() } }, lp(dp(48), dp(48)).apply { marginStart = dp(8) })
        root.addView(bar); setContentView(root)
        if (chat.isEmpty()) bubble(false, "Salom! Men Marko. Buyruq bering yoki savol soʻrang.") else chat.forEach { bubble(it.first, it.second) }
    }
    private fun bubble(me: Boolean, s: String) {
        list.addView(text(s, 16f).apply { setTextIsSelectable(true); setPadding(dp(16), dp(11), dp(16), dp(11)); maxWidth = resources.displayMetrics.widthPixels * 4 / 5
            background = round(if (me) 0xFF5B4BFF.toInt() else 0xFF1B1F3B.toInt(), dp(18).toFloat()) }, lp(WRAP, WRAP).apply { gravity = if (me) Gravity.END else Gravity.START; topMargin = dp(8) })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
    private fun add(me: Boolean, s: String, personal: Boolean = false) {
        val m = me to s; chat += m; if (personal) hidden += m; while (chat.size > 60) hidden -= chat.removeAt(0); bubble(me, s)
        store.chat = JSONArray().apply { chat.forEach { put(JSONArray().put(it.first).put(it.second).put(it in hidden)) } }.toString()
    }

    private fun listen() {
        speaker.stop()
        if (voice?.active == true) { voice?.stop(); mic.listening = false; status.text = "Mikrofonni bosing va gapiring"; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return }
        busy++; mic.listening = true; status.text = "Tinglayapman…"
        voice = Voice(this, Ai.speechLocale(store), this).also { it.start() }
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        val ok = g.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (r == 1) if (ok) listen() else status.text = "Mikrofonga ruxsat berilmadi. Yozib soʻrashingiz mumkin."
        if (r == 2 && ok) toast("Rahmat. Endi buyruqni takrorlang.")
        if (r == 3 && !ok) toast("Bildirishnoma ruxsatisiz eslatma koʻrinmaydi. Uni telefon sozlamalarida yoqing.")
    }
    override fun onLevel(level: Float) { mic.level = level }
    override fun onProblem(text: String) { mic.listening = false; status.text = text }
    override fun onHeard(variants: List<String>) { mic.listening = false; byVoice = true; ask(variants.firstOrNull { Commands.parseAll(it).isNotEmpty() } ?: variants[0]) }

    private fun ask(q: String) {
        speaker.stop(); voice?.stop(); mic.listening = false; val my = ++busy
        val w = Commands.words(q)
        if (w.isNotEmpty() && Commands.dropName(w).all { it == "salom" }) { add(true, q); reply(Reply("Salom! Eshitaman.")); return }
        val cmds = Commands.parseAll(q); add(true, q, cmds.any { it.personal })
        cmds.let { c -> if (c.isNotEmpty()) { status.text = "Bajaryapman…"; runAll(c, my); return } }
        if (!Ai.ready(store)) { reply(Reply("Bu savol uchun sunʼiy intellekt kerak. Sozlamalar → AI tanlash boʻlimida API kalitni kiriting. Budilnik, qoʻngʻiroq, ilova ochish kabi buyruqlar kalitsiz ishlaydi.")); return }
        status.text = "Oʻylayapman…"
        val h = chat.filter { it !in hidden || store.opt("aiNotes") == "1" }
        Net.run({ Ai.chat(store, h) }) { r ->
            if (my != busy) return@run
            r.onSuccess { t ->
                val c = Regex("(?m)^\\W*BUYRUQ:\\s*(.+)$").findAll(t).take(4).mapNotNull { Commands.parse(it.groupValues[1].trim()) }.toList().sortedBy { it.leaves }
                if (c.isNotEmpty()) runAll(c, my)
                else if (t.contains("BUYRUQ:")) reply(Reply("Bu amalni bajara olmayman."))
                else reply(Reply(t.replace(Regex("[*#`]"), "")))
            }.onFailure { status.text = Net.explain(it); bubble(false, Net.explain(it)) }
        }
    }
    /** Buyruqlarni ketma-ket bajaradi va javoblarni bittaga yigʻadi. */
    private fun runAll(c: List<Cmd>, my: Int, sofar: List<Reply> = emptyList(), personal: Boolean = c.any { it.personal }) {
        if (my != busy) return
        if (c.isEmpty()) { reply(Reply(sofar.joinToString("\n") { it.text }, sofar.any { it.leave }, sofar.any { it.needContacts }, sofar.any { it.needNotify }), personal); return }
        Actions.run(this, store, c[0]) { runAll(c.drop(1), my, sofar + it, personal) }
    }
    private fun reply(r: Reply, personal: Boolean = false) {
        add(false, r.text, personal); status.text = "Mikrofonni bosing va gapiring"
        if (r.needContacts) requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 2)
        else if (r.needNotify && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 3)
        val my = busy
        speaker.say(r.text) { if (my == busy && byVoice && !r.leave && !r.needContacts && visible && store.opt("loop") == "1") listen() }
    }

    override fun onResume() {
        super.onResume(); visible = true; WakeService.sync(this); Notes.sync(this)
        if (store.chat == "[]" && chat.isNotEmpty()) { chat.clear(); list.removeAllViews(); bubble(false, "Suhbat tozalandi. Yangi savol bering.") }
        if (listenOnResume) { listenOnResume = false; listen() }
    }
    override fun onPause() { visible = false; voice?.stop(); mic.listening = false; super.onPause() }
    override fun onDestroy() { busy++; speaker.release(); super.onDestroy() }
}

/** Tezkor sozlamalar panelidagi tugma. */
class AssistTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } }
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val i = Intent(this, AssistActivity::class.java).putExtra("tingla", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)) else startActivityAndCollapse(i)
    }
}
