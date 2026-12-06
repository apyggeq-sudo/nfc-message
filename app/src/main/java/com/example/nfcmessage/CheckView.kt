package com.example.nfcmessage

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Сначала три прыгающие точки («проверяем…»), потом круг и галочка. */
class CheckView(context: Context) : View(context) {

    var color: Int = Color.parseColor("#2E7D32")
        set(value) { field = value; invalidate() }

    /** Сколько длится «ожидание» с тремя точками, мс. */
    var dotsDurationMs = 1800L

    /** Вызывается, когда точки закончились и начинает рисоваться галочка. */
    var onDotsFinished: (() -> Unit)? = null

    private enum class Phase { IDLE, DOTS, CHECK }
    private var phase = Phase.IDLE
    private var dotsT = 0f
    private var progress = 0f
    private var animator: ValueAnimator? = null

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val oval = RectF()
    private val checkPath = Path()
    private val partial = Path()

    fun play() {
        animator?.cancel()
        phase = Phase.DOTS
        dotsT = 0f
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dotsDurationMs
            interpolator = LinearInterpolator()
            addUpdateListener {
                dotsT = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) { if (!cancelled) startCheck() }
            })
            start()
        }
    }

    private fun startCheck() {
        phase = Phase.CHECK
        progress = 0f
        onDotsFinished?.invoke()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun reset() {
        animator?.cancel()
        phase = Phase.IDLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        when (phase) {
            Phase.IDLE -> {}
            Phase.DOTS -> drawDots(canvas)
            Phase.CHECK -> drawCheck(canvas)
        }
    }

    private fun drawDots(canvas: Canvas) {
        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val gap = size * 0.14f
        val base = size * 0.045f

        // плавное появление в начале и затухание в конце
        val edge = when {
            dotsT < 0.1f -> dotsT / 0.1f
            dotsT > 0.9f -> (1f - dotsT) / 0.1f
            else -> 1f
        }

        for (i in -1..1) {
            // 3 «волны» за всё время, каждая точка чуть позже предыдущей
            val phaseShift = (i + 1) * 0.18f
            val w = (sin(2 * PI * (dotsT * 3f - phaseShift)) * 0.5 + 0.5).toFloat()
            fill.color = color
            fill.alpha = (255 * (0.35f + 0.65f * w) * edge).toInt()
            canvas.drawCircle(
                cx + i * gap,
                cy - w * size * 0.03f,
                base * (0.7f + 0.5f * w),
                fill
            )
        }
    }

    private fun drawCheck(canvas: Canvas) {
        if (progress <= 0f) return

        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val r = size * 0.40f

        stroke.color = color
        stroke.strokeWidth = size * 0.055f

        // лёгкий «поп» при появлении
        val popT = min(1f, progress * 2.5f)
        val scale = 0.8f + 0.2f * OvershootInterpolator(2f).getInterpolation(popT)
        canvas.save()
        canvas.scale(scale, scale, cx, cy)

        // 0..0.6 — рисуем круг, 0.6..1 — галочку
        val circleT = min(1f, progress / 0.6f)
        val checkT = ((progress - 0.6f) / 0.4f).coerceIn(0f, 1f)

        fill.color = color
        fill.alpha = (45 * circleT).toInt()
        canvas.drawCircle(cx, cy, r, fill)

        oval.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(oval, -90f, 360f * DecelerateInterpolator().getInterpolation(circleT), false, stroke)

        if (checkT > 0f) {
            checkPath.reset()
            checkPath.moveTo(cx - r * 0.42f, cy + r * 0.02f)
            checkPath.lineTo(cx - r * 0.10f, cy + r * 0.34f)
            checkPath.lineTo(cx + r * 0.46f, cy - r * 0.28f)

            val pm = PathMeasure(checkPath, false)
            partial.reset()
            pm.getSegment(0f, pm.length * checkT, partial, true)
            canvas.drawPath(partial, stroke)
        }
        canvas.restore()
    }
}

// КОНЕЦ
