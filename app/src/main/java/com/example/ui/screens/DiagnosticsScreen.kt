package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.data.local.DiagnosticEventEntity
import com.example.data.model.ConnectionAuditLog
import com.example.ui.AiAuditUiState
import com.example.ui.CloudUiState
import com.example.ui.MrConnectViewModel
import com.example.ui.components.DropletInfoButton
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.MarkdownText
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    viewModel: MrConnectViewModel,
    onBack: () -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val palette = LocalGlassPalette.current
    val events by viewModel.diagnosticEvents.collectAsStateWithLifecycle()
    val cloudLogsState by viewModel.cloudLogsState.collectAsStateWithLifecycle()
    val cloudLogsHasMore by viewModel.cloudLogsHasMore.collectAsStateWithLifecycle()
    val loadingMoreCloudLogs by viewModel.loadingMoreCloudLogs.collectAsStateWithLifecycle()
    val aiState by viewModel.aiAuditState.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedSeverity by remember { mutableStateOf("ALL") }
    var showCloudLogs by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    LaunchedEffect(showCloudLogs, selectedSeverity) {
        viewModel.setCloudLogsSubscription(showCloudLogs, selectedSeverity)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.setCloudLogsSubscription(false, "ALL")
        }
    }

    val filteredEvents = remember(events, searchQuery, selectedSeverity) {
        events.filter { event ->
            val matchSeverity = selectedSeverity == "ALL" || event.severity == selectedSeverity
            val q = searchQuery.trim().lowercase()
            val matchQuery = q.isEmpty() ||
                event.message.lowercase().contains(q) ||
                event.category.lowercase().contains(q)
            matchSeverity && matchQuery
        }
    }

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("diagnostics_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings", tint = palette.accent)
                    }
                    Text("Diagnostics (24h)", style = MaterialTheme.typography.headlineMedium)
                }
                DropletInfoButton(featureSpec = FeatureInfoCatalog.diagnostics, onShowInfo = onShowInfo)
            }
        }

        // High-Thinking AI Security & Link Audit Card
        item {
            LiquidGlassCard(highlighted = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = palette.accent)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Deep AI Connection Audit", style = MaterialTheme.typography.titleMedium)
                            Text("Gemini High-Thinking Mode • Sanitized telemetry", style = MaterialTheme.typography.labelSmall, color = palette.accentSecondary)
                        }
                    }
                    DropletInfoButton(featureSpec = FeatureInfoCatalog.aiAudit, onShowInfo = onShowInfo)
                }

                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.runAiDiagnosticsAudit() },
                    enabled = aiState !is AiAuditUiState.Thinking,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.Black),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("run_ai_audit_button")
                ) {
                    if (aiState is AiAuditUiState.Thinking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Black, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Deep Thinking...")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Run Deep AI Audit", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }

                when (val s = aiState) {
                    AiAuditUiState.Idle -> {}
                    AiAuditUiState.Thinking -> {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Evaluating permission hygiene, link latency, and sanitized 24-hour events...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    is AiAuditUiState.Streaming -> {
                        Spacer(Modifier.height(10.dp))
                        MarkdownText(markdown = s.text)
                    }
                    is AiAuditUiState.Complete -> {
                        Spacer(Modifier.height(10.dp))
                        MarkdownText(markdown = s.text)
                    }
                    is AiAuditUiState.Error -> {
                        Spacer(Modifier.height(10.dp))
                        Text(s.message, style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                }
            }
        }

        // Report Actions + Search + Filters
        item {
            LiquidGlassCard(contentPadding = 14.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(context, "MR Connect Diagnostic Report", viewModel.buildSanitizedDiagnosticSummary())
                            viewModel.showBanner("Sanitized diagnostic report copied.", false)
                        },
                        modifier = Modifier.weight(1f).testTag("copy_diagnostics_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = {
                            val report = viewModel.buildSanitizedDiagnosticSummary()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "MR Connect Diagnostic Report")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Export Diagnostic Report")) }
                        },
                        modifier = Modifier.weight(1f).testTag("export_diagnostics_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier.weight(1f).testTag("clear_diagnostics_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", color = StatusError, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    label = { Text("Search logs & categories") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("diagnostics_search_input")
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showCloudLogs,
                        onClick = { showCloudLogs = false },
                        label = { Text("LOCAL (24H)", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("diag_tab_local")
                    )
                    FilterChip(
                        selected = showCloudLogs,
                        onClick = { showCloudLogs = true },
                        label = { Text("CLOUD AUDIT", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("diag_tab_cloud")
                    )
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { viewModel.cleanupOldCloudHistory() },
                    modifier = Modifier.testTag("prune_cloud_history_button")
                ) {
                    Text("Prune Old Ended Sessions & Expired Codes", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("ALL", "INFO", "WARNING", "ERROR", "SECURITY").forEach { sev ->
                        FilterChip(
                            selected = selectedSeverity == sev,
                            onClick = { selectedSeverity = sev },
                            label = { Text(sev, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        if (showCloudLogs) {
            when (val cs = cloudLogsState) {
                CloudUiState.Loading -> item {
                    LiquidGlassCard { Text("Loading cloud audit logs...", style = MaterialTheme.typography.bodySmall) }
                }
                is CloudUiState.Error -> item {
                    LiquidGlassCard { Text(cs.message, style = MaterialTheme.typography.bodySmall, color = StatusError) }
                }
                is CloudUiState.Success -> {
                    val filteredCloud = cs.data.filter { log ->
                        val matchSev = selectedSeverity == "ALL" || log.severity == selectedSeverity
                        val q = searchQuery.trim().lowercase()
                        val matchQ = q.isEmpty() || log.message.lowercase().contains(q) || log.eventType.lowercase().contains(q)
                        matchSev && matchQ
                    }
                    if (filteredCloud.isEmpty()) {
                        item {
                            LiquidGlassCard {
                                Text("No cloud audit events match your filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(filteredCloud, key = { it.id }) { log ->
                            CloudAuditEventRow(log, timeFormatter)
                        }
                        if (cloudLogsHasMore) {
                            item {
                                OutlinedButton(
                                    onClick = { viewModel.loadMoreCloudLogs() },
                                    enabled = !loadingMoreCloudLogs,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("load_more_cloud_logs_button")
                                ) {
                                    if (loadingMoreCloudLogs) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Loading Older Logs...")
                                    } else {
                                        Text("Load Older Cloud Logs (${cs.data.size} loaded)")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (filteredEvents.isEmpty()) {
            item {
                LiquidGlassCard {
                    Text(
                        "No diagnostic events match your filter in the last 24 hours.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(filteredEvents, key = { it.id }) { event ->
                DiagnosticEventRow(event, timeFormatter)
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = Color(0xFF0A1410),
            title = { Text("Clear Diagnostic History?") },
            text = { Text("This deletes all local 24-hour diagnostic logs from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearLocalDiagnostics()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DiagnosticEventRow(
    event: DiagnosticEventEntity,
    formatter: SimpleDateFormat
) {
    val color = when (event.severity) {
        "ERROR" -> StatusError
        "WARNING" -> StatusWarning
        "SECURITY" -> LocalGlassPalette.current.accent
        else -> StatusInfo
    }
    LiquidGlassCard(contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassStatusPill(text = "${event.severity} • ${event.category}", color = color)
            Text(
                text = formatter.format(Date(event.timestampMs)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(event.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CloudAuditEventRow(
    log: ConnectionAuditLog,
    formatter: SimpleDateFormat
) {
    val color = when (log.severity) {
        "ERROR" -> StatusError
        "WARNING" -> StatusWarning
        "SECURITY" -> LocalGlassPalette.current.accent
        else -> StatusInfo
    }
    LiquidGlassCard(contentPadding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassStatusPill(text = "${log.severity} • ${log.eventType}", color = color)
            Text(
                text = log.createdAt?.toDate()?.let { formatter.format(it) } ?: "--:--",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(log.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
