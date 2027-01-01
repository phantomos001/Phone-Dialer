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
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*
import android.media.AudioManager
import android.media.ToneGenerator
import android.view.WindowManager

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: EditText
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
    private var toneGenerator: ToneGenerator? = null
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
    private var filteredContacts: List<Pair<String, String>> = emptyList()

    private data class Entry(
        val name: String?,
        val number: String,
        val date: Long,
        val ids: List<Long>,
        val type: Int
    )
    private val recentEntries = mutableListOf<Entry>()
    private val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun clickAllowed(): Boolean = System.currentTimeMillis() - lastSwipeEnd > 250
    private fun dots() = "•••"
    private fun ripple(): android.graphics.drawable.Drawable {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return ContextCompat.getDrawable(this, tv.resourceId) ?: GradientDrawable()
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(12)
            }
        } catch (_: Exception) {}
    }

    private fun tick() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(6, 80))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(6)
            }
        } catch (_: Exception) {}
    }

    private fun playDtmfTone(key: String) {
        val tone = when (key) {
            "1" -> ToneGenerator.TONE_DTMF_1
            "2" -> ToneGenerator.TONE_DTMF_2
            "3" -> ToneGenerator.TONE_DTMF_3
            "4" -> ToneGenerator.TONE_DTMF_4
            "5" -> ToneGenerator.TONE_DTMF_5
            "6" -> ToneGenerator.TONE_DTMF_6
            "7" -> ToneGenerator.TONE_DTMF_7
            "8" -> ToneGenerator.TONE_DTMF_8
            "9" -> ToneGenerator.TONE_DTMF_9
            "0" -> ToneGenerator.TONE_DTMF_0
            "*" -> ToneGenerator.TONE_DTMF_S
            "#" -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        try {
            if (toneGenerator == null) {
                toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
            }
            toneGenerator?.startTone(tone, 120)
        } catch (_: Exception) {}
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
                if (!swiping && Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > dp(24)) {
                    swiping = true
                }
                if (swiping) {
                    val w = pageWidth()
                    val base = if (showingContacts) -w.toFloat() else 0f
                    val pos = (base + dx).coerceIn(-w.toFloat(), w.toFloat())
                    recentsScroll.translationX = pos
                    contactsScroll.translationX = pos + w
                    recentsScroll.alpha = 1f - Math.abs(pos) / w * 0.25f
                    contactsScroll.alpha = 1f - Math.abs(pos + w) / w * 0.25f
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swiping) {
                    swiping = false
                    lastSwipeEnd = System.currentTimeMillis()
                    val dx = ev.x - touchDownX
                    if (dx < -dp(80) && !showingContacts) selectTab(true)
                    else if (dx > dp(80) && showingContacts) selectTab(false)
                    else animatePages(showingContacts)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun pageWidth(): Int = resources.displayMetrics.widthPixels

    private fun animatePages(contacts: Boolean) {
        val w = pageWidth().toFloat()
        recentsScroll.animate().cancel()
        contactsScroll.animate().cancel()
        recentsScroll.animate().translationX(if (contacts) -w else 0f)
            .alpha(1f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
        contactsScroll.animate().translationX(if (contacts) 0f else w)
            .alpha(1f).setDuration(240).setInterpolator(DecelerateInterpolator()).start()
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
        if (!showingContacts && dy > 0) appendRecents()
    }
    pages.addView(recentsScroll)

    contactsScroll = ScrollView(this).apply {
        setBackgroundColor(Color.BLACK)
        layoutParams = LinearLayout.LayoutParams(-1, -1)
        translationX = pageWidth().toFloat()
        alpha = 0f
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
        if (child != null && y + contactsScroll.height >= child.height - dp(220)) {
            appendContacts()
        }
    }
    pages.addView(contactsScroll)
    root.addView(pages)

    deleteBar = TextView(this).apply {
        text = "Delete (0)"; textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#EF4444")); cornerRadius = dp(18).toFloat()
        }
        setPadding(0, dp(14), 0, dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(6), dp(6), dp(6), dp(6))
        }
        visibility = View.GONE
        setOnClickListener {
            try {
                if (selectedIds.isNotEmpty()) {
                    val ids = selectedIds.joinToString(",")
                    val deleted = contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "_id IN ($ids)", null
                    )
                    Toast.makeText(this@MainActivity, "Deleted $deleted", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Set this app as default phone app first", Toast.LENGTH_LONG).show()
            }
            selectedIds.clear()
            editMode = false
            editBtn.text = "Edit"
            showSheet()
            loadRecents()
        }
    }
    root.addView(deleteBar)

    sheet = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#141814"))
            cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f, dp(24).toFloat(), dp(24).toFloat())
        }
        setPadding(dp(24), dp(10), dp(24), dp(24))
        layoutParams = FrameLayout.LayoutParams(-1, -2).apply {
            gravity = Gravity.BOTTOM
        }
    }
    sheet.addView(View(this).apply {
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#4B5563")); cornerRadius = dp(2).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10)
        }
    })

    numberInput = EditText(this).apply {
        textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        minHeight = dp(44); background = null; setPadding(0, dp(4), 0, dp(8))
        setSingleLine(true)
    }
    sheet.addView(numberInput)

    val keys = listOf(
        "1" to "", "2" to "ABC", "3" to "DEF",
        "4" to "GHI", "5" to "JKL", "6" to "MNO",
        "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
        "*" to ",", "0" to "+", "#" to "⌫"
    )
    for (row in keys.chunked(3)) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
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
                    if (k == "#") {
                        val t = numberInput.text.toString()
                        if (t.isNotEmpty()) {
                            numberInput.setText(t.dropLast(1))
                            numberInput.setSelection(numberInput.text.length)
                            renderRecents()
                        }
                    } else {
                        playDtmfTone(k)
                        numberInput.append(k)
                        renderRecents()
                    }
                }
                setOnLongClickListener {
                    if (k == "0") {
                        numberInput.append("+")
                        renderRecents()
                    } else if (k == "#") {
                        numberInput.setText("")
                        renderRecents()
                    }
                    true
                }
            }
            cell.addView(TextView(this).apply {
                text = k; textSize = 32f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            })
            cell.addView(TextView(this).apply {
                text = sub; textSize = 11f
                setTextColor(Color.parseColor("#B9BEB9")); gravity = Gravity.CENTER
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
        text = dots(); textSize = 13f
        setTextColor(Color.parseColor("#9AA09A"))
        setLineSpacing(0f, 0.85f)
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        gravity = Gravity.CENTER
        foreground = ripple()
        setOnClickListener { hideSheet() }
    })
    bottom.addView(TextView(this).apply {
        text = "📞"; textSize = 26f
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#22C55E"))
        }
        setPadding(dp(20), dp(12), dp(20), dp(12))
        layoutParams = LinearLayout.LayoutParams(-2, -2)
        setOnClickListener {
            buzz()
            val typed = numberInput.text.toString()
            if (typed.isBlank()) {
                val last = recentEntries.firstOrNull()
                if (last != null) makeCall(last.number)
            } else makeCall(typed)
        }
    })
    bottom.addView(TextView(this).apply {
        text = "⌫"; textSize = 26f
        setTextColor(Color.WHITE)
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        gravity = Gravity.CENTER
        foreground = ripple()
        setOnClickListener {
            val t = numberInput.text.toString()
            if (t.isNotEmpty()) {
                numberInput.setText(t.dropLast(1))
                numberInput.setSelection(numberInput.text.length)
                renderRecents()
            }
        }
        setOnLongClickListener {
            numberInput.setText("")
            renderRecents()
            true
        }
    })
    sheet.addView(bottom)
    frame.addView(sheet)

    fab = TextView(this).apply {
        text = dots(); textSize = 13f
        setLineSpacing(0f, 0.85f)
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#9AA09A"))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2E332E"))
        }
        layoutParams = FrameLayout.LayoutParams(dp(54), dp(54)).apply {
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

    Thread {
        loadContacts()
        runOnUiThread {
            showContacts(searchBox.text.toString())
            if (numberInput.text.isNotBlank()) renderRecents()
        }
    }.start()
    }
    private fun ensureContacts() {
    val empty = synchronized(allContacts) { allContacts.isEmpty() }
    if (empty) {
        Thread {
            loadContacts()
            runOnUiThread {
                showContacts(searchBox.text.toString())
                if (numberInput.text.isNotBlank()) renderRecents()
            }
        }.start()
    }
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
    val statusBarH = resources.getIdentifier("status_bar_height", "dimen", "android")
        .let { if (it > 0) resources.getDimensionPixelSize(it) else dp(28) }
    val location = IntArray(2)
    anchor?.getLocationOnScreen(location)
    val anchorY = if (anchor != null) location[1] else screenH / 2
    val menuHeight = dp(4 * 46 + 16)
    val previewHeight = dp(68)
    val menuTop = statusBarH + dp(58)
    val menuAbove = anchorY + previewHeight + menuHeight + dp(16) > screenH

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
            setColor(Color.parseColor("#1C211C"))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), Color.parseColor("#2E332E"))
        }
        setPadding(dp(14), dp(10), dp(14), dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            if (menuAbove) topMargin = dp(8) else bottomMargin = dp(8)
        }
    }

    val title = if (name.isNullOrBlank()) number else name
    val initial = (title.firstOrNull() ?: '#').uppercase()
    preview.addView(TextView(this).apply {
        text = initial; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#2563EB"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginEnd = dp(12)
        }
    })

    val previewTexts = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
    }
    previewTexts.addView(TextView(this).apply {
        text = title; textSize = 16f; setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
    })
    if (!name.isNullOrBlank()) {
        previewTexts.addView(TextView(this).apply {
            text = number; textSize = 13f; setTextColor(Color.parseColor("#9AA09A"))
        })
    }
    preview.addView(previewTexts)

    val actions = mutableListOf<() -> Unit>()
    var selectedIndex = -1
    var fingerOutside = false

    val highlight = View(this).apply {
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#2E332E"))
            cornerRadius = dp(12).toFloat()
        }
        layoutParams = FrameLayout.LayoutParams(-1, dp(42)).apply {
            setMargins(dp(8), dp(8), dp(8), 0)
        }
        alpha = 0f
    }

    val optionsBox = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(0), dp(8), dp(0), dp(8))
    }

    val box = FrameLayout(this).apply {
        isClickable = true
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#141814"))
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), Color.parseColor("#2E332E"))
        }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
            if (menuAbove) topMargin = dp(8) else bottomMargin = dp(8)
        }
    }

    fun option(label: String, color: Int = Color.WHITE, action: () -> Unit) {
        actions.add(action)
        optionsBox.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(color)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            layoutParams = LinearLayout.LayoutParams(-1, dp(42))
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
        if (showingContacts) selectTab(false)
        numberInput.setText(number)
        renderRecents()
        showSheet()
    }
    option("Add to Blocklist") {
        try {
            if (BlockedNumberContract.canCurrentUserBlockNumbers(this)) {
                Toast.makeText(this, "Set this app as the default phone app first", Toast.LENGTH_LONG).show()
            } else {
                val values = ContentValues().apply {
                    put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
                }
                contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
                Toast.makeText(this, "Added to blocklist", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to block number", Toast.LENGTH_LONG).show()
        }
    }
    if (ids.isNotEmpty()) {
        option("Delete", Color.parseColor("#EF4444")) {
            try {
                contentResolver.delete(
                    CallLog.Calls.CONTENT_URI,
                    "_id IN (${ids.joinToString(",")})",
                    null
                )
                Toast.makeText(this, "Deleted from call log", Toast.LENGTH_SHORT).show()
                loadRecents()
            } catch (e: Exception) {
                Toast.makeText(this, "Set this app as the default phone app first", Toast.LENGTH_LONG).show()
            }
        }
    }
        fun stretchBox(downward: Boolean) {
        if (box.height == 0) return
        box.pivotX = box.width / 2f
        box.pivotY = if (downward) 0f else box.height.toFloat()
        box.animate().cancel()
        box.animate()
            .scaleY(1.05f).scaleX(0.985f)
            .setDuration(150).setInterpolator(DecelerateInterpolator())
            .withEndAction {
                box.animate().scaleY(1f).scaleX(1f)
                    .setDuration(220).setInterpolator(OvershootInterpolator(2f))
                    .start()
            }.start()
    }

    fun moveHighlight(index: Int, animate: Boolean) {
        val targetY = dp(8) + dp(46) * index
        val downward = targetY > highlight.translationY
        if (animate) {
            highlight.animate().cancel()
            highlight.animate().translationY(targetY.toFloat())
                .setDuration(110).setInterpolator(DecelerateInterpolator()).start()
        } else {
            highlight.translationY = targetY.toFloat()
        }
        highlight.alpha = 1f
        val distance = Math.abs(targetY - highlight.translationY)
        if (distance > dp(90)) {
            val stretch = 1f + (distance / dp(800)).coerceAtMost(0.12f)
            highlight.animate()
                .translationY(targetY.toFloat())
                .scaleY(stretch).alpha(1f)
                .setDuration(170)
                .setInterpolator(OvershootInterpolator(1.4f))
                .withEndAction {
                    highlight.animate().scaleY(1f).setDuration(180)
                        .setInterpolator(OvershootInterpolator(2f)).start()
                }.start()
        }
    }

    optionsBox.addView(highlight)
    optionsBox.addView(box)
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
        setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        val yPos = if (menuAbove) {
            (anchorY - menuHeight - dp(16)).coerceAtLeast(statusBarH + dp(20))
        } else {
            anchorY.coerceAtMost(screenH - menuHeight - dp(40))
        }
        attributes = attributes.apply {
            x = dp(16); y = yPos
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            attributes.blurBehindRadius = dp(30)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            attributes.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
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
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(300)
            .setInterpolator(OvershootInterpolator(1.2f))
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
                    .setInterpolator(OvershootInterpolator(2.2f)).start()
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
                box.animate().scaleY(1f).scaleX(1f).setDuration(150).start()
                fingerOutside = false
                true
            }
            else -> true
        }
    }
}

