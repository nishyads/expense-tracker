@file:OptIn(ExperimentalMaterial3Api::class)

package com.kharcha.app.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.data.CategoryEntity
import com.kharcha.app.data.Snapshot
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.data.toLocalDate
import com.kharcha.app.domain.Categories
import com.kharcha.app.domain.rupees
import com.kharcha.app.ui.common.CategoryChips
import com.kharcha.app.ui.common.EmptyState
import com.kharcha.app.ui.common.PersonChips
import com.kharcha.app.ui.common.app
import com.kharcha.app.ui.common.shortDate
import com.kharcha.app.ui.common.timeOf
import kotlinx.coroutines.launch

/** The short list of spends the app couldn't place: tap who it was for and what it was. */
@Composable
fun ReviewScreen(onBack: () -> Unit, onOpenTxn: (Long) -> Unit) {
    val app = app()
    val repo = app.repository
    val snapshot by remember { repo.snapshot }.collectAsStateWithLifecycle(initialValue = null)
    val cats by remember { repo.categories }.collectAsStateWithLifecycle(initialValue = emptyList())
    val s = snapshot
    val list = s?.review.orEmpty()
    val spendCats = cats.filter { it.name !in Categories.system }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Needs a tag") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (list.size > 1) TextButton(onClick = { app.appScope.launch { repo.allReviewedAsMine(list) } }) { Text("All mine") }
                },
            )
        },
    ) { inner ->
        if (s == null) return@Scaffold
        if (list.isEmpty()) {
            EmptyState("All tagged", "Nothing waiting. New spends the app can't place will show up here.", Modifier.padding(inner))
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(top = inner.calculateTopPadding()),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Pick who it was for and what it was. The app remembers the merchant, so next time it's tagged by itself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(list, key = { it.id }) { t -> ReviewCard(t, s, spendCats, onOpenTxn) }
        }
    }
}

@Composable
private fun ReviewCard(t: TxnEntity, s: Snapshot, cats: List<CategoryEntity>, onOpenTxn: (Long) -> Unit) {
    val app = app()
    val repo = app.repository
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.merchant, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${s.account(t.accountId)?.name ?: ""} · ${shortDate(t.time.toLocalDate())}, ${timeOf(t.time)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(rupees(t.amountPaise), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text("Whose?", style = MaterialTheme.typography.labelLarge)
            PersonChips(
                people = s.people,
                selected = t.personId,
                onSelect = { id -> app.appScope.launch { repo.update(t.copy(personId = id)) } },
                onAdd = { name -> app.appScope.launch { val id = repo.addPerson(name); repo.update(t.copy(personId = id)) } },
            )
            Text("What was it?", style = MaterialTheme.typography.labelLarge)
            CategoryChips(
                categories = cats,
                selected = t.category,
                onSelect = { c -> app.appScope.launch { repo.update(t.copy(category = c)) } },
                onAdd = { c -> app.appScope.launch { repo.addCategory(c, ""); repo.update(t.copy(category = c)) } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onOpenTxn(t.id) }) { Text("More options") }
                Row(Modifier.weight(1f)) {}
                Button(onClick = { app.appScope.launch { repo.saveTxn(t, remember = true) } }) { Text("Done") }
            }
        }
    }
}
