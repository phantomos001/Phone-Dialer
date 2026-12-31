package com.example.phonedialer

import android.content.Intent
import android.telecom.Call
import android.telecom.InCallService

class MyInCallService : InCallService() {

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        instance = this
        if (!calls.contains(call)) calls.add(call)
        currentCall = call
        val intent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        calls.remove(call)
        if (currentCall == call) {
            currentCall = calls.firstOrNull {
                it.details.state == Call.STATE_ACTIVE ||
                it.details.state == Call.STATE_RINGING ||
                it.details.state == Call.STATE_DIALING ||
                it.details.state == Call.STATE_HOLDING
            } ?: calls.firstOrNull()
        }
    }

    companion object {
        var currentCall: Call? = null
        var instance: MyInCallService? = null
        val calls = mutableListOf<Call>()
    }
}
