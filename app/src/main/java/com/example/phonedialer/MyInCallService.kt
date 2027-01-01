package com.example.phonedialer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

class MyInCallService : InCallService() {

    companion object {
        private const val CHANNEL_ID = "calls_v2"
        private const val CHANNEL_ONGOING = "calls_ongoing_v2"
        private const val NOTIFICATION_ID = 1001
        private const val ONGOING_ID = 1002
        const val ACTION_ANSWER = "com.example.phonedialer.ANSWER"
        const val ACTION_DECLINE = "com.example.phonedialer.DECLINE"
        const val ACTION_HANGUP = "com.example.phonedialer.HANGUP"
        const val PREFS = "settings"
        const val KEY_NOTIFICATION = "call_notification"
        const val KEY_BUBBLE = "call_bubble"
    }

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            CallState.notifyChanged()
            if (state == Call.STATE_DISCONNECTED ||
                state == Call.STATE_DISCONNECTING
            ) {
                cancelNotification()
            } else {
                showNotification(call)
            }
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        CallState.setCall(call)
        CallState.service = this
        try {
            call.registerCallback(callback)
        } catch (e: Exception) {
        }
        showNotification(call)
        openCallScreen()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        try {
            call.unregisterCallback(callback)
        } catch (e: Exception) {
        }
        if (CallState.call == call) {
            CallState.setCall(null)
        }
        cancelNotification()
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        CallState.notifyChanged()
    }

    private fun openCallScreen() {
        try {
            val intent = Intent(this, InCallActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            startActivity(intent)
        } catch (e: Exception) {
        }
    }

    private fun settingOn(key: String): Boolean {
        return try {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(key, true)
        } catch (e: Exception) {
            true
        }
    }
    
