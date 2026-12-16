@file:OptIn(ExperimentalMaterial3Api::class)

package com.kharcha.app.ui.txns

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.Kinds
import com.kharcha.app.data.isCard
import com.kharcha.app.data.Ledger
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.BillingCycle
import com.kharcha.app.domain.rupees
import com.kharcha.app.ui.common.EmptyState
import com.kharcha.app.ui.common.TxnRow
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.dayHeader
import com.kharcha.app.ui.common.monthLabel
import com.kharcha.app.ui.common.shortDate
import java.time.LocalDate
import java.time.YearMonth

private enum class Who(val label: String) { ALL("Everyone"), MINE("Mine"), OTHERS("Others") }

@Composable
fun TxnsScreen(
    initialAccount: Long?,
    initialCycle: Boolean,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenTxn: (Long) -> Unit,
    onAdd: () -> Unit,
    onInsights: () -> Unit,
) {
    val app = app()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { app.repository.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    var accountId by rememberSaveable { mutableStateOf(initialAccount) }
    var byCycle by rememberSaveable { mutableStateOf(initialCycle) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var whoName by rememberSaveable { mutableStateOf(Who.ALL.name) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val who = Who.valueOf(whoName)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Spends") },
                navigationIcon = { if (showBack) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(if (searching) Icons.Default.Close else Icons.Default.Search, "Search")
                    }
                    TextButton(onClick = onInsights) { Text("Charts") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Default.Add, "Add a spend by hand") }
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        val today = LocalDate.now()
        val account = s.account(accountId)
        val cycleMode = byCycle && account?.isCard == true

        // The period on screen: a calendar month, or a card bill cycle.
        val (from, to, periodLabel) = if (cycleMode) {
            var c = BillingCycle.forDate(today, account!!.statementDay)
            repeat(-offset) { c = c.previous(account.statementDay) }
            Triple(c.start, c.end, if (offset == 0) "This bill cycle" else "${shortDate(c.start)} – ${shortDate(c.end)}")
        } else {
            val m = YearMonth.from(today).plusMonths(offset.toLong())
            Triple(m.atDay(1), m.atEndOfMonth(), monthLabel(m.atDay(1)))
        }

        val list = s.visible.asSequence()
            .filter { accountId == null || it.accountId == accountId }
            .filter { val d = it.time.toLocalDate(); !d.isBefore(from) && !d.isAfter(to) }
            .filter {
                when (who) {
                    Who.ALL -> true
                    Who.MINE -> it.personId == null
                    Who.OTHERS -> it.personId != null
                }
            }
            .filter {
                query.isBlank() || it.merchant.contains(query, true) || it.category.contains(query, true) ||
                    s.personName(it.personId).contains(query, true) || it.note.contains(query, true)
            }
            .toList()
        val spent = list.sumOf { Ledger.spendEffect(it) }
        val received = list.filter { it.kind == Kinds.INCOME && !it.excluded }.sumOf { it.amountPaise }

        Column(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding())) {
            if (searching) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Merchant, category, person, note") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = accountId == null, onClick = { accountId = null; byCycle = false; offset = 0 }, label = { Text("All accounts") })
                s.accounts.filter { !it.hidden }.forEach { a ->
                    FilterChip(
                        selected = accountId == a.id,
                        onClick = { accountId = a.id; offset = 0; byCycle = a.isCard },
                        label = { Text(a.name) },
                    )
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Who.entries.forEach { w -> FilterChip(selected = who == w, onClick = { whoName = w.name }, label = { Text(w.label) }) }
                if (account?.isCard == true) {
                    FilterChip(selected = byCycle, onClick = { byCycle = !byCycle; offset = 0 }, label = { Text("By bill cycle") })
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(periodLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Spent ${rupees(spent)}" + if (received > 0) " · In ${rupees(received)}" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
            }
            HorizontalDivider()
            if (list.isEmpty()) {
                EmptyState("Nothing here", "No transactions for this period and filter.")
            } else {
                val byDay = list.groupBy { it.time.toLocalDate() }
                LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    byDay.forEach { (day, txns) ->
                        item(key = "h$day") {
                            Text(
                                dayHeader(day),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 2.dp),
                            )
                        }
                        items(txns, key = { it.id }) { t -> TxnRow(t, s, cats, onClick = { onOpenTxn(t.id) }, showAccount = accountId == null) }
                    }
                }
            }
        }
    }
}
