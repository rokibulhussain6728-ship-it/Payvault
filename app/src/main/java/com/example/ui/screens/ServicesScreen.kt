package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.data.gateway.TelecomCatalog
import com.example.data.model.BbpsBillDetails
import com.example.data.model.CommissionRule
import com.example.data.model.OperatorDetection
import com.example.data.model.OwnerVaultSecrets
import com.example.data.model.RechargePlan
import com.example.data.model.SecurityConfig
import com.example.data.model.ServiceCategory
import com.example.data.model.UserProfile
import com.example.data.model.Wallet
import com.example.data.model.formatPaise
import com.example.ui.components.SecurityStatusBanners

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    selectedCategory: ServiceCategory,
    onCategoryChange: (ServiceCategory) -> Unit,
    wallet: Wallet,
    securityConfig: SecurityConfig,
    ownerSecrets: OwnerVaultSecrets?,
    commissionRules: List<CommissionRule>,
    userProfile: UserProfile?,
    detectedOperator: OperatorDetection?,
    fetchedBill: BbpsBillDetails?,
    isBusy: Boolean,
    isSuperAdmin: Boolean,
    onMobileNumberChanged: (String) -> Unit,
    getPlans: (ServiceCategory, String) -> List<RechargePlan>,
    onFetchBbpsBill: (ServiceCategory, String, String) -> Unit,
    onClearFetchedBill: () -> Unit,
    onExecutePayment: (
        category: ServiceCategory,
        operatorName: String,
        circleOrBoard: String,
        consumerNumber: String,
        consumerName: String,
        amountPaise: Long,
        bbpsFetchRefId: String?,
        billDueDate: String?,
        rule: CommissionRule?,
    ) -> Unit,
) {
    val context = LocalContext.current
    var consumerNumber by remember(selectedCategory) { mutableStateOf("") }
    var selectedOperator by remember(selectedCategory) {
        mutableStateOf(
            when (selectedCategory) {
                ServiceCategory.MOBILE_PREPAID, ServiceCategory.MOBILE_POSTPAID -> TelecomCatalog.mobileOperators.first()
                ServiceCategory.DTH -> TelecomCatalog.dthOperators.first()
                ServiceCategory.FASTAG -> TelecomCatalog.fastagIssuers.first()
                ServiceCategory.ELECTRICITY_BBPS -> TelecomCatalog.electricityBillers.first().first
                ServiceCategory.UTILITY_BILL -> TelecomCatalog.utilityBillers.first().first
            }
        )
    }
    var selectedCircle by remember(selectedCategory) {
        mutableStateOf(TelecomCatalog.telecomCircles.first())
    }
    var amountRupeesInput by remember(selectedCategory) { mutableStateOf("") }
    var planTagFilter by remember { mutableStateOf("All") }
    var opMenuExpanded by remember { mutableStateOf(false) }
    var circleMenuExpanded by remember { mutableStateOf(false) }

    val isBbpsCategory = selectedCategory == ServiceCategory.ELECTRICITY_BBPS ||
        selectedCategory == ServiceCategory.UTILITY_BILL
    val isMobileCategory = selectedCategory == ServiceCategory.MOBILE_PREPAID ||
        selectedCategory == ServiceCategory.MOBILE_POSTPAID

    LaunchedEffect(detectedOperator) {
        if (isMobileCategory && detectedOperator != null) {
            selectedOperator = detectedOperator.operatorName
            selectedCircle = detectedOperator.circle
        }
    }

    LaunchedEffect(fetchedBill) {
        if (fetchedBill != null) {
            amountRupeesInput = (fetchedBill.dueAmountPaise / 100L).toString()
        }
    }

    val activeRule = commissionRules.firstOrNull { it.serviceCategory == selectedCategory.name }
    val amountPaise = ((amountRupeesInput.toDoubleOrNull() ?: 0.0) * 100.0).toLong().coerceAtLeast(0L)
    val feePaise = activeRule?.flatFeePaise ?: 0L
    val commissionPaise = if (activeRule != null) {
        ((amountPaise * activeRule.commissionPercent) / 100.0).toLong()
    } else 0L
    val netDebitPaise = amountPaise + feePaise

    val operatorOptions = when (selectedCategory) {
        ServiceCategory.MOBILE_PREPAID, ServiceCategory.MOBILE_POSTPAID -> TelecomCatalog.mobileOperators
        ServiceCategory.DTH -> TelecomCatalog.dthOperators
        ServiceCategory.FASTAG -> TelecomCatalog.fastagIssuers
        ServiceCategory.ELECTRICITY_BBPS -> TelecomCatalog.electricityBillers.map { it.first }
        ServiceCategory.UTILITY_BILL -> TelecomCatalog.utilityBillers.map { it.first }
    }

    val plans = remember(selectedCategory, selectedOperator, planTagFilter) {
        val all = getPlans(selectedCategory, selectedOperator)
        if (planTagFilter == "All") all else all.filter { it.categoryTag == planTagFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { SecurityStatusBanners(securityConfig) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pay & Recharge Terminal", style = MaterialTheme.typography.headlineSmall)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Bal: ${formatPaise(wallet.balancePaise)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Category selector chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ServiceCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = cat == selectedCategory,
                        onClick = {
                            onClearFetchedBill()
                            onCategoryChange(cat)
                        },
                        label = { Text(cat.shortLabel) },
                        modifier = Modifier.testTag("cat_chip_${cat.name.lowercase()}")
                    )
                }
            }
        }

        // Main input card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val numberLabel = when (selectedCategory) {
                        ServiceCategory.MOBILE_PREPAID, ServiceCategory.MOBILE_POSTPAID -> "10-Digit Mobile Number"
                        ServiceCategory.DTH -> "DTH Subscriber / VC Number"
                        ServiceCategory.FASTAG -> "Vehicle Registration Number (e.g. MH12AB1234)"
                        ServiceCategory.ELECTRICITY_BBPS -> "Consumer / CA Number (BBPS)"
                        ServiceCategory.UTILITY_BILL -> "Customer / BP Number (BBPS)"
                    }

                    OutlinedTextField(
                        value = consumerNumber,
                        onValueChange = { input ->
                            val clean = if (isMobileCategory) input.filter(Char::isDigit).take(10) else input.take(24)
                            consumerNumber = clean
                            if (isMobileCategory) onMobileNumberChanged(clean)
                            if (fetchedBill != null) onClearFetchedBill()
                        },
                        label = { Text(numberLabel) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (isMobileCategory) KeyboardType.Phone else KeyboardType.Text
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("consumer_number_input")
                    )

                    if (isMobileCategory && detectedOperator != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${detectedOperator.operatorName} • ${detectedOperator.circle} (${detectedOperator.confidenceLabel})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    // Operator / Biller dropdown
                    ExposedDropdownMenuBox(
                        expanded = opMenuExpanded,
                        onExpandedChange = { opMenuExpanded = !opMenuExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedOperator,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(if (isBbpsCategory) "Bharat Connect (BBPS) Biller" else "Operator / Provider") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = opMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = opMenuExpanded,
                            onDismissRequest = { opMenuExpanded = false }
                        ) {
                            operatorOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        selectedOperator = option
                                        opMenuExpanded = false
                                        onClearFetchedBill()
                                    }
                                )
                            }
                        }
                    }

                    if (isMobileCategory) {
                        ExposedDropdownMenuBox(
                            expanded = circleMenuExpanded,
                            onExpandedChange = { circleMenuExpanded = !circleMenuExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedCircle,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Telecom Circle") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = circleMenuExpanded) },
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                            )
                            ExposedDropdownMenu(
                                expanded = circleMenuExpanded,
                                onDismissRequest = { circleMenuExpanded = false }
                            ) {
                                TelecomCatalog.telecomCircles.forEach { circle ->
                                    DropdownMenuItem(
                                        text = { Text(circle) },
                                        onClick = {
                                            selectedCircle = circle
                                            circleMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (isBbpsCategory) {
                        Button(
                            onClick = { onFetchBbpsBill(selectedCategory, selectedOperator, consumerNumber) },
                            enabled = !isBusy && consumerNumber.trim().length >= 5,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fetch_bbps_bill_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Fetch Bill Details (Bharat Connect BBPS)")
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = amountRupeesInput,
                            onValueChange = { input ->
                                if (input.all { it.isDigit() } && input.length <= 6) {
                                    amountRupeesInput = input
                                }
                            },
                            label = { Text("Amount (INR)") },
                            prefix = { Text("₹ ") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("recharge_amount_input")
                        )
                    }
                }
            }
        }

        // Fetched BBPS Bill Summary
        if (isBbpsCategory && fetchedBill != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("bbps_bill_summary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Verified BBPS Bill Summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        HorizontalDivider()
                        BillRow("Consumer Name", fetchedBill.consumerName)
                        BillRow("Bill Number", fetchedBill.billNumber)
                        BillRow("Bill Date", fetchedBill.billDate)
                        BillRow("Due Date", fetchedBill.dueDate)
                        BillRow("BBPS Fetch Ref", fetchedBill.bbpsFetchRefId)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Due Amount", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = formatPaise(fetchedBill.dueAmountPaise),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }

        // Breakdown & Pay CTA
        if (amountPaise > 0L && (!isBbpsCategory || fetchedBill != null)) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BillRow("Service Amount", formatPaise(amountPaise))
                        BillRow("Convenience Fee", formatPaise(feePaise))
                        BillRow("Net Wallet Debit", formatPaise(netDebitPaise))
                        BillRow("Owner/Agent Commission", formatPaise(commissionPaise))
                        if (isSuperAdmin && securityConfig.requireTwoFactor && amountPaise >= securityConfig.highValueThresholdPaise) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "High-Value Payment: 2FA / Biometric check will be prompted",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = {
                                onExecutePayment(
                                    selectedCategory,
                                    selectedOperator,
                                    if (isMobileCategory) selectedCircle else (fetchedBill?.billerId ?: selectedCategory.shortLabel),
                                    consumerNumber,
                                    fetchedBill?.consumerName ?: "",
                                    amountPaise,
                                    fetchedBill?.bbpsFetchRefId,
                                    fetchedBill?.dueDate,
                                    activeRule
                                )
                            },
                            enabled = !isBusy && !securityConfig.killSwitchActive && !securityConfig.apiGatewayPaused && consumerNumber.trim().length >= 3,
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("execute_payment_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Filled.Bolt, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Pay ${formatPaise(netDebitPaise)} Atomically")
                            }
                        }
                    }
                }
            }
        }

        // Live Plans Section for Non-BBPS
        if (!isBbpsCategory && plans.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Live $selectedOperator Plans",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("All", "Popular", "Data", "Unlimited", "Annual").forEach { tag ->
                            FilterChip(
                                selected = planTagFilter == tag,
                                onClick = { planTagFilter = tag },
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }

            items(plans, key = { it.id }) { plan ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            amountRupeesInput = (plan.amountPaise / 100L).toString()
                        }
                        .testTag("plan_card_${plan.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = formatPaise(plan.amountPaise),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = "${plan.validity} • ${plan.dataBenefit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = plan.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Sandbox testing tip
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tip: Tip for testing refunds in Owner Sandbox — numbers ending in 0000 simulate an upstream failure so you can test atomic wallet refunds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun BillRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}
