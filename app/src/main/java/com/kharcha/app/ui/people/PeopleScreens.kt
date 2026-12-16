@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kharcha.app.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.AccountEntity
import com.kharcha.app.data.EmiEntity
import com.kharcha.app.data.Kinds
import com.kharcha.app.data.Ledger
import com.kharcha.app.data.plan
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.parseRupees
import com.kharcha.app.domain.rupees
import com.kharcha.app.ui.common.EmptyState
import com.kharcha.app.ui.common.SectionTitle
import com.kharcha.app.ui.common.TextInputDialog
import com.kharcha.app.ui.common.TxnRow
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.theme.MoneyColors
import com.kharcha.app.ui.theme.moneyInColor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PeopleScreen(onOpenPerson: (Long) -> Unit) {
    val app = app()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    var adding by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("People") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add person") })
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        val balances = Ledger.balances(s, LocalDate.now())
        if (balances.isEmpty()) {
            EmptyState(
                "No one yet",
                "Add friends, your brother or Dad here, or straight from any spend. Spends you tag to them and their EMIs add up to what they owe you.",
                Modifier.padding(inner),
            )
        } else {
            val total = balances.sumOf { it.owedPaise.coerceAtLeast(0) }
            LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    Card(
                        Modifier.fillMaxWidth().padding(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Owed to you in total", style = MaterialTheme.typography.labelLarge)
                            Text(rupees(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = MoneyColors.others)
                        }
                    }
                }
                items(balances, key = { it.person.id }) { b ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenPerson(b.person.id) }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(b.person.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                buildString {
                                    append("Charged ${rupees(b.chargedPaise)} · paid back ${rupees(b.paidBackPaise)}")
                                    if (b.activeEmis > 0) append(" · ${b.activeEmis} EMI${if (b.activeEmis == 1) "" else "s"}")
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        when {
                            b.owedPaise > 0 -> Text(rupees(b.owedPaise), fontWeight = FontWeight.SemiBold, color = MoneyColors.others)
                            b.owedPaise < 0 -> Text("You owe ${rupees(-b.owedPaise)}", fontWeight = FontWeight.SemiBold)
                            else -> Text("Settled ✓", color = moneyInColor())
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                }
            }
        }
    }
    if (adding) {
        TextInputDialog(title = "Add a person", label = "Name", onDismiss = { adding = false }, onConfirm = { name ->
            adding = false
            if (name.isNotBlank()) app.appScope.launch { app.repository.addPerson(name) }
        })
    }
}

/**
 * One person: what's on your accounts for them, their EMIs and what they've paid back.
 * personId 0 shows your own EMIs (so the card bill estimate includes them).
 */
