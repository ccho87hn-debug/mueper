package com.mueper.app

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Video(val id: String, val title: String, val channel: String, val duration: Int?, val thumbnail: String?)
data class Song(val file: String, val title: String, val id: String?)
data class Playlist(val id: String, val name: String, val files: List<String>)
data class Job(val id: String, val status: String, val error: String?)

class AuthException : RuntimeException("토큰이 맞지 않아요")

object Api {
    private val base get() = Conn.url

    /** 모든 요청(스트리밍 포함)에 토큰 헤더를 붙이는 클라이언트. 디스크 캐시는 쓰지 않는다. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val t = Conn.token
            val b = chain.request().newBuilder()
            if (t.isNotEmpty()) b.header("X-Token", t)
            chain.proceed(b.build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun streamUrl(file: String) = "$base/api/stream/" + Uri.encode(file)

    private val checkClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    /** 입력받은 주소/토큰이 맞는지 확인. 반환: 정규화된 주소(성공) 또는 에러 문구. 토큰은 문구에 넣지 않는다. */
    suspend fun check(rawUrl: String, token: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim().trimEnd('/')
        if (token.isBlank()) return@withContext null to "토큰을 입력하세요"
        if (!url.startsWith("https://", ignoreCase = true))
            return@withContext null to "https:// 로 시작하는 주소만 쓸 수 있어요"
        val req = try {
            Request.Builder().url("$url/api/library").header("X-Token", token.trim()).build()
        } catch (_: IllegalArgumentException) {
            return@withContext null to "주소 형식이 올바르지 않아요"
        }
        try {
            checkClient.newCall(req).execute().use { r ->
                when {
                    r.code == 401 -> null to "토큰이 맞지 않아요"
                    r.isSuccessful -> url to null
                    else -> null to "서버 오류 (${r.code}). 주소와 서버 상태를 확인하세요"
                }
            }
        } catch (_: java.io.IOException) {
            null to "서버에 접속할 수 없어요. 폰의 Tailscale이 켜져 있는지, 주소가 맞는지 확인하세요"
        }
    }

    private fun call(req: Request): String {
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (r.code == 401) throw AuthException()
            if (!r.isSuccessful) {
                val msg = runCatching { JSONObject(body).optString("error") }.getOrNull()
                throw RuntimeException(if (msg.isNullOrBlank()) "서버 오류 (${r.code})" else msg)
            }
            return body
        }
    }

    suspend fun search(q: String): List<Video> = withContext(Dispatchers.IO) {
        val url = "$base/api/search?q=" + Uri.encode(q)
        val arr = JSONArray(call(Request.Builder().url(url).build()))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            Video(
                o.getString("id"), o.optString("title"), o.optString("channel"),
                if (o.isNull("duration")) null else o.optDouble("duration").toInt(),
                o.optString("thumbnail").ifBlank { null },
            )
        }
    }

    suspend fun download(id: String): Job = withContext(Dispatchers.IO) {
        val body = JSONObject().put("id", id).toString().toRequestBody("application/json".toMediaType())
        parseJob(JSONObject(call(Request.Builder().url("$base/api/download").post(body).build())))
    }

    suspend fun jobs(): List<Job> = withContext(Dispatchers.IO) {
        val arr = JSONArray(call(Request.Builder().url("$base/api/jobs").build()))
        List(arr.length()) { parseJob(arr.getJSONObject(it)) }
    }

    suspend fun library(): List<Song> = withContext(Dispatchers.IO) {
        val arr = JSONArray(call(Request.Builder().url("$base/api/library").build()))
        List(arr.length()) {
            val o = arr.getJSONObject(it)
            Song(o.getString("file"), o.optString("title"), if (o.isNull("id")) null else o.optString("id"))
        }
    }

    private fun parsePlaylist(o: JSONObject): Playlist {
        val f = o.optJSONArray("files") ?: JSONArray()
        return Playlist(o.getString("id"), o.optString("name"), List(f.length()) { f.getString(it) })
    }

    private val JSON = "application/json".toMediaType()

    suspend fun playlists(): List<Playlist> = withContext(Dispatchers.IO) {
        val arr = JSONArray(call(Request.Builder().url("$base/api/playlists").build()))
        List(arr.length()) { parsePlaylist(arr.getJSONObject(it)) }
    }

    suspend fun createPlaylist(name: String): Playlist = withContext(Dispatchers.IO) {
        val body = JSONObject().put("name", name).toString().toRequestBody(JSON)
        parsePlaylist(JSONObject(call(Request.Builder().url("$base/api/playlists").post(body).build())))
    }

    suspend fun updatePlaylist(id: String, name: String? = null, files: List<String>? = null): Playlist =
        withContext(Dispatchers.IO) {
            val o = JSONObject()
            if (name != null) o.put("name", name)
            if (files != null) o.put("files", JSONArray(files))
            parsePlaylist(JSONObject(call(
                Request.Builder().url("$base/api/playlists/$id").put(o.toString().toRequestBody(JSON)).build())))
        }

    suspend fun deleteSong(file: String) {
        withContext(Dispatchers.IO) {
            call(Request.Builder().url("$base/api/library/" + Uri.encode(file)).delete().build())
        }
    }

    suspend fun deletePlaylist(id: String) {
        withContext(Dispatchers.IO) { call(Request.Builder().url("$base/api/playlists/$id").delete().build()) }
    }

    private fun parseJob(o: JSONObject) =
        Job(o.getString("id"), o.getString("status"), if (o.isNull("error")) null else o.optString("error"))
}
