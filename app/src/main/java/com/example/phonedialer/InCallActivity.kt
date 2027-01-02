package com.example.phonedialer

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

class InCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissions.filter {
            checkSelfPermission(it) !=
                PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 100)
        }
        handleAction(intent)
        setContent { CallScreen { finish() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAction(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (CallState.isVideoActive()) {
            try {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(9, 16))
                    .build()
                enterPictureInPictureMode(params)
            } catch (e: Exception) {
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(
            isInPictureInPictureMode, newConfig
        )
        CallState.pipMode = isInPictureInPictureMode
        CallState.notifyChanged()
    }

    override fun onDestroy() {
        super.onDestroy()
        CallState.pipMode = false
        CallState.service?.refreshNotification()
    }

    private fun handleAction(intent: Intent?) {
        when (intent?.action) {
            MyInCallService.ACTION_ANSWER -> answerCall()
            MyInCallService.ACTION_DECLINE -> declineCall()
            MyInCallService.ACTION_HANGUP -> hangUpCall()
        }
    }

    companion object {
        fun answerCall() {
            try {
                CallState.call?.answer(VideoProfile.STATE_AUDIO_ONLY)
            } catch (e: Exception) {
            }
        }

        fun declineCall() {
            try {
                val call = CallState.call
                if (call?.state == Call.STATE_RINGING) {
                    call.reject(false, null)
                } else {
                    call?.disconnect()
                }
            } catch (e: Exception) {
            }
        }

        fun hangUpCall() {
            try {
                CallState.call?.disconnect()
            } catch (e: Exception) {
            }
        }
    }
}

fun cameraId(context: Context, front: Boolean): String? {
    return try {
        val manager = context.getSystemService(
            Context.CAMERA_SERVICE
        ) as CameraManager
        val wanted = if (front) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == wanted
        } ?: manager.cameraIdList.firstOrNull()
    } catch (e: Exception) {
        null
    }
}

@Composable
fun VideoSurface(
    preview: Boolean,
    frontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceView(ctx).apply {
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) {
                        try {
                            val videoCall = CallState.call?.videoCall
                            if (preview) {
                                val id = cameraId(context, frontCamera)
                                if (id != null) videoCall?.setCamera(id)
                                videoCall?.setPreviewSurface(holder.surface)
                            } else {
                                videoCall?.setDisplaySurface(holder.surface)
                            }
                        } catch (e: Exception) {
                        }
                    }

                    override fun surfaceChanged(
                        holder: SurfaceHolder,
                        format: Int,
                        width: Int,
                        height: Int
                    ) {
                    }

                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                        try {
                            val videoCall = CallState.call?.videoCall
                            if (preview) {
                                videoCall?.setPreviewSurface(null)
                            } else {
                                videoCall?.setDisplaySurface(null)
                            }
                        } catch (e: Exception) {
                        }
                    }
                })
            }
        },
        update = { view ->
            if (preview) {
                try {
                    val id = cameraId(context, frontCamera)
                    if (id != null) {
                        CallState.call?.videoCall?.setCamera(id)
                    }
                } catch (e: Exception) {
                }
            }
        }
    )
}
enum class CallIcon {
    MIC, MIC_OFF, SPEAKER, BLUETOOTH, EARPIECE,
    VIDEO, KEYPAD, HOLD, PERSON, PLUS, PHONE, PHONE_DOWN,
    VIDEO_OFF, FLIP
}

