package com.example.bmwe60cockpit
import android.content.Context
import android.graphics.*
import android.view.View
import java.util.Calendar
import java.util.Locale
import kotlin.math.*

class Bmw3dLogoView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - 6f
        if (r <= 10f) return
        p.style = Paint.Style.FILL; p.setShadowLayer(12f, 0f, 6f, Color.parseColor("#AA000000"))
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, intArrayOf(Color.WHITE, Color.parseColor("#64748B"), Color.parseColor("#E2E8F0")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p); p.shader = null; p.clearShadowLayer()
        p.color = Color.parseColor("#090D16"); cv.drawCircle(cx, cy, r * 0.89f, p)
        val ir = r * 0.62f; val rc = RectF(cx - ir, cy - ir, cx + ir, cy + ir)
        p.color = Color.parseColor("#008AC9"); cv.drawArc(rc, 180f, 90f, true, p); cv.drawArc(rc, 0f, 90f, true, p)
        p.color = Color.WHITE; cv.drawArc(rc, 270f, 90f, true, p); cv.drawArc(rc, 90f, 90f, true, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.03f; p.color = Color.parseColor("#94A3B8")
        cv.drawCircle(cx, cy, ir, p); cv.drawLine(cx - ir, cy, cx + ir, cy, p); cv.drawLine(cx, cy - ir, cx, cy + ir, p)
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = r * 0.17f
        cv.drawText("B", cx - r * 0.45f, cy - r * 0.56f, p); cv.drawText("M", cx, cy - r * 0.69f, p); cv.drawText("W", cx + r * 0.45f, cy - r * 0.56f, p)
        p.shader = LinearGradient(cx, cy - r, cx, cy + r * 0.2f, Color.parseColor("#55FFFFFF"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r * 0.88f, p); p.shader = null
    }
}

class MStyleAnalogClockView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var accentColor: Int = Color.parseColor("#E21B22")
    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - 10f
        if (r <= 20f) return
        p.style = Paint.Style.FILL; p.setShadowLayer(16f, 0f, 8f, Color.parseColor("#CC000000"))
        p.shader = RadialGradient(cx, cy, r, intArrayOf(Color.parseColor("#1E293B"), Color.parseColor("#0B0F19"), Color.parseColor("#030508")), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p); p.shader = null; p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.055f
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, intArrayOf(Color.parseColor("#94A3B8"), Color.parseColor("#1E293B"), Color.parseColor("#64748B")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r * 0.96f, p); p.shader = null
        val sW = r * 0.03f; p.strokeWidth = sW
        val arcR = RectF(cx - r * 0.86f, cy - r * 0.86f, cx + r * 0.86f, cy + r * 0.86f)
        p.color = Color.parseColor("#00A3E0"); cv.drawArc(arcR, -110f, 14f, false, p)
        p.color = Color.parseColor("#1E50A2"); cv.drawArc(arcR, -96f, 14f, false, p)
        p.color = Color.parseColor("#E21B22"); cv.drawArc(arcR, -82f, 14f, false, p)
        for (i in 0 until 60) {
            val a = Math.toRadians((i * 6 - 90).toDouble()); val isH = i % 5 == 0
            p.strokeWidth = if (isH) r * 0.028f else r * 0.012f
            p.color = if (isH) Color.WHITE else Color.parseColor("#64748B")
            val r1 = r * (if (isH) 0.76f else 0.82f); val r2 = r * 0.89f
            cv.drawLine(cx + (r1 * cos(a)).toFloat(), cy + (r1 * sin(a)).toFloat(), cx + (r2 * cos(a)).toFloat(), cy + (r2 * sin(a)).toFloat(), p)
        }
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = r * 0.14f
        for (h in 1..12) { val a = Math.toRadians((h * 30 - 90).toDouble()); cv.drawText(h.toString(), cx + (r * 0.62f * cos(a)).toFloat(), cy + (r * 0.62f * sin(a)).toFloat() + r * 0.05f, p) }
        val cal = Calendar.getInstance(); val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
        val min = cal.get(Calendar.MINUTE) + sec / 60f; val hr = (cal.get(Calendar.HOUR) % 12) + min / 60f
        p.strokeCap = Paint.Cap.ROUND; p.setShadowLayer(8f, 3f, 4f, Color.BLACK)
        val aH = Math.toRadians((hr * 30 - 90).toDouble()); p.strokeWidth = r * 0.048f; p.color = Color.WHITE
        cv.drawLine(cx, cy, cx + (r * 0.48f * cos(aH)).toFloat(), cy + (r * 0.48f * sin(aH)).toFloat(), p)
        val aM = Math.toRadians((min * 6 - 90).toDouble()); p.strokeWidth = r * 0.032f; p.color = Color.parseColor("#E2E8F0")
        cv.drawLine(cx, cy, cx + (r * 0.72f * cos(aM)).toFloat(), cy + (r * 0.72f * sin(aM)).toFloat(), p)
        val aS = Math.toRadians((sec * 6 - 90).toDouble()); p.strokeWidth = r * 0.016f; p.color = accentColor
        cv.drawLine(cx - (r * 0.16f * cos(aS)).toFloat(), cy - (r * 0.16f * sin(aS)).toFloat(), cx + (r * 0.80f * cos(aS)).toFloat(), cy + (r * 0.80f * sin(aS)).toFloat(), p)
        p.clearShadowLayer(); p.color = accentColor; cv.drawCircle(cx, cy, r * 0.06f, p)
        p.color = Color.parseColor("#0F172A"); cv.drawCircle(cx, cy, r * 0.025f, p)
        postInvalidateDelayed(500)
    }
}

