@file:OptIn(ExperimentalMaterial3Api::class)

package com.muir.bear.ui

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.collectAsState
import com.muir.bear.Graph
import com.muir.bear.data.Pref
import com.muir.bear.ui.theme.numerals
import com.muir.bear.ui.theme.Archivo
import com.muir.bear.domain.NumberText
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------- Formatting ----------

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val dayYearFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

fun Long.toLocalDateTime() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
fun Long.toLocalDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

fun fmtDate(millis: Long): String {
    val d = millis.toLocalDate()
    return if (d.year == LocalDate.now().year) d.format(dayFmt) else d.format(dayYearFmt)
}

fun fmtDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).let {
    if (it.year == LocalDate.now().year) it.format(dayFmt) else it.format(dayYearFmt)
}

fun fmtTime(millis: Long): String = millis.toLocalDateTime().format(timeFmt)
fun fmtDateTime(millis: Long): String = "${fmtDate(millis)}, ${fmtTime(millis)}"

fun fmtMinutes(min: Long): String = if (min >= 60) "${min / 60}h ${min % 60}m" else "${min}m"

fun fmtClock(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

fun today(): Long = LocalDate.now().toEpochDay()

/** A typed setting's current value, kept up to date (the default until it loads). */
@Composable
fun <T> Pref<T>.state(): T = Graph.dao.settingFlow(key).collectAsState(initial = null).value.let { parse(it) }

// ---------- Layout pieces ----------

@Composable
fun AppTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { if (onBack != null) BackButton(onBack) },
        actions = actions,
    )
}

/**
 * One plain sentence on screen, the manual one tap away: a "How it works ›" link that opens the
 * detail in place. Keeps screens reading like tools rather than instructions.
 */
@Composable
fun HowItWorks(label: String = "How it works", content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
        Text(if (open) "Hide" else "$label ›")
    }
    if (open) content()
}

/** The one back control: a chevron with a 48 dp target, used by every screen's top bar. */
@Composable
fun BackButton(onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    androidx.compose.material3.IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = "Back" }) {
        Canvas(Modifier.size(20.dp)) {
            val w = 2.2.dp.toPx()
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.62f, size.height * 0.18f)
                lineTo(size.width * 0.30f, size.height * 0.50f)
                lineTo(size.width * 0.62f, size.height * 0.82f)
            }
            drawPath(p, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = w, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

/**
 * The card every screen is built from: soft 22dp corners, a hairline edge and a faint tinted glow
 * in one corner (the tint follows the title, so cards differ a little). Quiet label on top, with a
 * small ↗ when the card opens something. Rises in gently when a screen opens.
 */
@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().bentoSurface(glowFor(title), onClick).padding(18.dp)) {
        if (title != null) {
            CardLabel(title, arrow = onClick != null)
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

/** A number shown large, in the slim numerals, with its unit or words small beside it: "8 h 05 min". Text without a number is left as it is. */
@Composable
fun BigNumber(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, maxLines: Int = Int.MAX_VALUE) {
    val parts = remember(text) { NumberText.parts(text) }
    if (parts.none { it.isNumber }) { Text(text, modifier, style = style, color = color, maxLines = maxLines); return }
    val unit = SpanStyle(
        fontFamily = Archivo, fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = maxOf(style.fontSize.value * 0.36f, MaterialTheme.typography.bodySmall.fontSize.value).sp,
    )
    Text(
        buildAnnotatedString { parts.forEach { if (it.isNumber) append(it.text) else withStyle(unit) { append(it.text) } } },
        modifier, style = style.numerals(), color = color, maxLines = maxLines,
    )
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    decimal: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(v.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }) },
        label = if (label.isNotEmpty()) ({ Text(label, maxLines = 1) }) else null,
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, maxLines = 1) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun TextInput(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, singleLine: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Row of big buttons 1..max (or from min) for ratings like soreness or RPE. */
@Composable
fun RatingRow(value: Int?, onChange: (Int) -> Unit, range: IntRange = 1..5, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in range) {
            val selected = value == i
            if (selected) {
                Button(
                    onClick = { onChange(i) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp),
                ) { Text("$i") }
            } else {
                OutlinedButton(
                    onClick = { onChange(i) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(0.dp),
                ) { Text("$i") }
            }
        }
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, secondary: Boolean = false) {
    if (secondary) {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    } else {
        Button(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Delete", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Muted(subtitle)
        }
        trailing()
    }
}

@Composable
fun StatLine(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

/** Your bodyweight for scoring loaded and assisted bodyweight sets (domain/SetMath `bodyKg`), kept up to date by AppRoot. */
val LocalBodyKg = androidx.compose.runtime.compositionLocalOf { com.muir.bear.domain.DEFAULT_BODY_KG }

/** A small card that opens next to what was tapped, and closes on a tap anywhere else. */
@Composable
internal fun InfoCard(open: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    DropdownMenu(
        expanded = open, onDismissRequest = onDismiss, shape = RoundedCornerShape(18.dp),
        containerColor = Color(0xFF1F1E1C), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
    ) {
        Column(Modifier.width(264.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}

/** The small, quiet text under and beside things. */
@Composable
internal fun FinePrint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, align: TextAlign? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color, textAlign = align)

data class Figure(val label: String, val value: String)

/** Two or three numbers side by side, with a hairline between them. */
@Composable
fun Figures(items: List<Figure>, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, f ->
            Column(
                Modifier.weight(1f)
                    .drawBehind { if (i > 0) drawLine(line, Offset(0f, 0f), Offset(0f, size.height), 1f) }
                    .padding(start = if (i > 0) 14.dp else 0.dp),
            ) {
                FinePrint(f.label)
                BigNumber(f.value, MaterialTheme.typography.headlineSmall, maxLines = 1)
            }
        }
    }
}

/** One of a few choices, in a row: "4 wk · 12 wk · 1 yr · All". */
@Composable
fun Segments(options: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o ->
            val on = i == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).selectable(on, role = androidx.compose.ui.semantics.Role.Tab) { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    o,
                    Modifier.fillMaxWidth().background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent, RoundedCornerShape(10.dp)).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A lift on one line: how it's going in words, its line over [from]..[to] (days), and its number.
 * [stands]: the words matter, so they aren't greyed. [onAdd]: a pill in place of the line.
 */
@Composable
fun LiftRow(
    name: String, note: String?, value: String, points: List<Pair<Long, Double>>, from: Long, to: Long, up: Boolean = false,
    stands: Boolean = false, onAdd: (() -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 48.dp).padding(vertical = if (onAdd == null) 6.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) FinePrint(note, color = if (stands) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onAdd != null) AddPill("Add", onClick = onAdd) else Spark(points, from, to, Modifier.size(width = 84.dp, height = 28.dp))
        Row(Modifier.width(72.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (up) { SmallArrow(label = "Up"); HGap(5) }
            BigNumber(value, MaterialTheme.typography.titleLarge, maxLines = 1)
        }
    }
}

/** A way onwards at the foot of a card, in line with its text. */
@Composable
fun CardLink(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = PaddingValues(end = 18.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(text, style = MaterialTheme.typography.bodySmall) }

/** A small outlined pill with room to tap around it. */
@Composable
fun AddPill(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(modifier.heightIn(min = 48.dp).clip(shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            text, Modifier.border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), shape).padding(horizontal = 14.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1,
        )
    }
}

@Composable
fun Gap(h: Int = 12) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

@Composable
fun DangerTextButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Text(text)
    }
}

@Composable
fun SmallSquareButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, contentPadding = PaddingValues(0.dp), modifier = Modifier.size(48.dp)) { Text(text) }
}
