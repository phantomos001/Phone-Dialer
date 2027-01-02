package com.example.phonedialer

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ContactItem(
    val name: String,
    val number: String,
    val photoUri: String?
)

data class RecentItem(
    val name: String,
    val number: String,
    val type: Int,
    val date: Long,
    val duration: Long
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNeededPermissions()
        requestDefaultDialer()
        val startNumber = intent?.data?.schemeSpecificPart ?: ""
        setContent { MainScreen(startNumber) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val number = intent.data?.schemeSpecificPart ?: ""
        setContent { MainScreen(number) }
    }

    private fun requestNeededPermissions() {
        val permissions = mutableListOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = permissions.filter {
            checkSelfPermission(it) !=
                PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 200)
        }
    }

    private fun requestDefaultDialer() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = getSystemService(
                    RoleManager::class.java
                )
                if (roleManager != null &&
                    roleManager.isRoleAvailable(RoleManager.ROLE_DIALER) &&
                    !roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
                ) {
                    val intent = roleManager.createRequestRoleIntent(
                        RoleManager.ROLE_DIALER
                    )
                    startActivityForResult(intent, 300)
                }
            } else {
                val telecom = getSystemService(
                    Context.TELECOM_SERVICE
                ) as TelecomManager
                if (telecom.defaultDialerPackage != packageName) {
                    val intent = Intent(
                        TelecomManager.ACTION_CHANGE_DEFAULT_DIALER
                    ).apply {
                        putExtra(
                            TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,
                            packageName
                        )
                    }
                    startActivity(intent)
                }
            }
        } catch (e: Exception) {
        }
    }
}

fun placeCall(context: Context, number: String) {
    if (number.isBlank()) return
    try {
        val telecom = context.getSystemService(
            Context.TELECOM_SERVICE
        ) as TelecomManager
        val uri = Uri.fromParts("tel", number, null)
        telecom.placeCall(uri, Bundle())
    } catch (e: SecurityException) {
        Toast.makeText(
            context,
            "Call permission is needed",
            Toast.LENGTH_SHORT
        ).show()
    } catch (e: Exception) {
        try {
            val intent = Intent(
                Intent.ACTION_CALL,
                Uri.parse("tel:$number")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e2: Exception) {
        }
    }
}

fun loadContacts(context: Context): List<ContactItem> {
    val result = mutableListOf<ContactItem>()
    try {
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            ),
            null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )
        if (cursor != null) {
            val seen = mutableSetOf<String>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: ""
                val number = cursor.getString(1) ?: ""
                val photo = cursor.getString(2)
                val key = name + number
                if (name.isNotBlank() &&
                    number.isNotBlank() &&
                    !seen.contains(key)
                ) {
                    seen.add(key)
                    result.add(ContactItem(name, number, photo))
                }
            }
            cursor.close()
        }
    } catch (e: Exception) {
    }
    return result
}

fun loadRecents(context: Context): List<RecentItem> {
    val result = mutableListOf<RecentItem>()
    try {
        val cursor = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION
            ),
            null, null,
            CallLog.Calls.DATE + " DESC"
        )
        if (cursor != null) {
            var count = 0
            while (cursor.moveToNext() && count < 200) {
                val name = cursor.getString(0) ?: ""
                val number = cursor.getString(1) ?: ""
                val type = cursor.getInt(2)
                val date = cursor.getLong(3)
                val duration = cursor.getLong(4)
                if (number.isNotBlank()) {
                    result.add(
                        RecentItem(name, number, type, date, duration)
                    )
                    count++
                }
            }
            cursor.close()
        }
    } catch (e: Exception) {
    }
    return result
}

fun loadPhoto(context: Context, photoUri: String?): Bitmap? {
    if (photoUri.isNullOrBlank()) return null
    return try {
        val stream = context.contentResolver
            .openInputStream(Uri.parse(photoUri))
        val bitmap = BitmapFactory.decodeStream(stream)
        stream?.close()
        bitmap
    } catch (e: Exception) {
        null
    }
}

fun initialsOf(name: String, number: String): String {
    return name.ifBlank { number }
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "?" }
}

