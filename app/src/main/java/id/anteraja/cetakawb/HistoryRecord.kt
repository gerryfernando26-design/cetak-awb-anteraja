package id.anteraja.cetakawb

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HistoryRecord(
    val id: String,
    val timestamp: Long,
    val awb: String,
    val buyer: String,
    val alamat: String,
    val barcodeType: BarcodeType,
    val prePrintedHeader: Boolean
) {
    fun formattedDate(): String {
        val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        return sdf.format(Date(timestamp))
    }

    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("timestamp", timestamp)
            put("awb", awb)
            put("buyer", buyer)
            put("alamat", alamat)
            put("barcodeType", barcodeType.code)
            put("prePrintedHeader", prePrintedHeader)
        }
    }

    companion object {
        fun fromJson(obj: JSONObject): HistoryRecord? {
            val awb = obj.optString("awb", "").trim()
            if (awb.isEmpty()) return null
            val id = obj.optString("id", System.currentTimeMillis().toString())
            val timestamp = obj.optLong("timestamp", System.currentTimeMillis())
            val buyer = obj.optString("buyer", "")
            val alamat = obj.optString("alamat", "")
            val barcodeType = BarcodeType.fromCode(obj.optString("barcodeType", "CODE_128"))
            val prePrintedHeader = obj.optBoolean("prePrintedHeader", true)
            return HistoryRecord(
                id = id,
                timestamp = timestamp,
                awb = awb,
                buyer = buyer,
                alamat = alamat,
                barcodeType = barcodeType,
                prePrintedHeader = prePrintedHeader
            )
        }
    }
}
