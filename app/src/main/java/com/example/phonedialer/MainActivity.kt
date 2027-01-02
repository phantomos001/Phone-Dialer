package com.example.phonedialer

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ContactItem(
    val name: String,
    val number: String,
    val photoUri: String?
)

data class RecentItem(
    val id: Long,
    val name: String,
    val number: String,
    val type: Int,
    val date: Long,
    val count: Int,
    val ids: List<Long>
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNeededPermissions()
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
            Manifest.permission.WRITE_CALL_LOG,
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
}

fun placeCall(context: Context, number: String) {
    if (number.isBlank()) return
    try {
        val telecom = context.getSystemService(
            Context.TELECOM_SERVICE
        ) as TelecomManager
        val uri = Uri.fromParts("tel", number, null)
        telecom.placeCall(uri, Bundle())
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

fun requestDefaultDialer(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(
                RoleManager::class.java
            )
            if (roleManager != null &&
                roleManager.isRoleHeld(RoleManager.ROLE_DIALER)
            ) {
                Toast.makeText(
                    context,
                    "Already the default phone app",
                    Toast.LENGTH_SHORT
                ).show()
            } else if (roleManager != null) {
                val intent = roleManager.createRequestRoleIntent(
                    RoleManager.ROLE_DIALER
                )
                context.startActivity(intent)
            }
        }
    } catch (e: Exception) {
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
    val raw = mutableListOf<RecentItem>()
    try {
        val cursor = context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.NUMBER,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE
            ),
            null, null,
            CallLog.Calls.DATE + " DESC"
        )
        if (cursor != null) {
            while (cursor.moveToNext() && raw.size < 500) {
                val id = cursor.getLong(0)
                val name = cursor.getString(1) ?: ""
                val number = cursor.getString(2) ?: ""
                val type = cursor.getInt(3)
                val date = cursor.getLong(4)
                if (number.isNotBlank()) {
                    raw.add(
                        RecentItem(
                            id, name, number, type, date, 1,
                            listOf(id)
                        )
                    )
                }
            }
            cursor.close()
        }
    } catch (e: Exception) {
    }

    val grouped = mutableListOf<RecentItem>()
    for (item in raw) {
        val last = grouped.lastOrNull()
        if (last != null &&
            last.number == item.number &&
            sameDay(last.date, item.date)
        ) {
            grouped[grouped.size - 1] = last.copy(
                count = last.count + 1,
                ids = last.ids + item.id
            )
        } else {
            grouped.add(item)
        }
    }
    return grouped
}

fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}

fun dayLabel(time: Long): String {
    val now = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    return when {
        sameDay(time, now.timeInMillis) -> "Today"
        sameDay(time, yesterday.timeInMillis) -> "Yesterday"
        else -> SimpleDateFormat(
            "dd MMMM yyyy", Locale.getDefault()
        ).format(Date(time))
    }
}

fun timeLabel(time: Long): String {
    return SimpleDateFormat(
        "h:mm a", Locale.getDefault()
    ).format(Date(time)).lowercase()
}

fun deleteRecents(context: Context, ids: Collection<Long>) {
    try {
        for (id in ids) {
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                CallLog.Calls._ID + "=?",
                arrayOf(id.toString())
            )
        }
    } catch (e: Exception) {
    }
}

fun clearHistory(context: Context) {
    try {
        context.contentResolver.delete(
            CallLog.Calls.CONTENT_URI, null, null
        )
    } catch (e: Exception) {
    }
}

