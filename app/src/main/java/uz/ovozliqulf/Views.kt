package uz.ovozliqulf

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.io.File
import java.util.Calendar
import kotlin.math.*
import kotlin.random.Random

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
fun round(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius; if (stroke > 0) setStroke(stroke, strokeColor)
}
fun ripple(d: GradientDrawable) = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), d, round(-1, d.cornerRadius))
fun Context.text(s: CharSequence, size: Float = 16f, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
    text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
}
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = -1
const val WRAP = -2

enum class Live { NONE, STARS, BUBBLES, WAVES, SNOW }
class LockTheme(val name: String, val accent: Int, val live: Live, vararg val colors: Int)

object Themes {
    const val PHOTO = -1
    val all = listOf(
        LockTheme("Samarqand tuni", 0xFF8C9EFF.toInt(), Live.STARS, 0xFF0B1033.toInt(), 0xFF2A2F7A.toInt(), 0xFF6A3D9A.toInt()),
        LockTheme("Orol toʻlqini", 0xFF4DD0E1.toInt(), Live.WAVES, 0xFF012A4A.toInt(), 0xFF01497C.toInt(), 0xFF2A9D8F.toInt()),
        LockTheme("Anor", 0xFFFF8A80.toInt(), Live.BUBBLES, 0xFF2B0A12.toInt(), 0xFF8E1B3A.toInt(), 0xFFD9544D.toInt()),
        LockTheme("Chimyon qori", 0xFFB3E5FC.toInt(), Live.SNOW, 0xFF1C2B3A.toInt(), 0xFF3E5C76.toInt(), 0xFF8DA9C4.toInt()),
        LockTheme("Atlas", 0xFFFFD54F.toInt(), Live.WAVES, 0xFF4A148C.toInt(), 0xFFC2185B.toInt(), 0xFFF57C00.toInt()),
        LockTheme("Bahor", 0xFFB9F6CA.toInt(), Live.BUBBLES, 0xFF0B3D2E.toInt(), 0xFF1E7A55.toInt(), 0xFF6BBF59.toInt()),
        LockTheme("Qizilqum", 0xFFFFE0B2.toInt(), Live.NONE, 0xFF3E2723.toInt(), 0xFFA0522D.toInt(), 0xFFE0A96D.toInt()),
        LockTheme("Sof qora", 0xFFFFFFFF.toInt(), Live.NONE, 0xFF000000.toInt(), 0xFF000000.toInt()))
    fun get(i: Int) = all.getOrElse(i) { all[0] }
    fun photo(ctx: Context) = File(ctx.filesDir, "fon.jpg")
    val clocks = listOf("Yupqa raqamlar", "Qalin raqamlar", "Ikki qatorli", "Strelkali soat", "Soatsiz")
    val keys = listOf("Shisha tugmalar", "Halqa tugmalar", "Kvadrat tugmalar", "Faqat raqamlar")
}

