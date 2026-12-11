package com.batchledger.app.ui.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.batchledger.app.core.Phone
import java.io.File

/** Thin wrappers around Android share targets. All of them fail soft with a toast. */
object Share {

    fun text(context: Context, text: String, title: String = "Share") {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        start(context, Intent.createChooser(send, title))
    }

    /** Opens a WhatsApp chat with the guardian and the message typed in; falls back to the share sheet. */
    fun whatsApp(context: Context, phone: String?, text: String) {
        val intl = phone?.let { Phone.toInternational(it) }
        val uri = if (intl != null) {
            Uri.parse("https://wa.me/$intl?text=" + Uri.encode(text))
        } else {
            Uri.parse("https://wa.me/?text=" + Uri.encode(text))
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            text(context, text)
        }
    }

    /** Opens the phone's own SMS app (uses the teacher's SIM balance; no SEND_SMS permission needed). */
    fun sms(context: Context, phone: String?, text: String) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + (Phone.normalize(phone) ?: phone.orEmpty()))).apply {
            putExtra("sms_body", text)
        }
        start(context, intent)
    }

    fun call(context: Context, phone: String) {
        start(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
    }

    fun file(context: Context, file: File, mime: String, title: String = "Share", targetPackage: String? = null) {
        val uri = uriFor(context, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(file.name, uri)
            targetPackage?.let { setPackage(it) }
        }
        if (targetPackage != null) {
            try {
                context.startActivity(send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
            } catch (_: ActivityNotFoundException) {
                send.setPackage(null)
            }
        }
        start(context, Intent.createChooser(send, title))
    }

    fun view(context: Context, file: File, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uriFor(context, file), mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        start(context, intent)
    }

    fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".files", file)

    fun copy(context: Context, label: String, text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    private fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app found to complete this action", Toast.LENGTH_SHORT).show()
        }
    }
}
