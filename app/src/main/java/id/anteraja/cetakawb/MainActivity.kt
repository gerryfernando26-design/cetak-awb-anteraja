package id.anteraja.cetakawb

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : AppCompatActivity() {

    private enum class CameraAction {
        SCAN_BARCODE,
        OCR_AWB,
        OCR_ALAMAT
    }

    private lateinit var etAwb: EditText
    private lateinit var btnScanAwb: LinearLayout
    private lateinit var btnFotoAwb: LinearLayout
    private lateinit var etBuyer: EditText
    private lateinit var btnFotoAlamat: LinearLayout
    private lateinit var etAlamat: EditText
    private lateinit var btnBuat: Button
    private lateinit var tvPreviewPlaceholder: TextView
    private lateinit var ivLabelPreview: ImageView
    private lateinit var btnCetak: Button
    private lateinit var tvHubungkanPrinter: TextView
    private lateinit var tvStatusPrinter: TextView
    private lateinit var cbPrePrintedHeader: CheckBox
    private lateinit var rbEscPos: RadioButton

    private lateinit var printerManager: BluetoothPrinterManager

    private var currentLabelBitmap: Bitmap? = null
    private var lastAwb: String = ""
    private var lastBuyer: String = ""
    private var lastAlamat: String = ""

    private var pendingCameraAction: CameraAction = CameraAction.SCAN_BARCODE
    private var ocrPhotoUri: Uri? = null
    private var ocrPhotoFile: File? = null

    private val barcodeScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val scannedContents = result.contents?.trim()
        if (!scannedContents.isNullOrEmpty()) {
            etAwb.setText(scannedContents)
            etAwb.setSelection(scannedContents.length)
            Toast.makeText(
                this,
                "Berhasil memindai AWB: $scannedContents",
                Toast.LENGTH_SHORT
            ).show()
            generateLabelPreview()
        }
    }

    private val takePictureOcrLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val photoFile = ocrPhotoFile
        if (success && photoFile != null && photoFile.exists()) {
            processCapturedOcrImage(photoFile, pendingCameraAction)
        } else {
            Toast.makeText(this, "Pengambilan foto dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            executePendingCameraAction()
        } else {
            Toast.makeText(
                this,
                "Izin kamera diperlukan untuk memindai Barcode / mengambil foto teks.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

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

        val tvLabelAwb = findViewById<TextView>(R.id.tvLabelAwb)
        etAwb = findViewById(R.id.etAwb)
        btnScanAwb = findViewById(R.id.btnScanAwb)
        btnFotoAwb = findViewById(R.id.btnFotoAwb)
        etBuyer = findViewById(R.id.etBuyer)
        btnFotoAlamat = findViewById(R.id.btnFotoAlamat)
        etAlamat = findViewById(R.id.etAlamat)
        btnBuat = findViewById(R.id.btnBuat)
        tvPreviewPlaceholder = findViewById(R.id.tvPreviewPlaceholder)
        ivLabelPreview = findViewById(R.id.ivLabelPreview)
        btnCetak = findViewById(R.id.btnCetak)
        tvHubungkanPrinter = findViewById(R.id.tvHubungkanPrinter)
        tvStatusPrinter = findViewById(R.id.tvStatusPrinter)
        cbPrePrintedHeader = findViewById(R.id.cbPrePrintedHeader)
        rbEscPos = findViewById(R.id.rbEscPos)

        tvLabelAwb.paintFlags = tvLabelAwb.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvHubungkanPrinter.paintFlags = tvHubungkanPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvStatusPrinter.paintFlags = tvStatusPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG

        updatePrinterStatusUi(connectedName = null)

        // Tombol SCAN Barcode / QR
        btnScanAwb.setOnClickListener {
            requestCameraAndRun(CameraAction.SCAN_BARCODE)
        }

        // Tombol FOTO Teks AWB di samping tombol SCAN
        btnFotoAwb.setOnClickListener {
            requestCameraAndRun(CameraAction.OCR_AWB)
        }

        // Tombol FOTO ALAMAT di bagian kolom Masukan Alamat
        btnFotoAlamat.setOnClickListener {
            requestCameraAndRun(CameraAction.OCR_ALAMAT)
        }

        btnBuat.setOnClickListener {
            generateLabelPreview()
        }

        cbPrePrintedHeader.setOnCheckedChangeListener { _, _ ->
            if (lastAwb.isNotEmpty()) {
                renderAndDisplayBitmap(lastAwb, lastBuyer, lastAlamat)
            }
        }

        tvHubungkanPrinter.setOnClickListener {
            checkBluetoothPermissionsAndShowDevices()
        }

        btnCetak.setOnClickListener {
            val labelBitmap = currentLabelBitmap
            if (labelBitmap == null || lastAwb.isEmpty()) {
                Toast.makeText(
                    this,
                    "Silakan isi, scan, atau foto Nomer AWB lalu klik BUAT terlebih dahulu.",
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
                val result = if (rbEscPos.isChecked) {
                    printerManager.printEscPosBitmap(labelBitmap)
                } else {
                    printerManager.printTsplBitmap(labelBitmap)
                }

                btnCetak.isEnabled = true
                btnCetak.text = "CETAK"

                if (result.isSuccess) {
                    Toast.makeText(
                        this@MainActivity,
                        "Berhasil mencetak label 80mm x 100mm ($lastAwb)!",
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

    private fun requestCameraAndRun(action: CameraAction) {
        pendingCameraAction = action
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            executePendingCameraAction()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun executePendingCameraAction() {
        when (pendingCameraAction) {
            CameraAction.SCAN_BARCODE -> launchBarcodeScanner()
            CameraAction.OCR_AWB, CameraAction.OCR_ALAMAT -> launchOcrCamera()
        }
    }

    private fun launchBarcodeScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.ALL_CODE_TYPES)
            setPrompt("Arahkan kamera ke Barcode atau QR Code Nomer AWB")
            setCameraId(0)
            setBeepEnabled(true)
            setBarcodeImageEnabled(false)
            setOrientationLocked(true)
        }
        barcodeScanLauncher.launch(options)
    }

    private fun launchOcrCamera() {
        try {
            val tempFile = File.createTempFile("ocr_capture_", ".jpg", cacheDir)
            ocrPhotoFile = tempFile
            val uri = FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.fileprovider",
                tempFile
            )
            ocrPhotoUri = uri
            takePictureOcrLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Gagal membuka kamera: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun processCapturedOcrImage(photoFile: File, action: CameraAction) {
        Toast.makeText(this, "Membaca teks dari foto...", Toast.LENGTH_SHORT).show()

        val bitmap = decodeRotatedBitmap(photoFile)
        if (bitmap == null) {
            Toast.makeText(this, "Gagal memproses gambar dari kamera.", Toast.LENGTH_SHORT).show()
            return
        }

        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val rawText = visionText.text.trim()
                if (rawText.isEmpty()) {
                    Toast.makeText(
                        this,
                        "Tidak ada teks yang terbaca. Pastikan foto jelas dan tidak buram.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@addOnSuccessListener
                }

                when (action) {
                    CameraAction.OCR_AWB -> {
                        val extractedAwb = extractAwbFromOcrText(rawText)
                        etAwb.setText(extractedAwb)
                        etAwb.setSelection(extractedAwb.length)
                        Toast.makeText(
                            this,
                            "Nomer AWB terbaca: $extractedAwb",
                            Toast.LENGTH_SHORT
                        ).show()
                        generateLabelPreview()
                    }
                    CameraAction.OCR_ALAMAT -> {
                        val cleanedAddress = cleanAddressOcrText(rawText)
                        etAlamat.setText(cleanedAddress)
                        etAlamat.setSelection(cleanedAddress.length)
                        Toast.makeText(
                            this,
                            "Teks alamat berhasil dimasukkan!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    else -> Unit
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(
                    this,
                    "Gagal mengenali teks: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
    }

    private fun decodeRotatedBitmap(file: File): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inSampleSize = 2
        }
        val rawBitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        return try {
            val exif = ExifInterface(file.absolutePath)
            val orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
            val rotationDegrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            } else {
                rawBitmap
            }
        } catch (_: Exception) {
            rawBitmap
        }
    }

    /**
     * Extracts Anteraja AWB number (e.g., 14-digit number starting with 110 or longest alphanumeric tracking token)
     */
    private fun extractAwbFromOcrText(rawText: String): String {
        val collapsedDigits = rawText.replace(Regex("(?<=\\d)\\s+(?=\\d)"), "")
        val anterajaMatch = Regex("\\b110\\d{11}\\b").find(collapsedDigits)
        if (anterajaMatch != null) {
            return anterajaMatch.value
        }

        val longDigitMatch = Regex("\\b\\d{10,18}\\b").find(collapsedDigits)
        if (longDigitMatch != null) {
            return longDigitMatch.value
        }

        val alphaNumTokens = Regex("[A-Z0-9]{8,20}")
            .findAll(rawText.uppercase())
            .map { it.value }
            .filter { token -> token.any { it.isDigit() } }
            .toList()

        if (alphaNumTokens.isNotEmpty()) {
            return alphaNumTokens.maxByOrNull { it.length } ?: alphaNumTokens.first()
        }

        return rawText.lines().firstOrNull { it.isNotBlank() }?.trim() ?: rawText
    }

    private fun cleanAddressOcrText(rawText: String): String {
        return rawText
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun generateLabelPreview() {
        val awbInput = etAwb.text.toString().trim()
        if (awbInput.isEmpty()) {
            etAwb.error = "Nomer AWB wajib diisi, di-scan, atau difoto!"
            etAwb.requestFocus()
            return
        }

        val buyerInput = etBuyer.text.toString().trim()
        val alamatInput = etAlamat.text.toString().trim()

        lastAwb = awbInput
        lastBuyer = buyerInput
        lastAlamat = alamatInput

        renderAndDisplayBitmap(awbInput, buyerInput, alamatInput)

        if (!printerManager.isConnected()) {
            Toast.makeText(
                this,
                "Label 80x100mm dibuat! Klik HUBUNGKAN PRINTER / BTP sebelum mencetak.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                this,
                "Label 80x100mm siap! Silakan klik CETAK.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun renderAndDisplayBitmap(awb: String, buyer: String, alamat: String) {
        val bitmap = LabelRenderer.renderLabelBitmap(
            awb = awb,
            buyerName = buyer,
            address = alamat,
            leaveSpaceForPrePrintedHeader = cbPrePrintedHeader.isChecked
        )
        currentLabelBitmap = bitmap

        tvPreviewPlaceholder.visibility = View.GONE
        ivLabelPreview.visibility = View.VISIBLE
        ivLabelPreview.setImageBitmap(bitmap)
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
