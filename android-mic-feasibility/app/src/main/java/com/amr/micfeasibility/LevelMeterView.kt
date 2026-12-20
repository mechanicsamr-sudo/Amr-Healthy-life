package com.amr.micfeasibility

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Live input level: a horizontal bar plus a rolling 15-second history. */
class LevelMeterView(ctx: Context, attrs: AttributeSet?) : View(ctx, attrs) {
    private val bg = Paint().apply { color = 0xFF0E1116.toInt() }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hist = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3E8BFF.toInt() }
    private val grid = Paint().apply { color = 0xFF262C36.toInt(); strokeWidth = 1f }
    private val r = RectF()

    private fun norm(db: Float) = ((db + 90f) / 90f).coerceIn(0f, 1f)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val barH = h * 0.28f
        r.set(0f, 0f, w, barH); c.drawRoundRect(r, 8f, 8f, bg)
        val active = TestState.running && !TestState.silencedNow && !TestState.zeroDataNow
        val lv = if (TestState.running) norm(TestState.levelDb) else 0f
        bar.color = when {
            !TestState.running -> 0xFF3A414D.toInt()
            !active -> 0xFFF5A524.toInt()
            lv > 0.85f -> 0xFFE5484D.toInt()
            else -> 0xFF30A46C.toInt()
        }
        r.set(0f, 0f, w * lv, barH); c.drawRoundRect(r, 8f, 8f, bar)

        val top = barH + h * 0.08f
        val hh = h - top
        r.set(0f, top, w, h); c.drawRoundRect(r, 8f, 8f, bg)
        for (k in 1..3) { val y = top + hh * k / 4; c.drawLine(0f, y, w, y, grid) }
        val n = TestState.levelHistory.size
        val step = w / n
        for (k in 0 until n) {
            val v = norm(TestState.levelHistory[(TestState.historyPos + k) % n])
            val bh = hh * v
            c.drawRect(k * step, h - bh, k * step + step * 0.7f, h, hist)
        }
    }
}
