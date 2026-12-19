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
data class Job(val id: String, val status: String, val error: String?)

object Api {
    private val base = BuildConfig.SERVER_URL

    /** 모든 요청(스트리밍 포함)에 토큰 헤더를 붙이는 클라이언트. 디스크 캐시는 쓰지 않는다. */
    val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("X-Token", BuildConfig.MUSICBOX_TOKEN).build())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun streamUrl(file: String) = "$base/api/stream/" + Uri.encode(file)

    private fun call(req: Request): String {
        client.newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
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

    private fun parseJob(o: JSONObject) =
        Job(o.getString("id"), o.getString("status"), if (o.isNull("error")) null else o.optString("error"))
}
