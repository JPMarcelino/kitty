package com.jmarceli.kitty.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jmarceli.kitty.BuildConfig
import com.jmarceli.kitty.data.*
import com.jmarceli.kitty.sync.Sync
import java.time.LocalDate

private enum class Tab(val label: String) { PEOPLE("People"), ACTIVITY("Activity"), HISTORY("History") }

private sealed interface Sheet {
    data object Pay : Sheet
    data class Record(val member: Member?) : Sheet
    data object Split : Sheet
    data object Invite : Sheet
    data object Share : Sheet
    data object Leave : Sheet
    data object Archive : Sheet
    data class MemberInfo(val m: Member) : Sheet
    data class AcceptJoin(val r: Request) : Sheet
    data class Decline(val r: Request) : Sheet
    data class Reject(val p: Payment) : Sheet
    data class Remove(val m: Member) : Sheet
}

@Composable
fun SubScreen(subId: String, onBack: () -> Unit, onEdit: (Sub) -> Unit) {
    val bundle by remember(subId) { Bundles.one(subId) }.collectAsState(initial = null)
    val events by remember(subId) { Repo.events(subId) }.collectAsState(initial = null)
    val b = bundle
    val actions = LocalActions.current
    DisposableEffect(subId) { Sync.openSub = subId; onDispose { Sync.openSub = null } }
    BackHandler(onBack = onBack)

    if (b == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // The owner's phone applies a split as soon as everyone has agreed.
    LaunchedEffect(b.requests) {
        if (b.isOwner && b.requests.any { it.kind == ReqKind.SPLIT && it.state == ReqState.PENDING && it.everyoneAgreed })
            runCatching { Repo.finalizeSplits(b.sub, b.members, b.requests) }
    }

    var tab by rememberSaveable(subId) { mutableStateOf(if (b.isOwner) Tab.PEOPLE else Tab.ACTIVITY) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var menu by remember { mutableStateOf(false) }
    val s = b.sub

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SubAvatar(s.emoji, s.color, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(s.name, maxLines = 1)
                    }
                },
                actions = {
                    if (b.isOwner && !s.archived) IconButton({ sheet = Sheet.Invite }) { Icon(Icons.Rounded.PersonAdd, "Invite") }
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        if (b.isOwner) {
                            DropdownMenuItem({ Text("Edit details") }, { menu = false; onEdit(s) }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                            DropdownMenuItem({ Text("Change price or split") }, { menu = false; sheet = Sheet.Split }, leadingIcon = { Icon(Icons.Rounded.PieChart, null) })
                            DropdownMenuItem({ Text("Record a payment") }, { menu = false; sheet = Sheet.Record(null) }, leadingIcon = { Icon(Icons.Rounded.AddCard, null) })
                            DropdownMenuItem({ Text("Invite people") }, { menu = false; sheet = Sheet.Invite }, leadingIcon = { Icon(Icons.Rounded.PersonAdd, null) })
                            HorizontalDivider()
                            DropdownMenuItem({ Text(if (s.archived) "Reopen" else "End subscription") }, { menu = false; sheet = Sheet.Archive },
                                leadingIcon = { Icon(if (s.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, null) })
                        } else if (b.amActive) {
                            DropdownMenuItem({ Text("Propose a different share") }, { menu = false; sheet = Sheet.Share }, leadingIcon = { Icon(Icons.Rounded.Tune, null) })
                            DropdownMenuItem({ Text("Ask to leave") }, { menu = false; sheet = Sheet.Leave }, leadingIcon = { Icon(Icons.Rounded.Logout, null) })
                        } else {
                            DropdownMenuItem({ Text("You left this subscription") }, { menu = false }, enabled = false)
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Hero(b, onPay = { sheet = Sheet.Pay }, onCollect = { tab = Tab.PEOPLE })
            PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.surface) {
                Tab.entries.forEach { t ->
                    val badge = when (t) {
                        Tab.PEOPLE -> if (b.isOwner) b.pendingRequests.count { it.kind != ReqKind.SPLIT } + b.pendingPayments.size else 0
                        Tab.ACTIVITY -> b.pendingRequests.count { it.kind == ReqKind.SPLIT && b.me in it.required && it.responses[b.me] == null }
                        Tab.HISTORY -> 0
                    }
                    Tab(tab == t, { tab = t }, text = {
                        BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) { Text(t.label) }
                    })
                }
            }
            when (tab) {
                Tab.PEOPLE -> PeopleTab(b, open = { sheet = it })
                Tab.ACTIVITY -> ActivityTab(b, events, open = { sheet = it })
                Tab.HISTORY -> HistoryTab(b, open = { sheet = it })
            }
        }
    }

    val close = { sheet = null }
    when (val sh = sheet) {
        null -> {}
        Sheet.Pay -> PaySheet(b, close)
        is Sheet.Record -> RecordSheet(b, sh.member, close)
        Sheet.Split -> SplitSheet(b, close)
        Sheet.Invite -> InviteSheet(b, close)
        Sheet.Share -> ShareSheet(b, close)
        is Sheet.MemberInfo -> MemberSheet(b, sh.m, close, open = { sheet = it })
        is Sheet.AcceptJoin -> AcceptJoinDialog(b, sh.r, close)
        Sheet.Leave -> AskDialog("Ask to leave ${s.name}?", "${s.ownerName} will be asked to confirm. Anything you still owe stays on your tab.",
            "Send request", close, fieldLabel = "Message (optional)", icon = Icons.Rounded.Logout) { note ->
            actions.run("Request sent", onOk = close) { Repo.requestLeave(s, note) }
        }
        Sheet.Archive -> AskDialog(if (s.archived) "Reopen ${s.name}?" else "End ${s.name}?",
            if (s.archived) "Shares will be due again from the next billing date." else "No new shares will be due. Existing balances and history stay visible.",
            if (s.archived) "Reopen" else "End it", close, destructive = !s.archived) {
            actions.run(onOk = close) { Repo.setArchived(s, !s.archived) }
        }
        is Sheet.Decline -> AskDialog("Decline ${sh.r.userName}'s request?", null, "Decline", close, fieldLabel = "Reason (optional)") { note ->
            actions.run(onOk = close) { Repo.resolveRequest(s, sh.r, false, note = note) }
        }
        is Sheet.Reject -> AskDialog("Didn't receive it?", "${sh.p.userName} will see that you haven't received ${Money.format(sh.p.amountCents, s.currency)}.",
            "Mark not received", close, fieldLabel = "Note (optional)") { note ->
            actions.run(onOk = close) { Repo.resolvePayment(s, sh.p, false, note) }
        }
        is Sheet.Remove -> AskDialog("Remove ${sh.m.name}?", "They won't be charged from today. What they owe stays on record.",
            "Remove", close, fieldLabel = "Message (optional)", destructive = true) { note ->
            actions.run(onOk = close) { Repo.removeMember(s, sh.m, note) }
        }
    }
}

// ── Hero ────────────────────────────────────────────────────────────────────

@Composable
private fun Hero(b: SubBundle, onPay: () -> Unit, onCollect: () -> Unit) {
    val s = b.sub
    val c = MaterialTheme.colorScheme
    Card(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = c.primaryContainer, contentColor = c.onPrimaryContainer),
    ) {
        Column(Modifier.padding(20.dp).animateContentSize()) {
            val next = Ledger.nextBilling(s)
            if (b.isOwner) {
                val owed = b.owedToMe
                Text(if (owed > 0) "Still to collect" else "All collected", style = MaterialTheme.typography.labelLarge)
                AmountText(owed, s.currency, MaterialTheme.typography.displaySmall)
                Spacer(Modifier.height(4.dp))
                val (paid, total) = b.paidThisCycle
                Text(
                    "${Money.format(s.totalCents, s.currency)} / ${s.cycle.per} · your part ${Money.format(Ledger.ownerShare(s, b.members), s.currency)}" +
                        if (total > 0) " · $paid of $total paid this cycle" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (b.pendingPayments.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onCollect) { Text("Review ${b.pendingPayments.size} payment${if (b.pendingPayments.size > 1) "s" else ""}") }
                }
            } else {
                val st = b.myStanding
                val m = b.myMember
                if (st == null || m == null || !b.amActive) {
                    Text(if (b.amActive) "You're in" else "You're no longer in this", style = MaterialTheme.typography.titleMedium)
                    if (st != null && st.balance > 0) Text("You still owe ${Money.format(st.toPay, s.currency)}")
                } else {
                    val look = statusLook(st.status)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (st.status) {
                                Ledger.Status.SETTLED -> "You're all paid up"
                                Ledger.Status.UPCOMING -> "Next payment"
                                Ledger.Status.AWAITING -> "Waiting for ${s.ownerName}"
                                else -> "You owe ${s.ownerName}"
                            },
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f),
                        )
                        StatusChip(st.status)
                    }
                    val shown = when (st.status) {
                        Ledger.Status.SETTLED, Ledger.Status.UPCOMING -> st.nextUnpaid?.let { it.amount - it.covered } ?: m.currentShare
                        Ledger.Status.AWAITING -> st.pending
                        else -> st.toPay
                    }
                    AmountText(shown, s.currency, MaterialTheme.typography.displaySmall)
                    Text(
                        "Your share ${Money.format(m.currentShare, s.currency)} / ${s.cycle.per} · next ${Dates.relative(next)}" +
                            if (st.balance < 0) " · ${Money.format(-st.balance, s.currency)} credit" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(onPay, colors = ButtonDefaults.buttonColors(containerColor = c.primary), modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Payments, null); Spacer(Modifier.width(8.dp))
                        Text(if (st.toPay > 0) "Pay ${Money.format(st.toPay, s.currency)}" else "Pay ahead")
                    }
                    if (look.label.isEmpty()) Unit
                }
            }
            if (s.archived) {
                Spacer(Modifier.height(8.dp))
                Pill("Ended", Icons.Rounded.Archive, c.surface, c.onSurface)
            }
            if (s.note.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(s.note, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ── People ─────────────────────────────────────────────────────────────────

@Composable
private fun PeopleTab(b: SubBundle, open: (Sheet) -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp)) {
        if (b.isOwner) {
            val joins = b.pendingRequests.filter { it.kind == ReqKind.JOIN }
            val others = b.pendingRequests.filter { it.kind == ReqKind.LEAVE || it.kind == ReqKind.SHARE }
            if (joins.isNotEmpty() || others.isNotEmpty() || b.pendingPayments.isNotEmpty()) item { SectionTitle("Waiting for you") }
            items(b.pendingPayments, key = { "p" + it.id }) { p -> PaymentCard(b, p, open); Spacer(Modifier.height(8.dp)) }
            items(joins + others, key = { "r" + it.id }) { r -> RequestCard(b, r, open); Spacer(Modifier.height(8.dp)) }
        }
        item { SectionTitle("${b.activeMembers.size} ${if (b.activeMembers.size == 1) "person" else "people"}") }
        item {
            ListCard {
                b.activeMembers.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    MemberRow(b, m, onClick = if (b.isOwner && !m.isOwner) ({ open(Sheet.MemberInfo(m)) }) else null)
                }
            }
        }
        if (b.isOwner && b.payers.isEmpty() && !s.archived) item {
            Spacer(Modifier.height(16.dp))
            OutlinedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Invite people to chip in", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Send them the link or code. You'll approve each person and set their share.",
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Button({ open(Sheet.Invite) }) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Invite") }
                }
            }
        }
        val former = b.members.filter { !it.active }
        if (former.isNotEmpty()) {
            item { SectionTitle("Former members") }
            item {
                ListCard {
                    former.forEach { m -> MemberRow(b, m, onClick = if (b.isOwner) ({ open(Sheet.MemberInfo(m)) }) else null) }
                }
            }
        }
        if (b.isOwner && b.payers.size > 1 && !s.archived) item {
            Spacer(Modifier.height(12.dp))
            val late = b.payers.filter { b.standing(it).status == Ledger.Status.OVERDUE }
            if (late.isNotEmpty()) OutlinedButton({
                actions.run("Reminder sent to ${late.size}") { late.forEach { Repo.nudge(s, it, b.standing(it).toPay) } }
            }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.NotificationsActive, null); Spacer(Modifier.width(8.dp)); Text("Remind everyone who's overdue") }
        }
    }
}