private fun hideSheet() {
    if (sheetHidden || sheetAnimating) return
    sheetHidden = true
    sheetAnimating = true
    fab.visibility = View.GONE
    sheet.animate().translationY(sheet.height.toFloat())
        .setDuration(240).setInterpolator(DecelerateInterpolator())
        .withEndAction {
            sheet.visibility = View.GONE
            sheetAnimating = false
            if (!editMode) fab.visibility = View.VISIBLE
        }.start()
}

private fun showSheet() {
    if (!sheetHidden && sheet.visibility == View.VISIBLE) return
    sheetHidden = false
    sheetAnimating = true
    fab.visibility = View.GONE
    sheet.visibility = View.VISIBLE
    sheet.translationY = sheet.height.toFloat()
    sheet.animate().translationY(0f)
        .setDuration(260).setInterpolator(DecelerateInterpolator())
        .withEndAction { sheetAnimating = false }.start()
}

private fun selectTab(contacts: Boolean) {
    showingContacts = contacts
    editMode = false
    editBtn.text = "Edit"
    deleteBar.visibility = View.GONE
    phoneTabText.setTextColor(if (!contacts) Color.parseColor("#3B82F6") else Color.parseColor("#9AA09A"))
    contactsTabText.setTextColor(if (contacts) Color.parseColor("#3B82F6") else Color.parseColor("#9AA09A"))
    phoneLine.setBackgroundColor(if (!contacts) Color.parseColor("#3B82F6") else Color.TRANSPARENT)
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
        setTextColor(if (selected) Color.parseColor("#3B82F6") else Color.parseColor("#9AA09A"))
        setPadding(0, dp(8), 0, dp(6))
    })
    box.addView(View(this).apply {
        setBackgroundColor(if (selected) Color.parseColor("#3B82F6") else Color.TRANSPARENT)
        layoutParams = LinearLayout.LayoutParams(dp(28), dp(3)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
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
    } catch (_: Exception) {}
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
        setSpan(ForegroundColorSpan(Color.parseColor("#3B82F6")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
        setSpan(ForegroundColorSpan(Color.parseColor("#3B82F6")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
        text = letter; textSize = 20f
        setTextColor(Color.WHITE); gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(colors[Math.abs(name.hashCode()) % colors.size]))
        }
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            rightMargin = dp(14)
        }
    })
    val texts = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
    }
    texts.addView(TextView(this).apply {
        text = highlightedName(name, typed); textSize = 17f; setTextColor(Color.WHITE)
    })
    texts.addView(TextView(this).apply {
        text = highlightedNumber(number, typed)
        textSize = 14f; setTextColor(Color.parseColor("#9AA09A"))
    })
    row.addView(texts)
    row.addView(callIcon(number))
    return row
}

