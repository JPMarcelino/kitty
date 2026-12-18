package com.jmarceli.kitty.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import com.jmarceli.kitty.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                actions = {
                    IconButton(onJoin) { Icon(Icons.Rounded.GroupAdd, "Join with a code") }
                    IconButton(onProfile) { PersonAvatar(Repo.myName, 32.dp) }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            if (bundles != null && bundles.isNotEmpty()) Box {
                ExtendedFloatingActionButton(
                    onClick = { fabMenu = true },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("New") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
                DropdownMenu(fabMenu, { fabMenu = false }, shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    DropdownMenuItem({ Text("Share a subscription I pay") }, { fabMenu = false; onNew() })
                    DropdownMenuItem({ Text("Join with an invite code") }, { fabMenu = false; onJoin() })
                }
            }
        },
    ) { pad ->
        AnimatedContent(
            targetState = when { bundles == null -> 0; bundles.isEmpty() -> 1; else -> 2 },
            transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
            label = "home",
        ) { state ->
          when (state) {
            0 -> Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 3.dp) }
            1 -> Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.Center) {
                if (update != null) UpdateBanner(update, onUpdate, Modifier.padding(horizontal = 16.dp))
                EmptyState(null, "Nothing shared yet",
                    "Add a subscription you pay for and invite people to chip in, or join one with a code someone sent you.",
                    mark = painterResource(R.drawable.ic_launcher_monochrome)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onNew, Modifier.heightIn(min = 48.dp)) { Text("Share a subscription") }
                        Spacer(Modifier.height(4.dp))
                        TextButton(onJoin, Modifier.heightIn(min = 48.dp)) { Text("Join with a code") }
                    }
                }
            }
            else -> {
                val all = bundles.orEmpty()
                val live = all.filter { !it.sub.archived }
                val archived = all.filter { it.sub.archived }
                val todo = live.flatMap { b -> b.myTodo.map { b to it } }
                LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
                    if (update != null) item { UpdateBanner(update, onUpdate, Modifier.padding(horizontal = 16.dp)) }
                    item { Totals(live) }
                    if (todo.isNotEmpty()) {
                        item { SectionTitle("Needs you", Modifier.padding(horizontal = 24.dp)) }
                        item {
                            ListCard(Modifier.padding(horizontal = 16.dp)) {
                                todo.forEach { (b, text) ->
                                    ListItem(
                                        headlineContent = { Text(text) },
                                        supportingContent = { Text(b.sub.name) },
                                        leadingContent = { SubAvatar(b.sub.emoji, b.sub.color, 40.dp) },
                                        trailingContent = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(20.dp)) },
                                        colors = rowColors(),
                                        modifier = Modifier.clickable { onOpen(b.sub.id) },
                                    )
                                }
                            }
                        }
                    }
                    val mine = live.filter { it.isOwner }
                    val theirs = live.filter { !it.isOwner }
                    if (mine.isNotEmpty()) {
                        item { SectionTitle("You pay for", Modifier.padding(horizontal = 24.dp)) }
                        items(mine, key = { it.sub.id }) { SubRow(it, onOpen, Modifier.animateItem()) }
                    }
                    if (theirs.isNotEmpty()) {
                        item { SectionTitle("You chip in for", Modifier.padding(horizontal = 24.dp)) }
                        items(theirs, key = { it.sub.id }) { SubRow(it, onOpen, Modifier.animateItem()) }
                    }
                    if (archived.isNotEmpty()) {
                        item {
                            TextButton({ showArchived = !showArchived }, Modifier.padding(start = 12.dp, top = 8.dp)) {
                                Text(if (showArchived) "Hide ended (${archived.size})" else "Show ended (${archived.size})")
                            }
                        }
                        if (showArchived) items(archived, key = { it.sub.id }) { SubRow(it, onOpen, Modifier.animateItem()) }
                    }
                }
            }
          }
        }
    }
}

/** The bright spot: what you're owed and what you owe, as plain numbers on the page. */
@Composable
private fun Totals(live: List<SubBundle>) {
    val owed = live.filter { it.isOwner }.groupBy { it.sub.currency }.mapValues { e -> e.value.sumOf { it.owedToMe } }
    val owe = live.filter { !it.isOwner && it.amActive }.groupBy { it.sub.currency }
        .mapValues { e -> e.value.sumOf { it.myStanding?.toPay ?: 0 } }
    val cur = (owed.keys + owe.keys).ifEmpty { setOf("EUR") }
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 4.dp, bottom = 8.dp)) {
        Total("Owed to you", cur.map { (owed[it] ?: 0L) to it }, Modifier.weight(1f))
        Total("You owe", cur.map { (owe[it] ?: 0L) to it }, Modifier.weight(1f), accent = true)
    }
}

@Composable
private fun Total(label: String, amounts: List<Pair<Long, String>>, modifier: Modifier, accent: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(2.dp))
        for ((c, cur) in amounts.filter { it.first != 0L }.ifEmpty { listOf(amounts.first()) }) {
            AmountText(c, cur, MaterialTheme.typography.headlineLarge.copy(fontSize = 30.sp),
                color = if (accent && c > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun SubRow(b: SubBundle, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val s = b.sub
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.fillMaxWidth().clickable { onOpen(s.id) }.padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SubAvatar(s.emoji, s.color, 44.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            // two lines, so large text wraps the price and status instead of cutting them off
            Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val next = Ledger.nextBilling(s)
            val line = when {
                s.archived -> "Ended"
                b.isOwner -> {
                    val (paid, total) = b.paidThisCycle
                    "${Money.format(s.totalCents, s.currency)} / ${s.cycle.per} · " +
                        if (total == 0) "no one joined yet" else "$paid of $total paid"
                }
                !b.amActive -> "You left"
                else -> "${s.ownerName} · renews ${Dates.relative(next)}"
            }
            Text(line, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        val st = b.myStanding
        when {
            b.isOwner && b.owedToMe > 0 -> Column(horizontalAlignment = Alignment.End) {
                AmountText(b.owedToMe, s.currency)
                Text("to collect", style = MaterialTheme.typography.labelMedium, color = muted)
            }
            !b.isOwner && st != null && b.amActive -> Column(horizontalAlignment = Alignment.End) {
                AmountText(if (st.toPay > 0) st.toPay else b.myMember?.currentShare ?: 0, s.currency,
                    color = if (st.toPay > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                StatusChip(st.status, short = true)
            }
        }
    }
}

@Composable
fun UpdateBanner(r: Updates.Release, onUpdate: (Updates.Release) -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().padding(bottom = 12.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Version ${r.version} is available", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton({ onUpdate(r) }) { Text("Update") }
        }
    }
}
