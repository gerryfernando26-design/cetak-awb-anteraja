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

    const val LABEL_WIDTH_PX = 576
    const val LABEL_HEIGHT_PX = 736
    const val PREPRINTED_HEADER_10MM_PX = 80f

    fun renderLabelBitmap(
        awb: String,
        buyerName: String,
        address: String,
        barcodeType: BarcodeType = BarcodeType.CODE_128,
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

        val arialBold = Typeface.create("sans-serif", Typeface.BOLD)

        val frameTopY = if (leaveSpaceForPrePrintedHeader) {
            PREPRINTED_HEADER_10MM_PX
        } else {
            val headerTop = 10f
            val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            val oval = RectF(contentLeft, headerTop + 10f, contentLeft + 38f, headerTop + 48f)
            canvas.drawArc(oval, -50f, -290f, false, logoPaint)

            val arrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.FILL
            }
            val arrowPath = Path().apply {
                moveTo(contentLeft + 26f, headerTop + 2f)
                lineTo(contentLeft + 46f, headerTop + 6f)
                lineTo(contentLeft + 36f, headerTop + 22f)
                close()
            }
            canvas.drawPath(arrowPath, arrowFill)

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 28f
                typeface = arialBold
            }
            canvas.drawText("anteraja", contentLeft + 52f, headerTop + 40f, brandPaint)

            val phonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 20f
                textAlign = Paint.Align.RIGHT
                typeface = arialBold
            }
            canvas.drawText("021-5066 3333", contentRight, headerTop + 36f, phonePaint)
            74f
        }

        canvas.drawRect(leftX, frameTopY, rightX, bottomY, borderPaint)

        // Centered, razor-sharp Barcode (Code 128 or ITF)
        val cleanAwb = awb.trim()
        val barcodeTopY = frameTopY + 16f
        val barcodeHeight = 106
        val maxBarcodeWidth = (contentRight - contentLeft - 24f).toInt()
        val barcodeBitmap = BarcodeGenerator.generateBarcodeBitmap(
            content = cleanAwb,
            barcodeType = barcodeType,
            maxWidth = maxBarcodeWidth,
            targetHeight = barcodeHeight
        )
        val barcodeLeftX = (LABEL_WIDTH_PX - barcodeBitmap.width) / 2f
        val sharpBitmapPaint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = false
            isDither = false
        }
        canvas.drawBitmap(barcodeBitmap, barcodeLeftX, barcodeTopY, sharpBitmapPaint)

        // Centered AWB Number directly below barcode (without "Nomor Resi")
        val awbTextY = barcodeTopY + barcodeHeight + 30f
        val awbTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 26f
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.05f
            typeface = arialBold
        }
        val formattedAwb = formatAwbReadable(cleanAwb)
        canvas.drawText(formattedAwb, LABEL_WIDTH_PX / 2f, awbTextY, awbTextPaint)

        var currentY = awbTextY + 16f
        canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)

        val fullContentWidth = (contentRight - contentLeft).toInt()
        val penerimaTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 23f
            typeface = arialBold
        }

        if (buyerName.isNotBlank()) {
            currentY += 12f
            val penerimaText = "PENERIMA: ${buyerName.trim().uppercase()}"
            val buyerLayout = StaticLayout.Builder
                .obtain(penerimaText, 0, penerimaText.length, penerimaTextPaint, fullContentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(4f, 1f)
                .setMaxLines(2)
                .build()

            canvas.save()
            canvas.translate(contentLeft, currentY)
            buyerLayout.draw(canvas)
            canvas.restore()

            currentY += buyerLayout.height + 12f
            canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)
        }

        val qrSize = 132
        val qrLeft = contentRight - qrSize
        val qrTop = bottomY - qrSize - 12f
        val qrBitmap = BarcodeGenerator.generateQrCodeBitmap(cleanAwb, qrSize)
        canvas.drawBitmap(qrBitmap, qrLeft, qrTop, sharpBitmapPaint)

        if (address.isNotBlank()) {
            currentY += 12f
            val addressMaxWidth = (qrLeft - contentLeft - 14f).toInt()
            val alamatHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 22f
                typeface = arialBold
            }
            canvas.drawText("ALAMAT:", contentLeft, currentY + 20f, alamatHeaderPaint)
            currentY += 28f

            val alamatBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 23f
                typeface = arialBold
                letterSpacing = 0.02f
            }
            val alamatBody = address.trim().uppercase()
            val addrLayout = StaticLayout.Builder
                .obtain(alamatBody, 0, alamatBody.length, alamatBodyPaint, addressMaxWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1f)
                .setMaxLines(7)
                .build()

            canvas.save()
            canvas.translate(contentLeft, currentY)
            addrLayout.draw(canvas)
            canvas.restore()
        }

        return bitmap
    }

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
