@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kharcha.app.ui.txns

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.Kinds
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.data.isCard
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.Categories
import com.kharcha.app.domain.Categorizer
import com.kharcha.app.domain.parseRupees
import com.kharcha.app.domain.rupees
import com.kharcha.app.ui.common.CategoryChips
import com.kharcha.app.ui.common.PersonChips
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.common.timeOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Change who a transaction was for, its category and more. With id 0, adds a new one by hand. */
@Composable
fun TxnEditScreen(id: Long, onDone: () -> Unit) {
    val app = app()
    val repo = app.repository
    val context = LocalContext.current
    val snapshot by remember { repo.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { repo.categories }.collectAsStateWithLifecycle(initialValue = emptyList())

    var loaded by remember { mutableStateOf<TxnEntity?>(null) }
    LaunchedEffect(id) {
        loaded = if (id == 0L) {
            TxnEntity(
                accountId = null, amountPaise = 0, kind = Kinds.SPEND, merchant = "", category = Categories.OTHER,
                time = System.currentTimeMillis(), source = "MANUAL",
            )
        } else repo.txn(id).first()
    }
    val original = loaded
    if (original == null) {
        Scaffold(topBar = { TopAppBar(title = { Text("") }, navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) }) {}
        return
    }
    val isNew = original.id == 0L
    val manual = original.source == "MANUAL"

    var amount by remember(original.id) { mutableStateOf(if (isNew) "" else (original.amountPaise / 100.0).let { if (it % 1.0 == 0.0) it.toLong().toString() else "%.2f".format(it) }) }
    var merchant by remember(original.id) { mutableStateOf(original.merchant) }
    var kind by remember(original.id) { mutableStateOf(original.kind) }
    var accountId by remember(original.id) { mutableStateOf(original.accountId) }
    var category by remember(original.id) { mutableStateOf(original.category) }
    var personId by remember(original.id) { mutableStateOf(original.personId) }
    var excluded by remember(original.id) { mutableStateOf(original.excluded) }
    var note by remember(original.id) { mutableStateOf(original.note) }
    var time by remember(original.id) { mutableStateOf(original.time) }
    var rememberIt by remember(original.id) { mutableStateOf(original.merchantKey.isNotBlank()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val isIncome = kind == Kinds.INCOME
    val isOut = Kinds.isOut(kind)
    val canRemember = !manual && original.merchantKey.isNotBlank() && (kind == Kinds.SPEND || kind == Kinds.INCOME || kind == Kinds.REFUND)
    val onBankAccount = snapshot?.account(original.accountId)?.isCard == false

    fun save() {
        val paise = parseRupees(amount)
        if (paise == null || paise <= 0) { error = "Enter the amount"; return }
        if (merchant.isBlank()) { error = "Enter what it was (merchant or a short name)"; return }
        val updated = original.copy(
            amountPaise = paise,
            merchant = merchant.trim(),
            merchantKey = if (manual) (Categorizer.merchantKey(merchant, null) ?: "") else original.merchantKey,
            kind = kind,
            accountId = accountId,
            category = when (kind) {
                Kinds.INCOME -> Categories.INCOME
                Kinds.SELF_IN, Kinds.SELF_OUT -> Categories.TRANSFERS
                Kinds.TRANSFER, Kinds.CARD_PAYMENT -> Categories.CARD_PAYMENT
                else -> category
            },
            personId = if (kind == Kinds.SPEND || kind == Kinds.REFUND || kind == Kinds.INCOME) personId else null,
            excluded = excluded,
            note = note.trim(),
            time = time,
        )
        app.appScope.launch { repo.saveTxn(updated, remember = canRemember && rememberIt) }
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Add by hand" else "Transaction") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (!isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                    TextButton(onClick = { save() }) { Text("Save", fontWeight = FontWeight.SemiBold) }
                },
            )
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (manual) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = kind == Kinds.SPEND, onClick = { kind = Kinds.SPEND }, label = { Text("Spent") })
                    FilterChip(selected = kind == Kinds.INCOME, onClick = { kind = Kinds.INCOME }, label = { Text("Received") })
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it; error = null }, label = { Text("Amount (₹)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = merchant, onValueChange = { merchant = it; error = null }, label = { Text(if (isIncome) "From" else "Where / what") },
                    singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
                )
                Text("Paid from", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = accountId == null, onClick = { accountId = null }, label = { Text("Cash / other") })
                    s.accounts.filter { !it.hidden }.forEach { a ->
                        FilterChip(selected = accountId == a.id, onClick = { accountId = a.id }, label = { Text(a.name) })
                    }
                }
                val d = time.toLocalDate()
                OutlinedButton(onClick = {
                    DatePickerDialog(context, { _, y, m, day ->
                        time = LocalDate.of(y, m + 1, day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }) { Text("Date: ${shortDate(d)}") }
            } else {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            (if (isOut) "" else "+") + rupees(original.amountPaise),
                            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold,
                        )
                        Text("${s.account(original.accountId)?.name ?: ""} · ${shortDate(original.time.toLocalDate())}, ${timeOf(original.time)}",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(kindLabel(original.kind), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                OutlinedTextField(
                    value = merchant, onValueChange = { merchant = it }, label = { Text("Name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
                )
                // What kind of money movement this was (bank accounts only).
                if (onBankAccount && original.kind != Kinds.REFUND) {
                    Text("What was this?", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (Kinds.isOut(original.kind)) {
                            FilterChip(selected = kind == Kinds.SPEND, onClick = { kind = Kinds.SPEND }, label = { Text("A spend") })
                            FilterChip(selected = kind == Kinds.SELF_OUT, onClick = { kind = Kinds.SELF_OUT }, label = { Text("Moved to my other account") })
                            FilterChip(selected = kind == Kinds.TRANSFER, onClick = { kind = Kinds.TRANSFER }, label = { Text("Paid my card bill") })
                        } else {
                            FilterChip(selected = kind == Kinds.INCOME, onClick = { kind = Kinds.INCOME }, label = { Text("Money in") })
                            FilterChip(selected = kind == Kinds.SELF_IN, onClick = { kind = Kinds.SELF_IN }, label = { Text("From my other account") })
                        }
                    }
                }
            }

            if (kind == Kinds.SPEND || kind == Kinds.REFUND || kind == Kinds.INCOME) {
                Text(if (isIncome) "Is this someone paying you back?" else "Whose was it?", style = MaterialTheme.typography.labelLarge)
                PersonChips(
                    people = s.people,
                    selected = personId,
                    onSelect = { personId = it },
                    onAdd = { name -> app.appScope.launch { personId = repo.addPerson(name) } },
                    meLabel = if (isIncome) "No, just money in" else "Me",
                )
            }
            if (kind == Kinds.SPEND || kind == Kinds.REFUND) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                CategoryChips(
                    categories = cats.filter { it.name !in Categories.system },
                    selected = category,
                    onSelect = { category = it },
                    onAdd = { c -> app.appScope.launch { repo.addCategory(c, "") }; category = c },
                )
            }

            if (canRemember) {
                SwitchRow(
                    "Do the same for every \"${original.merchant}\"",
                    "Future ones get this person and category automatically.",
                    rememberIt,
                ) { rememberIt = it }
            }
            SwitchRow(
                "Don't track this",
                if (canRemember) "Hides it from every list and total. With the switch above on, everything from \"${original.merchant}\" is hidden too."
                else "Hides it from every list and total. You can bring it back from More → Not tracked.",
                excluded,
            ) { excluded = it }
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { save() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }

            original.smsBody?.let { body ->
                Spacer(Modifier.height(4.dp))
                Text("Original message", style = MaterialTheme.typography.labelLarge)
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Text(body, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this?") },
            text = { Text("It will be removed from all totals. If it came from an SMS, it won't be read again.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    // Keep a hidden, left-out copy for SMS ones so the message isn't picked up again.
                    app.appScope.launch {
                        if (original.smsKey != null) repo.update(original.copy(excluded = true, needsReview = false, note = "Deleted", accountId = -1))
                        else repo.deleteTxn(original.id)
                    }
                    onDone()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private fun kindLabel(kind: String) = when (kind) {
    Kinds.SPEND -> "Spend"
    Kinds.INCOME -> "Money in"
    Kinds.REFUND -> "Refund"
    Kinds.CARD_PAYMENT -> "Card bill payment received (not counted as spending)"
    Kinds.TRANSFER -> "Paid towards your credit card (not counted as spending)"
    Kinds.SELF_OUT -> "Moved to your other account (not counted as spending)"
    Kinds.SELF_IN -> "From your other account (not counted as income)"
    else -> kind
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
