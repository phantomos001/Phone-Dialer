package com.example.phonedialer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.VideoProfile

class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val service = CallState.service
        val call = CallState.call
        when (intent.action) {
            MyInCallService.ACTION_SPEAKER -> service?.toggleSpeaker()
            MyInCallService.ACTION_MUTE -> service?.toggleMute()
            MyInCallService.ACTION_HANGUP -> {
                try {
                    if (call?.state == Call.STATE_RINGING) {
                        call.reject(false, null)
                    } else {
                        call?.disconnect()
                    }
                } catch (e: Exception) {
                }
            }
            MyInCallService.ACTION_DECLINE -> {
                try {
                    call?.reject(false, null)
                } catch (e: Exception) {
                }
            }
            MyInCallService.ACTION_ANSWER -> {
                try {
                    call?.answer(VideoProfile.STATE_AUDIO_ONLY)
                } catch (e: Exception) {
                }
            }
        }
    }
}
