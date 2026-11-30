package id.anteraja.cetakawb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class CropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private val imageRect = RectF()
    private val cropRect = RectF()

    private val dimPaint = Paint().apply {
        color = Color.argb(150, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4CFF00")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4CFF00")
        style = Paint.Style.FILL
    }

    private enum class DragMode {
        NONE, MOVE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, LEFT, RIGHT, TOP, BOTTOM
    }

    private var dragMode = DragMode.NONE
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private val touchRadius = 56f
    private val minCropSize = 70f

    fun setImageBitmap(bmp: Bitmap) {
        bitmap = bmp
        computeRects()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeRects()
    }

    private fun computeRects() {
        val bmp = bitmap ?: return
        if (width <= 0 || height <= 0) return

        val pad = 24f
        val availW = (width - pad * 2).coerceAtLeast(1f)
        val availH = (height - pad * 2).coerceAtLeast(1f)
        val scale = min(availW / bmp.width, availH / bmp.height)

        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (width - drawW) / 2f
        val top = (height - drawH) / 2f

        imageRect.set(left, top, left + drawW, top + drawH)

        val initW = drawW * 0.78f
        val initH = drawH * 0.42f
        val cLeft = left + (drawW - initW) / 2f
        val cTop = top + (drawH - initH) / 2f
        cropRect.set(cLeft, cTop, cLeft + initW, cTop + initH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return

        canvas.drawBitmap(bmp, null, imageRect, null)

        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, cropRect.top, dimPaint)
        canvas.drawRect(imageRect.left, cropRect.bottom, imageRect.right, imageRect.bottom, dimPaint)
        canvas.drawRect(imageRect.left, cropRect.top, cropRect.left, cropRect.bottom, dimPaint)
        canvas.drawRect(cropRect.right, cropRect.top, imageRect.right, cropRect.bottom, dimPaint)

        val thirdW = cropRect.width() / 3f
        val thirdH = cropRect.height() / 3f
        canvas.drawLine(cropRect.left + thirdW, cropRect.top, cropRect.left + thirdW, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left + thirdW * 2, cropRect.top, cropRect.left + thirdW * 2, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdH, cropRect.right, cropRect.top + thirdH, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + thirdH * 2, cropRect.right, cropRect.top + thirdH * 2, gridPaint)

        canvas.drawRect(cropRect, borderPaint)

        val r = 16f
        canvas.drawCircle(cropRect.left, cropRect.top, r, handlePaint)
        canvas.drawCircle(cropRect.right, cropRect.top, r, handlePaint)
        canvas.drawCircle(cropRect.left, cropRect.bottom, r, handlePaint)
        canvas.drawCircle(cropRect.right, cropRect.bottom, r, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                dragMode = detectDragMode(x, y)
                lastTouchX = x
                lastTouchY = y
                return dragMode != DragMode.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - lastTouchX
                val dy = y - lastTouchY
                applyDrag(dx, dy)
                lastTouchX = x
                lastTouchY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragMode = DragMode.NONE
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun detectDragMode(x: Float, y: Float): DragMode {
        if (hypot(x - cropRect.left, y - cropRect.top) <= touchRadius) return DragMode.TOP_LEFT
        if (hypot(x - cropRect.right, y - cropRect.top) <= touchRadius) return DragMode.TOP_RIGHT
        if (hypot(x - cropRect.left, y - cropRect.bottom) <= touchRadius) return DragMode.BOTTOM_LEFT
        if (hypot(x - cropRect.right, y - cropRect.bottom) <= touchRadius) return DragMode.BOTTOM_RIGHT

        if (y in cropRect.top..cropRect.bottom) {
            if (kotlin.math.abs(x - cropRect.left) <= touchRadius) return DragMode.LEFT
            if (kotlin.math.abs(x - cropRect.right) <= touchRadius) return DragMode.RIGHT
        }
        if (x in cropRect.left..cropRect.right) {
            if (kotlin.math.abs(y - cropRect.top) <= touchRadius) return DragMode.TOP
            if (kotlin.math.abs(y - cropRect.bottom) <= touchRadius) return DragMode.BOTTOM
        }
        if (cropRect.contains(x, y)) return DragMode.MOVE
        return DragMode.NONE
    }

    private fun applyDrag(dx: Float, dy: Float) {
        when (dragMode) {
            DragMode.MOVE -> {
                val clampedDx = dx.coerceIn(imageRect.left - cropRect.left, imageRect.right - cropRect.right)
                val clampedDy = dy.coerceIn(imageRect.top - cropRect.top, imageRect.bottom - cropRect.bottom)
                cropRect.offset(clampedDx, clampedDy)
            }
            DragMode.TOP_LEFT -> {
                cropRect.left = (cropRect.left + dx).coerceIn(imageRect.left, cropRect.right - minCropSize)
                cropRect.top = (cropRect.top + dy).coerceIn(imageRect.top, cropRect.bottom - minCropSize)
            }
            DragMode.TOP_RIGHT -> {
                cropRect.right = (cropRect.right + dx).coerceIn(cropRect.left + minCropSize, imageRect.right)
                cropRect.top = (cropRect.top + dy).coerceIn(imageRect.top, cropRect.bottom - minCropSize)
            }
            DragMode.BOTTOM_LEFT -> {
                cropRect.left = (cropRect.left + dx).coerceIn(imageRect.left, cropRect.right - minCropSize)
                cropRect.bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minCropSize, imageRect.bottom)
            }
            DragMode.BOTTOM_RIGHT -> {
                cropRect.right = (cropRect.right + dx).coerceIn(cropRect.left + minCropSize, imageRect.right)
                cropRect.bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minCropSize, imageRect.bottom)
            }
            DragMode.LEFT -> {
                cropRect.left = (cropRect.left + dx).coerceIn(imageRect.left, cropRect.right - minCropSize)
            }
            DragMode.RIGHT -> {
                cropRect.right = (cropRect.right + dx).coerceIn(cropRect.left + minCropSize, imageRect.right)
            }
            DragMode.TOP -> {
                cropRect.top = (cropRect.top + dy).coerceIn(imageRect.top, cropRect.bottom - minCropSize)
            }
            DragMode.BOTTOM -> {
                cropRect.bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minCropSize, imageRect.bottom)
            }
            DragMode.NONE -> Unit
        }
    }

    fun getCroppedBitmap(): Bitmap? {
        val bmp = bitmap ?: return null
        if (imageRect.width() <= 0f || imageRect.height() <= 0f) return bmp

        val scaleX = bmp.width / imageRect.width()
        val scaleY = bmp.height / imageRect.height()

        val x = ((cropRect.left - imageRect.left) * scaleX).toInt().coerceIn(0, bmp.width - 1)
        val y = ((cropRect.top - imageRect.top) * scaleY).toInt().coerceIn(0, bmp.height - 1)
        val w = max(1, (cropRect.width() * scaleX).toInt()).coerceAtMost(bmp.width - x)
        val h = max(1, (cropRect.height() * scaleY).toInt()).coerceAtMost(bmp.height - y)

        return Bitmap.createBitmap(bmp, x, y, w, h)
    }
}
