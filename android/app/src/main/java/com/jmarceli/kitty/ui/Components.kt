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
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(c.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size.value * 0.46f).sp) }
}

@Composable
fun PersonAvatar(name: String, size: Dp = 40.dp, highlight: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = if (highlight) scheme.primaryContainer to scheme.onPrimaryContainer else scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        // sized from the circle, with a matching line height, so large text settings can't push it off centre
        val fs = with(LocalDensity.current) { (size * 0.4f).toSp() }
        Text(name.trim().take(1).uppercase().ifBlank { "?" }, color = fg, fontWeight = FontWeight.Medium,
            fontSize = fs, lineHeight = fs)
    }
}

data class StatusLook(val label: String, val color: Color)

/** Status is plain text; colour only where it asks for action (due, overdue). */
@Composable
fun statusLook(s: Ledger.Status): StatusLook {
    val c = MaterialTheme.colorScheme
    return when (s) {
        Ledger.Status.SETTLED -> StatusLook("Paid up", c.onSurfaceVariant)
        Ledger.Status.UPCOMING -> StatusLook("Due soon", c.onSurfaceVariant)
        Ledger.Status.AWAITING -> StatusLook("Awaiting confirmation", c.onSurfaceVariant)
        Ledger.Status.DUE -> StatusLook("Due", c.primary)
        Ledger.Status.OVERDUE -> StatusLook("Overdue", c.error)
    }
}

@Composable
fun StatusChip(s: Ledger.Status, short: Boolean = false) {
    val l = statusLook(s)
    Text(if (short && s == Ledger.Status.AWAITING) "Pending" else l.label, style = MaterialTheme.typography.labelMedium, color = l.color)
}

@Composable
fun Pill(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp).padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun EmptyState(
    emoji: String?, title: String, body: String, modifier: Modifier = Modifier,
    mark: Painter? = null, action: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (mark != null) Icon(mark, null, Modifier.size(112.dp), tint = MaterialTheme.colorScheme.primary)
        else if (emoji != null) { Text(emoji, fontSize = 40.sp); Spacer(Modifier.height(16.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(24.dp)); action() }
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

/** Money in tabular figures. Large amounts mute their cents, the one typographic detail Kitty repeats everywhere. */
@Composable
fun AmountText(cents: Long, currency: String, style: TextStyle = MaterialTheme.typography.titleMedium,
               color: Color = Color.Unspecified, modifier: Modifier = Modifier) {
    val text = Money.format(cents, currency)
    val big = style.fontSize.isSp && style.fontSize.value >= 28f
    val m = if (big) Regex("[.,]\\d{2}(?!\\d)").findAll(text).lastOrNull() else null
    val shown = if (m == null) AnnotatedString(text) else buildAnnotatedString {
        append(text.substring(0, m.range.first))
        withStyle(SpanStyle(fontSize = style.fontSize * 0.55f, color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(m.value) }
        append(text.substring(m.range.last + 1))
    }
    Text(shown, style = style.merge(MoneyStyle), color = color, modifier = modifier)
}

/** A quiet group: rows on one tonal surface, no borders, no shadow. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(content = content)
    }
}

/** ListItem colours for rows that sit inside a ListCard or directly on the page. */
@Composable
fun rowColors() = ListItemDefaults.colors(containerColor = Color.Transparent)
