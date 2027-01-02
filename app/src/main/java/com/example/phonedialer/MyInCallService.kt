package com.example.phonedialer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan

class MyInCallService : InCallService() {

    companion object {
        private const val CHANNEL_ID = "calls_v3"
        private const val CHANNEL_ONGOING = "calls_ongoing_v6"
        private const val NOTIFICATION_ID = 1001
        private const val ONGOING_ID = 1002
        const val ACTION_ANSWER = "com.example.phonedialer.ANSWER"
        const val ACTION_DECLINE = "com.example.phonedialer.DECLINE"
        const val ACTION_HANGUP = "com.example.phonedialer.HANGUP"
        const val ACTION_SPEAKER = "com.example.phonedialer.SPEAKER"
        const val ACTION_MUTE = "com.example.phonedialer.MUTE"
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
        val call = CallState.call
        if (call != null && call.state != Call.STATE_RINGING) {
            showNotification(call)
        }
    }

    fun refreshNotification() {
        val handler = Handler(Looper.getMainLooper())
        handler.postDelayed({ refreshNow() }, 700)
        handler.postDelayed({ refreshNow() }, 1800)
    }

    private fun refreshNow() {
        val call = CallState.call
        if (call != null &&
            call.state != Call.STATE_DISCONNECTED &&
            call.state != Call.STATE_DISCONNECTING
        ) {
            showNotification(call)
        }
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

    private fun promote(builder: Notification.Builder) {
        try {
            val method = Notification.Builder::class.java
                .getMethod(
                    "setRequestPromotedOngoing",
                    Boolean::class.javaPrimitiveType
                )
            method.invoke(builder, true)
        } catch (e: Exception) {
        }
    }

    private fun styledTitle(text: String): CharSequence {
        val span = SpannableString(" $text ")
        span.setSpan(
            ForegroundColorSpan(Color.WHITE),
            0, span.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        span.setSpan(
            BackgroundColorSpan(Color.BLACK),
            0, span.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return span
    }

    fun isMutedCall(): Boolean {
        return try {
            callAudioState?.isMuted == true
        } catch (e: Exception) {
            false
        }
    }

    fun toggleSpeaker() {
        val speakerOn = audioRoute() == CallAudioState.ROUTE_SPEAKER
        setSpeakerCall(!speakerOn)
        refreshLater()
    }

    fun toggleMute() {
        setMutedCall(!isMutedCall())
        refreshLater()
    }

    private fun refreshLater() {
        Handler(Looper.getMainLooper()).postDelayed({
            val call = CallState.call
            if (call != null) {
                showNotification(call)
            }
            CallState.notifyChanged()
        }, 350)
    }

    private fun showNotification(call: Call) {
        try {
            createChannel()
            val number = try {
                call.details?.handle?.schemeSpecificPart ?: ""
            } catch (e: Exception) {
                ""
            }
            val name = contactName(number).ifBlank { number }
            val ringing = call.state == Call.STATE_RINGING

            val openIntent = Intent(this, InCallActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            val openPending = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val person = Person.Builder()
                .setName(name.ifBlank { "Unknown" })
                .setKey(number.ifBlank { "unknown" })
                .setImportant(true)
                .build()

            val builder = Notification.Builder(
                this, if (ringing) CHANNEL_ID else CHANNEL_ONGOING
            )
                .setSmallIcon(android.R.drawable.sym_call_outgoing)
                .setContentTitle(name.ifBlank { "Unknown" })
                .setContentText(
                    if (ringing) "Incoming call" else "Ongoing call"
                )
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addPerson(person)

            if (ringing) {
                builder.setFullScreenIntent(openPending, true)
                builder.addAction(
                    Notification.Action.Builder(
                        android.R.drawable.sym_call_missed,
                        "Decline",
                        broadcastPending(ACTION_DECLINE, 1)
                    ).build()
                )
                builder.addAction(
                    Notification.Action.Builder(
                        android.R.drawable.sym_call_incoming,
                        "Answer",
                        broadcastPending(ACTION_ANSWER, 2)
                    ).build()
                )
            } else {
                builder.setUsesChronometer(true)
                val connect = try {
                    call.details?.connectTimeMillis ?: 0L
                } catch (e: Exception) {
                    0L
                }
                if (connect > 0L) builder.setWhen(connect)
                promote(builder)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        val bubbleIntent = Intent(
                            this, InCallActivity::class.java
                        ).apply {
                            action = Intent.ACTION_VIEW
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                            )
                        }
                        val bubblePending = PendingIntent.getActivity(
                            this, 10, bubbleIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or
                                PendingIntent.FLAG_MUTABLE
                        )
                        val bubble = Notification.BubbleMetadata.Builder(
                            bubblePending,
                            Icon.createWithResource(
                                this,
                                android.R.drawable.sym_call_outgoing
                            )
                        )
                            .setDesiredHeight(600)
                            .setAutoExpandBubble(false)
                            .setSuppressNotification(false)
                            .build()
                        builder.setBubbleMetadata(bubble)
                    } catch (e: Exception) {
                    }
                }

                val speakerOn =
                    audioRoute() == CallAudioState.ROUTE_SPEAKER
                builder.addAction(
                    Notification.Action.Builder(
                        if (speakerOn) R.drawable.ic_speaker_on
                        else R.drawable.ic_speaker_off,
                        styledTitle("Speaker"),
                        broadcastPending(ACTION_SPEAKER, 4)
                    ).build()
                )
                builder.addAction(
                    Notification.Action.Builder(
                        if (isMutedCall()) R.drawable.ic_mic_on
                        else R.drawable.ic_mic_off,
                        styledTitle("Mute"),
                        broadcastPending(ACTION_MUTE, 5)
                    ).build()
                )
                builder.addAction(
                    Notification.Action.Builder(
                        android.R.drawable.sym_call_missed,
                        styledTitle("Hang up"),
                        broadcastPending(ACTION_HANGUP, 3)
                    ).build()
                )
            }

            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager
            if (ringing) {
                manager.notify(NOTIFICATION_ID, builder.build())
            } else {
                manager.cancel(NOTIFICATION_ID)
                manager.notify(ONGOING_ID, builder.build())
            }
        } catch (e: Exception) {
        }
    }

    private fun broadcastPending(action: String, code: Int): PendingIntent {
        val intent = Intent(this, CallActionReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            this, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelNotification() {
        try {
            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
            manager.cancel(ONGOING_ID)
        } catch (e: Exception) {
        }
    }

    private fun createChannel() {
        try {
            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Incoming calls",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming calls"
                    setShowBadge(false)
                    if (Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.Q
                    ) {
                        setAllowBubbles(true)
                    }
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(CHANNEL_ONGOING) == null) {
                val ongoing = NotificationChannel(
                    CHANNEL_ONGOING,
                    "Ongoing calls",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Ongoing calls"
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                    if (Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.Q
                    ) {
                        setAllowBubbles(true)
                    }
                }
                manager.createNotificationChannel(ongoing)
            }
        } catch (e: Exception) {
        }
    }

    private fun contactName(number: String): String {
        if (number.isBlank()) return ""
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            val cursor = contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null
            )
            var name = ""
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0) ?: ""
            }
            cursor?.close()
            name
        } catch (e: Exception) {
            ""
        }
    }

    fun setMutedCall(muted: Boolean) {
        try {
            setMuted(muted)
        } catch (e: Exception) {
        }
    }

    fun setSpeakerCall(on: Boolean) {
        try {
            setAudioRoute(
                if (on) CallAudioState.ROUTE_SPEAKER
                else CallAudioState.ROUTE_EARPIECE
            )
        } catch (e: Exception) {
        }
    }

    fun setBluetoothCall() {
        try {
            setAudioRoute(CallAudioState.ROUTE_BLUETOOTH)
        } catch (e: Exception) {
        }
    }

    fun audioRoute(): Int {
        return try {
            callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
        } catch (e: Exception) {
            CallAudioState.ROUTE_EARPIECE
        }
    }

    fun bluetoothAvailable(): Boolean {
        return try {
            val mask = callAudioState?.supportedRouteMask ?: 0
            mask and CallAudioState.ROUTE_BLUETOOTH != 0
        } catch (e: Exception) {
            false
        }
    }
}
