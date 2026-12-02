package id.anteraja.cetakawb

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private enum class CameraAction {
        SCAN_BARCODE,
        OCR_AWB,
        OCR_ALAMAT
    }

    private lateinit var btnHistory: LinearLayout
    private lateinit var tvHistoryBtnLabel: TextView
    private lateinit var rgBarcodeType: RadioGroup
    private lateinit var rbItf: RadioButton
    private lateinit var rbCode128: RadioButton
    private lateinit var etAwb: EditText
    private lateinit var btnScanAwb: LinearLayout
    private lateinit var btnFotoAwb: LinearLayout
    private lateinit var etBuyer: EditText
    private lateinit var btnFotoAlamat: LinearLayout
    private lateinit var etAlamat: EditText
    private lateinit var btnClear: Button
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
    private var lastBarcodeType: BarcodeType = BarcodeType.ITF

    private var pendingCameraAction: CameraAction = CameraAction.SCAN_BARCODE
    private var ocrPhotoUri: Uri? = null
    private var ocrPhotoFile: File? = null

    private val historyLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        updateHistoryButtonCount()
        syncPrinterStatusFromHolder()
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val data = result.data!!
            val selAwb = data.getStringExtra(HistoryActivity.EXTRA_SELECTED_AWB).orEmpty()
            val selBuyer = data.getStringExtra(HistoryActivity.EXTRA_SELECTED_BUYER).orEmpty()
            val selAlamat = data.getStringExtra(HistoryActivity.EXTRA_SELECTED_ALAMAT).orEmpty()
            val selType = BarcodeType.fromCode(
                data.getStringExtra(HistoryActivity.EXTRA_SELECTED_BARCODE_TYPE)
            )
            val selPrePrinted = data.getBooleanExtra(HistoryActivity.EXTRA_SELECTED_PREPRINTED, true)

            etAwb.setText(selAwb)
            etAwb.setSelection(selAwb.length)
            etBuyer.setText(selBuyer)
            etAlamat.setText(selAlamat)
            cbPrePrintedHeader.isChecked = selPrePrinted
            if (selType == BarcodeType.CODE_128) {
                rbCode128.isChecked = true
            } else {
                rbItf.isChecked = true
            }

            if (selAwb.isNotEmpty()) {
                lastAwb = selAwb
                lastBuyer = selBuyer
                lastAlamat = selAlamat
                lastBarcodeType = selType
                renderAndDisplayBitmap(selAwb, selBuyer, selAlamat, selType)
                Toast.makeText(
                    this,
                    "Data resi $selAwb dimuat dari History.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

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

    private val cropImageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val croppedPath = result.data?.getStringExtra(CropImageActivity.EXTRA_CROPPED_PATH)
            if (!croppedPath.isNullOrBlank()) {
                val croppedFile = File(croppedPath)
                if (croppedFile.exists()) {
                    processCroppedOcrImage(croppedFile, pendingCameraAction)
                }
            }
        } else {
            Toast.makeText(this, "Crop foto dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private val takePictureOcrLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val photoFile = ocrPhotoFile
        if (success && photoFile != null && photoFile.exists()) {
            val hint = if (pendingCameraAction == CameraAction.OCR_AWB) {
                "Crop Teks Nomer AWB lalu tekan GUNAKAN CROP"
            } else {
                "Crop Teks Alamat lalu tekan GUNAKAN CROP"
            }
            val cropIntent = Intent(this, CropImageActivity::class.java).apply {
                putExtra(CropImageActivity.EXTRA_SOURCE_PATH, photoFile.absolutePath)
                putExtra(CropImageActivity.EXTRA_CROP_HINT, hint)
            }
            cropImageLauncher.launch(cropIntent)
        } else {
            Toast.makeText(this, "Pengambilan foto dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private val galleryPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) {
            Toast.makeText(this, "Pemilihan gambar dari galeri dibatalkan.", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        handleSelectedGalleryImage(uri)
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

        printerManager = PrinterHolder.getManager(this)

        btnHistory = findViewById(R.id.btnHistory)
        tvHistoryBtnLabel = findViewById(R.id.tvHistoryBtnLabel)
        rgBarcodeType = findViewById(R.id.rgBarcodeType)
        rbItf = findViewById(R.id.rbItf)
        rbCode128 = findViewById(R.id.rbCode128)
        val tvLabelAwb = findViewById<TextView>(R.id.tvLabelAwb)
        etAwb = findViewById(R.id.etAwb)
        btnScanAwb = findViewById(R.id.btnScanAwb)
        btnFotoAwb = findViewById(R.id.btnFotoAwb)
        etBuyer = findViewById(R.id.etBuyer)
        btnFotoAlamat = findViewById(R.id.btnFotoAlamat)
        etAlamat = findViewById(R.id.etAlamat)
        btnClear = findViewById(R.id.btnClear)
        btnBuat = findViewById(R.id.btnBuat)
        tvPreviewPlaceholder = findViewById(R.id.tvPreviewPlaceholder)
        ivLabelPreview = findViewById(R.id.ivLabelPreview)
        btnCetak = findViewById(R.id.btnCetak)
        tvHubungkanPrinter = findViewById(R.id.tvHubungkanPrinter)
        tvStatusPrinter = findViewById(R.id.tvStatusPrinter)
        cbPrePrintedHeader = findViewById(R.id.cbPrePrintedHeader)
        rbEscPos = findViewById(R.id.rbEscPos)
        val tvAppVersion = findViewById<TextView>(R.id.tvAppVersion)
        val btnCheckUpdate = findViewById<TextView>(R.id.btnCheckUpdate)

        tvLabelAwb.paintFlags = tvLabelAwb.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvHubungkanPrinter.paintFlags = tvHubungkanPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        tvStatusPrinter.paintFlags = tvStatusPrinter.paintFlags or Paint.UNDERLINE_TEXT_FLAG

        try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            tvAppVersion.text = "Versi Aplikasi ${pInfo.versionName} (Build $vCode)"
        } catch (_: Exception) {
            tvAppVersion.text = "Versi Aplikasi 6.0"
        }

        // ITF selected as default
        rbItf.isChecked = true
        lastBarcodeType = BarcodeType.ITF

        syncPrinterStatusFromHolder()
        updateHistoryButtonCount()

        btnCheckUpdate.setOnClickListener {
            btnCheckUpdate.text = "MENGECEK..."
            AppUpdater.checkForUpdates(
                this,
                lifecycleScope,
                manualCheck = true
            ) { hasUpdate, isLatest ->
                when {
                    hasUpdate -> {
                        btnCheckUpdate.text = "UPDATE TERSEDIA"
                    }
                    isLatest -> {
                        btnCheckUpdate.text = "Aplikasi Anda Terbaru"
                    }
                    else -> {
                        btnCheckUpdate.text = "CEK UPDATE"
                    }
                }
            }
        }

        // Cek pembaruan otomatis secara senyap saat aplikasi dibuka
        AppUpdater.checkForUpdates(this, lifecycleScope, manualCheck = false)

        btnHistory.setOnClickListener {
            PrinterHolder.useEscPosProtocol = rbEscPos.isChecked
            val intent = Intent(this, HistoryActivity::class.java)
            historyLauncher.launch(intent)
        }

        rgBarcodeType.setOnCheckedChangeListener { _, _ ->
            if (lastAwb.isNotEmpty()) {
                val selectedType = getSelectedBarcodeType()
                val digitsOnly = lastAwb.filter { !it.isWhitespace() }
                if (selectedType == BarcodeType.ITF && !digitsOnly.all { it.isDigit() }) {
                    Toast.makeText(
                        this,
                        "Jenis barcode ITF hanya mendukung angka (0-9).",
                        Toast.LENGTH_SHORT
                    ).show()
                    rbCode128.isChecked = true
                    return@setOnCheckedChangeListener
                }
                lastBarcodeType = selectedType
                renderAndDisplayBitmap(lastAwb, lastBuyer, lastAlamat, selectedType)
            }
        }

        btnScanAwb.setOnClickListener {
            requestCameraAndRun(CameraAction.SCAN_BARCODE)
        }

        btnFotoAwb.setOnClickListener {
            showImageSourcePicker(CameraAction.OCR_AWB)
        }

        btnFotoAlamat.setOnClickListener {
            showImageSourcePicker(CameraAction.OCR_ALAMAT)
        }

        btnClear.setOnClickListener {
            clearAllInputs()
        }

        btnBuat.setOnClickListener {
            generateLabelPreview()
        }

        cbPrePrintedHeader.setOnCheckedChangeListener { _, _ ->
            if (lastAwb.isNotEmpty()) {
                renderAndDisplayBitmap(lastAwb, lastBuyer, lastAlamat, lastBarcodeType)
            }
        }

        rbEscPos.setOnCheckedChangeListener { _, isChecked ->
            PrinterHolder.useEscPosProtocol = isChecked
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
                    // Record to History ONLY after CETAK is pressed and AWB is successfully printed
                    HistoryStorage.addRecord(
                        context = this@MainActivity,
                        awb = lastAwb,
                        buyer = lastBuyer,
                        alamat = lastAlamat,
                        barcodeType = lastBarcodeType,
                        prePrintedHeader = cbPrePrintedHeader.isChecked
                    )
                    updateHistoryButtonCount()

                    Toast.makeText(
                        this@MainActivity,
                        "Berhasil mencetak label ($lastAwb) & tersimpan ke History!",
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

    override fun onResume() {
        super.onResume()
        updateHistoryButtonCount()
        syncPrinterStatusFromHolder()
        AppUpdater.resumePendingInstallIfPermitted(this)
    }

    private fun getSelectedBarcodeType(): BarcodeType {
        return if (rbCode128.isChecked) BarcodeType.CODE_128 else BarcodeType.ITF
    }

    private fun updateHistoryButtonCount() {
        val count = HistoryStorage.getAll(this).size
        tvHistoryBtnLabel.text = if (count > 0) "HISTORY ($count)" else "HISTORY"
    }

    private fun clearAllInputs() {
        etAwb.setText("")
        etAwb.error = null
        etBuyer.setText("")
        etAlamat.setText("")

        lastAwb = ""
        lastBuyer = ""
        lastAlamat = ""
        currentLabelBitmap = null
        rbItf.isChecked = true
        lastBarcodeType = BarcodeType.ITF

        ivLabelPreview.setImageBitmap(null)
        ivLabelPreview.visibility = View.GONE
        tvPreviewPlaceholder.visibility = View.VISIBLE

        etAwb.requestFocus()
        Toast.makeText(this, "Semua kolom berhasil dihapus.", Toast.LENGTH_SHORT).show()
    }

    private fun showImageSourcePicker(action: CameraAction) {
        pendingCameraAction = action
        val dialogTitle = if (action == CameraAction.OCR_AWB) {
            "Pilih Sumber Foto Nomer AWB"
        } else {
            "Pilih Sumber Foto Alamat"
        }
        val options = arrayOf(
            "Ambil Foto (Kamera)",
            "Upload Gambar dari Galeri"
        )
        AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> requestCameraAndRun(action)
                    1 -> galleryPickerLauncher.launch("image/*")
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun handleSelectedGalleryImage(uri: Uri) {
        lifecycleScope.launch {
            val copiedFile = withContext(Dispatchers.IO) {
                try {
                    val tempFile = File.createTempFile("ocr_gallery_", ".jpg", cacheDir)
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output)
                        }
                    } ?: return@withContext null
                    if (tempFile.exists() && tempFile.length() > 0L) tempFile else null
                } catch (_: Exception) {
                    null
                }
            }

            if (copiedFile == null) {
                Toast.makeText(
                    this@MainActivity,
                    "Gagal memuat gambar dari galeri.",
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val hint = if (pendingCameraAction == CameraAction.OCR_AWB) {
                "Crop Teks Nomer AWB lalu tekan GUNAKAN CROP"
            } else {
                "Crop Teks Alamat lalu tekan GUNAKAN CROP"
            }
            val cropIntent = Intent(this@MainActivity, CropImageActivity::class.java).apply {
                putExtra(CropImageActivity.EXTRA_SOURCE_PATH, copiedFile.absolutePath)
                putExtra(CropImageActivity.EXTRA_CROP_HINT, hint)
            }
            cropImageLauncher.launch(cropIntent)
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

    private fun processCroppedOcrImage(croppedFile: File, action: CameraAction) {
        Toast.makeText(this, "Membaca teks area crop...", Toast.LENGTH_SHORT).show()

        val bitmap = BitmapFactory.decodeFile(croppedFile.absolutePath)
        if (bitmap == null) {
            Toast.makeText(this, "Gagal memproses gambar hasil crop.", Toast.LENGTH_SHORT).show()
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
                        "Tidak ada teks terbaca di area crop. Coba ulangi dengan area yang lebih pas.",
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

        val selectedType = getSelectedBarcodeType()
        val digitsOnly = awbInput.filter { !it.isWhitespace() }
        if (selectedType == BarcodeType.ITF && !digitsOnly.all { it.isDigit() }) {
            etAwb.error = "Barcode ITF hanya menerima angka (0-9)!"
            etAwb.requestFocus()
            return
        }

        val buyerInput = etBuyer.text.toString().trim()
        val alamatInput = etAlamat.text.toString().trim()

        lastAwb = awbInput
        lastBuyer = buyerInput
        lastAlamat = alamatInput
        lastBarcodeType = selectedType

        renderAndDisplayBitmap(awbInput, buyerInput, alamatInput, selectedType)

        if (!printerManager.isConnected()) {
            Toast.makeText(
                this,
                "Label (${selectedType.label}) dibuat! Hubungkan printer lalu tekan CETAK.",
                Toast.LENGTH_LONG
            ).show()
        } else {
            Toast.makeText(
                this,
                "Label (${selectedType.label}) siap! Tekan CETAK untuk mencetak.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun renderAndDisplayBitmap(
        awb: String,
        buyer: String,
        alamat: String,
        barcodeType: BarcodeType
    ) {
        val bitmap = LabelRenderer.renderLabelBitmap(
            awb = awb,
            buyerName = buyer,
            address = alamat,
            barcodeType = barcodeType,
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

    private fun syncPrinterStatusFromHolder() {
        if (printerManager.isConnected() && !PrinterHolder.connectedPrinterName.isNullOrBlank()) {
            updatePrinterStatusUi(PrinterHolder.connectedPrinterName)
        } else {
            updatePrinterStatusUi(null)
        }
    }

    private fun updatePrinterStatusUi(connectedName: String?) {
        PrinterHolder.connectedPrinterName = connectedName
        if (connectedName != null) {
            tvStatusPrinter.text = "STATUS : PRINTER TELAH TERHUBUNG ($connectedName)"
            tvStatusPrinter.setTextColor(Color.parseColor("#008000"))
        } else {
            tvStatusPrinter.text = "STATUS : PRINTER BELUM TERHUBUNG"
            tvStatusPrinter.setTextColor(Color.parseColor("#9400D3"))
        }
    }
}
