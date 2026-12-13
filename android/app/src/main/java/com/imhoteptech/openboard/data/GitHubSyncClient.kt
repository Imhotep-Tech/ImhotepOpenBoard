package com.imhoteptech.openboard.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

sealed class GitHubSyncException(message: String) : Exception(message) {
    class InvalidConfig(message: String) : GitHubSyncException(message)
    class Unauthorized(message: String) : GitHubSyncException(message)
    class Forbidden(message: String) : GitHubSyncException(message)
    class NotFound(message: String) : GitHubSyncException(message)
    class Conflict(message: String) : GitHubSyncException(message)
    class Offline(message: String) : GitHubSyncException(message)
    class ApiError(message: String) : GitHubSyncException(message)
}

data class RemoteSyncFile(
    val content: String,
    val sha: String,
    val etag: String? = null,
)

sealed class RemoteFetchResult {
    data object NotModified : RemoteFetchResult()
    data object NotFound : RemoteFetchResult()
    data class Modified(val file: RemoteSyncFile) : RemoteFetchResult()
}

class GitHubSyncClient {
    companion object {
        private const val REMOTE_FILE_PATH = "openboard.enc.json"
        private const val API_BASE = "https://api.github.com"
        private const val TIMEOUT_MS = 20_000
    }

    private fun parseRepo(repo: String): Pair<String, String> {
        val parts = repo.trim().split("/").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size != 2) {
            throw GitHubSyncException.InvalidConfig("Repository must be in owner/repo format.")
        }
        return parts[0] to parts[1]
    }

    private fun encodeSegment(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    private fun openConnection(urlStr: String, method: String, token: String, hasBody: Boolean): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.useCaches = false
        conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        conn.setRequestProperty("User-Agent", "ImhotepOpenBoard-Android/1.0.0")
        if (hasBody) {
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.doOutput = true
        }
        return conn
    }

    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
    }

    private fun parseErrorMessage(body: String): String =
        runCatching { JSONObject(body).optString("message", "") }.getOrDefault("")

    private fun checkResponse(code: Int, body: String, missingMeansRepoNotFound: Boolean) {
        if (code in 200..299) return
        val msg = parseErrorMessage(body)
        when (code) {
            401 -> throw GitHubSyncException.Unauthorized(
                "GitHub rejected the Personal Access Token. Verify it has Contents read/write access."
            )
            403 -> throw GitHubSyncException.Forbidden(
                if (msg.isNotEmpty()) "GitHub denied access: $msg"
                else "GitHub denied access. Ensure the token has Contents read/write permission."
            )
            404 -> if (missingMeansRepoNotFound) {
                throw GitHubSyncException.NotFound("Repository not found or token lacks access.")
            }
            409 -> throw GitHubSyncException.Conflict("Remote file changed while syncing.")
            else -> throw GitHubSyncException.ApiError(
                if (msg.isNotEmpty()) "GitHub API error ($code): $msg"
                else "GitHub API returned HTTP $code."
            )
        }
    }

    suspend fun testConnection(repo: String, token: String): String = withContext(Dispatchers.IO) {
        if (token.trim().isEmpty()) {
            throw GitHubSyncException.InvalidConfig("Enter a GitHub Personal Access Token (PAT).")
        }
        val (owner, repoName) = parseRepo(repo)
        val url = "$API_BASE/repos/${encodeSegment(owner)}/${encodeSegment(repoName)}"
        try {
            val conn = openConnection(url, "GET", token, hasBody = false)
            try {
                val code = conn.responseCode
                val body = readBody(conn)
                checkResponse(code, body, missingMeansRepoNotFound = true)
                val info = runCatching { JSONObject(body) }.getOrNull()
                val fullName = info?.optString("full_name").orEmpty().ifEmpty { "$owner/$repoName" }
                val vis = if (info?.optBoolean("private", false) == true) "private" else "public"
                "Connected to $fullName ($vis)."
            } finally {
                conn.disconnect()
            }
        } catch (e: GitHubSyncException) {
            throw e
        } catch (_: IOException) {
            throw GitHubSyncException.Offline("You appear to be offline. Changes are saved locally.")
        }
    }

    suspend fun fetchFile(repo: String, token: String): RemoteSyncFile? =
        when (val res = fetchFileIfChanged(repo, token, null)) {
            is RemoteFetchResult.Modified -> res.file
            RemoteFetchResult.NotFound, RemoteFetchResult.NotModified -> null
        }

    suspend fun fetchFileIfChanged(
        repo: String,
        token: String,
        ifNoneMatch: String?,
    ): RemoteFetchResult = withContext(Dispatchers.IO) {
        if (token.trim().isEmpty()) {
            throw GitHubSyncException.InvalidConfig("Enter a GitHub Personal Access Token (PAT).")
        }
        val (owner, repoName) = parseRepo(repo)
        val url = "$API_BASE/repos/${encodeSegment(owner)}/${encodeSegment(repoName)}/contents/$REMOTE_FILE_PATH"
        try {
            val conn = openConnection(url, "GET", token, hasBody = false)
            if (!ifNoneMatch.isNullOrBlank()) {
                conn.setRequestProperty("If-None-Match", ifNoneMatch.trim())
            }
            try {
                val code = conn.responseCode
                if (code == 304) return@withContext RemoteFetchResult.NotModified
                if (code == 404) return@withContext RemoteFetchResult.NotFound
                val body = readBody(conn)
                checkResponse(code, body, missingMeansRepoNotFound = false)
                val json = JSONObject(body)
                val contentB64 = json.optString("content", "")
                val sha = json.optString("sha", "")
                if (contentB64.isEmpty() || sha.isEmpty()) {
                    throw GitHubSyncException.ApiError("GitHub response was missing file content or SHA.")
                }
                val cleaned = contentB64.replace(Regex("[\\r\\n\\s]"), "")
                val decoded = String(Base64.decode(cleaned, Base64.DEFAULT), Charsets.UTF_8)
                val etag = conn.getHeaderField("ETag")
                RemoteFetchResult.Modified(RemoteSyncFile(content = decoded, sha = sha, etag = etag))
            } finally {
                conn.disconnect()
            }
        } catch (e: GitHubSyncException) {
            throw e
        } catch (_: IOException) {
            throw GitHubSyncException.Offline("You appear to be offline. Changes are saved locally.")
        }
    }

    suspend fun putFile(
        repo: String,
        token: String,
        content: String,
        sha: String?,
        message: String = "Sync encrypted OpenBoard snapshot",
    ): String = withContext(Dispatchers.IO) {
        if (token.trim().isEmpty()) {
            throw GitHubSyncException.InvalidConfig("Enter a GitHub Personal Access Token (PAT).")
        }
        val (owner, repoName) = parseRepo(repo)
        val url = "$API_BASE/repos/${encodeSegment(owner)}/${encodeSegment(repoName)}/contents/$REMOTE_FILE_PATH"
        val encodedContent = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("message", message)
            put("content", encodedContent)
            if (sha != null) put("sha", sha)
        }.toString()

        try {
            val conn = openConnection(url, "PUT", token, hasBody = true)
            try {
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = readBody(conn)
                checkResponse(code, body, missingMeansRepoNotFound = true)
                val parsed = JSONObject(body)
                val newSha = parsed.optJSONObject("content")?.optString("sha", "").orEmpty()
                if (newSha.isEmpty()) {
                    throw GitHubSyncException.ApiError("GitHub PUT response was missing the new blob SHA.")
                }
                newSha
            } finally {
                conn.disconnect()
            }
        } catch (e: GitHubSyncException) {
            throw e
        } catch (_: IOException) {
            throw GitHubSyncException.Offline("You appear to be offline. Changes are saved locally.")
        }
    }
}
