package uz.ovozliqulf

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {
    private val accent = 0xFF8C7CFF.toInt(); private val dim = 0xFFA9ADC8.toInt()
    private lateinit var store: Store
    private var back: (() -> Unit)? = null
    private var wizard = false
    private var voice: Voice? = null
    /** Tashqi oynadan (ruxsatlar) qaytganda joriy sahifani yangilash */
    private var refresh: (() -> Unit)? = null

    override fun onCreate(b: Bundle?) { super.onCreate(b); store = Store(this); start() }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); start() }
    private fun start() {
        if (store.mustResetPin) pinPage { toast("Yangi PIN-kod saqlandi"); home() } else home()
    }
    override fun onResume() { super.onResume(); refresh?.invoke(); if (store.enabled && LockService.instance == null) runCatching { LockService.start(this) } }
    override fun onPause() { voice?.stop(); super.onPause() }
    private var wakeLeave: (() -> Unit)? = null
    override fun onDestroy() { wakeLeave?.invoke(); super.onDestroy() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { back?.invoke() ?: super.onBackPressed() }

    // --- Sahifa qismlari ---
    private fun page(title: String, sub: String = "", onBack: (() -> Unit)?, body: LinearLayout.() -> Unit) {
        voice?.stop(); voice = null; refresh = null; back = onBack
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(32)) }
        if (onBack != null) col.addView(text("‹ Orqaga", 16f, accent).apply { gravity = Gravity.CENTER_VERTICAL; setOnClickListener { onBack() } }, lp(WRAP, dp(48)))
        col.addView(text(title, 28f, bold = true))
        if (sub.isNotEmpty()) col.addView(text(sub, 15f, dim).apply { setPadding(0, dp(6), 0, 0); setLineSpacing(0f, 1.15f) })
        col.body()
        setContentView(ScrollView(this).apply { isFillViewport = true; fitsSystemWindows = true; setBackgroundColor(getColor(R.color.bg)); addView(col) })
    }
    private fun gap(v: Int) = lp(MATCH, WRAP).apply { topMargin = dp(v) }
    private fun LinearLayout.header(s: String) = addView(text(s, 14f, accent, true), gap(26))
    private fun LinearLayout.row(title: String, sub: String, mark: String = "›", on: () -> Unit) {
        val r = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(13), dp(16), dp(13))
            background = ripple(round(0xFF1B1F3B.toInt(), dp(16).toFloat())); setOnClickListener { on() } }
        r.addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL
            addView(context.text(title, 16f, bold = true)); if (sub.isNotEmpty()) addView(context.text(sub, 13.5f, dim)) }, lp(0, WRAP, 1f))
        r.addView(context.text(mark, 18f, if (mark == "✓") 0xFF69F0AE.toInt() else dim), lp(WRAP, WRAP).apply { marginStart = dp(12) })
        addView(r, gap(8))
    }
    private fun LinearLayout.button(s: String, on: () -> Unit) = context.text(s, 16f, -1, true).also { b ->
        b.gravity = Gravity.CENTER; b.background = ripple(round(0xFF5B4BFF.toInt(), dp(26).toFloat())); b.setOnClickListener { on() }
        addView(b, lp(MATCH, dp(52)).apply { topMargin = dp(18) })
    }
    private fun LinearLayout.field(hint: String, value: String = "") = EditText(context).also {
        it.hint = hint; it.setText(value); it.setTextColor(-1); it.setHintTextColor(dim); it.textSize = 16f
        it.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        it.background = round(0xFF1B1F3B.toInt(), dp(14).toFloat()); it.setPadding(dp(16), dp(14), dp(16), dp(14)); addView(it, gap(12))
    }

    // --- Bosh sahifa ---
    private fun overlayOk() = Settings.canDrawOverlays(this)
    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun home() {
        wizard = false
        page("Sozlamalar", "Marko: oʻzbekcha yordamchi va Smart Lock", ::finish) {
            header("YORDAMCHI")
            val p = Ai.get(store.provider)
            row("AI tanlash", if (Ai.ready(store)) "${p.name}: ${store.opt("model_" + p.id)}" else "API kalit kiritilmagan", if (Ai.ready(store)) "✓" else "›") { aiPage() }
            row("Ovoz", "Nutqni tanish, erkak yoki ayol ovozi, tezlik") { voiceSettings() }
            row("Suhbat tili", Ai.langs.first { it.first == store.opt("lang", "uz") }.second) {
                pick("Suhbat tili", Ai.langs.map { it.second }, Ai.langs.indexOfFirst { it.first == store.opt("lang", "uz") }) { store.setOpt("lang", Ai.langs[it].first); home() } }
            row("Eslatma va qaydlar", "${Notes.reminders(store).size} ta eslatma, ${Notes.notes(store).size} ta qayd") { notesPage() }
            row("Chaqirish usullari", "Standart yordamchi, tezkor tugma, uzluksiz suhbat") { summonPage() }
            row("Ob-havo shahri", store.opt("city", "Toshkent")) { askText("Shahar nomi", store.opt("city", "Toshkent")) { store.setOpt("city", it); home() } }
            row("Suhbat tarixini tozalash", "Faqat shu telefonda saqlanadi") { store.chat = "[]"; toast("Tozalandi") }

            header("SMART LOCK")
            val on = store.enabled && overlayOk()
            val card = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(20), dp(18), dp(20))
                background = round(if (on) 0xFF3D2FD6.toInt() else 0xFF262B4F.toInt(), dp(22).toFloat()) }
            card.addView(text(if (on) "Qulf yoqilgan\nEkran oʻchganda qulflanadi" else "Qulf oʻchirilgan\nYoqish uchun oʻngdagi tugmani bosing", 16f), lp(0, WRAP, 1f))
            card.addView(Switch(context).apply { isChecked = on; contentDescription = "Qulfni yoqish"
                setOnCheckedChangeListener { _, v -> if (v) { wizard = true; next() } else confirm(::home) { store.enabled = false; store.locked = false; LockService.stop(context); home() } } })
            addView(card, gap(18))

            header("OCHISH USULLARI")
            row("Ovozli parol", if (store.hasVoice) "Saqlangan. Oʻzgartirish uchun bosing" else "Yozib olinmagan", if (store.hasVoice) "✓" else "›") { confirm(::home) { voicePage(::home) } }
            row("PIN-kod", if (store.hasPin) "Oʻrnatilgan" else "Zaxira usul sifatida zarur", if (store.hasPin) "✓" else "›") { confirm(::home) { pinPage(::home) } }
            row("Grafik kalit", if (store.hasPattern) "Oʻrnatilgan" else "Kamida 4 ta nuqtani birlashtiring", if (store.hasPattern) "✓" else "›") { confirm(::home) { patternPage() } }
            row("Barmoq izi", when { fingerReady(this@MainActivity) -> "Telefondagi barmoq izlari ishlatiladi"
                else -> "Avval telefon sozlamalarida barmoq izini qoʻshing" }, if (fingerReady(this@MainActivity)) "✓" else "›") {
                if (fingerReady(this@MainActivity)) toast("Barmoq izi tayyor. Qulf ekranida tanlang.") else open(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
            row("Asosiy usul", store.method.title + " birinchi koʻrsatiladi") { pick("Asosiy ochish usuli", Method.entries.map { it.title }, store.method.ordinal) { store.method = Method.entries[it]; home() } }
            row("Tiklash savoli", if (store.hasRecovery) "Sozlangan" else "Parolni unutsangiz kerak boʻladi", if (store.hasRecovery) "✓" else "›") { confirm(::home) { recoveryPage(::home) } }

            header("KOʻRINISH")
            row("Mavzu va fon rasmi", if (store.theme == Themes.PHOTO) "Galereyadagi rasm" else Themes.get(store.theme).name) { themes() }
            row("Soat uslubi", Themes.clocks[store.clock]) { pick("Soat uslubi", Themes.clocks, store.clock) { store.clock = it; home() } }
            row("PIN tugmalari", Themes.keys[store.keys]) { pick("PIN tugmalari", Themes.keys, store.keys) { store.keys = it; home() } }
            row("Ilova belgisi", "Belgini boshqa ilovaga oʻxshatish") { icons() }
            row("Qulf ekranini koʻrish", "Haqiqiy qulfsiz sinab koʻring") {
                if (store.hasPin) startActivity(Intent(context, PreviewActivity::class.java)) else toast("Avval PIN-kod oʻrnating") }

            header("TELEFON")
            row("Ruxsatlar", if (overlayOk() && granted(Manifest.permission.RECORD_AUDIO)) "Hammasi joyida" else "Eʼtibor kerak") { permissions(::home) }
        }
        refresh = { if (store.enabled && !overlayOk()) toast("Ustidan koʻrsatish ruxsati oʻchirilgan: qulf ishlamaydi") }
    }

    /** Birinchi sozlash: yetishmayotgan keyingi qadamga olib boradi. */
    private fun next() {
        when {
            !store.hasPin -> pinPage(::next)
            !store.hasVoice && !skipVoice -> voicePage(::next)
            !store.hasRecovery -> recoveryPage(::next)
            !overlayOk() -> permissions(::next)
            else -> {
                store.enabled = true; store.locked = false; LockService.start(this)
                toast("Tayyor! Ekranni oʻchirib yoqing va sinab koʻring."); home()
            }
        }
    }
    private var skipVoice = false

    /** Xavfsizlikka oid oʻzgarishdan oldin joriy PIN-kodni soʻraydi. */
    private fun confirm(cancel: () -> Unit, then: () -> Unit) {
        if (!store.hasPin) { then(); return }
        page("PIN-kodni tasdiqlang", "Davom etish uchun joriy PIN-kodni kiriting", cancel) {
            val msg = text("", 15f, 0xFFFF8A80.toInt()).apply { gravity = Gravity.CENTER }
            addView(msg, gap(16))
            addView(PinPad(context, accent, 0, store.pinLength) {
                val w = store.waitSeconds()
                if (w > 0) msg.text = "Juda koʻp xato. $w soniya kuting."
                else if (store.checkPin(it)) { store.succeeded(); then() } else { store.failed(); msg.text = "PIN-kod notoʻgʻri" }
            }, gap(4))
        }
    }

    private fun pinPage(done: () -> Unit) {
        var firstPin = ""
        fun show(error: String): Unit = page(if (firstPin.isEmpty()) "Yangi PIN-kod" else "PIN-kodni takrorlang",
            if (firstPin.isEmpty()) "4–8 ta raqam kiriting va ✓ ni bosing. Internet yoʻq paytda ham telefon shu kod bilan ochiladi." else "Xuddi shu raqamlarni yana kiriting", ::home) {
            addView(text(error, 15f, 0xFFFF8A80.toInt()).apply { gravity = Gravity.CENTER }, gap(12))
            addView(PinPad(context, accent, 0, 0) {
                when {
                    firstPin.isEmpty() -> if (it.length < 4) show("Kamida 4 ta raqam kerak") else { firstPin = it; show("") }
                    it == firstPin -> { store.setPin(it); done() }
                    else -> { firstPin = ""; show("Kodlar mos kelmadi. Boshidan kiriting.") }
                }
            })
        }
        show("")
    }
    private fun patternPage() {
        var firstP = ""
        fun show(error: String): Unit = page(if (firstP.isEmpty()) "Grafik kalit chizing" else "Kalitni takrorlang", "Kamida 4 ta nuqtani birlashtiring", ::home) {
            addView(text(error, 15f, 0xFFFF8A80.toInt()).apply { gravity = Gravity.CENTER }, gap(12))
            addView(PatternView(context, accent) {
                when {
                    firstP.isEmpty() -> if (it.split(",").size < 4) show("Kamida 4 ta nuqta kerak") else { firstP = it; show("") }
                    it == firstP -> { store.setPattern(it); toast("Grafik kalit saqlandi"); home() }
                    else -> { firstP = ""; show("Kalitlar mos kelmadi. Boshidan chizing.") }
                }
            }, lp(dp(300), dp(300)).apply { gravity = Gravity.CENTER; topMargin = dp(12) })
        }
        show("")
    }

    // --- Ovozli parolni yozish: ikki marta aytiladi ---
    private fun voicePage(done: () -> Unit) {
        var heard = emptyList<String>()
        page("Ovozli parol", "Oʻzbekcha 2–4 soʻzli ibora tanlang, masalan: “salom telefonim ochil”. Mikrofonni bosib ayting, keyin yana bir marta takrorlang.", ::home) {
            val mic = MicView(context, accent); val msg = text("1-qadam: mikrofonni bosing va ayting", 17f).apply { gravity = Gravity.CENTER; minLines = 3 }
            addView(mic, lp(dp(210), dp(210)).apply { gravity = Gravity.CENTER }); addView(msg, gap(0))
            val note = field("Eslatma (qulf ekranida koʻrinadi, ixtiyoriy)", store.hint)
            lateinit var save: View
            var ready = emptyList<String>()
            val v = Voice(context, cb = object : Voice.Callback {
                override fun onLevel(level: Float) { mic.level = level }
                override fun onProblem(text: String) { mic.listening = false; msg.text = text }
                override fun onHeard(variants: List<String>) {
                    mic.listening = false; val s = variants[0]
                    if (heard.isEmpty() || ready.isNotEmpty()) {
                        ready = emptyList(); save.visibility = View.GONE
                        if (!UzText.longEnough(s)) { heard = emptyList(); msg.text = "“$s” juda qisqa. Uzunroq ibora ayting."; return }
                        heard = variants; msg.text = "Eshitildi: “$s”\n2-qadam: yana bir marta ayting"
                    } else {
                        val same = variants.firstOrNull { b -> heard.any { UzText.matches(it, b) } }
                        if (same == null) { msg.text = "Mos kelmadi: “$s”\n1-qadamdan qayta boshlang"; heard = emptyList(); return }
                        ready = listOf(heard.first { UzText.matches(it, same) }, same)
                        msg.text = "Ajoyib! Parolingiz: “$same”\nSaqlash tugmasini bosing"; save.visibility = View.VISIBLE
                    }
                }
            })
            voice = v
            mic.setOnClickListener {
                if (!granted(Manifest.permission.RECORD_AUDIO)) askMic()
                else if (v.active) { v.stop(); mic.listening = false } else { mic.listening = true; msg.text = "Tinglayapman… gapiring"; v.start() }
            }
            refresh = { mic.listening = false }
            save = button("Saqlash") {
                if (ready.any { note.text.isNotBlank() && UzText.normalize(note.text.toString()).contains(UzText.normalize(it)) }) { toast("Eslatmaga parolning oʻzini yozmang"); return@button }
                store.setVoice(ready, note.text.toString().trim()); store.method = Method.VOICE; toast("Ovozli parol saqlandi"); done()
            }.apply { visibility = View.GONE }
            if (wizard) addView(text("Hozircha oʻtkazib yuborish", 15f, dim).apply { gravity = Gravity.CENTER; setOnClickListener { skipVoice = true; done() } }, lp(MATCH, dp(48)))
            addView(text("Ovoz tanlangan nutq xizmati (Google, Azure yoki Gemini) orqali matnga aylantiriladi va internet kerak boʻladi. Ibora tekshiriladi, ovoz egasi emas: parolni boshqalar eshitmasin.", 13f, dim), gap(14))
        }
    }
    private fun askMic() {
        if (store.askedMic && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) appInfo()
        else { store.askedMic = true; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1) }
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { refresh?.invoke() }

    private fun recoveryPage(done: () -> Unit) {
        page("Tiklash savoli", "Parolni unutsangiz, shu savolga javob berib telefonni ochasiz. Boshqalar topa olmaydigan javob tanlang.", ::home) {
            val qs = listOf("Birinchi oʻqituvchingizning ismi?", "Bolalikdagi laqabingiz?", "Birinchi uy hayvoningizning nomi?", "Eng sevimli kitobingiz?", "Oʻz savolim…")
            val q = field("Savol", store.question.ifEmpty { qs[0] })
            addView(text("Boshqa savol tanlash ›", 15f, accent).apply { gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { pick("Savol tanlang", qs, -1) { q.setText(if (it == qs.lastIndex) "" else qs[it]); if (it == qs.lastIndex) q.requestFocus() } } }, lp(MATCH, dp(48)))
            val a = field("Javob")
            button("Saqlash") {
                if (q.text.isBlank()) toast("Savolni yozing") else if (a.text.trim().length < 3) toast("Javob kamida 3 ta harfdan iborat boʻlsin")
                else codePage(store.setRecovery(q.text.toString().trim(), a.text.toString()), done)
            }
        }
    }
    private fun codePage(code: String, done: () -> Unit) = page("Tiklash kodi", "Bu kodni qogʻozga yozib, xavfsiz joyda saqlang. U faqat bir marta koʻrsatiladi va javob oʻrniga ishlaydi.", null) {
        addView(text(code, 26f, accent, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(28), 0, dp(28)); background = round(0xFF1B1F3B.toInt(), dp(16).toFloat()) }, gap(24))
        button("Nusxa olish") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Tiklash kodi", code)); toast("Nusxa olindi") }
        button("Yozib oldim, davom etish") { done() }
        back = { toast("Avval kodni yozib oling") }
    }

    // --- Ruxsatlar ---
    private fun permissions(done: () -> Unit) {
        page("Ruxsatlar", "Qulf toʻgʻri ishlashi uchun quyidagilarni yoqing.", ::home) {
            fun m(ok: Boolean) = if (ok) "✓" else "›"
            row("Boshqa ilovalar ustidan koʻrsatish", "Majburiy: qulf ekrani shu orqali chiqadi", m(overlayOk())) {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            row("Mikrofon", "Ovozli parol uchun", m(granted(Manifest.permission.RECORD_AUDIO))) { if (!granted(Manifest.permission.RECORD_AUDIO)) askMic() }
            if (Build.VERSION.SDK_INT >= 33) row("Bildirishnomalar", "Qulf holatini koʻrsatish uchun", m(granted(Manifest.permission.POST_NOTIFICATIONS))) {
                if (!granted(Manifest.permission.POST_NOTIFICATIONS)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) }
            row("Batareya cheklovi", "“Cheklanmagan” ni tanlang, aks holda tizim qulfni toʻxtatishi mumkin", m(getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName))) {
                open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            if (Build.MANUFACTURER.lowercase() in listOf("vivo", "iqoo")) row("iQOO / vivo: avtomatik ishga tushirish", "Marko ni yoqing, aks holda OriginOS qulfni fonda toʻxtatadi") {
                val list = listOf("com.vivo.permissionmanager/.activity.BgStartUpManagerActivity", "com.iqoo.secure/.ui.phoneoptimize.AddWhiteListActivity")
                if (list.none { runCatching { startActivity(Intent().setComponent(ComponentName.unflattenFromString(it))) }.isSuccess }) appInfo() }
            row("Ilova maʼlumotlari", "iQOO, vivo, Redmi: “Avtomatik ishga tushirish”, “Qulf ekranida koʻrsatish” va “Fonda qalqib chiquvchi oynalar” ni ham yoqing. Ruxsat kulrang boʻlsa: ⋮ → “Cheklangan sozlamalarga ruxsat berish”") { appInfo() }
            button(if (wizard) "Davom etish" else "Tayyor") { if (wizard && !overlayOk()) toast("Avval “ustidan koʻrsatish” ruxsatini yoqing") else done() }
        }
        refresh = { permissions(done) }
    }
    private fun open(i: Intent) { runCatching { startActivity(i) }.onFailure { appInfo() } }
    private fun appInfo() { runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }

    // --- Yordamchi sozlamalari ---
    private fun askText(title: String, value: String, secret: Boolean = false, on: (String) -> Unit) {
        val e = EditText(this).apply { setText(value); setSingleLine(); if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        AlertDialog.Builder(this).setTitle(title).setView(box).setPositiveButton("Saqlash") { _, _ -> if (e.text.isNotBlank()) on(e.text.toString().trim()) }.setNegativeButton("Bekor qilish", null).show()
    }
    private fun aiPage(): Unit = page("AI tanlash", "Xizmatni tanlang va oʻz API kalitingizni kiriting. Kalit faqat shu telefonda shifrlangan holda saqlanadi. Savollaringiz tanlangan xizmatga yuboriladi.", ::home) {
        for (p in Ai.providers) {
            val model = store.opt("model_" + p.id); val has = store.key(p.id).isNotEmpty() && model.isNotEmpty()
            row(p.name, if (has) model else if (p.site.isEmpty()) "Manzil, kalit va modelni oʻzingiz kiritasiz" else "Kalit: ${p.site}", if (store.provider == p.id && has) "✓" else "›") {
                if (!has) enterKey(p) else pick(p.name, listOf("Shu xizmatdan foydalanish", "Modelni oʻzgartirish", "Kalitni almashtirish", "Kalitni oʻchirish"), -1) {
                    when (it) { 0 -> { store.provider = p.id; aiPage() }; 1 -> chooseModel(p); 2 -> enterKey(p); else -> { store.setKey(p.id, ""); aiPage() } } }
            }
        }
    }
    private fun enterKey(p: Provider) {
        fun key() = askText("${p.name}: API kalit", "", true) { k ->
            val url = Ai.url(store, p); toast("Kalit tekshirilmoqda…")
            Net.run({ Ai.models(url, k) }) { r ->
                if (isDestroyed) return@run
                r.onSuccess { all ->
                    val m = Ai.pickModel(p, all); if (m == null) { toast("Model topilmadi"); return@run }
                    store.setKey(p.id, k); store.setOpt("model_" + p.id, m); store.provider = p.id; toast("Ulandi. Model: $m"); aiPage()
                }.onFailure { toast(Net.explain(it)) }
            }
        }
        if (p.keyUrl.isNotEmpty()) {
            AlertDialog.Builder(this).setTitle(p.name).setMessage("1. “Kalit olish” ni bosing va hisobingizga kiring.\n2. Saytda yangi API key yarating (Create API key).\n3. Kalitdan nusxa olib, shu yerga qayting.\n4. “Kalitni kiritish” ni bosib, qoʻying.\n\nKalit parol kabi maxfiy: uni hech kimga yubormang. Xizmat narxi va limitlarini saytda tekshiring.")
                .setPositiveButton("Kalitni kiritish") { _, _ -> key() }.setNeutralButton("Kalit olish") { _, _ -> open(Intent(Intent.ACTION_VIEW, Uri.parse(p.keyUrl))) }.setNegativeButton("Bekor qilish", null).show()
        } else if (p.id == "other") askText("Manzil (https://…/v1)", store.opt("otherUrl", "https://")) { if (it.startsWith("https://")) { store.setOpt("otherUrl", it); key() } else toast("Manzil https:// bilan boshlansin") } else key()
    }
    private fun chooseModel(p: Provider) = Net.run({ Ai.models(Ai.url(store, p), store.key(p.id)) }) { r ->
        if (!isDestroyed) r.onSuccess { l -> pick("Model", l, l.indexOf(store.opt("model_" + p.id))) { store.setOpt("model_" + p.id, l[it]); aiPage() } }.onFailure { toast(Net.explain(it)) }
    }
    private fun choice(l: LinearLayout, title: String, key: String, def: String, vararg o: Pair<String, String>, again: () -> Unit) = with(l) {
        row(title, o.first { it.first == store.opt(key, def) }.second) { pick(title, o.map { it.second }, o.indexOfFirst { it.first == store.opt(key, def) }) { store.setOpt(key, o[it].first); again() } } }
    private fun voiceSettings(): Unit = page("Ovoz", "", ::home) {
        header("ESHITISH"); choice(this, "Nutqni tanish xizmati", "stt", "auto", "auto" to "Avtomatik", "phone" to "Telefon (Google)", "azure" to "Azure Speech", "gemini" to "Gemini (AI kaliti orqali)", again = ::voiceSettings)
        header("GAPIRISH")
        choice(this, "Javobni ovozda aytish", "speak", "1", "1" to "Yoqilgan", "0" to "Faqat matn", again = ::voiceSettings)
        choice(this, "Ovoz manbasi", "tts", "system", "system" to "Telefon ovozi", "azure" to "Azure: Madina va Sardor (oʻzbekcha)", again = ::voiceSettings)
        choice(this, "Ovoz turi (Azure)", "gender", "f", "f" to "Ayol", "m" to "Erkak", again = ::voiceSettings)
        choice(this, "Tezlik", "rate", "0", "-20" to "Sekin", "0" to "Oddiy", "20" to "Tez", again = ::voiceSettings)
        header("AZURE SPEECH")
        val ok = store.key("azure").isNotEmpty() && store.opt("region").isNotEmpty()
        row("Azure kaliti", if (ok) "Ulangan, hudud: ${store.opt("region")}" else "portal.azure.com → Speech service. Google xizmati yoʻq telefonda oʻzbekcha eshitish va gapirish uchun", if (ok) "✓" else "›") {
            askText("Hudud (masalan: westeurope)", store.opt("region")) { reg ->
                if (!reg.matches(Regex("[a-z0-9]+"))) { toast("Hudud faqat kichik harf va raqamlardan iborat"); return@askText }
                askText("Azure API kalit", "", true) { k ->
                    Net.run({ Net.call("https://$reg.tts.speech.microsoft.com/cognitiveservices/voices/list", mapOf("Ocp-Apim-Subscription-Key" to k)) }) { r ->
                        if (isDestroyed) return@run
                        r.onSuccess { store.setKey("azure", k); store.setOpt("region", reg); store.setOpt("tts", "azure"); toast("Azure ulandi"); voiceSettings() }.onFailure { toast(Net.explain(it)) }
                    }
                }
            }
        }
    }
    private fun notesPage(): Unit = page("Eslatma va qaydlar", "Marko ga “soat 6 da non olishni eslat” yoki “eslab qol: …” deng. Oʻchirish uchun yozuvni bosing. Hammasi faqat shu telefonda saqlanadi.", ::home) {
        val now = java.util.Calendar.getInstance(); val r = Notes.reminders(store); val n = Notes.notes(store).reversed()
        fun item(x: Note, sub: String) = row(x.text, sub, "✕") { AlertDialog.Builder(this@MainActivity).setTitle("Oʻchirilsinmi?").setMessage(x.text).setPositiveButton("Oʻchirish") { _, _ -> Notes.remove(this@MainActivity, x.id); notesPage() }.setNegativeButton("Bekor qilish", null).show() }
        header("ESLATMALAR"); if (r.isEmpty()) addView(text("Hozircha yoʻq", 15f, dim), gap(8)); r.forEach { item(it, Notes.whenText(it.at, now)) }
        header("QAYDLAR"); if (n.isEmpty()) addView(text("Hozircha yoʻq", 15f, dim), gap(8)); n.forEach { item(it, "") }
        header("AI XOTIRASI")
        choice(this, "Qaydlarni AI bilsin", "aiNotes", "0", "0" to "Yoʻq, qaydlar telefondan chiqmaydi", "1" to "Ha, savol bilan birga AI xizmatiga yuboriladi", again = ::notesPage)
    }
    private fun summonPage(): Unit = page("Chaqirish usullari", "“Hi Marko” ekran yoniq paytda ishlaydi va bildirishnoma hamda mikrofon belgisi koʻrinib turadi. Ovoz telefonning oʻzida tahlil qilinadi.", ::home) {
        val on = store.opt("wake") == "1" && WakeModel.trained(context)
        row("“Hi Marko” deb chaqirish", if (on) "Yoqilgan. Oʻchirish yoki qayta oʻrgatish uchun bosing" else "Ovozingizga moslab yoqing", if (on) "✓" else "›") {
            if (!on) wakePage() else pick("“Hi Marko”", listOf("Oʻchirish", "Ovozimni qayta oʻrgatish"), -1) { if (it == 0) { store.setOpt("wake", "0"); WakeService.sync(this@MainActivity); summonPage() } else wakePage() } }
        val mine = Settings.Secure.getString(contentResolver, "assistant").orEmpty().startsWith("$packageName/")
        row("Standart yordamchi", if (mine) "Marko tanlangan" else "Gemini yoki vivo yordamchisi oʻrniga Marko ni tanlang", if (mine) "✓" else "›") {
            if (runCatching { startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }.isFailure) open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        row("Tezkor sozlamalar tugmasi", "Ekran tepasidagi panelga mikrofon tugmasi") {
            if (Build.VERSION.SDK_INT >= 33) getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(ComponentName(this@MainActivity, AssistTile::class.java), "Marko",
                android.graphics.drawable.Icon.createWithResource(this@MainActivity, R.drawable.ic_mic), mainExecutor) {}
            else toast("Panelni pastga torting, tahrirlash belgisini bosing va “Marko” ni qoʻshing") }
        choice(this, "Uzluksiz suhbat", "loop", "0", "0" to "Oʻchirilgan", "1" to "Javobdan keyin yana tinglaydi", again = ::summonPage)
        refresh = ::summonPage
    }

    /** Foydalanuvchining oʻz talaffuzini oʻrgatish. */
    private fun wakePage() {
        var alive = true
        wakeLeave = { if (alive) { alive = false; WakeService.free() }; wakeLeave = null }
        val leave = { wakeLeave?.invoke(); summonPage() }
        WakeService.hold()
        page("“Hi Marko”", "Mikrofonni bosib, har safar “Hi Marko” deb ayting. Kundalik ovozda va turli masofadan ayting. Jami ${WakeModel.SAMPLES} marta.", leave) {
            val mic = MicView(context, accent); val msg = text("1-namuna: bosing va “Hi Marko” deng", 17f).apply { gravity = Gravity.CENTER; minLines = 3 }
            addView(mic, lp(dp(210), dp(210)).apply { gravity = Gravity.CENTER }); addView(msg, gap(0))
            val got = ArrayList<List<String>>()
            addView(text("Marko ochiq ilovalar ustida chiqishi uchun “Boshqa ilovalar ustidan koʻrsatish” ruxsati kerak. Xato chaqirilsa yoki eshitmasa, qayta oʻrgating.", 13f, dim), gap(14))
            mic.setOnClickListener {
                if (!granted(Manifest.permission.RECORD_AUDIO)) { askMic(); return@setOnClickListener }
                if (mic.listening || got.size >= WakeModel.SAMPLES) return@setOnClickListener
                mic.listening = true; msg.text = "Tinglayapman… “Hi Marko”"
                val app = applicationContext
                Net.run({ val pcm = WakeModel.record({ alive }) { l -> mic.post { mic.level = l } }
                    if (pcm == null) null else { val e = WakeModel.Ear(app); try { e.sounds(pcm) } finally { e.close() } } }) { r ->
                    if (!alive || isDestroyed) return@run
                    mic.listening = false; val t = r.getOrNull()
                    if (r.isFailure) msg.text = "Mikrofon ochilmadi. Qaytadan urinib koʻring."
                    else if (t == null || !WakeModel.usable(t)) msg.text = "Yaxshi eshitilmadi. Tinchroq joyda “Hi Marko” ni aniq ayting."
                    else {
                        got += t
                        if (got.size < WakeModel.SAMPLES) msg.text = "Yaxshi! ${got.size + 1}-namuna: yana bosing va ayting"
                        else { WakeModel.save(app, got); store.setOpt("wake", "1"); stopService(Intent(context, WakeService::class.java)); leave()
                            window.decorView.postDelayed({ WakeService.sync(this@MainActivity) }, 500)
                            if (!overlayOk()) { toast("Endi ustidan koʻrsatish ruxsatini bering"); open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } else toast("Tayyor! “Hi Marko” deb chaqiring.") }
                    }
                }
            }
        }
    }

    // --- Koʻrinish ---
    private fun pick(title: String, items: List<String>, cur: Int, on: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(items.toTypedArray(), cur) { d, i -> d.dismiss(); on(i) }.setNegativeButton("Bekor qilish", null).show()
    }
    private fun themes(): Unit = page("Mavzular", "Jonli fonlar qulf ekranida harakatlanadi. Tanlash uchun bosing.", ::home) {
        val items = Themes.all.indices.toList() + if (Themes.photo(context).exists()) listOf(Themes.PHOTO) else emptyList()
        for (pair in items.chunked(2)) {
            val r = LinearLayout(context)
            for (i in pair) {
                val f = FrameLayout(context).apply { clipToOutline = true; background = round(0, dp(18).toFloat()); setOnClickListener { preview(i) } }
                f.addView(Backdrop(context, i, true))
                f.addView(View(context).apply { background = round(0, dp(18).toFloat(), dp(if (store.theme == i) 4 else 1), if (store.theme == i) accent else 0x33FFFFFF) })
                val name = if (i == Themes.PHOTO) "Mening rasmim" else Themes.get(i).name + if (Themes.get(i).live != Live.NONE) "\nJonli" else ""
                f.addView(text(name, 15f, bold = true).apply { setPadding(dp(14), 0, dp(8), dp(12)); gravity = Gravity.BOTTOM })
                r.addView(f, lp(0, dp(190), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
            }
            if (pair.size == 1) r.addView(View(context), lp(0, 1, 1f).apply { setMargins(dp(5), 0, dp(5), 0) })
            addView(r, gap(4))
        }
        button("Galereyadan rasm tanlash") {
            runCatching { @Suppress("DEPRECATION") startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 7) }.onFailure { toast("Galereya topilmadi") }
        }
    }
    private fun preview(i: Int) {
        val root = FrameLayout(this); back = ::themes; refresh = null
        root.addView(Backdrop(this, i)); root.addView(ClockView(this, store.clock, Themes.get(i).accent), FrameLayout.LayoutParams(MATCH, dp(320)))
        root.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), 0, dp(24), dp(40))
            button("Qoʻllash") { store.theme = i; themes(); toast("Mavzu qoʻllandi") }; button("Bekor qilish") { themes() } }, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        setContentView(root)
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        val uri = d?.data ?: return; if (r != 7 || c != RESULT_OK) return
        val ok = runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 2000) s *= 2
            var bmp = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }!!
            val deg = contentResolver.openInputStream(uri)!!.use { when (android.media.ExifInterface(it).getAttributeInt("Orientation", 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f } }
            if (deg != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
            Themes.photo(this).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }.isSuccess
        if (ok) preview(Themes.PHOTO) else toast("Rasmni ochib boʻlmadi")
    }
    private fun icons() {
        val names = listOf("Marko", "Kalkulyator", "Ob-havo", "Eslatmalar"); val ids = listOf("IconMain", "IconCalc", "IconWeather", "IconNotes")
        fun comp(s: String) = ComponentName(packageName, "uz.ovozliqulf.$s")
        val cur = ids.indexOfFirst { val s = packageManager.getComponentEnabledSetting(comp(it)); s == 1 || (s == 0 && it == "IconMain") }
        pick("Ilova belgisi", names, cur) { n ->
            // avval yangisini yoqamiz, shunda ilova menyudan yoʻqolib qolmaydi
            packageManager.setComponentEnabledSetting(comp(ids[n]), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            ids.filterIndexed { i, _ -> i != n }.forEach { packageManager.setComponentEnabledSetting(comp(it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
            toast("Belgi “${names[n]}” ga oʻzgardi. Menyuda bir necha soniyada koʻrinadi.")
        }
    }
}
