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
     * Prints the exact 80mm x 100mm TAMPILAN Bitmap via ESC/POS GS v 0 raster graphics.
     * No trailing line feeds are appended so the print stops strictly inside the 100mm label!
     */
    suspend fun printEscPosBitmap(bitmap: Bitmap): Result<Unit> = withContext(Dispatchers.IO) {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8

        val out = ByteArrayOutputStream()
        // ESC @ (Initialize printer)
        out.write(byteArrayOf(0x1B, 0x40))
        // ESC a 1 (Center horizontally on 80mm paper)
        out.write(byteArrayOf(0x1B, 0x61, 0x01))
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

        // Send Form Feed (0x0C) so label-mode ESC/POS printers align cleanly to the next 100mm gap without overshooting
        out.write(byteArrayOf(0x0C))
        sendRawBytes(out.toByteArray())
    }

    /**
     * Prints the exact 80mm x 100mm TAMPILAN Bitmap via TSPL BITMAP command
     */
    suspend fun printTsplBitmap(bitmap: Bitmap): Result<Unit> = withContext(Dispatchers.IO) {
        val width = bitmap.width
        val height = bitmap.height
        val widthBytes = (width + 7) / 8

        val out = ByteArrayOutputStream()
        val header = buildString {
            append("SIZE 80 mm,100 mm\r\n")
            append("GAP 2 mm,0 mm\r\n")
            append("DIRECTION 1,0\r\n")
            append("REFERENCE 0,0\r\n")
            append("CLS\r\n")
            append("BITMAP 32,20,$widthBytes,$height,0,")
        }
        out.write(header.toByteArray(StandardCharsets.US_ASCII))

        val rowBuffer = ByteArray(widthBytes)
        for (y in 0 until height) {
            rowBuffer.fill(0xFF.toByte())
            for (x in 0 until width) {
                val pixel = bitmap.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
                if (luminance < 160) {
                    rowBuffer[x / 8] = (rowBuffer[x / 8].toInt() and (0x80 shr (x % 8)).inv()).toByte()
                }
            }
            out.write(rowBuffer)
        }

        out.write("\r\nPRINT 1,1\r\n".toByteArray(StandardCharsets.US_ASCII))
        sendRawBytes(out.toByteArray())
    }

    private suspend fun sendRawBytes(data: ByteArray): Result<Unit> {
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
}
