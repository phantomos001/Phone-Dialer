package com.example.phonedialer

import android.Manifest
import android.app.role.RoleManager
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
import android.telecom.TelecomManager
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: TextView
    private lateinit var recentList: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        topBar.addView(TextView(this).apply {
            text = "Edit"; setTextColor(Color.parseColor("#3B82F6")); textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        topBar.addView(TextView(this).apply {
            text = "⋮"; setTextColor(Color.parseColor("#3B82F6")); textSize = 22f
            setOnClickListener { requestDefaultDialer() }
        })
        root.addView(topBar)

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabs.addView(tabView("Phone", true))
        tabs.addView(tabView("Contacts", false))
        root.addView(tabs)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        recentList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(recentList)
        root.addView(scroll)

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2E332E"))
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(dp(24), dp(10), dp(24), dp(18))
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
        root.addView(sheet)

        setContentView(root)
        handleIncomingIntent(intent)
        askPermissions()
        loadRecents()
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

    private fun loadRecents() {
        recentList.removeAllViews()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED) return
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val cursor = contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE),
            null, null, CallLog.Calls.DATE + " DESC"
        ) ?: return
        var count = 0
        while (cursor.moveToNext() && count < 30) {
            val name = cursor.getString(0)
            val number = cursor.getString(1) ?: ""
            val date = cursor.getLong(2)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(10), dp(20), dp(10))
                setOnClickListener { numberInput.text = number }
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
            recentList.addView(row)
            count++
        }
        cursor.close()
    }

    override fun onResume() { super.onResume(); if (::recentList.isInitialized) loadRecents() }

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
