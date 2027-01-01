package com.example.phonedialer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val service = CallState.service ?: return
        when (intent.action) {
            MyInCallService.ACTION_SPEAKER -> service.toggleSpeaker()
            MyInCallService.ACTION_MUTE -> service.toggleMute()
        }
    }
}
