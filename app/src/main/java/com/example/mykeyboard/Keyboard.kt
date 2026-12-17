package com.example.mykeyboard

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import java.io.File

// ---------- Настройки ----------

class Prefs(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("kb", Context.MODE_PRIVATE)

    var color: Int
        get() = sp.getInt("color", 0xFF8E6BE8.toInt())
        set(v) { sp.edit().putInt("color", v).apply() }
    var keyAlpha: Int
        get() = sp.getInt("keyAlpha", 100)
        set(v) { sp.edit().putInt("keyAlpha", v).apply() }
    var vib: Boolean
        get() = sp.getBoolean("vib", true)
        set(v) { sp.edit().putBoolean("vib", v).apply() }
    var vibMs: Int
        get() = sp.getInt("vibMs", 20)
        set(v) { sp.edit().putInt("vibMs", v).apply() }
    var clipOn: Boolean
        get() = sp.getBoolean("clipOn", true)
        set(v) { sp.edit().putBoolean("clipOn", v).apply() }
    var lang: String
        get() = sp.getString("lang", "ru") ?: "ru"
        set(v) { sp.edit().putString("lang", v).apply() }
    var kbHeight: Int
        get() = sp.getInt("kbHeight", 276)
        set(v) { sp.edit().putInt("kbHeight", v).apply() }
    var keyTextSize: Int
        get() = sp.getInt("keyTextSize", 21)
        set(v) { sp.edit().putInt("keyTextSize", v).apply() }
    var keyGap: Int
        get() = sp.getInt("keyGap", 5)
        set(v) { sp.edit().putInt("keyGap", v).apply() }
    var autoFix: Boolean
        get() = sp.getBoolean("autoFix", true)
        set(v) { sp.edit().putBoolean("autoFix", v).apply() }

    val bgFile: File get() = File(ctx.filesDir, "bg.jpg")

    fun clips(): MutableList<String> {
        val out = mutableListOf<String>()
        try {
            val a = JSONArray(sp.getString("clips", "[]"))
            for (i in 0 until a.length()) out.add(a.getString(i))
        } catch (e: Exception) {}
        return out
    }

    fun saveClips(l: List<String>) {
        sp.edit().putString("clips", JSONArray(l).toString()).apply()
    }

    fun addClip(t: String) {
        val l = clips()
        l.remove(t)
        l.add(0, t)
        while (l.size > 30) l.removeAt(l.size - 1)
        saveClips(l)
    }
}

fun mix(a: Int, b: Int, t: Float): Int {
    val r = (Color.red(a) * (1 - t) + Color.red(b) * t).toInt()
    val g = (Color.green(a) * (1 - t) + Color.green(b) * t).toInt()
    val bl = (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
    return Color.rgb(r, g, bl)
}

@Suppress("DEPRECATION")
fun vibrate(ctx: Context, ms: Int) {
    try {
        val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(ms.toLong(), VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(ms.toLong())
        }
    } catch (e: Exception) {}
}

// ---------- Автозамена (словарь) ----------

class AutoFix {
    private val ru = listOf(
        "привет", "пока", "спасибо", "пожалуйста", "да", "нет", "хорошо", "плохо",
        "сегодня", "завтра", "вчера", "сейчас", "потом", "здесь", "там", "это", "как",
        "что", "где", "когда", "почему", "зачем", "можно", "нельзя", "надо", "нужно",
        "хочу", "буду", "будешь", "есть", "много", "мало", "очень", "просто",
        "работа", "дом", "телефон", "сообщение", "напиши", "позвони", "подожди",
        "понял", "поняла", "сделал", "сделала", "иду", "еду", "готово", "ладно",
        "давай", "нормально", "класс", "супер", "круто", "жаль", "извини",
        "время", "день", "вечер", "утро", "ночь", "неделя", "месяц", "год",
        "деньги", "вопрос", "ответ", "правда", "люблю", "скучаю",
        "здравствуйте", "удачи", "успехов", "пожалуйста", "делать", "делаю",
        "делаешь", "сделать", "звонить", "писать", "читать", "смотреть", "знать",
        "понимать", "думать", "хотеть", "мочь", "идти", "ехать", "жить", "быть"
    )
    private val en = listOf(
        "hello", "hi", "bye", "thanks", "thank", "please", "yes", "no", "good", "bad",
        "today", "tomorrow", "yesterday", "now", "later", "here", "there", "this", "that",
        "how", "what", "where", "when", "why", "can", "cannot", "must", "need", "want",
        "will", "have", "has", "many", "few", "very", "just", "work", "home", "phone",
        "message", "write", "call", "wait", "got", "done", "ok", "okay", "let", "go",
        "fine", "great", "cool", "sorry", "time", "day", "evening", "morning", "night",
        "week", "month", "year", "money", "question", "answer", "true", "false", "love",
        "miss", "welcome", "goodbye", "luck", "success"
    )
    private val direct = mapOf(
        "превет" to "привет",
        "превед" to "привет",
        "привт" to "привет",
        "спсибо" to "спасибо",
        "спасиб" to "спасибо",
        "пжалуйста" to "пожалуйста",
        "пожалуста" to "пожалуйста",
        "сегодн" to "сегодня",
        "щас" to "сейчас",
        "чо" to "что",
        "че" to "что",
        "зделал" to "сделал",
        "зделать" to "сделать",
        "наверно" to "наверное",
        "вообщем" to "в общем",
        "крч" to "короче",
        "пжлст" to "пожалуйста",
        "пж" to "пожалуйста"
    )

    private fun dist(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val d = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) d[i][0] = i
        for (j in 0..n) d[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            }
        }
        return d[m][n]
    }

    fun fix(word: String, lang: String): String? {
        val w = word.trim().lowercase()
        if (w.length < 2) return null
        val dict = if (lang == "ru") ru else en
        if (dict.contains(w)) return null
        direct[w]?.let { return it }
        if (w.length < 3) return null

        var best: String? = null
        var bestD = 99
        for (d in dict) {
            val k = dist(w, d)
            if (k < bestD) {
                bestD = k
                best = d
            }
        }
        val limit = if (w.length <= 4) 1 else 2
        if (best != null && bestD <= limit) return best
        return null
    }
}

