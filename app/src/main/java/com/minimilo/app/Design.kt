package com.minimilo.app

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.*
import android.widget.*

const val NIGHT = 0xff0d1022.toInt()
const val CARD = 0xff1a2039.toInt()
const val EDGE = 0xff323951.toInt()
const val TEXT = 0xfff8f6ff.toInt()
const val SOFT = 0xffb9bfd7.toInt()
const val MINT = 0xff92f1cc.toInt()
const val PEACH = 0xffffc6a0.toInt()

fun Context.dp(n: Int) = (resources.displayMetrics.density * n + .5f).toInt()
fun Context.box(tint: Int, radius: Int = 19, edge: Int = 0) = GradientDrawable().apply {
    cornerRadius = dp(radius).toFloat()
    setColor(tint)
    if (edge != 0) setStroke(dp(1), edge)
}
fun Context.label(s: String, size: Int = 15, tint: Int = TEXT, heavy: Boolean = false) = TextView(this).apply {
    text = s
    textSize = size.toFloat()
    typeface = Typeface.create(if (heavy) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    setTextColor(tint)
    setLineSpacing(0f, 1.09f)
}
fun <V : View> LinearLayout.put(v: V, space: Int = 10): V {
    addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(space) })
    return v
}
fun LinearLayout.note(s: String, size: Int = 14, color: Int = SOFT, gap: Int = 8) =
    put(context.label(s, size, color), gap)
fun LinearLayout.section(s: String) = put(context.label(s.uppercase(), 11, MINT, true).apply { letterSpacing = .15f }, 23)
fun LinearLayout.card(): LinearLayout {
    val c = context
    return put(LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = c.box(CARD, 24, EDGE)
        setPadding(c.dp(18), c.dp(13), c.dp(18), c.dp(20))
    }, 16)
}
fun LinearLayout.action(s: String, primary: Boolean = false, onClick: () -> Unit): TextView {
    val c = context
    return put(c.label(s, 16, if (primary) NIGHT else TEXT, true).apply {
        gravity = Gravity.CENTER
        setPadding(c.dp(14), c.dp(15), c.dp(14), c.dp(15))
        background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x37ffffff),
            c.box(if (primary) MINT else 0xff282f4c.toInt(), 17), null)
        isFocusable = true
        setOnClickListener { onClick() }
    }, 12)
}
fun LinearLayout.input(placeholder: String, initial: String = "", multi: Boolean = false): EditText {
    val c = context
    return put(EditText(c).apply {
        setText(initial)
        hint = placeholder
        setTextColor(TEXT)
        setHintTextColor(SOFT)
        textSize = 16f
        setSingleLine(!multi)
        if (multi) { minLines = 2; maxLines = 5; gravity = Gravity.TOP }
        background = c.box(NIGHT, 16, EDGE)
        setPadding(c.dp(14), c.dp(15), c.dp(14), c.dp(15))
    })
}
fun LinearLayout.toggle(title: String, initial: Boolean, changed: (Boolean) -> Unit): Switch {
    val c = context
    return put(Switch(c).apply {
        text = title
        textSize = 16f
        setTextColor(TEXT)
        minHeight = c.dp(48)
        isChecked = initial
        setOnCheckedChangeListener { _, checked -> changed(checked) }
    }, 5)
}

fun Activity.page(eyebrow: String, title: String): LinearLayout {
    val a = this
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        isFocusableInTouchMode = true
        setPadding(dp(23), dp(23), dp(23), dp(44))
    }
    val scroll = ScrollView(this).apply {
        isFillViewport = true
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xff1c2244.toInt(), NIGHT, NIGHT))
        addView(content)
    }
    val header = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
    header.addView(ImageView(a).apply { setImageResource(R.drawable.sprout) }, dp(38), dp(38))
    header.addView(label(eyebrow.uppercase(), 12, MINT, true).apply { letterSpacing = .15f; setPadding(dp(13), 0, 0, 0) })
    content.put(header, 0)
    content.put(label(title, 34, TEXT, true).apply { letterSpacing = -.035f }, 17)
    setContentView(scroll)
    return content
}

/** Small line illustrations for the one-time role chooser. */
private class DeviceGlyph(c: Context, private val toy: Boolean, private val gmail: Boolean) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (gmail) 0xffc5b5ff.toInt() else if (toy) PEACH else MINT
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.6f
    }
    override fun onDraw(canvas: Canvas) {
        canvas.scale(width / 60f, height / 60f)
        p.style = Paint.Style.STROKE
        canvas.drawRoundRect(14f, 6f, 46f, 54f, 8f, 8f, p)
        canvas.drawLine(26f, 48f, 34f, 48f, p)
        if (gmail) {
            canvas.drawRoundRect(19f, 20f, 41f, 36f, 2f, 2f, p)
            canvas.drawLine(20f, 21f, 30f, 29f, p)
            canvas.drawLine(30f, 29f, 40f, 21f, p)
        } else if (toy) {
            canvas.drawArc(25f, 26f, 35f, 35f, 25f, 130f, false, p)
            p.style = Paint.Style.FILL
            canvas.drawOval(20f, 21f, 26f, 29f, p)
            canvas.drawOval(34f, 21f, 40f, 29f, p)
        } else {
            canvas.drawArc(18f, 20f, 42f, 44f, 220f, 100f, false, p)
            canvas.drawArc(23f, 26f, 37f, 40f, 220f, 100f, false, p)
            p.style = Paint.Style.FILL
            canvas.drawCircle(30f, 34f, 2.6f, p)
        }
    }
}
fun LinearLayout.role(toy: Boolean, gmail: Boolean = false, onChoose: () -> Unit) {
    val c = context
    val row = LinearLayout(c).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = c.box(if (gmail) 0xff272443.toInt() else if (toy) 0xff30283b.toInt() else 0xff142f38.toInt(), 26,
            if (gmail) 0xff514779.toInt() else if (toy) 0xff594053.toInt() else 0xff26504d.toInt())
        setPadding(c.dp(11), c.dp(21), c.dp(16), c.dp(21))
        isFocusable = true
        setOnClickListener { onChoose() }
    }
    row.addView(DeviceGlyph(c, toy, gmail), c.dp(60), c.dp(60))
    val col = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(c.dp(7), 0, c.dp(8), 0)
    }
    col.put(c.label(if (gmail) "Gmail Milo" else if (toy) "Toy mode" else "Bridge mode", 22, if (gmail) 0xffc5b5ff.toInt() else if (toy) PEACH else MINT, true), 0)
    col.note(if (gmail) "Talk to Milo by email on this phone." else if (toy) "The animated face on your desk phone." else "Send messages from your main phone.", gap = 4)
    row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
    row.addView(c.label("›", 29, SOFT))
    put(row, 16)
}
