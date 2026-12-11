package com.hbx.music

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale

/**
 * A fully working calculator. It is also the secret door to the vault:
 * type your PIN and press "=" and the vault opens. Any other input is just maths.
 */
class CalculatorActivity : Activity() {

    private val sb = StringBuilder()      // expression shown on screen
    private val run = StringBuilder()     // raw digits typed since the last non-digit key
    private var justDone = false
    private var setupStage = 0            // 0 = normal, 1 = choose PIN, 2 = confirm PIN
    private var firstPin = ""
    private var setupNote = ""

    private lateinit var display: TextView
    private lateinit var history: TextView
    private lateinit var hint: TextView

    private val ops = "+−×÷"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("from_music", false) && !Vault.hasPin(this)) setupStage = 1
        build()
        render()
    }

    private fun build() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = screenBg()

        val topFrame = FrameLayout(this)
        topFrame.setPadding(dp(24), dp(16), dp(24), dp(10))

        hint = label("", 12f, UI.GOLD, true)
        hint.gravity = Gravity.CENTER
        hint.visibility = View.GONE
        topFrame.addView(hint, FrameLayout.LayoutParams(-1, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        history = label("", 18f, UI.MUTED)
        history.gravity = Gravity.END
        history.maxLines = 1
        col.addView(history, LinearLayout.LayoutParams(-1, -2))
        display = label("0", 64f, UI.TEXT)
        display.gravity = Gravity.END
        display.maxLines = 1
        display.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        col.addView(display, LinearLayout.LayoutParams(-1, -2))
        topFrame.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        root.addView(topFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val gap = dp(10)
        val size = minOf((resources.displayMetrics.widthPixels - dp(20)) / 4 - gap, dp(88))
        val rows = arrayOf(
            arrayOf("AC", "⌫", "%", "÷"),
            arrayOf("7", "8", "9", "×"),
            arrayOf("4", "5", "6", "−"),
            arrayOf("1", "2", "3", "+"),
            arrayOf("0", ".", "=")
        )
        val pad = LinearLayout(this)
        pad.orientation = LinearLayout.VERTICAL
        pad.gravity = Gravity.CENTER_HORIZONTAL
        pad.setPadding(0, 0, 0, dp(14))
        for (r in rows) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for (t in r) {
                val wide = t == "0"
                row.addView(key(t, size, gap, wide))
            }
            pad.addView(row)
        }
        root.addView(pad, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun key(t: String, size: Int, gap: Int, wide: Boolean): TextView {
        val k = TextView(this)
        k.text = t
        k.gravity = Gravity.CENTER
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (t == "AC") 20f else 28f)
        k.setTextColor(if (t == "=") 0xFF2A1A00.toInt() else UI.TEXT)
        if (t == "=" || ops.indexOf(t) >= 0) k.typeface = Typeface.DEFAULT_BOLD
        k.isClickable = true
        k.isFocusable = false
        val r = size / 2f
        k.background = when {
            t == "=" -> goldGrad(r)
            ops.indexOf(t) >= 0 -> grad(r)
            t == "AC" || t == "⌫" || t == "%" -> glassCard(r, true)
            else -> glassCard(r)
        }
        k.setOnClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            press(t)
        }
        k.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                v.alpha = 0.6f
            } else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                v.alpha = 1f
            }
            false
        }
        val lp = LinearLayout.LayoutParams(if (wide) size * 2 + gap else size, size)
        lp.setMargins(gap / 2, gap / 2, gap / 2, gap / 2)
        k.layoutParams = lp
        return k
    }

    // ---------------- input ----------------

    private fun isErr() = justDone && sb.toString() == "Error"

    private fun clearAll() {
        sb.setLength(0)
        run.setLength(0)
        history.text = ""
        justDone = false
    }

    private fun press(t: String) {
        when (t) {
            "AC" -> {
                clearAll()
                setupNote = ""
            }
            "⌫" -> {
                if (justDone) {
                    clearAll()
                } else if (sb.isNotEmpty()) {
                    sb.setLength(sb.length - 1)
                    run.setLength(0)
                    if (sb.isNotEmpty() && sb.all { it.isDigit() }) run.append(sb)
                }
            }
            "+", "−", "×", "÷" -> op(t[0])
            "%" -> {
                if (!isErr() && sb.isNotEmpty() && (sb.last().isDigit() || sb.last() == '%')) {
                    justDone = false
                    run.setLength(0)
                    sb.append('%')
                }
            }
            "." -> dot()
            "=" -> equalsKey()
            else -> digit(t[0])
        }
        render()
    }

    private fun digit(c: Char) {
        if (justDone) clearAll()
        var n = 0
        var i = sb.length - 1
        while (i >= 0 && (sb[i].isDigit() || sb[i] == '.')) { n++; i-- }
        if (n >= 15) return
        run.append(c)
        if (n == 1 && sb[sb.length - 1] == '0') sb.setLength(sb.length - 1)
        sb.append(c)
    }

    private fun dot() {
        if (justDone) clearAll()
        if (sb.isNotEmpty() && sb.last() == '%') return
        var i = sb.length - 1
        while (i >= 0 && (sb[i].isDigit() || sb[i] == '.')) {
            if (sb[i] == '.') return
            i--
        }
        run.setLength(0)
        if (sb.isEmpty() || !sb.last().isDigit()) sb.append('0')
        sb.append('.')
    }

    private fun op(c: Char) {
        if (isErr()) return
        run.setLength(0)
        if (sb.isEmpty()) {
            if (c == '−') sb.append(c)
            return
        }
        justDone = false
        if (sb.length == 1 && sb[0] == '−') return
        if (ops.indexOf(sb.last()) >= 0) sb.setLength(sb.length - 1)
        sb.append(c)
    }

    private fun openVault() {
        Vault.unlocked = true
        startActivity(Intent(this, HiddenHomeActivity::class.java))
    }

    private fun equalsKey() {
        val raw = sb.toString()

        // ---- hidden PIN logic: only plain digits typed in a row, then "=" ----
        if (!justDone && run.length in 4..8 && raw.isNotEmpty() && raw.all { it.isDigit() }) {
            val pin = run.toString()
            if (setupStage == 1) {
                firstPin = pin
                setupStage = 2
                setupNote = ""
                clearAll()
                return
            }
            if (setupStage == 2) {
                if (pin == firstPin) {
                    Vault.setPin(this, pin)
                    setupStage = 0
                    setupNote = ""
                    clearAll()
                    openVault()
                } else {
                    setupStage = 1
                    firstPin = ""
                    setupNote = "PIN mile nai, abar prothom theke"
                    clearAll()
                }
                return
            }
            if (Vault.hasPin(this) && Vault.lockLeft(this) == 0L && Vault.verify(this, pin)) {
                clearAll()
                openVault()
                return
            }
        }

        // ---- normal calculation ----
        if (raw.isEmpty() || isErr()) return
        var e = raw
        while (e.isNotEmpty() && ops.indexOf(e.last()) >= 0) e = e.dropLast(1)
        if (e.isEmpty()) return
        run.setLength(0)
        try {
            val v = Parser(e).parse()
            val r = fmt(v)
            history.text = "$e ="
            sb.setLength(0)
            sb.append(r)
        } catch (x: Exception) {
            history.text = ""
            sb.setLength(0)
            sb.append("Error")
        }
        justDone = true
    }

    private fun render() {
        val s = if (sb.isEmpty()) "0" else sb.toString()
        display.text = s
        val n = s.length
        val sp = when {
            n <= 8 -> 64f
            n <= 10 -> 52f
            n <= 13 -> 42f
            n <= 17 -> 34f
            else -> 28f
        }
        display.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (setupStage > 0) {
            hint.visibility = View.VISIBLE
            val base = if (setupStage == 1)
                "Vault PIN set koro: 4-8 digit likho, tarpor ="
            else
                "Confirm: ekoi PIN abar likho, tarpor ="
            hint.text = if (setupNote.isEmpty()) base else "$setupNote\n$base"
        } else {
            hint.visibility = View.GONE
        }
    }

    override fun onStop() {
        super.onStop()
        // never leave a typed PIN sitting on screen / in recents
        if (run.length >= 4) {
            clearAll()
            render()
        }
    }

    // ---------------- maths ----------------

    private fun fmt(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return "Error"
        val a = Math.abs(d)
        if (a != 0.0 && (a >= 1e15 || a < 1e-9)) return String.format(Locale.US, "%.6e", d)
        val bd = BigDecimal(d).round(MathContext(12)).stripTrailingZeros()
        val s = if (bd.signum() == 0) "0" else bd.toPlainString()
        return s.replace('-', '−')
    }

    private class Parser(val s: String) {
        var i = 0

        fun parse(): Double {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException("bad")
            return v
        }

        private fun peek(): Char = if (i < s.length) s[i] else ' '

        private fun expr(): Double {
            var v = term()
            while (true) {
                val c = peek()
                if (c == '+') { i++; v += term() }
                else if (c == '−') { i++; v -= term() }
                else return v
            }
        }

        private fun term(): Double {
            var v = factor()
            while (true) {
                val c = peek()
                if (c == '×') {
                    i++
                    v *= factor()
                } else if (c == '÷') {
                    i++
                    val d = factor()
                    if (d == 0.0) throw ArithmeticException("div0")
                    v /= d
                } else return v
            }
        }

        private fun factor(): Double {
            val c = peek()
            if (c == '−') { i++; return -factor() }
            if (c == '+') { i++; return factor() }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            if (st == i) throw IllegalArgumentException("num")
            var v = s.substring(st, i).toDouble()
            while (peek() == '%') { i++; v /= 100.0 }
            return v
        }
    }
}
