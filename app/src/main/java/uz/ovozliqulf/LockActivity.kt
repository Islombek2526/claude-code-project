package uz.ovozliqulf

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*

open class LockActivity : Activity(), Voice.Callback {
    companion object { var resumed = false; private set }
    protected open val preview = false
    private lateinit var store: Store
    private lateinit var status: TextView
    private lateinit var panel: FrameLayout
    private lateinit var tabs: LinearLayout
    private lateinit var voice: Voice
    private var mic: MicView? = null
    private var pattern: PatternView? = null
    private var pad: PinPad? = null
    private var method = Method.PIN
    private var finger: CancellationSignal? = null
    private var visible = false
    private var accent = -1

    private val countdown = object : Runnable {
        override fun run() {
            val s = store.waitSeconds(); val ok = s == 0
            enable(ok); panel.alpha = if (ok) 1f else .4f
            if (!ok) { status.text = "Juda koʻp xato. $s soniya kuting."; panel.postDelayed(this, 500) } else prompt()
        }
    }

    private fun enable(ok: Boolean) { pad?.isEnabled = ok && !checking; pattern?.isEnabled = ok && !checking }
    private var checking = false
    /** PIN, kalit va javob xeshi ataylab sekin hisoblanadi, shuning uchun fon oqimida. Bir vaqtda bitta tekshiruv. */
    private fun verify(check: () -> Boolean, done: (Boolean) -> Unit) {
        if (checking || store.waitSeconds() > 0) return
        checking = true; enable(false)
        Net.run(check) { r ->
            checking = false; val ok = r.getOrDefault(false)
            if (!isDestroyed) enable(store.waitSeconds() == 0)
            // Tekshiruv paytida oyna yopilgan boʻlsa ochilmaydi, xato urinish esa baribir hisoblanadi
            if (!ok) done(false) else if (visible && !isFinishing) done(true)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this); voice = Voice(this, cb = this)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        build(); select(first())
    }
    private fun available(m: Method) = when (m) {
        Method.PIN -> store.hasPin; Method.PATTERN -> store.hasPattern; Method.VOICE -> store.hasVoice; Method.FINGER -> fingerReady(this)
    }
    private fun first() = store.method.takeIf(::available) ?: Method.PIN

