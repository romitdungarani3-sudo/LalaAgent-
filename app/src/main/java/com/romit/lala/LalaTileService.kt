package com.romit.lala

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.N)
class LalaTileService : TileService() {
    override fun onClick() {
        super.onClick()
        if (Settings.canDrawOverlays(this)) {
            val svc = Intent(this, FloatingBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
        } else {
            val i = Intent(this, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            startActivityAndCollapse(i)
        }
    }
}
