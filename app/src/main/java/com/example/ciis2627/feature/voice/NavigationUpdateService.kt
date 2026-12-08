package com.example.ciis2627.feature.voice

import android.app.Service
import android.content.Intent
import android.os.*
import com.google.android.libraries.mapsplatform.turnbyturn.TurnByTurnManager
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavInfo

/** Google binds this service; its messages are delivered on the main thread. */
class NavigationUpdateService : Service() {
    companion object { var receiver: ((NavInfo) -> Unit)? = null }
    private val manager by lazy { TurnByTurnManager.createInstance() }
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { msg ->
        if (msg.what == TurnByTurnManager.MSG_NAV_INFO) {
            try {
                manager.readNavInfoFromBundle(msg.data)?.let {
                    android.util.Log.d("JoyRunNav", "Google service received state=${it.navState} remaining=${it.distanceToCurrentStepMeters}")
                    receiver?.invoke(it)
                }
            } catch (e: Exception) { android.util.Log.e("JoyRunNav", "Google feed decode failed", e) }
            true
        } else false
    })
    override fun onBind(intent: Intent?): IBinder = messenger.binder
}
