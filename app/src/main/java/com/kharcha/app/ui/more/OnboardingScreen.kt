package com.kharcha.app.ui.more

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kharcha.app.sms.SmsReader
import com.kharcha.app.ui.common.app
import kotlinx.coroutines.launch

fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

val smsPermissions: Array<String> = buildList {
    add(Manifest.permission.READ_SMS)
    add(Manifest.permission.RECEIVE_SMS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

/** How much message history to read the first time. */
const val FIRST_READ_DAYS = 180L

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val app = app()
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(SmsReader.hasPermission(context)) }
    var denied by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var found by remember { mutableIntStateOf(-1) }

    fun readHistory() {
        reading = true
        scope.launch {
            val since = System.currentTimeMillis() - FIRST_READ_DAYS * 24 * 3600 * 1000
            found = SmsReader.scan(context, app.repository, app.settings, sinceMillis = since)
            reading = false
        }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = SmsReader.hasPermission(context)
        if (granted) readHistory() else denied = true
    }

    // Coming back from phone settings after allowing access.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && !granted && SmsReader.hasPermission(context)) {
                granted = true
                readHistory()
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("Kharcha", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text(
                "Your card spends, bank balances and who owes you, worked out from your bank SMS.",
                style = MaterialTheme.typography.titleMedium,
            )
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("How it works", fontWeight = FontWeight.SemiBold)
                    Text("• Reads only messages from SBI, Kotak and ICICI (plus HDFC and Axis if you ever add them). Everything else is skipped without being opened.")
                    Text("• Everything stays on this phone. No account, no internet, no servers.")
                    Text("• Spends are tagged automatically. Anything it can't place lands in \"Needs a tag\" for a quick tap.")
                }
            }

            when {
                reading -> Row2 { CircularProgressIndicator(); Text("Reading the last 6 months of bank messages…") }
                found >= 0 -> {
                    Text(
                        if (found > 0) "Found $found transactions. You're set." else "No bank transactions found yet. New ones will show up as they arrive.",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Open Kharcha") }
                }
                granted -> Button(onClick = { readHistory() }, modifier = Modifier.fillMaxWidth()) { Text("Read my bank messages") }
                else -> {
                    Button(onClick = { launcher.launch(smsPermissions) }, modifier = Modifier.fillMaxWidth()) { Text("Allow SMS access") }
                    if (denied) RestrictedSettingsHelp()
                    TextButton(onClick = onDone, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Skip for now") }
                }
            }
        }
    }
}

@Composable
private fun Row2(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** Android blocks SMS access for apps not installed from the Play Store until it's allowed by hand. */
@Composable
fun RestrictedSettingsHelp() {
    val context = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Android is blocking SMS access", fontWeight = FontWeight.SemiBold)
            Text("Because this app wasn't installed from the Play Store, Android needs one extra step:")
            Text("1. Tap \"Open app settings\" below.")
            Text("2. Tap the ⋮ menu (top right) → \"Allow restricted settings\", and confirm.")
            Text("3. Go to Permissions → SMS → Allow.")
            Text("4. Come back here.")
            OutlinedButton(onClick = { openAppSettings(context) }) { Text("Open app settings") }
        }
    }
}
