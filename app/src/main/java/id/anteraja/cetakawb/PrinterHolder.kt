package id.anteraja.cetakawb

import android.content.Context

object PrinterHolder {
    @Volatile
    private var instance: BluetoothPrinterManager? = null

    var connectedPrinterName: String? = null
    var useEscPosProtocol: Boolean = true

    fun getManager(context: Context): BluetoothPrinterManager {
        return instance ?: synchronized(this) {
            instance ?: BluetoothPrinterManager(context.applicationContext).also {
                instance = it
            }
        }
    }
}
