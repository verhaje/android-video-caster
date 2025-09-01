package com.example.castplayer

import android.app.Application
import com.google.android.gms.cast.framework.CastContext

class CastPlayerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LocalHttpServerService.start(this)
        // No CastContext initialization here; do it in MainActivity
    }
}
