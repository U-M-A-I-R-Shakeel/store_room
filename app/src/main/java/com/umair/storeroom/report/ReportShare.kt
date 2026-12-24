package com.umair.storeroom.report

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Saves a report as a CSV file in the app's cache and opens Android's share
 * sheet, so it can go by email, WhatsApp, Drive or be saved to Files.
 * The file is shared through a FileProvider, so no storage permission is needed.
 */
object ReportShare {
    /**
     * Wider than "text/csv" on purpose: a cheap phone may have no app that asks
     * for CSV, but Bluetooth, Chrome and most messengers take any text file.
     * Receivers still see the .csv name and the file's own type.
     */
    const val MIME_TYPE = "text/*"

    suspend fun writeFile(context: Context, report: Report): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        // Only the newest export is kept; older ones are just cache.
        dir.listFiles()?.forEach { it.delete() }
        File(dir, CsvReport.fileName(report.session)).apply { writeText(CsvReport.write(report)) }
    }

    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Stock count report: ${file.nameWithoutExtension}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
