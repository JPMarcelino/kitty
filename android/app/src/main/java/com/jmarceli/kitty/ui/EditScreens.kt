package com.jmarceli.kitty.ui

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmarceli.kitty.data.*
import com.jmarceli.kitty.sync.Sync
import java.time.LocalDate

private val EMOJIS = listOf("🎵", "🎧", "📺", "🎬", "🍿", "☁️", "🎮", "📦", "💪", "📰", "📚", "🏠", "📱", "💡", "🚗", "🐱", "✨", "💳")

private data class Preset(val name: String, val emoji: String, val color: Long)
private val PRESETS = listOf(
    Preset("Spotify", "🎵", 0xFF5BB974), Preset("YouTube Premium", "📺", 0xFFE8505B), Preset("Google One", "☁️", 0xFF3D8BFD),
    Preset("Netflix", "🍿", 0xFFE8505B), Preset("Disney+", "🎬", 0xFF6E5BD6), Preset("Apple One", "📱", 0xFF7A8794),
    Preset("Xbox Game Pass", "🎮", 0xFF5BB974), Preset("Internet", "💡", 0xFFF2B33D),
)

@Composable
fun EditSubScreen(existing: Sub?, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val actions = LocalActions.current
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var emoji by remember { mutableStateOf(existing?.emoji ?: "💳") }
    var color by remember { mutableLongStateOf(existing?.color ?: SubColors[5]) }
    var price by remember { mutableStateOf(existing?.let { Money.plain(it.totalCents) } ?: "") }
    var currency by remember { mutableStateOf(existing?.currency ?: "EUR") }
    var cycle by remember { mutableStateOf(existing?.cycle ?: Cycle.MONTHLY) }
    var anchor by remember { mutableStateOf(existing?.anchor ?: LocalDate.now()) }
    var remind by remember { mutableIntStateOf(existing?.remindBefore ?: 3) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    val cents = Money.parse(price) ?: 0L
    BackHandler(onBack = onBack)

    Scaffold(topBar = {
        TopAppBar(
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            title = { Text(if (existing == null) "Share a subscription" else "Edit ${existing.name}") },
        )
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp).imePadding()) {
            if (existing == null) {
                Text("Popular", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRESETS.forEach { p ->
                        AssistChip({ name = p.name; emoji = p.emoji; color = p.color }, label = { Text(p.name) },
                            leadingIcon = { Text(p.emoji) })
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SubAvatar(emoji, color, 64.dp)
                Spacer(Modifier.width(16.dp))
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                EMOJIS.forEach { e ->
                    Box(Modifier.size(40.dp).clip(CircleShape)
                        .background(if (e == emoji) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                        .clickable { emoji = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubColors.forEach { c ->
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                        .then(if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                        .clickable { color = c })
                }
            }
            SectionTitle("Price")
            if (existing == null) {
                Row {
                    MoneyField(price, { price = it }, "Total you pay", currency, Modifier.weight(1f), isError = price.isNotEmpty() && cents <= 0)
                }
            } else {
                Text("${Money.format(existing.totalCents, existing.currency)} per ${existing.cycle.per}. To change the price, use “Change price or split” so members are asked first.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Money.CURRENCIES.forEach { c -> FilterChip(currency == c, { currency = c }, label = { Text(c) }) }
            }
            SectionTitle("Billing")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Cycle.entries.forEachIndexed { i, c ->
                    SegmentedButton(cycle == c, { cycle = c }, SegmentedButtonDefaults.itemShape(i, Cycle.entries.size)) { Text(c.label) }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedCard(onClick = {
                DatePickerDialog(ctx, { _, y, m, d -> anchor = LocalDate.of(y, m + 1, d) }, anchor.year, anchor.monthValue - 1, anchor.dayOfMonth).show()
            }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                ListItem(
                    leadingContent = { Icon(Icons.Rounded.Event, null) },
                    headlineContent = { Text("Billing date") },
                    supportingContent = { Text("${Dates.short(anchor)}, then every ${cycle.per}. Shares are due on this date.") },
                )
            }
            SectionTitle("Reminders")
            Text("Remind people $remind ${if (remind == 1) "day" else "days"} before it's due", style = MaterialTheme.typography.bodyMedium)
            Slider(remind.toFloat(), { remind = it.toInt() }, valueRange = 0f..10f, steps = 9)
            OutlinedTextField(note, { note = it }, label = { Text("Note for members (optional)") },
                placeholder = { Text("e.g. Family plan, renews on the 5th") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
            Spacer(Modifier.height(24.dp))
            Button({
                val d = Repo.SubDraft(name.trim(), emoji, color, if (existing == null) cents else existing.totalCents, currency, cycle, anchor, remind, note.trim())
                actions.run(if (existing == null) "Created. Now invite people!" else "Saved") {
                    if (existing == null) onSaved(Repo.createSub(d)) else { Repo.updateSub(existing, d); onSaved(existing.id) }
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = name.isNotBlank() && (existing != null || cents > 0) && !actions.busy) {
                Text(if (existing == null) "Create" else "Save changes")
            }
        }
    }
}

@Composable
fun JoinScreen(initialCode: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val actions = LocalActions.current
    val ctx = LocalContext.current
    var code by remember { mutableStateOf(initialCode?.uppercase() ?: "") }
    var preview by remember { mutableStateOf<Repo.Invite?>(null) }
    var looked by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    BackHandler(onBack = onBack)
    LaunchedEffect(code) {
        preview = null; looked = false
        if (code.length == 6) { preview = runCatching { Repo.lookupInvite(code) }.getOrNull(); looked = true }
    }
    Scaffold(topBar = {
        TopAppBar(navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, title = { Text("Join with a code") })
    }) { pad ->
        Column(Modifier.padding(pad).padding(24.dp).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Enter the 6-character code the owner sent you.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(code, { v -> code = v.uppercase().filter { it.isLetterOrDigit() }.take(6) }, label = { Text("Invite code") },
                singleLine = true, textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
                modifier = Modifier.fillMaxWidth(),
                isError = looked && preview == null,
                supportingText = { if (looked && preview == null) Text("No subscription uses this code. Check it with the owner.") })
            val p = preview
            if (p != null) {
                Spacer(Modifier.height(16.dp))
                ListCard {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        SubAvatar(p.emoji, 0, 52.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(p.name, style = MaterialTheme.typography.titleMedium)
                            Text("${p.ownerName} pays ${Money.format(p.totalCents, p.currency)} / ${p.cycle.per}",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(message, { message = it }, label = { Text("Message to ${p.ownerName} (optional)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Button({
                    actions.run("Request sent. You'll get a notification when ${p.ownerName} approves.", onOk = onDone) {
                        val (subId, rid) = Repo.requestJoin(p.code, message)
                        Sync.trackJoin(ctx, subId, rid)
                    }
                }, Modifier.fillMaxWidth().height(52.dp), enabled = !actions.busy) { Text("Ask to join") }
            }
        }
    }
}

@Composable
fun ProfileScreen(onBack: () -> Unit, onSignOut: () -> Unit, update: com.jmarceli.kitty.sync.Updates.Release?, onUpdate: (com.jmarceli.kitty.sync.Updates.Release) -> Unit) {
    val actions = LocalActions.current
    val profile by remember { Repo.profile(Repo.uid) }.collectAsState(initial = null)
    var name by remember { mutableStateOf(Repo.myName) }
    val methods = remember { mutableStateListOf<PayMethod>() }
    var loaded by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(profile) {
        val p = profile ?: return@LaunchedEffect
        if (!loaded) { methods.clear(); methods.addAll(p.payMethods); if (p.name.isNotBlank()) name = p.name; loaded = true }
    }
    BackHandler(onBack = onBack)
    Scaffold(topBar = {
        TopAppBar(navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, title = { Text("You") })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PersonAvatar(name, 56.dp, highlight = true)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(name, style = MaterialTheme.typography.titleLarge)
                    Text(Repo.auth.currentUser?.email ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (update != null) { Spacer(Modifier.height(16.dp)); UpdateBanner(update, onUpdate) }
            SectionTitle("Your name")
            OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("What people see in groups you join from now on") })
            SectionTitle("How people pay you") {
                TextButton({ adding = true }) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(4.dp)); Text("Add") }
            }
            Text("Shown on the pay screen of every subscription you own.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            if (methods.isEmpty()) OutlinedCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                Text("Add MB WAY, an IBAN, PayPal or Revolut so people can pay you in one tap.", Modifier.padding(16.dp))
            }
            methods.forEachIndexed { i, m ->
                ListCard(Modifier.padding(vertical = 4.dp)) {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        headlineContent = { Text(m.title) }, supportingContent = { Text(m.value) },
                        leadingContent = { Icon(methodIcon(m.type), null) },
                        trailingContent = { IconButton({ methods.removeAt(i) }) { Icon(Icons.Rounded.Delete, "Remove") } },
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Button({ actions.run("Saved") { Repo.saveProfile(name.trim(), methods.toList()) } }, Modifier.fillMaxWidth(),
                enabled = name.isNotBlank() && !actions.busy) { Text("Save") }
            SectionTitle("About")
            Text("Kitty ${com.jmarceli.kitty.BuildConfig.VERSION_NAME}. Reminders and updates are checked about every 15 minutes in the background.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onSignOut, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Logout, null); Spacer(Modifier.width(8.dp)); Text("Sign out") }
        }
    }
    if (adding) AddMethodDialog({ adding = false }) { methods.add(it); adding = false }
}

fun methodIcon(type: String) = when (type) {
    "mbway" -> Icons.Rounded.PhoneIphone; "iban" -> Icons.Rounded.AccountBalance; "paypal" -> Icons.Rounded.Payment
    "revolut" -> Icons.Rounded.CreditCard; else -> Icons.Rounded.Wallet
}

@Composable
private fun AddMethodDialog(close: () -> Unit, onAdd: (PayMethod) -> Unit) {
    var type by remember { mutableStateOf("mbway") }
    var value by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Add a way to pay you") },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PayMethod.TYPES.forEach { t -> FilterChip(type == t, { type = t }, label = { Text(PayMethod(t, "", "Other").title) }) }
                }
                Spacer(Modifier.height(8.dp))
                if (type == "other") OutlinedTextField(label, { label = it }, label = { Text("Name, e.g. Wise") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = {
                    Text(when (type) { "mbway" -> "Phone number"; "iban" -> "IBAN"; "paypal" -> "PayPal.me username"; "revolut" -> "Revtag (@username)"; else -> "Details" })
                })
            }
        },
        confirmButton = { Button({ onAdd(PayMethod(type, value.trim(), label.trim())) }, enabled = value.isNotBlank()) { Text("Add") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}
