package com.group4.blecount.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.group4.blecount.core.CsvFormat
import com.group4.blecount.core.RunSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Builds runs.csv and observations.csv from the database.
 * Each export is a full snapshot of every attempt recorded on this device.
 */
class CsvExporter(private val context: Context, private val store: RunStore) {

    data class ExportFiles(
        val folderName: String,
        val runsFile: File,
        val observationsFile: File,
        val runCount: Int,
        val observationCount: Int,
    )

    /** Writes both CSV files into the app's cache folder. Runs on the database thread. */
    suspend fun writeExport(): ExportFiles = withContext(store.dispatcher) {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US))
        val root = File(context.cacheDir, "exports")
        // Remove temporary copies older than a day. Newer ones are kept because an app we shared
        // them with (e.g. Google Drive) may still be uploading them in the background.
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        root.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
        var folderName = "export_$stamp"
        var suffix = 2
        while (File(root, folderName).exists()) folderName = "export_${stamp}_${suffix++}"
        val dir = File(root, folderName).apply { mkdirs() }
        val runsFile = File(dir, "runs.csv")
        val obsFile = File(dir, "observations.csv")

        val runs = store.allRuns()
        var obsCount = 0
        runsFile.bufferedWriter(Charsets.UTF_8).use { runsOut ->
            obsFile.bufferedWriter(Charsets.UTF_8).use { obsOut ->
                runsOut.write(CsvFormat.line(CsvFormat.RUN_COLUMNS) + "\n")
                obsOut.write(CsvFormat.line(CsvFormat.OBSERVATION_COLUMNS) + "\n")
                for (run in runs) {
                    val observations = store.observationsFor(run.runId)
                    // Recompute the counts from the saved observations with the same code the
                    // live screen uses. A run with zero observations still gets a row (counts 0).
                    val summary = RunSummary.from(observations, reachedMs = run.actualDurationMs ?: 0L)
                    runsOut.write(CsvFormat.line(CsvFormat.runValues(run, summary)) + "\n")
                    for (o in observations) obsOut.write(CsvFormat.line(CsvFormat.observationValues(o)) + "\n")
                    obsCount += observations.size
                }
            }
        }
        ExportFiles(folderName, runsFile, obsFile, runs.size, obsCount)
    }

    /**
     * Copies both files to the public Downloads folder (Download/BLECount/export_.../) so they can
     * be copied to a laptop with a USB cable. Returns a description of where they went.
     */
    suspend fun saveToDownloads(files: ExportFiles): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/BLECount/${files.folderName}"
            val resolver = context.contentResolver
            for (file in listOf(files.runsFile, files.observationsFile)) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Android refused to create ${file.name} in Downloads")
                resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: error("Could not write ${file.name}")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            "Download/BLECount/${files.folderName}/"
        } else {
            // Android 8-9: app-specific folder, visible over USB without any storage permission.
            val dir = File(context.getExternalFilesDir(null), "exports/${files.folderName}").apply { mkdirs() }
            val copies = listOf(files.runsFile, files.observationsFile).map { it.copyTo(File(dir, it.name), overwrite = true) }
            // Without this, the files may not appear on the laptop over USB until the next reboot.
            MediaScannerConnection.scanFile(context, copies.map { it.absolutePath }.toTypedArray(), null, null)
            dir.absolutePath
        }
    }

    /** Android share sheet with both files attached (Google Drive, Gmail, Quick Share, ...). */
    fun shareIntent(files: ExportFiles): Intent {
        val authority = "${context.packageName}.fileprovider"
        val uris = arrayListOf(
            FileProvider.getUriForFile(context, authority, files.runsFile),
            FileProvider.getUriForFile(context, authority, files.observationsFile),
        )
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/csv"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "BLE Count ${files.folderName}")
            clipData = ClipData.newUri(context.contentResolver, "runs.csv", uris[0]).apply {
                addItem(ClipData.Item(uris[1]))
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share CSV files")
    }
}
