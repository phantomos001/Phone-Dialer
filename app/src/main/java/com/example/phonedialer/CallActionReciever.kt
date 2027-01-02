package com.example.phonedialer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.VideoProfile

class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MyInCallService.ACTION_ANSWER -> {
                try {
                    CallState.call?.answer(
                        VideoProfile.STATE_AUDIO_ONLY
                    )
                } catch (e: Exception) {
                }
                openCallScreen(context)
            }

            MyInCallService.ACTION_DECLINE -> {
                try {
                    val call = CallState.call
                    if (call?.state == Call.STATE_RINGING) {
                        call.reject(false, null)
                    } else {
                        call?.disconnect()
                    }
                } catch (e: Exception) {
                }
            }

            MyInCallService.ACTION_HANGUP -> {
                try {
                    CallState.call?.disconnect()
                } catch (e: Exception) {
                }
            }

            MyInCallService.ACTION_SPEAKER -> {
                CallState.service?.toggleSpeaker()
            }

            MyInCallService.ACTION_MUTE -> {
                CallState.service?.toggleMute()
            }
        }
    }

    private fun openCallScreen(context: Context) {
        try {
            val intent = Intent(
                context, InCallActivity::class.java
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.startActivity(intent)
        } catch (e: Exception) {
        }
    }
}
