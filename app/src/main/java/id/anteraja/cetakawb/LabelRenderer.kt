package id.anteraja.cetakawb

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

object LabelRenderer {

    const val WIDTH_80MM_PX = 576
    const val HEIGHT_80MM_PX = 864

    const val WIDTH_100MM_PX = 800
    const val HEIGHT_100MM_PX = 1200

    fun renderLabelBitmap(
        awb: String,
        buyerName: String,
        address: String,
        use100mmWidth: Boolean = false
    ): Bitmap {
        val labelWidth = if (use100mmWidth) WIDTH_100MM_PX else WIDTH_80MM_PX
        val labelHeight = if (use100mmWidth) HEIGHT_100MM_PX else HEIGHT_80MM_PX
        val scale = labelWidth / 800f

        val bitmap = Bitmap.createBitmap(labelWidth, labelHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val margin = 24f * scale
        val innerLeft = margin + 18f * scale
        val innerRight = labelWidth - margin - 18f * scale
        val contentWidth = (innerRight - innerLeft).toInt()

        // Outer label frame
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = maxOf(3f, 5f * scale)
        }
        canvas.drawRect(
            margin,
            margin,
            labelWidth - margin,
            labelHeight - margin,
            borderPaint
        )

        // Header emblem + anteraja brand
        val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = maxOf(6f, 10f * scale)
            strokeCap = Paint.Cap.ROUND
        }
        val oval = RectF(
            innerLeft + 4f * scale,
            margin + 22f * scale,
            innerLeft + 62f * scale,
            margin + 80f * scale
        )
        canvas.drawArc(oval, -50f, -290f, false, logoPaint)

        val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val arrowPath = Path().apply {
            moveTo(innerLeft + 42f * scale, margin + 10f * scale)
            lineTo(innerLeft + 72f * scale, margin + 16f * scale)
            lineTo(innerLeft + 58f * scale, margin + 40f * scale)
            close()
        }
        canvas.drawPath(arrowPath, arrowFill)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 44f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("anteraja", innerLeft + 82f * scale, margin + 68f * scale, brandPaint)

        val sizeTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f * scale
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("RESI AWB | 100x150mm", innerRight, margin + 64f * scale, sizeTagPaint)

        var currentY = margin + 104f * scale
        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = maxOf(2f, 4f * scale)
        }
        canvas.drawLine(margin, currentY, labelWidth - margin, currentY, linePaint)

        // Code 128 Barcode + AWB Number underneath
        currentY += 32f * scale
        val barcodeHeight = (225f * scale).toInt()
        val barcodeBitmap = Code128Generator.generateBarcodeBitmap(awb, contentWidth, barcodeHeight)
        canvas.drawBitmap(barcodeBitmap, innerLeft, currentY, null)

        currentY += barcodeHeight + 50f * scale
        val awbTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 44f * scale
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(awb.trim(), labelWidth / 2f, currentY, awbTextPaint)

        currentY += 32f * scale
        canvas.drawLine(margin, currentY, labelWidth - margin, currentY, linePaint)

        val labelTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f * scale
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        if (buyerName.isNotBlank()) {
            currentY += 40f * scale
            canvas.drawText("NAMA BUYER / SHIPPER :", innerLeft, currentY, labelTitlePaint)
            currentY += 14f * scale

            val buyerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 34f * scale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val buyerLayout = StaticLayout.Builder
                .obtain(buyerName.trim(), 0, buyerName.trim().length, buyerTextPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f * scale, 1f)
                .build()

            canvas.save()
            canvas.translate(innerLeft, currentY)
            buyerLayout.draw(canvas)
            canvas.restore()

            currentY += buyerLayout.height + 26f * scale
            canvas.drawLine(margin, currentY, labelWidth - margin, currentY, linePaint)
        }

        if (address.isNotBlank()) {
            currentY += 40f * scale
            canvas.drawText("ALAMAT :", innerLeft, currentY, labelTitlePaint)
            currentY += 14f * scale

            val addrTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 30f * scale
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val addrLayout = StaticLayout.Builder
                .obtain(address.trim(), 0, address.trim().length, addrTextPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(8f * scale, 1f)
                .build()

            canvas.save()
            canvas.translate(innerLeft, currentY)
            addrLayout.draw(canvas)
            canvas.restore()
        }

        return bitmap
    }
}