@Composable
private fun MemberRow(b: SubBundle, m: Member, onClick: (() -> Unit)?) {
    val s = b.sub
    val st = if (m.isOwner) null else b.standing(m)
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { PersonAvatar(m.name, highlight = m.uid == b.me) },
        headlineContent = { Text(m.name + if (m.uid == b.me) " (you)" else "") },
        supportingContent = {
            Text(
                when {
                    m.isOwner -> "Pays the bill · ${Money.format(Ledger.ownerShare(s, b.members), s.currency)} share"
                    !m.active -> if (m.state == MemberState.LEFT) "Left ${m.leftOn?.let { Dates.short(it) } ?: ""}" else "Removed"
                    else -> "${Money.format(m.currentShare, s.currency)} / ${s.cycle.per}" +
                        if (st != null && st.balance > 0) " · owes ${Money.format(st.balance, s.currency)}" else if (st != null && st.balance < 0) " · ${Money.format(-st.balance, s.currency)} ahead" else ""
                },
            )
        },
        trailingContent = {
            if (m.isOwner) Icon(Icons.Rounded.Star, "Owner", tint = MaterialTheme.colorScheme.primary)
            else if (st != null && (m.active || st.balance > 0)) StatusChip(st.status, short = true)
        },
    )
}

@Composable
private fun MemberSheet(b: SubBundle, m: Member, close: () -> Unit, open: (Sheet) -> Unit) {
    val s = b.sub
    val st = b.standing(m)
    val actions = LocalActions.current
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(m.name, 48.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleLarge)
                    Text("Joined ${Dates.short(m.joinedOn)} · ${Money.format(m.currentShare, s.currency)} / ${s.cycle.per}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusChip(st.status, short = true)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (st.toPay > 0 && m.active) FilledTonalButton({
                    actions.run("Reminder sent to ${m.name}", onOk = close) { Repo.nudge(s, m, st.toPay) }
                }) { Icon(Icons.Rounded.NotificationsActive, null); Spacer(Modifier.width(6.dp)); Text("Remind") }
                FilledTonalButton({ open(Sheet.Record(m)) }) { Icon(Icons.Rounded.AddCard, null); Spacer(Modifier.width(6.dp)); Text("Record payment") }
            }
            SectionTitle("Billing periods")
            val dues = st.dues.reversed().take(12)
            if (dues.isEmpty()) Text("Nothing billed yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            dues.forEach { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Dates.short(d.start), style = MaterialTheme.typography.bodyLarge)
                        Text(when {
                            d.waived -> "Waived"
                            d.paid -> "Paid"
                            d.partial -> "${Money.format(d.covered, s.currency)} paid"
                            d.upcoming -> "Upcoming"
                            else -> "Unpaid"
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AmountText(d.amount, s.currency, MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(8.dp))
                    TextButton({ actions.run { Repo.setWaived(s, m, d.start, !d.waived) } }) { Text(if (d.waived) "Undo" else "Waive") }
                }
            }
            if (m.active) {
                Spacer(Modifier.height(12.dp))
                TextButton({ open(Sheet.Remove(m)) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Icon(Icons.Rounded.PersonRemove, null); Spacer(Modifier.width(8.dp)); Text("Remove from ${s.name}")
                }
            }
        }
    }
}

