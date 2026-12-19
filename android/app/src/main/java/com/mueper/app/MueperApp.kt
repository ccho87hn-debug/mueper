package com.mueper.app

import android.app.Application

class MueperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Conn.load(this)   // 서비스가 앱보다 먼저 떠도 저장된 연결 정보를 읽을 수 있게
    }
}
