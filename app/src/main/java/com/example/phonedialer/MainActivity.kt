package com.example.phonedialer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private lateinit var numberInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = GridLayout(this).apply {
            columnCount = 3
            setPadding(32, 64, 32, 32)
        }

        numberInput = EditText(this).apply {
            hint = "Number likhein"
            textSize = 24f
        }
        val inputParams = GridLayout.LayoutParams().apply {
            columnSpec = GridLayout.spec(0, 3, 1f)
            width = GridLayout.LayoutParams.MATCH_PARENT
        }
        layout.addView(numberInput, inputParams)

        val keys = listOf("1","2","3","4","5","6","7","8","9","*","0","#")
        for (k in keys) {
            val btn = Button(this).apply {
                text = k
                textSize = 22f
                setOnClickListener { numberInput.append(k) }
            }
            layout.addView(btn)
        }

        val callBtn = Button(this).apply {
            text = "CALL"
            setOnClickListener { makeCall(numberInput.text.toString()) }
        }
        layout.addView(callBtn)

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
        layout.addView(delBtn)

        setContentView(layout)
        askPermission()
    }

    private fun askPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CALL_PHONE),
                100
            )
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
            askPermission()
        }
    }
}
