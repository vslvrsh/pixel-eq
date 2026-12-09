package dev.pixeleq.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

val SEGMENTED_OUTER_RADIUS = 22.dp
val SEGMENTED_INNER_RADIUS = 4.dp
val SEGMENTED_ITEM_GAP = 2.dp
val SECTION_GROUP_GAP = 18.dp

fun segmentedItemShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) SEGMENTED_OUTER_RADIUS else SEGMENTED_INNER_RADIUS
    val bottom = if (index == count - 1) SEGMENTED_OUTER_RADIUS else SEGMENTED_INNER_RADIUS
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
    )
}

@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize)
            )
        }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedActionRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    emphasized: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val colors = ListItemDefaults.segmentedColors(
        containerColor = if (emphasized) cs.surfaceContainerHigh else cs.surfaceContainer
    )
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.shapes(shape = segmentedItemShape(index, count)),
        colors = colors,
        leadingContent = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = if (emphasized) cs.primary else cs.onSurfaceVariant
                )
            }
        },
        supportingContent = subtitle?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 3,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        trailingContent = trailing,
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}

@Composable
fun SegmentedSwitchRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    checked: Boolean,
    emphasized: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    SegmentedActionRow(
        index = index,
        count = count,
        title = title,
        subtitle = subtitle,
        icon = icon,
        emphasized = emphasized,
        onClick = { onCheckedChange(!checked) },
        trailing = { ExpressiveSwitch(checked = checked, onCheckedChange = onCheckedChange) }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedExpandableRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    expanded: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleExpanded: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val containerColor by animateColorAsState(
        targetValue = if (expanded) cs.surfaceContainerHigh else cs.surfaceContainer,
        animationSpec = motion.defaultEffectsSpec(),
        label = "segBg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (enabled) cs.primary else cs.onSurfaceVariant,
        animationSpec = motion.defaultEffectsSpec(),
        label = "segIcon"
    )
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.fastSpatialSpec(),
        label = "segChev"
    )
    val topRadius by animateDpAsState(
        targetValue = if (expanded || index == 0) SEGMENTED_OUTER_RADIUS else SEGMENTED_INNER_RADIUS,
        animationSpec = motion.defaultSpatialSpec(),
        label = "segTopR"
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (expanded || index == count - 1) SEGMENTED_OUTER_RADIUS else SEGMENTED_INNER_RADIUS,
        animationSpec = motion.defaultSpatialSpec(),
        label = "segBotR"
    )
    val topDetach by animateDpAsState(
        targetValue = if (expanded && index > 0) 6.dp else 0.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "segTopPad"
    )
    val bottomDetach by animateDpAsState(
        targetValue = if (expanded && index < count - 1) 6.dp else 0.dp,
        animationSpec = motion.defaultSpatialSpec(),
        label = "segBotPad"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topDetach, bottom = bottomDetach),
        shape = RoundedCornerShape(
            topStart = topRadius, topEnd = topRadius,
            bottomStart = bottomRadius, bottomEnd = bottomRadius
        ),
        color = containerColor
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = iconTint)
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp).rotate(chevronRot),
                    tint = cs.onSurfaceVariant
                )
                ExpressiveSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec())
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = cs.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = content
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedNavigationSwitchRow(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onNavigate: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val iconTint by animateColorAsState(
        targetValue = if (enabled) cs.primary else cs.onSurfaceVariant,
        animationSpec = motion.defaultEffectsSpec(),
        label = "navIcon"
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = segmentedItemShape(index, count),
        color = cs.surfaceContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onNavigate)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = iconTint)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = cs.onSurfaceVariant
            )
            ExpressiveSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
        }
    }
}
