package com.example.phonedialer

import android.Manifest
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: TextView
    private lateinit var listBox: LinearLayout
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
    private val selectedIds = mutableSetOf<Long>()
    private val allContacts = mutableListOf<Pair<String, String>>()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        editBtn = TextView(this).apply {
            text = "Edit"; setTextColor(Color.parseColor("#3B82F6")); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                if (showingContacts) return@setOnClickListener
                editMode = !editMode
                selectedIds.clear()
                text = if (editMode) "Cancel" else "Edit"
                if (editMode) hideSheet() else showSheet()
                loadRecents()
            }
        }
        topBar.addView(editBtn)
        topBar.addView(TextView(this).apply {
            text = "⋮"; setTextColor(Color.parseColor("#3B82F6")); textSize = 22f
            setOnClickListener { requestDefaultDialer() }
        })
        root.addView(topBar)

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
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

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(460))
        }
        scroll.addView(listBox)
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            val dy = y - lastScrollY
            lastScrollY = y
            if (!showingContacts && !editMode && dy > 15 && y > 50) hideSheet()
        }
        root.addView(scroll)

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
                for (id in selectedIds) {
                    contentResolver.delete(
                        Uri.withAppendedPath(CallLog.Calls.CONTENT_URI, id.toString()),
                        null, null
                    )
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
                    setOnClickListener { numberInput.append(k) }
                    setOnLongClickListener {
                        if (k == "0") numberInput.append("+")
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
            text = "⠿"; textSize = 26f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener { selectTab(true) }
        })
        bottom.addView(TextView(this).apply {
            text = "📞"; textSize = 26f; gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#22C55E")); cornerRadius = dp(30).toFloat()
            }
            setPadding(0, dp(12), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1.6f)
            setOnClickListener { makeCall(numberInput.text.toString()) }
        })
        bottom.addView(TextView(this).apply {
            text = "⌫"; textSize = 26f; setTextColor(Color.parseColor("#B9BEB9")); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                val t = numberInput.text.toString()
                if (t.isNotEmpty()) numberInput.text = t.dropLast(1)
            }
            setOnLongClickListener { numberInput.text = ""; true }
        })
        sheet.addView(bottom)
        frame.addView(sheet)

        fab = TextView(this).apply {
            text = "⠿"; textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#22C55E")); shape = GradientDrawable.OVAL
            }
            layoutParams = FrameLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(28)
            }
            visibility = View.GONE
            setOnClickListener {
                if (showingContacts) selectTab(false) else showSheet()
            }
        }
        frame.addView(fab)

        setContentView(frame)
        handleIncomingIntent(intent)
        askPermissions()
        loadRecents()
        Thread { loadContacts() }.start()
    }

    private fun hideSheet() {
        if (sheetHidden || sheetAnimating) return
        sheetHidden = true
        sheetAnimating = true
        sheet.animate().translationY(sheet.height.toFloat())
            .setDuration(280).setInterpolator(DecelerateInterpolator())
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
        sheet.animate().cancel()
        sheet.visibility = View.VISIBLE
        sheet.translationY = sheet.height.toFloat()
        sheet.animate().translationY(0f)
            .setDuration(280).setInterpolator(DecelerateInterpolator())
            .withEndAction { sheetAnimating = false }.start()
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
        listBox.setPadding(0, 0, 0, if (contacts) dp(110) else dp(460))

        if (contacts) {
            hideSheet()
            if (allContacts.isEmpty()) {
                Thread {
                    loadContacts()
                    runOnUiThread { if (showingContacts) showContacts(searchBox.text.toString()) }
                }.start()
            } else showContacts(searchBox.text.toString())
        } else {
            loadRecents()
            showSheet()
        }

        listBox.animate().cancel()
        listBox.alpha = 0f
        listBox.translationX = if (contacts) dp(40).toFloat() else -dp(40).toFloat()
        listBox.animate().alpha(1f).translationX(0f)
            .setDuration(260).setInterpolator(DecelerateInterpolator()).start()
    }

    private fun tabView(name: String, selected: Boolean): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setPadding(0, dp(8), 0, 0)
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
    }

    private fun showContacts(query: String) {
        listBox.removeAllViews()
        val colors = listOf("#2563EB", "#F59E0B", "#0EA5E9", "#14B8A6", "#F97316", "#8B5CF6")
        var lastLetter = ""
        var shown = 0
        val snapshot = synchronized(allContacts) { allContacts.toList() }
        for ((name, number) in snapshot) {
            if (shown >= 120) break
            if (query.isNotBlank() &&
                !name.contains(query, true) && !number.contains(query)) continue
            val letter = name.firstOrNull()?.uppercase() ?: "#"
            if (letter != lastLetter) {
                lastLetter = letter
                listBox.addView(TextView(this).apply {
                    text = letter; textSize = 14f
                    setTextColor(Color.parseColor("#9AA09A"))
                    setPadding(dp(20), dp(14), 0, dp(4))
                })
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(7), dp(20), dp(7))
                setOnClickListener { makeCall(number) }
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(name)
                        .setMessage(number)
                        .setItems(arrayOf("Call", "Copy number")) { _, which ->
                            if (which == 0) makeCall(number)
                            else {
                                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("number", number))
                                Toast.makeText(this@MainActivity, "Number copy ho gaya", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .show()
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
            row.addView(TextView(this).apply {
                text = name; textSize = 18f; setTextColor(Color.WHITE)
            })
            listBox.addView(row)
            shown++
        }
    }

    private fun loadRecents() {
        listBox.removeAllViews()
        deleteBar.visibility = if (editMode) View.VISIBLE else View.GONE
        deleteBar.text = "Delete (${selectedIds.size})"
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED) return
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val cursor = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls._ID),
            null, null, CallLog.Calls.DATE + " DESC"
        ) ?: return
        var count = 0
        while (cursor.moveToNext() && count < 30) {
            val name = cursor.getString(0)
            val number = cursor.getString(1) ?: ""
            val date = cursor.getLong(2)
            val id = cursor.getLong(3)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(10), dp(20), dp(10))
                setOnClickListener { if (!editMode) numberInput.text = number }
            }
            if (editMode) {
                row.addView(CheckBox(this).apply {
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedIds.add(id) else selectedIds.remove(id)
                        deleteBar.text = "Delete (${selectedIds.size})"
                    }
                })
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            texts.addView(TextView(this).apply {
                text = if (name.isNullOrBlank()) number else name
                textSize = 18f; setTextColor(Color.WHITE)
                setTypeface(null, Typeface.BOLD)
            })
            if (!name.isNullOrBlank()) texts.addView(TextView(this).apply {
                text = number; textSize = 14f; setTextColor(Color.parseColor("#9AA09A"))
            })
            row.addView(texts)
            row.addView(TextView(this).apply {
                text = fmt.format(Date(date)); textSize = 14f
                setTextColor(Color.parseColor("#9AA09A"))
            })
            listBox.addView(row)
            count++
        }
        cursor.close()
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized && !showingContacts && !editMode) loadRecents()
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
                Toast.makeText(this, "Already Default Dialer", Toast.LENGTH_SHORT).show()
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
            Manifest.permission.READ_CONTACTS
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

    private fun makeCall(number: String) {
        if (number.isBlank()) {
            Toast.makeText(this, "Pehle number daalein", Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(number)}")))
        } else askPermissions()
    }
}