// ── Cards for payments and requests (used in People and Activity) ───────────

@Composable
private fun PaymentCard(b: SubBundle, p: Payment, open: (Sheet) -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    OutlinedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(p.userName, 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${if (p.userId == b.me) "You" else p.userName} paid", style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(p.method.takeIf { it.isNotBlank() }?.let { PayMethod(it, "", it).title }, Dates.ago(p.createdAt),
                        p.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AmountText(p.amountCents, s.currency)
            }
            if (p.state == PayState.PENDING) {
                Spacer(Modifier.height(12.dp))
                if (b.isOwner) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ actions.run("Confirmed ✅") { Repo.resolvePayment(s, p, true) } }, Modifier.weight(1f)) { Text("Got it") }
                    OutlinedButton({ open(Sheet.Reject(p)) }, Modifier.weight(1f)) { Text("Not received") }
                } else if (p.userId == b.me) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Waiting for ${s.ownerName} to confirm", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton({ actions.run { Repo.cancelPayment(s, p) } }) { Text("Withdraw") }
                }
            } else {
                Spacer(Modifier.height(6.dp))
                val (label, color) = when (p.state) {
                    PayState.CONFIRMED -> "Confirmed" to MaterialTheme.colorScheme.tertiary
                    PayState.REJECTED -> "Not received" + (p.resolveNote.takeIf { it.isNotBlank() }?.let { ": $it" } ?: "") to MaterialTheme.colorScheme.error
                    else -> "Withdrawn" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(label, style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
    }
}

@Composable
private fun RequestCard(b: SubBundle, r: Request, open: (Sheet) -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    val c = MaterialTheme.colorScheme
    val mine = r.userId == b.me
    val title = when (r.kind) {
        ReqKind.JOIN -> "${r.userName} wants to join"
        ReqKind.LEAVE -> "${if (mine) "You" else r.userName} asked to leave"
        ReqKind.SHARE -> "${if (mine) "You" else r.userName} proposed ${Money.format(r.cents, s.currency)} / ${s.cycle.per}"
        ReqKind.SPLIT -> "New split${if (r.totalCents != s.totalCents && r.state == ReqState.PENDING) " · price ${Money.format(r.totalCents, s.currency)}" else ""}"
    }
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (r.state == ReqState.PENDING) c.secondaryContainer else c.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(when (r.kind) {
                    ReqKind.JOIN -> Icons.Rounded.PersonAdd; ReqKind.LEAVE -> Icons.Rounded.Logout
                    ReqKind.SHARE -> Icons.Rounded.Tune; ReqKind.SPLIT -> Icons.Rounded.PieChart
                }, null)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (r.state != ReqState.PENDING) Text(r.state.name.lowercase().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            }
            if (r.note.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text("“${r.note}”", style = MaterialTheme.typography.bodyMedium) }
            if (r.kind == ReqKind.SPLIT) {
                Spacer(Modifier.height(8.dp))
                val from = r.from ?: LocalDate.now()
                Text("From ${Dates.short(from)}", style = MaterialTheme.typography.bodySmall)
                b.members.filter { it.uid in r.shares }.forEach { m ->
                    val old = m.shareOn(from.minusDays(1))
                    val new = r.shares[m.uid] ?: old
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(m.name + if (m.uid == b.me) " (you)" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(if (old != new) "${Money.format(old, s.currency)} → ${Money.format(new, s.currency)}" else Money.format(new, s.currency),
                            style = MaterialTheme.typography.bodyMedium.merge(MoneyStyle))
                        val ans = r.responses[m.uid]
                        if (m.uid in r.required) {
                            Spacer(Modifier.width(6.dp))
                            Icon(when (ans) { "accepted" -> Icons.Rounded.CheckCircle; "declined" -> Icons.Rounded.Cancel; else -> Icons.Rounded.HourglassTop },
                                ans ?: "waiting", Modifier.size(18.dp), tint = when (ans) { "accepted" -> c.tertiary; "declined" -> c.error; else -> c.onSurfaceVariant })
                        }
                    }
                }
            }
            if (r.state == ReqState.PENDING) {
                Spacer(Modifier.height(12.dp))
                when {
                    b.isOwner && r.kind != ReqKind.SPLIT -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            if (r.kind == ReqKind.JOIN) open(Sheet.AcceptJoin(r))
                            else actions.run("Accepted") { Repo.resolveRequest(s, r, true) }
                        }, Modifier.weight(1f)) { Text(if (r.kind == ReqKind.JOIN) "Approve" else "Accept") }
                        OutlinedButton({ open(Sheet.Decline(r)) }, Modifier.weight(1f)) { Text("Decline") }
                    }
                    r.kind == ReqKind.SPLIT && b.me in r.required && r.responses[b.me] == null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ actions.run("You agreed") { Repo.answerSplit(s, r, true) } }, Modifier.weight(1f)) { Text("Agree") }
                        OutlinedButton({ actions.run { Repo.answerSplit(s, r, false) } }, Modifier.weight(1f)) { Text("Decline") }
                    }
                    mine -> Row(verticalAlignment = Alignment.CenterVertically) {
                        val waiting = r.required.count { r.responses[it] == null }
                        Text(if (r.kind == ReqKind.SPLIT) "Waiting for $waiting to agree" else "Waiting for ${s.ownerName}",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton({ actions.run { Repo.cancelRequest(s, r) } }) { Text("Withdraw") }
                    }
                    else -> Text("Waiting for others", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

// ── Activity (the conversation) ─────────────────────────────────────────────

@Composable
private fun ActivityTab(b: SubBundle, events: List<Event>?, open: (Sheet) -> Unit) {
    val actions = LocalActions.current
    var text by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    val reqs = b.requests.associateBy { it.id }
    val pays = b.payments.associateBy { it.id }
    Column(Modifier.fillMaxSize()) {
        if (events == null) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (events.isEmpty()) Box(Modifier.weight(1f)) { EmptyState("💬", "No activity yet", "Payments, requests and messages show up here.") }
        else LazyColumn(Modifier.weight(1f), state = list, reverseLayout = true, contentPadding = PaddingValues(16.dp)) {
            items(events, key = { it.id }) { e ->
                val r = reqs[e.refId]
                val p = pays[e.refId]
                when {
                    e.isMessage -> Bubble(e, e.actorId == b.me)
                    // Show actionable cards where the conversation happens; once resolved they become plain lines.
                    e.kind == "request" && r != null && r.state == ReqState.PENDING -> RequestCard(b, r, open)
                    e.kind == "payment" && p != null && p.state == PayState.PENDING && e.actorId == p.createdBy -> PaymentCard(b, p, open)
                    else -> SystemLine(e)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        if (b.amActive) Surface(tonalElevation = 2.dp) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding().imePadding(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("Message everyone") },
                    shape = RoundedCornerShape(28.dp), maxLines = 4)
                Spacer(Modifier.width(8.dp))
                FilledIconButton({
                    val t = text.trim()
                    if (t.isNotEmpty()) actions.run(onOk = { text = "" }) { Repo.sendMessage(b.sub.id, t) }
                }, enabled = text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, "Send") }
            }
        }
    }
}

@Composable
private fun Bubble(e: Event, mine: Boolean) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!mine) { PersonAvatar(e.actorName, 28.dp); Spacer(Modifier.width(8.dp)) }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 300.dp)) {
            if (!mine) Text(e.actorName, style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 2.dp))
            Box(Modifier
                .background(if (mine) c.primary else c.surfaceContainerHigh,
                    RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(e.text, color = if (mine) c.onPrimary else c.onSurface)
            }
            Text(Dates.ago(e.createdAt), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }
    }
}