// ---------- Клавиатура ----------

class Key(val label: String, val act: String, val w: Float, val hint: String? = null) {
    val r = RectF()
    val hr = RectF()
}

class KbView(private val svc: KeyboardService) : View(svc) {
    private val p = svc.prefs
    var lang = "ru"
    var sym = false
    var shift = 0
    private var rows: List<List<Key>> = emptyList()
    private var strip: List<Key> = emptyList()
    private var all: List<Key> = emptyList()
    private var pressed: Key? = null
    private var consumed = false
    private var lastShiftTap = 0L
    private var lastClip = ""
    private var typedWord = StringBuilder()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hd = Handler(Looper.getMainLooper())
    private var bg: Bitmap? = null
    private var cBg = 0
    private var cKey = 0
    private var cSp = 0
    private var cEnter = 0
    private var cPress = 0
    private var cDark = 0
    private var keyA = 255

    private var spaceDownX = 0f
    private var spaceLastMove = 0f
    private var spaceDragging = false

    private var delStart = 0L
    private var delRunnable: Runnable? = null

    init {
        reloadTheme()
        rebuild()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    fun reloadTheme() {
        val a = p.color
        cBg = mix(a, Color.BLACK, 0.84f)
        cKey = mix(a, Color.BLACK, 0.68f)
        cSp = mix(a, Color.BLACK, 0.45f)
        cEnter = mix(a, Color.WHITE, 0.4f)
        cPress = mix(a, Color.WHITE, 0.5f)
        cDark = mix(a, Color.BLACK, 0.8f)
        keyA = p.keyAlpha * 255 / 100
        bg?.recycle()
        bg = null
        if (p.bgFile.exists()) {
            bg = try {
                BitmapFactory.decodeFile(p.bgFile.path)
            } catch (e: Exception) {
                null
            }
        }
        invalidate()
    }

    fun applyShift(v: Int) {
        if (shift != v) {
            shift = v
            invalidate()
        }
    }

    fun setLastClip(t: String) {
        lastClip = t
        invalidate()
    }

    private fun ck(c: Char) = Key(c.toString(), "c", 1f, if (c == 'е') "ё" else null)

    fun rebuild() {
        val bottom = listOf(
            if (sym) Key("ABC", "ABC", 1.5f) else Key("?123", "SYM", 1.5f),
            Key(lang.uppercase(), "LANG", 1.2f),
            Key(",", "c", 1f),
            Key(if (lang == "ru") "Русский" else "English", "SPACE", 4.5f),
            Key(".", "c", 1f),
            Key("", "ENTER", 1.8f)
        )
        val r = mutableListOf<List<Key>>()
        if (sym) {
            r.add("1234567890".map { Key(it.toString(), "c", 1f) })
            r.add("@#₽_&-+()/".map { Key(it.toString(), "c", 1f) })
            r.add("[]{}<>=%|\\".map { Key(it.toString(), "c", 1f) })
            r.add(listOf(Key("", "", 1.5f)) + "*\"':;!?".map { Key(it.toString(), "c", 1f) } + Key("", "DEL", 1.5f))
        } else {
            val l = if (lang == "ru") {
                listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
            } else {
                listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            }
            r.add("1234567890".map { Key(it.toString(), "c", if (lang == "ru") 1.2f else 1f) })
            r.add(l[0].map { ck(it) })
            r.add(listOf(Key("", "", 0.5f)) + l[1].map { ck(it) } + Key("", "", 0.5f))
            r.add(listOf(Key("", "SHIFT", 1.5f)) + l[2].map { ck(it) } + Key("", "DEL", 1.5f))
        }
        r.add(bottom)
        rows = r
        strip = listOf(Key("Буфер", "CLIPS", 1f), Key("", "PASTE", 1f))
        all = r.flatten() + strip
        place()
        invalidate()
    }

    private fun place() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val pad = dp(4f)
        val gap = dp(p.keyGap.toFloat())
        val sh = dp(40f)
        val rh = (h - sh - pad) / rows.size
        for ((i, row) in rows.withIndex()) {
            val sum = row.sumOf { it.w.toDouble() }.toFloat()
            val unit = (w - 2 * pad) / sum
            var x = pad
            val top = sh + i * rh
            for (k in row) {
                val kw = k.w * unit
                k.hr.set(x, top, x + kw, top + rh)
                k.r.set(x + gap / 2, top + gap / 2, x + kw - gap / 2, top + rh - gap / 2)
                x += kw
            }
        }
        val c1 = strip[0]
        val c2 = strip[1]
        c1.r.set(pad, dp(6f), pad + dp(90f), sh - dp(4f))
        c1.hr.set(0f, 0f, pad + dp(90f) + gap / 2, sh)
        c2.r.set(c1.r.right + gap, dp(6f), w - pad, sh - dp(4f))
        c2.hr.set(c1.r.right + gap / 2, 0f, w, sh)
    }

