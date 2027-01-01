package com.example.phonedialer

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

object CallOverlay {

    var uiVisible = false

    private var windowManager: WindowManager? = null
    private var container: LinearLayout? = null
    private var service: MyInCallService? = null
    private var expanded = false
    private var timerText: TextView? = null
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            updateTimer()
            container?.visibility =
                if (uiVisible) View.GONE else View.VISIBLE
            handler.postDelayed(this, 1000)
        }
    }

    fun show(service: MyInCallService) {
        try {
            this.service = service
            if (container != null) {
                render()
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !Settings.canDrawOverlays(service)
            ) {
                return
            }
            val wm = service.getSystemService(
                Context.WINDOW_SERVICE
            ) as WindowManager
            windowManager = wm

            val box = LinearLayout(service).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            container = box
            expanded = false
            render()

            val type = if (Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.O
            ) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(service, 10)
            }
            wm.addView(box, params)
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        } catch (e: Exception) {
        }
    }

    fun refresh() {
        try {
            if (container != null) render()
        } catch (e: Exception) {
        }
    }

    fun hide() {
        try {
            handler.removeCallbacks(ticker)
            val box = container
            if (box != null) {
                windowManager?.removeView(box)
            }
        } catch (e: Exception) {
        }
        container = null
        timerText = null
        expanded = false
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    private fun rounded(color: Int, radiusDp: Int, context: Context):
        GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
        }
    }

    private fun circle(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun label(
        context: Context,
        text: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            includeFontPadding = false
        }
    }

    private fun callInfo(): Pair<String, String> {
        val call = CallState.call
        val number = try {
            call?.details?.handle?.schemeSpecificPart ?: ""
        } catch (e: Exception) {
            ""
        }
        var name = ""
        val context = service
        if (context != null && number.isNotBlank()) {
            try {
                val uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                val cursor = context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                    null, null, null
                )
                if (cursor != null && cursor.moveToFirst()) {
                    name = cursor.getString(0) ?: ""
                }
                cursor?.close()
            } catch (e: Exception) {
            }
        }
        return name.ifBlank { number.ifBlank { "Unknown" } } to number
    }

    private fun avatarColor(seed: String): Int {
        val colors = intArrayOf(
            0xFF5E5CE6.toInt(), 0xFFBF5AF2.toInt(), 0xFFFF375F.toInt(),
            0xFFFF9F0A.toInt(), 0xFF30D158.toInt(), 0xFF64D2FF.toInt(),
            0xFF0A84FF.toInt(), 0xFFFF453A.toInt(), 0xFFAC8E68.toInt(),
            0xFF8E8E93.toInt()
        )
        return colors[kotlin.math.abs(seed.hashCode()) % colors.size]
    }

    private fun elapsed(): String {
        val connect = try {
            CallState.call?.details?.connectTimeMillis ?: 0L
        } catch (e: Exception) {
            0L
        }
        if (connect <= 0L) return "00:00"
        val total = ((System.currentTimeMillis() - connect) / 1000)
            .coerceAtLeast(0)
        return String.format("%02d:%02d", total / 60, total % 60)
    }

    private fun updateTimer() {
        try {
            timerText?.text = elapsed()
        } catch (e: Exception) {
        }
    }

    private fun render() {
        val context = service ?: return
        val box = container ?: return
        box.removeAllViews()
        timerText = null
        if (expanded) {
            box.addView(expandedCard(context))
        } else {
            box.addView(pill(context))
        }
        updateTimer()
    }

    private fun pill(context: Context): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0xF2000000.toInt(), 50, context)
            setPadding(
                dp(context, 16), dp(context, 9),
                dp(context, 16), dp(context, 9)
            )
            setOnClickListener {
                expanded = true
                render()
            }
        }
        val dot = View(context).apply {
            background = circle(0xFFFF3B30.toInt())
            layoutParams = LinearLayout.LayoutParams(
                dp(context, 9), dp(context, 9)
            )
        }
        row.addView(dot)
        row.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 8), 1)
        })
        val timer = label(context, "00:00", 15f, Color.WHITE, true)
        timerText = timer
        row.addView(timer)
        return row
    }

    private fun expandedCard(context: Context): View {
        val (name, _) = callInfo()
        val width = (context.resources.displayMetrics.widthPixels * 0.92f)
            .toInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xF21C1C1E.toInt(), 28, context)
            setPadding(
                dp(context, 16), dp(context, 14),
                dp(context, 16), dp(context, 14)
            )
            layoutParams = LinearLayout.LayoutParams(
                width, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                expanded = false
                render()
            }
        }
        val initials = name.split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "?" }
        val avatar = label(context, initials, 20f, Color.WHITE, true)
            .apply {
                gravity = Gravity.CENTER
                background = circle(avatarColor(name))
                layoutParams = LinearLayout.LayoutParams(
                    dp(context, 52), dp(context, 52)
                )
            }
        header.addView(avatar)
        header.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 12), 1)
        })
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        texts.addView(label(context, name, 19f, Color.WHITE, true))
        val timer = label(
            context, "00:00", 14f, 0xFFAEAEB2.toInt()
        )
        timerText = timer
        texts.addView(timer)
        header.addView(texts)
        card.addView(header)

        card.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(1, dp(context, 14))
        })

        val muted = try {
            service?.callAudioState?.isMuted == true
        } catch (e: Exception) {
            false
        }
        val speakerOn = service?.audioRoute() ==
            CallAudioState.ROUTE_SPEAKER

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        buttons.addView(actionButton(
            context,
            if (speakerOn) "Earpiece" else "Speaker",
            0xFFE8EEF5.toInt(), 0xFF1C1C1E.toInt()
        ) {
            service?.setSpeakerCall(!speakerOn)
            handler.postDelayed({ render() }, 300)
        })
        buttons.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 10), 1)
        })
        buttons.addView(actionButton(
            context,
            if (muted) "Unmute" else "Mute",
            0xFFE8EEF5.toInt(), 0xFF1C1C1E.toInt()
        ) {
            service?.setMutedCall(!muted)
            handler.postDelayed({ render() }, 300)
        })
        buttons.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(context, 10), 1)
        })
        buttons.addView(actionButton(
            context, "End",
            0xFFFF3B30.toInt(), Color.WHITE
        ) {
            try {
                CallState.call?.disconnect()
            } catch (e: Exception) {
            }
            hide()
        })
        card.addView(buttons)
        return card
    }

    private fun actionButton(
        context: Context,
        text: String,
        backgroundColor: Int,
        textColor: Int,
        onClick: () -> Unit
    ): TextView {
        return label(context, text, 15f, textColor, true).apply {
            gravity = Gravity.CENTER
            background = rounded(backgroundColor, 50, context)
            setPadding(0, dp(context, 12), 0, dp(context, 12))
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
            setOnClickListener { onClick() }
        }
    }
}
