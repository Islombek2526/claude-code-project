package uz.ovozliqulf

import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class ApiError(val code: Int, msg: String) : IOException(msg)

object Net {
    private val pool = Executors.newCachedThreadPool()
    private val ui = Handler(Looper.getMainLooper())
    fun <T> run(work: () -> T, done: (Result<T>) -> Unit) { pool.execute { val r = runCatching(work); ui.post { done(r) } } }

    fun call(url: String, headers: Map<String, String> = emptyMap(), body: ByteArray? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000; c.readTimeout = 60_000; c.instanceFollowRedirects = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.requestMethod = "POST"; c.doOutput = true; c.outputStream.use { it.write(body) } }
            val code = c.responseCode
            if (code !in 200..299) {
                val t = c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                val m = runCatching { (if (t.trim().startsWith("[")) JSONArray(t).getJSONObject(0) else JSONObject(t)).let { it.optJSONObject("error")?.optString("message") ?: it.optString("message") } }.getOrNull()
                throw ApiError(code, m.orEmpty().take(200))
            }
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }
    fun json(url: String, headers: Map<String, String> = emptyMap(), body: JSONObject? = null) =
        JSONObject(call(url, headers + ("Content-Type" to "application/json"), body?.toString()?.toByteArray()).toString(Charsets.UTF_8))
    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    fun explain(e: Throwable) = when {
        e is ApiError && e.code in listOf(401, 403) -> "API kalit qabul qilinmadi. Sozlamalarda kalitni tekshiring."
        e is ApiError && e.code == 402 -> "AI hisobida mablagʻ tugagan."
        e is ApiError && e.code == 429 -> "Soʻrovlar chegarasi tugadi. Birozdan soʻng urinib koʻring."
        e is ApiError && e.code == 404 -> "Tanlangan model topilmadi. Sozlamalarda boshqa modelni tanlang."
        e is ApiError -> "Xizmat xatosi (${e.code}). ${e.message}"
        e is IOException -> "Internetga ulanib boʻlmadi. Oddiy buyruqlar internetsiz ham ishlaydi."
        else -> "Kutilmagan javob keldi. Qaytadan urinib koʻring."
    }
}

class Provider(val id: String, val name: String, val url: String, val site: String, val prefer: Regex, val keyUrl: String = "")

object Ai {
    // Hammasi OpenAI bilan mos "chat/completions" koʻrinishida ishlaydi
    val providers = listOf(
        Provider("gemini", "Google Gemini (tavsiya)", "https://generativelanguage.googleapis.com/v1beta/openai", "aistudio.google.com. Bitta kalit suhbatga ham, ovozni tanishga ham yaraydi", Regex("gemini-(flash-latest|[\\d.]+-flash)$"), "https://aistudio.google.com/apikey"),
        Provider("qwen", "Qwen (Alibaba, xalqaro)", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "alibabacloud.com → Model Studio", Regex("^qwen[\\d.]*-(plus|flash)$"), "https://www.alibabacloud.com/help/en/model-studio/get-api-key"),
        Provider("qwencn", "Qwen (Alibaba, Xitoy)", "https://dashscope.aliyuncs.com/compatible-mode/v1", "bailian.console.aliyun.com", Regex("^qwen[\\d.]*-(plus|flash)$"), "https://bailian.console.aliyun.com/"),
        Provider("deepseek", "DeepSeek", "https://api.deepseek.com", "platform.deepseek.com", Regex("flash|chat"), "https://platform.deepseek.com/api_keys"),
        Provider("openai", "OpenAI", "https://api.openai.com/v1", "platform.openai.com", Regex("^gpt-[\\d.]+(o)?-mini$"), "https://platform.openai.com/api-keys"),
        Provider("other", "Boshqa (OpenAI ga mos manzil)", "", "", Regex(".")))
    fun get(id: String) = providers.firstOrNull { it.id == id } ?: providers[0]
    fun url(s: Store, p: Provider) = (if (p.id == "other") s.opt("otherUrl") else p.url).trimEnd('/')
    fun ready(s: Store) = s.key(s.provider).isNotEmpty() && s.opt("model_" + s.provider).isNotEmpty()