fun t9Digits(text: String): String {
    val map = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2',
        'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4',
        'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6',
        'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
        't' to '8', 'u' to '8', 'v' to '8',
        'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9'
    )
    return text.lowercase().mapNotNull { map[it] }
        .joinToString("")
}
@Composable
fun MainScreen(startNumber: String) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var showKeypad by remember {
        mutableStateOf(startNumber.isNotBlank())
    }
    var dialNumber by remember { mutableStateOf(startNumber) }
    var editMode by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var menuItem by remember { mutableStateOf<RecentItem?>(null) }
    val selected = remember { mutableStateListOf<Long>() }

    val contacts = remember(refresh) { loadContacts(context) }
    val recents = remember(refresh) { loadRecents(context) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (editMode) "Cancel" else "Edit",
                    color = Color(0xFF0A84FF),
                    fontSize = 17.sp,
                    modifier = Modifier
                        .width(70.dp)
                        .clickable {
                            editMode = !editMode
                            selected.clear()
                        }
                )

                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TopTab("Phone", tab == 0) { tab = 0 }
                    TopTab("Contacts", tab == 1) { tab = 1 }
                }

                Box {
                    Text(
                        "⋮",
                        color = Color(0xFF0A84FF),
                        fontSize = 24.sp,
                        modifier = Modifier
                            .padding(horizontal = 10.dp)
                            .clickable { menuOpen = true }
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text("Set as default phone app")
                            },
                            onClick = {
                                menuOpen = false
                                requestDefaultDialer(context)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear call history") },
                            onClick = {
                                menuOpen = false
                                clearHistory(context)
                                refresh++
                            }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                if (tab == 0) {
                    RecentsList(
                        recents = recents,
                        contacts = contacts,
                        editMode = editMode,
                        selected = selected,
                        dialNumber = if (showKeypad) dialNumber else "",
                        onCall = { placeCall(context, it) },
                        onLongPress = { menuItem = it }
                    )
                } else {
                    ContactsList(
                        contacts = contacts,
                        onCall = { placeCall(context, it) }
                    )
                }
            }

            if (editMode && tab == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF2C3330))
                        .clickable {
                            if (selected.isNotEmpty()) {
                                val ids = recents
                                    .filter {
                                        selected.contains(it.id)
                                    }
                                    .flatMap { it.ids }
                                deleteRecents(context, ids)
                                selected.clear()
                                editMode = false
                                refresh++
                            }
                        }
                        .padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Delete (${selected.size})",
                        color = Color.White,
                        fontSize = 17.sp
                    )
                }
            }
        }

        if (!showKeypad && !editMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 34.dp)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22C55E))
                    .clickable { showKeypad = true },
                contentAlignment = Alignment.Center
            ) {
                DrawIcon(
                    CallIcon.KEYPAD, Color.White,
                    Modifier.size(34.dp)
                )
            }
        }

        menuItem?.let { item ->
            RecentMenu(
                item = item,
                onClose = { menuItem = null },
                onEditNumber = { number ->
                    dialNumber = number
                    showKeypad = true
                    menuItem = null
                },
                onDeleted = {
                    menuItem = null
                    refresh++
                }
            )
        }

        if (showKeypad) {
            KeypadSheet(
                number = dialNumber,
                onNumberChange = { dialNumber = it },
                onCall = { placeCall(context, dialNumber) },
                onClose = { showKeypad = false }
            )
        }
    }
}

