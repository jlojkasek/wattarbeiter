package io.github.jlojkasek.rideintervals

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal class PowerScale(val low: Int, val high: Int) {
    private val extension = maxOf((high - low) * 0.5, 1.0)
    private val first = (low - extension).coerceAtLeast(0.0)
    private val last = high + extension

    fun position(watts: Int): Float =
        ((watts - first) / (last - first)).coerceIn(0.0, 1.0).toFloat()
}

internal fun renderPowerHud(context: Context, scale: PowerScale?, watts: Int?, indicatorColor: Int): Bitmap {
    val width = 420
    val height = 200
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun rect(bounds: RectF, color: Int, radius: Float = 0f) {
        paint.color = color
        canvas.drawRoundRect(bounds, radius, radius, paint)
    }

    val card = RectF(1f, 1f, width - 1f, height - 1f)
    val signal = if (watts != null && scale != null) indicatorColor else context.getColor(R.color.field_muted)
    rect(card, Color.rgb(22, 48, 43), 14f)
    rect(card, withAlpha(signal, 12), 14f)
    paint.color = withAlpha(signal, 95)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2f
    canvas.drawRoundRect(card, 14f, 14f, paint)
    paint.style = Paint.Style.FILL

    if (scale == null) return bitmap

    val left = 19f
    val right = width - left
    val top = 123f
    val bottom = 149f
    fun x(value: Int) = left + (right - left) * scale.position(value)
    val low = x(scale.low)
    val high = x(scale.high)
    val good = context.getColor(R.color.field_good)

    val track = RectF(left, top, right, bottom)
    canvas.save()
    canvas.clipPath(Path().apply { addRoundRect(track, 6f, 6f, Path.Direction.CW) })
    rect(RectF(left, top, low, bottom), Color.rgb(50, 78, 91))
    rect(RectF(high, top, right, bottom), Color.rgb(100, 62, 53))
    rect(RectF(low, top, high, bottom), Color.rgb(98, 135, 60))
    rect(RectF(low, top, high, top + 4f), good)
    canvas.restore()

    paint.color = good
    paint.strokeWidth = 3f
    canvas.drawLine(low, top - 3f, low, bottom + 3f, paint)
    if (high != low) canvas.drawLine(high, top - 3f, high, bottom + 3f, paint)

    if (watts != null) {
        val center = x(watts)
        paint.color = Color.rgb(10, 25, 22)
        paint.strokeWidth = 9f
        canvas.drawLine(center, top, center, bottom + 5f, paint)
        paint.color = indicatorColor
        paint.strokeWidth = 4f
        canvas.drawLine(center, top, center, bottom + 5f, paint)
        canvas.drawPath(Path().apply {
            moveTo(center - 9f, top - 11f)
            lineTo(center + 9f, top - 11f)
            lineTo(center, top + 2f)
            close()
        }, paint)
    }

    return bitmap
}

private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)
