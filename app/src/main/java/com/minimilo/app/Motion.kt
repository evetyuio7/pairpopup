package com.minimilo.app

import kotlin.math.*
import kotlin.random.Random

/** Stable, sub-stepped semi-implicit integration. All rates use seconds. */
class Spring(initial: Float = 0f, private val speed: Float = 19f, private val damping: Float = .69f) {
    var value = initial
        private set
    var velocity = 0f
    var target = initial
    fun advance(dt: Float) {
        val steps = max(1, ceil(dt * speed * 3.2f).toInt())
        val h = dt / steps
        repeat(steps) {
            velocity += (speed * speed * (target - value) - 2 * damping * speed * velocity) * h
            value += velocity * h
        }
    }
}

enum class Mood { IDLE, HAPPY, TALKING, LISTENING, THINKING, SAD, DIZZY, INVERTED, SURPRISED, SLEEPY, WAKING }
enum class Trick { HUM, YAWN, TWITCH, SIGH, LOOK }
enum class Fleck { HEART, STAR, NOTE, SLEEP, DROP, GLINT }

class Mote {
    var kind = Fleck.GLINT
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var angle = 0f
    var spin = 0f
    var age = 0f
    var life = 0f
    var size = 0f
    var orbit = false
    val alive get() = age < life
}

/** Local coordinates are relative to the centre of a 400-unit wide character. */
class Motes(private val random: Random) {
    val pool = Array(52) { Mote() }
    private var next = 0
    fun emit(kind: Fleck, x: Float, y: Float, count: Int = 1, orbit: Boolean = false) {
        repeat(count) { index ->
            val m = pool[next]
            next = (next + 1) % pool.size
            val burst = kind == Fleck.GLINT || kind == Fleck.STAR
            val angle = (index + random.nextFloat() * .4f) * 6.283f / count
            m.kind = kind
            m.orbit = orbit
            m.age = 0f
            m.life = when {
                orbit -> 2.2f
                burst -> .5f + random.nextFloat() * .4f
                else -> 1.2f + random.nextFloat() * .85f
            }
            m.x = x
            m.y = y
            m.vx = if (burst) cos(angle) * (100 + 120 * random.nextFloat()) else (random.nextFloat() - .5f) * 88f
            m.vy = when {
                kind == Fleck.DROP -> 62f
                burst -> sin(angle) * 166f - 66f
                else -> -65f - random.nextFloat() * 42f
            }
            m.angle = if (orbit) angle else random.nextFloat() - .5f
            m.spin = if (orbit) 5f else (random.nextFloat() - .5f) * if (burst) 8f else 1.3f
            m.size = if (burst) 6 + random.nextFloat() * 12f else 12 + random.nextFloat() * 9f
        }
    }
    fun step(dt: Float) {
        for (m in pool) if (m.alive) {
            m.age += dt
            m.angle += dt * m.spin
            if (m.orbit) {
                m.x = 172f * cos(m.angle)
                m.y = -188f + 29f * sin(m.angle)
            } else {
                m.vy += dt * when (m.kind) {
                    Fleck.GLINT, Fleck.STAR, Fleck.DROP -> 205f
                    else -> -20f
                }
                m.x += (m.vx + 15f * sin(6f * m.age + m.angle)) * dt
                m.y += m.vy * dt
            }
        }
    }
}

private data class Pose(
    val lids: Float = 1f, val size: Float = 1f, val brow: Float = 0f,
    val open: Float = .05f, val smile: Float = .62f, val width: Float = 1f,
    val lift: Float = 0f, val flush: Float = .58f, val lean: Float = 0f,
    val stretch: Float = 0f, val color: Int = 0x6153b1, val light: Float = .52f
)

class Motion(private val rng: Random = Random.Default) {
    private val channels = ArrayList<Spring>()
    private fun track(v: Float = 0f, speed: Float = 19f, drag: Float = .69f) =
        Spring(v, speed, drag).also { channels.add(it) }

