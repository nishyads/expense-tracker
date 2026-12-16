@file:OptIn(ExperimentalMaterial3Api::class)

package com.kharcha.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.kharcha.app.ui.common.AnimatedRupees
import com.kharcha.app.ui.common.Panel
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.CardCycle
import com.kharcha.app.data.Ledger
import com.kharcha.app.data.Snapshot
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.rupees
import com.kharcha.app.domain.rupeesShort
import com.kharcha.app.sms.SmsReader
import com.kharcha.app.ui.common.EmptyState
import com.kharcha.app.ui.common.SectionTitle
import com.kharcha.app.ui.common.SplitBar
import com.kharcha.app.ui.common.TxnRow
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.daysText
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.more.openAppSettings
import com.kharcha.app.ui.theme.MoneyColors
import com.kharcha.app.ui.theme.moneyInColor
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun HomeScreen(
    onOpenTxn: (Long) -> Unit,
    onOpenCardSpends: (Long) -> Unit,
    onOpenAccount: (Long) -> Unit,
    onReview: () -> Unit,
    onPeople: () -> Unit,
    onPerson: (Long) -> Unit,
    onInsights: () -> Unit,
    onAccounts: () -> Unit,
) {
    val app = app()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { app.repository.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    var refreshing by remember { mutableStateOf(false) }
    var monthPrompt by remember { mutableStateOf(true) }
    val hasPermission = SmsReader.hasPermission(context)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kharcha", fontWeight = FontWeight.SemiBold) },
                actions = {
                    if (refreshing) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = {
                        refreshing = true
                        scope.launch { SmsReader.scan(context, app.repository, app.settings); refreshing = false }
                    }) { Icon(Icons.Default.Refresh, contentDescription = "Check for new messages") }
                },
            )
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        val today = LocalDate.now()
        if (s.txns.isEmpty() && s.accounts.isEmpty()) {
            EmptyState(
                title = if (hasPermission) "Nothing yet" else "SMS access is off",
                body = if (hasPermission) "No bank messages found so far. As soon as SBI, Kotak or ICICI send one, it'll show up here."
                else "Kharcha needs SMS access to read your bank messages.",
                modifier = Modifier.padding(inner),
            ) { if (!hasPermission) OutlinedButton(onClick = { openAppSettings(context) }) { Text("Open app settings") } }
            return@Scaffold
        }

        val monthKey = YearMonth.from(today).toString()
        if (monthPrompt && app.settings.monthStartPrompt && app.settings.balancesConfirmedFor != monthKey && s.banks.isNotEmpty()) {
            MonthStartDialog(
                s = s,
                onLater = { monthPrompt = false },
                onSave = { changes ->
                    monthPrompt = false
                    app.settings.balancesConfirmedFor = monthKey
                    if (changes.isNotEmpty()) scope.launch { app.repository.setStartingBalances(changes) }
                },
            )
        }

        val cycles = s.cards.map { Ledger.cardCycle(s, it, today) }
        val review = s.review
        val balances = Ledger.balances(s, today).filter { it.owedPaise > 0 }
        val flow = Ledger.bankFlow(s, YearMonth.from(today))
        val upcoming = Ledger.recurring(s, today).filter { !it.nextExpected.isBefore(today) && it.nextExpected.isBefore(today.plusDays(10)) }

        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (!hasPermission) item {
                NoticeCard("SMS access is off, so new spends won't be picked up.", "Fix") { openAppSettings(context) }
            }

            // 1. The credit card, front and centre.
            cycles.forEach { c -> item(key = "card${c.card.id}") { CardHero(c, Ledger.cardLimit(s, c.card), today, onClick = { onOpenCardSpends(c.card.id) }) } }

            // A quiet pill rather than a banner.
            if (review.isNotEmpty()) item { TagPill(review.size, onReview) }

            cycles.firstOrNull()?.let { c ->
                if (c.txns.isNotEmpty()) item {
                    Panel("On the card this cycle", action = {
                        TextButton(onClick = { onOpenCardSpends(c.card.id) }) { Text("See all ${c.txns.size}") }
                    }) {
                        c.txns.take(5).forEach { t ->
                            TxnRow(t, s, cats, onClick = { onOpenTxn(t.id) }, showDate = true, showAccount = false, horizontalPadding = 16.dp)
                        }
                    }
                }
            }

            if (s.banks.isNotEmpty()) item {
                Panel("Bank balances", action = { TextButton(onClick = onAccounts) { Text("Accounts") } }) {
                    Spacer(Modifier.height(4.dp))
                    Balances(s, onOpenAccount)
                }
            }

            if (balances.isNotEmpty()) item {
                Panel("Owed to you", action = { TextButton(onClick = onPeople) { Text("People") } }) {
                    balances.take(5).forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPerson(b.person.id) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(b.person.name, style = MaterialTheme.typography.bodyLarge)
                                if (b.activeEmis > 0) Text(
                                    "${b.activeEmis} EMI${if (b.activeEmis == 1) "" else "s"} running",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(rupees(b.owedPaise), fontWeight = FontWeight.SemiBold, color = MoneyColors.others)
                        }
                    }
                }
            }

            if (upcoming.isNotEmpty()) item {
                Panel("Coming up") {
                    upcoming.forEach { r ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.merchant, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Usually around ${shortDate(r.nextExpected)} · ${s.account(r.accountId)?.name ?: ""}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text("~" + rupees(r.typicalPaise))
                        }
                    }
                }
            }

            if (s.banks.isNotEmpty()) item {
                Panel("This month, bank accounts") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MiniStat("Money in", "+" + rupeesShort(flow.inPaise), moneyInColor(), Modifier.weight(1f))
                        MiniStat("Spent", rupeesShort(flow.outPaise), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    }
                }
            }

            item {
                TextButton(onClick = onInsights, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text("Spending breakdown and charts →")
                }
            }
        }
    }
}