@Composable
fun TopTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF0A84FF) else Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .width(64.dp)
                .height(2.5.dp)
                .background(
                    if (selected) Color(0xFF0A84FF)
                    else Color.Transparent
                )
        )
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentsList(
    recents: List<RecentItem>,
    contacts: List<ContactItem>,
    editMode: Boolean,
    selected: MutableList<Long>,
    dialNumber: String,
    onCall: (String) -> Unit,
    onLongPress: (RecentItem) -> Unit
) {
    if (dialNumber.isNotBlank()) {
        val digits = dialNumber.filter { it.isDigit() }
        val matches = contacts.filter { contact ->
            contact.number.filter { it.isDigit() }.contains(digits) ||
                t9Digits(contact.name).contains(digits)
        }.take(6)

        if (matches.isEmpty()) {
            Text(
                "No matching contacts",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 16.sp,
                modifier = Modifier.padding(18.dp)
            )
            return
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 430.dp)
        ) {
            items(matches) { contact ->
                MatchRow(contact, digits) { onCall(contact.number) }
            }
        }
        return
    }

    var lastLabel = ""
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(recents) { item ->
            val label = dayLabel(item.date)
            if (label != lastLabel) {
                lastLabel = label
                Text(
                    label,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(
                        start = 18.dp, top = 16.dp, bottom = 8.dp
                    )
                )
            }

            val missed = item.type == CallLog.Calls.MISSED_TYPE ||
                item.type == CallLog.Calls.REJECTED_TYPE
            val incoming = item.type == CallLog.Calls.INCOMING_TYPE
            val arrow = if (incoming || missed) "↙" else "↗"
            val displayName = item.name.ifBlank { item.number }
            val title = if (item.count > 1) {
                "$displayName (${item.count})"
            } else {
                displayName
            }
            val isSelected = selected.contains(item.id)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isSelected) Color(0xFF1C1C1E)
                        else Color.Transparent
                    )
                    .combinedClickable(
                        onClick = {
                            if (editMode) {
                                if (isSelected) {
                                    selected.remove(item.id)
                                } else {
                                    selected.add(item.id)
                                }
                            } else {
                                onCall(item.number)
                            }
                        },
                        onLongClick = {
                            if (!editMode) onLongPress(item)
                        }
                    )
                    .padding(horizontal = 18.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editMode) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { checked ->
                            if (checked) {
                                selected.add(item.id)
                            } else {
                                selected.remove(item.id)
                            }
                        },
                        colors = CheckboxDefaults.colors(
                            checkedColor = Color(0xFF7FD1C0),
                            checkmarkColor = Color.Black,
                            uncheckedColor = Color.White
                        )
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        color = if (missed) {
                            Color(0xFFFF453A)
                        } else {
                            Color.White
                        },
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "$arrow ${item.number}",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 14.sp
                    )
                }

                Text(
                    timeLabel(item.date),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 15.sp
                )
                Spacer(Modifier.width(14.dp))
                DrawIcon(
                    CallIcon.PHONE,
                    Color.White.copy(alpha = 0.45f),
                    Modifier
                        .size(24.dp)
                        .clickable { onCall(item.number) }
                )
            }
        }
    }
}

@Composable
fun MatchRow(contact: ContactItem, digits: String, onCall: () -> Unit) {
    val number = contact.number
    val index = number.filter { it.isDigit() }.indexOf(digits)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCall() }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SquareAvatar(contact.name, contact.number)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                contact.name,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                buildAnnotatedString {
                    if (index >= 0 && digits.isNotBlank()) {
                        var digitPos = 0
                        for (ch in number) {
                            val highlight = ch.isDigit() &&
                                digitPos >= index &&
                                digitPos < index + digits.length
                            if (ch.isDigit()) digitPos++
                            if (highlight) {
                                withStyle(
                                    SpanStyle(
                                        color = Color(0xFF0A84FF)
                                    )
                                ) { append(ch.toString()) }
                            } else {
                                append(ch.toString())
                            }
                        }
                    } else {
                        append(number)
                    }
                },
                color = Color.White.copy(alpha = 0.6f),
                fontSize = 14.sp
            )
        }
        DrawIcon(
            CallIcon.PHONE,
            Color.White.copy(alpha = 0.45f),
            Modifier.size(24.dp)
        )
    }
}

