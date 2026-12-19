package com.mueper.app

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    // 내 노래
    var library by mutableStateOf<List<Song>>(emptyList()); private set
    var libraryLoading by mutableStateOf(false); private set
    var libraryError by mutableStateOf<String?>(null); private set

    // 검색 / 추출
    var results by mutableStateOf<List<Video>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    var searchError by mutableStateOf<String?>(null); private set
    val jobs = mutableStateMapOf<String, Job>()   // video id -> 상태
    private val tracked = mutableSetOf<String>()

    // 재생 상태
    var nowTitle by mutableStateOf<String?>(null); private set
    var nowFile by mutableStateOf<String?>(null); private set
    var isPlaying by mutableStateOf(false); private set

    private var controller: MediaController? = null

    init {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = syncPlayer(player)
            })
            syncPlayer(c)
        }, ContextCompat.getMainExecutor(ctx))

        loadLibrary()
        viewModelScope.launch { pollJobs() }
    }

    private fun syncPlayer(p: Player) {
        isPlaying = p.isPlaying
        val item = p.currentMediaItem
        nowTitle = item?.mediaMetadata?.title?.toString()
        nowFile = item?.mediaId
    }

    fun loadLibrary() {
        viewModelScope.launch {
            libraryLoading = true
            runCatching { Api.library() }
                .onSuccess { library = it; libraryError = null }
                .onFailure { libraryError = it.message ?: "목록을 불러오지 못했어요" }
            libraryLoading = false
        }
    }

    fun search(q: String) {
        if (q.isBlank()) return
        viewModelScope.launch {
            searching = true; searchError = null
            runCatching { Api.search(q.trim()) }
                .onSuccess { results = it }
                .onFailure { searchError = it.message ?: "검색에 실패했어요" }
            searching = false
        }
    }

    fun download(v: Video) {
        viewModelScope.launch {
            jobs[v.id] = Job(v.id, "queued", null)
            runCatching { Api.download(v.id) }
                .onSuccess { jobs[v.id] = it; if (it.status != "done") tracked += v.id else loadLibrary() }
                .onFailure { jobs[v.id] = Job(v.id, "error", it.message) }
        }
    }

    private suspend fun pollJobs() {
        while (true) {
            delay(2000)
            if (tracked.isEmpty()) continue
            val list = runCatching { Api.jobs() }.getOrNull() ?: continue
            var finished = false
            for (j in list) {
                if (j.id !in tracked) continue
                jobs[j.id] = j
                if (j.status == "done" || j.status == "error") {
                    tracked -= j.id
                    if (j.status == "done") finished = true
                }
            }
            if (finished) loadLibrary()
        }
    }

    /** 목록 전체를 대기열로 넣고 index부터 재생 → 이전곡/다음곡이 동작한다. */
    fun play(index: Int) {
        val c = controller ?: return
        val items = library.map { s ->
            val uri = Api.streamUrl(s.file)
            MediaItem.Builder()
                .setMediaId(s.file)
                .setUri(uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).build())
                .build()
        }
        c.setMediaItems(items, index, 0L)
        c.prepare()
        c.play()
    }

    fun togglePlay() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun next() { controller?.seekToNextMediaItem() }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }
}
