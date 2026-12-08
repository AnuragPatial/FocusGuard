package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.AppIconAvatar
import com.example.ui.components.DurationFormatter
import com.example.ui.components.FocusCard
import com.example.ui.components.SemanticProgressBar
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoHeadline
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import com.example.ui.viewmodel.AppFilterMode
import com.example.ui.viewmodel.AppSortMode
import com.example.ui.viewmodel.FocusGuardUiState
import com.example.ui.viewmodel.ManagedAppUiItem
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplicationsScreen(
    uiState: FocusGuardUiState,
    onSearchChanged: (String) -> Unit,
    onFilterChanged: (AppFilterMode) -> Unit,
    onSortChanged: (AppSortMode) -> Unit,
    onUpdateAppLimit: (packageName: String, newMinutes: Int) -> Unit,
    onResetAppLimit: (packageName: String) -> Unit,
    onToggleExempt: (packageName: String, exempt: Boolean) -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<ManagedAppUiItem?>(null) }

    val apps = uiState.filteredApps

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Applications",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${uiState.managedApps.size} monitored user apps · essential system apps excluded",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.textSecondary
                        )
                    }

                    Box {
                        TextButton(
                            onClick = { sortMenuExpanded = true },
                            modifier = Modifier.testTag("apps_sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sort,
                                contentDescription = "Sort applications",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(uiState.sortMode.label)
                        }
                        DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = { sortMenuExpanded = false }
                        ) {
                            AppSortMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.label) },
                                    onClick = {
                                        onSortChanged(mode)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("apps_search_input"),
                    placeholder = { Text("Search installed applications") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search"
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChanged("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppFilterMode.entries) { mode ->
                        FilterChip(
                            selected = uiState.filterMode == mode,
                            onClick = { onFilterChanged(mode) },
                            label = { Text(mode.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = semantic.emeraldContainer,
                                selectedLabelColor = semantic.emerald
                            ),
                            modifier = Modifier.testTag("apps_filter_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            if (apps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No matching applications",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Try clearing your search query or switching filter tabs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.textSecondary
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("apps_list"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(apps, key = { it.rule.packageName }) { item ->
                        ManagedAppCard(
                            item = item,
                            onClick = { selectedApp = item }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        }
    }

    selectedApp?.let { initialItem ->
        val liveItem = uiState.managedApps.firstOrNull { it.rule.packageName == initialItem.rule.packageName }
            ?: initialItem
        AppLimitEditorSheet(
            item = liveItem,
            defaultLimitMinutes = uiState.settings.defaultDailyLimitMinutes,
            strictModeEnabled = uiState.settings.strictModeEnabled,
            onDismiss = { selectedApp = null },
            onSaveLimit = { newMinutes ->
                onUpdateAppLimit(liveItem.rule.packageName, newMinutes)
                selectedApp = null
            },
            onResetDefault = {
                onResetAppLimit(liveItem.rule.packageName)
                selectedApp = null
            },
            onToggleExempt = { exempt ->
                onToggleExempt(liveItem.rule.packageName, exempt)
            }
        )
    }
}

@Composable
private fun ManagedAppCard(
    item: ManagedAppUiItem,
    onClick: () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    val (statusLabel, statusAccent, statusContainer) = when {
        item.rule.isExempt -> Triple("Exempt", semantic.textSecondary, semantic.elevatedSurface)
        item.isBlocked -> Triple("Blocked", semantic.red, semantic.redContainer)
        item.isNearLimit -> Triple("Near Limit", semantic.amber, semantic.amberContainer)
        else -> Triple("Allowed", semantic.emerald, semantic.emeraldContainer)
    }

    FocusCard(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag("app_item_${item.rule.packageName}"),
        borderColor = if (item.isBlocked) semantic.red.copy(alpha = 0.5f) else null
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIconAvatar(
                    packageName = item.rule.packageName,
                    appName = item.rule.appName,
                    size = 42.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.rule.appName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.rule.isExempt) {
                            "Excluded from daily limits"
                        } else {
                            val pendingNote = item.rule.pendingDailyLimitMinutes?.let {
                                " · Tomorrow: ${it}m"
                            }.orEmpty()
                            "Limit ${DurationFormatter.formatMinutesInt(item.rule.dailyLimitMinutes)}$pendingNote"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    label = statusLabel,
                    accentColor = statusAccent,
                    containerColor = statusContainer
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.textSecondary
                    )
                    Text(
                        text = DurationFormatter.formatMinutes(item.usageMillis),
                        style = MonoTitle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.textSecondary
                    )
                    Text(
                        text = if (item.rule.isExempt) "—" else DurationFormatter.formatMinutes(item.remainingMillis),
                        style = MonoLabel,
                        color = if (item.isBlocked) semantic.red else semantic.emerald
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Session",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.textSecondary
                    )
                    Text(
                        text = DurationFormatter.formatMinutes(item.continuousSessionMillis),
                        style = MonoLabel,
                        color = if (item.continuousSessionMillis >= 15 * 60_000L) semantic.amber else semantic.textSecondary
                    )
                }

                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Edit ${item.rule.appName} limit",
                    tint = semantic.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (!item.rule.isExempt) {
                SemanticProgressBar(progress = item.progressFraction)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppLimitEditorSheet(
    item: ManagedAppUiItem,
    defaultLimitMinutes: Int,
    strictModeEnabled: Boolean,
    onDismiss: () -> Unit,
    onSaveLimit: (Int) -> Unit,
    onResetDefault: () -> Unit,
    onToggleExempt: (Boolean) -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    var sliderValue by remember(item.rule.packageName, item.rule.dailyLimitMinutes) {
        mutableFloatStateOf(item.rule.dailyLimitMinutes.toFloat())
    }
    val chosenMinutes = ((sliderValue / 5f).roundToInt() * 5).coerceIn(15, 480)
    val willDefer = strictModeEnabled && chosenMinutes > item.rule.dailyLimitMinutes

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = semantic.cardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconAvatar(
                    packageName = item.rule.packageName,
                    appName = item.rule.appName,
                    size = 44.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.rule.appName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Used ${DurationFormatter.formatMinutes(item.usageMillis)} today",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Exempt from daily limit",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Allow unlimited usage for this app",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.textSecondary
                    )
                }
                Switch(
                    checked = item.rule.isExempt,
                    onCheckedChange = onToggleExempt,
                    modifier = Modifier.testTag("app_exempt_switch")
                )
            }

            if (!item.rule.isExempt) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily allowance",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = DurationFormatter.formatMinutesInt(chosenMinutes),
                            style = MonoHeadline,
                            color = if (willDefer) semantic.amber else semantic.emerald
                        )
                    }

                    Slider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 15f..480f,
                        colors = SliderDefaults.colors(
                            thumbColor = semantic.emerald,
                            activeTrackColor = semantic.emerald
                        ),
                        modifier = Modifier.testTag("app_limit_slider")
                    )

                    if (willDefer) {
                        Text(
                            text = "Strict Mode active: increasing from ${item.rule.dailyLimitMinutes}m to ${chosenMinutes}m will take effect at local midnight.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.amber
                        )
                    }

                    item.rule.pendingDailyLimitMinutes?.let { pending ->
                        Text(
                            text = "Scheduled for tomorrow (${item.rule.pendingEffectiveDate}): ${pending}m",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.amber
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onResetDefault,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("app_limit_reset_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Default (${defaultLimitMinutes}m)")
                    }
                    Button(
                        onClick = { onSaveLimit(chosenMinutes) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("app_limit_save_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = semantic.emerald,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(if (willDefer) "Queue Increase" else "Save Limit")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
