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
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class InCallActivity : AppCompatActivity() {

    private lateinit var nameText: TextView
    private lateinit var numberText: TextView
    private lateinit var statusText: TextView
    private lateinit var avatarText: TextView
    private lateinit var answerBtn: TextView
    private lateinit var declineBtn: TextView
    private lateinit var muteBtn: TextView
    private lateinit var speakerBtn: TextView
    private var startTime = 0L
    private val handler = Handler(Looper.getMainLooper())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (startTime > 0) {
                val sec = (System.currentTimeMillis() - startTime) / 1000
                statusText.text = String.format("%02d:%02d", sec / 60, sec % 60)
                handler.postDelayed(this, 1000)
            }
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
        window.statusBarColor = Color.parseColor("#101410")
        window.navigationBarColor = Color.parseColor("#101410")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#1E2A1E"), Color.parseColor("#101410"))
            )
            setPadding(dp(24), dp(70), dp(24), dp(40))
        }

        avatarText = TextView(this).apply {
            textSize = 44f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB")); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(110), dp(110))
        }
        root.addView(avatarText)

        nameText = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, 0)
        }
        root.addView(nameText)

        numberText = TextView(this).apply {
            textSize = 17f; setTextColor(Color.parseColor("#B9BEB9")); gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(numberText)

        statusText = TextView(this).apply {
            textSize = 16f; setTextColor(Color.parseColor("#9AA09A")); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(statusText)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        })

        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(36))
        }
        muteBtn = smallButton("🔇\nMute") {
            val svc = MyInCallService.instance ?: return@smallButton
            val muted = svc.callAudioState?.isMuted ?: false
            svc.setMuted(!muted)
            muteBtn.alpha = if (!muted) 0.5f else 1f
        }
        speakerBtn = smallButton("🔊\nSpeaker") {
            val svc = MyInCallService.instance ?: return@smallButton
            val route = svc.callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
            if (route == CallAudioState.ROUTE_SPEAKER)
                svc.setAudioRoute(CallAudioState.ROUTE_EARPIECE)
            else svc.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
            speakerBtn.alpha = if (route != CallAudioState.ROUTE_SPEAKER) 0.5f else 1f
        }
        midRow.addView(muteBtn)
        midRow.addView(speakerBtn)
        root.addView(midRow)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        declineBtn = roundButton("📞", "#EF4444", 180f) {
            val call = MyInCallService.currentCall
            if (call?.details?.state == Call.STATE_RINGING) call.reject(false, null)
            else call?.disconnect()
        }
        answerBtn = roundButton("📞", "#22C55E", 0f) {
            MyInCallService.currentCall?.answer(0)
        }
        bottomRow.addView(declineBtn)
        bottomRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(70), 1)
        })
        bottomRow.addView(answerBtn)
        root.addView(bottomRow)

        setContentView(root)

        val call = MyInCallService.currentCall
        if (call == null) {
            finish()
            return
        }
        val number = call.details.handle?.schemeSpecificPart ?: "Unknown"
        val name = lookupName(number)
        nameText.text = name ?: number
        numberText.text = if (name != null) number else ""
        avatarText.text = (name ?: number).firstOrNull()?.uppercase() ?: "?"
        call.registerCallback(callCallback)
        updateUi(call, call.details.state)
    }

    private fun smallButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E")); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply {
                setMargins(dp(18), 0, dp(18), 0)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun roundButton(icon: String, color: String, rotate: Float, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = icon; textSize = 32f; gravity = Gravity.CENTER
            rotation = rotate
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color)); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76))
            setOnClickListener { onClick() }
        }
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
                statusText.text = "Incoming call"
                answerBtn.visibility = View.VISIBLE
            }
            Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                statusText.text = "Calling..."
                answerBtn.visibility = View.GONE
            }
            Call.STATE_ACTIVE -> {
                answerBtn.visibility = View.GONE
                if (startTime == 0L) {
                    startTime = System.currentTimeMillis()
                    handler.post(timerRunnable)
                }
            }
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timerRunnable)
        MyInCallService.currentCall?.unregisterCallback(callCallback)
    }
}
