package uz.ovozliqulf

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.*
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout

/**
 * Ekran oʻchganda telefonni qulflaydi. Qulf ikki qavat: LockActivity (ovoz va barmoq izi shu yerda ishlaydi)
 * va u oldinda boʻlmagan paytda hamma narsani yopib turadigan "qalqon" oynasi.
 */
class LockService : Service() {
    companion object {
        var instance: LockService? = null; private set
        fun start(ctx: Context) { ctx.startForegroundService(Intent(ctx, LockService::class.java)) }
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, LockService::class.java)) }
    }
    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private var shield: View? = null
    val shielded get() = shield != null
    private var emergencyUntil = 0L
    private var lastLaunch = 0L

    private val inCall get() = getSystemService(AudioManager::class.java).mode in
        listOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
    private val screenOn get() = getSystemService(PowerManager::class.java).isInteractive

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = when (i.action) {
            Intent.ACTION_SCREEN_OFF -> { emergencyUntil = 0; store.locked = true; guard() }
            Intent.ACTION_SCREEN_ON -> guard()
            else -> { emergencyUntil = 0; guard() } // Home yoki soʻnggi ilovalar bosildi
        }
    }
    private val loop = object : Runnable { override fun run() { guard() } }

    override fun onBind(i: Intent?) = null
    override fun onCreate() {
        super.onCreate(); instance = this; store = Store(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("qulf", "Qulf holati", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "qulf").setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("Smart Lock yoqilgan").setContentText("Ekran oʻchganda telefon qulflanadi").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
        val f = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1 // ekran oʻchganini boshqalardan oldin bilish uchun
            addAction(Intent.ACTION_SCREEN_ON); @Suppress("DEPRECATION") addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, f, RECEIVER_EXPORTED) else registerReceiver(screen, f)
    }
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (!store.enabled) { stopSelf(); return START_NOT_STICKY }
        guard(); return START_STICKY
    }
    override fun onDestroy() {
        instance = null; h.removeCallbacksAndMessages(null); unregisterReceiver(screen); hide(); super.onDestroy()
    }

    /** Holatni tekshiradi: qulflangan boʻlsa LockActivity yoki qalqon ekranda ekaniga ishonch hosil qiladi. */
    fun guard() {
        h.removeCallbacks(loop)
        if (!store.locked || !store.enabled) { hide(); return }
        val now = SystemClock.elapsedRealtime()
        if (inCall || now < emergencyUntil) hide() // qoʻngʻiroqqa toʻsqinlik qilmaymiz
        else if (LockActivity.resumed) hide()
        else {
            show()
            if (now - lastLaunch > 1500) { lastLaunch = now; launch() }
        }
        if (screenOn) h.postDelayed(loop, 400)
    }
    private fun launch() = runCatching {
        startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
    fun unlocked() { store.locked = false; guard() }
    fun emergency() { emergencyUntil = SystemClock.elapsedRealtime() + 20_000; guard() }

    private fun show() {
        if (shield != null || !Settings.canDrawOverlays(this)) return
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.rgb(15, 18, 38))
            addView(context.text("🔒", 56f).apply { gravity = Gravity.CENTER })
            addView(context.text("Telefon qulflangan", 22f, bold = true).apply { gravity = Gravity.CENTER })
            addView(context.text("Ochish uchun ekranga bosing", 15f, 0xB3FFFFFF.toInt()).apply { gravity = Gravity.CENTER; setPadding(0, context.dp(8), 0, 0) })
            setOnClickListener { launch() }
            @Suppress("DEPRECATION")
            systemUiVisibility = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
        val lp = WindowManager.LayoutParams(MATCH, MATCH, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.OPAQUE)
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { getSystemService(WindowManager::class.java).addView(v, lp); shield = v }
    }
    private fun hide() { shield?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }; shield = null }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action !in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        Notes.sync(ctx)
        val s = Store(ctx); if (s.opt("wake") == "1") WakeService.askAfterBoot(ctx)
        if (!s.enabled) return
        if (i.action == Intent.ACTION_BOOT_COMPLETED) s.locked = true
        runCatching { LockService.start(ctx) }
    }
}
