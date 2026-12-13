package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLog
import com.example.data.model.formatTimestamp
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.util.ExportAndShareUtil
import com.example.util.SelfHostDocsContent

@Composable
fun OwnerAuditAndDocsContent(
    auditLogs: List<AuditLog>,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Self-Hosting & Security Documentation Download Center
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Self-Hosting & Modular Gateway Kit", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    text = "Download your complete backend setup guide, .env.example secret template, Bharat Connect (BBPS) webhook contract, and verified security checklist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            ExportAndShareUtil.saveToDownloads(
                                context = context,
                                fileName = "PayVault_SelfHost_Guide.md",
                                mimeType = "text/markdown",
                                content = SelfHostDocsContent.fullDownloadBundle()
                            ).onSuccess { onNotify(it) }
                                .onFailure { onNotify("Download failed: ${it.localizedMessage}") }
                        },
                        modifier = Modifier.weight(1f).testTag("download_selfhost_guide_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download Guide")
                    }
                    OutlinedButton(
                        onClick = {
                            ExportAndShareUtil.saveToDownloads(
                                context = context,
                                fileName = "payvault.env.example",
                                mimeType = "text/plain",
                                content = SelfHostDocsContent.envExampleTemplate
                            ).onSuccess { onNotify(it) }
                                .onFailure { onNotify("Download failed: ${it.localizedMessage}") }
                        },
                        modifier = Modifier.weight(1f).testTag("download_env_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(".env Template")
                    }
                }

                OutlinedButton(
                    onClick = {
                        ExportAndShareUtil.shareTextOrFile(
                            context = context,
                            fileName = "PayVault_SelfHost_Guide.md",
                            subject = "PayVault Self-Hosting & Security Bundle",
                            content = SelfHostDocsContent.fullDownloadBundle(),
                            mimeType = "text/markdown"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("share_selfhost_button")
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Self-Hosting Bundle")
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = SelfHostDocsContent.envExampleTemplate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // Security Checklist Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Enforced Security Checklist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                SelfHostDocsContent.securityChecklist.forEach { item ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp).padding(top = 2.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(item, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Immutable Audit Logs Header + Export
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Immutable Audit Logs", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Append-only log (edits/deletes blocked in Firestore Rules)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = {
                    val csv = ExportAndShareUtil.buildAuditCsv(auditLogs)
                    ExportAndShareUtil.saveToDownloads(context, "PayVault_AuditLogs.csv", "text/csv", csv)
                        .onSuccess { onNotify(it) }
                        .onFailure { onNotify("Export failed: ${it.localizedMessage}") }
                },
                modifier = Modifier.testTag("export_audit_csv_button")
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("CSV")
            }
        }

        if (auditLogs.isEmpty()) {
            EmptyStateCard("No audit logs yet", "Every login, kill-switch toggle, wallet change, and transaction is recorded here.")
        } else {
            auditLogs.take(40).forEach { log ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(log.action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            StatusPill(log.severity)
                        }
                        Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "${log.actorEmail} • IP ${log.ipLabel} • ${formatTimestamp(log.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
