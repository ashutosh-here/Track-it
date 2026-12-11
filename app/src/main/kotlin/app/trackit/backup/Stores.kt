package app.trackit.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One backup file at a destination. */
data class StoredBackup(val id: String, val name: String, val size: Long)

/** Where backup files go (BK-1). */
interface BackupStore {
    val label: String
    fun list(): List<StoredBackup>
    fun put(name: String, bytes: ByteArray)
    fun get(id: String): ByteArray
    fun delete(id: String)
}

/** A folder the user picked through Android's file picker; the fallback when Google Drive sign-in is not set up. */
class FolderStore(private val ctx: Context, private val tree: Uri) : BackupStore {
    override val label = "a folder on this phone"
    private fun dir() = DocumentFile.fromTreeUri(ctx, tree)?.takeIf { it.canWrite() } ?: throw IOException("The backup folder can no longer be opened. Pick it again.")

    override fun list() = dir().listFiles().filter { it.isFile && it.name?.endsWith(".tib") == true }.map { StoredBackup(it.uri.toString(), it.name!!, it.length()) }

    override fun put(name: String, bytes: ByteArray) {
        val f = dir().createFile("application/octet-stream", name) ?: throw IOException("Could not make a file in the backup folder.")
        ctx.contentResolver.openOutputStream(f.uri)?.use { it.write(bytes) } ?: throw IOException("Could not write to the backup folder.")
    }

    override fun get(id: String): ByteArray = ctx.contentResolver.openInputStream(Uri.parse(id))?.use { it.readBytes() } ?: throw IOException("Could not read that file.")

    override fun delete(id: String) { DocumentFile.fromSingleUri(ctx, Uri.parse(id))?.delete() }
}

/** Google Drive REST v3 with the drive.file scope: the app sees only files it made, in a "Track-it backups" folder. */
class DriveStore(private val token: String) : BackupStore {
    override val label = "your Google Drive"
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

    override fun list(): List<StoredBackup> {
        val a = JSONObject(String(call("GET", "$api/files?q=" + q("'${folder()}' in parents and trashed = false") + "&fields=files(id,name,size)&pageSize=200&orderBy=name desc")))
            .getJSONArray("files")
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.getString("name").endsWith(".tib") }
            .map { StoredBackup(it.getString("id"), it.getString("name"), it.optString("size", "0").toLongOrNull() ?: 0) }
    }

    override fun put(name: String, bytes: ByteArray) {
        val boundary = "trackit" + System.nanoTime()
        val meta = JSONObject().put("name", name).put("parents", org.json.JSONArray().put(folder())).toString()
        val body = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()
        call("POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id", body, "multipart/related; boundary=$boundary")
    }

    override fun get(id: String): ByteArray = call("GET", "$api/files/${q(id)}?alt=media")

    override fun delete(id: String) { call("DELETE", "$api/files/${q(id)}") }
}
