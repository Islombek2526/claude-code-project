package uz.ovozliqulf

import android.app.*
import android.content.*
import android.graphics.Bitmap
import android.os.*
import android.view.*
import android.widget.*
import java.io.*
import java.net.*

/** Ilovani boshidan oxirigacha oʻzi bosib chiqadigan sinov (tashqi kutubxonasiz). Tarmoq soxta. */
class Drive : Instrumentation() {
    private val log = StringBuilder(); private var fails = 0
    private var top: Activity? = null
    private val sent = ArrayList<String>()
    override fun onCreate(b: Bundle?) { super.onCreate(b); only = b?.getString("faqat"); start() }
    private var only: String? = null
    private fun ok(name: String, v: Boolean) { if (!v) fails++; val l = (if (v) "OK   " else "XATO ") + name; log.append(l).append('\n'); sendStatus(0, Bundle().apply { putString("s", l) }) }
    private fun wait(name: String, ms: Long = 15000, f: () -> Boolean) { val e = SystemClock.uptimeMillis() + ms; var r = false
        while (SystemClock.uptimeMillis() < e) { r = ui(f); if (r) break; Thread.sleep(100) }; ok(name, r) }
    private fun <T> ui(f: () -> T): T { var r: Result<T>? = null; runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun views(v: View = top!!.window.decorView): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun has(s: String) = top != null && views().any { it is TextView && it.isShown && it.text.contains(s) }
    private fun tap(s: String) { wait("bor: $s") { has(s) }; ui { var v: View? = views().first { it is TextView && it.isShown && it.text.contains(s) }; while (v != null && !v.hasOnClickListeners()) v = v.parent as? View; v?.performClick() } }
    private fun pin(p: String, enter: Boolean = false) = ui { val a = views(); (p.map { it.toString() } + if (enter) listOf("Tasdiqlash") else emptyList()).forEach { k -> a.first { it.contentDescription == k }.performClick() } }
    private fun key(k: Int) { val t = SystemClock.uptimeMillis(); for (a in 0..1) uiAutomation.injectInputEvent(KeyEvent(t, t, a, k, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD), true) }
    private fun shot(n: String) { Thread.sleep(700); uiAutomation.takeScreenshot()?.let { b -> File(targetContext.filesDir, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
    private fun lock() { val t0 = SystemClock.uptimeMillis(); key(KeyEvent.KEYCODE_SLEEP); wait("qulflandi", 45000) { Store(targetContext).locked }; ok("kechikish ${SystemClock.uptimeMillis() - t0} ms", true); key(KeyEvent.KEYCODE_WAKEUP); wait("qulf ekrani") { LockActivity.resumed && top is LockActivity } }
    private fun say(q: String) { ui { views().first { it is EditText }.let { (it as EditText).setText(q) }; views().first { it.contentDescription == "Yuborish" }.performClick() } }
    private fun draw(v: View, vararg n: Int) = ui { val t = SystemClock.uptimeMillis()
        fun e(a: Int, i: Int) = v.dispatchTouchEvent(MotionEvent.obtain(t, t, a, v.width * (1 + 2 * (i % 3)) / 6f, v.height * (1 + 2 * (i / 3)) / 6f, 0))
        e(0, n[0]); n.drop(1).forEach { e(2, it) }; e(1, n.last()) }

    private fun fake(u: String, body: String): Pair<Int, String> = when {
        u.contains("/models") && !u.contains("generateContent") -> if (body == "Bearer yomon") 401 to """{"error":{"message":"bad"}}""" else 200 to """{"data":[{"id":"qwen-plus"},{"id":"qwen3.5-plus"},{"id":"qwen-tts"}]}"""
        u.contains("chat/completions") -> 200 to """{"choices":[{"message":{"content":"${if (body.contains("ikkita ish")) "BUYRUQ: ovozni pasaytir\\nBUYRUQ: eslab qol: AI yozgan qayd" else if (body.contains("yoritib")) "BUYRUQ: ovozni balandlat" else "Toshkent — poytaxt."}"}}]}"""
        u.contains("cbu.uz") -> 200 to """[{"Ccy":"USD","Rate":"12050.55","Nominal":"1","Date":"30.12.2026"},{"Ccy":"EUR","Rate":"14000.00","Nominal":"1","Date":"30.12.2026"},{"Ccy":"RUB","Rate":"150.10","Nominal":"1","Date":"30.12.2026"}]"""
        u.contains("geocoding") -> 200 to """{"results":[{"latitude":41.3,"longitude":69.2}]}"""
        u.contains("forecast") -> 200 to """{"current":{"temperature_2m":4.6,"weather_code":3,"wind_speed_10m":7.1},"daily":{"weather_code":[3,71],"temperature_2m_max":[8,2],"temperature_2m_min":[-1,-5]}}"""
        u.contains("stt.speech") -> 200 to """{"RecognitionStatus":"Success","NBest":[{"Display":"Salom telefonim ochil."}]}"""
        else -> 404 to "{}"
    }
    private fun mock() = URL.setURLStreamHandlerFactory { p -> if (p != "https") null else object : URLStreamHandler() {
        override fun getDefaultPort() = 443
        override fun openConnection(u: URL): URLConnection = object : HttpURLConnection(u) {
            val out = ByteArrayOutputStream(); var auth = ""
            val r by lazy { val b = out.toString("UTF-8"); sent += "$u $b"; fake(u.toString(), b.ifEmpty { auth }) }
            override fun setRequestProperty(k: String, v: String) { if (k == "Authorization") auth = v }
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
            override fun getOutputStream() = out
            override fun getResponseCode() = r.first
            override fun getInputStream() = ByteArrayInputStream(r.second.toByteArray())
            override fun getErrorStream() = ByteArrayInputStream(r.second.toByteArray())
        } } }

    override fun onStart() {
        try { if (only == "surat") looks() else if (only == "marko") marko() else if (only == "yangi") fresh() else go() } catch (e: Throwable) { fails++; log.append("XATO ").append(android.util.Log.getStackTraceString(e)) }
        finish(if (fails == 0) -1 else 0, Bundle().apply { putString("stream", "\n$log\nXATOLAR: $fails\n") })
    }
    override fun callActivityOnResume(a: Activity?) { top = a; super.callActivityOnResume(a) }
    private fun open(c: Class<*>) = targetContext.startActivity(Intent(targetContext, c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** -e faqat surat : qulf ekranlarini tinch holatda suratga oladi */
    private fun looks() {
        val c = targetContext; c.getSharedPreferences("qulf", 0).edit().clear().commit(); val s = Store(c)
        s.setPin("2580"); s.setPattern("0,1,2,5,8"); s.setVoice(listOf("salom telefonim ochil"), "Salomlashuv"); s.setRecovery("Savol?", "javob"); s.enabled = true
        open(MainActivity::class.java); wait("sozlamalar") { LockService.instance != null }
        for ((m, t) in listOf(Method.PIN to 0, Method.PATTERN to 4, Method.VOICE to 1)) {
            s.method = m; s.theme = t; s.clock = t % 4; lock()
            wait("qalqon olindi") { LockService.instance?.shielded == false && LockActivity.resumed }
            Thread.sleep(6000); ok("qalqon yoʻq", ui { !LockService.instance!!.shielded && LockActivity.resumed }); shot("s_$m")
            ui { s.locked = false; LockService.instance!!.unlocked(); top!!.finish() }; wait("yopildi") { !LockActivity.resumed }
        }
        ui { s.enabled = false; LockService.stop(c) }
    }

    /** -e faqat marko : yozib olingan ovozlar bilan oʻrgatish va tanish */
    private fun marko() {
        val c = targetContext; c.getSharedPreferences("qulf", 0).edit().clear().putString("opt_speak", "0").commit(); val s = Store(c)
        fun pcm(n: String) = context.assets.open("$n.f32").use { it.readBytes() }.let { b -> val f = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); FloatArray(f.remaining()) { f.get(it) } }
        val ear = WakeModel.Ear(c); val t = (0..1).map { ear.sounds(pcm("a$it")) }; ear.close(); log.append("$t\n"); ok("namunalar", t.any(WakeModel::usable))
        WakeModel.save(c, t.filter(WakeModel::usable))
        val k = WakeModel.Spotter(c); fun hit(n: String): Boolean { var h = false; (FloatArray(8000) + pcm(n) + FloatArray(12000)).toList().chunked(1600).forEach { if (k.feed(it.toFloatArray())) h = true }; return h }
        ok("tanidi", hit("a1")); ok("tanidi (boshqa ohang)", hit("a5")); ok("oddiy gap", !hit("n1")); k.close()
        s.setOpt("wake", "1"); open(AssistActivity::class.java); wait("xizmat yondi", 30000) { WakeService.instance != null }
        open(MainActivity::class.java); wait("sozlamalar") { has("SMART LOCK") }; tap("Chaqirish usullari"); wait("sahifa") { has("Yoqilgan. Oʻchirish") }; shot("chaqirish")
        s.enabled = true; s.locked = true; ui { WakeService.instance!!.heard() }; Thread.sleep(3000); ok("qulfda ochilmadi", top is MainActivity)
        s.enabled = false; s.locked = false; ui { WakeService.instance!!.heard() }; wait("chaqiruv yordamchini ochdi", 30000) { top is AssistActivity }
        Thread.sleep(2000); shot("chaqirildi"); s.setOpt("wake", "0"); ui { WakeService.sync(c) }; wait("oʻchdi") { WakeService.instance == null }
        open(MainActivity::class.java); wait("qaytdi") { top is MainActivity }; Thread.sleep(500); ui { top!!.finish() }
    }

    /** -e faqat yangi : eslatma, qayd, hisob, valyuta, xabar */
    private fun fresh() {
        mock(); val c = targetContext; c.getSharedPreferences("qulf", 0).edit().clear().putString("opt_speak", "0").commit(); val s = Store(c); val nm = c.getSystemService(NotificationManager::class.java)
        open(AssistActivity::class.java); wait("bosh sahifa") { has("Salom! Men Marko") }
        say("Ertaga soat 7:30 da doʻxtirga borishni eslat"); wait("eslatma") { has("ertaga soat 07:30 da eslataman: Doʻxtirga borish.") }
        say("Eslab qol: mashina kaliti stol tortmasida"); wait("qayd") { has("Yozib qoʻydim: Mashina kaliti") }
        say("100 dollar necha soʻm"); wait("valyuta") { has("1 205 055 soʻm. Markaziy bankning 30.12.2026 kursi.") }
        say("yigirma beshni toʻrtga koʻpaytir"); wait("hisob") { has("Javob: 100.") }
        say("Xayrli tong"); wait("xulosa") { has("Bugunga eslatma yoʻq") && has("Toshkent: hozir") }; shot("yangi1")
        say("Telefonni qulfla"); wait("qulfsiz javob") { has("Smart Lock oʻchirilgan") }
        say("Tebranish rejimini yoq"); wait("tebranish") { has("tebranish rejimiga") && c.getSystemService(android.media.AudioManager::class.java).ringerMode == 1 }; say("Tebranish rejimini oʻchir"); wait("ovoz qaytdi") { has("ovozi yoqildi") }
        s.setKey("qwen", "sk-1"); s.setOpt("model_qwen", "qwen-plus"); say("menga ikkita ish qilib ber"); wait("AI ikki buyrugʻi") { has("Ovoz pasaytirildi.\nYozib qoʻydim: AI yozgan qayd.") }
        ok("qayd AI ga ketmadi", sent.any { it.contains("ikkita ish") } && sent.none { it.contains("tortmasida") || it.contains("doʻxtir") }); s.setOpt("aiNotes", "1"); say("kalitim qayerda edi"); wait("AI xotirasi") { sent.any { it.contains("qaydlari") && it.contains("- Mashina kaliti") } }
        // Haqiqiy budilnik orqali: vaqti kelganda bildirishnoma
        say("5 soniyadan keyin choyni eslat"); wait("qisqa eslatma") { has("da eslataman: Choy") }
        wait("bildirishnoma chiqdi", 60000) { nm.activeNotifications.any { it.notification.extras.getString("android.text") == "Choy" } }
        ok("roʻyxatdan chiqdi", Notes.reminders(s).size == 1); nm.activeNotifications.first { it.notification.extras.getString("android.text") == "Choy" }.notification.actions[0].actionIntent.send()
        wait("10 daqiqaga surildi", 30000) { Notes.reminders(s).size == 2 && nm.activeNotifications.none { it.notification.extras.getString("android.text") == "Choy" } }
        ok("budilnik tizimda", android.os.ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand("dumpsys alarm")).bufferedReader().readText().contains("*walarm*:eslat"))
        open(MainActivity::class.java); tap("Eslatma va qaydlar"); wait("sahifa") { has("ertaga soat 07:30") && has("Mashina kaliti") && has("AI XOTIRASI") }; shot("yangi2")
        Notes.all(s).forEach { Notes.remove(c, it.id) }; ok("tozalandi", Notes.all(s).isEmpty()); ui { top!!.finish() }
    }

    private fun go() {
        mock(); val c = targetContext; val s = Store(c); s.setOpt("speak", "0")
        c.getSharedPreferences("qulf", 0).edit().clear().putString("opt_speak", "0").commit()
        // Yordamchi
        open(AssistActivity::class.java); wait("bosh sahifa") { has("Salom! Men Marko") }
        say("Telefonimda qancha xotira qoldi?"); wait("xotira") { has("boʻsh joy qoldi") }
        say("Ertaga Samarqandda ob-havo qanday"); wait("ob-havo") { has("Samarqand: ertaga qor, kunduzi 2") }
        say("O'zbekiston poytaxti qayer?"); wait("kalitsiz AI") { has("API kalitni kiriting") }
        ok("kalit shifri", run { s.setKey("qwen", "sk-1"); s.key("qwen") == "sk-1" && !c.getSharedPreferences("qulf", 0).all.values.any { it.toString().contains("sk-1") } })
        val all = Ai.models(Ai.url(s, Ai.get("qwen")), "sk-1"); s.setOpt("model_qwen", Ai.pickModel(Ai.get("qwen"), all)!!)
        ok("model tanlash: $all", s.opt("model_qwen").endsWith("plus") && "qwen-tts" !in all)
        ok("yomon kalit", Net.explain(runCatching { Ai.models(Ai.url(s, Ai.get("qwen")), "yomon") }.exceptionOrNull()!!).contains("kalit qabul"))
        say("O'zbekiston poytaxti qayer?"); wait("AI javobi") { has("Toshkent — poytaxt.") }
        say("musiqani yoritib yubor"); wait("AI buyrugʻi") { has("Ovoz balandlatildi") }
        shot("suhbat")
        s.setKey("azure", "k"); s.setOpt("region", "westeurope"); ok("Azure STT", Ai.transcribe(s, "azure", ByteArray(50), "uz-UZ") == listOf("Salom telefonim ochil."))
        // Sozlash
        open(MainActivity::class.java); wait("sozlamalar") { has("SMART LOCK") }
        tap("Ovoz AI".let { "AI tanlash" }); wait("AI sahifasi") { has("DeepSeek") }; shot("ai"); tap("‹ Orqaga"); wait("orqaga") { has("SMART LOCK") }
        tap("Chaqirish usullari"); wait("chaqirish") { has("Standart yordamchi") }; tap("‹ Orqaga"); wait("orqaga") { has("SMART LOCK") }
        ui { (views().first { it is Switch } as Switch).isChecked = true }
        wait("PIN sahifasi") { has("Yangi PIN-kod") }; pin("2580", true); wait("takror") { has("takrorlang") }; pin("2580", true)
        wait("ovoz sahifasi") { has("Ovozli parol") }; shot("ovoz"); tap("Hozircha oʻtkazib")
        wait("tiklash") { has("Tiklash savoli") }; ui { (views().filter { it is EditText }[1] as EditText).setText("Karima opa") }; tap("Saqlash")
        wait("kod") { has("Tiklash kodi") }; tap("Yozib oldim"); wait("yoqildi") { has("Qulf yoqilgan") }
        ok("xizmat", LockService.instance != null)
        s.setVoice(listOf("Salom telefonim ochil"), ""); ok("ovoz mos", s.checkVoice(listOf("салом телефоним очил"))); ok("ovoz mos emas", !s.checkVoice(listOf("salom dunyo")))
        // PIN bilan
        s.method = Method.PIN; lock(); shot("pin"); pin("1111"); wait("notoʻgʻri PIN") { has("notoʻgʻri") }; ok("yopiq qoldi", s.locked)
        key(KeyEvent.KEYCODE_HOME); Thread.sleep(2500); wait("Home dan keyin qaytdi") { LockActivity.resumed && s.locked }
        open(AssistActivity::class.java); Thread.sleep(2500); wait("boshqa oyna ocholmadi") { LockActivity.resumed && s.locked && top is LockActivity }
        pin("2580"); wait("PIN ochdi") { !s.locked && !LockActivity.resumed }
        // Grafik kalit
        s.setPattern("0,1,2,5,8"); s.method = Method.PATTERN; s.theme = 4; s.clock = 3; lock()
        val p = ui { views().first { it is PatternView } }; draw(p, 0, 3, 6, 7); wait("notoʻgʻri kalit") { has("kalit notoʻgʻri") }; Thread.sleep(900); shot("kalit")
        draw(p, 0, 2, 8); wait("kalit ochdi") { !s.locked && !LockActivity.resumed }
        // Ovoz ekrani, tiklash, 5 xato
        s.method = Method.VOICE; s.theme = 0; s.clock = 0; lock(); wait("ovoz ekrani") { has("Mikrofonni bosing") }; shot("qulf_ovoz")
        ui { (top as LockActivity).onHeard(listOf("salom telefonim ochil")) }; wait("ovoz ochdi") { !s.locked && !LockActivity.resumed }
        s.method = Method.PIN; lock(); repeat(5) { n -> pin("0000"); wait("xato ${n + 1} hisoblandi", 30000) { c.getSharedPreferences("qulf", 0).getInt("fails", 0) == n + 1 } }; wait("vaqtincha blok") { has("soniya kuting") }; pin("2580"); Thread.sleep(500); ok("blokda ochilmadi", s.locked)
        s.succeeded(); tap("Unutdingizmi?"); wait("savol") { has("oʻqituvchingiz") }; ui { (views().first { it is EditText } as EditText).setText("karima OPA") }; tap("Tasdiqlash")
        wait("tiklandi, yangi PIN") { !s.locked && has("Yangi PIN-kod") }
        ui { s.enabled = false; LockService.stop(c) }; ui { (top as MainActivity).setContentView(FrameLayout(top!!)) }
    }
}
