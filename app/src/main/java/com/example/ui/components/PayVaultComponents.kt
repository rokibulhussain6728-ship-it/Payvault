package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.PaymentTransaction
import com.example.data.model.SecurityConfig
import com.example.data.model.TxnStatus
import com.example.data.model.formatPaise
import com.example.data.model.formatTimestamp
import com.example.util.ExportAndShareUtil

@Composable
fun SecurityStatusBanners(config: SecurityConfig) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (config.killSwitchActive) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Kill Switch Active",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.kill_switch_banner),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
        if (config.apiGatewayPaused && !config.killSwitchActive) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.PauseCircle,
                        contentDescription = "Gateway Paused",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.gateway_paused_banner),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
        if (config.ownerOnlyMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.owner_only_banner),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
fun StatusPill(statusText: String) {
    val (bg, fg) = when (statusText) {
        "SUCCESS", "APPROVED", "INFO" ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "PENDING", "WARNING" ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        "FAILED", "REJECTED", "CRITICAL", "LOCKED" ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "REFUNDED" ->
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f) to MaterialTheme.colorScheme.tertiary
        else ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun TransactionReceiptDialog(
    txn: PaymentTransaction,
    isSuperAdmin: Boolean,
    onDismiss: () -> Unit,
    onDownloadSuccess: (String) -> Unit,
    onRefund: (String, String) -> Unit,
) {
    BackHandler { onDismiss() }
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Payment Receipt", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatPaise(txn.amountPaise),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusPill(txn.status)
                }

                HorizontalDivider()

                ReceiptLine("Transaction ID", txn.id)
                ReceiptLine("Service", txn.parsedCategory.label)
                ReceiptLine("Operator / Biller", txn.operatorName)
                if (txn.circleOrBoard.isNotBlank()) ReceiptLine("Circle / Board", txn.circleOrBoard)
                ReceiptLine("Consumer / Number", txn.consumerNumber)
                if (txn.consumerName.isNotBlank()) ReceiptLine("Consumer Name", txn.consumerName)
                if (!txn.billDueDate.isNullOrBlank()) ReceiptLine("Bill Due Date", txn.billDueDate)
                ReceiptLine("Convenience Fee", formatPaise(txn.feePaise))
                ReceiptLine("Net Debited", formatPaise(txn.netDebitPaise))
                ReceiptLine("Commission", formatPaise(txn.commissionPaise))
                if (txn.operatorRefId.isNotBlank()) ReceiptLine("Operator Ref", txn.operatorRefId)
                if (txn.bbpsRefId.isNotBlank()) ReceiptLine("BBPS Ref", txn.bbpsRefId)
                ReceiptLine("Idempotency Key", txn.idempotencyKey)
                ReceiptLine("Gateway Mode", txn.parsedGatewayMode.label)
                ReceiptLine("Timestamp", formatTimestamp(txn.createdAt))
                if (!txn.failureReason.isNullOrBlank()) {
                    Text(
                        text = "Note: ${txn.failureReason}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val text = ExportAndShareUtil.formatReceiptText(txn)
                            ExportAndShareUtil.saveToDownloads(
                                context = context,
                                fileName = "PayVault_Receipt_${txn.id}.txt",
                                mimeType = "text/plain",
                                content = text
                            ).onSuccess { onDownloadSuccess(it) }
                                .onFailure { onDownloadSuccess("Download error: ${it.localizedMessage}") }
                        },
                        modifier = Modifier.weight(1f).testTag("receipt_download_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Download")
                    }
                    Button(
                        onClick = {
                            val text = ExportAndShareUtil.formatReceiptText(txn)
                            ExportAndShareUtil.shareTextOrFile(
                                context = context,
                                fileName = "PayVault_Receipt_${txn.id}.txt",
                                subject = "PayVault Receipt ${txn.id}",
                                content = text
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("receipt_share_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Share")
                    }
                }

                if (isSuperAdmin && txn.parsedStatus == TxnStatus.FAILED) {
                    OutlinedButton(
                        onClick = {
                            onRefund(txn.id, "Owner manual refund for failed transaction")
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth().testTag("receipt_refund_button")
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Issue Atomic Refund to Wallet")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun ReceiptLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
fun EmptyStateCard(title: String, subtitle: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
