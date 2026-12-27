package com.vaanilink.ai.sos

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vaanilink.ai.data.local.EmergencyContact
import com.vaanilink.ai.ui.components.frostedPanel
import kotlinx.coroutines.delay

@Composable
fun ContactsScreen(sos: SosCoordinator) {
    val context = LocalContext.current
    val list by sos.contacts.collectAsStateWithLifecycle(emptyList())
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var practice by remember { mutableIntStateOf(-1) }
    var notifications by remember { mutableStateOf(context.sosNotificationsEnabled()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = context.sosNotificationsEnabled()
    }
    LifecycleResumeEffect(Unit) {
        notifications = context.sosNotificationsEnabled()
        onPauseOrDispose {}
    }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "No available app for this action", Toast.LENGTH_LONG).show()
        }
    }
    val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Preferred contacts appear first. Calls and SMS need cellular service. Bluetooth and Wi-Fi Direct cannot guarantee them. You decide whether to call or send in the other app.")
        }
        items(list, key = { it.number }) { contact ->
            Column(Modifier.fillMaxWidth().frostedPanel().padding(16.dp)) {
                Text(contact.name, style = MaterialTheme.typography.titleLarge)
                Text(contact.number)
                FilterChip(contact.preferred, { sos.save(contact.copy(preferred = !contact.preferred)) },
                    label = { Text(if (contact.preferred) "Preferred" else "Mark preferred") })
                Row {
                    TextButton({ open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", contact.number, null))) }) { Text("Dial") }
                    TextButton({ open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", contact.number, null))
                        .putExtra("sms_body", SOS_TEXT)) }) { Text("Draft SMS") }
                    TextButton({ sos.remove(contact) }) { Text("Remove") }
                }
            }
        }
        item {
            Text("Add a contact", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(name, { name = it.take(60) }, wide, label = { Text("Name") }, singleLine = true)
            OutlinedTextField(phone, { phone = it.take(26) }, wide, label = { Text("Phone number") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
            val number = phone.filterNot { it in " ()-" }
            Spacer(Modifier.height(12.dp))
            Button({
                sos.save(EmergencyContact(number, name.trim()))
                name = ""
                phone = ""
            }, wide, name.isNotBlank() && number.matches(Regex("[+]?[0-9]{3,15}")) && list.none { it.number == number }) {
                Text("Save contact")
            }
        }
        item {
            Text(if (notifications) "SOS notifications enabled" else "Notifications off. You may miss incoming alerts.")
            OutlinedButton({
                if (Build.VERSION.SDK_INT >= 33 && !notifications &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                    !context.getSharedPreferences("sos", 0).getBoolean("asked", false)) {
                    context.getSharedPreferences("sos", 0).edit { putBoolean("asked", true) }
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }, wide) { Text(if (notifications) "Notification settings" else "Enable SOS notifications") }
            Spacer(Modifier.height(12.dp))
            OutlinedButton({ practice = 3 }, wide) { Text("Practice SOS on this phone") }
        }
    }
    if (practice >= 0) {
        LaunchedEffect(Unit) { while (practice in 1..3) { delay(1000); practice-- } }
        AlertDialog({ practice = -1 }, title = { Text(if (practice == 4) "Practice complete" else "Practice SOS") },
            text = { Text(if (practice == 4) "Nothing was sent. This exercise did not test delivery."
                else "This is a local rehearsal. No alert or location will leave this phone.") },
            dismissButton = { if (practice != 4) TextButton({ practice = -1 }) { Text("Cancel") } },
            confirmButton = {
                Button({ practice = if (practice == 4) -1 else 4 }, enabled = practice == 0 || practice == 4) {
                    Text(when (practice) { 0 -> "Confirm practice"; 4 -> "Done"; else -> "Wait $practice s" })
                }
            })
    }
}
