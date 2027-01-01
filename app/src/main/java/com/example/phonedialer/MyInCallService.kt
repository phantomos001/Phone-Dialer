package com.example.phonedialer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

class MyInCallService : InCallService() {

    companion object {
        private const val CHANNEL_ID = "calls"
        private const val CHANNEL_ONGOING = "calls_ongoing"
        private const val NOTIFICATION_ID = 1001
        private const val ONGOING_ID = 1002
        const val ACTION_ANSWER = "com.example.phonedialer.ANSWER"
        const val ACTION_DECLINE = "com.example.phonedialer.DECLINE"
        const val ACTION_HANGUP = "com.example.phonedialer.HANGUP"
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
                .setImportant(true)
                .build()

            val builder = Notification.Builder(
                this, if (ringing) CHANNEL_ID else CHANNEL_ONGOING
            )
                .setSmallIcon(android.R.drawable.sym_call_outgoing)
                .setContentTitle(name.ifBlank { "Unknown" })
                .setContentText(if (ringing) "Incoming call" else "Ongoing call")
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addPerson(person)

            if (ringing) {
                builder.setFullScreenIntent(openPending, true)
                builder.setStyle(
                    Notification.CallStyle.forIncomingCall(
                        person,
                        actionPending(ACTION_DECLINE, 1),
                        actionPending(ACTION_ANSWER, 2)
                    )
                )
            } else {
                builder.setStyle(
                    Notification.CallStyle.forOngoingCall(
                        person,
                        actionPending(ACTION_HANGUP, 3)
                    )
                )
                builder.setUsesChronometer(true)
                val connect = try {
                    call.details?.connectTimeMillis ?: 0L
                } catch (e: Exception) {
                    0L
                }
                if (connect > 0L) builder.setWhen(connect)
            }

            addBubble(builder, openIntent, name)

            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (ringing) {
                manager.notify(NOTIFICATION_ID, builder.build())
            } else {
                manager.cancel(NOTIFICATION_ID)
                manager.notify(ONGOING_ID, builder.build())
            }
        } catch (e: Exception) {
        }
    }

    private fun actionPending(action: String, code: Int): PendingIntent {
        val intent = Intent(this, InCallActivity::class.java).apply {
            this.action = action
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        return PendingIntent.getActivity(
            this, code, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun cancelNotification() {
        try {
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
            manager.cancel(ONGOING_ID)
        } catch (e: Exception) {
        }
    }
        private fun addBubble(
        builder: Notification.Builder,
        openIntent: Intent,
        name: String
    ) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
            val shortcutManager =
                getSystemService(Context.SHORTCUT_SERVICE) as ShortcutManager
            val shortcut = ShortcutInfo.Builder(this, "ongoing_call")
                .setShortLabel(name.ifBlank { "Call" })
                .setLongLived(true)
                .setIntent(openIntent)
                .setIcon(
                    Icon.createWithResource(
                        this, android.R.drawable.sym_call_outgoing
                    )
                )
                .build()
            shortcutManager.pushDynamicShortcut(shortcut)

            val bubble = Notification.BubbleMetadata.Builder(
                "ongoing_call"
            )
                .setDesiredHeight(600)
                .setAutoExpandBubble(false)
                .setSuppressNotification(false)
                .build()
            builder.setBubbleMetadata(bubble)
            builder.setShortcutId("ongoing_call")
        } catch (e: Exception) {
        }
    }

    private fun createChannel() {
        try {
            val manager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Incoming calls",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming calls"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
            if (manager.getNotificationChannel(CHANNEL_ONGOING) == null) {
                val ongoing = NotificationChannel(
                    CHANNEL_ONGOING,
                    "Ongoing calls",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Ongoing calls"
                    setShowBadge(false)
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
