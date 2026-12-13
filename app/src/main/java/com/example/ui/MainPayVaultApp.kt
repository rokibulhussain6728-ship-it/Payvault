package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.model.BOOTSTRAPPED_OWNER_EMAIL
import com.example.data.model.PaymentTransaction
import com.example.data.model.SecurityConfig
import com.example.data.model.ServiceCategory
import com.example.data.model.Wallet
import com.example.data.repository.PayVaultRepository
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.HighValueTwoFactorDialog
import com.example.ui.auth.OwnerVaultLockScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.TransactionReceiptDialog
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.OwnerCommandScreen
import com.example.ui.screens.ServicesScreen
import com.example.ui.screens.WalletLedgerScreen
import com.example.ui.viewmodel.PayVaultViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private data class NavTab(val label: String, val icon: ImageVector, val tag: String)

@Composable
fun PayVaultAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val isSuperAdmin = user.email.equals(BOOTSTRAPPED_OWNER_EMAIL, ignoreCase = true) && user.isEmailVerified
        key(user.uid) {
            val viewModel: PayVaultViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(dbId)
                        PayVaultViewModel(
                            repository = PayVaultRepository(db),
                            currentUserId = user.uid,
                            isSuperAdmin = isSuperAdmin
                        )
                    }
                }
            )
            AuthenticatedPayVaultShell(
                userEmail = user.email ?: "operator@payvault.local",
                viewModel = viewModel,
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedPayVaultShell(
    userEmail: String,
    viewModel: PayVaultViewModel,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel.currentUserId) {
        viewModel.bootstrap(context)
    }

    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val ownerSecretsState by viewModel.ownerSecrets.collectAsStateWithLifecycle()
    val securityConfigState by viewModel.securityConfig.collectAsStateWithLifecycle()
    val userProfileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val walletState by viewModel.wallet.collectAsStateWithLifecycle()
    val rulesState by viewModel.commissionRules.collectAsStateWithLifecycle()
    val txnsState by viewModel.transactions.collectAsStateWithLifecycle()
    val ledgerState by viewModel.ledgerEntries.collectAsStateWithLifecycle()
    val topupsState by viewModel.topupRequests.collectAsStateWithLifecycle()
    val auditState by viewModel.auditLogs.collectAsStateWithLifecycle()
    val usersState by viewModel.allUsers.collectAsStateWithLifecycle()

    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMessage.collectAsStateWithLifecycle()
    val detectedOp by viewModel.detectedOperator.collectAsStateWithLifecycle()
    val fetchedBill by viewModel.fetchedBill.collectAsStateWithLifecycle()
    val latestReceipt by viewModel.latestReceipt.collectAsStateWithLifecycle()
    val highValueChallenge by viewModel.highValueChallenge.collectAsStateWithLifecycle()

    var selectedReceipt by remember { mutableStateOf<PaymentTransaction?>(null) }
    var activeTab by remember { mutableIntStateOf(0) }
    var selectedCategory by remember { mutableStateOf(ServiceCategory.MOBILE_PREPAID) }

    LaunchedEffect(latestReceipt) {
        if (latestReceipt != null) {
            selectedReceipt = latestReceipt
            viewModel.dismissReceipt()
        }
    }

    LaunchedEffect(statusMsg) {
        val msg = statusMsg
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val ownerSecrets = (ownerSecretsState as? UiState.Success)?.data
    val securityConfig = (securityConfigState as? UiState.Success)?.data ?: SecurityConfig()
    val userProfile = (userProfileState as? UiState.Success)?.data
    val wallet = (walletState as? UiState.Success)?.data ?: Wallet(userId = viewModel.currentUserId)
    val commissionRules = (rulesState as? UiState.Success)?.data ?: emptyList()
    val transactions = (txnsState as? UiState.Success)?.data ?: emptyList()
    val ledgerEntries = (ledgerState as? UiState.Success)?.data ?: emptyList()
    val topupRequests = (topupsState as? UiState.Success)?.data ?: emptyList()
    val auditLogs = (auditState as? UiState.Success)?.data ?: emptyList()
    val allUsers = (usersState as? UiState.Success)?.data ?: emptyList()

    if (viewModel.isSuperAdmin && !vaultUnlocked) {
        OwnerVaultLockScreen(
            ownerEmail = userEmail,
            secrets = ownerSecrets,
            isBusy = isBusy,
            onSetupPin = { viewModel.setupOwnerPin(it) },
            onUnlocked = { viewModel.unlockVault() },
            onSignOut = { signOutUser(credentialManager, scope, onSignedOut) }
        )
        return
    }

    val tabs = buildList {
        add(NavTab("Home", Icons.Filled.Dashboard, "nav_home"))
        add(NavTab("Pay & Bills", Icons.Filled.Bolt, "nav_services"))
        add(NavTab("Wallet", Icons.Filled.AccountBalanceWallet, "nav_wallet"))
        if (viewModel.isSuperAdmin) {
            add(NavTab("Owner", Icons.Filled.AdminPanelSettings, "nav_owner"))
        }
    }

    highValueChallenge?.let { challenge ->
        HighValueTwoFactorDialog(
            title = challenge.title,
            subtitle = challenge.subtitle,
            secrets = ownerSecrets,
            onDismiss = { viewModel.dismissHighValueChallenge() },
            onVerified = {
                viewModel.dismissHighValueChallenge()
                challenge.onAuthorized()
            }
        )
    }

    selectedReceipt?.let { txn ->
        TransactionReceiptDialog(
            txn = txn,
            isSuperAdmin = viewModel.isSuperAdmin,
            onDismiss = { selectedReceipt = null },
            onDownloadSuccess = { msg -> viewModel.showNotice(msg, "RECEIPT_EXPORTED", txn.id) },
            onRefund = { txnId, reason -> viewModel.issueRefund(txnId, reason) }
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (viewModel.isSuperAdmin) "PayVault • Owner" else "PayVault",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { signOutUser(credentialManager, scope, onSignedOut) },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(modifier = Modifier.navigationBarsPadding()) {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        tabs.forEachIndexed { idx, tab ->
                            NavigationRailItem(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                        if (walletState is UiState.Loading && transactions.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            when (activeTab) {
                                0 -> HomeDashboardScreen(
                                    profile = userProfile,
                                    wallet = wallet,
                                    securityConfig = securityConfig,
                                    transactions = transactions,
                                    isSuperAdmin = viewModel.isSuperAdmin,
                                    onSelectService = { cat ->
                                        selectedCategory = cat
                                        activeTab = 1
                                    },
                                    onOpenWallet = { activeTab = 2 },
                                    onOpenReceipt = { selectedReceipt = it },
                                    onLockVault = { viewModel.lockVault() }
                                )

                                1 -> ServicesScreen(
                                    selectedCategory = selectedCategory,
                                    onCategoryChange = { selectedCategory = it },
                                    wallet = wallet,
                                    securityConfig = securityConfig,
                                    ownerSecrets = ownerSecrets,
                                    commissionRules = commissionRules,
                                    userProfile = userProfile,
                                    detectedOperator = detectedOp,
                                    fetchedBill = fetchedBill,
                                    isBusy = isBusy,
                                    isSuperAdmin = viewModel.isSuperAdmin,
                                    onMobileNumberChanged = { viewModel.onMobileNumberChanged(it) },
                                    getPlans = { cat, op -> viewModel.getPlans(cat, op) },
                                    onFetchBbpsBill = { cat, biller, num ->
                                        viewModel.fetchBbpsBill(cat, biller, num, securityConfig, ownerSecrets)
                                    },
                                    onClearFetchedBill = { viewModel.clearFetchedBill() },
                                    onExecutePayment = { cat, op, circle, num, cname, amt, fetchRef, dueDate, rule ->
                                        viewModel.requestPaymentExecution(
                                            context = context,
                                            category = cat,
                                            operatorName = op,
                                            circleOrBoard = circle,
                                            consumerNumber = num,
                                            consumerName = cname,
                                            amountPaise = amt,
                                            bbpsFetchRefId = fetchRef,
                                            billDueDate = dueDate,
                                            config = securityConfig,
                                            secrets = ownerSecrets,
                                            rule = rule,
                                            profile = userProfile
                                        )
                                    }
                                )

                                2 -> WalletLedgerScreen(
                                    wallet = wallet,
                                    transactions = transactions,
                                    ledgerEntries = ledgerEntries,
                                    topupRequests = topupRequests,
                                    isBusy = isBusy,
                                    onSubmitTopup = { amt, utr, mode -> viewModel.submitTopupRequest(amt, utr, mode) },
                                    onOpenReceipt = { selectedReceipt = it },
                                    onNotify = { msg -> viewModel.showNotice(msg, "WALLET_EXPORT", viewModel.currentUserId) }
                                )

                                3 -> if (viewModel.isSuperAdmin) {
                                    OwnerCommandScreen(
                                        ownerUid = viewModel.currentUserId,
                                        ownerEmail = userEmail,
                                        securityConfig = securityConfig,
                                        ownerSecrets = ownerSecrets,
                                        topupRequests = topupRequests,
                                        transactions = transactions,
                                        allUsers = allUsers,
                                        commissionRules = commissionRules,
                                        auditLogs = auditLogs,
                                        isBusy = isBusy,
                                        onToggleKillSwitch = { active -> viewModel.toggleKillSwitch(securityConfig, active) },
                                        onUpdateSecurity = { paused, ownerOnly, req2fa, thr, rate, ips, mode, summary ->
                                            viewModel.updateSecurityConfig(
                                                current = securityConfig,
                                                apiGatewayPaused = paused,
                                                ownerOnlyMode = ownerOnly,
                                                requireTwoFactor = req2fa,
                                                highValueThresholdPaise = thr,
                                                rateLimitPerMinute = rate,
                                                ipWhitelist = ips,
                                                gatewayMode = mode,
                                                auditSummary = summary
                                            )
                                        },
                                        onSavePin = { viewModel.setupOwnerPin(it) },
                                        onRotateTotp = { viewModel.rotateTotpSecret() },
                                        onSaveLiveGateway = { p, u, w -> viewModel.updateLiveGatewayConfig(p, u, w) },
                                        onApproveTopup = { req, ok, note -> viewModel.approveOrRejectTopup(req, ok, note) },
                                        onAdjustWallet = { uid, amt, credit, reason -> viewModel.ownerAdjustWallet(uid, amt, credit, reason) },
                                        onIssueRefund = { txnId, reason -> viewModel.issueRefund(txnId, reason) },
                                        onUpdateOperatorRbac = { uid, role, canTx, lock, freeze ->
                                            viewModel.updateOperatorRbac(uid, role, canTx, lock, freeze)
                                        },
                                        onUpdateCommission = { cat, pct, fee, act ->
                                            viewModel.updateCommissionRule(cat, pct, fee, act)
                                        },
                                        onNotify = { msg -> viewModel.showNotice(msg, "OWNER_EXPORT", viewModel.currentUserId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
