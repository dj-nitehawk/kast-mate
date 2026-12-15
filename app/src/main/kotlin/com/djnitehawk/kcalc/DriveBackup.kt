package com.djnitehawk.kcalc

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
private const val FILE_NAME = "KASTmate.json"
private const val FIELDS = "id,modifiedTime,md5Checksum"
private const val JSON = "application/json"

internal class DriveConsent(val prompt: PendingIntent) : Exception()

internal class DriveTokenRejected : IOException()
internal class DriveApiDisabled : IOException()
internal class InvalidBackup(cause: Exception) : Exception(cause)

internal fun authorizeDrive(context: Context, email: String): DriveBackup {
    val request = AuthorizationRequest.builder()
        .setAccount(Account(email, "com.google"))
        .setRequestedScopes(listOf(Scope(SCOPE)))
        .build()
    val client = Identity.getAuthorizationClient(context)
    val result = Tasks.await(client.authorize(request), 30, TimeUnit.SECONDS)
    if (result.hasResolution()) throw DriveConsent(checkNotNull(result.pendingIntent))
    val token = checkNotNull(result.accessToken)
    return DriveBackup(token) {
        val clear = client.clearToken(ClearTokenRequest.builder().setToken(token).build())
        Tasks.await(clear, 30, TimeUnit.SECONDS)
    }
}

internal data class DriveFile(val id: String, val modified: Long, val checksum: String) {
    constructor(file: JSONObject) : this(
        file.getString("id"),
        Instant.parse(file.getString("modifiedTime")).toEpochMilli(),
        file.getString("md5Checksum"),
    )
}

/** Blocking Drive v3 calls, made on Dispatchers.IO. The access token lives only for this operation. */
internal class DriveBackup(
    private val token: String,
    private val host: String = "https://www.googleapis.com",
    private val clearToken: () -> Unit = {},
) {
    fun find(): DriveFile? {
        val query = URLEncoder.encode("name = '$FILE_NAME' and trashed = false", "UTF-8")
        val result = JSONObject(request("/drive/v3/files?spaces=appDataFolder&q=$query&fields=nextPageToken,incompleteSearch,files($FIELDS)"))
        val files = result.getJSONArray("files")
        // An incomplete search must never be taken as permission to create a new file.
        check(!result.has("nextPageToken") && !result.optBoolean("incompleteSearch") && files.length() <= 1)
        return if (files.length() == 0) null else DriveFile(files.getJSONObject(0))
    }

    fun download(file: DriveFile): BackupData {
        val text = request("/drive/v3/files/${file.id}?alt=media")
        if (checksum(text) != file.checksum) throw BackupChanged()
        return try {
            BackupData.decode(text)
        } catch (e: Exception) {
            throw InvalidBackup(e)
        }
    }

    fun upload(existing: DriveFile?, data: BackupData): DriveFile {
        val text = data.encode()
        BackupData.decode(text) // Never replace a good backup with data this version can't restore.
        val response = if (existing == null) {
            val boundary = UUID.randomUUID().toString()
            val body = "--$boundary\r\nContent-Type: $JSON; charset=UTF-8\r\n\r\n" +
                """{"name":"$FILE_NAME","parents":["appDataFolder"]}""" +
                "\r\n--$boundary\r\nContent-Type: $JSON\r\n\r\n$text\r\n--$boundary--\r\n"
            request("/upload/drive/v3/files?uploadType=multipart&fields=$FIELDS", body, "multipart/related; boundary=$boundary")
        } else {
            // Update the file in place. Never delete the last backup before a successful upload.
            request("/upload/drive/v3/files/${existing.id}?uploadType=media&fields=$FIELDS", text, JSON, patch = true)
        }
        return DriveFile(JSONObject(response)).also { check(it.checksum == checksum(text)) }
    }

    // Drive supplies this checksum for ordinary files. It also detects changes between list and download.
    private fun checksum(text: String) = MessageDigest.getInstance("MD5").digest(text.toByteArray()).toHexString()

    private fun request(path: String, body: String? = null, type: String = JSON, patch: Boolean = false): String {
        val connection = URL(host + path).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.useCaches = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.requestMethod = "POST"
                if (patch) connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                connection.setRequestProperty("Content-Type", type)
                connection.doOutput = true
                val bytes = body.toByteArray()
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val reason = if (status == 403) connection.driveErrorReason() else null
            if (reason == "SERVICE_DISABLED") throw DriveApiDisabled()
            // Play services can still return a cached token from an old OAuth project.
            if (status == 401 || reason == "CONSUMER_INVALID") {
                clearToken()
                throw DriveTokenRejected()
            }
            if (status !in 200..299) throw IOException("Drive HTTP $status")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun HttpURLConnection.driveErrorReason(): String? {
        val body = errorStream?.bufferedReader()?.use { it.readText() } ?: return null
        val error = runCatching { JSONObject(body).optJSONObject("error") }.getOrNull()
        val details = error?.optJSONArray("details") ?: return null
        for (i in 0 until details.length()) {
            val reason = details.optJSONObject(i)?.optString("reason")
            if (!reason.isNullOrEmpty()) return reason
        }
        return null
    }
}
