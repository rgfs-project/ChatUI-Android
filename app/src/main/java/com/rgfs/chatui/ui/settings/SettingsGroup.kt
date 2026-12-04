@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rgfs.chatui.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rgfs.chatui.R

/** The page behind settings cards: the theme's surface, in light and dark. */
@Composable
internal fun settingsPageColor(): Color = MaterialTheme.colorScheme.surface

/** Each row's card: surface container low, one step off the page. */
@Composable
internal fun settingsCardColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow

/** What's typed in Settings' search bar; groups show only the rows whose title matches. */
internal val LocalSettingsQuery = staticCompositionLocalOf { "" }

/** Collects a group's rows as it's built, so each can be given its place (first, middle, last). */
internal class SettingsGroupScope {
    internal val rows = mutableListOf<Pair<String?, @Composable (ListItemShapes) -> Unit>>()
    /** Adds a row; [title] is what search matches, and a row without one hides while searching. */
    fun row(title: String? = null, content: @Composable (shapes: ListItemShapes) -> Unit) {
        rows += title to content
    }
}

/** A row's title, 16sp, and the short line under it, 13sp. */
@Composable
private fun supportingStyle() = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp)

/** Rows are 20dp in from the card's start and 16dp from its end, 16dp top and bottom. */
private val RowPadding = PaddingValues(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)

/**
 * A settings section as Material 3 Expressive's segmented list, as in the phone's own Settings: a
 * small accent title, then one rounded item per row with a thin gap between, large corners at the
 * ends of the group and small ones in between.
 */
internal fun LazyListScope.group(key: String, title: Int?, build: @Composable SettingsGroupScope.() -> Unit) {
    item(key = key) {
        val query = LocalSettingsQuery.current.trim()
        val all = SettingsGroupScope().apply { build() }.rows
        val rows = if (query.isEmpty()) all else all.filter { it.first?.contains(query, ignoreCase = true) == true }
        if (rows.isEmpty()) return@item
        Column(Modifier.padding(top = 12.dp)) {
            if (title != null) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    // In from the card's edge, where its large corner has curved away.
                    modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), modifier = Modifier.fillMaxWidth()) {
                CompositionLocalProvider(LocalSettingIcons provides false) {
                    rows.forEachIndexed { i, (_, row) ->
                        key(i) { row(ListItemDefaults.segmentedShapes(index = i, count = rows.size)) }
                    }
                }
            }
        }
    }
}

/** The page's title, large, with a line saying what's on it, as the first thing in the list. */
internal fun LazyListScope.pageHeader(title: Int, subtitle: Int) {
    item(key = "pageHeader") {
        Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
            Text(stringResource(subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The one setting that matters most, on its own in the primary container: a title, a line and a switch. */
@Composable
internal fun HighlightSwitch(title: String, value: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val container = MaterialTheme.colorScheme.primaryContainer
    val shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1)
    // A plain clickable item, so the container stays the same light tone on and off; the
    // semantics still say it's a switch.
    SegmentedListItem(
        onClick = { onChange(!checked) },
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(
            containerColor = container,
            selectedContainerColor = container,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = RowPadding,
        supportingContent = { Text(value, style = supportingStyle()) },
        trailingContent = { SettingSwitch(checked) },
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}

/** One row: icon, title with an optional short value under it, then an optional control. */
internal fun SettingsGroupScope.SettingRow(
    title: String,
    icon: Int? = null,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    titleColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) = row(title) { shapes ->
    SettingItem(shapes, title, icon, value, valueColor, titleColor, enabled, onClick = onClick, trailing = trailing)
}

/**
 * The official segmented list item, in its plain, clickable or toggle form, so rows get Material's
 * press, focus and accessibility behaviour.
 */
@Composable
internal fun SettingItem(
    shapes: ListItemShapes,
    title: String,
    icon: Int? = null,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    titleColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    // A switch already shows on or off; the row itself stays the card color, as in the phone's Settings.
    val card = settingsCardColor()
    val colors = ListItemDefaults.segmentedColors(
        containerColor = card,
        selectedContainerColor = card,
        selectedContentColor = MaterialTheme.colorScheme.onSurface,
        selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedTrailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Settings rows are text only, as in Android's Settings layout; icons stay in sheets and menus.
    val leading: (@Composable () -> Unit)? = icon?.takeIf { LocalSettingIcons.current }?.let {
        {
            Icon(
                painterResource(it),
                contentDescription = null,
                tint = if (titleColor != Color.Unspecified) titleColor else LocalContentColor.current,
            )
        }
    }
    val supporting: (@Composable () -> Unit)? = value?.let {
        { Text(it, style = supportingStyle(), color = if (valueColor != Color.Unspecified) valueColor else Color.Unspecified, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
    val content: @Composable () -> Unit = {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = if (titleColor != Color.Unspecified) titleColor else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val padding = if (LocalSettingIcons.current) ListItemDefaults.ContentPadding else RowPadding
    when {
        checked != null && onCheckedChange != null -> SegmentedListItem(
            checked = checked,
            onCheckedChange = onCheckedChange,
            // On isn't a selection here: keep the row's place in the group's outline.
            shapes = shapes.copy(selectedShape = shapes.shape),
            enabled = enabled,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            colors = colors,
            contentPadding = padding,
            content = content,
        )
        onClick != null -> SegmentedListItem(
            onClick = onClick,
            shapes = shapes,
            enabled = enabled,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            colors = colors,
            contentPadding = padding,
            content = content,
        )
        else -> SegmentedListItem(
            shapes = shapes,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            colors = colors,
            contentPadding = padding,
            content = content,
        )
    }
}

/** A switch with a tick in its thumb when on, as in the phone's own Settings. */
@Composable
internal fun SettingSwitch(checked: Boolean, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        thumbContent = if (checked) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else {
            null
        },
    )
}

/** A row with a switch; the whole row toggles it. */
internal fun SettingsGroupScope.SwitchRow(
    title: String,
    icon: Int?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    value: String? = null,
) = row(title) { shapes ->
    SettingItem(shapes, title, icon, value = value, enabled = enabled, checked = checked, onCheckedChange = onChange) { SettingSwitch(checked, enabled) }
}

/** A row showing its current value; tapping it opens a menu of the choices. */
internal fun <T> SettingsGroupScope.ChoiceRow(
    title: String,
    icon: Int?,
    value: T,
    options: List<T>,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) = row(title) { shapes ->
    var open by remember { mutableStateOf(false) }
    Box {
        SettingItem(shapes, title, icon, value = label(value), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.align(Alignment.TopEnd)) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    onClick = {
                        onSelect(option)
                        open = false
                    },
                    trailingIcon = if (option == value) {
                        { Icon(painterResource(R.drawable.ic_check), contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** Whether settings rows show their icons: off on Settings pages, on in sheets such as the + menu. */
internal val LocalSettingIcons = staticCompositionLocalOf { true }

/** A screen with nothing in it yet: an icon, what will appear here, and how it gets here. */
@Composable
internal fun EmptyPage(icon: Int, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(80.dp).clip(CircleShape).background(settingsCardColor()),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
