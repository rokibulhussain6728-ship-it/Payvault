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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLog
import com.example.data.model.CommissionRule
import com.example.data.model.GatewayMode
import com.example.data.model.OwnerVaultSecrets
import com.example.data.model.PaymentTransaction
import com.example.data.model.SecurityConfig
import com.example.data.model.ServiceCategory
import com.example.data.model.TopupRequest
import com.example.data.model.TopupStatus
import com.example.data.model.TxnStatus
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.formatPaise
import com.example.security.CryptoAnd2FA
import com.example.security.DeviceSecurityHelper
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import kotlinx.coroutines.delay

@Composable
fun OwnerCommandScreen(
    ownerUid: String,
    ownerEmail: String,
    securityConfig: SecurityConfig,
    ownerSecrets: OwnerVaultSecrets?,
    topupRequests: List<TopupRequest>,
    transactions: List<PaymentTransaction>,
    allUsers: List<UserProfile>,
    commissionRules: List<CommissionRule>,
    auditLogs: List<AuditLog>,
    isBusy: Boolean,
    onToggleKillSwitch: (Boolean) -> Unit,
    onUpdateSecurity: (
        apiGatewayPaused: Boolean,
        ownerOnlyMode: Boolean,
        requireTwoFactor: Boolean,
        highValueThresholdPaise: Long,
        rateLimitPerMinute: Long,
        ipWhitelist: List<String>,
        gatewayMode: GatewayMode,
        summary: String,
    ) -> Unit,
    onSavePin: (String) -> Unit,
    onRotateTotp: () -> Unit,
    onSaveLiveGateway: (String, String, String) -> Unit,
    onApproveTopup: (TopupRequest, Boolean, String) -> Unit,
    onAdjustWallet: (String, Long, Boolean, String) -> Unit,
    onIssueRefund: (String, String) -> Unit,
    onUpdateOperatorRbac: (String, UserRole, Boolean, Boolean, Boolean) -> Unit,
    onUpdateCommission: (ServiceCategory, Double, Long, Boolean) -> Unit,
    onNotify: (String) -> Unit,
) {
    var subTab by remember { mutableIntStateOf(0) } // 0=Controls, 1=Approvals, 2=RBAC & Rates, 3=Audit & Docs

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Owner Command Center", style = MaterialTheme.typography.headlineSmall)
                    Text("Super Admin: $ownerEmail", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Sub-tab switcher
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Kill Switch & 2FA", "Wallet Approvals", "RBAC & Rates", "Audit & Self-Host").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = subTab == idx,
                        onClick = { subTab = idx },
                        label = { Text(label) },
                        modifier = Modifier.testTag("owner_subtab_$idx")
                    )
                }
            }
        }

        when (subTab) {
            0 -> item {
                OwnerControlsTab(
                    securityConfig = securityConfig,
                    ownerSecrets = ownerSecrets,
                    isBusy = isBusy,
                    onToggleKillSwitch = onToggleKillSwitch,
                    onUpdateSecurity = onUpdateSecurity,
                    onSavePin = onSavePin,
                    onRotateTotp = onRotateTotp,
                    onSaveLiveGateway = onSaveLiveGateway,
                    onNotify = onNotify
                )
            }

            1 -> item {
                OwnerApprovalsTab(
                    ownerUid = ownerUid,
                    topupRequests = topupRequests,
                    transactions = transactions,
                    allUsers = allUsers,
                    isBusy = isBusy,
                    onApproveTopup = onApproveTopup,
                    onAdjustWallet = onAdjustWallet,
                    onIssueRefund = onIssueRefund,
                    onNotify = onNotify
                )
            }

            2 -> item {
                OwnerRbacAndRatesTab(
                    ownerUid = ownerUid,
                    allUsers = allUsers,
                    commissionRules = commissionRules,
                    isBusy = isBusy,
                    onUpdateOperatorRbac = onUpdateOperatorRbac,
                    onUpdateCommission = onUpdateCommission
                )
            }

            else -> item {
                OwnerAuditAndDocsContent(
                    auditLogs = auditLogs,
                    onNotify = onNotify
                )
            }
        }
    }
}

