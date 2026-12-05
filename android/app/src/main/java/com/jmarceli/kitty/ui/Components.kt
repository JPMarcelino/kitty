package com.jmarceli.kitty.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmarceli.kitty.data.Ledger
import com.jmarceli.kitty.data.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs actions with a busy flag and turns failures into a snackbar, app-wide. */
class Actions(val snackbar: SnackbarHostState, private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set

    fun run(done: String? = null, onOk: () -> Unit = {}, block: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                block()
                onOk()
                if (done != null) snackbar.showSnackbar(done)
            } catch (e: Exception) {
                snackbar.showSnackbar(friendly(e))
            } finally {
                busy = false
            }
        }
    }

    fun toast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    private fun friendly(e: Exception): String {
        val m = e.message ?: ""
        return when {
            "PERMISSION_DENIED" in m -> "You can't do that here (maybe your role changed). Pull to refresh and try again."
            "UNAVAILABLE" in m || "offline" in m.lowercase() -> "You're offline. It'll sync when you're back online."
            m.isNotBlank() && m.length < 160 -> m
            else -> "Something went wrong. Try again."
        }
    }
}

val LocalActions = staticCompositionLocalOf<Actions> { error("no actions") }

@Composable
fun SubAvatar(emoji: String, color: Long, size: Dp = 48.dp) {
    val c = Color(color.takeIf { it != 0L } ?: SubColors[0])
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(c.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size.value * 0.48f).sp) }
}

@Composable
fun PersonAvatar(name: String, size: Dp = 40.dp, highlight: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val palette = listOf(scheme.primaryContainer to scheme.onPrimaryContainer, scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer)
    val (bg, fg) = if (highlight) scheme.primary to scheme.onPrimary else palette[(name.hashCode() and 0x7fffffff) % palette.size]
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase().ifBlank { "?" }, color = fg, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.42f).sp)
    }
}

data class StatusLook(val label: String, val icon: ImageVector, val container: Color, val content: Color)

@Composable
fun statusLook(s: Ledger.Status): StatusLook {
    val c = MaterialTheme.colorScheme
    return when (s) {
        Ledger.Status.SETTLED -> StatusLook("Paid up", Icons.Rounded.CheckCircle, c.tertiaryContainer, c.onTertiaryContainer)
        Ledger.Status.UPCOMING -> StatusLook("Due soon", Icons.Rounded.Schedule, c.secondaryContainer, c.onSecondaryContainer)
        Ledger.Status.AWAITING -> StatusLook("Awaiting confirmation", Icons.Rounded.HourglassTop, c.secondaryContainer, c.onSecondaryContainer)
        Ledger.Status.DUE -> StatusLook("Due", Icons.Rounded.Payments, c.primaryContainer, c.onPrimaryContainer)
        Ledger.Status.OVERDUE -> StatusLook("Overdue", Icons.Rounded.ErrorOutline, c.errorContainer, c.onErrorContainer)
    }
}

@Composable
fun StatusChip(s: Ledger.Status, short: Boolean = false) {
    val l = statusLook(s)
    Pill(if (short && s == Ledger.Status.AWAITING) "Pending" else l.label, l.icon, l.container, l.content)
}

@Composable
fun Pill(text: String, icon: ImageVector?, container: Color, content: Color) {
    Row(
        Modifier.clip(CircleShape).background(container).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(14.dp), tint = content)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 56.sp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); action() }
    }
}

@Composable
fun MoneyField(
    value: String, onValue: (String) -> Unit, label: String, currency: String,
    modifier: Modifier = Modifier, supporting: String? = null, isError: Boolean = false,
) {
    OutlinedTextField(
        value = value, onValueChange = { v -> onValue(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        label = { Text(label) },
        prefix = { Text(java.util.Currency.getInstance(currency).getSymbol(java.util.Locale.getDefault()) + " ") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true, isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        modifier = modifier.fillMaxWidth(),
    )
}

/** A dialog with an optional text field: confirmations, notes, reasons. */
@Composable
fun AskDialog(
    title: String, body: String?, confirm: String, onDismiss: () -> Unit,
    fieldLabel: String? = null, destructive: Boolean = false, icon: ImageVector? = null,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { { Icon(it, null) } },
        title = { Text(title) },
        text = {
            Column(Modifier.animateContentSize()) {
                if (body != null) Text(body)
                if (fieldLabel != null) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(text, { text = it }, label = { Text(fieldLabel) }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                }
            }
        },
        confirmButton = {
            if (destructive) Button({ onConfirm(text) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError)) { Text(confirm) }
            else Button({ onConfirm(text) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun AmountText(cents: Long, currency: String, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
               color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    Text(Money.format(cents, currency), style = style.merge(MoneyStyle), color = color, modifier = modifier)
}

@Composable
fun ListCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    if (onClick != null) Card(onClick, modifier.fillMaxWidth(), colors = colors, shape = MaterialTheme.shapes.large) { Column(content = content) }
    else Card(modifier.fillMaxWidth(), colors = colors, shape = MaterialTheme.shapes.large) { Column(content = content) }
}
