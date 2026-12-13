package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AuditLog
import com.example.data.model.AuditSeverity
import com.example.data.model.BbpsBillDetails
import com.example.data.model.CommissionRule
import com.example.data.model.GatewayMode
import com.example.data.model.LedgerEntry
import com.example.data.model.OperatorDetection
import com.example.data.model.OwnerVaultSecrets
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.RechargePlan
import com.example.data.model.SecurityConfig
import com.example.data.model.ServiceCategory
import com.example.data.model.TopupRequest
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.Wallet
import com.example.data.repository.PayVaultRepository
import com.example.security.CryptoAnd2FA
import com.example.security.DeviceSecurityHelper
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class PendingHighValueAction(
    val title: String,
    val subtitle: String,
    val onAuthorized: () -> Unit,
)

class PayVaultViewModel(
    private val repository: PayVaultRepository,
    val currentUserId: String,
    val isSuperAdmin: Boolean,
) : ViewModel() {

    private val _sessionBootstrapped = MutableStateFlow(false)
    val sessionBootstrapped: StateFlow<Boolean> = _sessionBootstrapped.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(!isSuperAdmin)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _highValueChallenge = MutableStateFlow<PendingHighValueAction?>(null)
    val highValueChallenge: StateFlow<PendingHighValueAction?> = _highValueChallenge.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _detectedOperator = MutableStateFlow<OperatorDetection?>(null)
    val detectedOperator: StateFlow<OperatorDetection?> = _detectedOperator.asStateFlow()

    private val _fetchedBill = MutableStateFlow<BbpsBillDetails?>(null)
    val fetchedBill: StateFlow<BbpsBillDetails?> = _fetchedBill.asStateFlow()

    private val _latestReceipt = MutableStateFlow<PaymentTransaction?>(null)
    val latestReceipt: StateFlow<PaymentTransaction?> = _latestReceipt.asStateFlow()

    private fun <T> kotlinx.coroutines.flow.Flow<T>.toUiState(tag: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("PayVaultVM", "Error observing $tag", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $tag"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val userProfile: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("profile")

    val securityConfig: StateFlow<UiState<SecurityConfig>> =
        repository.observeSecurityConfig().toUiState("securityConfig")

    val ownerSecrets: StateFlow<UiState<OwnerVaultSecrets?>> =
        if (isSuperAdmin) {
            repository.observeOwnerSecrets().toUiState("ownerSecrets")
        } else {
            MutableStateFlow<UiState<OwnerVaultSecrets?>>(UiState.Success(null)).asStateFlow()
        }

    val wallet: StateFlow<UiState<Wallet>> =
        repository.observeWallet(currentUserId).toUiState("wallet")

    val commissionRules: StateFlow<UiState<List<CommissionRule>>> =
        repository.observeCommissionRules().toUiState("commissionRules")

    val transactions: StateFlow<UiState<List<PaymentTransaction>>> =
        repository.observeTransactions(currentUserId, isSuperAdmin).toUiState("transactions")

    val ledgerEntries: StateFlow<UiState<List<LedgerEntry>>> =
        repository.observeLedgerEntries(currentUserId, isSuperAdmin).toUiState("ledgerEntries")

    val topupRequests: StateFlow<UiState<List<TopupRequest>>> =
        repository.observeTopupRequests(currentUserId, isSuperAdmin).toUiState("topupRequests")

    val auditLogs: StateFlow<UiState<List<AuditLog>>> =
        repository.observeAuditLogs(currentUserId, isSuperAdmin).toUiState("auditLogs")

    val allUsers: StateFlow<UiState<List<UserProfile>>> =
        if (isSuperAdmin) {
            repository.observeAllUsers().toUiState("allUsers")
        } else {
            MutableStateFlow<UiState<List<UserProfile>>>(UiState.Success(emptyList())).asStateFlow()
        }

    fun bootstrap(context: Context) {
        if (_sessionBootstrapped.value) return
        viewModelScope.launch {
            repository.bootstrapSession(context)
                .onSuccess { _sessionBootstrapped.value = true }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Session setup failed" }
        }
    }

    fun unlockVault() {
        _vaultUnlocked.value = true
    }

    fun lockVault() {
        if (isSuperAdmin) _vaultUnlocked.value = false
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    fun dismissReceipt() {
        _latestReceipt.value = null
    }

    fun dismissHighValueChallenge() {
        _highValueChallenge.value = null
    }

    fun clearFetchedBill() {
        _fetchedBill.value = null
    }

    fun onMobileNumberChanged(number: String) {
        _detectedOperator.value = repository.gateway.detectOperator(number)
    }

    fun getPlans(category: ServiceCategory, operatorName: String): List<RechargePlan> =
        repository.gateway.getPlans(category, operatorName)

    fun verifyPinOrTotp(pinInput: String, totpInput: String, secrets: OwnerVaultSecrets?): Boolean {
        if (secrets == null) return false
        val pinOk = secrets.pinHash.isNotBlank() && CryptoAnd2FA.verifyPin(pinInput, secrets.pinSalt, secrets.pinHash)
        val totpOk = secrets.totpBase32.isNotBlank() && CryptoAnd2FA.verifyTotpCode(secrets.totpBase32, totpInput)
        return pinOk || totpOk
    }

    fun setupOwnerPin(pin: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveOwnerSecurityPin(pin)
                .onSuccess {
                    _vaultUnlocked.value = true
                    _statusMessage.value = "Master Security PIN saved with salted SHA-256."
                }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to save PIN" }
            _isBusy.value = false
        }
    }

    fun rotateTotpSecret() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.rotateTotpSecret()
                .onSuccess { _statusMessage.value = "2FA TOTP secret rotated. Re-sync your authenticator." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to rotate TOTP" }
            _isBusy.value = false
        }
    }

    fun fetchBbpsBill(
        category: ServiceCategory,
        billerName: String,
        consumerNumber: String,
        config: SecurityConfig,
        secrets: OwnerVaultSecrets?,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _fetchedBill.value = null
            repository.gateway.fetchBbpsBill(
                category = category,
                billerName = billerName,
                consumerNumber = consumerNumber,
                gatewayMode = config.parsedGatewayMode,
                liveBaseUrl = secrets?.liveGatewayUrl ?: "",
            ).onSuccess {
                _fetchedBill.value = it
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "BBPS bill fetch failed"
            }
            _isBusy.value = false
        }
    }

    fun requestPaymentExecution(
        context: Context,
        category: ServiceCategory,
        operatorName: String,
        circleOrBoard: String,
        consumerNumber: String,
        consumerName: String,
        amountPaise: Long,
        bbpsFetchRefId: String?,
        billDueDate: String?,
        config: SecurityConfig,
        secrets: OwnerVaultSecrets?,
        rule: CommissionRule?,
        profile: UserProfile?,
    ) {
        val executeNow = {
            viewModelScope.launch {
                _isBusy.value = true
                repository.executeAtomicPayment(
                    context = context,
                    category = category,
                    operatorName = operatorName,
                    circleOrBoard = circleOrBoard,
                    consumerNumber = consumerNumber,
                    consumerName = consumerName,
                    amountPaise = amountPaise,
                    bbpsFetchRefId = bbpsFetchRefId,
                    billDueDate = billDueDate,
                    securityConfig = config,
                    ownerSecrets = secrets,
                    commissionRule = rule,
                    userProfile = profile,
                    isAdmin = isSuperAdmin,
                ).onSuccess { txn ->
                    _latestReceipt.value = txn
                    _fetchedBill.value = null
                    _statusMessage.value = "Transaction ${txn.status}: ${txn.id}"
                }.onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Payment failed"
                }
                _isBusy.value = false
            }
            Unit
        }

        if (isSuperAdmin && config.requireTwoFactor && amountPaise >= config.highValueThresholdPaise) {
            _highValueChallenge.value = PendingHighValueAction(
                title = "High-Value 2FA Authorization",
                subtitle = "Confirm Rs ${amountPaise / 100} payment to $consumerNumber ($operatorName) using PIN, Biometric, or 6-digit TOTP.",
                onAuthorized = executeNow
            )
        } else {
            executeNow()
        }
    }

    fun submitTopupRequest(amountPaise: Long, utr: String, mode: PaymentMode) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.submitTopupRequest(amountPaise, utr, mode)
                .onSuccess { _statusMessage.value = "Top-up request submitted for Owner approval." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to submit top-up" }
            _isBusy.value = false
        }
    }

    fun approveOrRejectTopup(request: TopupRequest, approve: Boolean, note: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.approveOrRejectTopup(request, approve, note)
                .onSuccess { _statusMessage.value = if (approve) "Top-up credited atomically." else "Top-up rejected." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Top-up action failed" }
            _isBusy.value = false
        }
    }

    fun ownerAdjustWallet(targetUid: String, amountPaise: Long, isCredit: Boolean, reason: String) {
        val runAdjust = {
            viewModelScope.launch {
                _isBusy.value = true
                repository.ownerAdjustWallet(targetUid, amountPaise, isCredit, reason)
                    .onSuccess { _statusMessage.value = "Atomic wallet adjustment recorded." }
                    .onFailure { _statusMessage.value = it.localizedMessage ?: "Adjustment failed" }
                _isBusy.value = false
            }
            Unit
        }
        val cfg = (securityConfig.value as? UiState.Success)?.data
        if (cfg?.requireTwoFactor == true) {
            _highValueChallenge.value = PendingHighValueAction(
                title = "Authorize Manual Wallet Adjustment",
                subtitle = "Confirm ${if (isCredit) "CREDIT" else "DEBIT"} of Rs ${amountPaise / 100} ($reason).",
                onAuthorized = runAdjust
            )
        } else {
            runAdjust()
        }
    }

    fun issueRefund(txnId: String, reason: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.issueAtomicRefund(txnId, reason)
                .onSuccess { _statusMessage.value = "Atomic refund credited to wallet." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Refund failed" }
            _isBusy.value = false
        }
    }

    fun toggleKillSwitch(current: SecurityConfig, active: Boolean) {
        updateSecurityConfig(
            current = current,
            killSwitchActive = active,
            apiGatewayPaused = if (active) true else current.apiGatewayPaused,
            auditSummary = if (active) "EMERGENCY KILL SWITCH ACTIVATED — Transactions & API frozen" else "Emergency Kill Switch deactivated by Owner",
            severity = AuditSeverity.CRITICAL
        )
    }

    fun updateSecurityConfig(
        current: SecurityConfig,
        killSwitchActive: Boolean = current.killSwitchActive,
        apiGatewayPaused: Boolean = current.apiGatewayPaused,
        ownerOnlyMode: Boolean = current.ownerOnlyMode,
        requireTwoFactor: Boolean = current.requireTwoFactor,
        highValueThresholdPaise: Long = current.highValueThresholdPaise,
        rateLimitPerMinute: Long = current.rateLimitPerMinute,
        ipWhitelist: List<String> = current.ipWhitelist,
        gatewayMode: GatewayMode = current.parsedGatewayMode,
        auditSummary: String = "Security controls updated by Owner",
        severity: AuditSeverity = AuditSeverity.WARNING,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateSecurityConfig(
                killSwitchActive = killSwitchActive,
                apiGatewayPaused = apiGatewayPaused,
                ownerOnlyMode = ownerOnlyMode,
                requireTwoFactor = requireTwoFactor,
                highValueThresholdPaise = highValueThresholdPaise,
                rateLimitPerMinute = rateLimitPerMinute,
                ipWhitelist = ipWhitelist,
                gatewayMode = gatewayMode,
                auditSummary = auditSummary,
                severity = severity
            ).onSuccess { _statusMessage.value = auditSummary }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Security update failed" }
            _isBusy.value = false
        }
    }

    fun updateLiveGatewayConfig(providerName: String, liveUrl: String, webhookUrl: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateLiveGatewayConfig(providerName, liveUrl, webhookUrl)
                .onSuccess { _statusMessage.value = "HTTPS Gateway endpoints saved in Owner Vault." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to save gateway config" }
            _isBusy.value = false
        }
    }

    fun updateOperatorRbac(
        targetUserId: String,
        role: UserRole,
        canTransact: Boolean,
        accountLocked: Boolean,
        freezeWallet: Boolean,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateOperatorRbac(targetUserId, role, canTransact, accountLocked, freezeWallet)
                .onSuccess { _statusMessage.value = "Operator permissions updated." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update operator" }
            _isBusy.value = false
        }
    }

    fun updateCommissionRule(
        category: ServiceCategory,
        commissionPercent: Double,
        flatFeePaise: Long,
        active: Boolean,
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateCommissionRule(category, commissionPercent, flatFeePaise, active)
                .onSuccess { _statusMessage.value = "Updated ${category.shortLabel} commission rule." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update rule" }
            _isBusy.value = false
        }
    }

    fun showNotice(message: String, auditAction: String? = null, targetId: String = currentUserId) {
        _statusMessage.value = message
        if (auditAction != null) {
            viewModelScope.launch {
                repository.appendAuditLog(
                    action = auditAction,
                    targetId = targetId,
                    summary = message,
                    deviceInfo = DeviceSecurityHelper.getDeviceName(),
                    ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                    severity = AuditSeverity.INFO
                )
            }
        }
    }
}