    private fun build() {
        val theme = Themes.get(store.theme); accent = theme.accent
        val root = FrameLayout(this)
        root.addView(Backdrop(this, store.theme), FrameLayout.LayoutParams(MATCH, MATCH))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(ClockView(this, store.clock, accent), lp(MATCH, 0, 1f))
        status = text("", 16f).apply { gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), dp(6)); minLines = 2 }
        col.addView(status, lp(MATCH, WRAP))
        panel = FrameLayout(this); col.addView(panel, lp(MATCH, dp(362)))
        tabs = LinearLayout(this).apply { gravity = Gravity.CENTER }; col.addView(tabs, lp(MATCH, dp(56)))
        val foot = LinearLayout(this)
        fun link(s: String, f: () -> Unit) = foot.addView(text(s, 14f, 0xE6FFFFFF.toInt()).apply {
            gravity = Gravity.CENTER; background = ripple(round(0, 0f)); setOnClickListener { f() } }, lp(0, dp(48), 1f))
        link("Favqulodda: 112") { emergency() }
        if (preview) link("Yopish") { finish() } else if (store.hasRecovery) link("Unutdingizmi?") { recovery() }
        col.addView(foot, lp(MATCH, WRAP))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        col.setPadding(0, dp(28), 0, dp(8))
        setContentView(root); immersive()
    }
    @Suppress("DEPRECATION")
    private fun immersive() {
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun select(m: Method) {
        method = m; voice.stop(); finger?.cancel(); finger = null; mic = null; pattern = null; pad = null
        panel.removeAllViews(); tabs.removeAllViews()
        for (o in Method.entries) if (available(o)) tabs.addView(text(o.title, 13f, if (o == m) 0xFF101020.toInt() else -1).apply {
            gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0)
            background = ripple(round(if (o == m) accent else 0x26FFFFFF, dp(18).toFloat())); setOnClickListener { select(o) }
        }, lp(WRAP, dp(36)).apply { setMargins(dp(4), 0, dp(4), 0) })
        val v: View = when (m) {
            Method.PIN -> PinPad(this, accent, store.keys, store.pinLength) { v -> verify({ store.checkPin(v) }) { result(it, "PIN-kod notoʻgʻri.") } }.also { pad = it }
            Method.PATTERN -> PatternView(this, accent) { v -> verify({ store.checkPattern(v) }) { result(it, "Grafik kalit notoʻgʻri.") } }.also { pattern = it }
            Method.VOICE -> MicView(this, accent).also { mic = it; it.setOnClickListener { listen() } }
            Method.FINGER -> text("Barmoq izini tekshirish", 17f).apply {
                gravity = Gravity.CENTER; background = ripple(round(0x26FFFFFF, dp(28).toFloat())); setOnClickListener { askFinger() } }
        }
        val s = when (m) { Method.PIN -> MATCH; Method.PATTERN -> dp(300); Method.VOICE -> dp(230); Method.FINGER -> dp(260) }
        panel.addView(v, FrameLayout.LayoutParams(s, when (m) { Method.PIN -> WRAP; Method.FINGER -> dp(56); else -> s }, Gravity.CENTER))
        panel.removeCallbacks(countdown); countdown.run()
        if (m == Method.FINGER && visible) askFinger()
    }
    private fun prompt() {
        status.text = when (method) {
            Method.PIN -> "PIN-kodni kiriting"; Method.PATTERN -> "Grafik kalitni chizing"; Method.FINGER -> "Barmoq izi bilan oching"
            Method.VOICE -> "Mikrofonni bosing va parolingizni ayting" + if (store.hint.isEmpty()) "" else "\nEslatma: ${store.hint}"
        }
    }
    private fun result(ok: Boolean, error: String) {
        if (ok) { open(); return }
        store.failed(); pattern?.wrong()
        status.text = error; panel.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        if (store.waitSeconds() > 0) countdown.run()
    }
    private fun open() {
        store.succeeded(); voice.stop(); finger?.cancel()
        if (preview) toast("Toʻgʻri! Qulf ochildi.") else { store.locked = false; LockService.instance?.unlocked() }
        finish(); @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out)
    }

    // --- Ovoz ---
    private fun listen() {
        if (store.waitSeconds() > 0) return
        if (voice.active) { voice.stop(); mic?.listening = false; prompt(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Mikrofonga ruxsat yoʻq. Boshqa usul bilan oching."; return
        }
        mic?.listening = true; status.text = "Tinglayapman… gapiring"; voice.start()
    }
    override fun onLevel(level: Float) { mic?.level = level }
    override fun onHeard(variants: List<String>) {
        mic?.listening = false; result(store.checkVoice(variants), "Ovozli parol mos kelmadi. Qaytadan urinib koʻring.")
    }
    override fun onProblem(text: String) { mic?.listening = false; status.text = text }

    // --- Barmoq izi ---
    private fun askFinger() {
        if (Build.VERSION.SDK_INT < 28 || finger != null || store.waitSeconds() > 0) return
        val c = CancellationSignal(); finger = c
        BiometricPrompt.Builder(this).setTitle("Telefonni ochish").setSubtitle("Barmogʻingizni skanerga qoʻying")
            .setNegativeButton("Boshqa usul", mainExecutor) { _, _ -> finger = null; select(Method.PIN) }.build()
            .authenticate(c, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) { if (finger === c) { finger = null; open() } }
                override fun onAuthenticationError(code: Int, msg: CharSequence?) {
                    if (finger === c) { finger = null; status.text = "Barmoq izi tekshirilmadi. Qayta urining yoki boshqa usulni tanlang." }
                }
            })
    }

    // --- Tiklash (dialog emas, ichki panel: tizim dialoglari qulf ustida ishonchsiz) ---
    private fun recovery() {
        voice.stop(); finger?.cancel(); finger = null; mic = null; pad = null; pattern = null; panel.removeAllViews()
        panel.removeCallbacks(countdown); panel.alpha = 1f // sanoq savol matnini almashtirib qoʻymasin
        status.text = store.question
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(28), dp(8), dp(28), 0) }
        val input = EditText(this).apply { hint = "Javob yoki tiklash kodi"; setTextColor(-1); setHintTextColor(0x99FFFFFF.toInt())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; setPadding(dp(16), dp(14), dp(16), dp(14))
            background = round(0x33000000, dp(14).toFloat(), dp(1), accent) }
        box.addView(input, lp(MATCH, WRAP))
        box.addView(text("Tasdiqlash", 16f, 0xFF101020.toInt(), true).apply {
            gravity = Gravity.CENTER; background = ripple(round(accent, dp(24).toFloat()))
            setOnClickListener {
                val wait = store.waitSeconds()
                if (wait > 0) status.text = "Juda koʻp xato. $wait soniya kuting."
                else { val v = input.text.toString(); verify({ store.checkRecovery(v) }) { ok -> if (ok) {
                    store.mustResetPin = true; open()
                    startActivity(Intent(this@LockActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else { store.failed(); status.text = "Javob notoʻgʻri.\n${store.question}" } } }
            } }, lp(MATCH, dp(48)).apply { topMargin = dp(14) })
        box.addView(text("Orqaga", 15f).apply { gravity = Gravity.CENTER; setOnClickListener { select(first()) } }, lp(MATCH, dp(48)))
        panel.addView(box)
    }
    private fun emergency() {
        if (!preview) LockService.instance?.emergency()
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { status.text = "Telefon ilovasi topilmadi" }
    }

    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); if (!store.locked && !preview) finish() }
    override fun onResume() {
        super.onResume(); visible = true
        if (!preview) { resumed = true; if (!store.locked) { finish(); return }; LockService.instance?.guard() }
        immersive(); if (method == Method.FINGER) askFinger()
    }
    override fun onPause() {
        visible = false; voice.stop(); mic?.listening = false; finger?.cancel(); finger = null
        if (!preview) { resumed = false; LockService.instance?.guard() }
        super.onPause()
    }
    override fun onStop() { super.onStop(); if (method == Method.VOICE) prompt() }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) immersive() }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (preview) finish() }
}

class PreviewActivity : LockActivity() { override val preview = true }

fun fingerReady(a: Activity): Boolean {
    if (Build.VERSION.SDK_INT < 28 || !a.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) return false
    @Suppress("DEPRECATION")
    return if (Build.VERSION.SDK_INT >= 29) a.getSystemService(BiometricManager::class.java)?.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
    else a.getSystemService(android.hardware.fingerprint.FingerprintManager::class.java)?.hasEnrolledFingerprints() == true
}
