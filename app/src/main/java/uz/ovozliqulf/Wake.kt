package uz.ovozliqulf

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import com.k2fsa.sherpa.onnx.*
import java.io.File
import kotlin.math.sqrt

/** “Hi Marko” chaqiruvi. Hammasi telefonning oʻzida, internetsiz ishlaydi. */
object WakeModel {
    const val SAMPLES = 4
    /** Model APK dan ichki xotiraga bir marta koʻchiriladi: kutubxona model va kalit soʻz faylini bitta joydan oʻqiydi. */
    @Synchronized private fun model(c: Context): OnlineModelConfig {
        val d = File(c.filesDir, "marko-model-1").apply { mkdirs() }
        fun f(n: String): String { val o = File(d, n)
            if (!o.exists()) { val t = File(d, "$n.tmp"); c.assets.open("marko/$n").use { i -> t.outputStream().use { i.copyTo(it) } }; t.renameTo(o) }
            return o.path }
        return OnlineModelConfig(transducer = OnlineTransducerModelConfig(f("encoder.onnx"), f("decoder.onnx"), f("joiner.onnx")), tokens = f("tokens.txt"), numThreads = 1)
    }
    fun file(c: Context) = File(c.filesDir, "marko.txt")
    fun trained(c: Context) = file(c).length() > 0

    /** Aytilgan gapni model tovushlariga aylantiradi: foydalanuvchining oʻz talaffuzi. */
    class Ear(c: Context) {
        private val r = OnlineRecognizer(null, OnlineRecognizerConfig(featConfig = FeatureConfig(16000, 80), modelConfig = model(c), enableEndpoint = false, decodingMethod = "modified_beam_search", maxActivePaths = 4))
        fun sounds(pcm: FloatArray): List<String> {
            val s = r.createStream(); s.acceptWaveform(FloatArray(8000) + pcm + FloatArray(12000), 16000); s.inputFinished()
            while (r.isReady(s)) r.decode(s)
            return r.getResult(s).tokens.toList().also { s.release() }
        }
        fun close() = r.release()
    }
    /** Juda qisqa namuna oddiy gapda ham uchrab, yolgʻon ishga tushiradi; uzuni chaqiruv emas. */
    fun usable(t: List<String>) = t.size in 5..14 && t.none { it.contains('<') || it.isBlank() }
    fun save(c: Context, samples: List<List<String>>) = file(c).writeText(samples.map { it.joinToString(" ") }.distinct().joinToString("") { "$it @MARKO\n" })

    class Spotter(c: Context) {
        private val k = KeywordSpotter(null, KeywordSpotterConfig(featConfig = FeatureConfig(16000, 80), modelConfig = model(c), keywordsFile = file(c).path, keywordsScore = 1f, keywordsThreshold = .25f))
        private val s = k.createStream()
        fun feed(pcm: FloatArray): Boolean {
            s.acceptWaveform(pcm, 16000); var hit = false
            while (k.isReady(s)) { k.decode(s); if (k.getResult(s).keyword.isNotEmpty()) { hit = true; k.reset(s) } }
            return hit
        }
        fun close() { s.release(); k.release() }
    }

    @SuppressLint("MissingPermission")
    fun mic() = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        maxOf(16000, AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))).also {
        if (it.state != AudioRecord.STATE_INITIALIZED) { it.release(); throw IllegalStateException("mikrofon") } }

    /** Bitta namunani yozadi (fon oqimida chaqiriladi); gap eshitilmasa null. */
    fun record(alive: () -> Boolean, level: (Float) -> Unit): FloatArray? {
        val r = mic(); val buf = ShortArray(1600); val out = ArrayList<Float>(); val end = Endpointer()
        try {
            r.startRecording()
            while (alive()) {
                val n = r.read(buf, 0, buf.size); if (n <= 0) return null
                for (i in 0 until n) out += buf[i] / 32768f
                val rms = sqrt((0 until n).sumOf { buf[it].toDouble() * buf[it] } / n); level((rms / 4000).toFloat().coerceIn(0f, 1f))
                if (end.add(rms)) return if (end.spoke) out.toFloatArray() else null
            }
            return null
        } finally { r.release() }
    }
}

