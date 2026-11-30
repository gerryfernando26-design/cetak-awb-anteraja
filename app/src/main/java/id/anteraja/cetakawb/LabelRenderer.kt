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

    // 80mm width (576 printable dots @ 203 DPI) x 92mm content height (736 dots)
    // Strictly stays inside a 100mm (800 dots) die-cut label sticker without overflowing!
    const val LABEL_WIDTH_PX = 576
    const val LABEL_HEIGHT_PX = 736

    fun renderLabelBitmap(
        awb: String,
        buyerName: String,
        address: String,
        leaveSpaceForPrePrintedHeader: Boolean = true
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(LABEL_WIDTH_PX, LABEL_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val sideMargin = 18f
        val leftX = sideMargin
        val rightX = LABEL_WIDTH_PX - sideMargin
        val innerPad = 16f
        val contentLeft = leftX + innerPad
        val contentRight = rightX - innerPad
        val bottomY = LABEL_HEIGHT_PX - 14f

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }

        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
        }

        // Top section: either clean whitespace for pre-printed Anteraja sticker header (110px)
        // or drawn header if printing on blank white thermal paper
        val frameTopY = if (leaveSpaceForPrePrintedHeader) {
            110f
        } else {
            val headerTop = 14f
            val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            val oval = RectF(contentLeft, headerTop + 12f, contentLeft + 38f, headerTop + 50f)
            canvas.drawArc(oval, -50f, -290f, false, logoPaint)

            val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.FILL
            }
            val arrowPath = Path().apply {
                moveTo(contentLeft + 26f, headerTop + 4f)
                lineTo(contentLeft + 46f, headerTop + 8f)
                lineTo(contentLeft + 36f, headerTop + 24f)
                close()
            }
            canvas.drawPath(arrowPath, arrowFill)

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("anteraja", contentLeft + 52f, headerTop + 42f, brandPaint)

            val phonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 20f
                textAlign = Paint.Align.RIGHT
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("021-5066 3333", contentRight, headerTop + 38f, phonePaint)
            78f
        }

        // Outer neat frame box matching Photo 2 reference
        canvas.drawRect(leftX, frameTopY, rightX, bottomY, borderPaint)

        // Compact, razor-sharp Code 128 Barcode (matching Photo 2 proportions)
        val cleanAwb = awb.trim()
        val barcodeTopY = frameTopY + 16f
        val barcodeHeight = 96
        val maxBarcodeWidth = 350
        val barcodeBitmap = Code128Generator.generateBarcodeBitmap(
            content = cleanAwb,
            maxWidth = maxBarcodeWidth,
            targetHeight = barcodeHeight
        )
        canvas.drawBitmap(barcodeBitmap, contentLeft, barcodeTopY, null)

        // "Nomor Resi <AWB>" line right below the barcode (matching Photo 2)
        val resiTextY = barcodeTopY + barcodeHeight + 30f
        val resiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val formattedAwb = formatAwbReadable(cleanAwb)
        canvas.drawText("Nomor Resi $formattedAwb", contentLeft, resiTextY, resiPaint)

        // Divider 1 below Nomor Resi
        var currentY = resiTextY + 16f
        canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)

        // PENERIMA / BUYER / SHIPPER section
        val fullContentWidth = (contentRight - contentLeft).toInt()
        val bodyTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        if (buyerName.isNotBlank()) {
            currentY += 14f
            val penerimaText = "PENERIMA: ${buyerName.trim().uppercase()}"
            val buyerLayout = StaticLayout.Builder
                .obtain(penerimaText, 0, penerimaText.length, bodyTextPaint, fullContentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1f)
                .setMaxLines(2)
                .build()

            canvas.save()
            canvas.translate(contentLeft, currentY)
            buyerLayout.draw(canvas)
            canvas.restore()

            currentY += buyerLayout.height + 14f
            canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)
        }

        // Bottom-right QR Code matching Photo 2 reference
        val qrSize = 132
        val qrLeft = contentRight - qrSize
        val qrTop = bottomY - qrSize - 12f
        val qrBitmap = Code128Generator.generateQrCodeBitmap(cleanAwb, qrSize)
        canvas.drawBitmap(qrBitmap, qrLeft, qrTop, null)

        // ALAMAT section on the left (wrapped cleanly so it never collides with the QR code on bottom-right)
        if (address.isNotBlank()) {
            currentY += 14f
            val addressMaxWidth = (qrLeft - contentLeft - 14f).toInt()
            val alamatText = "ALAMAT:
${address.trim().uppercase()}"
            val addrLayout = StaticLayout.Builder
                .obtain(alamatText, 0, alamatText.length, bodyTextPaint, addressMaxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(5f, 1f)
                .setMaxLines(6)
                .build()

            canvas.save()
            canvas.translate(contentLeft, currentY)
            addrLayout.draw(canvas)
            canvas.restore()
        }

        return bitmap
    }

    /**
     * Groups long numeric AWBs into readable blocks like Photo 2 ("110 047 289 473 99")
     */
    private fun formatAwbReadable(raw: String): String {
        val digitsOnly = raw.filter { !it.isWhitespace() }
        if (digitsOnly.length == 14 && digitsOnly.all { it.isDigit() }) {
            return "${digitsOnly.substring(0, 3)} ${digitsOnly.substring(3, 6)} " +
                "${digitsOnly.substring(6, 9)} ${digitsOnly.substring(9, 12)} " +
                digitsOnly.substring(12, 14)
        }
        return raw
    }
}
