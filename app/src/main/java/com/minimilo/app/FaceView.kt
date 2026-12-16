package com.minimilo.app

import android.content.Context
import android.graphics.*
import android.view.Choreographer
import android.view.View
import kotlin.math.*
import kotlin.random.Random

private fun pigment(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
}
private fun halo(x: Float, y: Float, radius: Float, color: Int) =
    RadialGradient(x, y, radius, color, color and 0x00ffffff, Shader.TileMode.CLAMP)

/** Everything in the frame path is reused, including the curves for the lips and eyelids. */
class FaceView(context: Context, val a: Motion) : View(context), Choreographer.FrameCallback {
    private val clock = Choreographer.getInstance()
    private var running = false
    private var previous = 0L
    private var nextFrame = 0L
    private var scale = 1f
    private var cx = 0f
    private var cy = 0f
    private val ink = pigment(0xff302239.toInt())
    private val white = pigment(Color.WHITE)
    private val leaf = pigment(0xff66d8a4.toInt()).apply {
        shader = LinearGradient(0f, -75f, 0f, 4f, 0xffccffb0.toInt(), 0xff3bc696.toInt(), Shader.TileMode.CLAMP)
    }
    private val peach = pigment(Color.WHITE).apply {
        shader = RadialGradient(-38f, -83f, 267f, intArrayOf(0xfffff9e3.toInt(), 0xffffe5c2.toInt(),
            0xffffbc93.toInt(), 0xffec8e89.toInt()), floatArrayOf(0f, .64f, .88f, 1f), Shader.TileMode.CLAMP)
    }
    private val cheek = pigment(Color.WHITE).apply { shader = halo(0f, 0f, 49f, 0xffff6270.toInt()) }
    private val iris = pigment(Color.WHITE).apply {
        shader = LinearGradient(0f, -43f, 0f, 43f, intArrayOf(0xff291f40.toInt(), 0xff453464.toInt(),
            0xff9b80d5.toInt()), floatArrayOf(0f, .66f, 1f), Shader.TileMode.CLAMP)
    }
    private val shade = pigment(Color.WHITE).apply { shader = halo(0f, 0f, 186f, 0xa0000011.toInt()) }
    private val glows = arrayOf(halo(0f, 0f, 412f, 0xffff344a.toInt()), halo(0f, 0f, 390f, 0xff21fcb2.toInt()),
        halo(0f, 0f, 414f, 0xff4936ff.toInt()))
    private val sky = pigment(Color.WHITE)
    private val dot = pigment(Color.WHITE)
    private val line = Path()
    private val skin = Path().apply {
        moveTo(0f, -172f)
        cubicTo(114f, -172f, 189f, -105f, 202f, 9f)
        cubicTo(216f, 121f, 125f, 163f, 0f, 163f)
        cubicTo(-125f, 163f, -216f, 121f, -202f, 9f)
        cubicTo(-189f, -105f, -114f, -172f, 0f, -172f)
        close()
    }
    private val blade = Path().apply {
        moveTo(0f, 0f)
        cubicTo(-7f, -49f, 47f, -80f, 78f, -69f)
        cubicTo(85f, -34f, 49f, 12f, 0f, 0f)
        close()
    }
    private val spiralPath = Path().apply {
        moveTo(0f, 0f)
        for (i in 1..94) {
            val r = .35f * i
            lineTo(r * cos(i * .17f), r * sin(i * .17f))
        }
    }
    private val heart = Path().apply {
        moveTo(0f, .92f)
        cubicTo(-2.28f, -.52f, -.42f, -1.54f, 0f, -.58f)
        cubicTo(.42f, -1.54f, 2.28f, -.52f, 0f, .92f)
    }
    private val star = Path().apply {
        moveTo(0f, -1.08f)
        quadTo(.18f, -.16f, 1f, 0f)
        quadTo(.16f, .17f, 0f, 1.08f)
        quadTo(-.16f, .17f, -1f, 0f)
        quadTo(-.18f, -.16f, 0f, -1.08f)
    }
    private val drop = Path().apply {
        moveTo(0f, -1.2f)
        cubicTo(.25f, -.61f, .72f, -.14f, .72f, .32f)
        cubicTo(.72f, 1.29f, -.72f, 1.29f, -.72f, .32f)
        quadTo(-.72f, -.21f, 0f, -1.2f)
    }
    private val dust = FloatArray(42 * 3).also {
        val r = Random(703)
        for (i in it.indices) it[i] = r.nextFloat()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        scale = min(w / 554f, h / 875f)
        cx = w * .5f
        cy = h * .48f
    }
    fun boop(x: Float, y: Float) = a.boop((x - cx) / scale, (y - cy) / scale)
    fun onHead(x: Float, y: Float) = abs(x - cx) < 225f * scale && (y - cy) / scale in -268f..52f
    fun play() {
        if (running) return
        running = true
        previous = 0
        nextFrame = 0
        clock.postFrameCallback(this)
    }
    fun pause() {
        running = false
        clock.removeFrameCallback(this)
    }
    override fun onDetachedFromWindow() { pause(); super.onDetachedFromWindow() }
    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val elapsed = frameTimeNanos - previous
        if (frameTimeNanos + 750_000L >= nextFrame) {
            // Carry fractional refresh intervals on 90/120/144 Hz panels without catch-up bursts.
            if (nextFrame == 0L || elapsed > 45_000_000L) nextFrame = frameTimeNanos
            nextFrame += 16_666_667L
            if (nextFrame < frameTimeNanos) nextFrame = frameTimeNanos + 16_666_667L
            a.advance(if (previous == 0L) .016f else elapsed * 1e-9f)
            previous = frameTimeNanos
            invalidate()
        }
        clock.postFrameCallback(this)
    }
    private fun stroke(color: Int, thickness: Float): Paint {
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = thickness
        ink.color = color
        return ink
    }
    private fun fill(color: Int): Paint {
        ink.style = Paint.Style.FILL
        ink.color = color
        return ink
    }
    override fun onDraw(c: Canvas) {
        val t = a.time
        c.drawColor(0xff0d1022.toInt())
        c.save()
        c.translate(cx, cy)
        c.scale(scale, scale)
        for (i in 0..2) {
            sky.shader = glows[i]
            val strength = when (i) { 0 -> a.red.value; 1 -> a.green.value; else -> a.blue.value }
            sky.alpha = (strength * a.light.value).toInt().coerceIn(0, 255)
            c.drawCircle(0f, 0f, 415f, sky)
        }
        for (i in dust.indices step 3) {
            val z = dust[i + 2]
            dot.alpha = (77f + 45f * sin(t * (1f + z) + i)).toInt()
            c.drawCircle((dust[i] - .5f) * width / scale, (dust[i + 1] - .5f) * height / scale + 6f * sin(t + i),
                .65f + 1.42f * z, dot)
        }
        c.save()
        c.translate(0f, 208f)
        c.scale(1f + .006f * a.bob.value, .142f)
        c.drawCircle(0f, 0f, 186f, shade)
        c.restore()
        if (a.ripple.value > .01f) for (i in 0..1) {
            val f = (t * .88f + i * .5f) % 1f
            val ring = stroke(0xff93ffd9.toInt(), 3.1f - f)
            ring.alpha = (a.ripple.value * 182f * (1f - f)).toInt().coerceIn(0, 255)
            c.drawCircle(0f, 0f, 207f + 65f * f, ring)
        }
        c.save()
        c.translate(0f, a.bob.value)
        c.rotate(a.turn.value + a.tilt.value)
        c.scale(a.sx.value, a.sy.value)
        sprout(c)
        c.drawPath(skin, peach)
        c.drawPath(skin, stroke(0x7cfff7df, 3.2f))
        c.drawArc(-169f, -153f, 174f, 162f, 214f, 25f, false, stroke(0x91ffffff.toInt(), 8f))
        c.drawCircle(-56f, -142f, 3.2f, fill(0x99ffffff.toInt()))
        for (side in -1..1 step 2) {
            c.save()
            c.translate(side * 126f, 51f - 14f * a.cheek.value)
            cheek.alpha = (a.blush.value * 255f).toInt().coerceIn(0, 255)
            c.scale(1.14f, .64f)
            c.drawCircle(0f, 0f, 49f, cheek)
            for (j in -1..1) c.drawLine(j * 12f - 2f, 6f, j * 12f + 2f, -5f, stroke(0x8af96363.toInt(), 3.4f))
            c.restore()
            eye(c, side, if (side == -1) a.left.value else a.right.value)
        }
        mouth(c)
        c.restore()
        if (a.dots.value > .01f) for (i in 0..2) {
            val f = .5f + .5f * sin(5.6f * t - i * 1.4f)
            dot.alpha = (a.dots.value * (77 + f * 165)).toInt().coerceIn(0, 255)
            c.drawCircle(91f + i * 31f, -206f - f * 13f, 7f + f * 3f, dot)
        }
        for (m in a.particles.pool) if (m.alive) particle(c, m)
        c.restore()
    }
    private fun sprout(c: Canvas) {
        c.save()
        c.translate(0f, -149f)
        c.rotate(a.tuft.value)
        val reach = 57f + 22f * a.perk.value
        line.rewind()
        line.moveTo(0f, 0f)
        line.quadTo(-12f, -34f, 3f, -reach)
        c.drawPath(line, stroke(0xff53bd91.toInt(), 13f))
        c.translate(3f, -reach)
        for (i in 0..1) {
            c.save()
            if (i == 0) { c.scale(-.86f, .79f); c.rotate(19f) }
            c.rotate(-a.perk.value * 12f + a.tuft.value * .13f)
            c.drawPath(blade, leaf)
            line.rewind()
            line.moveTo(6f, -6f)
            line.quadTo(19f, -33f, 52f, -48f)
            c.drawPath(line, stroke(0x91e0ffbd.toInt(), 5f))
            c.restore()
        }
        c.restore()
    }
    private fun eye(c: Canvas, side: Int, opened: Float) {
        val openness = opened.coerceIn(0f, 1.05f)
        val size = a.eyeSize.value
        c.save()
        c.translate(side * 83f, -11f - 4f * a.cheek.value)
        c.scale(size, size)
        val angle = a.brow.value
        line.rewind()
        line.moveTo(-17f * side, -65f + angle * .55f)
        line.quadTo(0f, -76f, 17f * side, -68f - angle * .54f)
        c.drawPath(line, stroke(0x99583542.toInt(), 5.4f))
        if (openness > .025f) {
            c.save()
            c.scale(1f, openness)
            c.drawOval(-44f, -49f, 44f, 49f, fill(0xfffff9ef.toInt()))
            c.translate(8.3f * a.pupilX.value, 6.8f * a.pupilY.value)
            val dizzy = a.spiral.value.coerceIn(0f, 1f)
            iris.alpha = (255 * (1f - dizzy)).toInt()
            c.drawOval(-36f, -42f, 36f, 42f, iris)
            if (dizzy < .995f) {
                val pupil = fill(0xff1b1931.toInt())
                pupil.alpha = iris.alpha
                c.drawOval(-29f, -36f, 29f, 28f, pupil)
                white.alpha = iris.alpha
                c.drawCircle(-12f, -21f, 11f, white)
                c.drawCircle(10f, -5f, 4.8f, white)
                white.alpha = iris.alpha / 2
                c.drawCircle(13f, 28f, 3f, white)
            }
            if (dizzy > .005f) {
                c.rotate(a.time * 260f * side)
                val swirl = stroke(0xff39294e.toInt(), 6.5f)
                swirl.alpha = (255 * dizzy).toInt()
                c.drawPath(spiralPath, swirl)
            }
            c.restore()
        }
        if (openness < .6f) {
            val arc = stroke(0xff362338.toInt(), 8f)
            arc.alpha = (255f * (1f - openness / .6f)).toInt()
            line.rewind()
            line.moveTo(-33f, 6f)
            line.quadTo(0f, -27f + 9f * openness, 33f, 6f)
            c.drawPath(line, arc)
        }
        c.restore()
    }
    private fun mouth(c: Canvas) {
        c.save()
        c.translate(0f, 43f - 5f * a.cheek.value)
        val w = 23f * a.mouthWidth.value
        val bend = 24f * a.curve.value
        val h = 42f * a.mouthOpen.value.coerceIn(0f, 1.1f)
        val wave = 13f * a.wave.value * sin(a.time * 10f)
        line.rewind()
        line.moveTo(-w, 0f)
        line.cubicTo(-w * .4f, bend + wave - .38f * h, w * .4f, bend - wave - .38f * h, w, 0f)
        line.cubicTo(.82f * w, bend + 1.17f * h - wave, -.82f * w, bend + 1.17f * h + wave, -w, 0f)
        c.drawPath(line, fill(0xff622943.toInt()))
        c.drawPath(line, stroke(0xff462137.toInt(), 5.7f))
        if (h > 6f) {
            c.save()
            c.clipPath(line)
            val y = .75f * bend + .85f * h
            c.drawOval(-w * .83f, y - h * .46f, w * .83f, y + h * .39f, fill(0xffff8593.toInt()))
            c.restore()
        }
        c.restore()
    }
    private fun particle(c: Canvas, m: Mote) {
        val phase = m.age / m.life
        val s = m.size * min(1f, phase * 8f) * (1.15f - .38f * phase)
        val p = fill(when (m.kind) {
            Fleck.HEART -> 0xffff7399.toInt()
            Fleck.STAR -> 0xffffd76d.toInt()
            Fleck.GLINT -> 0xfffff9ce.toInt()
            Fleck.DROP -> 0xff7fdeff.toInt()
            Fleck.SLEEP -> 0xffadbfff.toInt()
            Fleck.NOTE -> 0xff8bffc9.toInt()
        })
        p.alpha = (255f * min(1f, (1f - phase) * 3f)).toInt().coerceIn(0, 255)
        c.save()
        c.translate(m.x, m.y)
        c.scale(s, s)
        c.rotate(57.296f * m.angle)
        when (m.kind) {
            Fleck.HEART -> c.drawPath(heart, p)
            Fleck.GLINT, Fleck.STAR -> c.drawPath(star, p)
            Fleck.DROP -> c.drawPath(drop, p)
            Fleck.NOTE -> {
                c.drawOval(-.74f, .18f, .15f, .88f, p)
                p.strokeWidth = .23f
                c.drawLine(.07f, .5f, .07f, -.93f, p)
                c.drawLine(.07f, -.93f, .7f, -.64f, p)
            }
            Fleck.SLEEP -> {
                p.strokeWidth = .27f
                c.drawLine(-.55f, -.62f, .55f, -.62f, p)
                c.drawLine(.55f, -.62f, -.55f, .62f, p)
                c.drawLine(-.55f, .62f, .55f, .62f, p)
            }
        }
        c.restore()
    }
}