@Composable
fun SquareAvatar(name: String, number: String) {
    val letter = name.ifBlank { number }
        .firstOrNull()?.uppercase() ?: "?"
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(avatarColor(name.ifBlank { number })),
        contentAlignment = Alignment.Center
    ) {
        Text(
            letter,
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun ContactsList(
    contacts: List<ContactItem>,
    onCall: (String) -> Unit
) {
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF2C3330))
                .padding(horizontal = 16.dp, vertical = 13.dp)
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 16.sp
                ),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            "Search contacts",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 16.sp
                        )
                    }
                    inner()
                }
            )
        }

        var lastLetter = ""
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(filtered) { contact ->
                val letter = contact.name.firstOrNull()
                    ?.uppercase() ?: "#"
                if (letter != lastLetter) {
                    lastLetter = letter
                    Text(
                        letter,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(
                            start = 18.dp, top = 14.dp, bottom = 6.dp
                        )
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCall(contact.number) }
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SquareAvatar(contact.name, contact.number)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            contact.name,
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            contact.number,
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 14.sp
                        )
                    }
                    DrawIcon(
                        CallIcon.PHONE,
                        Color.White.copy(alpha = 0.45f),
                        Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
@Composable
fun RecentMenu(
    item: RecentItem,
    onClose: () -> Unit,
    onEditNumber: (String) -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val displayName = item.name.ifBlank { item.number }
    val letter = displayName.firstOrNull()?.uppercase() ?: "?"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable { onClose() }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.clickable(enabled = false) { }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF232323))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0A5CFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        letter,
                        color = Color.White,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        displayName,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        item.number,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF1C1C1E))
                    .padding(vertical = 8.dp)
            ) {
                MenuRow("Copy number", Color.White) {
                    try {
                        val clipboard = context.getSystemService(
                            Context.CLIPBOARD_SERVICE
                        ) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText(
                                "number", item.number
                            )
                        )
                        Toast.makeText(
                            context,
                            "Number copied",
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (e: Exception) {
                    }
                    onClose()
                }
                MenuRow("Send message", Color.White) {
                    try {
                        val intent = Intent(
                            Intent.ACTION_SENDTO,
                            Uri.parse("sms:${item.number}")
                        )
                        context.startActivity(intent)
                    } catch (e: Exception) {
                    }
                    onClose()
                }
                MenuRow("Edit before calling", Color.White) {
                    onEditNumber(item.number)
                }
                MenuRow("Add to Blocklist", Color.White) {
                    try {
                        val values = ContentValues().apply {
                            put(
                                BlockedNumberContract
                                    .BlockedNumbers
                                    .COLUMN_ORIGINAL_NUMBER,
                                item.number
                            )
                        }
                        context.contentResolver.insert(
                            BlockedNumberContract
                                .BlockedNumbers.CONTENT_URI,
                            values
                        )
                        Toast.makeText(
                            context,
                            "Added to Blocklist",
                            Toast.LENGTH_SHORT
                        ).show()
                    } catch (e: Exception) {
                        Toast.makeText(
                            context,
                            "Could not block this number",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    onClose()
                }
                MenuRow("Delete", Color(0xFFFF453A)) {
                    deleteRecents(context, item.ids)
                    Toast.makeText(
                        context,
                        "Deleted from history",
                        Toast.LENGTH_SHORT
                    ).show()
                    onDeleted()
                }
            }
        }
    }
}

@Composable
fun MenuRow(label: String, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 18.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 22.dp, vertical = 15.dp)
    )
}

@Composable
fun KeypadSheet(
    number: String,
    onNumberChange: (String) -> Unit,
    onCall: () -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(
                    RoundedCornerShape(
                        topStart = 28.dp, topEnd = 28.dp
                    )
                )
                .background(Color(0xFF2C3330))
                .padding(horizontal = 34.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.35f))
                    .clickable { onClose() }
            )

            Spacer(Modifier.height(14.dp))

            Text(
                number.ifBlank { " " },
                color = Color.White,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            Spacer(Modifier.height(12.dp))

            val keys = listOf(
                "1" to "oo", "2" to "ABC", "3" to "DEF",
                "4" to "GHI", "5" to "JKL", "6" to "MNO",
                "7" to "PQRS", "8" to "TUV", "9" to "WXYZ",
                "*" to ",", "0" to "+", "#" to ";"
            )

            keys.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { (key, letters) ->
                        Column(
                            horizontalAlignment =
                                Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onNumberChange(number + key)
                                }
                                .padding(vertical = 7.dp)
                        ) {
                            Text(
                                key,
                                color = Color.White,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                letters,
                                color = Color.White
                                    .copy(alpha = 0.65f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    DrawIcon(
                        CallIcon.KEYPAD, Color.White,
                        Modifier.size(30.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .height(62.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF22C55E))
                        .clickable { onCall() },
                    contentAlignment = Alignment.Center
                ) {
                    DrawIcon(
                        CallIcon.PHONE,
                        Color.Black.copy(alpha = 0.65f),
                        Modifier.size(32.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .width(86.dp)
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

            Spacer(Modifier.height(18.dp))
        }
    }
}
