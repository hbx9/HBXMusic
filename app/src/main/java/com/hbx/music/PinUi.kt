package com.hbx.music

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Reusable PIN keypad dialog (used by the launcher's Hidden Apps). */
object PinUi {

    private val RED = 0xFFFF1A35.toInt()

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()

    /** Shows the keypad. [onSubmit] returns true to close the dialog, false to clear it and stay. */
    fun ask(act: Activity, title: String, sub: String, onSubmit: (String) -> Boolean) {
        val sb = StringBuilder()
        val dlg = Dialog(act)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(act.dp(20), act.dp(24), act.dp(20), act.dp(14))
        col.background = GradientDrawable().apply {
            setColor(0xFF0F0609.toInt())
            cornerRadius = act.dp(28).toFloat()
            setStroke(act.dp(1), 0x66FF1A35)
        }

        val t = act.label(title, 20f, UI.TEXT, true)
        t.gravity = Gravity.CENTER
        col.addView(t, LinearLayout.LayoutParams(-2, -2))
        val s = act.label(sub, 12f, UI.MUTED)
        s.gravity = Gravity.CENTER
        col.addView(s, LinearLayout.LayoutParams(-2, -2))
        val dots = act.label("·", 30f, RED, true)
        dots.gravity = Gravity.CENTER
        val dl = LinearLayout.LayoutParams(-2, act.dp(54))
        dl.topMargin = act.dp(6)
        col.addView(dots, dl)

        fun refresh() {
            dots.text = if (sb.isEmpty()) "·" else "●  ".repeat(sb.length).trim()
        }

        fun submit() {
            if (sb.length < 4) {
                toast(act, "Kom pokkhe 4 digit dao")
                return
            }
            val close = onSubmit(sb.toString())
            if (close) {
                dlg.dismiss()
            } else {
                sb.setLength(0)
                refresh()
            }
        }

        fun onKey(k: String) {
            if (k == "⌫") {
                if (sb.isNotEmpty()) {
                    sb.setLength(sb.length - 1)
                    refresh()
                }
            } else if (k == "✓") {
                submit()
            } else {
                if (sb.length < 8) {
                    sb.append(k)
                    refresh()
                }
            }
        }

        fun key(k: String): TextView {
            val v = act.label(k, 24f, UI.TEXT, true)
            v.gravity = Gravity.CENTER
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.OVAL
            if (k == "✓") {
                bg.setColor(RED)
            } else {
                bg.setColor(0xFF1D0C12.toInt())
                bg.setStroke(act.dp(1), 0x44FF1A35)
            }
            v.background = bg
            v.isClickable = true
            v.setOnClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onKey(k)
            }
            return v
        }

        val rows = arrayOf(
            arrayOf("1", "2", "3"),
            arrayOf("4", "5", "6"),
            arrayOf("7", "8", "9"),
            arrayOf("⌫", "0", "✓")
        )
        for (r in rows) {
            val row = LinearLayout(act)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER
            for (k in r) {
                val lp = LinearLayout.LayoutParams(act.dp(62), act.dp(62))
                lp.setMargins(act.dp(7), act.dp(6), act.dp(7), act.dp(6))
                row.addView(key(k), lp)
            }
            col.addView(row, LinearLayout.LayoutParams(-2, -2))
        }

        val cancel = act.label("Cancel", 14f, UI.MUTED)
        cancel.gravity = Gravity.CENTER
        cancel.setPadding(act.dp(20), act.dp(12), act.dp(20), act.dp(4))
        cancel.isClickable = true
        cancel.setOnClickListener { dlg.dismiss() }
        col.addView(cancel, LinearLayout.LayoutParams(-2, -2))

        dlg.setContentView(col)
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dlg.window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        dlg.show()
        dlg.window?.setLayout(
            minOf((act.resources.displayMetrics.widthPixels * 0.9f).toInt(), act.dp(340)),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
    }

    /** Create a PIN (enter twice). Calls [done] when saved. */
    fun setup(act: Activity, done: () -> Unit) {
        ask(act, "Set vault PIN", "4 theke 8 digit, tarpor ✓") { first ->
            ask(act, "Confirm PIN", "Ekoi PIN abar dao") { second ->
                if (second == first) {
                    Vault.setPin(act, second)
                    toast(act, "PIN set holo")
                    done()
                    true
                } else {
                    toast(act, "PIN mile nai, abar dao")
                    false
                }
            }
            true
        }
    }

    /** Ask for the existing PIN; [onOk] runs when it is right. */
    fun verify(act: Activity, title: String, onOk: () -> Unit) {
        ask(act, title, "Vault PIN dao") { pin ->
            val left = Vault.lockLeft(act)
            if (left > 0) {
                toast(act, "Ar ${left / 1000 + 1} second pore try koro")
                false
            } else if (Vault.verify(act, pin)) {
                onOk()
                true
            } else {
                val l2 = Vault.lockLeft(act)
                toast(act, if (l2 > 0) "Onek bar vul. ${l2 / 1000 + 1} second wait koro" else "Vul PIN")
                false
            }
        }
    }

    /** PIN gate: creates the PIN on first use, otherwise verifies it. */
    fun gate(act: Activity, onOk: () -> Unit) {
        if (!Vault.hasPin(act)) setup(act, onOk) else verify(act, "Hidden Apps", onOk)
    }

    fun change(act: Activity) {
        if (!Vault.hasPin(act)) {
            setup(act) { }
        } else {
            verify(act, "Ager PIN dao") { setup(act) { } }
        }
    }
}
