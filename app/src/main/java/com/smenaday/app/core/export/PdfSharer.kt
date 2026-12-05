package com.smenaday.app.core.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * Быстрый шаринг PDF: пишет файл во временный кэш и открывает
 * системное меню «Поделиться» (мессенджеры, почта и т.д.).
 */
object PdfSharer {

    private const val DIR = "shared_pdfs"

    fun share(context: Context, bytes: ByteArray, fileName: String) {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    }
}
