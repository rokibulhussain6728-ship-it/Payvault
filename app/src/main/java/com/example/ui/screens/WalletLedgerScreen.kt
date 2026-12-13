package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCard
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.TopupRequest
import com.example.data.model.TxnStatus
import com.example.data.model.Wallet
import com.example.data.model.formatPaise
import com.example.data.model.formatTimestamp
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.util.ExportAndShareUtil

@Composable
fun WalletLedgerScreen(
    wallet: Wallet,
    transactions: List<PaymentTransaction>,
    ledgerEntries: List<LedgerEntry>,
    topupRequests: List<TopupRequest>,
    isBusy: Boolean,
    onSubmitTopup: (Long, String, PaymentMode) -> Unit,
    onOpenReceipt: (PaymentTransaction) -> Unit,
    onNotify: (String) -> Unit,
) {
    val context = LocalContext.current
    var activeSubTab by remember { mutableIntStateOf(0) } // 0 = Txns, 1 = Ledger, 2 = Top-Ups
    var statusFilter by remember { mutableStateOf<TxnStatus?>(null) }
    var showTopupForm by remember { mutableStateOf(false) }
    var topupRupees by remember { mutableStateOf("1000") }
    var utrRef by remember { mutableStateOf("") }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }

    val filteredTxns = remember(transactions, statusFilter) {
        if (statusFilter == null) transactions else transactions.filter { it.parsedStatus == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Wallet Summary Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Available Wallet Balance", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = formatPaise(wallet.balancePaise),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (wallet.walletFrozen) {
                            StatusPill("LOCKED")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Total Credited", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatPaise(wallet.totalCreditedPaise), style = MaterialTheme.typography.titleMedium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Debited", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatPaise(wallet.totalDebitedPaise), style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showTopupForm = !showTopupForm },
                            modifier = Modifier.weight(1f).testTag("toggle_topup_form_button")
                        ) {
                            Icon(Icons.Filled.AddCard, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (showTopupForm) "Hide Load Form" else "Request Wallet Load")
                        }
                        OutlinedButton(
                            onClick = {
                                val csv = if (activeSubTab == 1) {
                                    ExportAndShareUtil.buildLedgerCsv(ledgerEntries)
                                } else {
                                    ExportAndShareUtil.buildTransactionsCsv(filteredTxns)
                                }
                                val name = if (activeSubTab == 1) "PayVault_Ledger.csv" else "PayVault_Transactions.csv"
                                ExportAndShareUtil.saveToDownloads(context, name, "text/csv", csv)
                                    .onSuccess { onNotify(it) }
                                    .onFailure { onNotify("Export failed: ${it.localizedMessage}") }
                            },
                            modifier = Modifier.testTag("download_statement_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = "Download CSV", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("CSV")
                        }
                        OutlinedButton(
                            onClick = {
                                val csv = if (activeSubTab == 1) {
                                    ExportAndShareUtil.buildLedgerCsv(ledgerEntries)
                                } else {
                                    ExportAndShareUtil.buildTransactionsCsv(filteredTxns)
                                }
                                val name = if (activeSubTab == 1) "PayVault_Ledger.csv" else "PayVault_Transactions.csv"
                                ExportAndShareUtil.shareTextOrFile(context, name, "PayVault Statement", csv, "text/csv")
                            },
                            modifier = Modifier.testTag("share_statement_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share CSV", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Top-up Request Form
        if (showTopupForm) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Submit Wallet Load for Owner Approval", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = topupRupees,
                            onValueChange = { if (it.all(Char::isDigit) && it.length <= 6) topupRupees = it },
                            label = { Text("Amount (INR)") },
                            prefix = { Text("₹ ") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("topup_amount_input")
                        )
                        OutlinedTextField(
                            value = utrRef,
                            onValueChange = { utrRef = it.take(40) },
                            label = { Text("Bank UTR / UPI Reference ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("topup_utr_input")
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(PaymentMode.UPI, PaymentMode.IMPS, PaymentMode.NEFT).forEach { m ->
                                FilterChip(
                                    selected = paymentMode == m,
                                    onClick = { paymentMode = m },
                                    label = { Text(m.name) }
                                )
                            }
                        }
                        Button(
                            onClick = {
                                val amt = (topupRupees.toLongOrNull() ?: 0L) * 100L
                                if (amt < 100L || utrRef.trim().length < 4) {
                                    onNotify("Enter valid amount and 4+ character UTR reference.")
                                } else {
                                    onSubmitTopup(amt, utrRef.trim(), paymentMode)
                                    utrRef = ""
                                    showTopupForm = false
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_topup_button")
                        ) {
                            Text("Submit Load Request")
                        }
                    }
                }
            }
        }

        // Sub-tabs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Transactions", "Atomic Ledger", "Load Requests").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = activeSubTab == idx,
                        onClick = { activeSubTab = idx },
                        label = { Text(label) },
                        modifier = Modifier.testTag("wallet_tab_$idx")
                    )
                }
            }
        }

        when (activeSubTab) {
            0 -> {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            label = { Text("All (${transactions.size})") }
                        )
                        TxnStatus.entries.forEach { st ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(st.label) }
                            )
                        }
                    }
                }
                if (filteredTxns.isEmpty()) {
                    item { EmptyStateCard("No matching transactions", "Transactions will appear here with real-time status updates.") }
                } else {
                    items(filteredTxns, key = { it.id }) { txn ->
                        TransactionRowCard(txn = txn, onClick = { onOpenReceipt(txn) })
                    }
                }
            }

            1 -> {
                if (ledgerEntries.isEmpty()) {
                    item { EmptyStateCard("No ledger entries", "Every atomic debit, top-up, commission, and refund writes an immutable ledger entry.") }
                } else {
                    items(ledgerEntries, key = { it.id }) { entry ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(entry.parsedType.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    val sign = if (entry.entryType == "DEBIT") "-" else "+"
                                    Text(
                                        text = "$sign${formatPaise(entry.amountPaise)}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (entry.entryType == "DEBIT") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(entry.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Bal: ${formatPaise(entry.openingBalancePaise)} -> ${formatPaise(entry.closingBalancePaise)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatTimestamp(entry.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                if (topupRequests.isEmpty()) {
                    item { EmptyStateCard("No top-up requests", "Submit a wallet load request above for Owner verification.") }
                } else {
                    items(topupRequests, key = { it.id }) { req ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${formatPaise(req.amountPaise)} • ${req.paymentMode}", style = MaterialTheme.typography.titleMedium)
                                    Text("UTR: ${req.utrReference}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(formatTimestamp(req.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(req.status)
                            }
                        }
                    }
                }
            }
        }
    }
}
