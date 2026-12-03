package com.rgfs.chatui.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.rgfs.chatui.R

/** One choice in an [ActionMenu]. */
data class MenuAction(
    val label: String,
    val icon: Int,
    /** Destructive actions (Delete) use the error color. */
    val destructive: Boolean = false,
    /** For on/off items: shows a check when on. Null for plain actions. */
    val checked: Boolean? = null,
    val onClick: () -> Unit,
)

/**
 * A Material 3 Expressive vertical menu. Each inner list is a group; groups are separated by the
 * standard gap, so destructive actions can sit in their own group at the end.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionMenu(expanded: Boolean, onDismiss: () -> Unit, groups: List<List<MenuAction>>) {
    val on = stringResource(R.string.on)
    val off = stringResource(R.string.off)
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
        groups.forEachIndexed { groupIndex, actions ->
            if (groupIndex > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
                actions.forEachIndexed { i, action ->
                    val colors = if (action.destructive) {
                        MenuDefaults.itemColors(
                            textColor = MaterialTheme.colorScheme.error,
                            leadingIconColor = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        MenuDefaults.itemColors()
                    }
                    DropdownMenuItem(
                        onClick = {
                            onDismiss()
                            action.onClick()
                        },
                        text = { Text(action.label) },
                        shape = MenuDefaults.itemShape(i, actions.size).shape,
                        leadingIcon = { Icon(painterResource(action.icon), contentDescription = null) },
                        trailingContent = {
                            if (action.checked == true) Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                        },
                        colors = colors,
                        modifier = action.checked?.let { checked -> Modifier.semantics { stateDescription = if (checked) on else off } } ?: Modifier,
                    )
                }
            }
        }
    }
}
