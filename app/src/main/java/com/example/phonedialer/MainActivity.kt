package com.example.phonedialer

import android.Manifest
import android.app.AlertDialog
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
import android.telecom.VideoProfile
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RowItem(
    val name: String,
    val number: String,
    val sub: String,
    val id: Long
)

class MainActivity : AppCompatActivity() {

    private lateinit var listView: ListView
    private lateinit var dialDisplay: TextView
    private lateinit var dialBox: LinearLayout
    private lateinit var listBox: LinearLayout
    private lateinit var searchBox: EditText
    private lateinit var titleText: TextView
    private lateinit var editBar: LinearLayout
    private lateinit var editCountText: TextView
    private val tabButtons = mutableListOf<TextView>()

    private var currentTab = 0
    private var dialedNumber = ""
    private var editMode = false
    private val selectedIds = mutableSetOf<Long>()
    private var rows = listOf<RowItem>()
    private var toneGenerator: ToneGenerator? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun ripple(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
        return ContextCompat.getDrawable(this, tv.resourceId)
    }

    private fun buzz() {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(18, 90))
            } else {
                @Suppress("DEPRECATION") v.vibrate(18)
            }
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

    private fun hasPermission(p: String): Boolean {
        return ContextCompat.checkSelfPermission(this, p) ==
            PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0A1B2E")
        window.navigationBarColor = Color.parseColor("#04141F")

        val needed = mutableListOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = needed.filter { !hasPermission(it) }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
        requestDefaultDialer()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    Color.parseColor("#0D1530"),
                    Color.parseColor("#0A1B2E"),
                    Color.parseColor("#06303A"),
                    Color.parseColor("#04141F")
                )
            )
            setPadding(dp(18), dp(30), dp(18), dp(10))
        }

        titleText = TextView(this).apply {
            text = "Phone"
            textSize = 27f; setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(titleText)

        editBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, dp(4))
        }
        editBar.addView(TextView(this).apply {
            text = "Cancel"; textSize = 15f
            setTextColor(Color.parseColor("#8AB4F8"))
            setPadding(dp(8), dp(8), dp(16), dp(8))
            foreground = ripple()
            setOnClickListener { exitEditMode() }
        })
        editCountText = TextView(this).apply {
            text = "0 selected"; textSize = 15f; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        editBar.addView(editCountText)
        editBar.addView(TextView(this).apply {
            text = "Delete"; textSize = 15f
            setTextColor(Color.parseColor("#F87171"))
            setPadding(dp(16), dp(8), dp(8), dp(8))
            foreground = ripple()
            setOnClickListener { deleteSelected() }
        })
        root.addView(editBar)

        searchBox = EditText(this).apply {
            hint = "Search contacts"
            setHintTextColor(Color.parseColor("#7C8DA6"))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#26303F"))
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.parseColor("#3D4A5C"))
            }
            setPadding(dp(18), dp(11), dp(18), dp(11))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(14)
                bottomMargin = dp(10)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                    if (currentTab != 0) loadTab()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(searchBox)

        listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        listView = ListView(this).apply {
            divider = null
            setBackgroundColor(Color.TRANSPARENT)
            overScrollMode = View.OVER_SCROLL_ALWAYS
            layoutParams = LinearLayout.LayoutParams(-1, -1)
        }
        listBox.addView(listView)
        root.addView(listBox)

        dialBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            visibility = View.GONE
        }
        root.addView(dialBox)
        buildDialPad()

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        }
        val tabs = listOf("Keypad", "Recents", "Contacts", "Favourites")
        tabs.forEachIndexed { index, label ->
            val btn = TextView(this).apply {
                text = label; textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                foreground = ripple()
                setOnClickListener {
                    buzz()
                    currentTab = index
                    exitEditMode()
                    loadTab()
                }
            }
            tabButtons.add(btn)
            nav.addView(btn)
        }
        root.addView(nav)
        setContentView(root)

        handleDialIntent(intent)
        loadTab()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDialIntent(intent)
    }

    private fun handleDialIntent(intent: Intent?) {
        val data = intent?.dataString ?: return
        if (data.startsWith("tel:")) {
            dialedNumber = Uri.decode(data.removePrefix("tel:"))
            currentTab = 0
            updateDialDisplay()
            loadTab()
        }
    }

    private fun requestDefaultDialer() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                    !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                    startActivityForResult(
                        rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), 200
                    )
                }
            }
        } catch (e: Exception) {}
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadTab()
    }

    override fun onResume() {
        super.onResume()
        loadTab()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { toneGenerator?.release() } catch (e: Exception) {}
    }
        private fun buildDialPad() {
        dialDisplay = TextView(this).apply {
            textSize = 34f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            minHeight = dp(52)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        dialBox.addView(dialDisplay)

        val keys = listOf(
            "1" to "", "2" to "ABC", "3" to "DEF",
            "4" to "GHI", "5" to "JKL", "6" to "MNO",
            "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
            "*" to "", "0" to "+", "#" to ""
        )
        for (chunk in keys.chunked(3)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            for ((key, letters) in chunk) {
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, dp(68), 1f)
                    foreground = ripple()
                    setOnClickListener {
                        buzz()
                        playDialTone(key[0])
                        dialedNumber += key
                        updateDialDisplay()
                    }
                    if (key == "0") {
                        setOnLongClickListener {
                            buzz()
                            playDialTone('+')
                            dialedNumber += "+"
                            updateDialDisplay()
                            true
                        }
                    }
                }
                box.addView(TextView(this).apply {
                    text = key; textSize = 29f; setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                })
                box.addView(TextView(this).apply {
                    text = letters; textSize = 10f
                    setTextColor(Color.parseColor("#8FA0B3"))
                    gravity = Gravity.CENTER
                    letterSpacing = 0.18f
                })
                row.addView(box)
            }
            dialBox.addView(row)
        }

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        actionRow.addView(circleButton("▣", "#26303F") {
            if (dialedNumber.isNotBlank()) showEditBeforeCalling(dialedNumber)
        })
        actionRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), 1)
        })
        actionRow.addView(circleButton("☎", "#22C55E") {
            if (dialedNumber.isNotBlank()) makeCall(dialedNumber, false)
        })
        actionRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), 1)
        })
        actionRow.addView(circleButton("⌫", "#26303F") {
            if (dialedNumber.isNotEmpty()) {
                buzz()
                dialedNumber = dialedNumber.dropLast(1)
                updateDialDisplay()
            }
        }.apply {
            setOnLongClickListener {
                dialedNumber = ""
                updateDialDisplay()
                true
            }
        })
        dialBox.addView(actionRow)

        dialBox.addView(TextView(this).apply {
            text = "Video call"
            textSize = 14f; setTextColor(Color.parseColor("#8AB4F8"))
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(8))
            foreground = ripple()
            setOnClickListener {
                if (dialedNumber.isNotBlank()) makeCall(dialedNumber, true)
            }
        })
        updateDialDisplay()
    }

    private fun circleButton(
        label: String,
        color: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label; textSize = 22f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor(color)); shape = GradientDrawable.OVAL
            }
            layoutParams = LinearLayout.LayoutParams(dp(62), dp(62))
            foreground = ripple()
            setOnClickListener { buzz(); onClick() }
        }
    }

    private fun updateDialDisplay() {
        if (::dialDisplay.isInitialized) {
            dialDisplay.text = dialedNumber
        }
    }

    private fun makeCall(number: String, video: Boolean) {
        try {
            val tm = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            val uri = Uri.fromParts("tel", number, null)
            val extras = Bundle()
            if (video) {
                extras.putInt(
                    TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE,
                    VideoProfile.STATE_BIDIRECTIONAL
                )
            }
            tm.placeCall(uri, extras)
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to place call", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadTab() {
        tabButtons.forEachIndexed { index, btn ->
            val active = index == currentTab
            btn.setTextColor(
                if (active) Color.parseColor("#5EEAD4")
                else Color.parseColor("#8FA0B3")
            )
            btn.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
        titleText.text = when (currentTab) {
            0 -> "Phone"
            1 -> "Recents"
            2 -> "Contacts"
            else -> "Favourites"
        }
        searchBox.visibility = if (currentTab == 0) View.GONE else View.VISIBLE
        dialBox.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
        listBox.visibility = if (currentTab == 0) View.GONE else View.VISIBLE
        if (currentTab == 0) return

        rows = when (currentTab) {
            1 -> loadRecents()
            2 -> loadContacts()
            else -> loadFavourites()
        }
        val query = searchBox.text.toString().trim().lowercase()
        if (query.isNotEmpty()) {
            rows = rows.filter {
                it.name.lowercase().contains(query) || it.number.contains(query)
            }
        }
        listView.adapter = RowAdapter()
    }

    private fun loadRecents(): List<RowItem> {
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val result = mutableListOf<RowItem>()
        try {
            val cursor = contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.DATE,
                    CallLog.Calls.TYPE
                ),
                null, null,
                CallLog.Calls.DATE + " DESC"
            )
            val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
            if (cursor != null) {
                while (cursor.moveToNext() && result.size < 200) {
                    val id = cursor.getLong(0)
                    val number = cursor.getString(1) ?: ""
                    val name = cursor.getString(2)
                    val date = cursor.getLong(3)
                    val type = cursor.getInt(4)
                    val kind = when (type) {
                        CallLog.Calls.INCOMING_TYPE -> "Incoming"
                        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                        CallLog.Calls.MISSED_TYPE -> "Missed"
                        CallLog.Calls.REJECTED_TYPE -> "Rejected"
                        else -> "Call"
                    }
                    result.add(
                        RowItem(
                            name?.takeIf { it.isNotBlank() } ?: number,
                            number,
                            "$kind  •  ${fmt.format(Date(date))}",
                            id
                        )
                    )
                }
                cursor.close()
            }
        } catch (e: Exception) {}
        return result
    }

    private fun loadContacts(): List<RowItem> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val result = mutableListOf<RowItem>()
        try {
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null, null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            if (cursor != null) {
                while (cursor.moveToNext() && result.size < 500) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1) ?: ""
                    val number = cursor.getString(2) ?: ""
                    if (number.isNotBlank()) {
                        result.add(RowItem(name, number, number, id))
                    }
                }
                cursor.close()
            }
        } catch (e: Exception) {}
        return result.distinctBy { it.number }
    }

    private fun favouriteNumbers(): MutableSet<String> {
        val prefs = getSharedPreferences("phone", Context.MODE_PRIVATE)
        return prefs.getStringSet("favourites", emptySet())?.toMutableSet()
            ?: mutableSetOf()
    }

    private fun loadFavourites(): List<RowItem> {
        val favs = favouriteNumbers()
        return loadContacts().filter { favs.contains(it.number) }
    }
        inner class RowAdapter : ArrayAdapter<RowItem>(
        this, 0, rows
    ) {
        override fun getView(
            position: Int,
            convertView: View?,
            parent: ViewGroup
        ): View {
            val item = rows[position]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(4), dp(10))
                background = GradientDrawable().apply {
                    setColor(
                        Color.parseColor(
                            if (editMode && selectedIds.contains(item.id))
                                "#1E3A4C" else "#00000000"
                        )
                    )
                    cornerRadius = dp(16).toFloat()
                }
                foreground = ripple()
            }

            val check = CheckBox(this@MainActivity).apply {
                isChecked = selectedIds.contains(item.id)
                visibility = if (editMode) View.VISIBLE else View.GONE
                setOnClickListener { toggleSelection(item) }
            }
            row.addView(check)

            row.addView(TextView(this@MainActivity).apply {
                text = item.name.firstOrNull()?.uppercase() ?: "?"
                textSize = 18f; setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1B2A3D"))
                    shape = GradientDrawable.OVAL
                    setStroke(dp(1), Color.parseColor("#3D5A6E"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            })

            val texts = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            texts.addView(TextView(this@MainActivity).apply {
                text = item.name
                textSize = 16.5f; setTextColor(Color.WHITE)
                maxLines = 1
            })
            texts.addView(TextView(this@MainActivity).apply {
                text = item.sub
                textSize = 13f; setTextColor(Color.parseColor("#8FA0B3"))
                maxLines = 1
                setPadding(0, dp(2), 0, 0)
            })
            row.addView(texts)

            row.addView(TextView(this@MainActivity).apply {
                text = "☎"
                textSize = 17f; setTextColor(Color.parseColor("#5EEAD4"))
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(6), dp(10))
                foreground = ripple()
                visibility = if (editMode) View.GONE else View.VISIBLE
                setOnClickListener { makeCall(item.number, false) }
            })

            row.addView(TextView(this@MainActivity).apply {
                text = "⋮"
                textSize = 20f; setTextColor(Color.parseColor("#AEB9C6"))
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                foreground = ripple()
                visibility = if (editMode) View.GONE else View.VISIBLE
                setOnClickListener { showRowMenu(item) }
            })

            row.setOnClickListener {
                if (editMode) {
                    toggleSelection(item)
                } else {
                    dialedNumber = item.number
                    currentTab = 0
                    updateDialDisplay()
                    loadTab()
                }
            }
            row.setOnLongClickListener {
                if (!editMode) {
                    buzz()
                    editMode = true
                    selectedIds.clear()
                    selectedIds.add(item.id)
                    editBar.visibility = View.VISIBLE
                    updateEditCount()
                    loadTab()
                }
                true
            }
            return row
        }
    }

    private fun toggleSelection(item: RowItem) {
        buzz()
        if (selectedIds.contains(item.id)) selectedIds.remove(item.id)
        else selectedIds.add(item.id)
        updateEditCount()
        listView.adapter = RowAdapter()
    }

    private fun updateEditCount() {
        editCountText.text = "${selectedIds.size} selected"
    }

    private fun exitEditMode() {
        editMode = false
        selectedIds.clear()
        if (::editBar.isInitialized) editBar.visibility = View.GONE
    }

    private fun deleteSelected() {
        if (selectedIds.isEmpty()) return
        buzz()
        AlertDialog.Builder(this)
            .setTitle("Delete ${selectedIds.size} item(s)?")
            .setMessage("This cannot be undone.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                try {
                    for (id in selectedIds) {
                        if (currentTab == 1) {
                            contentResolver.delete(
                                CallLog.Calls.CONTENT_URI,
                                CallLog.Calls._ID + "=?",
                                arrayOf(id.toString())
                            )
                        } else {
                            val uri = Uri.withAppendedPath(
                                ContactsContract.Contacts.CONTENT_URI,
                                id.toString()
                            )
                            contentResolver.delete(uri, null, null)
                        }
                    }
                } catch (e: Exception) {}
                exitEditMode()
                loadTab()
            }
            .show()
    }
        private fun showRowMenu(item: RowItem) {
        buzz()
        val favs = favouriteNumbers()
        val favLabel =
            if (favs.contains(item.number)) "Remove from favourites"
            else "Add to favourites"
        val options = arrayOf(
            "Call",
            "Video call",
            "Edit before calling",
            favLabel,
            "Copy number",
            "Block",
            "Delete",
            "Details"
        )
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> makeCall(item.number, false)
                    1 -> makeCall(item.number, true)
                    2 -> showEditBeforeCalling(item.number)
                    3 -> toggleFavourite(item.number)
                    4 -> copyNumber(item.number)
                    5 -> blockNumber(item.number)
                    6 -> {
                        selectedIds.clear()
                        selectedIds.add(item.id)
                        deleteSelected()
                    }
                    7 -> showDetails(item)
                }
            }
            .show()
    }

    private fun showEditBeforeCalling(number: String) {
        buzz()
        val options = arrayOf(
            "Edit number",
            "Edit contact",
            "Add contact"
        )
        AlertDialog.Builder(this)
            .setTitle(number)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        dialedNumber = number
                        currentTab = 0
                        updateDialDisplay()
                        loadTab()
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

    private fun toggleFavourite(number: String) {
        val favs = favouriteNumbers()
        if (favs.contains(number)) favs.remove(number) else favs.add(number)
        getSharedPreferences("phone", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("favourites", favs)
            .apply()
        loadTab()
    }

    private fun copyNumber(number: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("number", number))
        Toast.makeText(this, "Number copied", Toast.LENGTH_SHORT).show()
    }

    private fun blockNumber(number: String) {
        AlertDialog.Builder(this)
            .setTitle("Block $number?")
            .setMessage("Calls and messages from this number will be blocked.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Block") { _, _ ->
                try {
                    val values = ContentValues().apply {
                        put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
                    }
                    contentResolver.insert(
                        BlockedNumberContract.BlockedNumbers.CONTENT_URI, values
                    )
                    Toast.makeText(this, "Number blocked", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(
                        this,
                        "Blocking works only when Phone is the default dialer",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            .show()
    }

    private fun showDetails(item: RowItem) {
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setMessage("Number: ${item.number}\n${item.sub}")
            .setPositiveButton("OK", null)
            .show()
    }
}
