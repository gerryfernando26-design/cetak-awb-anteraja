package id.anteraja.cetakawb

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var etAwb: EditText
    private lateinit var etBuyer: EditText
    private lateinit var etAlamat: EditText
    private lateinit var btnBuat: Button
    private lateinit var tvPreviewPlaceholder: TextView
    private lateinit var ivLabelPreview: ImageView
    private lateinit var btnCetak: Button
    private lateinit var tvHubungkanPrinter: TextView
    private lateinit var tvStatusPrinter: TextView
    private lateinit var rbTspl: RadioButton

    private lateinit var printerManager: BluetoothPrinterManager

    private var currentLabelBitmap: Bitmap? = null
    private var lastAwb: String = ""
    private var lastBuyer: String = ""
    private var lastAlamat: String = ""

    private val bluetoothPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions.values.all { it }
        if (granted) {
            showPairedPrintersDialog()
        } else {
            Toast.makeText(
                this,
                "Izin Bluetooth diperlukan untuk melihat printer yang terhubung di HP.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        printerManager = BluetoothPrinterManager(this)

        // Bind Views
        val tvLabelAwb = findViewById<TextView>(R.id.tvLabelAwb)
        etAwb = findViewById(R.id.etAwb)
        etBuyer = findViewById(R.id.etBuyer)
        etAlamat = findViewById(R.id.etAlamat)
        btnBuat = findViewById(R.id.btnBuat)
        tvPreviewPlaceholder = findViewById(R.id.tvPreviewPlaceholder)
        ivLabelPreview = findViewById(R.id.ivLabelPreview)
        btnCetak = findViewById(R.id.btnCetak)
        tvHubungkanPrinter = findViewById(R.id.tvHubungkanPrinter)
        tvStatusPrinter = findViewById(R.id.tvStatusPrinter)
        rbTspl = findViewById(R.id.rbTspl)

        // Apply underline formatting matching the mockup
        tvLabelAwb.paintFlags = tvLabelAwb.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvHubungkanPrinter.paintFlags = tvHubungkanPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvStatusPrinter.paintFlags = tvStatusPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG

        updatePrinterStatusUi(connectedName = null)

        // Step 1: Click BUAT -> Generate 100mm x 150mm label with Code 128 barcode + AWB
        btnBuat.setOnClickListener {
            val awbInput = etAwb.text.toString().trim()
            if (awbInput.isEmpty()) {
                etAwb.error = "Nomer AWB wajib diisi!"
                etAwb.requestFocus()
                return@setOnClickListener
            }

            val buyerInput = etBuyer.text.toString().trim()
            val alamatInput = etAlamat.text.toString().trim()

            lastAwb = awbInput
            lastBuyer = buyerInput
            lastAlamat = alamatInput

            val bitmap = LabelRenderer.renderLabelBitmap(
                awb = awbInput,
                buyerName = buyerInput,
                address = alamatInput
            )
            currentLabelBitmap = bitmap

            tvPreviewPlaceholder.visibility = View.GONE
            ivLabelPreview.visibility = View.VISIBLE
            ivLabelPreview.setImageBitmap(bitmap)

            if (!printerManager.isConnected()) {
                Toast.makeText(
                    this,
                    "Label 100x150mm dibuat! Klik HUBUNGKAN PRINTER / BTP sebelum mencetak.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                Toast.makeText(
                    this,
                    "Label siap! Printer telah terhubung, silakan klik CETAK.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        // Step 2: Click HUBUNGKAN PRINTER / BTP -> Pick from paired Bluetooth printers on phone
        tvHubungkanPrinter.setOnClickListener {
            checkBluetoothPermissionsAndShowDevices()
        }

        // Step 3: Click CETAK -> Verify printer is connected, then print 100mm x 150mm label
        btnCetak.setOnClickListener {
            val labelBitmap = currentLabelBitmap
            if (labelBitmap == null || lastAwb.isEmpty()) {
                Toast.makeText(
                    this,
                    "Silakan isi Nomer AWB dan klik tombol BUAT terlebih dahulu.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            if (!printerManager.isConnected()) {
                AlertDialog.Builder(this)
                    .setTitle("Printer Belum Terhubung")
                    .setMessage("Pastikan status menunjukkan PRINTER TELAH TERHUBUNG. Hubungkan printer Bluetooth sekarang?")
                    .setPositiveButton("HUBUNGKAN PRINTER") { _, _ ->
                        checkBluetoothPermissionsAndShowDevices()
                    }
                    .setNegativeButton("Batal", null)
                    .show()
                return@setOnClickListener
            }

            btnCetak.isEnabled = false
            btnCetak.text = "MENCETAK..."

            lifecycleScope.launch {
                val result = if (rbTspl.isChecked) {
                    printerManager.printTsplLabel(lastAwb, lastBuyer, lastAlamat)
                } else {
                    printerManager.printEscPosBitmap(labelBitmap)
                }

                btnCetak.isEnabled = true
                btnCetak.text = "CETAK"

                if (result.isSuccess) {
                    Toast.makeText(
                        this@MainActivity,
                        "Berhasil mencetak label AWB $lastAwb (100mm x 150mm)!",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    updatePrinterStatusUi(connectedName = null)
                    Toast.makeText(
                        this@MainActivity,
                        result.exceptionOrNull()?.message ?: "Gagal mencetak ke printer.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun checkBluetoothPermissionsAndShowDevices() {
        if (!printerManager.isBluetoothSupported()) {
            Toast.makeText(this, "Perangkat ini tidak mendukung Bluetooth.", Toast.LENGTH_LONG).show()
            return
        }

        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            bluetoothPermissionLauncher.launch(missing.toTypedArray())
        } else {
            showPairedPrintersDialog()
        }
    }

    @SuppressLint("MissingPermission")
    private fun showPairedPrintersDialog() {
        if (!printerManager.isBluetoothEnabled()) {
            Toast.makeText(this, "Aktifkan Bluetooth HP terlebih dahulu.", Toast.LENGTH_SHORT).show()
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }

        val devices: List<BluetoothDevice> = printerManager.getPairedDevices()
        if (devices.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Belum Ada Printer Terpasang")
                .setMessage("Belum ada perangkat Bluetooth yang terhubung/paired di HP Anda. Buka Pengaturan Bluetooth HP untuk memasangkan printer terlebih dahulu.")
                .setPositiveButton("Pengaturan Bluetooth") { _, _ ->
                    startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
                .setNegativeButton("Tutup", null)
                .show()
            return
        }

        val deviceLabels = devices.map { device ->
            val name = device.name ?: "Perangkat Tanpa Nama"
            "$name\n(${device.address})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Pilih Printer Bluetooth Terpasang")
            .setItems(deviceLabels) { _, which ->
                val selectedDevice = devices[which]
                connectToSelectedPrinter(selectedDevice)
            }
            .setNeutralButton("Pengaturan Bluetooth") { _, _ ->
                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    @SuppressLint("MissingPermission")
    private fun connectToSelectedPrinter(device: BluetoothDevice) {
        tvStatusPrinter.text = "STATUS : MENGHUBUNGKAN KE ${device.name ?: device.address}..."
        tvStatusPrinter.setTextColor(Color.parseColor("#FF8C00"))

        lifecycleScope.launch {
            val result = printerManager.connect(device)
            if (result.isSuccess) {
                val printerName = result.getOrNull() ?: device.address
                updatePrinterStatusUi(connectedName = printerName)
                Toast.makeText(
                    this@MainActivity,
                    "PRINTER TELAH TERHUBUNG ($printerName)",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                updatePrinterStatusUi(connectedName = null)
                Toast.makeText(
                    this@MainActivity,
                    result.exceptionOrNull()?.message ?: "Gagal terhubung ke printer.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun updatePrinterStatusUi(connectedName: String?) {
        if (connectedName != null) {
            tvStatusPrinter.text = "STATUS : PRINTER TELAH TERHUBUNG ($connectedName)"
            tvStatusPrinter.setTextColor(Color.parseColor("#008000"))
        } else {
            tvStatusPrinter.text = "STATUS : PRINTER BELUM TERHUBUNG"
            tvStatusPrinter.setTextColor(Color.parseColor("#9400D3"))
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        printerManager.disconnect()
    }
}