@Composable
private fun SystemLine(e: Event) {
    val c = MaterialTheme.colorScheme
    val icon = when (e.kind) {
        "payment" -> Icons.Rounded.Payments; "joined" -> Icons.Rounded.WavingHand; "left", "removed" -> Icons.Rounded.Logout
        "split", "share" -> Icons.Rounded.PieChart; "nudge" -> Icons.Rounded.NotificationsActive; "waived" -> Icons.Rounded.Redeem
        "created" -> Icons.Rounded.Celebration; "request" -> Icons.Rounded.QuestionAnswer; else -> Icons.Rounded.Info
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).background(c.surfaceContainerHighest, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = c.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            Text(Dates.ago(e.createdAt), style = MaterialTheme.typography.labelSmall, color = c.outline)
        }
    }
}

// ── History ────────────────────────────────────────────────────────────────

@Composable
private fun HistoryTab(b: SubBundle, open: (Sheet) -> Unit) {
    val s = b.sub
    val visible = if (b.isOwner) b.payments else b.payments.filter { it.userId == b.me }
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp)) {
        val st = b.myStanding
        if (st != null) {
            item { SectionTitle("Your billing periods") }
            item {
                ListCard {
                    st.dues.reversed().take(24).forEach { d ->
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            headlineContent = { Text(Dates.month(d.start)) },
                            supportingContent = { Text("Billed ${Dates.short(d.start)}") },
                            trailingContent = {
                                Column(horizontalAlignment = Alignment.End) {
                                    AmountText(d.amount, s.currency, MaterialTheme.typography.bodyLarge)
                                    Text(when { d.waived -> "Waived 🎁"; d.paid -> "Paid"; d.partial -> "Part paid"; d.upcoming -> "Upcoming"; else -> "Unpaid" },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (d.paid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                        )
                    }
                    if (st.dues.isEmpty()) Text("Nothing billed yet.", Modifier.padding(16.dp))
                }
            }
        }
        item { SectionTitle("Payments") }
        if (visible.isEmpty()) item { Text("No payments yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(visible, key = { it.id }) { p -> PaymentCard(b, p, open); Spacer(Modifier.height(8.dp)) }
    }
}

// ── Sheets ─────────────────────────────────────────────────────────────────

@Composable
private fun PaySheet(b: SubBundle, close: () -> Unit) {
    val s = b.sub
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val owner by remember(s.ownerId) { Repo.profile(s.ownerId) }.collectAsState(initial = null)
    val st = b.myStanding
    val suggested = when {
        st == null -> 0L
        st.toPay > 0 -> st.toPay
        else -> st.nextUnpaid?.let { it.amount - it.covered } ?: b.myMember?.currentShare ?: 0L
    }
    var amount by remember { mutableStateOf(if (suggested > 0) Money.plain(suggested) else "") }
    var method by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    val cents = Money.parse(amount) ?: 0L
    val ref = "Kitty ${s.name} ${Dates.month(st?.oldestUnpaid?.start ?: Ledger.nextBilling(s))}"
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).animateContentSize()) {
            Text("Pay ${s.ownerName}", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            MoneyField(amount, { amount = it }, "Amount", s.currency, isError = amount.isNotEmpty() && cents <= 0)
            val methods = owner?.payMethods.orEmpty()
            SectionTitle("1. Send the money")
            if (methods.isEmpty()) Text("${s.ownerName} hasn't added payment details yet. Pay them however you usually do, then tell them below.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            methods.forEach { m ->
                OutlinedCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.large) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.title, style = MaterialTheme.typography.titleSmall)
                            Text(m.value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val label = PayLinks.actionLabel(m)
                        if (label != null) FilledTonalButton({
                            method = m.type
                            PayLinks.open(ctx, m, cents, s.currency, ref)?.let(actions::toast)
                        }) { Text(label) }
                        else IconButton({ method = m.type; PayLinks.open(ctx, m, cents, s.currency, ref)?.let(actions::toast) }) {
                            Icon(Icons.Rounded.ContentCopy, "Copy")
                        }
                    }
                }
            }
            SectionTitle("2. Tell ${s.ownerName} you've paid")
            val choices = (methods.map { it.type } + "cash").distinct()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { t ->
                    FilterChip(method == t, { method = if (method == t) null else t }, label = { Text(PayMethod(t, "", t).title) })
                }
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(16.dp))
            Button({
                actions.run("Sent. ${s.ownerName} will confirm it.", onOk = close) {
                    Repo.addPayment(s, b.me, Repo.myName, cents, method ?: "", note)
                }
            }, Modifier.fillMaxWidth(), enabled = cents > 0 && !actions.busy) {
                Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(8.dp)); Text("I've paid ${if (cents > 0) Money.format(cents, s.currency) else ""}")
            }
        }
    }
}

