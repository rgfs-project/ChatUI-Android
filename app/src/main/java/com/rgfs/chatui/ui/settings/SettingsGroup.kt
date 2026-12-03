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

/** Outer corners of a group; the rows inside are cards of their own with small corners. */
private val GroupShape = RoundedCornerShape(24.dp)
private val RowShape = RoundedCornerShape(4.dp)

/**
 * A settings section laid out like the phone's own Settings: a small accent title, then one card per
 * row with a thin gap between, rounded large at the ends of the group and small in between.
 */
internal fun LazyListScope.group(key: String, title: Int?, rows: @Composable ColumnScope.() -> Unit) {
    item(key = key) {
        Column {
            if (title != null) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 12.dp),
                )
            } else {
                Box(Modifier.padding(top = 16.dp))
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth().clip(GroupShape),
                content = rows,
            )
        }
    }
}

/** One card: icon, title with an optional short summary under it, then an optional control. */
@Composable
internal fun SettingRow(
    title: String,
    icon: Int? = null,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    titleColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(settingsCardColor())
            .then(modifier)
            .heightIn(min = 72.dp)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (icon != null) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (titleColor != Color.Unspecified) titleColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                modifier = Modifier.size(24.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal, fontSize = 18.sp, lineHeight = 24.sp),
                color = (if (titleColor != Color.Unspecified) titleColor else MaterialTheme.colorScheme.onSurface).copy(alpha = alpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (value != null) {
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = (if (valueColor != Color.Unspecified) valueColor else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = alpha),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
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
@Composable
internal fun SwitchRow(title: String, icon: Int?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    SettingRow(
        title = title,
        icon = icon,
        enabled = enabled,
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    ) {
        SettingSwitch(checked, enabled)
    }
}

/** A row showing its current value; tapping it opens a menu of the choices. */
@Composable
internal fun <T> ChoiceRow(title: String, icon: Int?, value: T, options: List<T>, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SettingRow(title = title, icon = icon, value = label(value), onClick = { open = true })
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
