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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rgfs.chatui.R

/** The page behind settings cards, as in the phone's own Settings: tinted in light, darkest in dark. */
@Composable
internal fun settingsPageColor(): Color =
    if (MaterialTheme.colorScheme.isLight()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

/** Each row's card: white on the tinted page in light, a lifted grey in dark. */
@Composable
internal fun settingsCardColor(): Color =
    if (MaterialTheme.colorScheme.isLight()) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerHigh

private fun ColorScheme.isLight() = background.luminance() > 0.5f

/** Collects a group's rows as it's built, so each can be given its place (first, middle, last). */
internal class SettingsGroupScope {
    internal val rows = mutableListOf<@Composable (ListItemShapes) -> Unit>()
    internal val titles = mutableListOf<String?>()
    fun row(title: String? = null, content: @Composable (shapes: ListItemShapes) -> Unit) {
        titles += title
        rows += content
    }
}

/** What the settings search field currently asks for; blank shows everything. */
internal val LocalSettingsQuery = androidx.compose.runtime.compositionLocalOf { "" }

/**
 * A settings section as Material 3 Expressive's segmented list, as in the phone's own Settings: a
 * small accent title, then one rounded item per row with a thin gap between, large corners at the
 * ends of the group and small ones in between.
 */
internal fun LazyListScope.group(key: String, title: Int?, build: @Composable SettingsGroupScope.() -> Unit) {
    item(key = key) {
        Column {
            val scope = SettingsGroupScope().apply { build() }
            val query = LocalSettingsQuery.current.trim()
            if (query.isNotEmpty()) {
                val keep = scope.titles.indices.filter { scope.titles[it]?.contains(query, ignoreCase = true) == true }
                val rows = keep.map { scope.rows[it] }
                scope.rows.clear(); scope.rows.addAll(rows)
            }
            if (scope.rows.isEmpty()) return@Column
            if (title != null) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 24.dp, bottom = 12.dp),
                )
            } else {
                Box(Modifier.padding(top = 16.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), modifier = Modifier.fillMaxWidth()) {
                scope.rows.forEachIndexed { i, row ->
                    key(i) { row(ListItemDefaults.segmentedShapes(index = i, count = scope.rows.size)) }
                }
            }
        }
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
    val leading: (@Composable () -> Unit)? = icon?.let {
        {
            Icon(
                painterResource(it),
                contentDescription = null,
                tint = if (titleColor != Color.Unspecified) titleColor else LocalContentColor.current,
            )
        }
    }
    val supporting: (@Composable () -> Unit)? = value?.let {
        { Text(it, color = if (valueColor != Color.Unspecified) valueColor else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
    val content: @Composable () -> Unit = {
        Text(title, color = if (titleColor != Color.Unspecified) titleColor else Color.Unspecified, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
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
            content = content,
        )
        else -> SegmentedListItem(
            shapes = shapes,
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            colors = colors,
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