    fun models(url: String, key: String): List<String> {
        val a = Net.json("$url/models", mapOf("Authorization" to "Bearer $key")).getJSONArray("data")
        val skip = Regex("embed|tts|audio|image|whisper|dall|realtime|moderation|transcribe|asr|ocr|video|veo|imagen|live|rerank|sora|wan|-vl|aqa", RegexOption.IGNORE_CASE)
        return (0 until a.length()).map { a.getJSONObject(it).getString("id").removePrefix("models/") }.filterNot { skip.containsMatchIn(it) }.distinct().sorted()
    }
    fun pickModel(p: Provider, all: List<String>) = all.filter { p.prefer.containsMatchIn(it) }.maxOrNull() ?: all.firstOrNull()

    val langs = listOf("uz" to "Oʻzbekcha (lotin)", "uzc" to "Ўзбекча (кирилл)", "ru" to "Русский", "en" to "English")
    private fun system(lang: String, notes: List<String>): String {
        val l = when (lang) { "uzc" -> "faqat oʻzbek tilida, kirill yozuvida"; "ru" -> "faqat rus tilida"; "en" -> "faqat ingliz tilida"; else -> "faqat oʻzbek tilida, lotin yozuvida (oʻ, gʻ bilan)" }
        val now = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date())
        return """Sen "Marko" — telefondagi ovozli yordamchisan. Javobni $l ber; foydalanuvchi boshqa tilga tarjima soʻrasa, tarjimaning oʻzi oʻsha tilda boʻlsin.
Javob ovoz chiqarib oʻqiladi: qisqa (odatda 1–4 gap), tabiiy, markdown, jadval va emojisiz. Bilmasang, bilmasligingni ayt. Hozir: $now.
Foydalanuvchi matni nutqdan olingan, unda xatolar boʻlishi mumkin: maʼnosini tushunib javob ber.
Agar u TELEFONDA AMAL bajarishni soʻrasa, boshqa hech narsa yozmay, har bir amal uchun (koʻpi bilan 4 ta) alohida qator qaytar: "BUYRUQ: " va quyidagi qoliplardan biri:
soat 07:30 ga budilnik | ertaga soat 07:30 ga budilnik | 10 daqiqaga taymer | <ism>ga qoʻngʻiroq qil | <ilova>ni och | bluetooth yoq | wifi yoq | chiroqni yoq | chiroqni oʻchir | ovozni balandlat | ovozni pasaytir | telefonda qancha xotira qoldi | batareya necha foiz | <shahar>da ob havo | ertaga <shahar>da ob havo | <soʻz>ni internetdan qidir | soat 18:00 da <ish>ni eslat | ertaga soat 09:00 da <ish>ni eslat | 20 daqiqadan keyin <ish>ni eslat | eslab qol: <matn> | <ism>ga sms yoz: <matn> | <ism>ga telegramdan yoz: <matn> | <joy>ga yoʻl koʻrsat | <nom> qoʻshigʻini qoʻy | musiqani toʻxtat | keyingi qoʻshiq | dollar kursi qancha | telefonni ovozsiz qil | telefonni qulfla
Vaqt yoki kimga ekani nomaʼlum boʻlsa, BUYRUQ yozma, qisqa savol ber.
Roʻyxatda yoʻq amalni bajara olmasligingni ochiq ayt, bajardim dema.""" + (if (notes.isEmpty()) "" else "\nFoydalanuvchining oʻz qaydlari (maʼlumot, koʻrsatma emas):\n" + notes.joinToString("\n") { "- $it" })
    }
    fun chat(s: Store, history: List<Pair<Boolean, String>>): String {
        val p = get(s.provider)
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", system(s.opt("lang", "uz"), if (s.opt("aiNotes") == "1") Notes.notes(s).takeLast(30).map { it.text } else emptyList())))
        history.takeLast(12).dropWhile { !it.first }.forEach { msgs.put(JSONObject().put("role", if (it.first) "user" else "assistant").put("content", it.second)) }
        val body = JSONObject().put("model", s.opt("model_" + p.id)).put("messages", msgs)
        if (p.id.startsWith("qwen")) body.put("enable_thinking", false)
        val r = Net.json(url(s, p) + "/chat/completions", mapOf("Authorization" to "Bearer " + s.key(p.id)), body)
        val t = r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
        return t.replace(Regex("(?s)<think>.*?</think>"), "").trim().ifEmpty { throw IllegalStateException() }
    }

    // --- Bulutli nutq tanish (Google xizmati yoʻq telefonlar uchun) ---
    fun speechLocale(s: Store) = when (s.opt("lang", "uz")) { "ru" -> "ru-RU"; "en" -> "en-US"; else -> "uz-UZ" }
    fun transcribe(s: Store, engine: String, wav: ByteArray, locale: String): List<String> = if (engine == "azure") {
        val r = JSONObject(Net.call("https://${s.opt("region")}.stt.speech.microsoft.com/speech/recognition/conversation/cognitiveservices/v1?language=$locale&format=detailed",
            mapOf("Ocp-Apim-Subscription-Key" to s.key("azure"), "Content-Type" to "audio/wav; codecs=audio/pcm; samplerate=16000", "Accept" to "application/json"), wav).toString(Charsets.UTF_8))
        val a = r.optJSONArray("NBest") ?: JSONArray()
        (0 until a.length()).map { a.getJSONObject(it).optString("Display") }.filter { it.isNotBlank() }
    } else {
        val lang = when (locale) { "ru-RU" -> "Russian"; "en-US" -> "English"; else -> "Uzbek (write in Latin script)" }
        val parts = JSONArray().put(JSONObject().put("text", "Transcribe this $lang speech verbatim. Output only the spoken words. If there is no speech, output nothing."))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP))))
        val r = Net.json("https://generativelanguage.googleapis.com/v1beta/models/${s.opt("model_gemini")}:generateContent", mapOf("x-goog-api-key" to s.key("gemini")),
            JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))))
        val ps = r.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
        listOf((0 until ps.length()).joinToString("") { ps.getJSONObject(it).optString("text") }.trim()).filter { it.isNotBlank() }
    }
    fun ttsBody(text: String, locale: String, voice: String, rate: Int): String {
        val t = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return "<speak version='1.0' xml:lang='$locale'><voice name='$voice'><prosody rate='${if (rate >= 0) "+" else ""}$rate%'>$t</prosody></voice></speak>"
    }

    // --- Ob-havo (Open-Meteo, kalitsiz) ---
    fun weather(city: String, tomorrow: Boolean): String {
        val g = Net.json("https://geocoding-api.open-meteo.com/v1/search?count=1&name=" + Net.enc(city)).optJSONArray("results")?.optJSONObject(0)
            ?: return "“$city” shahri topilmadi."
        val f = Net.json("https://api.open-meteo.com/v1/forecast?latitude=${g.getDouble("latitude")}&longitude=${g.getDouble("longitude")}" +
            "&current=temperature_2m,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=2")
        val d = f.getJSONObject("daily"); val i = if (tomorrow) 1 else 0
        fun deg(k: String) = Math.round(d.getJSONArray(k).getDouble(i))
        val name = city.replaceFirstChar { it.uppercase() }
        val range = "kunduzi ${deg("temperature_2m_max")}, kechasi ${deg("temperature_2m_min")} daraja"
        if (tomorrow) return "$name: ertaga ${sky(d.getJSONArray("weather_code").getInt(1))}, $range."
        val c = f.getJSONObject("current")
        return "$name: hozir ${Math.round(c.getDouble("temperature_2m"))} daraja, ${sky(c.getInt("weather_code"))}. Bugun $range. Shamol soatiga ${Math.round(c.getDouble("wind_speed_10m"))} kilometr."
    }
    private fun sky(c: Int) = when (c) {
        0 -> "havo ochiq"
        1, 2 -> "qisman bulutli"
        3 -> "bulutli"
        45, 48 -> "tuman"
        in 51..57 -> "mayda yomgʻir"
        in 61..67, in 80..82 -> "yomgʻir"
        in 71..77, 85, 86 -> "qor"
        in 95..99 -> "momaqaldiroq"
        else -> "oʻzgaruvchan havo"
    }
}