/** Ekran yoniq paytda “Hi Marko” ni kutadi. Ekran oʻchsa mikrofon ham oʻchadi: batareya va maxfiylik uchun. */
class WakeService : Service() {
    companion object {
        var instance: WakeService? = null; private set
        private var holds = 0
        fun sync(c: Context) {
            val on = Store(c).opt("wake") == "1" && WakeModel.trained(c) && c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (on && instance == null) runCatching { c.startForegroundService(Intent(c, WakeService::class.java)) } else if (!on) c.stopService(Intent(c, WakeService::class.java))
        }
        /** Yordamchi yoki ovozli parol mikrofonni ishlatayotganda chaqiruvni kutish toʻxtaydi. */
        fun hold() { holds++; instance?.update() }
        fun free() { holds = maxOf(0, holds - 1); instance?.let { it.h.postDelayed({ it.update() }, 700) } }
        /** Telefon qayta yonganda Android mikrofonni oʻzi yoqishga yoʻl qoʻymaydi: bir marta bosish kerak. */
        fun askAfterBoot(c: Context) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("marko2", "Marko eslatmasi", NotificationManager.IMPORTANCE_DEFAULT))
            nm.notify(3, Notification.Builder(c, "marko2").setSmallIcon(R.drawable.ic_mic).setContentTitle("“Hi Marko” ni yoqish").setContentText("Telefon qayta yondi. Tinglashni yoqish uchun bosing.")
                .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, 3, Intent(c, AssistActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
        }
    }
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var session = 0
    private var running = false
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = update() }

    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_NOT_STICKY
    override fun onCreate() {
        super.onCreate(); instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("marko", "“Hi Marko” tinglash", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "marko").setSmallIcon(R.drawable.ic_mic).setContentTitle("“Hi Marko” deb chaqiring").setContentText("Ovoz telefonda tahlil qilinadi, hech qayerga yuborilmaydi").setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 2, Intent(this, AssistActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        if (!runCatching { if (Build.VERSION.SDK_INT >= 30) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(2, n) }.isSuccess) { stopSelf(); return }
        registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }); registered = true
        update()
    }
    private var registered = false
    override fun onDestroy() { instance = null; session++; h.removeCallbacksAndMessages(null); if (registered) unregisterReceiver(screen); super.onDestroy() }

    fun update() {
        val want = instance === this && holds == 0 && getSystemService(PowerManager::class.java).isInteractive
        if (want == running) return
        running = want; val my = ++session
        if (want) Thread({ listen(my) }, "marko").start()
    }
    private fun listen(my: Int) {
        var spot: WakeModel.Spotter? = null; var rec: AudioRecord? = null
        try {
            spot = WakeModel.Spotter(this); rec = WakeModel.mic(); rec.startRecording()
            val b = ShortArray(1600)
            while (my == session) {
                val n = rec.read(b, 0, b.size); if (n <= 0) throw IllegalStateException("oʻqish")
                if (spot.feed(FloatArray(n) { b[it] / 32768f })) { h.post { if (my == session) heard() }; }
            }
        } catch (e: Exception) { // mikrofon band: birozdan soʻng yana urinamiz
            h.postDelayed({ if (my == session) { running = false; update() } }, 5000)
        } finally { runCatching { rec?.release() }; spot?.close() }
    }
    /** Smart Lock yopiq boʻlsa yoki qoʻngʻiroq ketayotgan boʻlsa, chaqiruv eʼtiborsiz qoladi. */
    fun heard() {
        val s = Store(this); if (s.enabled && s.locked) return
        if (getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        hold(); h.postDelayed({ free() }, 3000) // yordamchi mikrofonni olguncha
        startActivity(Intent(this, AssistActivity::class.java).putExtra("tingla", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
