package com.muir.bear.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How every page looks. `LookTest` fails the build when a page goes its own way.
 *
 * Text (`MaterialTheme.typography`):
 * - `titleLarge` 22: a page's title, and the session or exercise you're on
 * - `titleMedium` 16: a section's heading, a dialog's title
 * - `titleSmall` 14: names in a list, a card's label
 * - plain `Text` 14: everything you read or answer
 * - [FinePrint] 12: what's under and beside things, and [CardLink]
 *
 * Numbers ([BigNumber]): `displayMedium` for the one a page is about, `displaySmall` in a card,
 * `headlineSmall` in a row of [Figures]. No bold: weight never carries meaning on its own.
 */
object Space {
    /** The sides of a page. */
    val page = 16.dp
    /** Between cards. */
    val gap = 12.dp
    /** Between parts of a page that aren't on cards. */
    val section = 18.dp
    /** Inside a card. */
    val card = 16.dp
}

/** The list every page is made of. */
@Composable
fun PageList(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), gap: Dp = Space.gap, content: LazyListScope.() -> Unit) =
    LazyColumn(
        modifier.fillMaxSize(), state,
        contentPadding = PaddingValues(start = Space.page, end = Space.page, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )

/** The title of a tab, which has no bar at the top. */
@Composable
fun TabTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleLarge)

@Composable
fun DialogTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

/** A small way onwards, in line with the text above it; Compose widens a small target to 48 for the finger. [end]: at the right of a row instead. */
@Composable
fun CardLink(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, end: Boolean = false, onClick: () -> Unit) =
    Box(
        modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp)).clickable(enabled, role = Role.Button, onClick = onClick)
            .padding(start = if (end) 18.dp else 0.dp, end = if (end) 0.dp else 18.dp),
        contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (enabled) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }

/** This row opens something. */
@Composable
fun Chevron() = Text("›", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