@Composable
fun DrawIcon(icon: CallIcon, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(30.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.07f, cap = StrokeCap.Round)
        when (icon) {
            CallIcon.MIC, CallIcon.MIC_OFF -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.38f, h * 0.08f),
                    size = Size(w * 0.24f, h * 0.46f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
                )
                drawArc(
                    color, 0f, 180f, false,
                    topLeft = Offset(w * 0.24f, h * 0.28f),
                    size = Size(w * 0.52f, h * 0.44f),
                    style = stroke
                )
                drawLine(
                    color, Offset(w * 0.5f, h * 0.72f),
                    Offset(w * 0.5f, h * 0.9f), w * 0.07f, StrokeCap.Round
                )
                if (icon == CallIcon.MIC_OFF) {
                    drawLine(
                        color, Offset(w * 0.14f, h * 0.86f),
                        Offset(w * 0.86f, h * 0.14f), w * 0.08f, StrokeCap.Round
                    )
                }
            }
            CallIcon.SPEAKER -> {
                val path = Path().apply {
                    moveTo(w * 0.12f, h * 0.4f)
                    lineTo(w * 0.32f, h * 0.4f)
                    lineTo(w * 0.58f, h * 0.18f)
                    lineTo(w * 0.58f, h * 0.82f)
                    lineTo(w * 0.32f, h * 0.6f)
                    lineTo(w * 0.12f, h * 0.6f)
                    close()
                }
                drawPath(path, color)
                drawArc(
                    color, -55f, 110f, false,
                    topLeft = Offset(w * 0.52f, h * 0.3f),
                    size = Size(w * 0.4f, h * 0.4f), style = stroke
                )
                drawArc(
                    color, -55f, 110f, false,
                    topLeft = Offset(w * 0.62f, h * 0.18f),
                    size = Size(w * 0.52f, h * 0.64f), style = stroke
                )
            }
            CallIcon.BLUETOOTH -> {
                val pts = listOf(
                    Offset(w * 0.34f, h * 0.28f), Offset(w * 0.68f, h * 0.62f),
                    Offset(w * 0.5f, h * 0.78f), Offset(w * 0.5f, h * 0.12f),
                    Offset(w * 0.68f, h * 0.28f), Offset(w * 0.34f, h * 0.62f)
                )
                for (i in 0 until pts.size - 1) {
                    drawLine(color, pts[i], pts[i + 1], w * 0.07f, StrokeCap.Round)
                }
            }
            CallIcon.EARPIECE -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.2f, h * 0.38f),
                    size = Size(w * 0.6f, h * 0.24f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke
                )
                drawCircle(color, w * 0.045f, Offset(w * 0.38f, h * 0.5f))
                drawCircle(color, w * 0.045f, Offset(w * 0.5f, h * 0.5f))
                drawCircle(color, w * 0.045f, Offset(w * 0.62f, h * 0.5f))
            }
            CallIcon.VIDEO, CallIcon.VIDEO_OFF -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.08f, h * 0.28f),
                    size = Size(w * 0.56f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f)
                )
                val path = Path().apply {
                    moveTo(w * 0.68f, h * 0.44f)
                    lineTo(w * 0.94f, h * 0.28f)
                    lineTo(w * 0.94f, h * 0.72f)
                    lineTo(w * 0.68f, h * 0.56f)
                    close()
                }
                drawPath(path, color)
                if (icon == CallIcon.VIDEO_OFF) {
                    drawLine(
                        color, Offset(w * 0.1f, h * 0.9f),
                        Offset(w * 0.9f, h * 0.1f), w * 0.08f, StrokeCap.Round
                    )
                }
            }
            CallIcon.FLIP -> {
                drawArc(
                    color, -30f, 240f, false,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f), style = stroke
                )
                val path = Path().apply {
                    moveTo(w * 0.84f, h * 0.08f)
                    lineTo(w * 0.86f, h * 0.34f)
                    lineTo(w * 0.6f, h * 0.3f)
                    close()
                }
                drawPath(path, color)
                drawCircle(color, w * 0.07f, Offset(w * 0.5f, h * 0.5f))
            }
            CallIcon.KEYPAD -> {
                for (row in 0..2) {
                    for (col in 0..2) {
                        drawCircle(
                            color, w * 0.085f,
                            Offset(
                                w * (0.24f + col * 0.26f),
                                h * (0.24f + row * 0.26f)
                            )
                        )
                    }
                }
            }
            CallIcon.HOLD -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.3f, h * 0.2f),
                    size = Size(w * 0.13f, h * 0.6f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
                )
                drawRoundRect(
                    color,
                    topLeft = Offset(w * 0.57f, h * 0.2f),
                    size = Size(w * 0.13f, h * 0.6f),
                    cornerRadius = CornerRadius(w * 0.06f, w * 0.06f)
                )
            }
            CallIcon.PERSON -> {
                drawCircle(
                    color, w * 0.17f, Offset(w * 0.5f, h * 0.34f), style = stroke
                )
                drawArc(
                    color, 180f, 180f, false,
                    topLeft = Offset(w * 0.2f, h * 0.52f),
                    size = Size(w * 0.6f, h * 0.56f), style = stroke
                )
            }
            CallIcon.PLUS -> {
                drawLine(
                    color, Offset(w * 0.5f, h * 0.2f),
                    Offset(w * 0.5f, h * 0.8f), w * 0.08f, StrokeCap.Round
                )
                drawLine(
                    color, Offset(w * 0.2f, h * 0.5f),
                    Offset(w * 0.8f, h * 0.5f), w * 0.08f, StrokeCap.Round
                )
            }
            CallIcon.PHONE, CallIcon.PHONE_DOWN -> {
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.14f)
                    cubicTo(w * 0.14f, h * 0.3f, w * 0.24f, h * 0.52f, w * 0.42f, h * 0.66f)
                    cubicTo(w * 0.58f, h * 0.79f, w * 0.74f, h * 0.86f, w * 0.86f, h * 0.78f)
                    lineTo(w * 0.9f, h * 0.64f)
                    lineTo(w * 0.72f, h * 0.54f)
                    lineTo(w * 0.62f, h * 0.62f)
                    cubicTo(w * 0.5f, h * 0.52f, w * 0.44f, h * 0.42f, w * 0.4f, h * 0.3f)
                    lineTo(w * 0.48f, h * 0.2f)
                    lineTo(w * 0.36f, h * 0.1f)
                    close()
                }
                if (icon == CallIcon.PHONE) {
                    drawPath(path, color)
                } else {
                    val down = Path().apply {
                        moveTo(w * 0.1f, h * 0.42f)
                        cubicTo(w * 0.3f, h * 0.68f, w * 0.7f, h * 0.68f, w * 0.9f, h * 0.42f)
                        lineTo(w * 0.78f, h * 0.34f)
                        cubicTo(w * 0.62f, h * 0.5f, w * 0.38f, h * 0.5f, w * 0.22f, h * 0.34f)
                        close()
                    }
                    drawPath(down, color)
                }
            }
        }
    }
}

