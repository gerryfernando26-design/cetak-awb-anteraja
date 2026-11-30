package id.anteraja.cetakawb

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

class BluetoothPrinterManager(context: Context) {

    companion object {
        private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }

    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private var activeDevice: BluetoothDevice? = null
    private var socket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null

    fun isBluetoothSupported(): Boolean = bluetoothAdapter != null

    fun isBluetoothEnabled(): Boolean = bluetoothAdapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    fun getPairedDevices(): List<BluetoothDevice> {
        val bonded = bluetoothAdapter?.bondedDevices ?: return emptyList()
        return bonded.toList().sortedBy { it.name ?: it.address }
    }

    @SuppressLint("MissingPermission")
    fun getConnectedPrinterName(): String? {
        return if (isConnected()) {
            activeDevice?.name ?: activeDevice?.address
        } else {
            null
        }
    }

    fun isConnected(): Boolean {
        return socket?.isConnected == true && outputStream != null
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(device: BluetoothDevice): Result<String> = withContext(Dispatchers.IO) {
        disconnect()
        try {
            bluetoothAdapter?.cancelDiscovery()
        } catch (_: Exception) {
        }

        try {
            val sock = try {
                device.createRfcommSocketToServiceRecord(SPP_UUID)
            } catch (_: Exception) {
                val method = device.javaClass.getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                method.invoke(device, 1) as BluetoothSocket
            }
            sock.connect()
            socket = sock
            outputStream = sock.outputStream
            activeDevice = device
            Result.success(device.name ?: device.address)
        } catch (e: Exception) {
            disconnect()
            Result.failure(IOException("Gagal terhubung ke ${device.name ?: device.address}: ${e.message}"))
        }
    }

    fun disconnect() {
        try {
            outputStream?.close()
        } catch (_: Exception) {
        }
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        outputStream = null
        socket = null
    }

    /**
     * Prints in native TSPL commands sized 100mm x 150mm (800 x 1200 dots @ 203 DPI)
     */
    suspend fun printTsplLabel(
        awb: String,
        buyerName: String,
        address: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanAwb = awb.trim().replace("\"", "")
        val sb = StringBuilder()

        sb.append("SIZE 100 mm,150 mm\r\n")
        sb.append("GAP 2 mm,0 mm\r\n")
        sb.append("DIRECTION 1,0\r\n")
        sb.append("REFERENCE 0,0\r\n")
        sb.append("CLS\r\n")

        // Outer frame
        sb.append("BOX 24,24,776,1176,4\r\n")
        // Header
        sb.append("TEXT 48,48,\"4\",0,1,1,\"ANTERAJA - RESI PENGIRIMAN\"\r\n")
        sb.append("BAR 24,110,752,4\r\n")

        // Native Code 128 Barcode + Human Readable AWB underneath (readable=1)
        sb.append("BARCODE 80,150,\"128\",200,1,0,3,3,\"$cleanAwb\"\r\n")
        sb.append("BAR 24,420,752,4\r\n")

        var y = 450
        if (buyerName.isNotBlank()) {
            val safeBuyer = buyerName.trim().replace("\"", "'")
            sb.append("TEXT 48,$y,\"3\",0,1,1,\"NAMA BUYER / SHIPPER :\"\r\n")
            y += 40
            wrapLines(safeBuyer, 36).forEach { line ->
                sb.append("TEXT 48,$y,\"3\",0,1,1,\"$line\"\r\n")
                y += 38
            }
            y += 16
            sb.append("BAR 24,$y,752,4\r\n")
            y += 30
        }

        if (address.isNotBlank()) {
            val safeAddr = address.trim().replace("\"", "'")
            sb.append("TEXT 48,$y,\"3\",0,1,1,\"ALAMAT :\"\r\n")
            y += 40
            wrapLines(safeAddr, 38).take(14).forEach { line ->
                sb.append("TEXT 48,$y,\"3\",0,1,1,\"$line\"\r\n")
                y += 38
            }
        }

        sb.append("PRINT 1,1\r\n")
        sendRawBytes(sb.toString().toByteArray(StandardCharsets.US_ASCII))
    }

    /**
     * Prints the rendered 800x1200 (100mm x 150mm) Bitmap via ESC/POS GS v 0 raster graphics
     */
    suspend fun printEscPosBitmap(bitmap: Bitmap): Result<Unit> = withContext(Dispatchers.IO) {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8

        val out = ByteArrayOutputStream()
        // Initialize printer
        out.write(byteArrayOf(0x1B, 0x40))
        // GS v 0 m xL xH yL yH
        out.write(
            byteArrayOf(
                0x1D, 0x76, 0x30, 0x00,
                (widthBytes and 0xFF).toByte(),
                ((widthBytes shr 8) and 0xFF).toByte(),
                (height and 0xFF).toByte(),
                ((height shr 8) and 0xFF).toByte()
            )
        )

        val rowBuffer = ByteArray(widthBytes)
        for (y in 0 until height) {
            rowBuffer.fill(0)
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
                if (luminance < 160) {
                    rowBuffer[x / 8] = (rowBuffer[x / 8].toInt() or (0x80 shr (x % 8))).toByte()
                }
            }
            out.write(rowBuffer)
        }

        // Feed and cut / eject
        out.write(byteArrayOf(0x1B, 0x64, 0x04))
        sendRawBytes(out.toByteArray())
    }

    private suspend fun sendRawBytes(data: ByteArray): Result<Unit> {
        // Auto-reconnect if socket dropped
        if (!isConnected() && activeDevice != null) {
            val reconnect = connect(activeDevice!!)
            if (reconnect.isFailure) {
                return Result.failure(reconnect.exceptionOrNull() ?: IOException("Printer terputus"))
            }
        }

        val stream = outputStream ?: return Result.failure(IOException("Printer belum terhubung"))
        return try {
            val chunkSize = 1024
            var offset = 0
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                stream.write(data, offset, len)
                stream.flush()
                offset += len
                delay(15L)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            disconnect()
            Result.failure(IOException("Gagal mengirim data cetak: ${e.message}"))
        }
    }

    private fun wrapLines(text: String, maxCharsPerLine: Int): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.split("\n")) {
            val words = paragraph.trim().split(Regex("\\s+"))
            var current = StringBuilder()
            for (word in words) {
                if (word.isEmpty()) continue
                if (current.isEmpty()) {
                    current.append(word)
                } else if (current.length + 1 + word.length <= maxCharsPerLine) {
                    current.append(" ").append(word)
                } else {
                    result.add(current.toString())
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) {
                result.add(current.toString())
            }
        }
        return result
    }
}
