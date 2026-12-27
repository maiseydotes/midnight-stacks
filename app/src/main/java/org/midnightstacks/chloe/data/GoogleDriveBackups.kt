package org.midnightstacks.chloe.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class DriveSnapshot(val id: String, val name: String)

class GoogleDriveBackups(private val context: Context, private val dao: LibraryDao, private val portable: PortableBackup) {
    private val base = "https://www.googleapis.com/drive/v3"
    private fun connection(url: String, token: String, method: String = "GET") = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 15000
        readTimeout = 30000
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/json")
    }

    private fun responseJson(connection: HttpURLConnection): JSONObject {
        require(connection.responseCode in 200..299) { "Google Drive request failed (${connection.responseCode})" }
        return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
    }

    suspend fun accountId(token: String): String = withContext(Dispatchers.IO) {
        val request = connection("$base/about?fields=user(permissionId)", token)
        try { responseJson(request).getJSONObject("user").getString("permissionId") } finally { request.disconnect() }
    }

    suspend fun verifyAccount(token: String) {
        val current = accountId(token)
        val saved = dao.preferenceNow("googleAccountId")?.value
        require(saved == null || saved == current) { "A different Google account is connected. Reconnect the original account or restore from backup." }
        if (saved == null) dao.putPreference(Preference("googleAccountId", current))
    }

    suspend fun list(token: String): List<DriveSnapshot> = withContext(Dispatchers.IO) {
        verifyAccount(token)
        val query = URLEncoder.encode("name contains 'Midnight Stacks backup' and trashed = false", "UTF-8")
        val request = connection("$base/files?q=$query&fields=nextPageToken,files(id,name)&pageSize=1000", token)
        try {
            val response = responseJson(request)
            val files = response.optJSONArray("files") ?: return@withContext emptyList()
            (0 until files.length()).mapNotNull { i -> files.optJSONObject(i)?.let { DriveSnapshot(it.optString("id"), it.optString("name")) } }.filter { it.id.isNotBlank() }
        } finally { request.disconnect() }
    }

    suspend fun backup(token: String, monthly: Boolean): DriveSnapshot = withContext(Dispatchers.IO) {
        verifyAccount(token)
        val month = YearMonth.now().toString()
        val name = if (monthly) "Midnight Stacks backup $month.zip" else "Midnight Stacks backup ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss"))}.zip"
        if (monthly) list(token).firstOrNull { it.name == name }?.let { existing ->
            dao.putPreference(Preference("lastBackupMonth", month))
            dao.putPreference(Preference("lastBackupName", existing.name))
            return@withContext existing
        }
        val archive = File(context.cacheDir, "drive-backup-${System.currentTimeMillis()}.zip")
        try {
            portable.write(archive.outputStream())
            val metadata = JSONObject().put("name", name).put("mimeType", "application/zip").put("appProperties", JSONObject().put("midnightStacksMonth", month))
            val initiate = connection("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,name", token, "POST")
            val body = metadata.toString().toByteArray(Charsets.UTF_8)
            initiate.doOutput = true
            initiate.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            initiate.setRequestProperty("X-Upload-Content-Type", "application/zip")
            initiate.setRequestProperty("X-Upload-Content-Length", archive.length().toString())
            initiate.setFixedLengthStreamingMode(body.size)
            val sessionUrl = try {
                initiate.outputStream.use { it.write(body) }
                require(initiate.responseCode in 200..299) { "Drive upload could not start (${initiate.responseCode})" }
                requireNotNull(initiate.getHeaderField("Location")) { "Drive upload session is missing" }
            } finally { initiate.disconnect() }
            val upload = connection(sessionUrl, token, "PUT")
            upload.doOutput = true
            upload.setRequestProperty("Content-Type", "application/zip")
            upload.setFixedLengthStreamingMode(archive.length())
            try {
                archive.inputStream().use { input -> upload.outputStream.use { output -> input.copyTo(output) } }
                val result = responseJson(upload)
                val snapshot = DriveSnapshot(result.getString("id"), result.getString("name"))
                dao.putPreference(Preference("lastBackupName", snapshot.name))
                dao.putPreference(Preference("lastBackupAt", System.currentTimeMillis().toString()))
                if (monthly) dao.putPreference(Preference("lastBackupMonth", month))
                snapshot
            } finally { upload.disconnect() }
        } finally { archive.delete() }
    }

    suspend fun download(token: String, id: String): BackupPreview = withContext(Dispatchers.IO) {
        verifyAccount(token)
        require(id.matches(Regex("[A-Za-z0-9_-]+")))
        val request = connection("$base/files/$id?alt=media", token)
        try {
            require(request.responseCode == 200) { "Backup download failed (${request.responseCode})" }
            portable.prepare(request.inputStream)
        } finally { request.disconnect() }
    }
}
