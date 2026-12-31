package com.example.phonedialer

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class InCallActivity : AppCompatActivity() {

    private lateinit var nameText: TextView
    private lateinit var numberText: TextView
    private lateinit var statusText: TextView
    private lateinit var avatarText: TextView
    private lateinit var answerBtn: TextView
    private lateinit var declineBtn: TextView
    private lateinit var muteBtn: TextView
    private lateinit var speakerBtn: TextView
    private lateinit var holdBtn: TextView
    private lateinit var videoBtn: TextView
    private lateinit var controlsBox: LinearLayout
    private lateinit var keypadBox: LinearLayout
    private lateinit var dtmfText: TextView
    private lateinit var secondCallBar: LinearLayout
    private lateinit var secondCallText: TextView

    private var startTime = 0L
    private var keypadOpen = false
    private val handler = Handler(Looper.getMainLooper())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun ripple(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return ContextCompat.getDrawable(this, tv.resourceId)
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            val call = MyInCallService.currentCall
            if (call == null) {
                finish()
                return
            }
            if (call.details.state == Call.STATE_ACTIVE && startTime > 0) {
                val sec = (System.currentTimeMillis() - startTime) / 1000
                statusText.text = String.format("%02d:%02d", sec / 60, sec % 60)
            }
            refreshCallInfo()
            updateControls()
            handler.postDelayed(this, 700)
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            runOnUiThread { updateUi(call, state) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }

        avatarText = TextView(this).apply {
            textSize = 34f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB")); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88))
        }
        root.addView(avatarText)

        nameText = TextView(this).apply {
            textSize = 28f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(18), 0, 0)
        }
        root.addView(nameText)

        numberText = TextView(this).apply {
            textSize = 16f; setTextColor(Color.parseColor("#9AA09A")); gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, 0)
        }
        root.addView(numberText)

        statusText = TextView(this).apply {
            textSize = 15f; setTextColor(Color.parseColor("#9AA09A")); gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        root.addView(statusText)

        secondCallBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1F1C")); cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(16), dp(10), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(20)
            }
            visibility = View.GONE
        }
        secondCallText = TextView(this).apply {
            textSize = 15f; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        secondCallBar.addView(secondCallText)
        secondCallBar.addView(TextView(this).apply {
            text = "Swap"; textSize = 15f
            setTextColor(Color.parseColor("#3B82F6"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            foreground = ripple()
            setOnClickListener { swapCalls() }
        })
        secondCallBar.addView(TextView(this).apply {
            text = "Merge"; textSize = 15f
            setTextColor(Color.parseColor("#3B82F6"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            foreground = ripple()
            setOnClickListener { mergeCalls() }
        })
        root.addView(secondCallBar)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        })

        dtmfText = TextView(this).apply {
            textSize = 24f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            minHeight = dp(36)
            visibility = View.GONE
        }
        root.addView(dtmfText)

        controlsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }

        val row1 = controlRow()
        muteBtn = controlButton("Mute") {
            val svc = MyInCallService.instance ?: return@controlButton
            val muted = svc.callAudioState?.isMuted ?: false
            svc.setMuted(!muted)
            updateControls()
        }
        val keypadBtn = controlButton("Keypad") { toggleKeypad() }
        speakerBtn = controlButton("Speaker") {
            val svc = MyInCallService.instance ?: return@controlButton
            val route = svc.callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
            if (route == CallAudioState.ROUTE_SPEAKER)
                svc.setAudioRoute(CallAudioState.ROUTE_EARPIECE)
            else svc.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
            updateControls()
        }
        row1.addView(muteBtn)
        row1.addView(keypadBtn)
        row1.addView(speakerBtn)
        controlsBox.addView(row1)

        val row2 = controlRow()
        val addBtn = controlButton("Add call") {
            val call = MyInCallService.currentCall
            if (call != null && call.details.state == Call.STATE_ACTIVE) {
                try { call.hold() } catch (e: Exception) {}
            }
            startActivity(
                android.content.Intent(this, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        holdBtn = controlButton("Hold") {
            val call = MyInCallService.currentCall ?: return@controlButton
            try {
                if (call.details.state == Call.STATE_HOLDING) call.unhold()
                else call.hold()
            } catch (e: Exception) {
                Toast.makeText(this, "Hold is not available", Toast.LENGTH_SHORT).show()
            }
            updateControls()
        }
        videoBtn = controlButton("Video") {
            val call = MyInCallService.currentCall ?: return@controlButton
            val caps = call.details.callCapabilities
            val supported =
                caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL != 0 &&
                caps and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_BIDIRECTIONAL != 0
            val videoCall = call.videoCall
            if (supported && videoCall != null) {
                videoCall.sendSessionModifyRequest(
                    VideoProfile(VideoProfile.STATE_BIDIRECTIONAL)
                )
                Toast.makeText(this, "Video call requested", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(
                    this,
                    "Video calling is not supported for this call",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        row2.addView(addBtn)
        row2.addView(holdBtn)
        row2.addView(videoBtn)
        controlsBox.addView(row2)
        root.addView(controlsBox)

        keypadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            visibility = View.GONE
        }
        val dtmfKeys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
        for (chunk in dtmfKeys.chunked(3)) {
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for (k in chunk) {
                r.addView(TextView(this).apply {
                    text = k; textSize = 28f; setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(12))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    foreground = ripple()
                    setOnClickListener {
                        val call = MyInCallService.currentCall ?: return@setOnClickListener
                        dtmfText.append(k)
                        try {
                            call.playDtmfTone(k[0])
                            handler.postDelayed({
                                try { call.stopDtmfTone() } catch (e: Exception) {}
                            }, 160)
                        } catch (e: Exception) {}
                    }
                })
            }
            keypadBox.addView(r)
        }
        keypadBox.addView(TextView(this).apply {
            text = "Hide keypad"; textSize = 16f
            setTextColor(Color.parseColor("#3B82F6"))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
            foreground = ripple()
            setOnClickListener { toggleKeypad() }
        })
        root.addView(keypadBox)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(28), 0, 0)
        }
        declineBtn = roundButton("#EF4444", 135f) {
            val call = MyInCallService.currentCall
            if (call?.details?.state == Call.STATE_RINGING) call.reject(false, null)
            else call?.disconnect()
        }
        answerBtn = roundButton("#22C55E", 0f) {
            val call = MyInCallService.currentCall ?: return@roundButton
            val videoState = call.details.videoState
            if (VideoProfile.isVideo(videoState)) call.answer(videoState)
            else call.answer(VideoProfile.STATE_AUDIO_ONLY)
        }
        bottomRow.addView(declineBtn)
        bottomRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), 1)
        })
        bottomRow.addView(answerBtn)
        root.addView(bottomRow)

        setContentView(root)

        val call = MyInCallService.currentCall
        if (call == null) {
            finish()
            return
        }
        call.registerCallback(callCallback)
        refreshCallInfo()
        updateUi(call, call.details.state)
        handler.post(timerRunnable)
    }

    private fun controlRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(10))
        }
    }

    private fun controlButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label; textSize = 15f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#232823")); cornerRadius = dp(18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(58), 1f).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
            foreground = ripple()
            setOnClickListener { onClick() }
        }
    }

    private fun setControlActive(btn: TextView, active: Boolean) {
        btn.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (active) "#2563EB" else "#232823"))
            cornerRadius = dp(18).toFloat()
        }
    }

    private fun roundButton(color: String, rotate: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = "📞"; textSize = 28f; gravity = Gravity.CENTER
            rotation = rotate
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color)); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
            setOnClickListener { onClick() }
        }
    }

    private fun toggleKeypad() {
        keypadOpen = !keypadOpen
        controlsBox.visibility = if (keypadOpen) View.GONE else View.VISIBLE
        keypadBox.visibility = if (keypadOpen) View.VISIBLE else View.GONE
        dtmfText.visibility = if (keypadOpen) View.VISIBLE else View.GONE
    }

    private fun otherCall(): Call? {
        val current = MyInCallService.currentCall
        return MyInCallService.calls.firstOrNull { it != current }
    }

    private fun swapCalls() {
        val current = MyInCallService.currentCall ?: return
        val other = otherCall() ?: return
        try {
            if (current.details.state == Call.STATE_ACTIVE) current.hold()
            if (other.details.state == Call.STATE_HOLDING) other.unhold()
            MyInCallService.currentCall = other
            startTime = 0L
            refreshCallInfo()
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to swap calls", Toast.LENGTH_SHORT).show()
        }
    }

    private fun mergeCalls() {
        val current = MyInCallService.currentCall ?: return
        val other = otherCall() ?: return
        try {
            current.conference(other)
            Toast.makeText(this, "Merging calls", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Merge is not available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshCallInfo() {
        val call = MyInCallService.currentCall ?: return
        val number = call.details.handle?.schemeSpecificPart ?: "Unknown"
        val name = lookupName(number)
        nameText.text = name ?: number
        numberText.text = if (name != null) number else ""
        avatarText.text = (name ?: number).firstOrNull()?.uppercase() ?: "?"

        val other = otherCall()
        if (other != null) {
            val otherNumber = other.details.handle?.schemeSpecificPart ?: "Unknown"
            val otherName = lookupName(otherNumber) ?: otherNumber
            val state = if (other.details.state == Call.STATE_HOLDING) "On hold" else "Other call"
            secondCallText.text = "$otherName\n$state"
            secondCallBar.visibility = View.VISIBLE
        } else {
            secondCallBar.visibility = View.GONE
        }
    }

    private fun updateControls() {
        if (!::muteBtn.isInitialized) return
        val svc = MyInCallService.instance
        val call = MyInCallService.currentCall
        setControlActive(muteBtn, svc?.callAudioState?.isMuted == true)
        setControlActive(
            speakerBtn,
            svc?.callAudioState?.route == CallAudioState.ROUTE_SPEAKER
        )
        val holding = call?.details?.state == Call.STATE_HOLDING
        holdBtn.text = if (holding) "Resume" else "Hold"
        setControlActive(holdBtn, holding)
        val video = call != null && VideoProfile.isVideo(call.details.videoState)
        setControlActive(videoBtn, video)
    }

    private fun lookupName(number: String): String? {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            val cursor = contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )
            val name = if (cursor != null && cursor.moveToFirst()) cursor.getString(0) else null
            cursor?.close()
            name
        } catch (e: Exception) { null }
    }

    private fun updateUi(call: Call, state: Int) {
        when (state) {
            Call.STATE_RINGING -> {
                statusText.text =
                    if (VideoProfile.isVideo(call.details.videoState))
                        "Incoming video call"
                    else "Incoming call"
                answerBtn.visibility = View.VISIBLE
                controlsBox.visibility = View.GONE
            }
            Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                statusText.text = "Calling"
                answerBtn.visibility = View.GONE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
            }
            Call.STATE_ACTIVE -> {
                answerBtn.visibility = View.GONE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
                if (startTime == 0L) startTime = System.currentTimeMillis()
            }
            Call.STATE_HOLDING -> {
                statusText.text = "On hold"
                answerBtn.visibility = View.GONE
            }
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> {
                if (MyInCallService.calls.size <= 1) finish()
            }
        }
        updateControls()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timerRunnable)
        MyInCallService.currentCall?.unregisterCallback(callCallback)
    }
}
