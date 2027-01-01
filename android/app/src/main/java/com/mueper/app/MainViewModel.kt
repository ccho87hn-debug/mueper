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
    // 서버 연결
    var connected by mutableStateOf(Conn.isSet); private set
    var connecting by mutableStateOf(false); private set
    var connectError by mutableStateOf<String?>(null); private set

    // 내 노래
    var library by mutableStateOf<List<Song>>(emptyList()); private set
    var libraryLoading by mutableStateOf(false); private set
    var libraryError by mutableStateOf<String?>(null); private set

    // 재생목록 (서버에 저장)
    var playlists by mutableStateOf<List<Playlist>>(emptyList()); private set
    var notice by mutableStateOf<String?>(null); private set
    fun clearNotice() { notice = null }

    // 검색 / 추출
    var results by mutableStateOf<List<Video>>(emptyList()); private set
    var searching by mutableStateOf(false); private set
    var searchError by mutableStateOf<String?>(null); private set
    val jobs = mutableStateMapOf<String, Job>()   // video id -> 상태
    private val tracked = mutableSetOf<String>()

    // 첫 재생 때 한 번만 묻는 배터리 최적화 안내
    var askBattery by mutableStateOf(false); private set

    // 재생 상태
    var nowTitle by mutableStateOf<String?>(null); private set
    var nowFile by mutableStateOf<String?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var positionMs by mutableStateOf(0L); private set
    var durationMs by mutableStateOf(0L); private set   // 모르면 0

    private var controller: MediaController? = null

    companion object {
        /** 스크린샷 테스트에서는 재생 서비스에 연결하지 않는다. */
        @androidx.annotation.VisibleForTesting
        internal var connectPlayer = true
    }

    init {
        val ctx = getApplication<Application>()
        if (connectPlayer) connectController(ctx)
        if (connected) { loadLibrary(); loadPlaylists() }
        viewModelScope.launch { pollJobs() }
        viewModelScope.launch { pollPosition() }
    }

    /** 진행 막대용: 재생 위치/길이를 0.5초마다 갱신. */
    private suspend fun pollPosition() {
        while (true) {
            delay(500)
            val c = controller ?: continue
            positionMs = c.currentPosition.coerceAtLeast(0L)
            durationMs = c.duration.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0 } ?: 0L
        }
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        val target = if (durationMs > 0) ms.coerceIn(0L, durationMs) else ms.coerceAtLeast(0L)
        c.seekTo(target)
        positionMs = target
    }

    private fun connectController(ctx: Application) {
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
    }

    fun connect(url: String, token: String) {
        if (connecting) return
        viewModelScope.launch {
            connecting = true; connectError = null
            val (ok, err) = Api.check(url, token)
            if (ok != null) {
                Conn.save(getApplication(), ok, token.trim())
                connected = true
                loadLibrary(); loadPlaylists()
            } else {
                connectError = err
            }
            connecting = false
        }
    }

    /** 저장 정보 삭제 + 재생 중지 + 연결 화면으로. */
    fun logout(message: String? = null) {
        Conn.clear(getApplication())
        controller?.run { stop(); clearMediaItems() }
        library = emptyList(); playlists = emptyList(); results = emptyList(); jobs.clear(); tracked.clear()
        libraryError = null; searchError = null
        nowTitle = null; nowFile = null; isPlaying = false; positionMs = 0L; durationMs = 0L
        connectError = message
        connected = false
    }

    /** 401이면 연결 화면으로 돌려보내고 true. */
    private fun authFailed(t: Throwable): Boolean {
        if (t !is AuthException) return false
        logout("토큰이 맞지 않아 연결이 끊겼어요. 다시 연결하세요")
        return true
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
                .onFailure { if (!authFailed(it)) libraryError = it.message ?: "목록을 불러오지 못했어요" }
            libraryLoading = false
        }
    }

    fun loadPlaylists() {
        viewModelScope.launch {
            runCatching { Api.playlists() }
                .onSuccess { playlists = it }
                .onFailure { authFailed(it) }
        }
    }

    private fun replacePlaylist(p: Playlist) {
        playlists = if (playlists.any { it.id == p.id }) playlists.map { if (it.id == p.id) p else it } else playlists + p
    }

    private fun playlistOp(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }.onFailure { if (!authFailed(it)) notice = it.message ?: "재생목록 작업에 실패했어요" }
        }
    }

    fun createPlaylist(name: String, addFile: String? = null) = playlistOp {
        var p = Api.createPlaylist(name)
        if (addFile != null) p = Api.updatePlaylist(p.id, files = listOf(addFile))
        replacePlaylist(p)
        if (addFile != null) notice = "\"${p.name}\"에 추가했어요"
    }

    fun addToPlaylist(id: String, file: String) = playlistOp {
        val cur = playlists.firstOrNull { it.id == id } ?: return@playlistOp
        if (file in cur.files) { notice = "이미 들어 있어요"; return@playlistOp }
        replacePlaylist(Api.updatePlaylist(id, files = cur.files + file))
        notice = "\"${cur.name}\"에 추가했어요"
    }

    fun removeFromPlaylist(id: String, file: String) = playlistOp {
        val cur = playlists.firstOrNull { it.id == id } ?: return@playlistOp
        replacePlaylist(Api.updatePlaylist(id, files = cur.files - file))
    }

    fun renamePlaylist(id: String, name: String) = playlistOp { replacePlaylist(Api.updatePlaylist(id, name = name)) }

    fun deletePlaylist(id: String) = playlistOp {
        Api.deletePlaylist(id)
        playlists = playlists.filter { it.id != id }
    }

    /** 서버에서 곡 파일을 지운다. 재생목록과 재생 대기열에서도 뺀다. */
    fun deleteSong(song: Song) = playlistOp {
        Api.deleteSong(song.file)
        library = library.filter { it.file != song.file }
        playlists = playlists.map { p -> if (song.file in p.files) p.copy(files = p.files - song.file) else p }
        song.id?.let { jobs.remove(it) }
        controller?.let { c ->
            for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId == song.file) c.removeMediaItem(i)
            if (c.mediaItemCount == 0) { nowTitle = null; nowFile = null; isPlaying = false }
        }
        notice = "삭제했어요"
    }

    /** 재생목록의 index번째 곡부터, 목록 전체를 대기열로. 지워진 파일은 건너뛴다. */
    fun playPlaylist(pl: Playlist, index: Int) {
        val songs = pl.files.mapNotNull { f -> library.firstOrNull { it.file == f } }
        val start = songs.indexOfFirst { it.file == pl.files.getOrNull(index) }
        if (start >= 0) playQueue(songs, start)
    }

    /** 재생목록 맨 앞의(재생 가능한) 곡부터 전체 재생. */
    fun playPlaylistAll(pl: Playlist) {
        val i = pl.files.indexOfFirst { f -> library.any { it.file == f } }
        if (i >= 0) playPlaylist(pl, i)
    }

    fun search(q: String) {
        if (q.isBlank()) return
        viewModelScope.launch {
            searching = true; searchError = null
            runCatching { Api.search(q.trim()) }
                .onSuccess { results = it }
                .onFailure { if (!authFailed(it)) searchError = it.message ?: "검색에 실패했어요" }
            searching = false
        }
    }

    fun download(v: Video) {
        viewModelScope.launch {
            jobs[v.id] = Job(v.id, "queued", null)
            runCatching { Api.download(v.id) }
                .onSuccess { jobs[v.id] = it; if (it.status != "done") tracked += v.id else loadLibrary() }
                .onFailure { if (!authFailed(it)) jobs[v.id] = Job(v.id, "error", it.message) }
        }
    }

    private suspend fun pollJobs() {
        while (true) {
            delay(2000)
            if (!connected || tracked.isEmpty()) continue
            val r = runCatching { Api.jobs() }
            r.exceptionOrNull()?.let { authFailed(it) }
            val list = r.getOrNull() ?: continue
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

    fun play(index: Int) = playQueue(library, index)

    /** 목록 전체를 대기열로 넣고 index부터 재생 → 이전곡/다음곡이 동작한다. */
    private fun playQueue(songs: List<Song>, index: Int) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        maybeAskBattery()
        val items = songs.map { s ->
            MediaItem.Builder()
                .setMediaId(s.file)
                .setUri(Api.streamUrl(s.file))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(s.title).build())
                .build()
        }
        c.setMediaItems(items, index, 0L)
        c.prepare()
        c.play()
    }

    private fun maybeAskBattery() {
        val ctx = getApplication<Application>()
        val prefs = ctx.getSharedPreferences("ui", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("battery_asked", false)) return
        prefs.edit().putBoolean("battery_asked", true).apply()   // 동의/거절과 상관없이 한 번만
        val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
        if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) askBattery = true
    }

    fun dismissBatteryAsk() { askBattery = false }

    /** 화면 스크린샷 테스트용 가짜 데이터 (앱 동작에는 쓰이지 않음). */
    @androidx.annotation.VisibleForTesting
    internal fun setDemo(
        lib: List<Song>, pls: List<Playlist>, res: List<Video>, jobMap: Map<String, Job>,
        title: String?, playing: Boolean, posMs: Long = 0L, durMs: Long = 0L,
    ) {
        positionMs = posMs; durationMs = durMs
        library = lib; playlists = pls; results = res; jobs.putAll(jobMap)
        nowTitle = title; nowFile = lib.firstOrNull()?.file; isPlaying = playing; connected = true
    }

    fun togglePlay() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun next() { controller?.seekToNextMediaItem() }

    override fun onCleared() {
        controller?.release()
        super.onCleared()
    }
}
