package app.trackit.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.trackit.core.backup.DailyBackups
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One backup file in Google Drive. */
data class StoredBackup(val id: String, val name: String, val size: Long)

/**
 * R5-4: the phone folder the user picked (a Storage Access Framework tree, so it lasts across app updates), or any
 * [DocumentFile] in tests. Backups go to Track-it/backups/YYYY/MM/track-it-YYYY-MM-DD.zip, one per day, so the whole
 * Track-it folder can be zipped and carried to another phone.
 */
class BackupFolder(private val ctx: Context, private val root: DocumentFile) {
    data class Item(val day: java.time.LocalDate, val file: DocumentFile, val path: String)

    constructor(ctx: Context, tree: Uri) : this(ctx, DocumentFile.fromTreeUri(ctx, tree) ?: throw IOException("The backup folder can no longer be opened. Pick it again."))

    private fun checkRoot(): DocumentFile = root.takeIf { it.exists() && it.canWrite() } ?: throw IOException("The backup folder can no longer be opened. Pick it again.")

    private fun dir(parent: DocumentFile, name: String): DocumentFile =
        parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name) ?: throw IOException("Could not make the $name folder.")

    private fun write(f: DocumentFile, bytes: ByteArray) {
        (ctx.contentResolver.openOutputStream(f.uri, "wt") ?: throw IOException("Could not write to the backup folder.")).use { it.write(bytes) }
    }

    /** Writes the day's backup, replacing one already made that day. Returns where it went, for the status line. */
    fun put(day: java.time.LocalDate, bytes: ByteArray): String {
        var d = dir(dir(checkRoot(), DailyBackups.ROOT), DailyBackups.DIR)
        DailyBackups.monthDirs(day).forEach { d = dir(d, it) }
        val name = DailyBackups.fileName(day)
        val f = d.findFile(name) ?: create(d, name) ?: throw IOException("Could not make a file in the backup folder.")
        write(f, bytes)
        readme()
        return DailyBackups.path(day)
    }

    /** Some folders add an extension to a new file's name; the name is set back so the file is exactly what was asked for. */
    private fun create(d: DocumentFile, name: String): DocumentFile? {
        val f = d.createFile(OCTET, name) ?: return null
        if (f.name != name) runCatching { f.renameTo(name) }
        return f
    }

    private fun readme() {
        val top = dir(checkRoot(), DailyBackups.ROOT)
        if (top.findFile("README.txt") != null) return
        val f = create(top, "README.txt") ?: return
        runCatching { write(f, README.toByteArray()) }
    }

    /** Every daily backup under the picked folder, newest first. Also works when the picked folder is Track-it, backups or a year. */
    fun list(): List<Item> {
        val out = ArrayList<Item>()
        fun walk(f: DocumentFile, path: String, depth: Int) {
            if (depth > 5) return
            for (k in f.listFiles()) {
                val n = k.name ?: continue
                if (k.isDirectory) walk(k, "$path$n/", depth + 1)
                else DailyBackups.dayOf(n)?.let { out += Item(it, k, path + n) }
            }
        }
        walk(root, "", 0)
        return out.sortedByDescending { it.day }
    }

    fun read(item: Item): ByteArray = ctx.contentResolver.openInputStream(item.file.uri)?.use { it.readBytes() } ?: throw IOException("Could not read that backup.")

    /** R5-4: 30 days of daily backups, then the last one of each month. Empty month folders go too. */
    fun prune(today: java.time.LocalDate): Int {
        val all = list()
        val gone = DailyBackups.toDelete(all.map { it.day }, today).toSet()
        var n = 0
        all.filter { it.day in gone }.forEach { item ->
            val parent = item.file.parentFile
            if (item.file.delete()) n++
            if (parent != null && parent.listFiles().isEmpty()) parent.delete()
        }
        return n
    }

    companion object {
        /** A type with no extension of its own, so the file keeps exactly the name given, in Android's folder picker and in plain folders. */
        private const val OCTET = "application/octet-stream"
        const val README = """Track-it backups

One backup a day, in backups/YEAR/MONTH/track-it-YEAR-MONTH-DAY.zip.
Each file is a zip locked with your 4-digit backup PIN (AES-256), so 7-Zip or WinRAR opens it with the same PIN.
Inside: track-it-data.json (everything in Track-it) and manifest.json (what it holds).

To move to another phone: zip this whole Track-it folder (or copy one daily file), put it on the new phone,
then in Track-it choose Restore a backup > From a file or folder, and type the PIN.
The PIN cannot be recovered. Without it these files cannot be opened.
Track-it keeps every day for 30 days, then the last backup of each month.
"""
    }
}

/** Google Drive REST v3 with the drive.file scope: the app sees only files it made, in a "Track-it backups" folder. */
class DriveStore(private val token: String) {
    private val api = "https://www.googleapis.com/drive/v3"
    private val folderName = "Track-it backups"
    private var folderId: String? = null

    private fun call(method: String, url: String, body: ByteArray? = null, type: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val out = stream?.use { it.readBytes() } ?: ByteArray(0)
        c.disconnect()
        if (code == 401) throw IOException("Google Drive sign-in has expired. Open Backup and sign in again.")
        if (code !in 200..299) throw IOException("Google Drive said $code.")
        return out
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun folder(): String {
        folderId?.let { return it }
        val found = JSONObject(String(call("GET", "$api/files?q=" + q("name = '$folderName' and mimeType = 'application/vnd.google-apps.folder' and trashed = false") + "&fields=files(id)&spaces=drive")))
            .getJSONArray("files")
        val id = if (found.length() > 0) found.getJSONObject(0).getString("id") else {
            val meta = JSONObject().put("name", folderName).put("mimeType", "application/vnd.google-apps.folder").toString().toByteArray()
            JSONObject(String(call("POST", "$api/files?fields=id", meta, "application/json; charset=UTF-8"))).getString("id")
        }
        folderId = id
        return id
    }

    fun list(): List<StoredBackup> {
        val a = JSONObject(String(call("GET", "$api/files?q=" + q("'${folder()}' in parents and trashed = false") + "&fields=files(id,name,size)&pageSize=200&orderBy=name desc")))
            .getJSONArray("files")
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { DailyBackups.isBackupName(it.getString("name")) }
            .map { StoredBackup(it.getString("id"), it.getString("name"), it.optString("size", "0").toLongOrNull() ?: 0) }
    }

    /** Uploads the day's zip, replacing one with the same name. */
    fun put(name: String, bytes: ByteArray) {
        list().filter { it.name == name }.forEach { runCatching { delete(it.id) } }
        val boundary = "trackit" + System.nanoTime()
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folder())).toString()
        val body = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        call("POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id", body, "multipart/related; boundary=$boundary")
    }

    fun get(id: String): ByteArray = call("GET", "$api/files/${q(id)}?alt=media")

    fun delete(id: String) { call("DELETE", "$api/files/${q(id)}") }
}
