package com.example.phonedialer

import android.telecom.Call

object CallState {

    var call: Call? = null
        private set

    var service: MyInCallService? = null

    private val listeners = mutableSetOf<() -> Unit>()

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun setCall(newCall: Call?) {
        call = newCall
        notifyChanged()
    }

    fun notifyChanged() {
        val snapshot = listeners.toList()
        for (listener in snapshot) {
            try {
                listener()
            } catch (e: Exception) {
            }
        }
    }

    fun state(): Int {
        return call?.state ?: Call.STATE_DISCONNECTED
    }

    fun number(): String {
        return try {
            call?.details?.handle?.schemeSpecificPart ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    fun isIncoming(): Boolean {
        return try {
            call?.details?.callDirection == Call.Details.DIRECTION_INCOMING
        } catch (e: Exception) {
            false
        }
    }

    fun connectTime(): Long {
        return try {
            call?.details?.connectTimeMillis ?: 0L
        } catch (e: Exception) {
            0L
        }
    }
}
