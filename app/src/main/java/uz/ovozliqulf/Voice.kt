package uz.ovozliqulf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Gap tugaganini aniqlaydi: har chaqiruv 100 ms ovoz balandligi. */
class Endpointer {
    private var noise = 300.0; private var t = 0; private var loud = 0; private var quiet = 0
    var spoke = false; private set
    fun add(rms: Double): Boolean {
        t++
        if (rms > maxOf(noise * 2.5, 450.0)) { loud++; quiet = 0; if (loud >= 2) spoke = true } else { quiet++; if (!spoke) { loud = 0; noise = noise * .8 + rms * .2 } }
        return (spoke && quiet >= 12) || (!spoke && t >= 60) || t >= 150
    }
}

/** Oʻzbek tilidagi (uz-UZ) nutqni matnga aylantirish. Faqat asosiy oqimdan chaqiriladi. */
class Voice(private val ctx: Context, private val locale: String = "uz-UZ", private val cb: Callback) {
    interface Callback {
        fun onLevel(level: Float)
        fun onHeard(variants: List<String>)
        fun onProblem(text: String)
    }
    private var rec: SpeechRecognizer? = null
    @Volatile private var session = 0
    private var recording = false
    private val ui = Handler(Looper.getMainLooper())
    val active get() = rec != null || recording || pending

    private var holding = false
    private fun hold(on: Boolean) { if (on != holding) { holding = on; if (on) WakeService.hold() else WakeService.free() } }

    fun start() {
        stop(); hold(true)
        // “Hi Marko” tinglovchisi mikrofonni boʻshatishi uchun qisqa kutish
        val my = session; pending = true
        ui.postDelayed({ if (my == session) { pending = false; begin() } }, if (WakeService.instance != null) 250 else 0)
    }
    private var pending = false
    private fun fail(t: String) { stop(); cb.onProblem(t) }
    private fun begin() {
        val store = Store(ctx)
        val azure = store.key("azure").isNotEmpty() && store.opt("region").isNotEmpty()
        val gemini = store.key("gemini").isNotEmpty() && store.opt("model_gemini").isNotEmpty()
        val phone = SpeechRecognizer.isRecognitionAvailable(ctx)
        when (val e = store.opt("stt", "auto")) {
            "azure" -> if (azure) { cloud(store, e); return }
            "gemini" -> if (gemini) { cloud(store, e); return }
            "auto" -> if (!phone && azure) { cloud(store, "azure"); return } else if (!phone && gemini) { cloud(store, "gemini"); return }
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            fail("Telefonda nutqni tanish xizmati yoʻq. Google ilovasini yoqing yoki Sozlamalar → Ovoz boʻlimida Azure yoki Gemini ni tanlang."); return
        }
        // Oʻzbek tilini Google xizmati taniydi; boshqa ishlab chiqaruvchilar xizmati bilmasligi mumkin
        val google = ctx.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
            .firstOrNull { it.serviceInfo.packageName == "com.google.android.googlequicksearchbox" }?.serviceInfo
        val r = if (google != null) SpeechRecognizer.createSpeechRecognizer(ctx, ComponentName(google.packageName, google.name))
                else SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(b: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) { if (rec === r) cb.onLevel(((v + 2) / 12).coerceIn(0f, 1f)) }
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, b: Bundle?) {}
            override fun onResults(b: Bundle?) {
                if (rec !== r) return
                stop()
                val list = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                if (list.isEmpty()) cb.onProblem("Eshitilmadi. Qaytadan ayting.") else cb.onHeard(list)
            }
            override fun onError(e: Int) { if (rec === r) { stop(); cb.onProblem(message(e)) } }
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
    }
    fun stop() { session++; recording = false; pending = false; hold(false); val r = rec; rec = null; runCatching { r?.destroy() } }

    /** Gapni 16 kHz da yozadi, jimlik boshlangach bulutga yuboradi. */
    @SuppressLint("MissingPermission")
    private fun cloud(store: Store, engine: String) {
        val my = ++session; recording = true
        fun post(f: () -> Unit) = ui.post { if (my == session) f() }
        Thread {
            var r: AudioRecord? = null
            try {
                val pcm = ByteArrayOutputStream(); val buf = ShortArray(1600) // 100 ms
                r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(6400, AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
                r.startRecording()
                val end = Endpointer()
                while (my == session) {
                    val n = r.read(buf, 0, buf.size); if (n <= 0) throw IllegalStateException()
                    for (i in 0 until n) { pcm.write(buf[i].toInt() and 255); pcm.write(buf[i].toInt() shr 8) }
                    val rms = sqrt((0 until n).sumOf { buf[it].toDouble() * buf[it] } / n)
                    post { cb.onLevel((rms / 4000).toFloat().coerceIn(0f, 1f)) }
                    if (end.add(rms)) break
                }
                if (my != session) return@Thread
                r.release(); r = null
                if (!end.spoke) { post { stop(); cb.onProblem("Eshitilmadi. Mikrofonni bosib, qaytadan ayting.") }; return@Thread }
                val res = runCatching { Ai.transcribe(store, engine, wav(pcm.toByteArray()), locale) }
                post { stop(); res.onSuccess { if (it.isEmpty()) cb.onProblem("Eshitilmadi. Qaytadan ayting.") else cb.onHeard(it) }.onFailure { cb.onProblem(Net.explain(it)) } }
            } catch (e: Exception) { post { stop(); cb.onProblem("Mikrofon band yoki ruxsat yoʻq.") } } finally { runCatching { r?.release() } }
        }.start()
    }
    private fun wav(d: ByteArray): ByteArray = ByteBuffer.allocate(44 + d.size).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + d.size)
        .put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16).put("data".toByteArray()).putInt(d.size).put(d).array()

    private fun message(e: Int) = when (e) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "Internet yoʻq. Ovoz oʻrniga PIN, kalit yoki barmoq izidan foydalaning."
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Eshitilmadi. Mikrofonni bosib, qaytadan ayting."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Mikrofonga ruxsat berilmagan (Google ilovasida ham tekshiring)."
        SpeechRecognizer.ERROR_AUDIO -> "Mikrofon band. Birozdan soʻng urinib koʻring."
        12, 13 -> "Bu telefondagi nutq xizmati oʻzbek tilini bilmaydi. Google ilovasini yangilang."
        else -> "Nutq xizmati javob bermadi. Qaytadan urinib koʻring."
    }
}