    override fun onMeasure(wm: Int, hm: Int) {
        setMeasuredDimension(MeasureSpec.getSize(wm), dp(p.kbHeight.toFloat()).toInt())
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        place()
    }

    private fun text(c: Canvas, t: String, cx: Float, cy: Float, size: Float) {
        paint.style = Paint.Style.FILL
        paint.textSize = size
        c.drawText(t, cx, cy - (paint.ascent() + paint.descent()) / 2, paint)
    }

    // ---- Liquid Glass отрисовка клавиши ----
    private fun drawGlassKey(c: Canvas, r: RectF, base: Int, pressed: Boolean) {
        val rad = dp(14f)

        // базовый полупрозрачный фон
        paint.style = Paint.Style.FILL
        paint.color = base
        paint.alpha = keyA
        c.drawRoundRect(r, rad, rad, paint)

        // верхний блик
        val top = RectF(r.left, r.top, r.right, r.top + r.height() * 0.45f)
        paint.color = Color.WHITE
        paint.alpha = if (pressed) 55 else 28
        c.drawRoundRect(top, rad, rad, paint)

        // нижняя тень
        val bot = RectF(r.left, r.bottom - r.height() * 0.35f, r.right, r.bottom)
        paint.color = Color.BLACK
        paint.alpha = if (pressed) 35 else 45
        c.drawRoundRect(bot, rad, rad, paint)

        // тонкая обводка
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dp(1f)
        paint.color = Color.WHITE
        paint.alpha = if (pressed) 90 else 60
        c.drawRoundRect(r, rad, rad, paint)
        paint.style = Paint.Style.FILL
    }

