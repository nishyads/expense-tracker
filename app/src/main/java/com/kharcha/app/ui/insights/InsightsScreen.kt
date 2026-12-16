@file:OptIn(ExperimentalMaterial3Api::class)

package com.kharcha.app.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.kharcha.app.data.Ledger
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.rupees
import com.kharcha.app.domain.rupeesShort
import com.kharcha.app.ui.common.Bar
import com.kharcha.app.ui.common.CategoryColors
import com.kharcha.app.ui.common.growing
import com.kharcha.app.ui.common.SectionTitle
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.emojiFor
import com.kharcha.app.ui.common.monthLabel
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.theme.MoneyColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The detailed view: where the money went, month by month. */
@Composable
fun InsightsScreen(onBack: () -> Unit) {
    val app = app()
    val snapshot by remember { app.repository.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { app.repository.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var mineOnly by rememberSaveable { mutableStateOf(true) }
    var sourceName by rememberSaveable { mutableStateOf(Ledger.Source.ALL.name) }
    val source = Ledger.Source.valueOf(sourceName)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Breakdown") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { inner ->
        val s = snapshot ?: return@Scaffold
        val today = LocalDate.now()
        val month = YearMonth.from(today).plusMonths(offset.toLong())
        val src = if (s.cardOnly) Ledger.Source.ALL else source
        val byCat = Ledger.byCategory(s, month.atDay(1), month.atEndOfMonth(), mineOnly, src)
        val tracked = s.visible.filter { Ledger.inSource(s, it, src) }
        val total = byCat.sumOf { it.second }
        val maxCat = byCat.maxOfOrNull { it.second } ?: 1L

        // Last six months of spending, yours and others'.
        val months = (5 downTo 0).map { YearMonth.from(today).minusMonths(it.toLong()) }
        val trend = months.map { m ->
            val inMonth = tracked.filter { YearMonth.from(it.time.toLocalDate()) == m }
            Triple(
                m,
                inMonth.filter { it.personId == null }.sumOf { Ledger.spendEffect(it) },
                inMonth.filter { it.personId != null }.sumOf { Ledger.spendEffect(it) },
            )
        }
        val maxMonth = trend.maxOfOrNull { it.second + it.third }?.coerceAtLeast(1) ?: 1L
        val recurring = Ledger.recurring(s, today)
        val othersThisMonth = tracked.filter { YearMonth.from(it.time.toLocalDate()) == month && it.personId != null }
            .groupBy { it.personId }.mapValues { (_, l) -> l.sumOf { Ledger.spendEffect(it) } }.filter { it.value > 0 }

        LazyColumn(Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier") }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(monthLabel(month.atDay(1)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(rupees(total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = { offset++ }, enabled = offset < 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
                }
            }
            if (!s.cardOnly) item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ledger.Source.entries.forEach { src ->
                        FilterChip(selected = source == src, onClick = { sourceName = src.name }, label = { Text(src.label) })
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mineOnly, onClick = { mineOnly = true }, label = { Text("Just mine") })
                    FilterChip(selected = !mineOnly, onClick = { mineOnly = false }, label = { Text("Including others") })
                }
            }
            item {
                Text(
                    "Card bill payments and money moved between your own accounts are never counted here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            if (byCat.isNotEmpty()) item { Donut(byCat, total) }
            item { SectionTitle("By category") }
            if (byCat.isEmpty()) item {
                Text("No spends this month.", Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(byCat) { (cat, amount) ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Row {
                        Text("${emojiFor(cat, cats)}  $cat", modifier = Modifier.weight(1f))
                        Text(rupees(amount), fontWeight = FontWeight.Medium)
                        Text(
                            "  ${if (total > 0) (amount * 100 / total) else 0}%",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(48.dp),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Bar(amount.toFloat() / maxCat, CategoryColors.of(cat))
                }
            }

            if (othersThisMonth.isNotEmpty()) {
                item { SectionTitle("Spent on others this month") }
                items(othersThisMonth.entries.sortedByDescending { it.value }.toList()) { (pid, amount) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text(s.personName(pid), modifier = Modifier.weight(1f))
                        Text(rupees(amount), color = MoneyColors.others, fontWeight = FontWeight.Medium)
                    }
                }
            }

            item { SectionTitle("Last 6 months") }
            item {
                Row(
                    Modifier.fillMaxWidth().height(180.dp).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    trend.forEach { (m, mine, others) ->
                        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                            Text(rupeesShortK(mine + others), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Spacer(Modifier.height(4.dp))
                            val h = 130f * (mine + others).coerceAtLeast(0) / maxMonth * growing(1f, 900)
                            val hOthers = if (mine + others > 0) h * others.coerceAtLeast(0) / (mine + others) else 0f
                            Box(
                                Modifier.fillMaxWidth().height((h - hOthers).coerceAtLeast(2f).dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                            )
                            if (hOthers >= 1f) Box(Modifier.fillMaxWidth().height(hOthers.dp).background(MoneyColors.others))
                            Spacer(Modifier.height(4.dp))
                            Text(m.format(monthAbbr), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(10.dp).height(10.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)))
                    Text("  Mine    ", style = MaterialTheme.typography.labelSmall)
                    Box(Modifier.width(10.dp).height(10.dp).background(MoneyColors.others, RoundedCornerShape(2.dp)))
                    Text("  On others", style = MaterialTheme.typography.labelSmall)
                }
            }

            if (recurring.isNotEmpty()) {
                item { SectionTitle("Repeating payments") }
                items(recurring) { r ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.merchant)
                            Text(
                                "Seen ${r.times} months · next around ${shortDate(r.nextExpected)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(rupees(r.typicalPaise) + "/mo", fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

private val monthAbbr = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

private fun rupeesShortK(paise: Long): String {
    val r = paise / 100
    return when {
        r >= 100_000 -> "₹%.1fL".format(r / 100_000.0)
        r >= 1_000 -> "₹%.1fk".format(r / 1_000.0)
        else -> rupeesShort(paise)
    }
}


/** Top categories as a ring, the month's total in the middle. */
@Composable
private fun Donut(byCat: List<Pair<String, Long>>, total: Long) {
    val top = byCat.take(5)
    val rest = byCat.drop(5).sumOf { it.second }
    val slices = top.map { (c, v) -> CategoryColors.of(c) to v } + (if (rest > 0) listOf(androidx.compose.ui.graphics.Color(0xFFB0B4BA) to rest) else emptyList())
    val sweep = growing(1f, 900)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.size(170.dp)) {
            val stroke = 26.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            var start = -90f
            val sum = slices.sumOf { it.second }.coerceAtLeast(1).toFloat()
            slices.forEach { (color, v) ->
                val angle = 360f * v / sum * sweep
                if (angle > 1.5f) drawArc(color, start + 0.75f, angle - 1.5f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                start += angle
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(rupeesShortK(total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