class DigitalClockView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var textColor: Int = Color.WHITE
    override fun onDraw(cv: Canvas) {
        val cal = Calendar.getInstance()
        val txt = String.format(Locale.getDefault(), "%02d:%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), cal.get(Calendar.SECOND))
        p.color = textColor; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = height * 0.56f; p.setShadowLayer(12f, 0f, 4f, Color.BLACK)
        cv.drawText(txt, width / 2f, height * 0.72f, p)
        postInvalidateDelayed(500)
    }
}

class PerformanceGaugeView(c: Context, private val title: String, private val unit: String, private val minV: Float, private var maxV: Float, private var accentHex: String, private val iconType: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var curV = minV
    fun setValue(v: Float) { curV = v.coerceIn(minV, maxV); invalidate() }
    fun setMaxValue(m: Float) { maxV = m.coerceAtLeast(minV + 10f); invalidate() }
    fun setAccentHex(hex: String) { accentHex = hex; invalidate() }
    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy) - 8f
        if (r <= 15f) return
        p.style = Paint.Style.FILL; p.setShadowLayer(12f, 0f, 6f, Color.parseColor("#CC000000"))
        p.shader = RadialGradient(cx, cy, r, intArrayOf(Color.parseColor("#182234"), Color.parseColor("#070A10")), null, Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p); p.shader = null; p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.055f; p.color = Color.parseColor("#334155"); cv.drawCircle(cx, cy, r * 0.96f, p)
        val arcR = RectF(cx - r * 0.80f, cy - r * 0.80f, cx + r * 0.80f, cy + r * 0.80f)
        p.strokeWidth = r * 0.08f; p.strokeCap = Paint.Cap.ROUND; p.color = Color.parseColor("#1E293B"); cv.drawArc(arcR, 135f, 270f, false, p)
        val ratio = ((curV - minV) / (maxV - minV)).coerceIn(0f, 1f)
        p.color = Color.parseColor(accentHex); cv.drawArc(arcR, 135f, 270f * ratio, false, p)
        for (i in 0..10) {
            val a = Math.toRadians((135.0 + i * 27.0)); p.strokeWidth = if (i % 5 == 0) r * 0.028f else r * 0.015f
            p.color = if (i == 5) Color.parseColor("#38BDF8") else if (i >= 9) Color.parseColor("#E21B22") else Color.parseColor("#94A3B8")
            cv.drawLine(cx + (r * 0.65f * cos(a)).toFloat(), cy + (r * 0.65f * sin(a)).toFloat(), cx + (r * 0.74f * cos(a)).toFloat(), cy + (r * 0.74f * sin(a)).toFloat(), p)
        }
        if (iconType == 4 || iconType == 5) {
            p.style = Paint.Style.FILL; p.color = Color.parseColor("#CBD5E1"); p.textSize = r * 0.14f; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
            val midVal = ((minV + maxV) / 2f).toInt().toString(); val maxTxt = maxV.toInt().toString()
            cv.drawText(midVal, cx, cy - r * 0.48f, p); cv.drawText(maxTxt, cx + r * 0.42f, cy + r * 0.48f, p)
        }
        val nA = Math.toRadians((135.0 + ratio * 270.0))
        p.strokeWidth = r * 0.042f; p.color = Color.parseColor("#E21B22"); p.setShadowLayer(6f, 2f, 3f, Color.BLACK)
        cv.drawLine(cx - (r * 0.15f * cos(nA)).toFloat(), cy - (r * 0.15f * sin(nA)).toFloat(), cx + (r * 0.72f * cos(nA)).toFloat(), cy + (r * 0.72f * sin(nA)).toFloat(), p)
        p.clearShadowLayer(); p.style = Paint.Style.FILL; p.color = Color.parseColor("#E2E8F0"); cv.drawCircle(cx, cy, r * 0.09f, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = r * 0.25f
        val valTxt = if (iconType == 3) String.format(Locale.US, "%.1f", curV) else String.format(Locale.US, "%.0f", curV)
        cv.drawText(valTxt, cx, cy + r * 0.44f, p)
        p.textSize = r * 0.14f; p.color = Color.parseColor("#38BDF8"); cv.drawText(title + " " + unit, cx, cy + r * 0.65f, p)
    }
}
