package dev.ehssan.havenothing

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * A small, self-contained one-tap arcade game: tap to jump over incoming spikes, grab the
 * gold orbs for bonus points, and see how far you get before you hit something. Everything is
 * drawn with Canvas shapes (no image assets), and it runs its own frame loop via Choreographer
 * so it doesn't need a game engine dependency.
 */
class GameView(context: Context) : View(context), Choreographer.FrameCallback {

    // ---- tunables ----
    private val gravity = 2600f
    private val jumpVelocity = -1150f
    private val maxJumps = 2
    private val baseSpeed = 560f
    private val maxSpeed = 1500f
    private val speedPerScore = 2.2f
    private val obstacleGapMin = 420f
    private val obstacleGapMax = 780f
    private val coinChance = 0.55f

    private enum class State { READY, PLAYING, OVER }
    private var state = State.READY

    private var w = 0f
    private var h = 0f
    private var groundY = 0f

    // player
    private var playerX = 0f
    private var playerY = 0f
    private var playerR = 0f
    private var velocityY = 0f
    private var jumpsUsed = 0
    private var squash = 1f
    private var rotation = 0f

    private data class Obstacle(var x: Float, val w: Float, val h: Float)
    private data class Coin(var x: Float, var y: Float, val r: Float, var collected: Boolean = false, var pop: Float = 0f)
    private data class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float)
    private data class Star(var x: Float, val y: Float, val r: Float, val speedFactor: Float)

    private val obstacles = mutableListOf<Obstacle>()
    private val coins = mutableListOf<Coin>()
    private val particles = mutableListOf<Particle>()
    private val stars = mutableListOf<Star>()

    private var distanceToNextObstacle = 0f
    private var speed = baseSpeed
    private var score = 0f
    private var best = 0
    private var flash = 0f

    private var lastFrameNs = 0L

    private val prefs = context.getSharedPreferences("game_prefs", Context.MODE_PRIVATE)

    // ---- paint ----
    private val bgPaint = Paint().apply { color = Color.parseColor("#0E1116") }
    private val groundPaint = Paint().apply { color = Color.parseColor("#20262F") }
    private val playerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5B8DEF") }
    private val obstaclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5584D") }
    private val coinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F0B429") }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A3140") }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F2F4F7")
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val mutedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7E8795")
        textAlign = Paint.Align.CENTER
    }
    private val flashPaint = Paint().apply { color = Color.parseColor("#E5584D") }

    init {
        best = prefs.getInt("best_score", 0)
    }

    override fun onSizeChanged(wNew: Int, hNew: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(wNew, hNew, oldw, oldh)
        w = wNew.toFloat()
        h = hNew.toFloat()
        groundY = h * 0.78f
        playerR = w * 0.045f
        playerX = w * 0.26f
        resetGame()
        for (i in 0 until 40) {
            stars.add(Star(Random.nextFloat() * w, Random.nextFloat() * groundY * 0.9f, Random.nextFloat() * 3f + 1f, Random.nextFloat() * 0.5f + 0.2f))
        }
        textPaint.textSize = w * 0.09f
        mutedTextPaint.textSize = w * 0.045f
    }

    private fun resetGame() {
        playerY = groundY - playerR
        velocityY = 0f
        jumpsUsed = 0
        squash = 1f
        rotation = 0f
        obstacles.clear()
        coins.clear()
        particles.clear()
        distanceToNextObstacle = 500f
        speed = baseSpeed
        score = 0f
        flash = 0f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (lastFrameNs == 0L) lastFrameNs = frameTimeNanos
        var dt = (frameTimeNanos - lastFrameNs) / 1_000_000_000f
        lastFrameNs = frameTimeNanos
        dt = min(dt, 0.033f) // clamp so a dropped frame doesn't jump the simulation
        if (state == State.PLAYING) update(dt)
        updateEffects(dt)
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun update(dt: Float) {
        speed = min(maxSpeed, baseSpeed + score * speedPerScore)

        // player physics
        velocityY += gravity * dt
        playerY += velocityY * dt
        if (playerY >= groundY - playerR) {
            playerY = groundY - playerR
            if (velocityY > 0f) {
                if (jumpsUsed > 0) squash = 1.35f // landing squash
                velocityY = 0f
                jumpsUsed = 0
                rotation = 0f
            }
        }
        squash += (1f - squash) * min(1f, dt * 10f)
        if (jumpsUsed > 0) rotation += dt * 540f

        // spawn obstacles
        distanceToNextObstacle -= speed * dt
        if (distanceToNextObstacle <= 0f) {
            val obsH = w * (0.08f + Random.nextFloat() * 0.05f)
            obstacles.add(Obstacle(w + obsH, w * 0.05f, obsH))
            if (Random.nextFloat() < coinChance) {
                coins.add(Coin(w + obsH + w * 0.22f, groundY - playerR * (2.2f + Random.nextFloat() * 2.2f), w * 0.028f))
            }
            distanceToNextObstacle = obstacleGapMin + Random.nextFloat() * (obstacleGapMax - obstacleGapMin)
        }

        val it1 = obstacles.iterator()
        while (it1.hasNext()) {
            val o = it1.next()
            o.x -= speed * dt
            if (o.x + o.w < -10f) { it1.remove(); continue }
            if (checkObstacleHit(o)) { onDeath(); return }
        }

        val it2 = coins.iterator()
        while (it2.hasNext()) {
            val c = it2.next()
            c.x -= speed * dt
            if (c.x < -40f) { it2.remove(); continue }
            if (!c.collected) {
                val dx = c.x - playerX
                val dy = c.y - playerY
                if (dx * dx + dy * dy < (c.r + playerR) * (c.r + playerR)) {
                    c.collected = true
                    score += 5f
                }
            }
            if (c.collected) {
                c.pop += dt * 6f
                if (c.pop >= 1f) it2.remove()
            }
        }

        score += speed * dt * 0.01f
        flash = max(0f, flash - dt * 3f)
    }

    private fun checkObstacleHit(o: Obstacle): Boolean {
        val box = RectF(o.x, groundY - o.h, o.x + o.w, groundY)
        val closestX = playerX.coerceIn(box.left, box.right)
        val closestY = playerY.coerceIn(box.top, box.bottom)
        val dx = playerX - closestX
        val dy = playerY - closestY
        return dx * dx + dy * dy < (playerR * 0.8f) * (playerR * 0.8f)
    }

    private fun onDeath() {
        state = State.OVER
        flash = 1f
        val s = score.toInt()
        if (s > best) {
            best = s
            prefs.edit().putInt("best_score", best).apply()
        }
        repeat(26) {
            val angle = Random.nextFloat() * (Math.PI * 2).toFloat()
            val spd = 180f + Random.nextFloat() * 420f
            particles.add(Particle(playerX, playerY, kotlin.math.cos(angle) * spd, kotlin.math.sin(angle) * spd, 1f))
        }
    }

    private fun updateEffects(dt: Float) {
        for (s in stars) {
            s.x -= speed.let { if (state == State.PLAYING) it * s.speedFactor * 0.25f else 20f } * dt
            if (s.x < -10f) s.x = w + 10f
        }
        val it = particles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.vy += gravity * 0.4f * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt * 1.1f
            if (p.life <= 0f) it.remove()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        for (s in stars) canvas.drawCircle(s.x, s.y, s.r, starPaint)
        canvas.drawRect(0f, groundY, w, h, groundPaint)

        for (o in obstacles) {
            val path = android.graphics.Path()
            path.moveTo(o.x, groundY)
            path.lineTo(o.x + o.w / 2f, groundY - o.h)
            path.lineTo(o.x + o.w, groundY)
            path.close()
            canvas.drawPath(path, obstaclePaint)
        }

        for (c in coins) {
            if (c.collected) {
                val a = (1f - c.pop)
                coinPaint.alpha = (a * 255).toInt()
                canvas.drawCircle(c.x, c.y - c.pop * 60f, c.r * (1f + c.pop), coinPaint)
                coinPaint.alpha = 255
            } else {
                canvas.drawCircle(c.x, c.y, c.r, coinPaint)
            }
        }

        canvas.save()
        canvas.translate(playerX, playerY)
        canvas.rotate(rotation)
        canvas.scale(1f / squash, squash)
        canvas.drawCircle(0f, 0f, playerR, playerPaint)
        canvas.restore()

        for (p in particles) {
            particlePaint.color = obstaclePaint.color
            particlePaint.alpha = (p.life.coerceIn(0f, 1f) * 255).toInt()
            canvas.drawCircle(p.x, p.y, playerR * 0.22f * p.life.coerceIn(0f, 1f), particlePaint)
        }

        if (flash > 0f) {
            flashPaint.alpha = (flash * 90).toInt()
            canvas.drawRect(0f, 0f, w, h, flashPaint)
        }

        canvas.drawText(score.toInt().toString(), w / 2f, h * 0.12f, textPaint)

        when (state) {
            State.READY -> {
                canvas.drawText("اضغط للبدء", w / 2f, h * 0.5f, textPaint)
                canvas.drawText("اضغط لتقفز، واضغط مرة ثانية للقفزة المزدوجة", w / 2f, h * 0.5f + textPaint.textSize * 0.9f, mutedTextPaint)
            }
            State.OVER -> {
                canvas.drawText("انتهت اللعبة", w / 2f, h * 0.42f, textPaint)
                canvas.drawText("أفضل نتيجة: $best", w / 2f, h * 0.42f + textPaint.textSize * 0.9f, mutedTextPaint)
                canvas.drawText("اضغط للإعادة", w / 2f, h * 0.42f + textPaint.textSize * 1.9f, mutedTextPaint)
            }
            State.PLAYING -> {}
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            when (state) {
                State.READY -> { state = State.PLAYING; jump() }
                State.PLAYING -> jump()
                State.OVER -> { resetGame(); state = State.PLAYING; jump() }
            }
        }
        return true
    }

    private fun jump() {
        if (jumpsUsed < maxJumps) {
            velocityY = jumpVelocity
            jumpsUsed++
            squash = 0.7f
        }
    }
}