@Composable
private fun RecordSheet(b: SubBundle, preset: Member?, close: () -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    val candidates = b.members.filter { !it.isOwner && (it.active || b.standing(it).balance > 0) }
    var who by remember { mutableStateOf(preset ?: candidates.firstOrNull()) }
    var amount by remember(who) { mutableStateOf(who?.let { b.standing(it).toPay.takeIf { c -> c > 0 }?.let(Money::plain) } ?: "") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    val cents = Money.parse(amount) ?: 0L
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Record a payment you received", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text("It counts straight away. Use this for cash or anything paid outside the app.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (candidates.isEmpty()) { Spacer(Modifier.height(16.dp)); Text("No one to record a payment for yet."); return@Column }
            SectionTitle("From")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                candidates.forEach { m -> FilterChip(who?.uid == m.uid, { who = m }, label = { Text(m.name) },
                    leadingIcon = { PersonAvatar(m.name, 20.dp) }) }
            }
            Spacer(Modifier.height(8.dp))
            MoneyField(amount, { amount = it }, "Amount", s.currency)
            SectionTitle("How")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("cash", "mbway", "iban", "paypal", "revolut", "other").forEach { t ->
                    FilterChip(method == t, { method = t }, label = { Text(PayMethod(t, "", "Other").title) })
                }
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(16.dp))
            Button({
                val m = who ?: return@Button
                actions.run("Recorded ✅", onOk = close) { Repo.addPayment(s, m.uid, m.name, cents, method, note) }
            }, Modifier.fillMaxWidth(), enabled = cents > 0 && who != null && !actions.busy) { Text("Record ${if (cents > 0) Money.format(cents, s.currency) else ""}") }
        }
    }
}

