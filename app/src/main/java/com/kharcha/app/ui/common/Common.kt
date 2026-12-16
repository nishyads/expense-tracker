@file:OptIn(ExperimentalLayoutApi::class)

package com.kharcha.app.ui.common

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kharcha.app.KharchaApp
import com.kharcha.app.MainActivity
import com.kharcha.app.R
import com.kharcha.app.data.CategoryEntity
import com.kharcha.app.data.Kinds
import com.kharcha.app.data.PersonEntity
import com.kharcha.app.data.Repository
import com.kharcha.app.data.Settings
import com.kharcha.app.data.Snapshot
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.rupees
import com.kharcha.app.ui.theme.MoneyColors
import com.kharcha.app.ui.theme.moneyInColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun app(): KharchaApp = LocalContext.current.applicationContext as KharchaApp

@Composable
fun repository(): Repository = app().repository

@Composable
fun settings(): Settings = app().settings

// ---- Dates -------------------------------------------------------------------------

private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val dayYearFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val dayHeaderFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

fun shortDate(d: LocalDate): String = if (d.year == LocalDate.now().year) d.format(dayFmt) else d.format(dayYearFmt)
fun monthLabel(d: LocalDate): String = d.format(monthFmt)
fun timeOf(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).format(timeFmt).lowercase()

fun dayHeader(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (d.year == today.year) d.format(dayHeaderFmt) else d.format(dayYearFmt)
    }
}

fun daysText(n: Int): String = when {
    n == 0 -> "today"
    n == 1 -> "tomorrow"
    n > 1 -> "in $n days"
    n == -1 -> "yesterday"
    else -> "${-n} days ago"
}

// ---- Bits used everywhere ----------------------------------------------------------

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 28.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        action?.invoke()
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            action()
        }
    }
}

/** Each category's colour, used on badges and charts. New categories get one from the palette. */
object CategoryColors {
    private val fixed = mapOf(
        "Food" to Color(0xFFF2994A), "Groceries" to Color(0xFF4CB782), "Shopping" to Color(0xFFE0679C),
        "Travel" to Color(0xFF4F9DE8), "Fuel" to Color(0xFFE5574F), "Bills" to Color(0xFFDDAA22),
        "Subscriptions" to Color(0xFF9B6BE0), "Entertainment" to Color(0xFFD45FBF), "Health" to Color(0xFF2FB5A0),
        "Education" to Color(0xFF5C7CE0), "Cash" to Color(0xFF7FA650), "Transfers" to Color(0xFF8D99AE),
        "EMI" to Color(0xFFB07D4F), "Other" to Color(0xFF9AA0A6), "Money in" to Color(0xFF2E9E6A),
        "Card payment" to Color(0xFF8D99AE), "Refund" to Color(0xFF2E9E6A),
    )
    private val palette = listOf(
        Color(0xFF26A69A), Color(0xFFAB47BC), Color(0xFFFF7043), Color(0xFF42A5F5),
        Color(0xFF9CCC65), Color(0xFFEC407A), Color(0xFF7E57C2), Color(0xFFFFA726),
    )
    fun of(category: String): Color = fixed[category] ?: palette[kotlin.math.abs(category.hashCode()) % palette.size]
}

/** Small round badge with the category's emoji on a soft tint of its colour. */
@Composable
fun CategoryBadge(emoji: String, color: Color = MaterialTheme.colorScheme.surfaceContainer, modifier: Modifier = Modifier) {
    Box(
        modifier.size(38.dp).background(color.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, style = MaterialTheme.typography.bodyLarge) }
}

/** A rupee amount that counts up from zero when it first appears. */
@Composable
fun AnimatedRupees(paise: Long, style: androidx.compose.ui.text.TextStyle, color: Color = Color.Unspecified, fontWeight: FontWeight? = FontWeight.SemiBold) {
    var started by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { started = true }
    val v by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) paise.toFloat() else 0f,
        animationSpec = androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "rupees",
    )
    Text(com.kharcha.app.domain.rupeesShort(v.toLong()), style = style, color = color, fontWeight = fontWeight)
}

/** A fraction that grows from zero when it first appears (for bars). */
@Composable
fun growing(target: Float, durationMs: Int = 700): Float {
    var started by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { started = true }
    val v by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (started) target else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMs, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "grow",
    )
    return v
}

/** "ICICI Card ••1234" → "ICICI ••1234" for tight rows; custom names stay as they are. */
fun com.kharcha.app.data.AccountEntity.shortName(): String = name.replace(" Card ••", " ••")

