package id.anteraja.cetakawb

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

object Code128Generator {

    private val PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
        "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
        "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
        "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
        "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
        "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
        "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
        "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
        "114131", "311141", "411131", "211412", "211214", "211232", "2331112"
    )

    private const val START_B = 104
    private const val START_C = 105
    private const val STOP_CODE = 106

    fun generateBarcodeBitmap(content: String, maxWidth: Int, targetHeight: Int): Bitmap {
        val cleanText = content.trim().filter { it.code in 32..126 }
        val encodedValues = mutableListOf<Int>()

        // Use high-density Code 128C when input is purely numeric with even length (e.g. 14-digit Anteraja AWB)
        val isEvenDigits = cleanText.length >= 4 &&
            cleanText.length % 2 == 0 &&
            cleanText.all { it.isDigit() }

        if (isEvenDigits) {
            encodedValues.add(START_C)
            var checksum = START_C
            var position = 1
            var idx = 0
            while (idx < cleanText.length) {
                val pairValue = cleanText.substring(idx, idx + 2).toInt()
                encodedValues.add(pairValue)
                checksum += position * pairValue
                position++
                idx += 2
            }
            encodedValues.add(checksum % 103)
            encodedValues.add(STOP_CODE)
        } else {
            encodedValues.add(START_B)
            var checksum = START_B
            cleanText.forEachIndexed { index, ch ->
                val value = ch.code - 32
                encodedValues.add(value)
                checksum += (index + 1) * value
            }
            encodedValues.add(checksum % 103)
            encodedValues.add(STOP_CODE)
        }

        val modules = mutableListOf<Int>()
        // Standard 10-module leading quiet zone for reliable scanning
        repeat(10) { modules.add(0) }

        for (codeVal in encodedValues) {
            val pattern = PATTERNS[codeVal]
            for (i in pattern.indices) {
                val width = pattern[i].digitToInt()
                val isBar = (i % 2 == 0)
                repeat(width) {
                    modules.add(if (isBar) 1 else 0)
                }
            }
        }

        // Standard 10-module trailing quiet zone
        repeat(10) { modules.add(0) }

        // Snap module width to exact integer pixels so bars are razor-sharp and never blurry
        val pxPerModule = maxOf(1, minOf(3, maxWidth / modules.size))
        val actualWidth = pxPerModule * modules.size

        val bitmap = Bitmap.createBitmap(actualWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }

        for (i in modules.indices) {
            if (modules[i] == 1) {
                val left = (i * pxPerModule).toFloat()
                val right = ((i + 1) * pxPerModule).toFloat()
                canvas.drawRect(left, 0f, right, targetHeight.toFloat(), paint)
            }
        }
        return bitmap
    }

    fun generateQrCodeBitmap(content: String, sizePx: Int): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 0,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bitMatrix = QRCodeWriter().encode(
            content.trim(),
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints
        )
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (y in 0 until sizePx) {
            for (x in 0 until sizePx) {
                bitmap.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }
}