    private fun icon(c: Canvas, act: String, cx: Float, cy: Float, col: Int, filled: Boolean) {
        val s = dp(9f)
        paint.color = col
        paint.strokeWidth = dp(2f)
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.style = if (filled) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        val pa = Path()
        when (act) {
            "SHIFT" -> {
                pa.moveTo(cx, cy - s)
                pa.lineTo(cx + s, cy)
                pa.lineTo(cx + s * 0.45f, cy)
                pa.lineTo(cx + s * 0.45f, cy + s * 0.8f)
                pa.lineTo(cx - s * 0.45f, cy + s * 0.8f)
                pa.lineTo(cx - s * 0.45f, cy)
                pa.lineTo(cx - s, cy)
                pa.close()
                c.drawPath(pa, paint)
            }
            "DEL" -> {
                pa.moveTo(cx - s * 1.2f, cy)
                pa.lineTo(cx - s * 0.4f, cy - s * 0.8f)
                pa.lineTo(cx + s * 1.2f, cy - s * 0.8f)
                pa.lineTo(cx + s * 1.2f, cy + s * 0.8f)
                pa.lineTo(cx - s * 0.4f, cy + s * 0.8f)
                pa.close()
                c.drawPath(pa, paint)
                c.drawLine(cx - s * 0.1f, cy - s * 0.35f, cx + s * 0.6f, cy + s * 0.35f, paint)
                c.drawLine(cx + s * 0.6f, cy - s * 0.35f, cx - s * 0.1f, cy + s * 0.35f, paint)
            }
            "ENTER" -> {
                pa.moveTo(cx + s, cy - s * 0.8f)
                pa.lineTo(cx + s, cy + s * 0.2f)
                pa.lineTo(cx - s, cy + s * 0.2f)
                c.drawPath(pa, paint)
                pa.reset()
                pa.moveTo(cx - s * 0.5f, cy - s * 0.3f)
                pa.lineTo(cx - s, cy + s * 0.2f)
                pa.lineTo(cx - s * 0.5f, cy + s * 0.7f)
                c.drawPath(pa, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val b = bg
        paint.style = Paint.Style.FILL
        if (b != null) {
            val s = maxOf(w / b.width, h / b.height)
            val sw = w / s
            val sh = h / s
            val sx = (b.width - sw) / 2
            val sy = (b.height - sh) / 2
            c.drawBitmap(b, Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), RectF(0f, 0f, w, h), null)
            paint.color = Color.argb(80, 0, 0, 0)
            c.drawRect(0f, 0f, w, h, paint)
        } else {
            c.drawColor(cBg)
        }
        paint.textAlign = Paint.Align.CENTER
        for (k in all) {
            if (k.act.isEmpty()) continue
            val on = k === pressed
            var col = when (k.act) {
                "ENTER" -> cEnter
                "c", "SPACE", "PASTE" -> cKey
                else -> cSp
            }
            if (k.act == "SHIFT" && shift > 0) col = cPress
            if (on) col = cPress

            drawGlassKey(c, k.r, col, on)

            val cx = k.r.centerX()
            val cy = k.r.centerY()
            val fg = if (k.act == "ENTER" || on) cDark else Color.WHITE
            paint.color = fg
            when (k.act) {
                "SHIFT", "DEL", "ENTER" -> icon(c, k.act, cx, cy, fg, k.act == "SHIFT" && shift > 0)
                "c" -> {
                    var t = k.label
                    if (shift > 0 && !sym) t = t.uppercase()
                    text(c, t, cx, cy, dp(p.keyTextSize.toFloat()))
                    val hn = k.hint
                    if (hn != null) {
                        paint.alpha = 150
                        text(c, hn, k.r.right - dp(9f), k.r.top + dp(12f), dp(10f))
                    }
                }
                "SPACE" -> {
                    paint.alpha = 190
                    text(c, k.label, cx, cy, dp((p.keyTextSize - 7).toFloat()))
                }
                "PASTE" -> {
                    val empty = lastClip.isEmpty()
                    val t0 = if (empty) "Скопированный текст появится здесь" else lastClip.replace('\n', ' ')
                    paint.textSize = dp(14f)
                    paint.alpha = if (empty) 120 else 255
                    val n = paint.breakText(t0, true, k.r.width() - dp(20f), null)
                    val t = if (n < t0.length) t0.substring(0, maxOf(0, n - 1)) + "…" else t0
                    text(c, t, cx, cy, dp(14f))
                }
                else -> text(c, k.label, cx, cy, dp((p.keyTextSize - 7).toFloat()))
            }
        }
        val pk = pressed
        if (pk != null && pk.act == "c") {
            val r = RectF(pk.r)
            r.inset(-dp(6f), -dp(10f))
            val dx = if (r.left < 0f) -r.left else if (r.right > w) w - r.right else 0f
            r.offset(dx, 0f)
            if (r.top < 0f) r.offset(0f, -r.top)
            paint.style = Paint.Style.FILL
            paint.color = cPress
            paint.alpha = 255
            c.drawRoundRect(r, dp(18f), dp(18f), paint)
            paint.color = cDark
            var t = pk.label
            if (shift > 0 && !sym) t = t.uppercase()
            text(c, t, r.centerX(), r.centerY(), dp((p.keyTextSize + 7).toFloat()))
        }
    }

    private fun hit(x: Float, y: Float): Key? {
        for (k in all) if (k.act.isNotEmpty() && k.hr.contains(x, y)) return k
        return null
    }

    private fun startDelRepeat() {
        stopDelRepeat()
        val r = object : Runnable {
            override fun run() {
                val elapsed = SystemClock.uptimeMillis() - delStart
                when {
                    elapsed < 600 -> {
                        svc.del()
                        if (typedWord.isNotEmpty()) typedWord.setLength(typedWord.length - 1)
                        hd.postDelayed(this, 60)
                    }
                    elapsed < 1500 -> {
                        svc.delWord()
                        typedWord.setLength(0)
                        hd.postDelayed(this, 90)
                    }
                    else -> {
                        svc.del()
                        if (typedWord.isNotEmpty()) typedWord.setLength(typedWord.length - 1)
                        hd.postDelayed(this, 25)
                    }
                }
            }
        }
        delRunnable = r
        hd.postDelayed(r, 400)
    }

    private fun stopDelRepeat() {
        delRunnable?.let { hd.removeCallbacks(it) }
        delRunnable = null
    }

    private fun down(k: Key?) {
        hd.removeCallbacksAndMessages(null)
        consumed = false
        pressed = k
        invalidate()
        if (k == null) return
        svc.buzz()
        val hnt = k.hint
        if (k.act == "DEL") {
            delStart = SystemClock.uptimeMillis()
            svc.del()
            if (typedWord.isNotEmpty()) typedWord.setLength(typedWord.length - 1)
            startDelRepeat()
        } else if (hnt != null) {
            hd.postDelayed({
                consumed = true
                typeKey(hnt)
                svc.buzz()
            }, 350)
        } else if (k.act == "LANG") {
            hd.postDelayed({
                consumed = true
                svc.pickIme()
            }, 500)
        } else if (k.act == "SPACE") {
            spaceDownX = 0f
            spaceLastMove = 0f
            spaceDragging = false
            hd.postDelayed({
                if (!consumed && pressed?.act == "SPACE") {
                    consumed = true
                    svc.spaceWithWord(typedWord.toString())
                    typedWord.setLength(0)
                }
            }, 250)
        }
    }

    private fun typeKey(label: String) {
        val t = if (shift > 0 && !sym) label.uppercase() else label
        if (t.length == 1 && t[0].isLetter()) {
            typedWord.append(t)
        } else {
            typedWord.setLength(0)
        }
        svc.type(t)
        if (shift == 1) shift = 0
        svc.afterType()
        invalidate()
    }

    private fun fire(k: Key) {
        when (k.act) {
            "c" -> typeKey(k.label)
            "SHIFT" -> {
                val now = SystemClock.uptimeMillis()
                shift = if (shift == 2) 0 else if (shift == 1) (if (now - lastShiftTap < 350) 2 else 0) else 1
                lastShiftTap = now
                invalidate()
            }
            "SYM" -> {
                sym = true
                rebuild()
            }
            "ABC" -> {
                sym = false
                rebuild()
            }
            "LANG" -> {
                lang = if (lang == "ru") "en" else "ru"
                p.lang = lang
                rebuild()
            }
            "SPACE" -> {
                if (!consumed) {
                    svc.spaceWithWord(typedWord.toString())
                    typedWord.setLength(0)
                }
            }
            "ENTER" -> {
                svc.spaceWithWord(typedWord.toString())
                typedWord.setLength(0)
                svc.enter()
            }
            "CLIPS" -> svc.showClips()
            "PASTE" -> if (lastClip.isNotEmpty()) svc.type(lastClip)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val k = hit(e.x, e.y)
                down(k)
                if (k?.act == "SPACE") {
                    spaceDownX = e.x
                    spaceLastMove = e.x
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val cur = pressed
                if (cur != null && cur.act == "SPACE") {
                    val dx = e.x - spaceLastMove
                    if (!spaceDragging && Math.abs(e.x - spaceDownX) > dp(12f)) {
                        spaceDragging = true
                        hd.removeCallbacksAndMessages(null)
                    }
                    if (spaceDragging) {
                        val steps = (dx / dp(14f)).toInt()
                        if (steps != 0) {
                            repeat(Math.abs(steps)) {
                                if (steps > 0) svc.moveCursorRight() else svc.moveCursorLeft()
                            }
                            spaceLastMove = e.x
                        }
                    }
                } else {
                    val k = hit(e.x, e.y)
                    if (k !== pressed) down(k)
                }
            }
            MotionEvent.ACTION_UP -> {
                val k = pressed
                val wasDragging = spaceDragging
                stopDelRepeat()
                hd.removeCallbacksAndMessages(null)
                pressed = null
                spaceDragging = false
                consumed = false
                if (k != null && !wasDragging) {
                    if (k.act == "SPACE") {
                        svc.spaceWithWord(typedWord.toString())
                        typedWord.setLength(0)
                    } else if (k.act != "DEL") {
                        fire(k)
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                stopDelRepeat()
                hd.removeCallbacksAndMessages(null)
                pressed = null
                consumed = false
                spaceDragging = false
                invalidate()
            }
        }
        return true
    }
}

// ---------- Сервис клавиатуры ----------

class KeyboardService : InputMethodService() {
    lateinit var prefs: Prefs
    private lateinit var kb: KbView
    private lateinit var panelRoot: LinearLayout
    private var cm: ClipboardManager? = null
    private val fixer = AutoFix()
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { grabClip() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm?.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        cm?.removePrimaryClipChangedListener(clipListener)
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        kb = KbView(this)
        panelRoot = LinearLayout(this)
        panelRoot.orientation = LinearLayout.VERTICAL
        panelRoot.visibility = View.GONE
        val f = FrameLayout(this)
        f.addView(kb, FrameLayout.LayoutParams(-1, -2))
        f.addView(panelRoot, FrameLayout.LayoutParams(-1, -1))
        return f
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (!::kb.isInitialized) return
        kb.reloadTheme()
        hideClips()
        grabClip()
        kb.lang = prefs.lang
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        kb.sym = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
        kb.shift = 0
        kb.rebuild()
        kb.setLastClip(prefs.clips().firstOrNull() ?: "")
        afterType()
    }

    fun buzz() {
        if (prefs.vib) vibrate(this, prefs.vibMs)
    }

    fun type(t: String) {
        val ic = currentInputConnection ?: return
        if (t.length == 1 && ",.!?;:".contains(t)) {
            ic.commitText(t, 1)
            val after = ic.getTextAfterCursor(2, 0)?.toString() ?: ""
            if (after.isEmpty() || !after.startsWith(" ")) {
                ic.commitText(" ", 1)
            }
        } else {
            ic.commitText(t, 1)
        }
        afterType()
    }

    fun spaceWithWord(word: String) {
        if (prefs.autoFix && word.length >= 2) {
            val fixed = fixer.fix(word, prefs.lang)
            if (fixed != null && !fixed.equals(word, ignoreCase = true)) {
                val ic = currentInputConnection
                if (ic != null) {
                    ic.deleteSurroundingTextInCodePoints(word.length, 0)
                    val out = if (word.first().isUpperCase()) fixed.replaceFirstChar { it.uppercase() } else fixed
                    ic.commitText(out, 1)
                }
            }
        }
        currentInputConnection?.commitText(" ", 1)
        afterType()
    }

    fun moveCursorLeft() {
        currentInputConnection?.let {
            it.commitText("", 1)
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT)
        }
    }

    fun moveCursorRight() {
        currentInputConnection?.let {
            it.commitText("", 1)
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT)
        }
    }

    fun del() {
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) ic.commitText("", 1) else ic.deleteSurroundingTextInCodePoints(1, 0)
        afterType()
    }

    fun delWord() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(40, 0)?.toString() ?: return
        if (before.isEmpty()) return
        var n = 0
        var foundWord = false
        for (i in before.length - 1 downTo 0) {
            val ch = before[i]
            if (ch.isWhitespace()) {
                if (foundWord) break
                n++
            } else {
                foundWord = true
                n++
            }
        }
        if (n > 0) {
            ic.deleteSurroundingTextInCodePoints(n, 0)
        }
        afterType()
    }

