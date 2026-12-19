package com.mueper.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** 화면이 꺼져도 재생을 유지하고, 알림·잠금화면·블루투스 버튼을 MediaSession으로 처리한다. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(OkHttpDataSource.Factory(Api.client))
                    // 순간적인 끊김은 ExoPlayer가 더 오래 재시도한다 (기본 3회 → 10회)
                    .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(10)),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        session = MediaSession.Builder(this, player).build()

        // 재시도로도 못 이은 네트워크 오류: 네트워크가 돌아오면 이어서 재생한다.
        // (WAKE_MODE_NETWORK가 화면 꺼진 동안 WakeLock + WifiLock을 잡아 준다.)
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        netCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post {
                    val p = session?.player ?: return@post
                    if (p.playerError != null && p.playWhenReady) p.prepare()
                }
            }
        }.also { cm.registerDefaultNetworkCallback(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        netCallback?.let {
            (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(it)
        }
        netCallback = null
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
