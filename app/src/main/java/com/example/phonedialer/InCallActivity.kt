package com.example.phonedialer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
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
    private lateinit var switchBtn: TextView
    private lateinit var bluetoothBtn: TextView
    private lateinit var controlsBox: LinearLayout
    private lateinit var keypadBox: LinearLayout
    private lateinit var dtmfText: TextView
    private lateinit var secondCallBar: LinearLayout
    private lateinit var secondCallText: TextView
    private lateinit var remoteSurface: SurfaceView
    private lateinit var localSurface: SurfaceView
    private lateinit var localFrame: FrameLayout
    private lateinit var bottomRow: LinearLayout

    private var startTime = 0L
    private var keypadOpen = false
    private var useFrontCamera = true
    private var attachedVideoCall: InCallService.VideoCall? = null
    private var ringtone: Ringtone? = null
    private var ringing = false
    private var ringbackPlaying = false
    private var toneGenerator: ToneGenerator? = null
    private val handler = Handler(Looper.getMainLooper())
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun ripple(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return ContextCompat.getDrawable(this, tv.resourceId)
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun tones(): ToneGenerator? {
        if (toneGenerator == null) {
            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 80)
            } catch (e: Exception) {}
        }
        return toneGenerator
    }

    private fun startRingback() {
        if (ringbackPlaying) return
        ringbackPlaying = true
        try {
            tones()?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 30000)
        } catch (e: Exception) {}
    }

    private fun stopRingback() {
        if (!ringbackPlaying) return
        ringbackPlaying = false
        try { toneGenerator?.stopTone() } catch (e: Exception) {}
    }

    private fun playKeyTone(key: Char) {
        val tone = when (key) {
            '1' -> ToneGenerator.TONE_DTMF_1
            '2' -> ToneGenerator.TONE_DTMF_2
            '3' -> ToneGenerator.TONE_DTMF_3
            '4' -> ToneGenerator.TONE_DTMF_4
            '5' -> ToneGenerator.TONE_DTMF_5
            '6' -> ToneGenerator.TONE_DTMF_6
            '7' -> ToneGenerator.TONE_DTMF_7
            '8' -> ToneGenerator.TONE_DTMF_8
            '9' -> ToneGenerator.TONE_DTMF_9
            '0' -> ToneGenerator.TONE_DTMF_0
            '*' -> ToneGenerator.TONE_DTMF_S
            '#' -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        try { tones()?.startTone(tone, 150) } catch (e: Exception) {}
    }

    private fun startRinging() {
        if (ringing) return
        ringing = true
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(this, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone?.isLooping = true
            }
            ringtone?.play()
        } catch (e: Exception) {}
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 600, 400, 600, 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION") v.vibrate(pattern, 0)
            }
        } catch (e: Exception) {}
        pulseAvatar()
    }

    private fun stopRinging() {
        if (!ringing) return
        ringing = false
        try { ringtone?.stop() } catch (e: Exception) {}
        ringtone = null
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.cancel()
        } catch (e: Exception) {}
        if (::avatarText.isInitialized) {
            avatarText.animate().cancel()
            avatarText.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }
    }

    private fun pulseAvatar() {
        if (!ringing || !::avatarText.isInitialized) return
        avatarText.animate()
            .scaleX(1.06f).scaleY(1.06f)
            .setDuration(650)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!ringing) return@withEndAction
                avatarText.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(650)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { pulseAvatar() }
                    .start()
            }
            .start()
    }

    private fun pressEffect(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(170)
                        .setInterpolator(DecelerateInterpolator()).start()
            }
            false
        }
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
            attachVideoCall()
            refreshCallInfo()
            updateControls()
            handler.postDelayed(this, 700)
        }
    }

    private val callCallback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            runOnUiThread { updateUi(call, state) }
        }

        override fun onDetailsChanged(call: Call, details: Call.Details) {
            runOnUiThread {
                attachVideoCall()
                updateVideoVisibility()
                updateControls()
            }
        }
    }

    private val videoCallback = object : InCallService.VideoCall.Callback() {
        override fun onSessionModifyRequestReceived(videoProfile: VideoProfile) {
            runOnUiThread {
                val vc = MyInCallService.currentCall?.videoCall ?: return@runOnUiThread
                if (hasCameraPermission()) {
                    vc.sendSessionModifyResponse(videoProfile)
                } else {
                    vc.sendSessionModifyResponse(
                        VideoProfile(VideoProfile.STATE_AUDIO_ONLY)
                    )
                }
                attachVideoCall()
                updateVideoVisibility()
            }
        }

        override fun onSessionModifyResponseReceived(
            status: Int,
            requestedProfile: VideoProfile?,
            responseProfile: VideoProfile?
        ) {
            runOnUiThread {
                attachVideoCall()
                updateVideoVisibility()
                updateControls()
            }
        }

        override fun onCallSessionEvent(event: Int) {
            runOnUiThread { attachVideoCall() }
        }

        override fun onPeerDimensionsChanged(width: Int, height: Int) {}

        override fun onVideoQualityChanged(videoQuality: Int) {}

        override fun onCallDataUsageChanged(dataUsage: Long) {}

        override fun onCameraCapabilitiesChanged(
            cameraCapabilities: VideoProfile.CameraCapabilities?
        ) {}
    }

    private fun cameraId(front: Boolean): String? {
        return try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            val wanted = if (front) CameraCharacteristics.LENS_FACING_FRONT
            else CameraCharacteristics.LENS_FACING_BACK
            cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == wanted
            } ?: cm.cameraIdList.firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    private fun attachVideoCall() {
        val call = MyInCallService.currentCall ?: return
        val vc = call.videoCall ?: return
        if (attachedVideoCall != vc) {
            attachedVideoCall = vc
            try { vc.registerCallback(videoCallback) } catch (e: Exception) {}
            try { vc.setCamera(cameraId(useFrontCamera)) } catch (e: Exception) {}
            try {
                vc.setDeviceOrientation(
                    @Suppress("DEPRECATION") windowManager.defaultDisplay.rotation
                )
            } catch (e: Exception) {}
        }
        try {
            if (localSurface.holder.surface.isValid)
                vc.setPreviewSurface(localSurface.holder.surface)
        } catch (e: Exception) {}
        try {
            if (remoteSurface.holder.surface.isValid)
                vc.setDisplaySurface(remoteSurface.holder.surface)
        } catch (e: Exception) {}
        updateVideoVisibility()
    }

    private fun updateVideoVisibility() {
        if (!::remoteSurface.isInitialized) return
        val call = MyInCallService.currentCall
        val video = call != null && VideoProfile.isVideo(call.details.videoState)
        remoteSurface.visibility = if (video) View.VISIBLE else View.GONE
        localFrame.visibility = if (video) View.VISIBLE else View.GONE
        avatarText.visibility = if (video) View.GONE else View.VISIBLE
        numberText.visibility = if (video) View.GONE else View.VISIBLE
        nameText.visibility = View.VISIBLE
        nameText.textSize = if (video) 20f else 30f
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

        if (!hasCameraPermission()) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), 300
            )
        }

        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#161B18"),
                    Color.parseColor("#0A0C0B"),
                    Color.BLACK
                )
            )
        }

        remoteSurface = SurfaceView(this).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            visibility = View.GONE
        }
        remoteSurface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { attachVideoCall() }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {
                attachVideoCall()
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                try {
                    MyInCallService.currentCall?.videoCall?.setDisplaySurface(null)
                } catch (e: Exception) {}
            }
        })
        frame.addView(remoteSurface)

        localFrame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            setPadding(dp(2), dp(2), dp(2), dp(2))
            layoutParams = FrameLayout.LayoutParams(dp(108), dp(148)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(52)
                rightMargin = dp(16)
            }
            visibility = View.GONE
            elevation = dp(8).toFloat()
        }
        localSurface = SurfaceView(this).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        localSurface.setZOrderMediaOverlay(true)
        localSurface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { attachVideoCall() }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {
                attachVideoCall()
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                try {
                    MyInCallService.currentCall?.videoCall?.setPreviewSurface(null)
                } catch (e: Exception) {}
            }
        })
        localFrame.addView(localSurface)
        frame.addView(localFrame)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(56), dp(20), dp(28))
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        avatarText = TextView(this).apply {
            textSize = 36f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#202622"))
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#3A443E"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
        }
        root.addView(avatarText)

        nameText = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setShadowLayer(6f, 0f, 2f, Color.parseColor("#99000000"))
            setPadding(0, dp(20), 0, 0)
        }
        root.addView(nameText)

        numberText = TextView(this).apply {
            textSize = 15f; setTextColor(Color.parseColor("#9AA39D"))
            gravity = Gravity.CENTER
            letterSpacing = 0.04f
            setPadding(0, dp(4), 0, 0)
        }
        root.addView(numberText)

        statusText = TextView(this).apply {
            textSize = 13f; setTextColor(Color.parseColor("#C9D1CB"))
            gravity = Gravity.CENTER
            letterSpacing = 0.14f
            setShadowLayer(6f, 0f, 2f, Color.parseColor("#99000000"))
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(statusText)

        secondCallBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6171C19"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#2A322D"))
            }
            setPadding(dp(18), dp(12), dp(10), dp(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(24)
            }
            visibility = View.GONE
        }
        secondCallText = TextView(this).apply {
            textSize = 15f; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        secondCallBar.addView(secondCallText)
        secondCallBar.addView(TextView(this).apply {
            text = "Swap"; textSize = 14f
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            foreground = ripple()
            setOnClickListener { swapCalls() }
        })
        secondCallBar.addView(TextView(this).apply {
            text = "Merge"; textSize = 14f
            setTextColor(Color.parseColor("#8AB4F8"))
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
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.12f
            minHeight = dp(36)
            visibility = View.GONE
        }
        root.addView(dtmfText)
                controlsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D9121513"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#2C332F"))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            elevation = dp(10).toFloat()
        }

        val row1 = controlRow()
        muteBtn = controlButton("Mute") {
            val svc = MyInCallService.instance ?: return@controlButton
            val muted = svc.callAudioState?.isMuted ?: false
            svc.setMuted(!muted)
            updateControls()
        }
        videoBtn = controlButton("Video") {
            val call = MyInCallService.currentCall ?: return@controlButton
            if (!hasCameraPermission()) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.CAMERA), 300
                )
                Toast.makeText(
                    this, "Camera permission is required for video",
                    Toast.LENGTH_SHORT
                ).show()
                return@controlButton
            }
            val videoCall = call.videoCall
            if (videoCall == null) {
                Toast.makeText(
                    this,
                    "Video calling is not supported for this call",
                    Toast.LENGTH_SHORT
                ).show()
                return@controlButton
            }
            attachVideoCall()
            if (VideoProfile.isVideo(call.details.videoState)) {
                videoCall.sendSessionModifyRequest(
                    VideoProfile(VideoProfile.STATE_AUDIO_ONLY)
                )
            } else {
                videoCall.sendSessionModifyRequest(
                    VideoProfile(VideoProfile.STATE_BIDIRECTIONAL)
                )
                Toast.makeText(this, "Video call requested", Toast.LENGTH_SHORT).show()
            }
        }
        speakerBtn = controlButton("Speaker") {
            val svc = MyInCallService.instance ?: return@controlButton
            val route = svc.callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
            if (route == CallAudioState.ROUTE_SPEAKER)
                svc.setAudioRoute(CallAudioState.ROUTE_EARPIECE)
            else svc.setAudioRoute(CallAudioState.ROUTE_SPEAKER)
            updateControls()
        }
        val keypadBtn = controlButton("Keypad") { toggleKeypad() }
        row1.addView(muteBtn)
        row1.addView(videoBtn)
        row1.addView(speakerBtn)
        row1.addView(keypadBtn)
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
        switchBtn = controlButton("Switch") {
            useFrontCamera = !useFrontCamera
            val vc = MyInCallService.currentCall?.videoCall
            if (vc == null) {
                Toast.makeText(
                    this, "Switch camera is available on video calls",
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                try { vc.setCamera(cameraId(useFrontCamera)) } catch (e: Exception) {}
                attachVideoCall()
            }
            updateControls()
        }
        bluetoothBtn = controlButton("Bluetooth") {
            val svc = MyInCallService.instance ?: return@controlButton
            val state = svc.callAudioState
            val supported = state?.supportedRouteMask ?: 0
            if (supported and CallAudioState.ROUTE_BLUETOOTH == 0) {
                Toast.makeText(
                    this, "No Bluetooth device connected", Toast.LENGTH_SHORT
                ).show()
            } else if (state?.route == CallAudioState.ROUTE_BLUETOOTH) {
                svc.setAudioRoute(CallAudioState.ROUTE_EARPIECE)
            } else {
                svc.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH)
            }
            updateControls()
        }
        row2.addView(addBtn)
        row2.addView(holdBtn)
        row2.addView(switchBtn)
        row2.addView(bluetoothBtn)
        controlsBox.addView(row2)
        root.addView(controlsBox)

        keypadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D9121513"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#2C332F"))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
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
                val key = TextView(this).apply {
                    text = k; textSize = 27f; setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(12), 0, dp(12))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    foreground = ripple()
                    setOnClickListener {
                        val call = MyInCallService.currentCall ?: return@setOnClickListener
                        dtmfText.append(k)
                        playKeyTone(k[0])
                        try {
                            call.playDtmfTone(k[0])
                            handler.postDelayed({
                                try { call.stopDtmfTone() } catch (e: Exception) {}
                            }, 160)
                        } catch (e: Exception) {}
                    }
                }
                pressEffect(key)
                r.addView(key)
            }
            keypadBox.addView(r)
        }
        keypadBox.addView(TextView(this).apply {
            text = "Hide keypad"; textSize = 15f
            setTextColor(Color.parseColor("#8AB4F8"))
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(4))
            foreground = ripple()
            setOnClickListener { toggleKeypad() }
        })
        root.addView(keypadBox)

        bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        }
        declineBtn = roundButton("#E5484D", 135f) {
            stopRinging()
            stopRingback()
            val call = MyInCallService.currentCall
            if (call?.details?.state == Call.STATE_RINGING) call.reject(false, null)
            else call?.disconnect()
        }
        answerBtn = roundButton("#30A46C", 0f) {
            stopRinging()
            val call = MyInCallService.currentCall ?: return@roundButton
            val videoState = call.details.videoState
            if (VideoProfile.isVideo(videoState) && hasCameraPermission())
                call.answer(videoState)
            else if (VideoProfile.isVideo(videoState)) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.CAMERA), 300
                )
                call.answer(VideoProfile.STATE_AUDIO_ONLY)
            } else call.answer(VideoProfile.STATE_AUDIO_ONLY)
        }
        bottomRow.addView(declineBtn)
        bottomRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(80), 1)
        })
        bottomRow.addView(answerBtn)
        root.addView(bottomRow)

        frame.addView(root)
        setContentView(frame)

        val introViews = listOf(
            avatarText, nameText, numberText, statusText, controlsBox, bottomRow
        )
        introViews.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(18).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 55L)
                .setDuration(420)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }

        val call = MyInCallService.currentCall
        if (call == null) {
            finish()
            return
        }
        call.registerCallback(callCallback)
        refreshCallInfo()
        updateUi(call, call.details.state)
        attachVideoCall()
        handler.post(timerRunnable)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 300) attachVideoCall()
    }
        private fun controlRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        }
    }

    private fun controlButton(label: String, onClick: () -> Unit): TextView {
        val btn = TextView(this).apply {
            text = label; textSize = 12.5f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#232925"))
                cornerRadius = dp(27).toFloat()
                setStroke(dp(1), Color.parseColor("#333B36"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
            foreground = ripple()
            setOnClickListener { onClick() }
        }
        pressEffect(btn)
        return btn
    }

    private fun setControlActive(btn: TextView, active: Boolean) {
        btn.setTextColor(if (active) Color.BLACK else Color.WHITE)
        btn.background = GradientDrawable().apply {
            setColor(
                Color.parseColor(if (active) "#F2F4F3" else "#232925")
            )
            cornerRadius = dp(27).toFloat()
            setStroke(
                dp(1),
                Color.parseColor(if (active) "#F2F4F3" else "#333B36")
            )
        }
    }

    private fun roundButton(color: String, rotate: Float, onClick: () -> Unit): TextView {
        val btn = TextView(this).apply {
            text = "☎"; textSize = 31f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            rotation = rotate
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color)); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76))
            elevation = dp(8).toFloat()
            setOnClickListener { onClick() }
        }
        pressEffect(btn)
        return btn
    }

    private fun toggleKeypad() {
        keypadOpen = !keypadOpen
        val showing = if (keypadOpen) keypadBox else controlsBox
        val hiding = if (keypadOpen) controlsBox else keypadBox
        hiding.visibility = View.GONE
        showing.alpha = 0f
        showing.translationY = dp(14).toFloat()
        showing.visibility = View.VISIBLE
        showing.animate().alpha(1f).translationY(0f)
            .setDuration(300)
            .setInterpolator(DecelerateInterpolator())
            .start()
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
            attachedVideoCall = null
            startTime = 0L
            refreshCallInfo()
            attachVideoCall()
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
        updateVideoVisibility()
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
        setControlActive(
            bluetoothBtn,
            svc?.callAudioState?.route == CallAudioState.ROUTE_BLUETOOTH
        )
        val holding = call?.details?.state == Call.STATE_HOLDING
        holdBtn.text = if (holding) "Resume" else "Hold"
        setControlActive(holdBtn, holding)
        val video = call != null && VideoProfile.isVideo(call.details.videoState)
        setControlActive(videoBtn, video)
        setControlActive(switchBtn, !useFrontCamera)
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

    private fun setStatus(text: String) {
        if (statusText.text.toString() == text) return
        statusText.animate().alpha(0f).setDuration(120).withEndAction {
            statusText.text = text
            statusText.animate().alpha(1f).setDuration(220).start()
        }.start()
    }

    private fun updateUi(call: Call, state: Int) {
        when (state) {
            Call.STATE_RINGING -> {
                stopRingback()
                setStatus(
                    if (VideoProfile.isVideo(call.details.videoState))
                        "INCOMING VIDEO CALL"
                    else "INCOMING CALL"
                )
                bottomRow.visibility = View.VISIBLE
                answerBtn.visibility = View.VISIBLE
                declineBtn.visibility = View.VISIBLE
                controlsBox.visibility = View.GONE
                keypadBox.visibility = View.GONE
                startRinging()
            }
            Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                stopRinging()
                setStatus(
                    if (VideoProfile.isVideo(call.details.videoState))
                        "VIDEO CALLING"
                    else "CALLING"
                )
                answerBtn.visibility = View.GONE
                declineBtn.visibility = View.VISIBLE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
                startRingback()
            }
            Call.STATE_ACTIVE -> {
                stopRinging()
                stopRingback()
                answerBtn.visibility = View.GONE
                declineBtn.visibility = View.VISIBLE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
                if (startTime == 0L) startTime = System.currentTimeMillis()
            }
            Call.STATE_HOLDING -> {
                stopRinging()
                stopRingback()
                setStatus("ON HOLD")
                answerBtn.visibility = View.GONE
            }
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> {
                stopRinging()
                stopRingback()
                if (MyInCallService.calls.size <= 1) finish()
            }
        }
        attachVideoCall()
        updateControls()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRinging()
        stopRingback()
        try { toneGenerator?.release() } catch (e: Exception) {}
        toneGenerator = null
        handler.removeCallbacks(timerRunnable)
        try {
            attachedVideoCall?.unregisterCallback(videoCallback)
        } catch (e: Exception) {}
        MyInCallService.currentCall?.unregisterCallback(callCallback)
    }
}