@Composable
private fun OwnerControlsTab(
    securityConfig: SecurityConfig,
    ownerSecrets: OwnerVaultSecrets?,
    isBusy: Boolean,
    onToggleKillSwitch: (Boolean) -> Unit,
    onUpdateSecurity: (Boolean, Boolean, Boolean, Long, Long, List<String>, GatewayMode, String) -> Unit,
    onSavePin: (String) -> Unit,
    onRotateTotp: () -> Unit,
    onSaveLiveGateway: (String, String, String) -> Unit,
    onNotify: (String) -> Unit,
) {
    val currentIp = remember { DeviceSecurityHelper.getLocalIpAddress() }
    var ipInput by remember { mutableStateOf("") }
    var thresholdRupees by remember(securityConfig.highValueThresholdPaise) {
        mutableStateOf((securityConfig.highValueThresholdPaise / 100L).toString())
    }
    var rateLimitInput by remember(securityConfig.rateLimitPerMinute) {
        mutableStateOf(securityConfig.rateLimitPerMinute.toString())
    }
    var newPin by remember { mutableStateOf("") }
    var providerName by remember(ownerSecrets?.gatewayProviderName) {
        mutableStateOf(ownerSecrets?.gatewayProviderName ?: "Bharat Connect (BBPS) + Operator Hub")
    }
    var liveUrl by remember(ownerSecrets?.liveGatewayUrl) {
        mutableStateOf(ownerSecrets?.liveGatewayUrl ?: "")
    }
    var webhookUrl by remember(ownerSecrets?.webhookCallbackUrl) {
        mutableStateOf(ownerSecrets?.webhookCallbackUrl ?: "")
    }

    var liveTotp by remember { mutableStateOf("------") }
    LaunchedEffect(ownerSecrets?.totpBase32) {
        val secret = ownerSecrets?.totpBase32.orEmpty()
        if (secret.isNotBlank()) {
            while (true) {
                liveTotp = CryptoAnd2FA.generateTotpCode(secret)
                delay(1000L)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Emergency Kill Switch Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (securityConfig.killSwitchActive) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.surface
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            Icons.Filled.PowerSettingsNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Emergency Kill Switch", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Immediately freeze all transactions & pause API gateway",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = securityConfig.killSwitchActive,
                        onCheckedChange = { onToggleKillSwitch(it) },
                        enabled = !isBusy,
                        modifier = Modifier.testTag("kill_switch_toggle")
                    )
                }

                HorizontalDivider()

                ToggleRow(
                    title = "Pause API Gateway Calls",
                    subtitle = "Halt outbound Recharge/BBPS requests without locking wallet viewing",
                    checked = securityConfig.apiGatewayPaused,
                    onCheckedChange = {
                        onUpdateSecurity(
                            it,
                            securityConfig.ownerOnlyMode,
                            securityConfig.requireTwoFactor,
                            securityConfig.highValueThresholdPaise,
                            securityConfig.rateLimitPerMinute,
                            securityConfig.ipWhitelist,
                            securityConfig.parsedGatewayMode,
                            if (it) "API Gateway PAUSED by Owner" else "API Gateway RESUMED by Owner"
                        )
                    }
                )
                ToggleRow(
                    title = "Owner-Only Transaction Mode",
                    subtitle = "Block all staff/agent transactions; only Super Admin can pay",
                    checked = securityConfig.ownerOnlyMode,
                    onCheckedChange = {
                        onUpdateSecurity(
                            securityConfig.apiGatewayPaused,
                            it,
                            securityConfig.requireTwoFactor,
                            securityConfig.highValueThresholdPaise,
                            securityConfig.rateLimitPerMinute,
                            securityConfig.ipWhitelist,
                            securityConfig.parsedGatewayMode,
                            if (it) "Owner-Only Mode ENABLED" else "Owner-Only Mode DISABLED (Approved agents permitted)"
                        )
                    }
                )
                ToggleRow(
                    title = "Mandatory 2FA on High-Value Actions",
                    subtitle = "Require PIN / Biometric / TOTP above threshold",
                    checked = securityConfig.requireTwoFactor,
                    onCheckedChange = {
                        onUpdateSecurity(
                            securityConfig.apiGatewayPaused,
                            securityConfig.ownerOnlyMode,
                            it,
                            securityConfig.highValueThresholdPaise,
                            securityConfig.rateLimitPerMinute,
                            securityConfig.ipWhitelist,
                            securityConfig.parsedGatewayMode,
                            "High-value 2FA ${if (it) "ENABLED" else "DISABLED"}"
                        )
                    }
                )
            }
        }

        // Security Vault (PIN + 2FA TOTP)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("2FA TOTP & Master PIN Vault", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                if (ownerSecrets != null && ownerSecrets.totpBase32.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Live 6-Digit TOTP Code: $liveTotp", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text("Base32 Secret: ${ownerSecrets.totpBase32}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                OutlinedButton(
                    onClick = onRotateTotp,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().testTag("rotate_totp_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Rotate 2FA TOTP Secret")
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New PIN (4-8 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newPin.length in 4..8) {
                                onSavePin(newPin)
                                newPin = ""
                            } else onNotify("PIN must be 4-8 digits.")
                        },
                        enabled = !isBusy
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save PIN")
                    }
                }
            }
        }

        // IP Whitelist & Rate Limits
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("IP Whitelist, Thresholds & Rate Limits", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Current Device IP: $currentIp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = thresholdRupees,
                        onValueChange = { if (it.all(Char::isDigit)) thresholdRupees = it },
                        label = { Text("2FA Threshold (INR)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rateLimitInput,
                        onValueChange = { if (it.all(Char::isDigit)) rateLimitInput = it },
                        label = { Text("Req / Min") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = ipInput,
                        onValueChange = { ipInput = it.take(40) },
                        label = { Text("Add IP or CIDR (e.g. $currentIp)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val clean = ipInput.trim()
                            if (clean.isNotEmpty()) {
                                val nextList = (securityConfig.ipWhitelist + clean).distinct()
                                onUpdateSecurity(
                                    securityConfig.apiGatewayPaused,
                                    securityConfig.ownerOnlyMode,
                                    securityConfig.requireTwoFactor,
                                    securityConfig.highValueThresholdPaise,
                                    securityConfig.rateLimitPerMinute,
                                    nextList,
                                    securityConfig.parsedGatewayMode,
                                    "Added $clean to IP Whitelist"
                                )
                                ipInput = ""
                            }
                        }
                    ) { Text("Add") }
                }

                if (securityConfig.ipWhitelist.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        securityConfig.ipWhitelist.forEach { ip ->
                            FilterChip(
                                selected = true,
                                onClick = {
                                    val nextList = securityConfig.ipWhitelist.filterNot { it == ip }
                                    onUpdateSecurity(
                                        securityConfig.apiGatewayPaused,
                                        securityConfig.ownerOnlyMode,
                                        securityConfig.requireTwoFactor,
                                        securityConfig.highValueThresholdPaise,
                                        securityConfig.rateLimitPerMinute,
                                        nextList,
                                        securityConfig.parsedGatewayMode,
                                        "Removed $ip from IP Whitelist"
                                    )
                                },
                                label = { Text("$ip ✕") }
                            )
                        }
                    }
                } else {
                    Text("Whitelist empty — all authenticated IPs permitted.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Button(
                    onClick = {
                        val thr = (thresholdRupees.toLongOrNull() ?: 2000L).coerceAtLeast(1L) * 100L
                        val rate = (rateLimitInput.toLongOrNull() ?: 12L).coerceIn(1L, 600L)
                        onUpdateSecurity(
                            securityConfig.apiGatewayPaused,
                            securityConfig.ownerOnlyMode,
                            securityConfig.requireTwoFactor,
                            thr,
                            rate,
                            securityConfig.ipWhitelist,
                            securityConfig.parsedGatewayMode,
                            "Updated 2FA threshold to Rs ${thr / 100} and rate limit to $rate/min"
                        )
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Limits & Thresholds") }
            }
        }

        // Modular API Gateway Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Modular Recharge / BBPS API Gateway", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GatewayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = securityConfig.parsedGatewayMode == mode,
                            onClick = {
                                onUpdateSecurity(
                                    securityConfig.apiGatewayPaused,
                                    securityConfig.ownerOnlyMode,
                                    securityConfig.requireTwoFactor,
                                    securityConfig.highValueThresholdPaise,
                                    securityConfig.rateLimitPerMinute,
                                    securityConfig.ipWhitelist,
                                    mode,
                                    "Switched Gateway Mode to ${mode.label}"
                                )
                            },
                            label = { Text(mode.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = providerName,
                    onValueChange = { providerName = it },
                    label = { Text("Gateway Adapter Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = liveUrl,
                    onValueChange = { liveUrl = it },
                    label = { Text("Self-Hosted HTTPS Backend Base URL") },
                    placeholder = { Text("https://api.yourdomain.com/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = { webhookUrl = it },
                    label = { Text("Webhook Callback URL (HTTPS)") },
                    placeholder = { Text("https://api.yourdomain.com/v1/webhooks/provider") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onSaveLiveGateway(providerName, liveUrl, webhookUrl) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save HTTPS Gateway Endpoints") }
            }
        }
    }
}

@Composable
private fun OwnerApprovalsTab(
    ownerUid: String,
    topupRequests: List<TopupRequest>,
    transactions: List<PaymentTransaction>,
    allUsers: List<UserProfile>,
    isBusy: Boolean,
    onApproveTopup: (TopupRequest, Boolean, String) -> Unit,
    onAdjustWallet: (String, Long, Boolean, String) -> Unit,
    onIssueRefund: (String, String) -> Unit,
    onNotify: (String) -> Unit,
) {
    val pendingTopups = topupRequests.filter { it.parsedStatus == TopupStatus.PENDING }
    val failedTxns = transactions.filter { it.parsedStatus == TxnStatus.FAILED || it.parsedStatus == TxnStatus.PENDING }

    var adjustTargetUid by remember(ownerUid) { mutableStateOf(ownerUid) }
    var adjustRupees by remember { mutableStateOf("500") }
    var adjustIsCredit by remember { mutableStateOf(true) }
    var adjustReason by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Pending Wallet Load Requests (${pendingTopups.size})", style = MaterialTheme.typography.titleLarge)
        if (pendingTopups.isEmpty()) {
            EmptyStateCard("No pending wallet loads", "Operator top-up requests will appear here for Owner approval.")
        } else {
            pendingTopups.forEach { req ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(req.userEmail, style = MaterialTheme.typography.titleMedium)
                            Text(formatPaise(req.amountPaise), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        }
                        Text("Mode: ${req.paymentMode} • UTR: ${req.utrReference}", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onApproveTopup(req, true, "Verified by Owner") },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).testTag("approve_topup_${req.id}")
                            ) { Text("Approve & Credit") }
                            OutlinedButton(
                                onClick = { onApproveTopup(req, false, "UTR mismatch") },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) { Text("Reject") }
                        }
                    }
                }
            }
        }

        // Manual Wallet Adjustment Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Manual Owner Wallet Adjustment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (allUsers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        allUsers.forEach { u ->
                            FilterChip(
                                selected = adjustTargetUid == u.userId,
                                onClick = { adjustTargetUid = u.userId },
                                label = { Text(u.displayName.take(16)) }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = adjustIsCredit, onClick = { adjustIsCredit = true }, label = { Text("Credit (+)") })
                    FilterChip(selected = !adjustIsCredit, onClick = { adjustIsCredit = false }, label = { Text("Debit (-)") })
                }
                OutlinedTextField(
                    value = adjustRupees,
                    onValueChange = { if (it.all(Char::isDigit)) adjustRupees = it },
                    label = { Text("Amount (INR)") },
                    prefix = { Text("₹ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = adjustReason,
                    onValueChange = { adjustReason = it },
                    label = { Text("Mandatory Audit Reason") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val amt = (adjustRupees.toLongOrNull() ?: 0L) * 100L
                        if (amt <= 0L || adjustReason.trim().length < 3) {
                            onNotify("Enter valid amount and 3+ character audit reason.")
                        } else {
                            onAdjustWallet(adjustTargetUid, amt, adjustIsCredit, adjustReason.trim())
                            adjustReason = ""
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().testTag("manual_adjust_button")
                ) { Text("Execute Atomic Adjustment") }
            }
        }

        // Refund Queue
        Text("Failed / Pending Transactions for Refund (${failedTxns.size})", style = MaterialTheme.typography.titleLarge)
        if (failedTxns.isEmpty()) {
            EmptyStateCard("All transactions settled", "Any failed or pending operator transactions appear here for one-tap atomic refund.")
        } else {
            failedTxns.forEach { txn ->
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
                            Text("${txn.operatorName} • ${txn.consumerNumber}", style = MaterialTheme.typography.titleMedium)
                            Text("${formatPaise(txn.netDebitPaise)} • ${txn.status}", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { onIssueRefund(txn.id, "Owner atomic refund") },
                            enabled = !isBusy
                        ) {
                            Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Refund")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OwnerRbacAndRatesTab(
    ownerUid: String,
    allUsers: List<UserProfile>,
    commissionRules: List<CommissionRule>,
    isBusy: Boolean,
    onUpdateOperatorRbac: (String, UserRole, Boolean, Boolean, Boolean) -> Unit,
    onUpdateCommission: (ServiceCategory, Double, Long, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("RBAC Users & Device Sessions (${allUsers.size})", style = MaterialTheme.typography.titleLarge)
        allUsers.forEach { u ->
            val isSelfOwner = u.userId == ownerUid
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill(if (u.accountLocked) "LOCKED" else u.role)
                    }
                    Text(
                        text = "Device: ${u.boundDeviceName} [${u.boundDeviceId}] • IP: ${u.lastIpLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isSelfOwner) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateOperatorRbac(u.userId, UserRole.STAFF, !u.canTransact, u.accountLocked, false)
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (u.canTransact) "Revoke Transact" else "Approve Staff") }
                            OutlinedButton(
                                onClick = {
                                    onUpdateOperatorRbac(u.userId, u.parsedRole, u.canTransact, !u.accountLocked, !u.accountLocked)
                                },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f)
                            ) { Text(if (u.accountLocked) "Unlock" else "Lock + Freeze") }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Commission & Fee Rules", style = MaterialTheme.typography.titleLarge)
        ServiceCategory.entries.forEach { cat ->
            val rule = commissionRules.firstOrNull { it.serviceCategory == cat.name }
                ?: CommissionRule(serviceCategory = cat.name)
            var pctText by remember(rule.commissionPercent) { mutableStateOf(rule.commissionPercent.toString()) }
            var feeRupeesText by remember(rule.flatFeePaise) { mutableStateOf((rule.flatFeePaise / 100L).toString()) }
            var active by remember(rule.active) { mutableStateOf(rule.active) }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(cat.label, style = MaterialTheme.typography.titleMedium)
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = pctText,
                            onValueChange = { pctText = it },
                            label = { Text("Comm %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = feeRupeesText,
                            onValueChange = { if (it.all(Char::isDigit)) feeRupeesText = it },
                            label = { Text("Flat Fee ₹") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val pct = (pctText.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 15.0)
                                val fee = (feeRupeesText.toLongOrNull() ?: 0L).coerceAtLeast(0L) * 100L
                                onUpdateCommission(cat, pct, fee, active)
                            },
                            enabled = !isBusy
                        ) { Text("Save") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
