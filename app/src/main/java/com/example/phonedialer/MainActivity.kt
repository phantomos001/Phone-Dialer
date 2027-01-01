package com.example.phonedialer

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: TextView
    private lateinit var recentsBox: LinearLayout
    private lateinit var contactsBox: LinearLayout
    private lateinit var recentsScroll: ScrollView
    private lateinit var contactsScroll: ScrollView
    private lateinit var sheet: LinearLayout
    private lateinit var fab: TextView
    private lateinit var searchBox: EditText
    private lateinit var editBtn: TextView
    private lateinit var deleteBar: TextView
    private lateinit var phoneTabText: TextView
    private lateinit var contactsTabText: TextView
    private lateinit var phoneLine: View
    private lateinit var contactsLine: View
    private var showingContacts = false
    private var editMode = false
    private var sheetHidden = false
    private var sheetAnimating = false
    private var lastScrollY = 0
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var swiping = false
    private var lastSwipeEnd = 0L
    private var recentsRendered = 0
    private var contactsRendered = 0
    private var lastDayRendered = ""
    private var lastLetterRendered = ""
    private val selectedIds = mutableSetOf<Long>()
    private val allContacts = mutableListOf<Pair<String, String>>()
    private var filteredContacts = listOf<Pair<String, String>>()
    private var toneGenerator: ToneGenerator? = null

    data class Entry(val name: String?, val number: String, val date: Long, val type: Int, val ids: MutableList<Long>)
    private val recentEntries = mutableListOf<Entry>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun pageWidth() = resources.displayMetrics.widthPixels.toFloat()
    private fun clickAllowed() = System.currentTimeMillis() - lastSwipeEnd > 350
    private fun dots() = "• • •\n• • •\n• • •\n•"

    private fun ripple(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return ContextCompat.getDrawable(this, tv.resourceId)
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
            else @Suppress("DEPRECATION") v.vibrate(18)
        } catch (e: Exception) {}
    }

    private fun tick() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                v.vibrate(VibrationEffect.createOneShot(16, 180))
            else @Suppress("DEPRECATION") v.vibrate(16)
        } catch (e: Exception) {}
    }

    private fun playDialTone(key: Char) {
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
            '+' -> ToneGenerator.TONE_DTMF_0
            else -> return
        }
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            }
            toneGenerator?.startTone(tone, 140)
        } catch (e: Exception) {}
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.x
                touchDownY = ev.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - touchDownX
                val dy = ev.y - touchDownY
                if (!swiping && Math.abs(dx) > dp(24) && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    swiping = true
                }
                if (swiping) {
                    val w = pageWidth()
                    val base = if (showingContacts) -w else 0f
                    val pos = (base + dx).coerceIn(-w, 0f)
                    recentsScroll.translationX = pos
                    contactsScroll.translationX = pos + w
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val dx = ev.x - touchDownX
                if (swiping) {
                    swiping = false
                    lastSwipeEnd = System.currentTimeMillis()
                    if (dx < -dp(80) && !showingContacts) selectTab(true)
                    else if (dx > dp(80) && showingContacts) selectTab(false)
                    else animatePages(showingContacts)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun animatePages(contacts: Boolean) {
        val w = pageWidth()
        recentsScroll.animate().cancel()
        contactsScroll.animate().cancel()
        recentsScroll.animate().translationX(if (contacts) -w else 0f)
            .setDuration(240).setInterpolator(DecelerateInterpolator()).start()
        contactsScroll.animate().translationX(if (contacts) 0f else w)
            .setDuration(240).setInterpolator(DecelerateInterpolator()).start()
    }
        override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.setBackgroundDrawableResource(android.R.color.black)

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        editBtn = TextView(this).apply {
            text = "Edit"; setTextColor(Color.parseColor("#3B82F6")); textSize = 16f
            setPadding(dp(4), dp(6), dp(12), dp(6))
            foreground = ripple()
            setOnClickListener {
                if (showingContacts) return@setOnClickListener
                editMode = !editMode
                selectedIds.clear()
                text = if (editMode) "Cancel" else "Edit"
                if (editMode) { fab.visibility = View.GONE; hideSheet() } else showSheet()
                renderRecents()
            }
        }
        topBar.addView(editBtn)
        topBar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        topBar.addView(TextView(this).apply {
            text = "⋮"; setTextColor(Color.parseColor("#3B82F6")); textSize = 22f
            setPadding(dp(12), dp(4), dp(4), dp(4))
            foreground = ripple()
            setOnClickListener { showMenu() }
        })
        root.addView(topBar)

        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.BLACK)
        }
        val phoneTab = tabView("Phone", true)
        val contactsTab = tabView("Contacts", false)
        phoneTabText = phoneTab.getChildAt(0) as TextView
        phoneLine = phoneTab.getChildAt(1)
        contactsTabText = contactsTab.getChildAt(0) as TextView
        contactsLine = contactsTab.getChildAt(1)
        phoneTab.setOnClickListener { if (showingContacts) selectTab(false) }
        contactsTab.setOnClickListener { if (!showingContacts) selectTab(true) }
        tabs.addView(phoneTab)
        tabs.addView(contactsTab)
        root.addView(tabs)

        searchBox = EditText(this).apply {
            hint = "Search contacts"
            setHintTextColor(Color.parseColor("#9AA09A"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E")); cornerRadius = dp(14).toFloat()
            }
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(16), dp(10), dp(16), dp(4))
            }
            visibility = View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { showContacts(s.toString()) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        root.addView(searchBox)

        val pages = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setBackgroundColor(Color.BLACK)
        }
        recentsScroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(-1, -1)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        recentsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, 0, 0, dp(460))
        }
        recentsScroll.addView(recentsBox)
        recentsScroll.setOnScrollChangeListener { _, _, y, _, _ ->
            val dy = y - lastScrollY
            lastScrollY = y
            if (!showingContacts && !editMode && dy > 15 && y > 50) hideSheet()
            val child = recentsScroll.getChildAt(0)
            if (child != null && y + recentsScroll.height > child.height - dp(800)) {
                appendRecents()
            }
        }
        pages.addView(recentsScroll)

        contactsScroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            translationX = pageWidth()
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        contactsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, 0, 0, dp(60))
        }
        contactsScroll.addView(contactsBox)
        contactsScroll.setOnScrollChangeListener { _, _, y, _, _ ->
            val child = contactsScroll.getChildAt(0)
            if (child != null && y + contactsScroll.height > child.height - dp(800)) {
                appendContacts()
            }
        }
        pages.addView(contactsScroll)
        root.addView(pages)
                deleteBar = TextView(this).apply {
            text = "Delete (0)"; textSize = 17f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E")); cornerRadius = dp(16).toFloat()
            }
            setPadding(0, dp(14), 0, dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(16), dp(6), dp(16), dp(16))
            }
            visibility = View.GONE
            setOnClickListener {
                try {
                    if (selectedIds.isNotEmpty()) {
                        val ids = selectedIds.joinToString(",")
                        val deleted = contentResolver.delete(
                            CallLog.Calls.CONTENT_URI,
                            "_id IN ($ids)",
                            null
                        )
                        Toast.makeText(this@MainActivity, "$deleted deleted", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Delete failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
                selectedIds.clear()
                editMode = false
                editBtn.text = "Edit"
                showSheet()
                loadRecents()
            }
        }
        root.addView(deleteBar)
        frame.addView(root)

        sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E"))
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(dp(24), dp(10), dp(24), dp(18))
            layoutParams = FrameLayout.LayoutParams(-1, -2).apply {
                gravity = Gravity.BOTTOM
            }
        }
        sheet.addView(View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#5A605A")); cornerRadius = dp(2).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(6)
            }
        })
        numberInput = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            minHeight = dp(44)
        }
        sheet.addView(numberInput)

        val keys = listOf(
            "1" to "oo", "2" to "ABC", "3" to "DEF",
            "4" to "GHI", "5" to "JKL", "6" to "MNO",
            "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
            "*" to ",", "0" to "+", "#" to ";"
        )
        for (row in keys.chunked(3)) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((k, sub) in row) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(0, dp(7), 0, dp(7))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                    isClickable = true
                    foreground = ripple()
                    setOnClickListener {
                        buzz()
                        playDialTone(k[0])
                        numberInput.append(k)
                        renderRecents()
                    }
                    setOnLongClickListener {
                        if (k == "0") {
                            playDialTone('+')
                            numberInput.append("+")
                            renderRecents()
                        }
                        true
                    }
                }
                cell.addView(TextView(this).apply {
                    text = k; textSize = 34f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                })
                cell.addView(TextView(this).apply {
                    text = sub; textSize = 11f; setTextColor(Color.parseColor("#B9BEB9")); gravity = Gravity.CENTER
                })
                r.addView(cell)
            }
            sheet.addView(r)
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        bottom.addView(TextView(this).apply {
            text = dots(); textSize = 11f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setLineSpacing(0f, 0.85f)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            foreground = ripple()
            setOnClickListener { hideSheet() }
        })
        bottom.addView(TextView(this).apply {
            text = "📞"; textSize = 26f; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#22C55E")); cornerRadius = dp(30).toFloat()
            }
            setPadding(0, dp(12), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1.6f)
            setOnClickListener {
                buzz()
                val typed = numberInput.text.toString()
                if (typed.isBlank()) {
                    val last = recentEntries.firstOrNull()
                    if (last != null) numberInput.text = last.number
                } else makeCall(typed)
            }
        })
        bottom.addView(TextView(this).apply {
            text = "⌫"; textSize = 26f; setTextColor(Color.parseColor("#B9BEB9")); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            foreground = ripple()
            setOnClickListener {
                val t = numberInput.text.toString()
                if (t.isNotEmpty()) numberInput.text = t.dropLast(1)
                renderRecents()
            }
            setOnLongClickListener {
                numberInput.text = ""
                renderRecents()
                true
            }
        })
        sheet.addView(bottom)
        frame.addView(sheet)

        fab = TextView(this).apply {
            text = dots(); textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setLineSpacing(0f, 0.85f)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#22C55E")); shape = GradientDrawable.OVAL
            }
            layoutParams = FrameLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(28)
            }
            visibility = View.GONE
            setOnClickListener { showSheet() }
        }
        frame.addView(fab)

        setContentView(frame)
        handleIncomingIntent(intent)
        askPermissions()
        loadRecents()
        ensureContacts()
    }

    private fun ensureContacts() {
        val empty = synchronized(allContacts) { allContacts.isEmpty() }
        if (!empty) return
        Thread {
            loadContacts()
            runOnUiThread {
                showContacts(searchBox.text.toString())
                if (numberInput.text.isNotBlank()) renderRecents()
            }
        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadRecents()
        ensureContacts()
    }

    private fun showMenu() {
        AlertDialog.Builder(this)
            .setItems(arrayOf("Set as default phone app", "Clear call history")) { _, which ->
                if (which == 0) requestDefaultDialer()
                else {
                    try {
                        contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
                        Toast.makeText(this, "Call history cleared", Toast.LENGTH_SHORT).show()
                        loadRecents()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Set this app as the default phone app first", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }
        private fun showDetail(
        name: String?,
        number: String,
        ids: List<Long> = emptyList(),
        anchor: View? = null
    ) {
        buzz()
        val dialog = Dialog(this)
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels

        val statusBarId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBarHeight = if (statusBarId > 0) resources.getDimensionPixelSize(statusBarId) else 0

        val location = IntArray(2)
        anchor?.getLocationOnScreen(location)
        val anchorY = if (anchor != null) location[1] - statusBarHeight else screenH / 3

        val optionCount = if (ids.isNotEmpty()) 5 else 4
        val menuHeight = dp(optionCount * 46 + 16)
        val previewHeight = dp(68)
        val menuAbove = anchorY + previewHeight + dp(10) + menuHeight > screenH - dp(40)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }

        val preview = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C1C1C"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, previewHeight).apply {
                if (menuAbove) topMargin = dp(10) else bottomMargin = dp(10)
            }
        }
        val title = if (name.isNullOrBlank()) number else name
        preview.addView(TextView(this).apply {
            text = title.firstOrNull()?.uppercase() ?: "#"
            textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB")); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                rightMargin = dp(14)
            }
        })
        val previewTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        previewTexts.addView(TextView(this).apply {
            text = title; textSize = 18f; setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        })
        if (!name.isNullOrBlank()) {
            previewTexts.addView(TextView(this).apply {
                text = number; textSize = 14f
                setTextColor(Color.parseColor("#9AA09A"))
            })
        }
        preview.addView(previewTexts)
        val actions = mutableListOf<() -> Unit>()
        var selectedIndex = -1
        var fingerOutside = false

        val highlight = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33FFFFFF"))
                cornerRadius = dp(21).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(-1, dp(42)).apply {
                setMargins(dp(6), dp(10), dp(6), 0)
            }
            alpha = 0f
        }

        val optionsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
        }

        val box = FrameLayout(this).apply {
            isClickable = true
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#C7141414"))
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
            layoutParams = LinearLayout.LayoutParams((screenW * 0.64).toInt(), -2)
        }

        fun option(label: String, color: String = "#FFFFFF", onClick: () -> Unit) {
            actions.add(onClick)
            optionsBox.addView(TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(Color.parseColor(color))
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(18), 0, dp(18), 0)
                layoutParams = LinearLayout.LayoutParams(-1, dp(46))
            })
        }

        option("Copy number") {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("number", number))
            Toast.makeText(this, "Number copied", Toast.LENGTH_SHORT).show()
        }

        option("Send message") {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
        }

        option("Edit before calling") {
            showEditBeforeCalling(number)
        }

        option("Add to Blocklist") {
            try {
                if (!BlockedNumberContract.canCurrentUserBlockNumbers(this)) {
                    Toast.makeText(
                        this,
                        "Set this app as the default phone app first",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val values = ContentValues().apply {
                        put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
                    }
                    contentResolver.insert(
                        BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                        values
                    )
                    Toast.makeText(this, "Added to Blocklist", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Unable to block this number", Toast.LENGTH_LONG).show()
            }
        }

        if (ids.isNotEmpty()) {
            option("Delete", "#FF6B6B") {
                try {
                    contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "_id IN (${ids.joinToString(",")})",
                        null
                    )
                    Toast.makeText(this, "Deleted from history", Toast.LENGTH_SHORT).show()
                    loadRecents()
                } catch (e: Exception) {
                    Toast.makeText(
                        this,
                        "Set this app as the default phone app first",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
                fun stretchBox(downward: Boolean) {
            if (box.height == 0) return
            box.pivotX = box.width / 2f
            box.pivotY = if (downward) 0f else box.height.toFloat()
            box.animate().cancel()
            box.animate()
                .scaleY(1.055f)
                .scaleX(0.985f)
                .setDuration(150)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    box.animate().scaleY(1f).scaleX(1f)
                        .setDuration(220)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .start()
                }
                .start()
        }

        fun moveHighlight(index: Int, animate: Boolean) {
            val targetY = (index * dp(46)).toFloat()
            val downward = targetY > highlight.translationY
            highlight.animate().cancel()
            if (!animate) {
                highlight.translationY = targetY
                highlight.scaleY = 1f
                highlight.alpha = 1f
                return
            }
            stretchBox(downward)
            val distance = Math.abs(targetY - highlight.translationY)
            val stretch = 1f + (distance / dp(110)).coerceAtMost(0.9f)
            highlight.animate()
                .translationY(targetY)
                .scaleY(stretch)
                .alpha(1f)
                .setDuration(170)
                .setInterpolator(OvershootInterpolator(1.4f))
                .withEndAction {
                    highlight.animate().scaleY(1f).setDuration(180)
                        .setInterpolator(OvershootInterpolator(2f)).start()
                }
                .start()
        }

        optionsBox.setOnTouchListener { view, event ->
            val inside = event.x >= 0 && event.x <= view.width &&
                event.y >= 0 && event.y <= view.height
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    fingerOutside = false
                    val index = ((event.y - dp(8)) / dp(46)).toInt()
                        .coerceIn(0, actions.lastIndex)
                    selectedIndex = index
                    moveHighlight(index, false)
                    tick()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val index = ((event.y - dp(8)) / dp(46)).toInt()
                        .coerceIn(0, actions.lastIndex)
                    if (index != selectedIndex) {
                        selectedIndex = index
                        moveHighlight(index, true)
                        tick()
                    }
                    if (!inside && !fingerOutside) {
                        fingerOutside = true
                        tick()
                    } else if (inside && fingerOutside) {
                        fingerOutside = false
                        tick()
                    }
                    if (event.y < 0 || event.y > view.height) {
                        val excess = if (event.y < 0) -event.y else event.y - view.height
                        val stretch = 1f + (excess / dp(700)).coerceAtMost(0.12f)
                        box.pivotX = box.width / 2f
                        box.pivotY = if (event.y < 0) box.height.toFloat() else 0f
                        box.animate().cancel()
                        box.scaleY = stretch
                        box.scaleX = 1f - (stretch - 1f) * 0.25f
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    box.animate().scaleY(1f).scaleX(1f)
                        .setDuration(220)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .start()
                    if (inside && !fingerOutside) {
                        val action = actions.getOrNull(selectedIndex)
                        dialog.dismiss()
                        action?.invoke()
                    } else {
                        fingerOutside = false
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    box.animate().scaleY(1f).scaleX(1f).setDuration(200).start()
                    fingerOutside = false
                    true
                }
                else -> true
            }
        }

        box.addView(highlight)
        box.addView(optionsBox)

        if (menuAbove) {
            container.addView(box)
            container.addView(preview)
        } else {
            container.addView(preview)
            container.addView(box)
        }

        dialog.setContentView(container)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout((screenW * 0.88).toInt(), -2)
            setGravity(Gravity.TOP or Gravity.START)
            setDimAmount(0.25f)
            val yPos = if (menuAbove) {
                (anchorY - menuHeight - dp(10)).coerceAtLeast(dp(30))
            } else {
                anchorY.coerceAtMost(screenH - previewHeight - menuHeight - dp(50))
            }
            attributes = attributes.apply {
                x = dp(16)
                y = yPos
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    blurBehindRadius = dp(30)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            }
        }
        dialog.show()

        container.post {
            container.pivotX = dp(40).toFloat()
            container.pivotY = if (menuAbove) container.height.toFloat() else 0f
            container.alpha = 0f
            container.scaleX = 0.86f
            container.scaleY = 0.78f
            container.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300)
                .setInterpolator(OvershootInterpolator(1.25f))
                .start()
        }
    }

    private fun showEditBeforeCalling(number: String) {
        buzz()
        AlertDialog.Builder(this)
            .setTitle(number)
            .setItems(arrayOf("Edit number", "Edit contact", "Add contact")) { _, which ->
                when (which) {
                    0 -> {
                        if (showingContacts) selectTab(false)
                        numberInput.text = number
                        renderRecents()
                        showSheet()
                    }
                    1 -> editContact(number)
                    2 -> addContact(number)
                }
            }
            .show()
    }

    private fun contactIdForNumber(number: String): Long? {
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(number)
            )
            val cursor = contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.CONTACT_ID),
                null, null, null
            )
            var id: Long? = null
            if (cursor != null && cursor.moveToFirst()) {
                id = cursor.getLong(0)
            }
            cursor?.close()
            id
        } catch (e: Exception) {
            null
        }
    }

    private fun editContact(number: String) {
        val id = contactIdForNumber(number)
        if (id == null) {
            Toast.makeText(
                this, "No saved contact for this number", Toast.LENGTH_SHORT
            ).show()
            addContact(number)
            return
        }
        try {
            val uri = Uri.withAppendedPath(
                ContactsContract.Contacts.CONTENT_URI, id.toString()
            )
            startActivity(Intent(Intent.ACTION_EDIT, uri))
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to open contact", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addContact(number: String) {
        try {
            val intent = Intent(
                Intent.ACTION_INSERT,
                ContactsContract.Contacts.CONTENT_URI
            ).apply {
                type = ContactsContract.Contacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.PHONE, number)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to add contact", Toast.LENGTH_SHORT).show()
        }
    }
        private fun hideSheet() {
        if (sheetHidden || sheetAnimating) return
        sheetHidden = true
        sheetAnimating = true
        sheet.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        sheet.animate().translationY(sheet.height.toFloat())
            .setDuration(260).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                sheet.visibility = View.GONE
                sheet.setLayerType(View.LAYER_TYPE_NONE, null)
                sheetAnimating = false
                if (!editMode && !showingContacts) fab.visibility = View.VISIBLE
            }.start()
    }

    private fun showSheet() {
        if (!sheetHidden && sheet.visibility == View.VISIBLE) return
        sheetHidden = false
        sheetAnimating = true
        fab.visibility = View.GONE
        sheet.animate().cancel()
        sheet.visibility = View.VISIBLE
        sheet.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        sheet.translationY = sheet.height.toFloat()
        sheet.animate().translationY(0f)
            .setDuration(260).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                sheet.setLayerType(View.LAYER_TYPE_NONE, null)
                sheetAnimating = false
            }.start()
    }

    private fun selectTab(contacts: Boolean) {
        showingContacts = contacts
        editMode = false
        editBtn.text = "Edit"
        deleteBar.visibility = View.GONE
        phoneTabText.setTextColor(if (contacts) Color.WHITE else Color.parseColor("#3B82F6"))
        contactsTabText.setTextColor(if (contacts) Color.parseColor("#3B82F6") else Color.WHITE)
        phoneLine.setBackgroundColor(if (contacts) Color.TRANSPARENT else Color.parseColor("#3B82F6"))
        contactsLine.setBackgroundColor(if (contacts) Color.parseColor("#3B82F6") else Color.TRANSPARENT)
        searchBox.visibility = if (contacts) View.VISIBLE else View.GONE

        if (contacts) {
            fab.visibility = View.GONE
            hideSheet()
            showContacts(searchBox.text.toString())
            ensureContacts()
        } else {
            renderRecents()
            showSheet()
        }
        animatePages(contacts)
    }

    private fun tabView(name: String, selected: Boolean): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setPadding(0, dp(8), 0, 0)
            foreground = ripple()
        }
        box.addView(TextView(this).apply {
            text = name; textSize = 17f; gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (selected) Color.parseColor("#3B82F6") else Color.WHITE)
        })
        box.addView(View(this).apply {
            setBackgroundColor(if (selected) Color.parseColor("#3B82F6") else Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(2)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6)
            }
        })
        return box
    }

    private fun loadContacts() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED) return
        try {
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            ) ?: return
            val seen = mutableSetOf<String>()
            val temp = mutableListOf<Pair<String, String>>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                if (seen.add(name + number)) temp.add(name to number)
            }
            cursor.close()
            synchronized(allContacts) {
                allContacts.clear()
                allContacts.addAll(temp)
            }
        } catch (e: Exception) {}
    }

    private fun callIcon(number: String): TextView {
        return TextView(this).apply {
            text = "📞"; textSize = 18f; gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(6), dp(10))
            foreground = ripple()
            setOnClickListener {
                if (clickAllowed()) makeCall(number)
            }
        }
    }

    private val t9Map = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2', 'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4', 'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6', 'p' to '7', 'q' to '7', 'r' to '7',
        's' to '7', 't' to '8', 'u' to '8', 'v' to '8', 'w' to '9', 'x' to '9',
        'y' to '9', 'z' to '9'
    )

    private fun t9(name: String): String {
        return name.lowercase().map { t9Map[it] ?: it }.joinToString("")
    }

    private fun highlightedName(name: String, typed: String): CharSequence {
        val digits = typed.filter { it.isDigit() }
        if (digits.isEmpty()) return name
        val start = t9(name).indexOf(digits)
        if (start < 0) return name
        val end = (start + digits.length).coerceAtMost(name.length)
        return SpannableString(name).apply {
            setSpan(
                ForegroundColorSpan(Color.parseColor("#3B82F6")),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun highlightedNumber(number: String, typed: String): CharSequence {
        val digits = typed.filter { it.isDigit() }
        if (digits.isEmpty()) return number
        val digitPositions = number.indices.filter { number[it].isDigit() }
        val numberDigits = number.filter { it.isDigit() }
        val startDigit = numberDigits.indexOf(digits)
        if (startDigit < 0) return number
        val start = digitPositions[startDigit]
        val endDigit = (startDigit + digits.length - 1).coerceAtMost(digitPositions.lastIndex)
        val end = digitPositions[endDigit] + 1
        return SpannableString(number).apply {
            setSpan(
                ForegroundColorSpan(Color.parseColor("#3B82F6")),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                StyleSpan(Typeface.BOLD),
                start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun contactRow(name: String, number: String, typed: String = ""): LinearLayout {
        val colors = listOf("#2563EB", "#F59E0B", "#0EA5E9", "#14B8A6", "#F97316", "#8B5CF6")
        val letter = name.firstOrNull()?.uppercase() ?: "#"
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(7), dp(14), dp(7))
            foreground = ripple()
            setOnClickListener {
                if (clickAllowed()) makeCall(number)
            }
            setOnLongClickListener {
                showDetail(name, number, anchor = this)
                true
            }
        }
        row.addView(TextView(this).apply {
            text = letter; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(colors[Math.abs(name.hashCode()) % colors.size]))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                rightMargin = dp(14)
            }
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        texts.addView(TextView(this).apply {
            text = highlightedName(name, typed); textSize = 18f; setTextColor(Color.WHITE)
        })
        texts.addView(TextView(this).apply {
            text = highlightedNumber(number, typed); textSize = 14f
            setTextColor(Color.parseColor("#9AA09A"))
        })
        row.addView(texts)
        row.addView(callIcon(number))
        return row
    }

    private fun showContacts(query: String) {
        val snapshot = synchronized(allContacts) { allContacts.toList() }
        filteredContacts = if (query.isBlank()) snapshot
        else snapshot.filter {
            it.first.contains(query, true) || it.second.contains(query)
        }
        contactsBox.removeAllViews()
        contactsRendered = 0
        lastLetterRendered = ""
        if (snapshot.isEmpty()) {
            contactsBox.addView(TextView(this).apply {
                text = "Loading contacts..."
                textSize = 16f
                setTextColor(Color.parseColor("#9AA09A"))
                setPadding(dp(20), dp(20), 0, 0)
            })
            return
        }
        appendContacts()
    }

    private fun appendContacts() {
        if (!::contactsBox.isInitialized) return
        var added = 0
        while (contactsRendered < filteredContacts.size && added < 40) {
            val (name, number) = filteredContacts[contactsRendered]
            val letter = name.firstOrNull()?.uppercase() ?: "#"
            if (letter != lastLetterRendered) {
                lastLetterRendered = letter
                contactsBox.addView(TextView(this).apply {
                    text = letter; textSize = 14f
                    setTextColor(Color.parseColor("#9AA09A"))
                    setPadding(dp(20), dp(14), 0, dp(4))
                })
            }
            contactsBox.addView(contactRow(name, number))
            contactsRendered++
            added++
        }
    }
        private fun loadRecents() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED) return
        val cursor = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER,
                CallLog.Calls.DATE, CallLog.Calls._ID, CallLog.Calls.TYPE
            ),
            null, null, CallLog.Calls.DATE + " DESC"
        ) ?: return

        recentEntries.clear()
        var total = 0
        while (cursor.moveToNext() && total < 1000) {
            val name = cursor.getString(0)
            val number = cursor.getString(1) ?: ""
            val date = cursor.getLong(2)
            val id = cursor.getLong(3)
            val type = cursor.getInt(4)
            val last = recentEntries.lastOrNull()
            if (last != null && last.number == number) last.ids.add(id)
            else recentEntries.add(Entry(name, number, date, type, mutableListOf(id)))
            total++
        }
        cursor.close()
        renderRecents()
    }

    private fun dayLabel(date: Long): String {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_YEAR)
        val year = cal.get(Calendar.YEAR)
        cal.timeInMillis = date
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val y = cal.get(Calendar.YEAR)
        return when {
            y == year && day == today -> "Today"
            y == year && day == today - 1 -> "Yesterday"
            else -> SimpleDateFormat("d MMMM yyyy", Locale.getDefault()).format(Date(date))
        }
    }

    private fun renderRecents() {
        if (!::recentsBox.isInitialized) return
        recentsBox.removeAllViews()
        recentsRendered = 0
        lastDayRendered = ""
        deleteBar.visibility = if (editMode) View.VISIBLE else View.GONE
        deleteBar.text = "Delete (${selectedIds.size})"

        val typed = if (::numberInput.isInitialized) numberInput.text.toString() else ""
        if (typed.isNotBlank() && !editMode) {
            val digits = typed.filter { it.isDigit() }
            val snapshot = synchronized(allContacts) { allContacts.toList() }
            val seen = mutableSetOf<String>()
            val matches = snapshot.mapNotNull { (name, number) ->
                val nameDigits = t9(name)
                val numDigits = number.filter { it.isDigit() }
                val rank = when {
                    digits.isNotEmpty() && nameDigits.startsWith(digits) -> 0
                    digits.isNotEmpty() && nameDigits.contains(digits) -> 1
                    digits.isNotEmpty() && numDigits.contains(digits) -> 2
                    else -> return@mapNotNull null
                }
                Triple(rank, name, number)
            }.sortedWith(compareBy({ it.first }, { it.second.lowercase() }))

            var shownMatches = 0
            for ((_, name, number) in matches) {
                if (shownMatches >= 60) break
                val key = number.filter { it.isDigit() }.takeLast(10)
                if (!seen.add(key)) continue
                recentsBox.addView(contactRow(name, number, typed))
                shownMatches++
            }
            if (matches.isEmpty()) {
                recentsBox.addView(TextView(this).apply {
                    text = "No matching contacts"
                    textSize = 16f
                    setTextColor(Color.parseColor("#9AA09A"))
                    setPadding(dp(20), dp(20), 0, 0)
                })
            }
            return
        }
        appendRecents()
    }

    private fun appendRecents() {
        if (!::recentsBox.isInitialized) return
        if (::numberInput.isInitialized && numberInput.text.isNotBlank() && !editMode) return
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        var added = 0
        while (recentsRendered < recentEntries.size &&
            recentsRendered < 500 && added < 40) {
            val entry = recentEntries[recentsRendered]
            val label = dayLabel(entry.date)
            if (label != lastDayRendered) {
                lastDayRendered = label
                recentsBox.addView(TextView(this).apply {
                    text = label; textSize = 14f
                    setTextColor(Color.parseColor("#9AA09A"))
                    setPadding(dp(20), dp(16), 0, dp(4))
                })
            }
            val missed = entry.type == CallLog.Calls.MISSED_TYPE
            val arrow = when (entry.type) {
                CallLog.Calls.OUTGOING_TYPE -> "↗ "
                CallLog.Calls.MISSED_TYPE -> "↙ "
                else -> "↘ "
            }
            var editCheckBox: CheckBox? = null
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(10), dp(14), dp(10))
                foreground = ripple()
                setOnClickListener {
                    if (editMode) {
                        buzz()
                        editCheckBox?.let { it.isChecked = !it.isChecked }
                    } else if (clickAllowed()) makeCall(entry.number)
                }
                setOnLongClickListener {
                    if (!editMode) showDetail(entry.name, entry.number, entry.ids, this)
                    true
                }
            }
            if (editMode) {
                editCheckBox = CheckBox(this).apply {
                    isChecked = selectedIds.containsAll(entry.ids)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedIds.addAll(entry.ids)
                        else selectedIds.removeAll(entry.ids.toSet())
                        deleteBar.text = "Delete (${selectedIds.size})"
                    }
                }
                row.addView(editCheckBox)
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val title = if (entry.name.isNullOrBlank()) entry.number else entry.name
            texts.addView(TextView(this).apply {
                text = if (entry.ids.size > 1) "$title (${entry.ids.size})" else title
                textSize = 18f
                setTextColor(if (missed) Color.parseColor("#EF4444") else Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            })
            texts.addView(TextView(this).apply {
                text = arrow + entry.number
                textSize = 14f; setTextColor(Color.parseColor("#9AA09A"))
            })
            row.addView(texts)
            row.addView(TextView(this).apply {
                text = fmt.format(Date(entry.date)); textSize = 14f
                setTextColor(Color.parseColor("#9AA09A"))
            })
            if (!editMode) row.addView(callIcon(entry.number))
            recentsBox.addView(row)
            recentsRendered++
            added++
        }
    }

    override fun onResume() {
        super.onResume()
        if (::recentsBox.isInitialized && !showingContacts && !editMode) loadRecents()
        if (::contactsBox.isInitialized) ensureContacts()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "tel") numberInput.text = data.schemeSpecificPart ?: ""
    }

    private fun requestDefaultDialer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(Context.ROLE_SERVICE) as RoleManager
            if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                startActivityForResult(
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER), 200
                )
            } else {
                Toast.makeText(this, "Already the default phone app", Toast.LENGTH_SHORT).show()
            }
        } else {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            @Suppress("DEPRECATION")
            startActivity(telecom.createManageBlockedNumbersIntent())
        }
    }

    private fun askPermissions() {
        val perms = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.VIBRATE
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            perms.add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }

    private fun makeCall(number: String) {
        if (number.isBlank()) {
            Toast.makeText(this, "Enter a number first", Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED) {
            try {
                val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                val uri = Uri.fromParts("tel", number, null)
                val screen = Intent(this, InCallActivity::class.java)
                startActivity(screen)
                telecom.placeCall(uri, Bundle())
            } catch (e: Exception) {
                Toast.makeText(this, "Unable to place call", Toast.LENGTH_SHORT).show()
            }
        } else askPermissions()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { toneGenerator?.release() } catch (e: Exception) {}
        toneGenerator = null
    }
}