    val left = track(1f, 71f, .85f)
    val right = track(1f, 71f, .85f)
    val eyeSize = track(1f)
    val pupilX = track(0f, 23f)
    val pupilY = track(0f, 23f)
    val brow = track()
    val mouthOpen = track(.05f, 41f, .76f)
    val curve = track(.62f)
    val mouthWidth = track(1f)
    val cheek = track()
    val blush = track(.58f)
    val sx = track(1f, 18f, .5f)
    val sy = track(1f, 18f, .5f)
    val tilt = track(0f, 13f)
    val bob = track(0f, 15f, .58f)
    val tuft = track(0f, 18f, .37f)
    val turn = track(0f, 7f, .66f)
    val spiral = track()
    val ripple = track()
    val wave = track()
    val dots = track()
    val perk = track()
    val red = track(97f, 5f)
    val green = track(83f, 5f)
    val blue = track(177f, 5f)
    val light = track(.52f, 5f)
    val particles = Motes(rng)
    private val poses = mapOf(
        Mood.IDLE to Pose(),
        Mood.HAPPY to Pose(.86f, 1.02f, -6f, .38f, 1f, 1.32f, .8f, .88f, -5f, -.03f, 0xff935f, .57f),
        Mood.TALKING to Pose(1f, 1.03f, -4f, .35f, .72f, 1.2f, .25f, .68f, color = 0x866afa),
        Mood.LISTENING to Pose(1f, 1.16f, -11f, .17f, .28f, .74f, .15f, .55f, 10f, .035f, 0x37ceb0, .5f),
        Mood.THINKING to Pose(.94f, 1f, 8f, .27f, .02f, .54f, .05f, .4f, -9f, 0f, 0x557ced),
        Mood.SAD to Pose(.76f, 1.04f, 16f, .08f, -.86f, .85f, .08f, .35f, 6f, -.04f, 0x527aca, .37f),
        Mood.DIZZY to Pose(1f, 1.09f, 14f, .41f, -.35f, 1.2f, .06f, .8f, color = 0xad6bf1),
        Mood.INVERTED to Pose(1f, 1f, 15f, .16f, -.49f, 1.17f, .04f, .8f, color = 0x418db8),
        Mood.SURPRISED to Pose(1f, 1.21f, -17f, .61f, .04f, .72f, .16f, .74f, 3f, .08f, 0xffb161),
        Mood.SLEEPY to Pose(.19f, .9f, 5f, .1f, .32f, .73f, .1f, .37f, 7f, -.075f, 0x345fc1, .27f),
        Mood.WAKING to Pose(.02f, 1f, -6f, .95f, .11f, .92f, .6f, .65f, -3f, .16f, 0xf5a55c)
    )
    var mood = Mood.IDLE
        private set
    var time = 0f
        private set
    var listening = false
    var thinking = false
    var sad = false
    var talking = false
    var gravityX = 0f
    var gravityY = 0f
    var gyro = 0f
    var inverted = false
        private set
    private var lastTouch = 0f
    private var wakeAt = -10f
    private var shakeAt = -10f
    private var tapAt = -10f
    private var strokedAt = -10f
    private var winkUntil = 0f
    private var affection = 0f
    private var stroke = 0f
    private var nextBlink = 2.4f
    private var blinkAt = -1f
    private var nextLook = 1.5f
    private var gazeX = 0f
    private var gazeY = 0f
    private var trick = Trick.TWITCH
    private var trickAt = -5f
    private var nextTrick = 6f
    private var nextParticle = 0f
    private var speechPulse = 0f
    private var noise = 0f
    private var nextNoise = 0f
    private var askSleep = false
    private var wasSpeaking = false
    fun touch(): Boolean {
        val wasAsleep = mood == Mood.SLEEPY && time - wakeAt > 1.3f
        lastTouch = time
        askSleep = false
        if (wasAsleep) {
            wakeAt = time
            nextBlink = time + 1.33f
            bob.velocity = -140f
            tuft.velocity = 130f
        }
        return wasAsleep
    }
    fun sleep() { askSleep = true; thinking = false }
    fun word() { speechPulse = 1f }
    fun boop(x: Float, y: Float) {
        touch()
        tapAt = time
        sy.velocity = 2.9f
        sx.velocity = -1.9f
        tuft.velocity = 200f
        if (rng.nextInt(4) == 0) winkUntil = time + .62f
        particles.emit(Fleck.GLINT, x, y, 11)
        particles.emit(Fleck.STAR, x, y, 5)
    }
    fun pet(direction: Float) {
        touch()
        strokedAt = time
        stroke = direction.coerceIn(-1f, 1f)
        affection = min(1f, affection + .21f)
        tuft.velocity += stroke * 145f
        particles.emit(Fleck.HEART, rng.nextFloat() * 195 - 97, -142f, if (affection > .55f) 3 else 1)
    }
    fun shake(): Boolean {
        if (time - shakeAt < 2.7f) return false
        touch()
        shakeAt = time
        tilt.velocity = 315f
        particles.emit(Fleck.STAR, 0f, 0f, 6, true)
        return true
    }
    fun flip(on: Boolean): Boolean {
        if (on == inverted) return false
        inverted = on
        touch()
        if (on) particles.emit(Fleck.DROP, 151f, -65f, 2)
        return on
    }
    private fun lids(sleepy: Boolean): Float {
        if (time >= nextBlink) {
            blinkAt = time
            nextBlink = time + if (rng.nextInt(6) == 0 && !sleepy) .225f else 2f + rng.nextFloat() * 3f
        }
        val age = (time - blinkAt) / if (sleepy) 3.2f else 1f
        val w = time - wakeAt
        return when {
            w in .75f.. .82f || w in 1f..1.075f -> 0f
            age < .056f -> 0f
            age < .12f -> (age - .056f) / .064f
            else -> 1f
        }
    }

