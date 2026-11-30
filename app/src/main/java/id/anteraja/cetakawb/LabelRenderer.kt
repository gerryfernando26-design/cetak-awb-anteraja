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

    // 100mm x 150mm at 203 DPI (8 dots/mm) = 800 x 1200 dots
    const val LABEL_WIDTH_PX = 800
    const val LABEL_HEIGHT_PX = 1200

    fun renderLabelBitmap(
        awb: String,
        buyerName: String,
        address: String
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(LABEL_WIDTH_PX, LABEL_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val margin = 28f
        val innerLeft = margin + 20f
        val innerRight = LABEL_WIDTH_PX - margin - 20f
        val contentWidth = (innerRight - innerLeft).toInt()

        // Outer label border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        canvas.drawRect(
            margin,
            margin,
            LABEL_WIDTH_PX - margin,
            LABEL_HEIGHT_PX - margin,
            borderPaint
        )

        // Header emblem + ANTERAJA title
        val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 10f
            strokeCap = Paint.Cap.ROUND
        }
        val oval = RectF(innerLeft + 4f, margin + 24f, innerLeft + 64f, margin + 84f)
        canvas.drawArc(oval, -50f, -290f, false, logoPaint)

        val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val arrowPath = Path().apply {
            moveTo(innerLeft + 44f, margin + 12f)
            lineTo(innerLeft + 74f, margin + 18f)
            lineTo(innerLeft + 60f, margin + 42f)
            close()
        }
        canvas.drawPath(arrowPath, arrowFill)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("anteraja", innerLeft + 84f, margin + 70f, brandPaint)

        val sizeTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("RESI AWB | 100x150mm", innerRight, margin + 66f, sizeTagPaint)

        // Divider 1
        var currentY = margin + 108f
        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 4f
        }
        canvas.drawLine(margin, currentY, LABEL_WIDTH_PX - margin, currentY, linePaint)

        // Code 128 Barcode + AWB Number below it
        currentY += 36f
        val barcodeWidth = contentWidth
        val barcodeHeight = 230
        val barcodeBitmap = Code128Generator.generateBarcodeBitmap(awb, barcodeWidth, barcodeHeight)
        canvas.drawBitmap(barcodeBitmap, innerLeft, currentY, null)

        currentY += barcodeHeight + 52f
        val awbTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 46f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        canvas.drawText(awb.trim(), LABEL_WIDTH_PX / 2f, currentY, awbTextPaint)

        currentY += 34f
        canvas.drawLine(margin, currentY, LABEL_WIDTH_PX - margin, currentY, linePaint)

        // Optional Buyer / Shipper section
        val labelTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        if (buyerName.isNotBlank()) {
            currentY += 42f
            canvas.drawText("NAMA BUYER / SHIPPER :", innerLeft, currentY, labelTitlePaint)
            currentY += 16f

            val buyerTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val buyerLayout = StaticLayout.Builder
                .obtain(buyerName.trim(), 0, buyerName.trim().length, buyerTextPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1f)
                .build()

            canvas.save()
            canvas.translate(innerLeft, currentY)
            buyerLayout.draw(canvas)
            canvas.restore()

            currentY += buyerLayout.height + 28f
            canvas.drawLine(margin, currentY, LABEL_WIDTH_PX - margin, currentY, linePaint)
        }

        // Optional Alamat section
        if (address.isNotBlank()) {
            currentY += 42f
            canvas.drawText("ALAMAT :", innerLeft, currentY, labelTitlePaint)
            currentY += 16f

            val addrTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 30f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val addrLayout = StaticLayout.Builder
                .obtain(address.trim(), 0, address.trim().length, addrTextPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(8f, 1f)
                .build()

            canvas.save()
            canvas.translate(innerLeft, currentY)
            addrLayout.draw(canvas)
            canvas.restore()
        }

        return bitmap
    }
}