@Composable
private fun SplitSheet(b: SubBundle, close: () -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    val payers = b.payers
    var total by remember { mutableStateOf(Money.plain(s.totalCents)) }
    val shares = remember { mutableStateMapOf<String, String>().apply { payers.forEach { put(it.uid, Money.plain(it.currentShare)) } } }
    val nextBill = Ledger.nextBilling(s, LocalDate.now().plusDays(1))
    val thisBill = Ledger.currentPeriodStart(s)
    var fromNow by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val totalC = Money.parse(total) ?: 0L
    val parsed = payers.associate { it.uid to (Money.parse(shares[it.uid] ?: "") ?: 0L) }
    val ownerPart = totalC - parsed.values.sum()
    val increases = payers.count { (parsed[it.uid] ?: 0) > it.currentShare }
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Price and split", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            MoneyField(total, { total = it }, "Total price per ${s.cycle.per}", s.currency)
            Spacer(Modifier.height(4.dp))
            FilledTonalButton({
                val even = Ledger.evenShare(totalC, payers.size + 1)
                payers.forEach { shares[it.uid] = Money.plain(even) }
            }, enabled = payers.isNotEmpty()) { Icon(Icons.Rounded.Balance, null); Spacer(Modifier.width(8.dp)); Text("Split evenly with everyone") }
            payers.forEach { m ->
                Spacer(Modifier.height(8.dp))
                MoneyField(shares[m.uid] ?: "", { shares[m.uid] = it }, m.name, s.currency,
                    supporting = if ((parsed[m.uid] ?: 0) != m.currentShare) "Now ${Money.format(m.currentShare, s.currency)}" else null)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Your part", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                AmountText(ownerPart, s.currency, color = if (ownerPart < 0) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified)
            }
            SectionTitle("Starts")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!fromNow, { fromNow = false }, label = { Text("Next bill · ${Dates.short(nextBill)}") })
                FilterChip(fromNow, { fromNow = true }, label = { Text("This period · ${Dates.short(thisBill)}") })
            }
            OutlinedTextField(note, { note = it }, label = { Text("Why? (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Spacer(Modifier.height(8.dp))
            Text(if (increases > 0) "$increases ${if (increases == 1) "person pays" else "people pay"} more, so they'll be asked to agree first."
                else "No one pays more, so this applies right away.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button({
                actions.run(if (increases > 0) "Proposal sent" else "Split updated", onOk = close) {
                    Repo.proposeSplit(s, b.members, totalC, parsed, if (fromNow) thisBill else nextBill, note)
                }
            }, Modifier.fillMaxWidth(), enabled = totalC > 0 && ownerPart >= 0 && !actions.busy) {
                Text(if (increases > 0) "Send for approval" else "Save")
            }
        }
    }
}

