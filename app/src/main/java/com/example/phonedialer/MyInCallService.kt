package com.example.phonedialer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.telecom.Call
import android.telecom.InCallService
import android.telecom.VideoProfile

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val call = MyInCallService.currentCall ?: return
        when (intent.action) {
            "com.example.phonedialer.ANSWER" -> {
                val videoState = call.details.videoState
                if (VideoProfile.isVideo(videoState)) call.answer(videoState)
                else call.answer(VideoProfile.STATE_AUDIO_ONLY)
            }
            "com.example.phonedialer.DECLINE" -> {
                if (call.details.state == Call.STATE_RINGING)
                    call.reject(false, null)
                else call.disconnect()
            }
        }
    }
}

class MyInCallService : InCallService() {

    private val notificationId = 1001
    private var observedCall: Call? = null
    private var callStartTime = 0L

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE && callStartTime == 0L) {
                callStartTime = System.currentTimeMillis()
            }
            if (state == Call.STATE_DISCONNECTED ||
                state == Call.STATE_DISCONNECTING) {
                cancelNotification()
            } else {
                showCallNotification(call)
            }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            showCallNotification(call)
        }
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        instance = this
        if (!calls.contains(call)) calls.add(call)
        currentCall = call
        callStartTime = 0L
        if (observedCall != call) {
            observedCall = call
            call.registerCallback(callCallback)
        }
        showCallNotification(call)
        val intent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        calls.remove(call)
        try { call.unregisterCallback(callCallback) } catch (e: Exception) {}
        if (observedCall == call) observedCall = null
        if (currentCall == call) {
            currentCall = calls.firstOrNull {
                it.details.state == Call.STATE_ACTIVE ||
                it.details.state == Call.STATE_RINGING ||
                it.details.state == Call.STATE_DIALING ||
                it.details.state == Call.STATE_HOLDING
            } ?: calls.firstOrNull()
        }
        val next = currentCall
        if (next != null) showCallNotification(next)
        else cancelNotification()
    }

    private fun actionIntent(action: String, code: Int): PendingIntent {
        val intent = Intent(this, CallActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showCallNotification(call: Call) {
        try {
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    "calls", "Calls", NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Ongoing and incoming calls"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }

            val number = call.details.handle?.schemeSpecificPart ?: "Unknown"
            val state = call.details.state
            val ringing = state == Call.STATE_RINGING
            val video = VideoProfile.isVideo(call.details.videoState)
            val title = when {
                ringing && video -> "Incoming video call"
                ringing -> "Incoming call"
                state == Call.STATE_DIALING ||
                    state == Call.STATE_CONNECTING -> "Calling"
                state == Call.STATE_HOLDING -> "Call on hold"
                else -> "Ongoing call"
            }

            val openIntent = PendingIntent.getActivity(
                this, 0,
                Intent(this, InCallActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val answerIntent = actionIntent("com.example.phonedialer.ANSWER", 1)
            val declineIntent = actionIntent("com.example.phonedialer.DECLINE", 2)

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, "calls")
            } else {
                @Suppress("DEPRECATION") Notification.Builder(this)
            }
            builder
                .setSmallIcon(android.R.drawable.sym_call_outgoing)
                .setContentTitle(title)
                .setContentText(number)
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
                .setFullScreenIntent(openIntent, true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)

            if (state == Call.STATE_ACTIVE && callStartTime > 0) {
                builder.setWhen(callStartTime)
                builder.setUsesChronometer(true)
                builder.setShowWhen(true)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val person = Person.Builder()
                    .setName(number)
                    .setImportant(true)
                    .build()
                builder.setStyle(
                    if (ringing) {
                        Notification.CallStyle.forIncomingCall(
                            person, declineIntent, answerIntent
                        )
                    } else {
                        Notification.CallStyle.forOngoingCall(
                            person, declineIntent
                        )
                    }
                )
                builder.addPerson(person)
            } else {
                if (ringing) {
                    builder.addAction(
                        Notification.Action.Builder(
                            Icon.createWithResource(
                                this, android.R.drawable.sym_call_outgoing
                            ),
                            "Answer", answerIntent
                        ).build()
                    )
                }
                builder.addAction(
                    Notification.Action.Builder(
                        Icon.createWithResource(
                            this, android.R.drawable.sym_call_missed
                        ),
                        if (ringing) "Decline" else "End call", declineIntent
                    ).build()
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bubble = Notification.BubbleMetadata.Builder(
                    openIntent,
                    Icon.createWithResource(
                        this, android.R.drawable.sym_call_outgoing
                    )
                )
                    .setDesiredHeight(600)
                    .setAutoExpandBubble(false)
                    .setSuppressNotification(false)
                    .build()
                builder.setBubbleMetadata(bubble)
            }

            val notification = builder.build()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        notificationId, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        notificationId, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
                    )
                } else {
                    startForeground(notificationId, notification)
                }
            } catch (e: Exception) {
                manager.notify(notificationId, notification)
            }
        } catch (e: Exception) {}
    }

    private fun cancelNotification() {
        callStartTime = 0L
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (e: Exception) {}
        try {
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(notificationId)
        } catch (e: Exception) {}
    }

    companion object {
        var currentCall: Call? = null
        var instance: MyInCallService? = null
        val calls = mutableListOf<Call>()
    }
}