/** Gradient yoki rasm fon va uning ustidagi jonli zarralar. */
class Backdrop(ctx: Context, index: Int, private val still: Boolean = false) : View(ctx) {
    private val theme = Themes.get(index)
    private val photo = if (index == Themes.PHOTO) BitmapFactory.decodeFile(Themes.photo(ctx).path) else null
    private val live = if (index == Themes.PHOTO) Live.NONE else theme.live
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rnd = Random(7)
    private val dots = List(45) { floatArrayOf(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
    private val path = Path()
    private val t0 = System.nanoTime()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        paint.shader = LinearGradient(0f, 0f, w * .4f, h.toFloat(), theme.colors, null, Shader.TileMode.CLAMP)
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (photo != null) {
            val s = max(w / photo.width, h / photo.height)
            val l = (w - photo.width * s) / 2; val t = (h - photo.height * s) / 2
            c.drawBitmap(photo, null, RectF(l, t, l + photo.width * s, t + photo.height * s), dotPaint.apply { color = -1 })
            c.drawColor(0x66000000)
            return
        }
        c.drawRect(0f, 0f, w, h, paint)
        if (live == Live.NONE) return
        val t = if (still) 3f else (System.nanoTime() - t0) / 1e9f
        val u = w / 360f; val p = dotPaint
        if (live == Live.WAVES) for (k in 0..2) {
            path.reset(); path.moveTo(0f, h)
            var x = 0f
            while (x <= w + 12 * u) {
                path.lineTo(x, h * (.62f + k * .11f) + sin(x / w * 5f + t * (.5f + k * .2f) + k * 2) * 20 * u); x += 12 * u
            }
            path.lineTo(w, h); path.close(); p.color = 0x16FFFFFF; c.drawPath(path, p)
        } else for (d in dots) {
            val x = d[0] * w; val z = d[2]
            when (live) {
                Live.STARS -> { p.color = Color.argb((70 + 160 * abs(sin(t * (.4f + z) + z * 20))).toInt(), 255, 255, 255); c.drawCircle(x, d[1] * h, (.6f + z * 1.6f) * u, p) }
                Live.BUBBLES -> { p.color = 0x18FFFFFF; c.drawCircle(x + sin(t + z * 9) * 9 * u, h * (1.1f - (d[1] + t * (.015f + z * .03f)) % 1.2f), (4 + z * 22) * u, p) }
                else -> { p.color = 0xAAFFFFFF.toInt(); c.drawCircle(x + sin(t * .7f + z * 9) * 14 * u, h * ((d[1] + t * (.02f + z * .05f)) % 1f), (1 + z * 2.4f) * u, p) }
            }
        }
        if (!still) postInvalidateDelayed(33)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
}

/** 3x3 grafik kalit; natija "0,1,2,5" koʻrinishida. */
class PatternView(ctx: Context, private val accent: Int, private val onDone: (String) -> Unit) : View(ctx) {
    private val sel = ArrayList<Int>(); private var fx = 0f; private var fy = 0f; private var bad = false; private var drawing = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private fun cx(i: Int) = width * (1 + 2 * (i % 3)) / 6f
    private fun cy(i: Int) = height * (1 + 2 * (i / 3)) / 6f
    fun reset() { sel.clear(); bad = false; invalidate() }
    fun wrong() { bad = true; invalidate(); postDelayed({ if (!drawing) reset() }, 700) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return true
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); reset(); drawing = true; hit(e.x, e.y) }
            MotionEvent.ACTION_MOVE -> if (drawing) { for (k in 0 until e.historySize) hit(e.getHistoricalX(k), e.getHistoricalY(k)); hit(e.x, e.y) }
            MotionEvent.ACTION_UP -> if (drawing) { drawing = false; if (sel.isNotEmpty()) onDone(sel.joinToString(",")) }
            MotionEvent.ACTION_CANCEL -> { drawing = false; reset() }
        }
        fx = e.x; fy = e.y; invalidate(); return true
    }
    private fun hit(x: Float, y: Float) {
        val i = (0..8).firstOrNull { it !in sel && hypot(x - cx(it), y - cy(it)) < width / 9f } ?: return
        sel.lastOrNull()?.let { l -> // oradan oʻtilgan nuqta ham qoʻshiladi
            val r = l / 3 + i / 3; val c = l % 3 + i % 3
            if (r % 2 == 0 && c % 2 == 0) { val m = r / 2 * 3 + c / 2; if (m !in sel) sel += m }
        }
        sel += i; performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
    override fun onDraw(c: Canvas) {
        val col = if (bad) 0xFFFF5252.toInt() else accent
        p.color = col; p.strokeWidth = width / 60f; p.alpha = 190
        for (k in 1 until sel.size) c.drawLine(cx(sel[k - 1]), cy(sel[k - 1]), cx(sel[k]), cy(sel[k]), p)
        if (drawing && sel.isNotEmpty()) c.drawLine(cx(sel.last()), cy(sel.last()), fx, fy, p)
        for (i in 0..8) {
            if (i in sel) { p.color = col; p.alpha = 60; c.drawCircle(cx(i), cy(i), width / 11f, p) }
            p.color = if (i in sel) col else -1; c.drawCircle(cx(i), cy(i), width / 42f, p)
        }
    }
}

/** Raqamli klaviatura. autoLength > 0 boʻlsa, shuncha raqamdan keyin oʻzi tekshiradi. */
class PinPad(ctx: Context, accent: Int, style: Int, private val autoLength: Int, private val onDone: (String) -> Unit) : LinearLayout(ctx) {
    private var value = ""
    private val dots = ctx.text("", 26f, accent).apply { gravity = Gravity.CENTER; letterSpacing = .3f }
    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(dots, lp(MATCH, ctx.dp(44)))
        for (row in listOf("123", "456", "789", "⌫0✓")) {
            val l = LinearLayout(ctx).apply { gravity = Gravity.CENTER }
            for (k in row) {
                val b = ctx.text(k.toString(), if (k.isDigit()) 27f else 22f).apply {
                    gravity = Gravity.CENTER
                    contentDescription = when (k) { '⌫' -> "Oʻchirish"; '✓' -> "Tasdiqlash"; else -> k.toString() }
                    val s = ctx.dp(1)
                    background = ripple(when (style) {
                        1 -> round(0, 999f, s * 2, accent); 2 -> round(0x26FFFFFF, s * 14f); 3 -> round(0, 999f); else -> round(0x26FFFFFF, 999f) })
                    setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); press(k) }
                }
                l.addView(b, lp(ctx.dp(66), ctx.dp(66)).apply { setMargins(ctx.dp(11), ctx.dp(5), ctx.dp(11), ctx.dp(5)) })
            }
            addView(l)
        }
        show()
    }
    private fun show() { dots.text = "●".repeat(value.length) + "○".repeat(max(0, (if (autoLength > 0) autoLength else 4) - value.length)) }
    private fun press(k: Char) {
        if (!isEnabled) return
        when {
            k == '⌫' -> value = value.dropLast(1)
            k == '✓' -> { submit(); return }
            value.length < 8 -> value += k
        }
        show(); if (autoLength > 0 && value.length == autoLength) post { submit() }
    }
    private fun submit() { val v = value; if (v.isEmpty()) return; value = ""; show(); onDone(v) }
}