@Composable
fun Avatar(name: String, number: String, photoUri: String?, size: Int) {
    val context = LocalContext.current
    val photo = remember(photoUri) { loadPhoto(context, photoUri) }
    Box(
        modifier = Modifier
            .size(size.dp)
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
                initialsOf(name, number),
                color = Color.White,
                fontSize = (size / 2.6).sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
@Composable
fun MainScreen(startNumber: String) {
    var tab by remember { mutableStateOf(2) }
    var dialNumber by remember { mutableStateOf(startNumber) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            when (tab) {
                0 -> RecentsScreen { number ->
                    dialNumber = number
                    tab = 2
                }
                1 -> ContactsScreen { number ->
                    dialNumber = number
                    tab = 2
                }
                else -> KeypadScreen(
                    number = dialNumber,
                    onNumberChange = { dialNumber = it }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1C1C1E))
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TabButton("Recents", tab == 0) { tab = 0 }
            TabButton("Contacts", tab == 1) { tab = 1 }
            TabButton("Keypad", tab == 2) { tab = 2 }
        }
    }
}

@Composable
fun TabButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) Color.White
                else Color.Transparent
            )
            .clickable { onClick() }
            .padding(horizontal = 22.dp, vertical = 10.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun ScreenTitle(title: String) {
    Text(
        title,
        color = Color.White,
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(
            start = 20.dp, top = 24.dp, bottom = 12.dp
        )
    )
}

@Composable
fun RecentsScreen(onPick: (String) -> Unit) {
    val context = LocalContext.current
    val recents = remember { loadRecents(context) }
    val contacts = remember { loadContacts(context) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTitle("Recents")
        if (recents.isEmpty()) {
            Text(
                "No recent calls",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 16.sp,
                modifier = Modifier.padding(20.dp)
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(recents) { item ->
                val contact = contacts.firstOrNull {
                    it.number.filter { c -> c.isDigit() }
                        .endsWith(
                            item.number.filter { c -> c.isDigit() }
                                .takeLast(10)
                        )
                }
                val displayName = item.name
                    .ifBlank { contact?.name ?: "" }
                val missed = item.type == CallLog.Calls.MISSED_TYPE
                val incoming = item.type == CallLog.Calls.INCOMING_TYPE
                val time = SimpleDateFormat(
                    "dd MMM, hh:mm a", Locale.getDefault()
                ).format(Date(item.date))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(item.number) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        displayName, item.number,
                        contact?.photoUri, 48
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            displayName.ifBlank { item.number },
                            color = if (missed) {
                                Color(0xFFFF453A)
                            } else {
                                Color.White
                            },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            (if (incoming) "Incoming" else
                                if (missed) "Missed" else "Outgoing") +
                                "  •  " + time,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 13.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759))
                            .clickable {
                                placeCall(context, item.number)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        DrawIcon(
                            CallIcon.PHONE, Color.White,
                            Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ContactsScreen(onPick: (String) -> Unit) {
    val context = LocalContext.current
    val contacts = remember { loadContacts(context) }
    var query by remember { mutableStateOf("") }

    val filtered = if (query.isBlank()) {
        contacts
    } else {
        contacts.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.number.contains(query)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTitle("Contacts")

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1C1C1E))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = Color.White,
                    fontSize = 16.sp
                ),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            "Search",
                            color = Color.White.copy(alpha = 0.45f),
                            fontSize = 16.sp
                        )
                    }
                    inner()
                }
            )
        }

        if (filtered.isEmpty()) {
            Text(
                "No contacts found",
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 16.sp,
                modifier = Modifier.padding(20.dp)
            )
        }

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filtered) { contact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(contact.number) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        contact.name, contact.number,
                        contact.photoUri, 48
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            contact.name,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            contact.number,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 13.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34C759))
                            .clickable {
                                placeCall(context, contact.number)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        DrawIcon(
                            CallIcon.PHONE, Color.White,
                            Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
@Composable
fun KeypadScreen(
    number: String,
    onNumberChange: (String) -> Unit
) {
    val context = LocalContext.current
    val contacts = remember { loadContacts(context) }

    val matches = if (number.length >= 2) {
        val digits = number.filter { it.isDigit() }
        contacts.filter { contact ->
            contact.number.filter { it.isDigit() }
                .contains(digits)
        }.take(3)
    } else {
        emptyList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))

        Text(
            number.ifBlank { " " },
            color = Color.White,
            fontSize = 38.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier.height(150.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            matches.forEach { contact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            onNumberChange(contact.number)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        contact.name, contact.number,
                        contact.photoUri, 38
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            contact.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            contact.number,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        val keys = listOf(
            "1" to "", "2" to "ABC", "3" to "DEF",
            "4" to "GHI", "5" to "JKL", "6" to "MNO",
            "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
            "*" to "", "0" to "+", "#" to ""
        )

        keys.chunked(3).forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                row.forEach { (key, letters) ->
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1C1C1E))
                            .clickable {
                                onNumberChange(number + key)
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
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (letters.isNotBlank()) {
                                Text(
                                    letters,
                                    color = Color.White
                                        .copy(alpha = 0.6f),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Spacer(Modifier.width(102.dp))

            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF34C759))
                    .clickable {
                        placeCall(context, number)
                    },
                contentAlignment = Alignment.Center
            ) {
                DrawIcon(
                    CallIcon.PHONE, Color.White,
                    Modifier.size(34.dp)
                )
            }

            Spacer(Modifier.width(26.dp))

            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (number.isNotEmpty()) {
                            onNumberChange(number.dropLast(1))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "⌫",
                    color = Color.White,
                    fontSize = 30.sp
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}
