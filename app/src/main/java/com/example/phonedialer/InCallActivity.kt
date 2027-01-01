package com.example.phonedialer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
import android.telephony.TelephonyManager
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class CallIconView(context: Context, private val type: String) : View(context) {
    var iconColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val u = width / 24f
        fun x(v: Float) = v * u
        paint.color = iconColor
        paint.strokeWidth = 1.7f * u
        fillPaint.color = iconColor
        when (type) {
            "mic" -> {
                canvas.drawRoundRect(
                    RectF(x(9f), x(3f), x(15f), x(14f)), x(3f), x(3f), paint
                )
                canvas.drawArc(
                    RectF(x(6f), x(8f), x(18f), x(19f)), 0f, 180f, false, paint
                )
                canvas.drawLine(x(12f), x(18.5f), x(12f), x(21f), paint)
                canvas.drawLine(x(8.5f), x(21f), x(15.5f), x(21f), paint)
            }
            "keypad" -> {
                for (row in 0..2) {
                    for (col in 0..2) {
                        canvas.drawCircle(
                            x(6.5f + col * 5.5f),
                            x(6.5f + row * 5.5f),
                            x(1.35f),
                            fillPaint
                        )
                    }
                }
            }
            "speaker" -> {
                val path = Path().apply {
                    moveTo(x(4f), x(10f))
                    lineTo(x(8f), x(10f))
                    lineTo(x(13f), x(5.5f))
                    lineTo(x(13f), x(18.5f))
                    lineTo(x(8f), x(14f))
                    lineTo(x(4f), x(14f))
                    close()
                }
                canvas.drawPath(path, fillPaint)
                canvas.drawArc(
                    RectF(x(13.5f), x(8.5f), x(19.5f), x(15.5f)),
                    -55f, 110f, false, paint
                )
                canvas.drawArc(
                    RectF(x(14.5f), x(5.5f), x(22.5f), x(18.5f)),
                    -55f, 110f, false, paint
                )
            }
            "add" -> {
                canvas.drawCircle(x(10f), x(8f), x(3.6f), paint)
                canvas.drawArc(
                    RectF(x(3f), x(12.5f), x(17f), x(24f)),
                    180f, 180f, false, paint
                )
                canvas.drawLine(x(18.5f), x(14f), x(18.5f), x(20f), paint)
                canvas.drawLine(x(15.5f), x(17f), x(21.5f), x(17f), paint)
            }
            "video" -> {
                canvas.drawRoundRect(
                    RectF(x(3f), x(7f), x(15f), x(17f)), x(2.5f), x(2.5f), paint
                )
                val path = Path().apply {
                    moveTo(x(15f), x(11f))
                    lineTo(x(21f), x(7.5f))
                    lineTo(x(21f), x(16.5f))
                    lineTo(x(15f), x(13f))
                    close()
                }
                canvas.drawPath(path, paint)
            }
            "hold" -> {
                canvas.drawRoundRect(
                    RectF(x(7f), x(5f), x(10.2f), x(19f)), x(1.2f), x(1.2f), fillPaint
                )
                canvas.drawRoundRect(
                    RectF(x(13.8f), x(5f), x(17f), x(19f)), x(1.2f), x(1.2f), fillPaint
                )
            }
            "phone" -> {
                val path = Path().apply {
                    moveTo(x(3.5f), x(16.5f))
                    cubicTo(x(5f), x(8.5f), x(19f), x(8.5f), x(20.5f), x(16.5f))
                    lineTo(x(17.2f), x(17.5f))
                    cubicTo(x(16f), x(13f), x(8f), x(13f), x(6.8f), x(17.5f))
                    close()
                }
                canvas.drawPath(path, fillPaint)
            }
        }
    }
}

class InCallActivity : AppCompatActivity() {