    fun enter() {
        val ic = currentInputConnection ?: return
        val ei = currentInputEditorInfo
        val a = if (ei != null) ei.imeOptions and EditorInfo.IME_MASK_ACTION else EditorInfo.IME_ACTION_NONE
        val noEnterAction = ei != null && (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        if (ei != null && !noEnterAction && a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(a)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        afterType()
    }

    fun pickIme() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    private fun autoCapOk(): Boolean {
        val t = currentInputEditorInfo?.inputType ?: return false
        if ((t and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        if ((t and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) == 0) return false
        val v = t and InputType.TYPE_MASK_VARIATION
        val bad = listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        )
        return v !in bad
    }

    fun afterType() {
        if (!::kb.isInitialized) return
        if (kb.shift == 2 || kb.sym) return
        if (!autoCapOk()) return
        val b = currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() ?: return
        val need = b.isEmpty() || b.endsWith("\n") || Regex("[.!?]\\s$").containsMatchIn(b)
        kb.applyShift(if (need) 1 else 0)
    }

    private fun grabClip() {
        if (!prefs.clipOn) return
        try {
            val c = cm?.primaryClip ?: return
            if (c.itemCount == 0) return
            if (c.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
            val t = c.getItemAt(0).coerceToText(this)?.toString()?.take(2000) ?: return
            if (t.isBlank()) return
            prefs.addClip(t)
            if (::kb.isInitialized) kb.setLastClip(t)
        } catch (e: Exception) {}
    }

    private fun rr(col: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(col)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun chip(t: String, f: () -> Unit): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = 15f
        v.setTextColor(Color.WHITE)
        v.setPadding(dp(14), dp(8), dp(14), dp(8))
        v.background = rr(mix(prefs.color, Color.BLACK, 0.45f), 10)
        v.setOnClickListener {
            buzz()
            f()
        }
        return v
    }

    fun showClips() {
        if (!::panelRoot.isInitialized) return
        val a = prefs.color
        panelRoot.removeAllViews()
        panelRoot.setBackgroundColor(mix(a, Color.BLACK, 0.84f))
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(8), 0, dp(8), 0)
        bar.addView(chip("‹ Назад") { hideClips() })
        bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(chip("Очистить") {
            prefs.saveClips(emptyList())
            kb.setLastClip("")
            showClips()
        })
        panelRoot.addView(bar, LinearLayout.LayoutParams(-1, dp(48)))
        val sv = ScrollView(this)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val items = prefs.clips()
        if (items.isEmpty()) {
            val e = TextView(this)
            e.text = "Пока пусто. Скопируй текст — он появится здесь."
            e.setTextColor(Color.argb(180, 255, 255, 255))
            e.textSize = 15f
            e.setPadding(dp(16), dp(16), dp(16), dp(16))
            col.addView(e)
        }
        for (t in items) {
            val tv = TextView(this)
            tv.text = t
            tv.textSize = 15f
            tv.maxLines = 2
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.setTextColor(Color.WHITE)
            tv.setPadding(dp(12), dp(8), dp(12), dp(8))
            tv.background = rr(mix(a, Color.BLACK, 0.68f), 10)
            tv.setOnClickListener {
                buzz()
                type(t)
                hideClips()
            }
            tv.setOnLongClickListener {
                val l = prefs.clips()
                l.remove(t)
                prefs.saveClips(l)
                showClips()
                true
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.setMargins(dp(8), dp(3), dp(8), dp(3))
            col.addView(tv, lp)
        }
        sv.addView(col)
        panelRoot.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        panelRoot.visibility = View.VISIBLE
        kb.visibility = View.INVISIBLE
    }

    fun hideClips() {
        if (!::panelRoot.isInitialized) return
        panelRoot.visibility = View.GONE
        kb.visibility = View.VISIBLE
    }
}

// ---------- Экран настроек ----------

class SettingsActivity : Activity() {
    private lateinit var p: Prefs
    private lateinit var imgInfo: TextView
    private lateinit var clipInfo: TextView
    private lateinit var colorBox: View
    private lateinit var hexField: EditText

    private val bgColor = Color.parseColor("#121212")
    private val cardColor = Color.parseColor("#1E1E1E")
    private val textColor = Color.parseColor("#FFFFFF")
    private val subColor = Color.parseColor("#A0A0A0")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun rr(col: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(col)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        p = Prefs(this)
        val sv = ScrollView(this)
        sv.setBackgroundColor(bgColor)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(16), dp(16), dp(32))
        sv.addView(col)
        setContentView(sv)
        build(col)
    }

    private fun card(c: LinearLayout): LinearLayout {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.setPadding(dp(14), dp(10), dp(14), dp(10))
        v.background = rr(cardColor, 16)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(6), 0, dp(6))
        c.addView(v, lp)
        return v
    }

    private fun head(c: LinearLayout, t: String) {
        val v = TextView(this)
        v.text = t
        v.textSize = 18f
        v.setTextColor(textColor)
        v.setTypeface(null, Typeface.BOLD)
        v.setPadding(0, dp(18), 0, dp(6))
        c.addView(v)
    }

    private fun note(c: LinearLayout, t: String) {
        val v = TextView(this)
        v.text = t
        v.textSize = 13f
        v.setTextColor(subColor)
        v.setPadding(0, dp(4), 0, dp(6))
        c.addView(v)
    }

    private fun btn(c: LinearLayout, t: String, f: () -> Unit) {
        val b = Button(this)
        b.text = t
        b.isAllCaps = false
        b.setTextColor(textColor)
        b.background = rr(Color.parseColor("#2C2C2C"), 12)
        b.setOnClickListener { f() }
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, dp(4), 0, dp(4))
        c.addView(b, lp)
    }

    private fun seek(c: LinearLayout, label: String, min: Int, max: Int, cur: Int, unit: String, onChange: (Int) -> Unit) {
        val t = TextView(this)
        t.text = "$label: $cur$unit"
        t.setTextColor(textColor)
        c.addView(t)
        val s = SeekBar(this)
        s.max = max - min
        s.progress = cur - min
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) {
                val x = v + min
                t.text = "$label: $x$unit"
                if (fromUser) onChange(x)
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        c.addView(s)
    }

    private fun showColor() {
        colorBox.background = rr(p.color, 10)
        hexField.setText(String.format("#%06X", p.color and 0xFFFFFF))
    }

    private fun refreshInfo() {
        imgInfo.text = if (p.bgFile.exists()) "Картинка выбрана." else "Картинки нет, используется цвет."
        clipInfo.text = "Сохранено записей: " + p.clips().size
    }

    private fun build(col: LinearLayout) {
        val title = TextView(this)
        title.text = "Nebula"
        title.textSize = 28f
        title.setTextColor(textColor)
        title.setTypeface(null, Typeface.BOLD)
        col.addView(title)

        head(col, "Подключение")
        val cConn = card(col)
        note(cConn, "Сначала включи клавиатуру в настройках, потом выбери её текущей.")
        btn(cConn, "1. Включить в настройках") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        btn(cConn, "2. Выбрать клавиатуру") {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
        val test = EditText(this)
        test.hint = "Нажми сюда и проверь клавиатуру"
        test.setTextColor(textColor)
        test.setHintTextColor(subColor)
        test.background = rr(Color.parseColor("#2C2C2C"), 12)
        test.setPadding(dp(12), dp(10), dp(12), dp(10))
        cConn.addView(test, LinearLayout.LayoutParams(-1, -2))

        head(col, "Цвет")
        val cColor = card(col)
        colorBox = View(this)
        cColor.addView(colorBox, LinearLayout.LayoutParams(-1, dp(36)))
        val colors = intArrayOf(
            0xFF8E6BE8.toInt(), 0xFF4C8DF6.toInt(), 0xFF1FB5A8.toInt(), 0xFF4CAF50.toInt(), 0xFFE8B923.toInt(),
            0xFFF08A24.toInt(), 0xFFE5484D.toInt(), 0xFFE0559F.toInt(), 0xFF8A8A8A.toInt(), 0xFF3A3A3A.toInt()
        )
        hexField = EditText(this)
        hexField.setTextColor(textColor)
        hexField.setHintTextColor(subColor)
        for (part in colors.toList().chunked(5)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (cl in part) {
                val v = View(this)
                v.background = rr(cl, 22)
                v.setOnClickListener {
                    p.color = cl
                    showColor()
                }
                val lp = LinearLayout.LayoutParams(dp(44), dp(44))
                lp.setMargins(dp(4), dp(8), dp(4), dp(4))
                row.addView(v, lp)
            }
            cColor.addView(row)
        }
        val hexRow = LinearLayout(this)
        hexRow.orientation = LinearLayout.HORIZONTAL
        hexField.hint = "#8E6BE8"
        hexField.setSingleLine()
        hexRow.addView(hexField, LinearLayout.LayoutParams(0, -2, 1f))
        val ok = Button(this)
        ok.text = "Применить"
        ok.isAllCaps = false
        ok.setTextColor(textColor)
        ok.background = rr(Color.parseColor("#2C2C2C"), 12)
        ok.setOnClickListener {
            try {
                p.color = Color.parseColor(hexField.text.toString().trim()) or 0xFF000000.toInt()
                showColor()
            } catch (e: Exception) {
                toast("Нужен код вида #8E6BE8")
            }
        }
        hexRow.addView(ok)
        cColor.addView(hexRow)
        showColor()

        head(col, "Своя картинка")
        val cBg = card(col)
        imgInfo = TextView(this)
        imgInfo.setTextColor(textColor)
        cBg.addView(imgInfo)
        btn(cBg, "Выбрать картинку") {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            startActivityForResult(i, 1)
        }
        btn(cBg, "Убрать картинку") {
            p.bgFile.delete()
            refreshInfo()
        }
        seek(cBg, "Прозрачность клавиш", 25, 100, p.keyAlpha, "%") { p.keyAlpha = it }

        head(col, "Размер клавиатуры и клавиш")
        val cSize = card(col)
        seek(cSize, "Высота клавиатуры", 180, 420, p.kbHeight, " dp") { p.kbHeight = it }
        seek(cSize, "Размер текста клавиш", 14, 30, p.keyTextSize, " sp") { p.keyTextSize = it }
        seek(cSize, "Ширина кнопок (отступ)", 1, 12, p.keyGap, " dp") { p.keyGap = it }
        note(cSize, "Изменения применяются, когда клавиатура откроется заново.")

        head(col, "Автозамена опечаток")
        val cFix = card(col)
        val af = Switch(this)
        af.text = "Исправлять опечатки автоматически"
        af.setTextColor(textColor)
        af.isChecked = p.autoFix
        af.setOnCheckedChangeListener { _, v -> p.autoFix = v }
        cFix.addView(af)
        note(cFix, "Если напечатать слово с опечаткой и нажать пробел, оно заменится на правильное (например, «превет» → «привет»).")

        head(col, "Виброотклик")
        val cVib = card(col)
        val sw = Switch(this)
        sw.text = "Вибрация при нажатии"
        sw.setTextColor(textColor)
        sw.isChecked = p.vib
        sw.setOnCheckedChangeListener { _, v -> p.vib = v }
        cVib.addView(sw)
        seek(cVib, "Сила (длительность)", 5, 60, p.vibMs, " мс") { p.vibMs = it }
        btn(cVib, "Проверить вибрацию") { vibrate(this, p.vibMs) }

        head(col, "Буфер обмена")
        val cClip = card(col)
        val cs = Switch(this)
        cs.text = "Запоминать историю буфера"
        cs.setTextColor(textColor)
        cs.isChecked = p.clipOn
        cs.setOnCheckedChangeListener { _, v -> p.clipOn = v }
        cClip.addView(cs)
        note(cClip, "История хранится на телефоне и не сбрасывается при перезапуске. В клавиатуре нажми «Буфер»: короткое нажатие вставляет запись, долгое удаляет её.")
        clipInfo = TextView(this)
        clipInfo.setTextColor(textColor)
        cClip.addView(clipInfo)
        btn(cClip, "Очистить историю") {
            p.saveClips(emptyList())
            refreshInfo()
        }
        refreshInfo()
        note(col, "Изменения применяются, когда клавиатура открывается в следующий раз.")
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) {
            val u = data?.data ?: return
            saveImage(u)
        }
    }

    private fun saveImage(u: Uri) {
        try {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var s = 1
            while (o.outWidth / s > 1600 || o.outHeight / s > 1600) s *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = s
            val b = contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o2) }
            if (b == null) {
                toast("Не удалось открыть картинку")
                return
            }
            p.bgFile.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            b.recycle()
            refreshInfo()
        } catch (e: Exception) {
            toast("Не удалось сохранить картинку")
        }
    }
}
