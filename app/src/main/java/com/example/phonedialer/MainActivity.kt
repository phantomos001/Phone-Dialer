package com.example.phonedialer

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
        }

        // Default dialer set button
        val defaultBtn = Button(this).apply {
            text = "Set As Default Phone App"
            setOnClickListener { requestDefaultDialer() }
        }
        root.addView(defaultBtn)

        numberInput = EditText(this).apply {
            hint = "Number likhein"
            textSize = 24f
        }
        root.addView(numberInput)

        handleIncomingIntent(intent)

        val grid = GridLayout(this).apply {
            columnCount = 3
        }
        val keys = listOf("1","2","3","4","5","6","7","8","9","*","0","#")
        for (k in keys) {
            val btn = Button(this).apply {
                text = k
                textSize = 22f
                setOnClickListener { numberInput.append(k) }
            }
            grid.addView(btn)
        }
        root.addView(grid)

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val delBtn = Button(this).apply {
            text = "DEL"
            setOnClickListener {
                val t = numberInput.text.toString()
                if (t.isNotEmpty()) {
                    numberInput.setText(t.dropLast(1))
                    numberInput.setSelection(numberInput.text.length)
                }
            }
        }
        val callBtn = Button(this).apply {
            text = "CALL"
            setOnClickListener { makeCall(numberInput.text.toString()) }
        }
        bottomRow.addView(delBtn)
        bottomRow.addView(callBtn)
        root.addView(bottomRow)

        setContentView(root)
        askPermissions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "tel") {
            numberInput.setText(data.schemeSpecificPart ?: "")
        }
    }

    private fun requestDefaultDialer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(Context.ROLE_SERVICE) as RoleManager
            if (roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)) {
                startActivityForResult(
                    roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER),
                    200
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
        } else {
            askPermissions()
        }
    }
}