@Composable
fun PersonTag(name: String) {
    Text(
        name,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MoneyColors.others,
        modifier = Modifier
            .background(MoneyColors.others.copy(alpha = 0.14f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

fun emojiFor(category: String, cats: List<CategoryEntity>): String =
    cats.firstOrNull { it.name == category }?.emoji ?: when (category) {
        com.kharcha.app.domain.Categories.INCOME -> "💰"
        com.kharcha.app.domain.Categories.REFUND -> "↩️"
        com.kharcha.app.domain.Categories.CARD_PAYMENT -> "💳"
        else -> "📦"
    }

/** One transaction line: badge, merchant, account and time, amount. */
@Composable
fun TxnRow(
    t: TxnEntity,
    s: Snapshot,
    cats: List<CategoryEntity>,
    onClick: () -> Unit,
    showDate: Boolean = false,
    showAccount: Boolean = true,
    horizontalPadding: androidx.compose.ui.unit.Dp = 20.dp,
) {
    val isIn = !Kinds.isOut(t.kind)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = horizontalPadding, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CategoryBadge(emojiFor(t.category, cats), CategoryColors.of(t.category))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.merchant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (t.personId != null) {
                    Spacer(Modifier.width(6.dp))
                    PersonTag(s.personName(t.personId))
                }
            }
            val acc = s.account(t.accountId)?.shortName() ?: "Cash"
            val whenText = if (showDate) shortDate(t.time.toLocalDate()) + " · " + timeOf(t.time) else timeOf(t.time)
            val extra = when {
                t.excluded -> " · not tracked"
                t.needsReview -> " · needs a tag"
                Kinds.isSelf(t.kind) -> " · between your accounts"
                t.kind == Kinds.TRANSFER -> " · card bill"
                else -> " · " + t.category
            }
            Text(
                (if (showAccount) "$acc · " else "") + whenText + extra,
                style = MaterialTheme.typography.bodySmall,
                color = if (t.needsReview) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            (if (isIn) "+" else "") + rupees(t.amountPaise),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = when {
                t.excluded || Kinds.isSelf(t.kind) || t.kind == Kinds.TRANSFER -> MaterialTheme.colorScheme.outline
                isIn -> moneyInColor()
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

// ---- Choosing who and what ---------------------------------------------------------

/** "Me" plus everyone added, and a chip to add someone new right there. */
@Composable
fun PersonChips(
    people: List<PersonEntity>,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: (String) -> Unit,
    meLabel: String = "Me",
) {
    var adding by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(meLabel) })
        people.forEach { p ->
            FilterChip(selected = selected == p.id, onClick = { onSelect(p.id) }, label = { Text(p.name) })
        }
        FilterChip(selected = false, onClick = { adding = true }, label = { Text("+ Add") })
    }
    if (adding) {
        TextInputDialog(
            title = "Add a person",
            label = "Name (e.g. Rahul, Brother, Dad)",
            onDismiss = { adding = false },
            onConfirm = { adding = false; if (it.isNotBlank()) onAdd(it) },
        )
    }
}

@Composable
fun CategoryChips(
    categories: List<CategoryEntity>,
    selected: String,
    onSelect: (String) -> Unit,
    onAdd: (String) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { c ->
            FilterChip(selected = selected == c.name, onClick = { onSelect(c.name) }, label = { Text("${c.emoji} ${c.name}") })
        }
        FilterChip(selected = false, onClick = { adding = true }, label = { Text("+ New") })
    }
    if (adding) {
        TextInputDialog(
            title = "New category",
            label = "Name",
            onDismiss = { adding = false },
            onConfirm = { adding = false; if (it.isNotBlank()) onAdd(it) },
        )
    }
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    number: Boolean = false,
    confirmText: String = "Save",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal)
                else KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }) { Text(confirmText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A soft rounded panel that groups one section of a screen, with its title (and an optional link) inside. */
@Composable
fun Panel(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = 6.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = if (action == null) 10.dp else 0.dp),
            )
            action?.invoke()
        }
        content()
    }
}

/** A two-part bar: yours and others', so the split is visible at a glance. */
@Composable
fun SplitBar(mine: Long, others: Long, modifier: Modifier = Modifier) {
    val total = (mine.coerceAtLeast(0) + others.coerceAtLeast(0)).coerceAtLeast(1)
    val mineFrac = (mine.coerceAtLeast(0).toFloat() / total).coerceIn(0f, 1f)
    Row(
        modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (mineFrac > 0f) Box(Modifier.weight(mineFrac).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        if (mineFrac < 1f && others > 0) Box(Modifier.weight(1f - mineFrac).fillMaxHeight().background(MoneyColors.others))
    }
}

/** A horizontal bar for charts: [fraction] of the width filled. */
@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val f = growing(fraction.coerceIn(0.01f, 1f))
        Box(Modifier.fillMaxWidth(f.coerceAtLeast(0.001f)).fillMaxHeight().background(color))
    }
}

// ---- Notifications -----------------------------------------------------------------

object Notifier {
    private const val CHANNEL = "needs_tag"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Spends that need a tag", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A new spend the app couldn't place on its own"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    fun needsTag(context: Context, t: TxnEntity) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_REVIEW, true)
        }
        val pi = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${rupees(t.amountPaise)} · ${t.merchant}")
            .setContentText("Whose spend was this? Tap to tag it.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(t.id.toInt(), n) }
    }
}
