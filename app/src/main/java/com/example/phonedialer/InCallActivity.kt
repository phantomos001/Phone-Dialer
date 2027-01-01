package com.example.phonedialer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.VideoProfile
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class InCallActivity : Activity() {

    private lateinit var nameText: TextView
    private lateinit var numberText: TextView
    private lateinit var statusText: TextView
    private lateinit var avatarText: TextView
    private lateinit var answerRow: LinearLayout
    private lateinit var hangupRow: LinearLayout
    private lateinit var buttonsBox: LinearLayout
    private lateinit var keypadBox: LinearLayout
    private lateinit var dtmfText: TextView
    private lateinit var muteCircle: TextView
    private lateinit var speakerCircle: TextView
    private lateinit var holdCircle: TextView

    private var muted = false
    private var speakerOn = false
    private var finished = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            updateUi()
            handler.postDelayed(this, 1000)
        }
    }
    private val listener: () -> Unit = {
        runOnUiThread { updateUi() }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        buildUi()
        handleAction(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAction(intent)
    }

    override fun onResume() {
        super.onResume()
        CallState.addListener(listener)
        handler.post(ticker)
        updateUi()
    }

    override fun onPause() {
        super.onPause()
        CallState.removeListener(listener)
        handler.removeCallbacks(ticker)
    }

    private fun handleAction(intent: Intent?) {
        when (intent?.action) {
            MyInCallService.ACTION_ANSWER -> answerCall()
            MyInCallService.ACTION_DECLINE -> declineCall()
            MyInCallService.ACTION_HANGUP -> hangupCall()
        }
    }
        private fun buildUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(56), dp(24), dp(36))
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        avatarText = TextView(this).apply {
            text = "#"
            textSize = 40f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
        }
        column.addView(avatarText)

        nameText = TextView(this).apply {
            text = "Unknown"
            textSize = 30f
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }
        column.addView(nameText)

        numberText = TextView(this).apply {
            text = ""
            textSize = 16f
            setTextColor(Color.parseColor("#9AA09A"))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        column.addView(numberText)

        statusText = TextView(this).apply {
            text = ""
            textSize = 16f
            setTextColor(Color.parseColor("#9AA09A"))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        column.addView(statusText)

        column.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        })

        buttonsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val mute = roundButton("🎙", "Mute") { toggleMute() }
        muteCircle = mute.getChildAt(0) as TextView
        row1.addView(mute)
        row1.addView(roundButton("⌨", "Keypad") {
            keypadBox.visibility = View.VISIBLE
            buttonsBox.visibility = View.GONE
        })
        val speaker = roundButton("🔊", "Speaker") { toggleSpeaker() }
        speakerCircle = speaker.getChildAt(0) as TextView
        row1.addView(speaker)
        buttonsBox.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        }
        val hold = roundButton("⏸", "Hold") { toggleHold() }
        holdCircle = hold.getChildAt(0) as TextView
        row2.addView(hold)
        row2.addView(roundButton("🎧", "Bluetooth") { toggleBluetooth() })
        row2.addView(roundButton("＋", "Add call") {
            startActivity(Intent(this, MainActivity::class.java))
        })
        buttonsBox.addView(row2)
        column.addView(buttonsBox)
                answerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(36), 0, 0)
            visibility = View.GONE
        }
        answerRow.addView(bigButton("📞", "#EF4444") { declineCall() })
        answerRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(72), 1)
        })
        answerRow.addView(bigButton("📞", "#22C55E") { answerCall() })
        column.addView(answerRow)

        hangupRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(36), 0, 0)
        }
        hangupRow.addView(bigButton("📞", "#EF4444") { hangupCall() })
        column.addView(hangupRow)

        root.addView(column)
        root.addView(buildKeypad())
        setContentView(root)
    }

    private fun roundButton(
        icon: String,
        label: String,
        onClick: () -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(96), -2)
            setOnClickListener { onClick() }
        }
        box.addView(TextView(this).apply {
            text = icon
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E"))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
        })
        box.addView(TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        return box
    }

    private fun bigButton(
        icon: String,
        color: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = icon
            textSize = 28f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color))
                shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
            setOnClickListener { onClick() }
        }
    }

    private fun setCircleColor(circle: TextView, on: Boolean) {
        circle.background = GradientDrawable().apply {
            setColor(
                Color.parseColor(if (on) "#FFFFFF" else "#2E332E")
            )
            shape = GradientDrawable.OVAL
        }
        circle.setTextColor(if (on) Color.BLACK else Color.WHITE)
    }
        private fun buildKeypad(): LinearLayout {
        keypadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1C1F1C"))
            setPadding(dp(32), dp(20), dp(32), dp(28))
            layoutParams = FrameLayout.LayoutParams(-1, -2).apply {
                gravity = Gravity.BOTTOM
            }
            visibility = View.GONE
        }
        dtmfText = TextView(this).apply {
            text = ""
            textSize = 26f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            minHeight = dp(40)
        }
        keypadBox.addView(dtmfText)

        val keys = listOf(
            "1", "2", "3",
            "4", "5", "6",
            "7", "8", "9",
            "*", "0", "#"
        )
        for (rowKeys in keys.chunked(3)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (k in rowKeys) {
                row.addView(TextView(this).apply {
                    text = k
                    textSize = 30f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(12))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    setOnClickListener {
                        dtmfText.append(k)
                        try {
                            CallState.call?.playDtmfTone(k[0])
                            handler.postDelayed({
                                try {
                                    CallState.call?.stopDtmfTone()
                                } catch (e: Exception) {
                                }
                            }, 180)
                        } catch (e: Exception) {
                        }
                    }
                })
            }
            keypadBox.addView(row)
        }
        keypadBox.addView(TextView(this).apply {
            text = "Hide"
            textSize = 16f
            setTextColor(Color.parseColor("#3B82F6"))
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
            setOnClickListener {
                keypadBox.visibility = View.GONE
                buttonsBox.visibility = View.VISIBLE
            }
        })
        return keypadBox
        }
            private fun updateUi() {
        if (finished) return
        val call = CallState.call
        if (call == null) {
            statusText.text = "Call ended"
            finishSoon()
            return
        }
        val number = CallState.number()
        val name = contactName(number)
        nameText.text = name.ifBlank { number.ifBlank { "Unknown" } }
        numberText.text = if (name.isNotBlank()) number else ""
        avatarText.text =
            nameText.text.firstOrNull()?.uppercase() ?: "#"

        val state = call.state
        statusText.text = when (state) {
            Call.STATE_RINGING -> "Incoming call"
            Call.STATE_DIALING -> "Calling..."
            Call.STATE_CONNECTING -> "Connecting..."
            Call.STATE_ACTIVE -> timerText()
            Call.STATE_HOLDING -> "On hold"
            Call.STATE_DISCONNECTED -> "Call ended"
            Call.STATE_DISCONNECTING -> "Ending..."
            else -> ""
        }
        answerRow.visibility =
            if (state == Call.STATE_RINGING) View.VISIBLE else View.GONE
        hangupRow.visibility =
            if (state == Call.STATE_RINGING) View.GONE else View.VISIBLE
        buttonsBox.visibility =
            if (keypadBox.visibility == View.VISIBLE) View.GONE
            else View.VISIBLE
        setCircleColor(holdCircle, state == Call.STATE_HOLDING)

        if (state == Call.STATE_DISCONNECTED) finishSoon()
    }

    private fun timerText(): String {
        val start = CallState.connectTime()
        if (start <= 0L) return "00:00"
        val seconds = ((System.currentTimeMillis() - start) / 1000)
            .coerceAtLeast(0)
        val m = seconds / 60
        val s = seconds % 60
        return String.format("%02d:%02d", m, s)
    }

    private fun finishSoon() {
        if (finished) return
        finished = true
        handler.postDelayed({ finish() }, 900)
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
        private fun answerCall() {
        try {
            CallState.call?.answer(VideoProfile.STATE_AUDIO_ONLY)
        } catch (e: Exception) {
        }
        updateUi()
    }

    private fun declineCall() {
        try {
            CallState.call?.reject(false, null)
        } catch (e: Exception) {
        }
        finishSoon()
    }

    private fun hangupCall() {
        try {
            CallState.call?.disconnect()
        } catch (e: Exception) {
        }
        finishSoon()
    }

    private fun toggleMute() {
        try {
            val audio =
                getSystemService(Context.AUDIO_SERVICE) as AudioManager
            muted = !muted
            audio.isMicrophoneMute = muted
            setCircleColor(muteCircle, muted)
        } catch (e: Exception) {
        }
    }

    private fun toggleSpeaker() {
        try {
            val audio =
                getSystemService(Context.AUDIO_SERVICE) as AudioManager
            speakerOn = !speakerOn
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val type = if (speakerOn)
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                else
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                val device = audio.availableCommunicationDevices
                    .firstOrNull { it.type == type }
                if (device != null) audio.setCommunicationDevice(device)
            } else {
                @Suppress("DEPRECATION")
                audio.isSpeakerphoneOn = speakerOn
            }
            setCircleColor(speakerCircle, speakerOn)
        } catch (e: Exception) {
        }
    }

    private fun toggleBluetooth() {
        try {
            val audio =
                getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val device = audio.availableCommunicationDevices
                    .firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                if (device == null) {
                    Toast.makeText(
                        this, "No Bluetooth device connected",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    audio.setCommunicationDevice(device)
                    speakerOn = false
                    setCircleColor(speakerCircle, false)
                    Toast.makeText(
                        this, "Bluetooth audio on", Toast.LENGTH_SHORT
                    ).show()
                }
            }
        } catch (e: Exception) {
        }
    }

    private fun toggleHold() {
        try {
            val call = CallState.call ?: return
            if (call.state == Call.STATE_HOLDING) call.unhold()
            else call.hold()
        } catch (e: Exception) {
        }
        updateUi()
    }
}
