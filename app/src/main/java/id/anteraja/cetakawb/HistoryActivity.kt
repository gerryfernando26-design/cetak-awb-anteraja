package id.anteraja.cetakawb

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class HistoryActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SELECTED_AWB = "extra_selected_awb"
        const val EXTRA_SELECTED_BUYER = "extra_selected_buyer"
        const val EXTRA_SELECTED_ALAMAT = "extra_selected_alamat"
        const val EXTRA_SELECTED_BARCODE_TYPE = "extra_selected_barcode_type"
        const val EXTRA_SELECTED_PREPRINTED = "extra_selected_preprinted"
    }

    private lateinit var etSearchHistory: EditText
    private lateinit var btnClearSearch: TextView
    private lateinit var spinnerSortHistory: Spinner
    private lateinit var cbSelectAllHistory: CheckBox
    private lateinit var tvSelectedCount: TextView
    private lateinit var btnDeleteSelected: Button
    private lateinit var tvHistoryCount: TextView
    private lateinit var tvHistoryPrinterStatus: TextView
    private lateinit var rvHistory: RecyclerView
    private lateinit var tvEmptyHistory: TextView

    private lateinit var adapter: HistoryAdapter
    private var allRecords: MutableList<HistoryRecord> = mutableListOf()
    private var currentVisibleRecords: List<HistoryRecord> = emptyList()
    private var currentSortIndex: Int = 0
    private var currentQuery: String = ""
    private var isUpdatingSelectAllCheckbox: Boolean = false

    private val sortOptions = listOf(
        "Tanggal (Terbaru)",
        "Tanggal (Terlama)",
        "Nama (A - Z)",
        "Nama (Z - A)",
        "No AWB (A - Z)",
        "No AWB (Z - A)"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val btnBack = findViewById<Button>(R.id.btnHistoryBack)
        val btnClearAll = findViewById<Button>(R.id.btnHistoryClearAll)
        etSearchHistory = findViewById(R.id.etSearchHistory)
        btnClearSearch = findViewById(R.id.btnClearSearch)
        spinnerSortHistory = findViewById(R.id.spinnerSortHistory)
        cbSelectAllHistory = findViewById(R.id.cbSelectAllHistory)
        tvSelectedCount = findViewById(R.id.tvSelectedCount)
        btnDeleteSelected = findViewById(R.id.btnHistoryDeleteSelected)
        tvHistoryCount = findViewById(R.id.tvHistoryCount)
        tvHistoryPrinterStatus = findViewById(R.id.tvHistoryPrinterStatus)
        rvHistory = findViewById(R.id.rvHistory)
        tvEmptyHistory = findViewById(R.id.tvEmptyHistory)

        updatePrinterStatusIndicator()

        val spinnerAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            sortOptions
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerSortHistory.adapter = spinnerAdapter
        spinnerSortHistory.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                currentSortIndex = position
                applyFilterAndSort()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        adapter = HistoryAdapter(
            onLoadClicked = { record ->
                returnSelectedRecordToMain(record)
            },
            onReprintClicked = { record ->
                reprintRecordDirectly(record)
            },
            onSelectionChanged = { selectedIds ->
                updateSelectionUi(selectedIds)
            }
        )

        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = adapter

        cbSelectAllHistory.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingSelectAllCheckbox) return@setOnCheckedChangeListener
            if (isChecked) {
                adapter.selectAllVisible()
            } else {
                adapter.clearSelection()
            }
        }

        btnDeleteSelected.setOnClickListener {
            val selectedIds = adapter.getSelectedIds()
            if (selectedIds.isEmpty()) {
                Toast.makeText(
                    this,
                    "Centang kotak ceklis pada riwayat yang ingin dihapus terlebih dahulu.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            AlertDialog.Builder(this)
                .setTitle("Hapus Riwayat Terpilih?")
                .setMessage("Hapus ${selectedIds.size} data riwayat yang dicentang?")
                .setPositiveButton("HAPUS TERPILIH") { _, _ ->
                    HistoryStorage.deleteByIds(this, selectedIds)
                    adapter.clearSelection()
                    loadRecordsFromStorage()
                    Toast.makeText(
                        this,
                        "${selectedIds.size} riwayat terpilih berhasil dihapus.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        etSearchHistory.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                currentQuery = s?.toString()?.trim().orEmpty()
                btnClearSearch.visibility = if (currentQuery.isNotEmpty()) View.VISIBLE else View.GONE
                applyFilterAndSort()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        btnClearSearch.setOnClickListener {
            etSearchHistory.setText("")
        }

        btnBack.setOnClickListener {
            finish()
        }

        btnClearAll.setOnClickListener {
            if (allRecords.isEmpty()) {
                Toast.makeText(this, "Riwayat sudah kosong.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            AlertDialog.Builder(this)
                .setTitle("Hapus Semua History?")
                .setMessage("Semua data riwayat resi yang tersimpan akan dihapus permanen.")
                .setPositiveButton("HAPUS SEMUA") { _, _ ->
                    HistoryStorage.clearAll(this)
                    adapter.clearSelection()
                    loadRecordsFromStorage()
                    Toast.makeText(this, "Semua riwayat berhasil dihapus.", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        loadRecordsFromStorage()
    }

    private fun updateSelectionUi(selectedIds: Set<String>) {
        val count = selectedIds.size
        tvSelectedCount.text = "$count dipilih"
        btnDeleteSelected.text = if (count > 0) "HAPUS TERPILIH ($count)" else "HAPUS TERPILIH"

        isUpdatingSelectAllCheckbox = true
        cbSelectAllHistory.isChecked = currentVisibleRecords.isNotEmpty() &&
            count == currentVisibleRecords.size
        isUpdatingSelectAllCheckbox = false
    }

    private fun updatePrinterStatusIndicator() {
        val manager = PrinterHolder.getManager(this)
        val name = PrinterHolder.connectedPrinterName
        if (manager.isConnected() && !name.isNullOrBlank()) {
            tvHistoryPrinterStatus.text = "PRINTER TERHUBUNG ($name)"
            tvHistoryPrinterStatus.setTextColor(Color.parseColor("#008000"))
        } else {
            tvHistoryPrinterStatus.text = "PRINTER BELUM TERHUBUNG"
            tvHistoryPrinterStatus.setTextColor(Color.parseColor("#9400D3"))
        }
    }

    private fun loadRecordsFromStorage() {
        allRecords = HistoryStorage.getAll(this)
        applyFilterAndSort()
    }

    private fun applyFilterAndSort() {
        val q = currentQuery.lowercase()
        val filtered = if (q.isEmpty()) {
            allRecords.toList()
        } else {
            allRecords.filter { rec ->
                rec.awb.lowercase().contains(q) ||
                    rec.buyer.lowercase().contains(q) ||
                    rec.alamat.lowercase().contains(q) ||
                    rec.formattedDate().lowercase().contains(q) ||
                    rec.barcodeType.label.lowercase().contains(q)
            }
        }

        val sorted = when (currentSortIndex) {
            0 -> filtered.sortedByDescending { it.timestamp }
            1 -> filtered.sortedBy { it.timestamp }
            2 -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
                it.buyer.ifBlank { "zzz" }
            })
            3 -> filtered.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) {
                it.buyer
            })
            4 -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) {
                it.awb
            })
            5 -> filtered.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) {
                it.awb
            })
            else -> filtered
        }

        currentVisibleRecords = sorted
        adapter.submitList(sorted)
        tvHistoryCount.text = "Menampilkan ${sorted.size} dari ${allRecords.size} data"

        if (sorted.isEmpty()) {
            rvHistory.visibility = View.GONE
            tvEmptyHistory.visibility = View.VISIBLE
            tvEmptyHistory.text = if (allRecords.isEmpty()) {
                "Belum ada riwayat resi yang tercetak.\nData otomatis tersimpan setelah tombol CETAK ditekan dan resi berhasil tercetak."
            } else {
                "Tidak ditemukan data yang cocok dengan pencarian \"$currentQuery\"."
            }
        } else {
            rvHistory.visibility = View.VISIBLE
            tvEmptyHistory.visibility = View.GONE
        }
    }

    private fun returnSelectedRecordToMain(record: HistoryRecord) {
        val resultIntent = Intent().apply {
            putExtra(EXTRA_SELECTED_AWB, record.awb)
            putExtra(EXTRA_SELECTED_BUYER, record.buyer)
            putExtra(EXTRA_SELECTED_ALAMAT, record.alamat)
            putExtra(EXTRA_SELECTED_BARCODE_TYPE, record.barcodeType.code)
            putExtra(EXTRA_SELECTED_PREPRINTED, record.prePrintedHeader)
        }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }

    private fun reprintRecordDirectly(record: HistoryRecord) {
        val printerManager = PrinterHolder.getManager(this)
        if (!printerManager.isConnected()) {
            AlertDialog.Builder(this)
                .setTitle("Printer Belum Terhubung")
                .setMessage("Printer Bluetooth belum terhubung. Muat data resi ${record.awb} ke halaman utama untuk menghubungkan printer & mencetak?")
                .setPositiveButton("MUAT & HUBUNGKAN") { _, _ ->
                    returnSelectedRecordToMain(record)
                }
                .setNegativeButton("Batal", null)
                .show()
            return
        }

        Toast.makeText(this, "Mencetak ulang resi ${record.awb}...", Toast.LENGTH_SHORT).show()

        lifecycleScope.launch {
            val bitmap = LabelRenderer.renderLabelBitmap(
                awb = record.awb,
                buyerName = record.buyer,
                address = record.alamat,
                barcodeType = record.barcodeType,
                leaveSpaceForPrePrintedHeader = record.prePrintedHeader
            )

            val result = if (PrinterHolder.useEscPosProtocol) {
                printerManager.printEscPosBitmap(bitmap)
            } else {
                printerManager.printTsplBitmap(bitmap)
            }

            if (result.isSuccess) {
                Toast.makeText(
                    this@HistoryActivity,
                    "Berhasil mencetak ulang resi ${record.awb}!",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                PrinterHolder.connectedPrinterName = null
                updatePrinterStatusIndicator()
                Toast.makeText(
                    this@HistoryActivity,
                    result.exceptionOrNull()?.message ?: "Gagal mencetak ulang.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
}
