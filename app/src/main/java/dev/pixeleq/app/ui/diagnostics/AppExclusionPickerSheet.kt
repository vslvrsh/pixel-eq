package dev.pixeleq.app.ui.diagnostics

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.pixeleq.app.ui.components.SEGMENTED_ITEM_GAP
import dev.pixeleq.app.ui.components.segmentedItemShape
import dev.pixeleq.app.ui.i18n.LocalStrings
import dev.pixeleq.app.ui.theme.ApplyDialogWindowBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val icon: ImageBitmap?
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppExclusionPickerSheet(
    excludedPackages: Set<String>,
    onTogglePackage: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<InstalledAppEntry>?>(null) }

    LaunchedEffect(context) {
        apps = withContext(Dispatchers.IO) { loadInstalledApps(context.packageManager, context.packageName) }
    }

    val filtered = remember(apps, query, showSystem, excludedPackages) {
        val list = apps ?: return@remember emptyList()
        val q = query.trim().lowercase()
        list.filter { entry ->
            (showSystem || !entry.isSystem || entry.packageName in excludedPackages) &&
                (q.isEmpty() || entry.label.lowercase().contains(q) || entry.packageName.lowercase().contains(q))
        }.sortedWith(compareByDescending<InstalledAppEntry> { it.packageName in excludedPackages }.thenBy { it.label.lowercase() })
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        ApplyDialogWindowBlur()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(strings.excludedAppsSheetTitle, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(strings.excludedAppsSearchPlaceholder) }
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = !showSystem },
                label = { Text(strings.excludedAppsShowSystem) }
            )
            AppExclusionListBody(apps == null, filtered, excludedPackages, onTogglePackage)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppExclusionListBody(
    isLoading: Boolean,
    filtered: List<InstalledAppEntry>,
    excludedPackages: Set<String>,
    onTogglePackage: (String, Boolean) -> Unit
) {
    val strings = LocalStrings.current
    val cs = MaterialTheme.colorScheme
    when {
        isLoading -> Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ContainedLoadingIndicator()
            Spacer(Modifier.width(12.dp))
            Text(strings.excludedAppsLoading, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        filtered.isEmpty() -> Text(
            text = strings.excludedAppsEmpty,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 24.dp)
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
            verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)
        ) {
            itemsIndexed(filtered, key = { _, app -> app.packageName }) { idx, app ->
                val checked = app.packageName in excludedPackages
                SegmentedListItem(
                    onClick = { onTogglePackage(app.packageName, !checked) },
                    shapes = ListItemDefaults.shapes(shape = segmentedItemShape(idx, filtered.size)),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = if (checked) cs.surfaceContainerHigh else cs.surfaceContainer
                    ),
                    leadingContent = app.icon?.let { bmp ->
                        {
                            Image(
                                bitmap = bmp,
                                contentDescription = null,
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                            )
                        }
                    },
                    supportingContent = {
                        Text(app.packageName, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        Checkbox(checked = checked, onCheckedChange = { onTogglePackage(app.packageName, it) })
                    },
                    content = {
                        Text(app.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                )
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

private fun loadInstalledApps(pm: PackageManager, selfPackage: String): List<InstalledAppEntry> =
    pm.getInstalledApplications(PackageManager.GET_META_DATA)
        .filter { it.packageName != selfPackage }
        .map { info ->
            val label = runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(info.packageName)
            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 &&
                pm.getLaunchIntentForPackage(info.packageName) == null
            val bmp = runCatching { pm.getApplicationIcon(info).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            InstalledAppEntry(info.packageName, label, isSystem, bmp)
        }