@Composable
private fun ShareSheet(b: SubBundle, close: () -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    var amount by remember { mutableStateOf(Money.plain(b.myMember?.currentShare ?: 0)) }
    var note by remember { mutableStateOf("") }
    val cents = Money.parse(amount) ?: -1
    AlertDialog(
        onDismissRequest = close,
        icon = { Icon(Icons.Rounded.Tune, null) },
        title = { Text("Propose a different share") },
        text = {
            Column {
                Text("${s.ownerName} will be asked to accept. It applies from the next bill.")
                Spacer(Modifier.height(12.dp))
                MoneyField(amount, { amount = it }, "Per ${s.cycle.per}", s.currency)
                OutlinedTextField(note, { note = it }, label = { Text("Why? (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            }
        },
        confirmButton = { Button({ actions.run("Proposal sent", onOk = close) { Repo.requestShare(s, cents, note) } }, enabled = cents >= 0) { Text("Send") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun AcceptJoinDialog(b: SubBundle, r: Request, close: () -> Unit) {
    val s = b.sub
    val actions = LocalActions.current
    var amount by remember { mutableStateOf(Money.plain(Ledger.evenShare(s.totalCents, b.activeMembers.size + 1))) }
    val cents = Money.parse(amount) ?: -1
    AlertDialog(
        onDismissRequest = close,
        icon = { Icon(Icons.Rounded.PersonAdd, null) },
        title = { Text("Add ${r.userName}") },
        text = {
            Column {
                if (r.note.isNotBlank()) { Text("“${r.note}”"); Spacer(Modifier.height(12.dp)) }
                MoneyField(amount, { amount = it }, "Their share per ${s.cycle.per}", s.currency,
                    supporting = "An even split with ${b.activeMembers.size + 1} people. They owe from today's period.")
            }
        },
        confirmButton = { Button({ actions.run("${r.userName} added 🎉", onOk = close) { Repo.resolveRequest(s, r, true, cents) } }, enabled = cents >= 0) { Text("Approve") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun InviteSheet(b: SubBundle, close: () -> Unit) {
    val s = b.sub
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val link = "${BuildConfig.INVITE_BASE}?c=${s.inviteCode}"
    ModalBottomSheet(close) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Invite to ${s.name}", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text("Anyone with this code can ask to join. You approve each request and set their share.",
                textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.clickable { PayLinks.copy(ctx, "Invite code", s.inviteCode); actions.toast("Code copied") }) {
                Text(s.inviteCode.chunked(3).joinToString(" "), Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = MaterialTheme.typography.displaySmall.letterSpacing * 4))
            }
            Spacer(Modifier.height(20.dp))
            Button({
                val text = "Join my ${s.name} on Kitty so you can pay your share easily: $link\n(or enter code ${s.inviteCode} in the app)"
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Invite"))
            }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text("Share invite link") }
            TextButton({ actions.run("New code made; the old one no longer works") { Repo.resetInvite(s) } }) { Text("Make a new code") }
        }
    }
}