@Composable
fun PersonScreen(personId: Long, onBack: () -> Unit, onOpenTxn: (Long) -> Unit) {
    val app = app()
    val repo = app.repository
    val snapshot by remember { repo.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { repo.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var editingEmi by remember { mutableStateOf<EmiEntity?>(null) }
    val isMe = personId == 0L

    val s = snapshot
    val person = s?.people?.firstOrNull { it.id == personId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isMe) "Your own EMIs" else person?.name ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (!isMe && person != null) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Remove from list") }, onClick = {
                                menu = false
                                app.appScope.launch { repo.archivePerson(person) }
                                onBack()
                            })
                        }
                    }
                },
            )
        },
    ) { inner ->
        if (s == null || (!isMe && person == null)) return@Scaffold
        val today = LocalDate.now()
        val month = YearMonth.from(today)
        val pid: Long? = if (isMe) null else personId
        val emis = s.emis.filter { it.personId == pid }
        val balance = if (isMe) null else Ledger.balances(s, today).firstOrNull { it.person.id == personId }
        val txns = if (isMe) emptyList() else s.txns.filter { it.personId == personId && !it.excluded && (it.accountId == null || s.account(it.accountId) != null) }
        val payments = if (isMe) emptyList() else s.settlements.filter { it.personId == personId }

        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (balance != null) item {
                Card(
                    Modifier.fillMaxWidth().padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text(if (balance.owedPaise >= 0) "Owes you" else "You owe them", style = MaterialTheme.typography.labelLarge)
                        Text(rupees(kotlin.math.abs(balance.owedPaise)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Charged ${rupees(balance.chargedPaise)} so far (EMIs counted as they're billed) · paid back ${rupees(balance.paidBackPaise)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { paying = true }) { Text("Record payment") }
                            OutlinedButton(onClick = { editingEmi = newEmi(pid, s.cards.firstOrNull()) }) { Text("Add EMI") }
                        }
                    }
                }
            }
            if (isMe) item {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "EMIs on your card for your own purchases. Their monthly instalment is added to the card's bill estimate and to your spend.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { editingEmi = newEmi(null, s.cards.firstOrNull()) }) { Text("Add EMI") }
                }
            }

            if (emis.isNotEmpty()) {
                item { SectionTitle("EMIs") }
                items(emis, key = { "e${it.id}" }) { e ->
                    val plan = e.plan()
                    val billed = plan?.billedBy(month) ?: 0
                    Column(Modifier.fillMaxWidth().clickable { editingEmi = e }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("${rupees(e.monthlyPaise)}/month", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { billed.toFloat() / e.months.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "$billed of ${e.months} billed · ${rupees((e.months - billed).coerceAtLeast(0) * e.monthlyPaise)} still to come" +
                                (plan?.let { " · ends ${it.lastMonth.format(monthShort)}" } ?: "") +
                                (s.account(e.accountId)?.let { " · ${it.name}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (payments.isNotEmpty()) {
                item { SectionTitle("Payments recorded") }
                items(payments, key = { "s${it.id}" }) { p ->
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Paid back " + rupees(p.amountPaise), color = moneyInColor(), fontWeight = FontWeight.Medium)
                            Text(shortDate(p.time.toLocalDate()) + (if (p.note.isNotBlank()) " · ${p.note}" else ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { app.appScope.launch { repo.deleteSettlement(p.id) } }) { Icon(Icons.Default.Close, "Remove") }
                    }
                }
            }

            if (txns.isNotEmpty()) {
                item { SectionTitle("Spends and money from them") }
                items(txns, key = { "t${it.id}" }) { t -> TxnRow(t, s, cats, onClick = { onOpenTxn(t.id) }, showDate = true) }
            } else if (!isMe) item {
                Text(
                    "Tag a spend to ${person?.name} (from the spend, or in \"Needs a tag\") and it shows up here. When they pay you back by UPI, tag that money-in to them too.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }

        if (paying && balance != null) {
            val owed = balance.owedPaise.coerceAtLeast(0)
            PaymentDialog(owed, onDismiss = { paying = false }) { amount, note ->
                paying = false
                app.appScope.launch { repo.recordPayment(personId, amount, note) }
            }
        }
        editingEmi?.let { e ->
            EmiDialog(e, s.cards, onDismiss = { editingEmi = null }, onDelete = if (e.id != 0L) ({
                editingEmi = null
                app.appScope.launch { repo.deleteEmi(e.id) }
            }) else null) { saved ->
                editingEmi = null
                app.appScope.launch { repo.saveEmi(saved) }
            }
        }
    }
    if (renaming && person != null) {
        TextInputDialog(title = "Rename", label = "Name", initial = person.name, onDismiss = { renaming = false }) {
            renaming = false
            if (it.isNotBlank()) app.appScope.launch { repo.renamePerson(person, it) }
        }
    }
}

private val monthShort = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

private fun newEmi(personId: Long?, card: AccountEntity?) = EmiEntity(
    personId = personId, accountId = card?.id, label = "", monthlyPaise = 0, months = 6,
    firstMonth = YearMonth.now().toString(),
)

@Composable
private fun PaymentDialog(owedPaise: Long, onDismiss: () -> Unit, onSave: (Long, String) -> Unit) {
    var amount by remember { mutableStateOf(if (owedPaise > 0) (owedPaise / 100).toString() else "") }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record a payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "For cash or money that didn't come into your tracked accounts. If it came by UPI to SBI or Kotak, tag that money-in to them instead.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it; error = false }, label = { Text("Amount (₹)") }, singleLine = true,
                    isError = error, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = parseRupees(amount)
                if (p == null || p <= 0) error = true else onSave(p, note.trim())
            }) { Text(if (owedPaise > 0 && parseRupees(amount) == owedPaise) "Mark settled" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EmiDialog(
    emi: EmiEntity,
    cards: List<AccountEntity>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (EmiEntity) -> Unit,
) {
    var label by remember { mutableStateOf(emi.label) }
    var monthly by remember { mutableStateOf(if (emi.monthlyPaise > 0) (emi.monthlyPaise / 100.0).toString().removeSuffix(".0") else "") }
    var months by remember { mutableStateOf(emi.months.toString()) }
    var first by remember { mutableStateOf(runCatching { YearMonth.parse(emi.firstMonth) }.getOrDefault(YearMonth.now())) }
    var accountId by remember { mutableStateOf(emi.accountId) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (emi.id == 0L) "Add EMI" else "Edit EMI") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label, onValueChange = { label = it }, label = { Text("What for (e.g. iPhone)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = monthly, onValueChange = { monthly = it }, label = { Text("Monthly instalment (₹)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = months, onValueChange = { months = it.filter { c -> c.isDigit() } }, label = { Text("Number of months") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Text("First instalment billed in", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { first = first.minusMonths(1) }) { Text("◀") }
                    Text(first.format(monthShort), modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    TextButton(onClick = { first = first.plusMonths(1) }) { Text("▶") }
                }
                if (cards.isNotEmpty()) {
                    Text("On card", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        cards.forEach { c -> FilterChip(selected = accountId == c.id, onClick = { accountId = c.id }, label = { Text(c.name) }) }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (onDelete != null) {
                    Spacer(Modifier.width(1.dp))
                    TextButton(onClick = onDelete) { Text("Delete this EMI", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = parseRupees(monthly)
                val n = months.toIntOrNull()
                when {
                    label.isBlank() -> error = "Add what it's for"
                    p == null || p <= 0 -> error = "Enter the monthly amount"
                    n == null || n <= 0 -> error = "Enter the number of months"
                    else -> onSave(emi.copy(label = label.trim(), monthlyPaise = p, months = n, firstMonth = first.toString(), accountId = accountId))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