private val cardGradient = Brush.linearGradient(listOf(Color(0xFF2B3A80), Color(0xFF34509E), Color(0xFF1F7A8C)))
private val onCard = Color.White
private val onCardMuted = Color.White.copy(alpha = 0.72f)
private val othersOnCard = Color(0xFFFFC46B)
private val goodOnCard = Color(0xFF9BE7C0)
private val warnOnCard = Color(0xFFFFB4A6)

/** The credit card, drawn like a card: this cycle (≈60%) | last bill (≈40%), daily spends, limit used. */
@Composable
private fun CardHero(c: CardCycle, limit: com.kharcha.app.data.CardLimit?, today: LocalDate, onClick: () -> Unit) {
    val left = c.cycle.daysLeft(today)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(22.dp)).background(cardGradient).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.card.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = onCard, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = onCardMuted)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.weight(0.6f).padding(end = 14.dp)) {
                    Text("THIS CYCLE", style = MaterialTheme.typography.labelSmall, color = onCardMuted, fontWeight = FontWeight.SemiBold)
                    Text("${shortDate(c.cycle.start)} – ${shortDate(c.cycle.end)}", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                    Spacer(Modifier.height(8.dp))
                    AnimatedRupees(c.myTotalPaise, MaterialTheme.typography.headlineMedium, onCard)
                    Text("your spend", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                    Spacer(Modifier.height(8.dp))
                    if (c.othersTotalPaise > 0) Text(
                        "+ ${rupeesShort(c.othersTotalPaise)} on others",
                        style = MaterialTheme.typography.bodySmall, color = othersOnCard, fontWeight = FontWeight.Medium,
                    )
                    Text("Bill so far ${rupeesShort(c.totalPaise)}", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                    Text(
                        "Closes " + (if (left == 0) "today" else "in $left day${if (left == 1) "" else "s"}"),
                        style = MaterialTheme.typography.bodySmall, color = onCardMuted,
                    )
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.22f)))
                Column(Modifier.weight(0.4f).padding(start = 14.dp)) {
                    Text("LAST BILL", style = MaterialTheme.typography.labelSmall, color = onCardMuted, fontWeight = FontWeight.SemiBold)
                    val b = c.lastBill
                    if (b == null) {
                        Spacer(Modifier.height(8.dp))
                        Text("Shows after your first statement", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                    } else {
                        val dueIn = java.time.temporal.ChronoUnit.DAYS.between(today, b.dueDate).toInt()
                        Text("due ${shortDate(b.dueDate)}", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                        Spacer(Modifier.height(8.dp))
                        Text(rupeesShort(b.amountPaise), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = onCard)
                        if (!b.fromStatement) Text("worked out", style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                        Spacer(Modifier.height(8.dp))
                        if (b.isPaid) {
                            Text("Paid ✓", style = MaterialTheme.typography.bodyMedium, color = goodOnCard, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text(
                                if (b.paidPaise > 0) "${rupeesShort(b.leftPaise)} left" else "Unpaid",
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                color = if (dueIn <= 3) warnOnCard else onCard,
                            )
                            Text(daysText(dueIn), style = MaterialTheme.typography.bodySmall, color = onCardMuted)
                            b.minDuePaise?.let { Text("min ${rupeesShort(it)}", style = MaterialTheme.typography.bodySmall, color = onCardMuted) }
                        }
                    }
                }
            }

            // Spend per day across the cycle: today is bright, days to come are faint.
            Spacer(Modifier.height(14.dp))
            DailyStrip(c, today)

            limit?.let { l ->
                Spacer(Modifier.height(12.dp))
                l.usedFraction?.let { f ->
                    val g = com.kharcha.app.ui.common.growing(f)
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f))) {
                        Box(
                            Modifier.fillMaxWidth(g.coerceAtLeast(0.01f)).fillMaxHeight()
                                .background(if (f > 0.8f) warnOnCard else onCard),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(
                        if (l.usedPaise != null) "${rupeesShort(l.usedPaise!!)} used" else "Available limit",
                        style = MaterialTheme.typography.bodySmall, color = onCardMuted, modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${rupeesShort(l.availablePaise)} available" + (l.limitPaise?.let { " of ${rupeesShort(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = onCardMuted,
                    )
                }
                if (l.limitPaise == null) Text(
                    "Add your total limit in Accounts to see how much is used.",
                    style = MaterialTheme.typography.bodySmall, color = onCardMuted,
                )
            }
        }
    }
}

@Composable
private fun DailyStrip(c: CardCycle, today: LocalDate) {
    val days = generateSequence(c.cycle.start) { it.plusDays(1) }.takeWhile { !it.isAfter(c.cycle.end) }.toList()
    val perDay = c.txns.groupBy { it.time.toLocalDate() }.mapValues { (_, l) -> l.sumOf { Ledger.spendEffect(it) }.coerceAtLeast(0) }
    val max = (perDay.values.maxOrNull() ?: 0L).coerceAtLeast(1)
    val grow = com.kharcha.app.ui.common.growing(1f, 900)
    Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { d ->
            val v = perDay[d] ?: 0L
            val frac = if (d.isAfter(today)) 0.06f else (0.06f + 0.94f * v.toFloat() / max) * grow
            val color = when {
                d == today -> Color.White
                d.isAfter(today) -> Color.White.copy(alpha = 0.14f)
                else -> Color.White.copy(alpha = 0.55f)
            }
            Box(Modifier.weight(1f).fillMaxHeight(frac.coerceIn(0.04f, 1f)).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(shortDate(c.cycle.start), style = MaterialTheme.typography.labelSmall, color = onCardMuted, modifier = Modifier.weight(1f))
        Text(shortDate(c.cycle.end), style = MaterialTheme.typography.labelSmall, color = onCardMuted)
    }
}

/** Bank balances as tiles side by side, with the total underneath. */
@Composable
private fun Balances(s: Snapshot, onOpenAccount: (Long) -> Unit) {
    val all = s.banks.map { it to Ledger.bankBalance(s, it) }
    val scroll = all.size > 2
    Column(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().then(if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        all.forEachIndexed { i, (a, b) ->
            val tint = listOf(Color(0xFF4F7BE8), Color(0xFF2FB5A0), Color(0xFFE0679C), Color(0xFFDDAA22))[i % 4]
            Column(
                (if (scroll) Modifier.width(170.dp) else Modifier.weight(1f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onOpenAccount(a.id) }
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
                    Spacer(Modifier.width(6.dp))
                    Text(a.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))
                if (b != null) AnimatedRupees(b.paise, MaterialTheme.typography.titleLarge)
                else Text("—", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (b != null) "as of ${shortDate(b.asOf.toLocalDate())}" else "set it in Accounts",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    val known = all.mapNotNull { it.second?.paise }
    if (all.size > 1 && known.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Total in bank", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(rupees(known.sum()), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
    }
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

@Composable
private fun NoticeCard(text: String, action: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(action, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
        }
    }
}


/**
 * First open of the month: each bank account's balance on the 1st, rolled over from last month.
 * Keep them as they are, or type the real figure where it's different.
 */
@Composable
private fun MonthStartDialog(
    s: Snapshot,
    onLater: () -> Unit,
    onSave: (List<Pair<com.kharcha.app.data.AccountEntity, Long>>) -> Unit,
) {
    val today = LocalDate.now()
    val rolled = remember { s.banks.associate { it.id to Ledger.bankBalance(s, it)?.paise } }
    val texts = remember {
        androidx.compose.runtime.mutableStateMapOf<Long, String>().apply {
            s.banks.forEach { a -> put(a.id, rolled[a.id]?.let { plain(it) } ?: "") }
        }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onLater,
        title = { Text("Balances for ${java.time.format.DateTimeFormatter.ofPattern("MMMM", java.util.Locale.ENGLISH).format(today)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Carried over from last month. If one doesn't match your bank right now, type the real balance: " +
                        "it becomes the new starting point and the \"Needs a tag\" list is cleared.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                s.banks.forEach { a ->
                    androidx.compose.material3.OutlinedTextField(
                        value = texts[a.id] ?: "",
                        onValueChange = { v -> texts[a.id] = v },
                        label = { Text("${a.name} balance now (₹)") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val changes = s.banks.mapNotNull { a ->
                    val v = com.kharcha.app.domain.parseRupees(texts[a.id] ?: "") ?: return@mapNotNull null
                    if (v == rolled[a.id]) null else a to v
                }
                onSave(changes)
            }) { Text("Keep") }
        },
        dismissButton = { TextButton(onClick = onLater) { Text("Later") } },
    )
}

/** 12345.5 for editing (no ₹ or commas). */
private fun plain(paise: Long): String =
    if (paise % 100 == 0L) (paise / 100).toString() else "%d.%02d".format(paise / 100, kotlin.math.abs(paise % 100))


/** "● 4 to tag ›": small enough to ignore, easy to tap. */
@Composable
private fun TagPill(count: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), horizontalArrangement = Arrangement.End) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick)
                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
            Spacer(Modifier.width(8.dp))
            Text("$count to tag", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
            Text("  ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}