    private lateinit var nameText: TextView
    private lateinit var numberText: TextView
    private lateinit var locationText: TextView
    private lateinit var statusText: TextView
    private lateinit var avatarText: TextView
    private lateinit var avatarImage: ImageView
    private lateinit var avatarFrame: FrameLayout
    private lateinit var topBar: LinearLayout
    private lateinit var incomingHeader: LinearLayout
    private lateinit var incomingTitle: TextView
    private lateinit var simPill: TextView
    private lateinit var answerBtn: LinearLayout
    private lateinit var declineBtn: LinearLayout
    private lateinit var arrowText: TextView
    private lateinit var remindRow: LinearLayout
    private lateinit var infoText: TextView
    private lateinit var spamPill: TextView
    private lateinit var muteBtn: LinearLayout
    private lateinit var speakerBtn: LinearLayout
    private lateinit var holdBtn: LinearLayout
    private lateinit var videoBtn: LinearLayout
    private lateinit var switchPill: TextView
    private lateinit var bluetoothPill: TextView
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
    private var photoLoadedFor = ""
    private var attachedVideoCall: InCallService.VideoCall? = null
    private var ringtone: Ringtone? = null
    private var ringing = false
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
        if (::avatarFrame.isInitialized) {
            avatarFrame.animate().cancel()
            avatarFrame.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }
        if (::answerBtn.isInitialized) {
            answerBtn.animate().cancel()
            answerBtn.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
        }
    }

    private fun pulseAvatar() {
        if (!ringing || !::avatarFrame.isInitialized) return
        avatarFrame.animate()
            .scaleX(1.04f).scaleY(1.04f)
            .setDuration(650)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!ringing) return@withEndAction
                avatarFrame.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(650)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction { pulseAvatar() }
                    .start()
            }
            .start()
        if (::answerBtn.isInitialized) {
            answerBtn.animate()
                .scaleX(1.08f).scaleY(1.08f)
                .setDuration(650)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (!ringing) return@withEndAction
                    answerBtn.animate()
                        .scaleX(1f).scaleY(1f)
                        .setDuration(650)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                .start()
        }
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
                statusText.text = String.format(
                    "In-call  •  %02d:%02d", sec / 60, sec % 60
                )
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
        avatarFrame.visibility = if (video) View.GONE else View.VISIBLE
        nameText.textSize = if (video) 22f else 29f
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
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.BLACK

        if (!hasCameraPermission()) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), 300
            )
        }

        val frame = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#0D1530"),
                    Color.parseColor("#0A1B2E"),
                    Color.parseColor("#06303A"),
                    Color.parseColor("#04141F")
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
            layoutParams = FrameLayout.LayoutParams(dp(96), dp(130)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = dp(76)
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
            setPadding(dp(24), dp(26), dp(24), dp(12))
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }

        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        topBar.addView(TextView(this).apply {
            text = "‹"; textSize = 30f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(14), dp(4))
            foreground = ripple()
            setOnClickListener { moveTaskToBack(true) }
        })
        topBar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        simPill = TextView(this).apply {
            text = simLabel()
            textSize = 11.5f; setTextColor(Color.parseColor("#D7DEE8"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        topBar.addView(simPill)
        topBar.addView(TextView(this).apply {
            text = "•••"; textSize = 15f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F")); shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                leftMargin = dp(10)
            }
            foreground = ripple()
            setOnClickListener {
                Toast.makeText(
                    this@InCallActivity, "No more options", Toast.LENGTH_SHORT
                ).show()
            }
        })
        root.addView(topBar)

        incomingHeader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            setPadding(dp(22), dp(8), dp(22), dp(8))
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            visibility = View.GONE
        }
        incomingTitle = TextView(this).apply {
            text = "Incoming Call"
            textSize = 16f; setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        incomingHeader.addView(incomingTitle)
        incomingHeader.addView(TextView(this).apply {
            text = simLabel()
            textSize = 12f; setTextColor(Color.parseColor("#AEB9C6"))
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        })
        root.addView(incomingHeader)

        avatarFrame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#4D6B7A"))
            }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            layoutParams = LinearLayout.LayoutParams(dp(108), dp(108)).apply {
                topMargin = dp(8)
            }
        }
        val avatarInner = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B2A3D"))
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#5E8296"))
            }
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        avatarText = TextView(this).apply {
            textSize = 40f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        avatarImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            visibility = View.GONE
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
        }
        avatarInner.addView(avatarText)
        avatarInner.addView(avatarImage)
        avatarFrame.addView(avatarInner)
        root.addView(avatarFrame)

        nameText = TextView(this).apply {
            textSize = 29f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, Color.parseColor("#66000000"))
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(nameText)

        statusText = TextView(this).apply {
            textSize = 14f; setTextColor(Color.parseColor("#5EEAD4"))
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, 0)
        }
        root.addView(statusText)

        numberText = TextView(this).apply {
            textSize = 13f; setTextColor(Color.parseColor("#C4CEDA"))
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(4), dp(14), dp(4))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                topMargin = dp(4)
            }
        }
        root.addView(numberText)

        locationText = TextView(this).apply {
            textSize = 13.5f; setTextColor(Color.parseColor("#AEB9C6"))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(locationText)

        secondCallBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61A2433"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(18), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(12)
            }
            visibility = View.GONE
        }
        secondCallText = TextView(this).apply {
            textSize = 14f; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        secondCallBar.addView(secondCallText)
        secondCallBar.addView(TextView(this).apply {
            text = "Swap"; textSize = 13.5f
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            foreground = ripple()
            setOnClickListener { swapCalls() }
        })
        secondCallBar.addView(TextView(this).apply {
            text = "Merge"; textSize = 13.5f
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            foreground = ripple()
            setOnClickListener { mergeCalls() }
        })
        root.addView(secondCallBar)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        })

        dtmfText = TextView(this).apply {
            textSize = 21f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.12f
            minHeight = dp(28)
            visibility = View.GONE
        }
        root.addView(dtmfText)
                controlsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }

        val row1 = controlRow()
        muteBtn = controlButton("Mute", "mic") {
            val svc = MyInCallService.instance ?: return@controlButton
            val muted = svc.callAudioState?.isMuted ?: false
            svc.setMuted(!muted)
            updateControls()
        }
        val keypadBtn = controlButton("Keypad", "keypad") { toggleKeypad() }
        speakerBtn = controlButton("Speaker", "speaker") {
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
        val addBtn = controlButton("Add Call", "add") {
            val call = MyInCallService.currentCall
            if (call != null && call.details.state == Call.STATE_ACTIVE) {
                try { call.hold() } catch (e: Exception) {}
            }
            startActivity(
                android.content.Intent(this, MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        videoBtn = controlButton("Video Call", "video") {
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
        holdBtn = controlButton("Hold", "hold") {
            val call = MyInCallService.currentCall ?: return@controlButton
            try {
                if (call.details.state == Call.STATE_HOLDING) call.unhold()
                else call.hold()
            } catch (e: Exception) {
                Toast.makeText(this, "Hold is not available", Toast.LENGTH_SHORT).show()
            }
            updateControls()
        }
        row2.addView(addBtn)
        row2.addView(videoBtn)
        row2.addView(holdBtn)
        controlsBox.addView(row2)

        val pillRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(2))
        }
        bluetoothPill = pillButton("Bluetooth") {
            val svc = MyInCallService.instance ?: return@pillButton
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
        switchPill = pillButton("Switch") {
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
        val recordPill = pillButton("Record") {
            Toast.makeText(
                this, "Call recording is not supported on this device",
                Toast.LENGTH_SHORT
            ).show()
        }
        pillRow.addView(bluetoothPill)
        pillRow.addView(switchPill)
        pillRow.addView(recordPill)
        controlsBox.addView(pillRow)
        root.addView(controlsBox)

        keypadBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D91A2433"))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
            setPadding(dp(14), dp(6), dp(14), dp(6))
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
                    text = k; textSize = 24f; setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, dp(8))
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
            text = "Hide keypad"; textSize = 14.5f
            setTextColor(Color.parseColor("#8AB4F8"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
            foreground = ripple()
            setOnClickListener { toggleKeypad() }
        })
        root.addView(keypadBox)

        remindRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(4))
            visibility = View.GONE
        }
        remindRow.addView(pillButton("◷  Remind Me") {
            Toast.makeText(
                this, "Reminder will be added soon", Toast.LENGTH_SHORT
            ).show()
        })
        remindRow.addView(pillButton("✉  Message") {
            stopRinging()
            val call = MyInCallService.currentCall
            try {
                call?.reject(true, "I will call you back")
            } catch (e: Exception) {
                call?.reject(false, null)
            }
        })
        root.addView(remindRow)

        bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), 0)
        }
        declineBtn = roundButton("#F43F3F", "Decline", 0f) {
            stopRinging()
            val call = MyInCallService.currentCall
            if (call?.details?.state == Call.STATE_RINGING) call.reject(false, null)
            else call?.disconnect()
        }
        arrowText = TextView(this).apply {
            text = "⟶"; textSize = 26f
            setTextColor(Color.parseColor("#7C8DA6"))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            visibility = View.GONE
        }
        answerBtn = roundButton("#22C55E", "Answer", -42f) {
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
        bottomRow.addView(arrowText)
        bottomRow.addView(answerBtn)
        root.addView(bottomRow)

        infoText = TextView(this).apply {
            text = "HD Voice  •  Call encrypted"
            textSize = 12f; setTextColor(Color.parseColor("#8FA0B3"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(infoText)

        spamPill = TextView(this).apply {
            text = "Unknown caller"
            textSize = 12.5f; setTextColor(Color.parseColor("#D7DEE8"))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            setPadding(dp(18), dp(7), dp(18), dp(7))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                topMargin = dp(10)
            }
            visibility = View.GONE
        }
        root.addView(spamPill)

        frame.addView(root)
        setContentView(frame)

        val introViews = listOf(
            avatarFrame, nameText, statusText, numberText, controlsBox, bottomRow
        )
        introViews.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(16).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 50L)
                .setDuration(400)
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

    private fun simLabel(): String {
        return try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val operator = tm.simOperatorName
            if (operator.isNullOrBlank()) "SIM 1" else "SIM 1  •  $operator"
        } catch (e: Exception) {
            "SIM 1"
        }
    }
        private fun controlRow(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, dp(3))
        }
    }

    private fun controlButton(
        label: String,
        iconType: String,
        onClick: () -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener { onClick() }
        }
        val circle = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A3648"))
                shape = GradientDrawable.OVAL
                setStroke(dp(1), Color.parseColor("#46586E"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
            elevation = dp(4).toFloat()
        }
        circle.addView(CallIconView(this, iconType).apply {
            layoutParams = FrameLayout.LayoutParams(dp(25), dp(25)).apply {
                gravity = Gravity.CENTER
            }
        })
        box.addView(circle)
        box.addView(TextView(this).apply {
            text = label; textSize = 12.5f
            setTextColor(Color.parseColor("#E6ECF5"))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        pressEffect(box)
        return box
    }

    private fun pillButton(label: String, onClick: () -> Unit): TextView {
        val btn = TextView(this).apply {
            text = label; textSize = 13f
            setTextColor(Color.parseColor("#E6ECF5"))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F"))
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            setPadding(dp(20), dp(9), dp(20), dp(9))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
            foreground = ripple()
            setOnClickListener { onClick() }
        }
        pressEffect(btn)
        return btn
    }

    private fun setControlActive(btn: LinearLayout, active: Boolean) {
        val circle = btn.getChildAt(0) as FrameLayout
        circle.background = GradientDrawable().apply {
            setColor(
                Color.parseColor(if (active) "#F2F6FB" else "#2A3648")
            )
            shape = GradientDrawable.OVAL
            setStroke(
                dp(1),
                Color.parseColor(if (active) "#F2F6FB" else "#46586E")
            )
        }
        val icon = circle.getChildAt(0) as CallIconView
        icon.iconColor = if (active) Color.BLACK else Color.WHITE
    }

    private fun setPillActive(btn: TextView, active: Boolean) {
        btn.setTextColor(
            if (active) Color.BLACK else Color.parseColor("#E6ECF5")
        )
        btn.background = GradientDrawable().apply {
            setColor(
                Color.parseColor(if (active) "#F2F6FB" else "#26303F")
            )
            cornerRadius = dp(22).toFloat()
            setStroke(
                dp(1),
                Color.parseColor(if (active) "#F2F6FB" else "#3D4A5C")
            )
        }
    }

    private fun roundButton(
        color: String,
        label: String,
        iconRotation: Float,
        onClick: () -> Unit
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setOnClickListener { onClick() }
        }
        val circle = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color)); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(66), dp(66))
            elevation = dp(10).toFloat()
        }
        circle.addView(CallIconView(this, "phone").apply {
            rotation = iconRotation
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(36)).apply {
                gravity = Gravity.CENTER
            }
        })
        box.addView(circle)
        box.addView(TextView(this).apply {
            text = label; textSize = 13.5f
            setTextColor(Color.parseColor("#E6ECF5"))
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        })
        pressEffect(box)
        return box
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
            photoLoadedFor = ""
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
        val ringingNow = call.details.state == Call.STATE_RINGING
        nameText.text = name ?: number
        numberText.text = if (ringingNow) "Mobile  •  $number" else number
        numberText.background = if (ringingNow) null else GradientDrawable().apply {
            setColor(Color.parseColor("#26303F"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor("#3D4A5C"))
        }
        locationText.text = when {
            number.startsWith("+91") -> "India"
            number.startsWith("91") && number.length > 10 -> "India"
            else -> ""
        }
        locationText.visibility =
            if (ringingNow && locationText.text.isNotEmpty()) View.VISIBLE
            else View.GONE
        spamPill.text =
            if (name != null) "✓  Caller verified" else "Unknown caller"
        avatarText.text = (name ?: number).firstOrNull()?.uppercase() ?: "?"
        if (photoLoadedFor != number) {
            photoLoadedFor = number
            loadContactPhoto(number)
        }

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

    private fun loadContactPhoto(number: String) {
        Thread {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                val cursor = contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.PhoneLookup.PHOTO_URI),
                    null, null, null
                )
                var photoUri: String? = null
                if (cursor != null && cursor.moveToFirst()) {
                    photoUri = cursor.getString(0)
                }
                cursor?.close()
                if (!photoUri.isNullOrBlank()) {
                    val stream = contentResolver.openInputStream(Uri.parse(photoUri))
                    val bitmap = BitmapFactory.decodeStream(stream)
                    stream?.close()
                    if (bitmap != null) {
                        runOnUiThread {
                            avatarImage.setImageBitmap(bitmap)
                            avatarImage.visibility = View.VISIBLE
                            avatarText.visibility = View.GONE
                        }
                        return@Thread
                    }
                }
            } catch (e: Exception) {}
            runOnUiThread {
                avatarImage.visibility = View.GONE
                avatarText.visibility = View.VISIBLE
            }
        }.start()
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
        setPillActive(
            bluetoothPill,
            svc?.callAudioState?.route == CallAudioState.ROUTE_BLUETOOTH
        )
        val holding = call?.details?.state == Call.STATE_HOLDING
        val holdLabel = holdBtn.getChildAt(1) as TextView
        holdLabel.text = if (holding) "Resume" else "Hold"
        setControlActive(holdBtn, holding)
        val video = call != null && VideoProfile.isVideo(call.details.videoState)
        setControlActive(videoBtn, video)
        setPillActive(switchPill, !useFrontCamera)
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

    private fun setAvatarSize(size: Int) {
        val params = avatarFrame.layoutParams as LinearLayout.LayoutParams
        params.width = dp(size)
        params.height = dp(size)
        avatarFrame.layoutParams = params
    }

    private fun showIncomingLayout(show: Boolean) {
        topBar.visibility = if (show) View.GONE else View.VISIBLE
        incomingHeader.visibility = if (show) View.VISIBLE else View.GONE
        remindRow.visibility = if (show) View.VISIBLE else View.GONE
        arrowText.visibility = if (show) View.VISIBLE else View.GONE
        spamPill.visibility = if (show) View.VISIBLE else View.GONE
        statusText.visibility = if (show) View.GONE else View.VISIBLE
        infoText.text =
            if (show) "Incoming call..." else "HD Voice  •  Call encrypted"
        setAvatarSize(if (show) 138 else 108)
    }

    private fun updateUi(call: Call, state: Int) {
        when (state) {
            Call.STATE_RINGING -> {
                incomingTitle.text =
                    if (VideoProfile.isVideo(call.details.videoState))
                        "Incoming Video Call"
                    else "Incoming Call"
                showIncomingLayout(true)
                bottomRow.visibility = View.VISIBLE
                answerBtn.visibility = View.VISIBLE
                declineBtn.visibility = View.VISIBLE
                controlsBox.visibility = View.GONE
                keypadBox.visibility = View.GONE
                startRinging()
            }
            Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                stopRinging()
                showIncomingLayout(false)
                setStatus(
                    if (VideoProfile.isVideo(call.details.videoState))
                        "Video calling"
                    else "Calling"
                )
                answerBtn.visibility = View.GONE
                declineBtn.visibility = View.VISIBLE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
            }
            Call.STATE_ACTIVE -> {
                stopRinging()
                showIncomingLayout(false)
                answerBtn.visibility = View.GONE
                declineBtn.visibility = View.VISIBLE
                if (!keypadOpen) controlsBox.visibility = View.VISIBLE
                if (startTime == 0L) startTime = System.currentTimeMillis()
            }
            Call.STATE_HOLDING -> {
                stopRinging()
                showIncomingLayout(false)
                setStatus("On hold")
                answerBtn.visibility = View.GONE
            }
            Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> {
                stopRinging()
                if (MyInCallService.calls.size <= 1) finish()
            }
        }
        refreshCallInfo()
        attachVideoCall()
        updateControls()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRinging()
        try { toneGenerator?.release() } catch (e: Exception) {}
        toneGenerator = null
        handler.removeCallbacks(timerRunnable)
        try {
            attachedVideoCall?.unregisterCallback(videoCallback)
        } catch (e: Exception) {}
        MyInCallService.currentCall?.unregisterCallback(callCallback)
    }
}
