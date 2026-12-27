package uz.ovozliqulf

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.Locale

/** Javobni ovoz chiqarib oʻqiydi: Azure (Madina/Sardor) yoki telefonning oʻz ovozi. */
class Speaker(private val ctx: Context, private val store: Store) {
    private val ui = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null; private var ttsReady: Boolean? = null
    private var player: MediaPlayer? = null; private var turn = 0
    /** Oʻzbekcha tizim ovozi topilmaganida bir marta xabar beradi */
    var notice: ((String) -> Unit)? = null

    fun stop() { turn++; runCatching { tts?.stop() }; player?.release(); player = null }
    fun release() { stop(); tts?.shutdown(); tts = null; ttsReady = null }

    fun say(text: String, done: () -> Unit) {
        stop(); val my = turn; val end = { if (my == turn) { turn++; done() } }
        if (store.opt("speak", "1") == "0") { end(); return }
        if (store.opt("tts", "system") == "azure" && store.key("azure").isNotEmpty()) {
            val loc = Ai.speechLocale(store); val male = store.opt("gender") == "m"
            val v = when (loc) { "ru-RU" -> if (male) "ru-RU-DmitryNeural" else "ru-RU-SvetlanaNeural"; "en-US" -> if (male) "en-US-GuyNeural" else "en-US-JennyNeural"
                else -> if (male) "uz-UZ-SardorNeural" else "uz-UZ-MadinaNeural" }
            Net.run({
                val f = File(ctx.cacheDir, "javob$my.mp3")
                f.writeBytes(Net.call("https://${store.opt("region")}.tts.speech.microsoft.com/cognitiveservices/v1", mapOf("Ocp-Apim-Subscription-Key" to store.key("azure"),
                    "Content-Type" to "application/ssml+xml", "X-Microsoft-OutputFormat" to "audio-24khz-48kbitrate-mono-mp3", "User-Agent" to "OvozAI"), Ai.ttsBody(text, loc, v, rate()).toByteArray())); f
            }) { r ->
                if (my != turn) { r.getOrNull()?.delete(); return@run }
                r.onSuccess { f -> runCatching {
                    player = MediaPlayer().apply { setDataSource(f.path); setOnCompletionListener { f.delete(); end() }; setOnErrorListener { _, _, _ -> end(); true }; prepare(); start() }
                }.onFailure { end() } }.onFailure { system(text, my, end) }
            }
        } else system(text, my, end)
    }
    private fun rate() = store.opt("rate", "0").toInt()

    private fun system(text: String, my: Int, end: () -> Unit) {
        val t = tts
        if (t == null) {
            tts = TextToSpeech(ctx) { st -> ui.post { ttsReady = st == TextToSpeech.SUCCESS; if (my == turn) system(text, my, end) } }
            return
        }
        when (ttsReady) { null -> { ui.postDelayed({ if (my == turn) system(text, my, end) }, 200); return }; false -> { end(); return }; else -> {} }
        val want = Locale.forLanguageTag(Ai.speechLocale(store))
        var loc = want
        if (t.isLanguageAvailable(want) < 0) {
            // Oʻzbekcha ovoz yoʻq: lotin matnini turkcha ovoz eng yaqin talaffuz qiladi
            loc = Locale.forLanguageTag("tr-TR")
            val ok = want.language == "uz" && store.opt("lang", "uz") == "uz" && t.isLanguageAvailable(loc) >= 0
            if (store.opt("ttsNote").isEmpty()) { store.setOpt("ttsNote", "1"); notice?.invoke("Telefonda oʻzbekcha ovoz yoʻq. " + (if (ok) "Hozircha turkcha ovoz ishlatiladi. " else "") + "Toza oʻzbekcha ovoz uchun Sozlamalar → Ovoz boʻlimida Azure ni ulang.") }
            if (!ok) { end(); return }
        }
        t.language = loc; t.setSpeechRate(1f + rate() / 100f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { ui.post(end) }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { ui.post(end) }
        })
        if (t.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, Bundle(), "j$my") != TextToSpeech.SUCCESS) end()
    }
}
