package id.anteraja.cetakawb

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

class CropImageActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SOURCE_PATH = "extra_source_path"
        const val EXTRA_CROPPED_PATH = "extra_cropped_path"
        const val EXTRA_CROP_HINT = "extra_crop_hint"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_crop_image)

        val sourcePath = intent.getStringExtra(EXTRA_SOURCE_PATH)
        val hintText = intent.getStringExtra(EXTRA_CROP_HINT)

        val tvCropTitle = findViewById<TextView>(R.id.tvCropTitle)
        val cropImageView = findViewById<CropImageView>(R.id.cropImageView)
        val btnCancel = findViewById<Button>(R.id.btnCropCancel)
        val btnConfirm = findViewById<Button>(R.id.btnCropConfirm)

        if (!hintText.isNullOrBlank()) {
            tvCropTitle.text = hintText
        }

        if (sourcePath.isNullOrBlank() || !File(sourcePath).exists()) {
            Toast.makeText(this, "File foto tidak ditemukan.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val orientedBitmap = decodeRotatedBitmap(File(sourcePath))
        if (orientedBitmap == null) {
            Toast.makeText(this, "Gagal memuat foto untuk di-crop.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        cropImageView.setImageBitmap(orientedBitmap)

        btnCancel.setOnClickListener {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }

        btnConfirm.setOnClickListener {
            val cropped = cropImageView.getCroppedBitmap()
            if (cropped == null) {
                setResult(Activity.RESULT_CANCELED)
                finish()
                return@setOnClickListener
            }

            try {
                val outFile = File.createTempFile("ocr_cropped_", ".jpg", cacheDir)
                FileOutputStream(outFile).use { fos ->
                    cropped.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                }
                val resultIntent = Intent().apply {
                    putExtra(EXTRA_CROPPED_PATH, outFile.absolutePath)
                }
                setResult(Activity.RESULT_OK, resultIntent)
                finish()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal menyimpan hasil crop: ${e.message}", Toast.LENGTH_SHORT).show()
            }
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
}
