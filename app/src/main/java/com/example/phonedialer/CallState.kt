package com.example.phonedialer

import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.InCallService
import android.telecom.VideoProfile

object CallState {

    var call: Call? = null
        private set

    var service: MyInCallService? = null

    var videoRequestPending: Boolean = false
        private set

    var videoState: Int = VideoProfile.STATE_AUDIO_ONLY
        private set

    var videoWaiting: Boolean = false
        private set

    var peerWidth: Int = 0
        private set

    var peerHeight: Int = 0
        private set

    var lastNumber: String = ""
        private set

    private val listeners = mutableSetOf<() -> Unit>()
    private val handler = Handler(Looper.getMainLooper())

    private val waitingTimeout = Runnable {
        if (videoWaiting) {
            videoWaiting = false
            notifyChanged()
        }
    }

    private val videoCallback =
        object : InCallService.VideoCall.Callback() {

            override fun onSessionModifyRequestReceived(
                videoProfile: VideoProfile
            ) {
                val requested = videoProfile.videoState
                if (VideoProfile.isVideo(requested) &&
                    !VideoProfile.isVideo(videoState)
                ) {
                    videoRequestPending = true
                } else {
                    try {
                        call?.videoCall?.sendSessionModifyResponse(
                            VideoProfile(requested)
                        )
                    } catch (e: Exception) {
                    }
                }
                notifyChanged()
            }

            override fun onSessionModifyResponseReceived(
                status: Int,
                requestProfile: VideoProfile?,
                responseProfile: VideoProfile?
            ) {
                stopWaiting()
                if (responseProfile != null) {
                    videoState = responseProfile.videoState
                }
                notifyChanged()
            }

            override fun onCallSessionEvent(event: Int) {
            }

            override fun onPeerDimensionsChanged(
                width: Int,
                height: Int
            ) {
                peerWidth = width
                peerHeight = height
                notifyChanged()
            }

            override fun onVideoQualityChanged(
                videoQuality: Int
            ) {
            }

            override fun onCallDataUsageChanged(
                dataUsage: Long
            ) {
            }

            override fun onCameraCapabilitiesChanged(
                cameraCapabilities: VideoProfile.CameraCapabilities
            ) {
            }
        }

    private val callCallback = object : Call.Callback() {
        override fun onDetailsChanged(
            call: Call,
            details: Call.Details
        ) {
            val state = details.videoState
            if (state != videoState) {
                videoState = state
                if (VideoProfile.isVideo(state)) {
                    videoRequestPending = false
                    stopWaiting()
                }
                notifyChanged()
            }
        }
    }

    private fun stopWaiting() {
        videoWaiting = false
        handler.removeCallbacks(waitingTimeout)
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun setCall(newCall: Call?) {
        call = newCall
        videoRequestPending = false
        stopWaiting()
        peerWidth = 0
        peerHeight = 0
        videoState = try {
            newCall?.details?.videoState
                ?: VideoProfile.STATE_AUDIO_ONLY
        } catch (e: Exception) {
            VideoProfile.STATE_AUDIO_ONLY
        }
        if (newCall != null) {
            try {
                val num = newCall.details?.handle
                    ?.schemeSpecificPart ?: ""
                if (num.isNotBlank()) lastNumber = num
            } catch (e: Exception) {
            }
        }
        try {
            newCall?.videoCall?.registerCallback(videoCallback)
        } catch (e: Exception) {
        }
        try {
            newCall?.registerCallback(callCallback)
        } catch (e: Exception) {
        }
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

    fun requestVideo() {
        try {
            videoWaiting = true
            notifyChanged()
            handler.removeCallbacks(waitingTimeout)
            handler.postDelayed(waitingTimeout, 30000)
            call?.videoCall?.sendSessionModifyRequest(
                VideoProfile(VideoProfile.STATE_BIDIRECTIONAL)
            )
        } catch (e: Exception) {
            stopWaiting()
            notifyChanged()
        }
    }

    fun acceptVideo() {
        try {
            videoRequestPending = false
            videoState = VideoProfile.STATE_BIDIRECTIONAL
            call?.videoCall?.sendSessionModifyResponse(
                VideoProfile(VideoProfile.STATE_BIDIRECTIONAL)
            )
        } catch (e: Exception) {
        }
        notifyChanged()
    }

    fun rejectVideo() {
        try {
            videoRequestPending = false
            call?.videoCall?.sendSessionModifyResponse(
                VideoProfile(VideoProfile.STATE_AUDIO_ONLY)
            )
        } catch (e: Exception) {
        }
        notifyChanged()
    }

    fun stopVideo() {
        try {
            videoState = VideoProfile.STATE_AUDIO_ONLY
            stopWaiting()
            call?.videoCall?.sendSessionModifyRequest(
                VideoProfile(VideoProfile.STATE_AUDIO_ONLY)
            )
        } catch (e: Exception) {
        }
        notifyChanged()
    }

    fun isVideoActive(): Boolean {
        return VideoProfile.isVideo(videoState)
    }

    fun state(): Int {
        return call?.state ?: Call.STATE_DISCONNECTED
    }

    fun number(): String {
        val current = try {
            call?.details?.handle?.schemeSpecificPart ?: ""
        } catch (e: Exception) {
            ""
        }
        if (current.isNotBlank()) {
            lastNumber = current
            return current
        }
        return lastNumber
    }

    fun isIncoming(): Boolean {
        return try {
            call?.details?.callDirection ==
                Call.Details.DIRECTION_INCOMING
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
