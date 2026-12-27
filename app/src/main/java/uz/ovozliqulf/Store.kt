package uz.ovozliqulf

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

object Secret {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun derive(v: String, salt: ByteArray) = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(v.toCharArray(), salt, 20_000, 256)).encoded

    fun hash(v: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return hex(salt) + ":" + hex(derive(v, salt))
    }
    fun check(v: String, stored: String?): Boolean {
        val p = stored?.split(":") ?: return false
        return p.size == 2 && v.isNotEmpty() && MessageDigest.isEqual(derive(v, unhex(p[0])), unhex(p[1]))
    }

    /** Ovozli ibora taxminiy solishtiriladi, shuning uchun xesh emas, Keystore kaliti bilan shifrlanadi. */
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("ovoz", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("ovoz", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun encrypt(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return hex(c.iv) + ":" + hex(c.doFinal(s.toByteArray()))
    }
    fun decrypt(s: String): String? = runCatching {
        val (iv, data) = s.split(":")
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, unhex(iv))) }
        String(c.doFinal(unhex(data)))
    }.getOrNull()
}

enum class Method(val title: String, val icon: String) {
    VOICE("Ovoz", "🎙"), FINGER("Barmoq izi", "☝"), PATTERN("Grafik kalit", "⠿"), PIN("PIN-kod", "🔢")
}

class Store(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("qulf", Context.MODE_PRIVATE)
    private fun str(k: String) = p.getString(k, null)
    // commit(): jarayon oʻldirilsa ham qulf holati yoʻqolmasin
    private fun put(k: String, v: String?) { p.edit().putString(k, v).commit() }

    var enabled get() = p.getBoolean("enabled", false); set(v) { p.edit().putBoolean("enabled", v).commit() }
    var locked get() = p.getBoolean("locked", false); set(v) { p.edit().putBoolean("locked", v).commit() }
    var mustResetPin get() = p.getBoolean("reset", false); set(v) { p.edit().putBoolean("reset", v).commit() }
    var method get() = runCatching { Method.valueOf(str("method")!!) }.getOrDefault(Method.VOICE); set(v) = put("method", v.name)

    val hasPin get() = str("pin") != null
    val pinLength get() = p.getInt("pinLen", 4)
    fun setPin(v: String) { p.edit().putString("pin", Secret.hash(v)).putInt("pinLen", v.length).putBoolean("reset", false).commit() }
    fun checkPin(v: String) = Secret.check(v, str("pin"))

    val hasPattern get() = str("pattern") != null
    fun setPattern(v: String) = put("pattern", Secret.hash(v))
    fun checkPattern(v: String) = Secret.check(v, str("pattern"))

    /** Yozib olishda eshitilgan variantlar (har qatorda bittadan). */
    val phrases: List<String> get() = str("voice")?.let(Secret::decrypt)?.split("\n") ?: emptyList()
    val hasVoice get() = str("voice") != null
    fun setVoice(variants: List<String>, hint: String) { put("voice", Secret.encrypt(variants.distinct().joinToString("\n"))); put("hint", hint) }
    val hint get() = str("hint").orEmpty()
    fun checkVoice(heard: List<String>) = phrases.let { s -> heard.any { h -> s.any { UzText.matches(it, h) } } }

    var question get() = str("question").orEmpty(); private set(v) = put("question", v)
    val hasRecovery get() = str("answer") != null
    fun setRecovery(q: String, a: String): String {
        val abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; val r = SecureRandom()
        val code = (1..12).map { abc[r.nextInt(abc.length)] }.joinToString("")
        question = q; put("answer", Secret.hash(UzText.answerKey(a))); put("code", Secret.hash(code))
        return code.chunked(4).joinToString("-")
    }
    fun checkRecovery(v: String) = Secret.check(UzText.answerKey(v), str("answer")) ||
        Secret.check(v.uppercase().filter { it.isLetterOrDigit() }, str("code"))

    // Notoʻgʻri urinishlar: 5 tadan keyin 30 soniya, soʻng har safar ikki baravar (eng koʻpi 15 daqiqa)
    fun waitSeconds(): Int = ((p.getLong("until", 0) - System.currentTimeMillis() + 999) / 1000).coerceIn(0, 900).toInt()
    fun failed() {
        val n = p.getInt("fails", 0) + 1
        val e = p.edit().putInt("fails", n)
        if (n % 5 == 0) e.putLong("until", System.currentTimeMillis() + minOf(30_000L shl (n / 5 - 1).coerceAtMost(5), 900_000L))
        e.commit()
    }
    fun succeeded() { p.edit().remove("fails").remove("until").commit() }

    // --- Yordamchi ---
    var provider get() = str("ai") ?: "qwen"; set(v) = put("ai", v)
    /** API kalitlar faqat shu telefonda, Keystore bilan shifrlangan holda turadi. */
    fun key(id: String): String = str("key_$id")?.let(Secret::decrypt).orEmpty()
    fun setKey(id: String, v: String) = put("key_$id", if (v.isBlank()) null else Secret.encrypt(v.trim()))
    fun opt(k: String, def: String = "") = str("opt_$k") ?: def
    fun setOpt(k: String, v: String) = put("opt_$k", v)
    var chat get() = str("chat") ?: "[]"; set(v) { p.edit().putString("chat", v).apply() }

    var askedMic get() = p.getBoolean("askedMic", false); set(v) = p.edit().putBoolean("askedMic", v).apply()
    var theme get() = p.getInt("theme", 0); set(v) = p.edit().putInt("theme", v).apply()
    var clock get() = p.getInt("clock", 0); set(v) = p.edit().putInt("clock", v).apply()
    var keys get() = p.getInt("keys", 0); set(v) = p.edit().putInt("keys", v).apply()
}