private fun showContacts(query: String) {
    val snapshot = synchronized(allContacts) { allContacts.toList() }
    filteredContacts = if (query.isBlank()) snapshot else snapshot.filter {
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
            setPadding(dp(20), dp(20), dp(20), dp(20))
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
                text = letter; textSize = 13f
                setTextColor(Color.parseColor("#3B82F6"))
                setPadding(dp(20), dp(14), dp(20), dp(4))
            })
        }
        contactsBox.addView(contactRow(name, number, searchBox.text.toString()))
        contactsRendered++
        added++
    }
}
    private fun loadRecents() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED) return
        try {
            val cursor = contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.DATE,
                    CallLog.Calls._ID,
                    CallLog.Calls.TYPE
                ),
                null, null, CallLog.Calls.DATE + " DESC"
            ) ?: return
            recentEntries.clear()
            var total = 0
            while (cursor.moveToNext() && total < 500) {
                val name = cursor.getString(0)
                val number = cursor.getString(1) ?: continue
                val date = cursor.getLong(2)
                val id = cursor.getLong(3)
                val type = cursor.getInt(4)
                val last = recentEntries.lastOrNull()
                if (last != null && last.number == number && last.type == type &&
                    Math.abs(last.date - date) < 180000) {
                    recentEntries[recentEntries.lastIndex] = last.copy(ids = last.ids + id)
                } else {
                    recentEntries.add(Entry(name, number, date, listOf(id), type))
                }
                total++
            }
            cursor.close()
            renderRecents()
        } catch (_: Exception) {}
    }

    private fun dayLabel(date: Long): String {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
        cal.timeInMillis = date
        val day = cal.get(Calendar.DAY_OF_YEAR) to cal.get(Calendar.YEAR)
        return when {
            day == today -> "Today"
            day == (today.first - 1) to today.second -> "Yesterday"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(date))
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
            }.sortedWith(compareBy({ it.first }, { it.second }))
                .filter { seen.add(it.third) }

            var showMatches = 0
            for ((_, name, number) in matches) {
                if (showMatches >= 60) break
                recentsBox.addView(contactRow(name, number, typed))
                showMatches++
            }
            if (matches.isEmpty()) {
                recentsBox.addView(TextView(this).apply {
                    text = "No matching contacts"
                    textSize = 16f; setTextColor(Color.parseColor("#9AA09A"))
                    setPadding(dp(20), dp(20), dp(20), dp(20))
                })
            }
            return
        }
        appendRecents()
    }

    private fun appendRecents() {
        if (!::recentsBox.isInitialized) return
        if (::numberInput.isInitialized && numberInput.text.isNotBlank()) return
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        var added = 0
        while (recentsRendered < recentEntries.size && recentsRendered < 500 && added < 40) {
            val entry = recentEntries[recentsRendered]
            val label = dayLabel(entry.date)
            if (label != lastDayRendered) {
                lastDayRendered = label
                recentsBox.addView(TextView(this).apply {
                    text = label; textSize = 13f
                    setTextColor(Color.parseColor("#3B82F6"))
                    setPadding(dp(20), dp(16), dp(20), dp(4))
                })
            }
            val missed = entry.type == CallLog.Calls.MISSED_TYPE
            val arrow = when (entry.type) {
                CallLog.Calls.OUTGOING_TYPE -> "↗ "
                CallLog.Calls.MISSED_TYPE -> "↙ "
                else -> "↘ "
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(10), dp(14), dp(10))
                foreground = ripple()
                setOnClickListener {
                    if (!editMode && clickAllowed()) makeCall(entry.number)
                }
                setOnLongClickListener {
                    if (!editMode) showDetail(entry.name, entry.number, entry.ids, this)
                    true
                }
            }
            if (editMode) {
                row.addView(CheckBox(this).apply {
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedIds.addAll(entry.ids)
                        else selectedIds.removeAll(entry.ids.toSet())
                        deleteBar.text = "Delete (${selectedIds.size})"
                    }
                })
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
        if (data.scheme == "tel") numberInput.setText(data.schemeSpecificPart ?: "")
    }

    private fun isDefaultDialer(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(Context.ROLE_SERVICE) as RoleManager
            rm.isRoleHeld(RoleManager.ROLE_DIALER)
        } else {
            val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.defaultDialerPackage == packageName
        }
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
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }

    // FIXED: Default dialer hone par TelecomManager.placeCall() use karega
    private fun makeCall(number: String) {
        if (number.isBlank()) {
            Toast.makeText(this, "Enter a number first", Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED) {
            askPermissions()
            return
        }
        val uri = Uri.parse("tel:${Uri.encode(number)}")
        try {
            if (isDefaultDialer()) {
                val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                val extras = Bundle().apply {
                    putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, false)
                }
                telecom.placeCall(uri, extras)
            } else {
                val intent = Intent(Intent.ACTION_CALL, uri).apply {
                    val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                    val pkg = tm.defaultDialerPackage
                    if (!pkg.isNullOrEmpty()) setPackage(pkg)
                }
                startActivity(intent)
            }
        } catch (e: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_CALL, uri))
            } catch (ex: Exception) {
                Toast.makeText(this, "Unable to call: ${ex.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        toneGenerator?.release()
        toneGenerator = null
    }
}
