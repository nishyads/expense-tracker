@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kharcha.app.ui.more

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.AccountEntity
import com.kharcha.app.data.AccountTypes
import com.kharcha.app.data.Backup
import com.kharcha.app.data.isCard
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.Categories
import com.kharcha.app.sms.SmsReader
import com.kharcha.app.ui.common.SectionTitle
import com.kharcha.app.ui.common.TextInputDialog
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.theme.ThemeMode
import com.kharcha.app.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun MoreScreen(onAccounts: () -> Unit, onCategories: () -> Unit, onMyEmis: () -> Unit, onNotTracked: () -> Unit) {
    val app = app()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var rereading by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<String?>(null) }
    var notify by remember { mutableStateOf(app.settings.notifyReview) }
    var monthPrompt by remember { mutableStateOf(app.settings.monthStartPrompt) }
    var cardOnly by remember { mutableStateOf(app.settings.cardOnly) }
    var lastBackup by remember { mutableStateOf(app.settings.lastBackup) }
    val hasSms = SmsReader.hasPermission(context)

    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            }
            if (text == null) message = "Couldn't open that file." else confirmRestore = text
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("More") }) }) { inner ->
        Column(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()).verticalScroll(rememberScrollState())) {
            SectionTitle("Setup")
            NavRow("Accounts and cards", "Names, bill dates, hide an account", onAccounts)
            NavRow("Categories", "Add or remove categories", onCategories)
            NavRow("Your own EMIs", "EMIs on your card for your own purchases", onMyEmis)
            NavRow("Not tracked", "Transactions and merchants you chose to hide", onNotTracked)

            SectionTitle("Mode")
            ToggleRow(
                "Card-only mode",
                cardOnly,
                "Only your credit card. Bank messages (UPI, transfers, balances) are skipped and bank accounts hidden. " +
                    "Turn it off and use \"Read older messages again\" to bring them back.",
            ) { cardOnly = it; app.settings.cardOnly = it }

            SectionTitle("Messages")
            if (!hasSms) {
                Column(Modifier.padding(horizontal = 16.dp)) { RestrictedSettingsHelp() }
            }
            NavRow(
                if (rereading) "Reading…" else "Read older messages again",
                "Goes back 12 months and adds anything missing. Nothing is duplicated.",
            ) {
                if (rereading) return@NavRow
                rereading = true
                scope.launch {
                    val since = System.currentTimeMillis() - 365L * 24 * 3600 * 1000
                    val n = SmsReader.scan(context, app.repository, app.settings, sinceMillis = since)
                    rereading = false
                    message = if (n == 0) "Nothing new found." else "Added $n transactions."
                }
            }
            ToggleRow("Notify me when a spend needs a tag", notify) { notify = it; app.settings.notifyReview = it }
            if (!cardOnly) ToggleRow("Ask for starting balances on the 1st", monthPrompt) { monthPrompt = it; app.settings.monthStartPrompt = it }

            SectionTitle("Look")
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m ->
                    FilterChip(selected = ThemeSettings.mode == m, onClick = { ThemeSettings.set(context, m) }, label = { Text(m.label) })
                }
            }

            SectionTitle("Backup")
            Text(
                "Everything lives only on this phone. Save a backup file (to Drive, WhatsApp to yourself, etc.) so you can restore it on a new phone." +
                    if (lastBackup > 0) " Last backup: ${shortDate(lastBackup.toLocalDate())}." else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            NavRow(if (busy) "Preparing…" else "Save a backup", "Creates one file and opens the share menu") {
                if (busy) return@NavRow
                busy = true
                scope.launch {
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(context.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                        File(dir, "Kharcha-backup-${LocalDate.now()}.json").apply { writeText(Backup.toJson(app.repository.dump())) }
                    }
                    busy = false
                    app.settings.lastBackup = System.currentTimeMillis()
                    lastBackup = app.settings.lastBackup
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(share, "Save backup"))
                }
            }
            NavRow("Restore from a backup", "Replaces what's on this phone with the file's contents") {
                openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
            }

            SectionTitle("About")
            Text(
                "Kharcha reads bank SMS from SBI, Kotak, ICICI (and HDFC/Axis) only, works offline, and keeps all data on this phone. " +
                    "Card bill payments and money sent to pay the card are never counted as spending.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).padding(bottom = 24.dp),
            )
        }
    }

    message?.let {
        AlertDialog(onDismissRequest = { message = null }, text = { Text(it) }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
    }
    confirmRestore?.let { text ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Restore this backup?") },
            text = { Text("Everything currently in the app will be replaced by the backup's contents.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { app.repository.restore(Backup.fromJson(text)) }.isSuccess
                        }
                        message = if (ok) "Restored." else "That file couldn't be read as a Kharcha backup."
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NavRow(title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, body: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ---- Accounts ----------------------------------------------------------------------

@Composable
fun AccountsScreen(onBack: () -> Unit) {
    val app = app()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    var editing by remember { mutableStateOf<AccountEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accounts and cards") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    "Accounts are added by themselves when a bank message mentions them. Delete any that aren't yours, or merge one into the right account.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
            items(s.accounts.filter { it.mergedIntoId == null }, key = { it.id }) { a ->
                val count = s.txns.count { it.accountId == a.id }
                Row(
                    Modifier.fillMaxWidth().clickable { editing = a }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            (if (a.isCard) "Credit card · statement on day ${a.statementDay}, due day ${a.dueDay}" else "Bank account") +
                                " · $count transactions",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
            }
        }
    }
    editing?.let { a ->
        val others = snapshot?.accounts.orEmpty().filter { it.id != a.id && it.mergedIntoId == null }
        val current = snapshot?.let { com.kharcha.app.data.Ledger.bankBalance(it, a)?.paise }
        AccountDialog(
            a, others, current,
            onDismiss = { editing = null },
            onDelete = { editing = null; app.appScope.launch { app.repository.deleteAccount(a) } },
        ) { saved, mergeInto, newBalance, startFresh ->
            editing = null
            app.appScope.launch {
                if (mergeInto != null) app.repository.mergeAccount(a, mergeInto)
                else {
                    app.repository.updateAccount(saved)
                    if (newBalance != null || startFresh) {
                        val acc = saved
                        app.repository.setBalance(acc, newBalance ?: current ?: 0L, startFresh)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountDialog(
    a: AccountEntity,
    others: List<AccountEntity>,
    currentBalance: Long?,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSave: (AccountEntity, AccountEntity?, Long?, Boolean) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var limitText by remember { mutableStateOf(a.creditLimitPaise?.let { (it / 100).toString() } ?: "") }
    var mergeInto by remember { mutableStateOf<AccountEntity?>(null) }
    val initialBalance = currentBalance?.let { if (it % 100 == 0L) (it / 100).toString() else "%.2f".format(it / 100.0) } ?: ""
    var balanceText by remember { mutableStateOf(initialBalance) }
    var startFresh by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(a.name) }
    var type by remember { mutableStateOf(a.type) }
    var statementDay by remember { mutableStateOf(a.statementDay.toString()) }
    var dueDay by remember { mutableStateOf(a.dueDay.toString()) }
    var hidden by remember { mutableStateOf(a.hidden) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit account") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == AccountTypes.BANK, onClick = { type = AccountTypes.BANK }, label = { Text("Bank account") })
                    FilterChip(selected = type == AccountTypes.CARD, onClick = { type = AccountTypes.CARD }, label = { Text("Credit card") })
                }
                if (type == AccountTypes.CARD) {
                    OutlinedTextField(
                        value = statementDay, onValueChange = { statementDay = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Statement day of month") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = dueDay, onValueChange = { dueDay = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Bill due day of month") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text(
                        "The statement SMS updates the due date by itself once it arrives.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (type == AccountTypes.BANK) {
                    OutlinedTextField(
                        value = balanceText, onValueChange = { balanceText = it },
                        label = { Text("Current balance (₹)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Start fresh from today")
                            Text(
                                "Hides this account's earlier transactions. Uses the balance above.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = startFresh, onCheckedChange = { startFresh = it })
                    }
                }
                if (type == AccountTypes.CARD) {
                    OutlinedTextField(
                        value = limitText, onValueChange = { limitText = it },
                        label = { Text("Total credit limit (₹)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete this account", color = MaterialTheme.colorScheme.error)
                }
                if (others.isNotEmpty()) {
                    Text("Not a separate account?", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "If this is really one of your other accounts, pick it. Its transactions move there, and future messages go there too.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { o ->
                            FilterChip(
                                selected = mergeInto?.id == o.id,
                                onClick = { mergeInto = if (mergeInto?.id == o.id) null else o },
                                label = { Text("Same as ${o.name}") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (mergeInto != null) { onSave(a, mergeInto, null, false); return@TextButton }
                val typed = if (balanceText.trim() != initialBalance) com.kharcha.app.domain.parseRupees(balanceText) else null
                onSave(
                    a.copy(
                        name = name.trim().ifBlank { a.name },
                        type = type,
                        statementDay = statementDay.toIntOrNull()?.coerceIn(1, 31) ?: a.statementDay,
                        dueDay = dueDay.toIntOrNull()?.coerceIn(1, 31) ?: a.dueDay,
                        hidden = hidden,
                        creditLimitPaise = if (type == AccountTypes.CARD) com.kharcha.app.domain.parseRupees(limitText) else a.creditLimitPaise,
                    ),
                    null,
                    typed,
                    startFresh && type == AccountTypes.BANK,
                )
            }) { Text(if (mergeInto != null) "Merge" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${a.name}?") },
            text = { Text("Its transactions are removed, and messages about this account number are ignored from now on.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

// ---- Categories --------------------------------------------------------------------

@Composable
fun CategoriesScreen(onBack: () -> Unit) {
    val app = app()
    val cats by remember { app.repository.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    var adding by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Categories") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, "Add category") } },
    ) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(cats.filter { it.name !in Categories.system }, key = { it.name }) { c ->
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.emoji}  ${c.name}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    if (c.name != Categories.OTHER) {
                        IconButton(onClick = { app.appScope.launch { app.repository.deleteCategory(c.name) } }) { Icon(Icons.Default.Delete, "Remove") }
                    }
                }
            }
        }
    }
    if (adding) {
        TextInputDialog(title = "New category", label = "Name", onDismiss = { adding = false }) {
            adding = false
            if (it.isNotBlank()) app.appScope.launch { app.repository.addCategory(it, emoji) }
        }
    }
}


// ---- Not tracked -------------------------------------------------------------------

@Composable
fun NotTrackedScreen(onBack: () -> Unit, onOpenTxn: (Long) -> Unit) {
    val app = app()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { app.repository.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Not tracked") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        val list = s.notTracked
        if (list.isEmpty()) {
            com.kharcha.app.ui.common.EmptyState(
                "Nothing hidden",
                "Open any transaction and turn on \"Don't track this\" to hide it from the app.",
                Modifier.padding(inner),
            )
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    "Tap one and turn off \"Don't track this\" to bring it back.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
            items(list, key = { it.id }) { t -> com.kharcha.app.ui.common.TxnRow(t, s, cats, onClick = { onOpenTxn(t.id) }, showDate = true) }
        }
    }
}
