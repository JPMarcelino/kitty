package com.jmarceli.kitty.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jmarceli.kitty.data.*
import com.jmarceli.kitty.sync.Updates

@Composable
fun HomeScreen(
    bundles: List<SubBundle>?,
    update: Updates.Release?,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onJoin: () -> Unit,
    onProfile: () -> Unit,
    onUpdate: (Updates.Release) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var showArchived by remember { mutableStateOf(false) }
    var fabMenu by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Kitty") },
                actions = {
                    IconButton(onJoin) { Icon(Icons.Rounded.GroupAdd, "Join with a code") }
                    IconButton(onProfile) { PersonAvatar(Repo.myName, 32.dp) }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            if (bundles != null && bundles.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { fabMenu = true },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("New") },
                )
                DropdownMenu(fabMenu, { fabMenu = false }) {
                    DropdownMenuItem({ Text("Share a subscription I pay") }, { fabMenu = false; onNew() },
                        leadingIcon = { Icon(Icons.Rounded.AddCard, null) })
                    DropdownMenuItem({ Text("Join with an invite code") }, { fabMenu = false; onJoin() },
                        leadingIcon = { Icon(Icons.Rounded.GroupAdd, null) })
                }
            }
        },
    ) { pad ->
        when {
            bundles == null -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            bundles.isEmpty() -> Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                if (update != null) UpdateBanner(update, onUpdate, Modifier.padding(16.dp))
                EmptyState("🐱", "Nothing shared yet",
                    "Add a subscription you pay for and invite people to chip in, or join one with a code someone sent you.") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onNew) { Icon(Icons.Rounded.AddCard, null); Spacer(Modifier.width(8.dp)); Text("Share a subscription") }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onJoin) { Icon(Icons.Rounded.GroupAdd, null); Spacer(Modifier.width(8.dp)); Text("Join with a code") }
                    }
                }
            }
            else -> {
                val live = bundles.filter { !it.sub.archived }
                val archived = bundles.filter { it.sub.archived }
                val todo = live.flatMap { b -> b.myTodo.map { b to it } }
                LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp)) {
                    if (update != null) item { UpdateBanner(update, onUpdate, Modifier.padding(bottom = 12.dp)) }
                    item { Totals(live) }
                    if (todo.isNotEmpty()) {
                        item { SectionTitle("Needs you") }
                        item {
                            ListCard {
                                todo.forEachIndexed { i, (b, text) ->
                                    if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                                    ListItem(
                                        headlineContent = { Text(text) },
                                        supportingContent = { Text(b.sub.name) },
                                        leadingContent = { SubAvatar(b.sub.emoji, b.sub.color, 40.dp) },
                                        trailingContent = { Icon(Icons.Rounded.ChevronRight, null) },
                                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                        modifier = Modifier.clickable { onOpen(b.sub.id) },
                                    )
                                }
                            }
                        }
                    }
                    val mine = live.filter { it.isOwner }
                    val theirs = live.filter { !it.isOwner }
                    if (mine.isNotEmpty()) {
                        item { SectionTitle("You pay for") }
                        items(mine, key = { it.sub.id }) { SubCard(it, onOpen); Spacer(Modifier.height(10.dp)) }
                    }
                    if (theirs.isNotEmpty()) {
                        item { SectionTitle("You chip in for") }
                        items(theirs, key = { it.sub.id }) { SubCard(it, onOpen); Spacer(Modifier.height(10.dp)) }
                    }
                    if (archived.isNotEmpty()) {
                        item {
                            TextButton({ showArchived = !showArchived }, Modifier.padding(top = 8.dp)) {
                                Text(if (showArchived) "Hide ended (${archived.size})" else "Show ended (${archived.size})")
                            }
                        }
                        if (showArchived) items(archived, key = { it.sub.id }) { SubCard(it, onOpen); Spacer(Modifier.height(10.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Totals(live: List<SubBundle>) {
    val owed = live.filter { it.isOwner }.groupBy { it.sub.currency }.mapValues { e -> e.value.sumOf { it.owedToMe } }
    val owe = live.filter { !it.isOwner && it.amActive }.groupBy { it.sub.currency }
        .mapValues { e -> e.value.sumOf { it.myStanding?.toPay ?: 0 } }
    val cur = (owed.keys + owe.keys).ifEmpty { setOf("EUR") }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TotalCard("You're owed", cur.map { (owed[it] ?: 0L) to it }, Icons.Rounded.CallReceived,
            MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer, Modifier.weight(1f))
        TotalCard("You owe", cur.map { (owe[it] ?: 0L) to it }, Icons.Rounded.CallMade,
            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, Modifier.weight(1f))
    }
}

@Composable
private fun TotalCard(label: String, amounts: List<Pair<Long, String>>, icon: androidx.compose.ui.graphics.vector.ImageVector,
                      bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(10.dp))
            for ((c, cur) in amounts.filter { it.first != 0L }.ifEmpty { listOf(amounts.first()) }) {
                AmountText(c, cur, MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
fun SubCard(b: SubBundle, onOpen: (String) -> Unit) {
    val s = b.sub
    ListCard(onClick = { onOpen(s.id) }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SubAvatar(s.emoji, s.color, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val next = Ledger.nextBilling(s)
                Text(
                    if (s.archived) "Ended" else if (b.isOwner) "${Money.format(s.totalCents, s.currency)} / ${s.cycle.per} · renews ${Dates.relative(next)}"
                    else "${s.ownerName} pays · renews ${Dates.relative(next)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (b.isOwner) {
                    val (paid, total) = b.paidThisCycle
                    if (total == 0) Text("No one has joined yet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { paid.toFloat() / total }, modifier = Modifier.weight(1f).height(6.dp),
                            drawStopIndicator = {},
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("$paid/$total paid", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    val st = b.myStanding
                    if (st != null && b.amActive) Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusChip(st.status, short = true)
                        Spacer(Modifier.width(8.dp))
                        Text("Your share ${Money.format(b.myMember?.currentShare ?: 0, s.currency)}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (!b.amActive) Text("You left", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (b.isOwner && b.owedToMe > 0) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    AmountText(b.owedToMe, s.currency, color = MaterialTheme.colorScheme.tertiary)
                    Text("owed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (!b.isOwner && (b.myStanding?.toPay ?: 0) > 0) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    AmountText(b.myStanding!!.toPay, s.currency, color = MaterialTheme.colorScheme.primary)
                    Text("to pay", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun UpdateBanner(r: Updates.Release, onUpdate: (Updates.Release) -> Unit, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SystemUpdate, null)
            Spacer(Modifier.width(12.dp))
            Text("Version ${r.version} is available", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton({ onUpdate(r) }) { Text("Update") }
        }
    }
}
