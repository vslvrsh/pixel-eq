package dev.pixeleq.app.ui.autoeq

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.pixeleq.app.data.AutoEqEntry
import dev.pixeleq.app.ui.components.SEGMENTED_ITEM_GAP
import dev.pixeleq.app.ui.components.SegmentedActionRow
import dev.pixeleq.app.ui.i18n.LocalStrings
import dev.pixeleq.app.ui.theme.ApplyDialogWindowBlur

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AutoEqPickerSheet(
    entries: List<AutoEqEntry>,
    isSyncing: Boolean,
    onSelect: (AutoEqEntry) -> Unit,
    onSyncOnline: () -> Unit,
    onRequestImportTxt: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(entries, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) entries else entries.filter { it.name.lowercase().contains(q) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        ApplyDialogWindowBlur()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(strings.autoEqSheetTitle, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp), singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(strings.autoEqSearchPlaceholder) }
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onSyncOnline, enabled = !isSyncing, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.CloudDownload, null); Spacer(Modifier.width(6.dp)); Text("GitHub AutoEq", maxLines = 1)
                }
                FilledTonalButton(onClick = onRequestImportTxt, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FileOpen, null); Spacer(Modifier.width(6.dp)); Text(strings.autoEqImportTxt, maxLines = 1)
                }
            }
            if (isSyncing) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    ContainedLoadingIndicator(); Spacer(Modifier.width(12.dp)); Text(strings.autoEqSyncing, style = MaterialTheme.typography.bodyMedium)
                }
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(SEGMENTED_ITEM_GAP)) {
                itemsIndexed(filtered, key = { _, e -> e.id }) { idx, entry ->
                    SegmentedActionRow(
                        index = idx, count = filtered.size,
                        title = entry.name,
                        subtitle = if (entry.rawSpec.isNotBlank()) strings.autoEqLocalReady else strings.autoEqOnDemand,
                        icon = Icons.Rounded.Headphones,
                        onClick = { onSelect(entry); onDismiss() }
                    )
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}