@Composable
fun GlassButton(
    icon: CallIcon,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(
                    if (active) Color.White
                    else Color.White.copy(alpha = 0.14f)
                )
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            DrawIcon(icon, if (active) Color.Black else Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp)
    }
}

@Composable
fun BigRoundButton(
    icon: CallIcon,
    label: String,
    background: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(background)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            DrawIcon(icon, Color.White, Modifier.size(36.dp))
        }
        if (label.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(label, color = Color.White, fontSize = 14.sp)
        }
    }
}

fun formatTime(millis: Long): String {
    val total = (millis / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return String.format("%02d:%02d", m, s)
}

@Composable
fun TimerText(connectTime: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectTime) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    Text(
        formatTime(now - connectTime),
        color = Color.White.copy(alpha = 0.75f),
        fontSize = 16.sp
    )
}

fun avatarColor(seed: String): Color {
    val colors = listOf(
        Color(0xFF5E5CE6), Color(0xFFBF5AF2), Color(0xFFFF375F),
        Color(0xFFFF9F0A), Color(0xFF30D158), Color(0xFF64D2FF),
        Color(0xFF0A84FF), Color(0xFFFF453A), Color(0xFFAC8E68),
        Color(0xFF8E8E93)
    )
    val index = kotlin.math.abs(seed.hashCode()) % colors.size
    return colors[index]
}
@Composable
fun VideoRequestOverlay(
    name: String,
    number: String,
    photo: Bitmap?,
    initials: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(avatarColor(name.ifBlank { number })),
                contentAlignment = Alignment.Center
            ) {
                if (photo != null) {
                    Image(
                        bitmap = photo.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        initials,
                        color = Color.White,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                name.ifBlank { number.ifBlank { "Unknown" } },
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Video call request",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 16.sp
            )
            Spacer(Modifier.height(30.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                BigRoundButton(
                    CallIcon.PHONE_DOWN, "Decline",
                    Color(0xFFFF3B30)
                ) { CallState.rejectVideo() }

                BigRoundButton(
                    CallIcon.VIDEO, "Accept",
                    Color(0xFF34C759)
                ) { CallState.acceptVideo() }
            }
        }
    }
}