/** Mikrofon tugmasi, ovoz balandligiga qarab toʻlqinlanadi. */
class MicView(ctx: Context, private val accent: Int) : View(ctx) {
    private val icon = ctx.getDrawable(R.drawable.ic_mic)!!
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var shown = 0f
    var level = 0f; set(v) { field = v; invalidate() }
    var listening = false; set(v) { field = v; level = 0f; invalidate() }
    init { contentDescription = "Mikrofon"; isClickable = true }
    override fun onDraw(c: Canvas) {
        val x = width / 2f; val r = width * .26f
        shown += (level - shown) * .3f
        if (listening) for (k in 2 downTo 1) { p.color = accent; p.alpha = 70 / k; c.drawCircle(x, x, r * (1.1f + k * (.12f + shown * .28f)), p) }
        p.color = if (listening) accent else 0x33FFFFFF; c.drawCircle(x, x, r, p)
        icon.setTint(if (listening) 0xFF101020.toInt() else -1)
        val s = (r * .55f).toInt(); icon.setBounds(x.toInt() - s, x.toInt() - s, x.toInt() + s, x.toInt() + s); icon.draw(c)
        if (listening) postInvalidateDelayed(33)
    }
}

class ClockView(ctx: Context, private val style: Int, private val accent: Int) : LinearLayout(ctx) {
    private val time = ctx.text("", 76f); private val date = ctx.text("", 17f, 0xE6FFFFFF.toInt())
    private val analog = object : View(ctx) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
        override fun onDraw(c: Canvas) {
            val r = width / 2f; val n = Calendar.getInstance(); val m = n[Calendar.MINUTE]; val h = n[Calendar.HOUR]
            p.color = 0x26FFFFFF; c.drawCircle(r, r, r, p)
            fun hand(turn: Float, a: Float, b: Float, w: Float, col: Int) {
                p.color = col; p.strokeWidth = w; val s = sin(turn * 2 * PI).toFloat(); val k = -cos(turn * 2 * PI).toFloat()
                c.drawLine(r + s * a * r, r + k * a * r, r + s * b * r, r + k * b * r, p)
            }
            for (i in 0..11) hand(i / 12f, .86f, .93f, r / 30, -1)
            hand((h + m / 60f) / 12f, 0f, .5f, r / 14, -1); hand(m / 60f, 0f, .75f, r / 20, accent)
        }
    }
    private val tick = object : Runnable { override fun run() { update(); postDelayed(this, 1000) } }
    init {
        orientation = VERTICAL; gravity = Gravity.CENTER
        time.gravity = Gravity.CENTER; date.gravity = Gravity.CENTER; time.includeFontPadding = false
        time.typeface = Typeface.create(if (style == 1) "sans-serif-black" else "sans-serif-thin", Typeface.NORMAL)
        if (style == 2) { time.setTextColor(accent); time.textSize = 60f; time.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
        val small = ctx.resources.configuration.screenHeightDp < 720 // past ekranda sana ham sigʻsin
        if (small) time.textSize = if (style == 2) 28f else 46f
        val face = ctx.dp(if (small) 56 else 120)
        when (style) { 3 -> addView(analog, lp(face, face).apply { bottomMargin = ctx.dp(if (small) 2 else 8) }); 4 -> {}; else -> addView(time) }
        if (style != 4) addView(date)
        update()
    }
    private fun update() {
        val n = Calendar.getInstance()
        time.text = "%02d%s%02d".format(n[Calendar.HOUR_OF_DAY], if (style == 2) "\n" else ":", n[Calendar.MINUTE])
        date.text = "${n[Calendar.DAY_OF_MONTH]}-${UzText.months[n[Calendar.MONTH]]}, ${UzText.days[n[Calendar.DAY_OF_WEEK] - 1]}"
        analog.invalidate()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tick) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }
}
