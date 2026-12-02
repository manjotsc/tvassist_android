package com.tvassist.data.settings

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.io.IOException

/**
 * Where settings backups are written, listed, read and deleted: the app's folder, Downloads or a
 * USB drive. Blocking I/O throughout; the [SettingsStore] functions that call this run it on IO.
 */
internal class BackupFiles(private val context: Context) {

    /** True on Android 10+ (Q), where Download backups go through MediaStore instead of raw files. */
    private val usesMediaStore: Boolean
        get() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q

    /** Directory for file-based backups at [location] (APP always; DOWNLOAD only pre-Q; USB). */
    private fun backupDir(location: BackupLocation): File? = when (location) {
        BackupLocation.APP -> context.getExternalFilesDir(null)
        BackupLocation.DOWNLOAD ->
            android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        BackupLocation.USB -> usbRoot()
    }

    // --- MediaStore-backed backups (Android 10+) ---------------------------------------------------
    // The public Downloads folder (and a USB drive) need "All files access" for raw File I/O on
    // Android 11+, and that grant screen is broken on some TVs. MediaStore lets us write/list/read/
    // delete the app's OWN backup files there with no permission at all. Both DOWNLOAD (internal
    // Downloads) and USB (a removable volume's Downloads) go through here; "paths" are content:// URIs.

    /**
     * The MediaStore Downloads collection backing [location], or null if unavailable (APP, or no USB).
     *
     * Only reached behind [usesMediaStore]; the annotation states that contract explicitly, since
     * lint can't follow a guard expressed as a property getter and otherwise reports a false NewApi.
     */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    private fun mediaStoreCollection(location: BackupLocation): Uri? = when (location) {
        BackupLocation.DOWNLOAD -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        BackupLocation.USB -> removableVolumeName()?.let { MediaStore.Downloads.getContentUri(it) }
        BackupLocation.APP -> null
    }

    /** Name of the first removable (USB/SD) MediaStore volume, or null if none is mounted. */
    @androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
    private fun removableVolumeName(): String? =
        MediaStore.getExternalVolumeNames(context)
            .firstOrNull { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }

    /** Writes a backup into a MediaStore Downloads [collection]; returns its content:// URI. */
    private fun exportToMediaStore(text: String, collection: Uri): String {
        val resolver = context.contentResolver
        // IS_PENDING hides the row while we write, and clearing it finalises the entry so MediaStore
        // populates SIZE and DATE_MODIFIED (otherwise the list shows "0 B" / epoch-0 right after write).
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, newBackupName())
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Could not create the backup file")
        try {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: throw IOException("Could not open the backup file for writing")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null) // don't leave a half-written pending row behind
            throw e
        }
        return uri.toString()
    }

    /** Lists the app's own backup files in a MediaStore [collection], newest first. */
    private fun mediaStoreBackups(collection: Uri, location: BackupLocation): List<BackupInfo> {
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.DATE_ADDED,
            MediaStore.Downloads.SIZE,
        )
        val selection = "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("$BACKUP_PREFIX%.json")
        val out = mutableListOf<BackupInfo>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
            val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
            while (c.moveToNext()) {
                val uri = ContentUris.withAppendedId(collection, c.getLong(idCol))
                // Both dates are epoch SECONDS; fall back to DATE_ADDED if MODIFIED isn't populated yet.
                val secs = c.getLong(dateCol).takeIf { it > 0 } ?: c.getLong(dateAddedCol)
                out += BackupInfo(
                    path = uri.toString(),
                    name = c.getString(nameCol),
                    timestampMs = secs * 1000L,
                    sizeBytes = c.getLong(sizeCol),
                    location = location,
                )
            }
        }
        return out.sortedByDescending { it.timestampMs }
    }

    /** All backup files at [location] (name "tv-assist-<model>-<ts>.json"), unordered. */
    private fun backupFiles(location: BackupLocation): List<File> =
        backupDir(location)
            ?.listFiles { f -> f.isFile && f.name.startsWith(BACKUP_PREFIX) && f.name.endsWith(".json") }
            ?.toList()
            ?: emptyList()

    /** Backups at [location], newest first, for the restore picker. Blocking file I/O. */
    fun list(location: BackupLocation): List<BackupInfo> {
        if (usesMediaStore && location != BackupLocation.APP) {
            val collection = mediaStoreCollection(location) ?: return emptyList()
            return mediaStoreBackups(collection, location)
        }
        return backupFiles(location)
            .sortedByDescending { it.lastModified() }
            .map { BackupInfo(it.absolutePath, it.name, it.lastModified(), it.length(), location) }
    }

    /** Deletes the backup at [path]. Returns true if it was removed. Blocking I/O. */
    fun delete(path: String): Boolean =
        runCatching {
            if (path.startsWith("content://")) {
                context.contentResolver.delete(Uri.parse(path), null, null) > 0
            } else {
                File(path).takeIf { it.isFile }?.delete() == true
            }
        }.getOrDefault(false)

    /** Filename = app name + TV model + timestamp, e.g. tv-assist-BRAVIA_4K_UR3-20260705_143000.json */
    fun newBackupName(): String {
        val model = android.os.Build.MODEL.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "tv" }
        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        return "$BACKUP_PREFIX$model-$ts.json"
    }

    /** First removable/USB volume root, if any (Android TVs mount these under /storage). */
    fun usbRoot(): File? = runCatching {
        File("/storage").listFiles()?.firstOrNull {
            it.isDirectory && it.canRead() && it.name !in setOf("emulated", "self", "sdcard0")
        }
    }.getOrNull()

    /** Writes backup [text] to a new timestamped file at [location]; returns its path or content:// URI. */
    fun write(text: String, location: BackupLocation): Result<String> {
        // Android 10+ writes Download/USB via MediaStore (no permission needed).
        if (usesMediaStore && location != BackupLocation.APP) {
            val collection = mediaStoreCollection(location)
                ?: return Result.failure(IOException("No ${location.label} location available"))
            return runCatching { exportToMediaStore(text, collection) }
        }
        val dir = backupDir(location)
            ?: return Result.failure(IOException("No ${location.label} location available"))
        return runCatching {
            dir.mkdirs()
            val file = File(dir, newBackupName())
            file.writeText(text)
            file.absolutePath
        }
    }

    /** Reads the backup at [path] (a file path or content:// URI). */
    fun read(path: String): Result<String> = try {
        if (path.startsWith("content://")) {
            context.contentResolver.openInputStream(Uri.parse(path))?.use {
                Result.success(it.readBytes().toString(Charsets.UTF_8))
            } ?: Result.failure(IOException("Backup not found: $path"))
        } else {
            val file = File(path)
            if (!file.exists()) Result.failure(IOException("Backup not found: $path"))
            else Result.success(file.readText())
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val BACKUP_PREFIX = "tv-assist-"
    }
}