@Composable
fun VideoCallOverlay(
    name: String,
    number: String,
    connectTime: Long,
    muted: Boolean,
    onMute: () -> Unit
) {
    var frontCamera by remember { mutableStateOf(true) }
    var cameraOn by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var swapped by remember { mutableStateOf(false) }
    var pip by remember { mutableStateOf(CallState.pipMode) }
    var peerW by remember { mutableStateOf(CallState.peerWidth) }
    var peerH by remember { mutableStateOf(CallState.peerHeight) }
    var callState by remember { mutableStateOf(CallState.state()) }
    var route by remember {
        mutableStateOf(
            CallState.service?.audioRoute()
                ?: CallAudioState.ROUTE_EARPIECE
        )
    }

    DisposableEffect(Unit) {
        val listener: () -> Unit = {
            pip = CallState.pipMode
            peerW = CallState.peerWidth
            peerH = CallState.peerHeight
            callState = CallState.state()
        }
        CallState.addListener(listener)
        onDispose { CallState.removeListener(listener) }
    }

    val onHold = callState == Call.STATE_HOLDING

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { controlsVisible = !controlsVisible },
        contentAlignment = Alignment.Center
    ) {
        key(swapped) {
            if (swapped) {
                if (cameraOn) {
                    VideoSurface(
                        preview = true,
                        frontCamera = frontCamera,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else if (peerW > 0 && peerH > 0) {
                VideoSurface(
                    preview = false,
                    frontCamera = frontCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(peerW.toFloat() / peerH.toFloat())
                )
            } else {
                VideoSurface(
                    preview = false,
                    frontCamera = frontCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                )
            }
        }

        if (!pip) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 48.dp, end = 18.dp)
                    .width(112.dp)
                    .height(156.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        1.5.dp,
                        Color.White.copy(alpha = 0.55f),
                        RoundedCornerShape(20.dp)
                    )
                    .background(Color(0xFF1C1C1E))
                    .clickable { swapped = !swapped }
            ) {
                key(swapped) {
                    if (swapped) {
                        VideoSurface(
                            preview = false,
                            frontCamera = frontCamera,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (cameraOn) {
                        VideoSurface(
                            preview = true,
                            frontCamera = frontCamera,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        if (controlsVisible && !pip) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 52.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    name.ifBlank { number.ifBlank { "Unknown" } },
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (onHold) {
                    Text(
                        "On hold",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 16.sp
                    )
                } else if (connectTime > 0L) {
                    TimerText(connectTime)
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassButton(
                        if (muted) CallIcon.MIC_OFF else CallIcon.MIC,
                        "mute", muted
                    ) { onMute() }

                    GlassButton(
                        if (cameraOn) CallIcon.VIDEO
                        else CallIcon.VIDEO_OFF,
                        "camera", !cameraOn
                    ) {
                        cameraOn = !cameraOn
                        try {
                            CallState.call?.videoCall
                                ?.sendSessionModifyRequest(
                                    VideoProfile(
                                        if (cameraOn) {
                                            VideoProfile
                                                .STATE_BIDIRECTIONAL
                                        } else {
                                            VideoProfile
                                                .STATE_RX_ENABLED
                                        }
                                    )
                                )
                        } catch (e: Exception) {
                        }
                    }

                    GlassButton(CallIcon.FLIP, "flip", false) {
                        frontCamera = !frontCamera
                    }

                    GlassButton(
                        CallIcon.SPEAKER, "speaker",
                        route == CallAudioState.ROUTE_SPEAKER
                    ) {
                        val speakerOn =
                            route == CallAudioState.ROUTE_SPEAKER
                        CallState.service?.setSpeakerCall(!speakerOn)
                        route = if (speakerOn) {
                            CallAudioState.ROUTE_EARPIECE
                        } else {
                            CallAudioState.ROUTE_SPEAKER
                        }
                    }

                    GlassButton(
                        CallIcon.HOLD,
                        if (onHold) "resume" else "hold",
                        onHold
                    ) {
                        try {
                            if (onHold) {
                                CallState.call?.unhold()
                            } else {
                                CallState.call?.hold()
                            }
                        } catch (e: Exception) {
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .clickable { CallState.stopVideo() }
                            .padding(horizontal = 24.dp, vertical = 14.dp)
                    ) {
                        Text(
                            "Switch to audio",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.width(28.dp))

                    BigRoundButton(
                        CallIcon.PHONE_DOWN, "",
                        Color(0xFFFF3B30)
                    ) { InCallActivity.hangUpCall() }
                }
            }
        }
    }
}
@Composable
fun CallScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(CallState.state()) }
    var route by remember {
        mutableStateOf(
            CallState.service?.audioRoute()
                ?: CallAudioState.ROUTE_EARPIECE
        )
    }
    var muted by remember { mutableStateOf(false) }
    var showKeypad by remember { mutableStateOf(false) }
    var dtmfText by remember { mutableStateOf("") }
    var hadCall by remember { mutableStateOf(false) }
    var videoPending by remember {
        mutableStateOf(CallState.videoRequestPending)
    }
    var videoActive by remember {
        mutableStateOf(CallState.isVideoActive())
    }
    var videoWaiting by remember {
        mutableStateOf(CallState.videoWaiting)
    }

    DisposableEffect(Unit) {
        val listener: () -> Unit = {
            state = CallState.state()
            route = CallState.service?.audioRoute()
                ?: CallAudioState.ROUTE_EARPIECE
            videoPending = CallState.videoRequestPending
            videoActive = CallState.isVideoActive()
            videoWaiting = CallState.videoWaiting
        }
        CallState.addListener(listener)
        onDispose { CallState.removeListener(listener) }
    }

    val number = remember(state) { CallState.number() }

    LaunchedEffect(state) {
        if (CallState.call != null) {
            hadCall = true
        }
        if (hadCall && state == Call.STATE_DISCONNECTED) {
            delay(600)
            onFinish()
        } else if (CallState.call == null && !hadCall) {
            delay(3000)
            if (CallState.call == null) {
                onFinish()
            }
        }
    }

    val contact = remember(number) {
        var foundName = ""
        var foundPhoto: Bitmap? = null
        if (number.isNotBlank()) {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                val cursor = context.contentResolver.query(
                    uri,
                    arrayOf(
                        ContactsContract.PhoneLookup.DISPLAY_NAME,
                        ContactsContract.PhoneLookup.PHOTO_URI,
                        ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
                    ),
                    null, null, null
                )
                if (cursor != null && cursor.moveToFirst()) {
                    foundName = cursor.getString(0) ?: ""
                    val photoUri = cursor.getString(1)
                        ?: cursor.getString(2)
                    if (!photoUri.isNullOrBlank()) {
                        try {
                            val stream = context.contentResolver
                                .openInputStream(Uri.parse(photoUri))
                            foundPhoto = BitmapFactory.decodeStream(stream)
                            stream?.close()
                        } catch (e: Exception) {
                        }
                    }
                }
                cursor?.close()
            } catch (e: Exception) {
            }
        }
        foundName to foundPhoto
    }
    val name = contact.first
    val photo = contact.second

    val ringing = state == Call.STATE_RINGING
    val onHold = state == Call.STATE_HOLDING
    val bluetoothReady = remember(state) {
        CallState.service?.bluetoothAvailable() == true
    }
    val connectTime = remember(state) { CallState.connectTime() }

    val status = when {
        videoWaiting -> "Waiting for video..."
        state == Call.STATE_RINGING -> "Incoming call"
        state == Call.STATE_DIALING ||
            state == Call.STATE_CONNECTING -> "Calling..."
        state == Call.STATE_HOLDING -> "On hold"
        state == Call.STATE_ACTIVE -> "Connected"
        state == Call.STATE_DISCONNECTING -> "Ending..."
        else -> ""
    }

    val initials = remember(name, number) {
        name.ifBlank { number }
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0A1B33),
                        Color(0xFF081426),
                        Color(0xFF06222B),
                        Color(0xFF04101C)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    if (ringing) "Incoming Call" else "Phone",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(if (showKeypad) 14.dp else 34.dp))

            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(if (showKeypad) 96.dp else 168.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.05f))
                )
                Box(
                    Modifier
                        .size(if (showKeypad) 80.dp else 138.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                )
                Box(
                    modifier = Modifier
                        .size(if (showKeypad) 64.dp else 112.dp)
                        .clip(CircleShape)
                        .background(avatarColor(name.ifBlank { number })),
                    contentAlignment = Alignment.Center
                ) {
                    if (photo != null) {
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            initials,
                            color = Color.White,
                            fontSize = if (showKeypad) 24.sp else 40.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (showKeypad) 12.dp else 24.dp))

            Text(
                name.ifBlank { number.ifBlank { "Unknown" } },
                color = Color.White,
                fontSize = if (showKeypad) 26.sp else 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (name.isNotBlank() && number.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Mobile  •  $number",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            if (state == Call.STATE_ACTIVE &&
                connectTime > 0L && !videoWaiting
            ) {
                TimerText(connectTime)
            } else {
                Text(
                    status,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 16.sp
                )
            }

            Spacer(Modifier.weight(1f))
                        if (showKeypad && !ringing) {
                Text(
                    dtmfText.ifBlank { " " },
                    color = Color.White,
                    fontSize = 22.sp
                )
                Spacer(Modifier.height(10.dp))
                val keys = listOf(
                    "1" to "", "2" to "ABC", "3" to "DEF",
                    "4" to "GHI", "5" to "JKL", "6" to "MNO",
                    "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
                    "*" to "", "0" to "+", "#" to ""
                )
                keys.chunked(3).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        row.forEach { (key, letters) ->
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF2C2C2E))
                                    .clickable {
                                        dtmfText += key
                                        try {
                                            CallState.call
                                                ?.playDtmfTone(key[0])
                                            CallState.call?.stopDtmfTone()
                                        } catch (e: Exception) {
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment =
                                        Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        key,
                                        color = Color.White,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (letters.isNotBlank()) {
                                        Text(
                                            letters,
                                            color = Color.White
                                                .copy(alpha = 0.7f),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (ringing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { InCallActivity.declineCall() }
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        Text("Remind Me", color = Color.White, fontSize = 15.sp)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                try {
                                    val sms = Intent(
                                        Intent.ACTION_SENDTO,
                                        Uri.parse("sms:$number")
                                    )
                                    context.startActivity(sms)
                                } catch (e: Exception) {
                                }
                                InCallActivity.declineCall()
                            }
                            .padding(horizontal = 22.dp, vertical = 12.dp)
                    ) {
                        Text("Message", color = Color.White, fontSize = 15.sp)
                    }
                }

                Spacer(Modifier.height(42.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    BigRoundButton(
                        CallIcon.PHONE_DOWN, "Decline",
                        Color(0xFFFF3B30)
                    ) { InCallActivity.declineCall() }

                    BigRoundButton(
                        CallIcon.PHONE, "Answer",
                        Color(0xFF34C759)
                    ) { InCallActivity.answerCall() }
                }
            } else if (!showKeypad) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassButton(
                        if (muted) CallIcon.MIC_OFF else CallIcon.MIC,
                        "mute", muted
                    ) {
                        muted = !muted
                        CallState.service?.setMutedCall(muted)
                    }

                    GlassButton(CallIcon.KEYPAD, "keypad", false) {
                        showKeypad = true
                    }

                    val audioIcon = when (route) {
                        CallAudioState.ROUTE_BLUETOOTH -> CallIcon.BLUETOOTH
                        CallAudioState.ROUTE_SPEAKER -> CallIcon.SPEAKER
                        else -> CallIcon.EARPIECE
                    }
                    val audioLabel = when (route) {
                        CallAudioState.ROUTE_BLUETOOTH -> "bluetooth"
                        CallAudioState.ROUTE_SPEAKER -> "speaker"
                        else -> "audio"
                    }
                    GlassButton(
                        audioIcon, audioLabel,
                        route != CallAudioState.ROUTE_EARPIECE
                    ) {
                        val service = CallState.service
                        when (route) {
                            CallAudioState.ROUTE_EARPIECE -> {
                                service?.setSpeakerCall(true)
                                route = CallAudioState.ROUTE_SPEAKER
                            }
                            CallAudioState.ROUTE_SPEAKER -> {
                                if (bluetoothReady) {
                                    service?.setBluetoothCall()
                                    route = CallAudioState.ROUTE_BLUETOOTH
                                } else {
                                    service?.setSpeakerCall(false)
                                    route = CallAudioState.ROUTE_EARPIECE
                                }
                            }
                            else -> {
                                service?.setSpeakerCall(false)
                                route = CallAudioState.ROUTE_EARPIECE
                            }
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassButton(CallIcon.PLUS, "add call", false) {
                        try {
                            val intent = Intent(
                                context, MainActivity::class.java
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                        }
                    }

                    GlassButton(
                        CallIcon.VIDEO,
                        if (videoWaiting) "waiting" else "video",
                        videoWaiting
                    ) {
                        if (CallState.call?.videoCall == null) {
                            Toast.makeText(
                                context,
                                "Video call is not supported on this call",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            CallState.requestVideo()
                        }
                    }

                    GlassButton(
                        CallIcon.HOLD,
                        if (onHold) "resume" else "hold",
                        onHold
                    ) {
                        try {
                            val current = CallState.call
                            val caps = current?.details
                                ?.callCapabilities ?: 0
                            val canHold =
                                caps and Call.Details.CAPABILITY_HOLD != 0
                            if (!canHold && !onHold) {
                                Toast.makeText(
                                    context,
                                    "Hold is not supported on this call",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else if (onHold) {
                                current?.unhold()
                            } else {
                                current?.hold()
                            }
                        } catch (e: Exception) {
                        }
                    }
                }
            }

            if (!ringing) {
                Spacer(Modifier.height(if (showKeypad) 10.dp else 38.dp))

                if (showKeypad) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassButton(CallIcon.KEYPAD, "hide", true) {
                            showKeypad = false
                        }
                        Spacer(Modifier.width(36.dp))
                        BigRoundButton(
                            CallIcon.PHONE_DOWN, "",
                            Color(0xFFFF3B30)
                        ) { InCallActivity.hangUpCall() }
                        Spacer(Modifier.width(108.dp))
                    }
                } else {
                    BigRoundButton(
                        CallIcon.PHONE_DOWN, "",
                        Color(0xFFFF3B30)
                    ) { InCallActivity.hangUpCall() }
                }
            }

            Spacer(Modifier.height(10.dp))
        }

        if (videoActive) {
            VideoCallOverlay(
                name = name,
                number = number,
                connectTime = connectTime,
                muted = muted,
                onMute = {
                    muted = !muted
                    CallState.service?.setMutedCall(muted)
                }
            )
        }

        if (videoPending) {
            VideoRequestOverlay(
                name = name,
                number = number,
                photo = photo,
                initials = initials
            )
        }
    }
}
