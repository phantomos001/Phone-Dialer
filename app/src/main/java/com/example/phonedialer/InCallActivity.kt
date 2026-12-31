package com.example.phonedialer

import android.os.Bundle
import android.telecom.Call
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class InCallActivity : AppCompatActivity() {

    private lateinit var callerText: TextView
    private lateinit var answerBtn: Button
    private lateinit var declineBtn: Button

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            runOnUiThread { updateUi(call, state) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val ctx = this@InCallActivity

        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        callerText = TextView(ctx).apply {
            textSize = 26f
            text = "Incoming Call"
        }
        layout.addView(callerText)

        answerBtn = Button(ctx).apply {
            text = "ANSWER"
            setOnClickListener {
                MyInCallService.currentCall?.answer(0)
            }
        }
        layout.addView(answerBtn)

        declineBtn = Button(ctx).apply {
            text = "DECLINE / HANGUP"
            setOnClickListener {
                MyInCallService.currentCall?.disconnect()
                finish()
            }
        }
        layout.addView(declineBtn)

        setContentView(layout)

        val call = MyInCallService.currentCall
        if (call == null) {
            finish()
            return
        }

        val number = call.details.handle?.schemeSpecificPart ?: "Unknown"
        callerText.text = "Call: $number"
        call.registerCallback(callCallback)
        updateUi(call, call.details.state)
    }

    private fun updateUi(call: Call, state: Int) {
        when (state) {
            Call.STATE_RINGING -> {
                callerText.text = "Incoming: ${call.details.handle?.schemeSpecificPart ?: "Unknown"}"
                answerBtn.isEnabled = true
                answerBtn.text = "ANSWER"
                declineBtn.text = "DECLINE"
            }
            Call.STATE_ACTIVE -> {
                callerText.text = "On Call: ${call.details.handle?.schemeSpecificPart ?: "Unknown"}"
                answerBtn.isEnabled = false
                declineBtn.text = "HANGUP"
            }
            Call.STATE_DISCONNECTED -> finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        MyInCallService.currentCall?.unregisterCallback(callCallback)
    }
}