    fun advance(delta: Float) {
        val dt = delta.coerceIn(0f, .06f)
        time += dt
        val t = time
        val tapped = t - tapAt
        val shaken = t - shakeAt
        val pet = (1f - (t - strokedAt - .18f) / .85f).coerceIn(0f, 1f)
        affection = max(0f, affection - .13f * dt)
        if (talking && !wasSpeaking && mood == Mood.SLEEPY) touch()
        wasSpeaking = talking
        if (listening || talking || thinking) lastTouch = t
        mood = when {
            shaken < 2.12f -> Mood.DIZZY
            inverted -> Mood.INVERTED
            t - wakeAt < .64f -> Mood.WAKING
            listening -> Mood.LISTENING
            tapped < .34f -> Mood.SURPRISED
            pet > .18f -> Mood.HAPPY
            talking -> Mood.TALKING
            thinking -> Mood.THINKING
            sad -> Mood.SAD
            askSleep || t - lastTouch >= 120f -> Mood.SLEEPY
            tapped < 1.45f || affection > .16f -> Mood.HAPPY
            else -> Mood.IDLE
        }
        val p = poses.getValue(mood)
        val sleepy = mood == Mood.SLEEPY
        val dizzy = mood == Mood.DIZZY
        if (t >= nextLook) {
            val centre = rng.nextInt(3) == 0
            gazeX = if (centre) 0f else rng.nextFloat() * 1.6f - .8f
            gazeY = if (centre) 0f else rng.nextFloat() - .5f
            nextLook = t + 1.5f + rng.nextFloat() * 2.8f
        }
        if (mood != Mood.IDLE) trickAt = -5f
        if (t >= nextTrick && mood == Mood.IDLE) {
            trick = Trick.entries[rng.nextInt(Trick.entries.size)]
            trickAt = t
            nextTrick = t + 6f + rng.nextFloat() * 11f
        }
        val u = (t - trickAt) / 2.05f
        val envelope = if (u in 0f..1f) sin(u * 3.14159f) else 0f
        val hum = if (trick == Trick.HUM) envelope else 0f
        val yawn = if (trick == Trick.YAWN) envelope else 0f
        val sigh = if (trick == Trick.SIGH) envelope else 0f
        val look = if (trick == Trick.LOOK) envelope * sin(6.28f * u) else 0f
        val twitch = if (trick == Trick.TWITCH) envelope * sin(25f * t) else 0f
        val breath = sin(t * if (sleepy) 1.55f else 2.28f)
        val wobble = if (dizzy) sin(18f * shaken) * 23f * exp(-.74f * shaken)
            else if (shaken < 2.58f) sin(43f * (shaken - 2.12f)) * 14f else 0f
        val squeeze = if (tapped in .053f.. .186f) .21f else 0f
        val blink = lids(sleepy)
        val openness = p.lids * blink * (1f - max(pet, max(yawn, sigh)).coerceIn(0f, 1f))
        left.target = if (t < winkUntil && tapped > .39f) 0f else openness
        right.target = openness
        eyeSize.target = p.size
        pupilX.target = when {
            listening -> 0f
            thinking -> -.79f
            inverted -> sin(t * 3.6f)
            else -> (gazeX + gravityX * .85f + look * 1.4f).coerceIn(-1f, 1f)
        }
        pupilY.target = when {
            listening -> 0f
            thinking -> -.82f
            inverted -> cos(t * 3.6f)
            else -> (gazeY + gravityY * .58f).coerceIn(-1f, 1f)
        }
        if (t > nextNoise) {
            noise = rng.nextFloat()
            nextNoise = t + .055f + noise * .09f
        }
        speechPulse = max(0f, speechPulse - 6f * dt)
        val accent = if (talking) .5f + .5f * sin(11f * t + sin(4f * t)) else 0f
        brow.target = p.brow - accent * 6f - look * 7f
        mouthOpen.target = if (talking) (.26f + .21f * sin(t * 27f + sin(t * 7f)) +
            .14f * sin(16f * t) + .26f * noise + .24f * speechPulse).coerceIn(.045f, 1f)
            else max(p.open, yawn * .95f)
        curve.target = p.smile + sigh * .36f - yawn * .55f
        mouthWidth.target = p.width + accent * .19f - .25f * yawn
        cheek.target = p.lift + sigh * .8f + pet * .28f
        blush.target = p.flush + affection * .32f
        val stretch = p.stretch + .022f * breath + .13f * yawn - squeeze - pet * (.07f + .085f * affection)
        sx.target = 1f - .72f * stretch + abs(stroke) * pet * .048f
        sy.target = 1f + stretch
        bob.target = -7f * breath + squeeze * 128f - 6f * accent + 9f * pet - 18f * yawn + 8f * sigh
        tilt.target = p.lean + gravityX * 13f + gyro * 2f + wobble + hum * 10f * sin(t * 8f) + look * 19f + stroke * pet * 12f
        turn.target = if (inverted) 180f else 0f
        tuft.target = -tilt.target * .56f + sin(3.3f * t) * 4f + 28f * twitch + pet * 22f * sin(16f * t)
        spiral.target = if (dizzy) 1f else 0f
        wave.target = if (inverted) 1f else 0f
        ripple.target = if (listening) 1f else 0f
        perk.target = ripple.target
        dots.target = if (mood == Mood.THINKING) 1f else 0f
        val color = if (pet > 0f) 0xff6297 else p.color
        red.target = (color shr 16).toFloat()
        green.target = (color shr 8 and 255).toFloat()
        blue.target = (color and 255).toFloat()
        light.target = p.light
        if (t >= nextParticle) {
            if (sleepy) {
                particles.emit(Fleck.SLEEP, 117f, -148f)
                nextParticle = t + .78f
            } else if (hum > .1f) {
                particles.emit(Fleck.NOTE, -132f, -131f)
                nextParticle = t + .35f
            }
        }
        for (i in channels.indices) channels[i].advance(dt)
        particles.step(dt)
    }
}
