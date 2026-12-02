package id.anteraja.cetakawb

import android.content.Context
import org.json.JSONArray
import java.util.UUID

object HistoryStorage {

    private const val PREFS_NAME = "cetak_awb_history_prefs"
    private const val KEY_RECORDS = "history_records_json"
    private const val MAX_RECORDS = 500

    fun getAll(context: Context): MutableList<HistoryRecord> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECORDS, null) ?: return mutableListOf()
        val list = mutableListOf<HistoryRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val record = HistoryRecord.fromJson(obj)
                if (record != null) {
                    list.add(record)
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun addRecord(
        context: Context,
        awb: String,
        buyer: String,
        alamat: String,
        barcodeType: BarcodeType,
        prePrintedHeader: Boolean
    ) {
        val list = getAll(context)
        val now = System.currentTimeMillis()

        list.removeAll {
            it.awb.equals(awb.trim(), ignoreCase = true) &&
                it.buyer.equals(buyer.trim(), ignoreCase = true) &&
                it.alamat.equals(alamat.trim(), ignoreCase = true) &&
                it.barcodeType == barcodeType
        }

        val newRecord = HistoryRecord(
            id = UUID.randomUUID().toString(),
            timestamp = now,
            awb = awb.trim(),
            buyer = buyer.trim(),
            alamat = alamat.trim(),
            barcodeType = barcodeType,
            prePrintedHeader = prePrintedHeader
        )
        list.add(0, newRecord)

        if (list.size > MAX_RECORDS) {
            list.subList(MAX_RECORDS, list.size).clear()
        }
        saveAll(context, list)
    }

    fun deleteById(context: Context, id: String) {
        val list = getAll(context)
        list.removeAll { it.id == id }
        saveAll(context, list)
    }

    fun deleteByIds(context: Context, ids: Set<String>) {
        if (ids.isEmpty()) return
        val list = getAll(context)
        list.removeAll { ids.contains(it.id) }
        saveAll(context, list)
    }

    fun clearAll(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_RECORDS).apply()
    }

    private fun saveAll(context: Context, list: List<HistoryRecord>) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(item.toJson())
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_RECORDS, arr.toString()).apply()
    }
}
