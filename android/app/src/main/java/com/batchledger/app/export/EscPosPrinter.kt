package com.batchledger.app.export

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.Normalizer
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PrinterDevice(val name: String, val address: String)

/**
 * Prints plain-text receipts on 58/80 mm Bluetooth thermal printers that speak ESC/POS over
 * the Serial Port Profile (the common cheap printers sold in Bangladesh). The printer must be
 * paired in Android's Bluetooth settings first.
 */
@Singleton
class EscPosPrinter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val spp: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun pairedPrinters(): List<PrinterDevice> {
        if (!hasPermission()) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices.orEmpty()
            .map { PrinterDevice(it.name ?: it.address, it.address) }
            .sortedByDescending { it.name.contains("print", ignoreCase = true) || it.name.contains("pos", ignoreCase = true) }
    }

    @SuppressLint("MissingPermission")
    suspend fun print(address: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!hasPermission()) throw IOException("Bluetooth permission not granted")
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: throw IOException("No Bluetooth on this phone")
            if (!adapter.isEnabled) throw IOException("Turn on Bluetooth")
            val device = adapter.getRemoteDevice(address)
            adapter.cancelDiscovery()
            device.createRfcommSocketToServiceRecord(spp).use { socket ->
                socket.connect()
                val out = socket.outputStream
                out.write(INIT)
                out.write(ALIGN_CENTER); out.write(BOLD_ON)
                val lines = text.lines()
                out.write((ascii(lines.firstOrNull().orEmpty()) + "\n").toByteArray(Charsets.US_ASCII))
                out.write(BOLD_OFF); out.write(ALIGN_LEFT)
                out.write((lines.drop(1).joinToString("\n") { ascii(it) } + "\n").toByteArray(Charsets.US_ASCII))
                out.write(FEED_AND_CUT)
                out.flush()
                Thread.sleep(400) // let the printer drain its buffer before the socket closes
            }
        }
    }

    /** Thermal printers only have a Latin code page: replace ৳ and strip accents. */
    private fun ascii(s: String): String =
        Normalizer.normalize(s.replace("৳", "Tk "), Normalizer.Form.NFD).replace(Regex("[^\\x20-\\x7E]"), "")

    private companion object {
        val INIT = byteArrayOf(0x1B, 0x40)
        val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
        val ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
        val BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
        val BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
        val FEED_AND_CUT = byteArrayOf(0x0A, 0x0A, 0x0A, 0x1D, 0x56, 0x42, 0x00)
    }
}
