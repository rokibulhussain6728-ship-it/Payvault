package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.gateway.ModularGatewayManager
import com.example.data.model.AuditLog
import com.example.data.model.AuditSeverity
import com.example.data.model.BOOTSTRAPPED_OWNER_EMAIL
import com.example.data.model.CommissionRule
import com.example.data.model.GatewayMode
import com.example.data.model.LedgerEntry
import com.example.data.model.LedgerEntryType
import com.example.data.model.OwnerVaultSecrets
import com.example.data.model.PaymentMode
import com.example.data.model.PaymentTransaction
import com.example.data.model.SecurityConfig
import com.example.data.model.ServiceCategory
import com.example.data.model.TopupRequest
import com.example.data.model.TopupStatus
import com.example.data.model.TxnStatus
import com.example.data.model.UserProfile
import com.example.data.model.UserRole
import com.example.data.model.Wallet
import com.example.security.CryptoAnd2FA
import com.example.security.DeviceSecurityHelper
import com.example.security.SlidingWindowRateLimiter
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class PayVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    val gateway: ModularGatewayManager = ModularGatewayManager(),
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val rateLimiter = SlidingWindowRateLimiter()
    private val recentPaymentFingerprints = mutableMapOf<String, Long>()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing PayVault.")

    fun isCurrentUserBootstrappedOwner(): Boolean {
        val user = auth.currentUser ?: return false
        return user.email.equals(BOOTSTRAPPED_OWNER_EMAIL, ignoreCase = true) && user.isEmailVerified
    }

    private fun <T> Flow<T>.wrapFirestoreFlow(operationType: OperationType, path: String, uid: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operationType, path)
            }
            throw error
        }

    // --- Observers ---

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(OperationType.GET, "users/$userId", uid)
        )
    }

    fun observeAllUsers(): Flow<List<UserProfile>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("users")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreFlow(OperationType.LIST, "users", uid)
        )
    }

    fun observeSecurityConfig(): Flow<SecurityConfig> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("system_config").document("security")
                .snapshots()
                .map { snap ->
                    snap.toObject(SecurityConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: SecurityConfig()
                }
                .wrapFirestoreFlow(OperationType.GET, "system_config/security", uid)
        )
    }

    fun observeOwnerSecrets(): Flow<OwnerVaultSecrets?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("owner_secrets").document("vault")
                .snapshots()
                .map { it.toObject(OwnerVaultSecrets::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .wrapFirestoreFlow(OperationType.GET, "owner_secrets/vault", uid)
        )
    }

    fun observeWallet(userId: String): Flow<Wallet> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("wallets").document(userId)
                .snapshots()
                .map { snap ->
                    snap.toObject(Wallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: Wallet(userId = userId)
                }
                .wrapFirestoreFlow(OperationType.GET, "wallets/$userId", uid)
        )
    }

    fun observeCommissionRules(): Flow<List<CommissionRule>> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("commission_rules")
                .snapshots()
                .map { snap ->
                    snap.toObjects(CommissionRule::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.serviceCategory }
                }
                .wrapFirestoreFlow(OperationType.LIST, "commission_rules", uid)
        )
    }

    fun observeTransactions(userId: String, isAdmin: Boolean): Flow<List<PaymentTransaction>> = flow {
        val uid = requireUserId()
        val query = if (isAdmin) {
            db.collection("transactions")
        } else {
            db.collection("transactions").whereEqualTo("userId", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(PaymentTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreFlow(OperationType.LIST, "transactions", uid)
        )
    }

    fun observeLedgerEntries(userId: String, isAdmin: Boolean): Flow<List<LedgerEntry>> = flow {
        val uid = requireUserId()
        val query = if (isAdmin) {
            db.collection("ledger_entries")
        } else {
            db.collection("ledger_entries").whereEqualTo("userId", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(LedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreFlow(OperationType.LIST, "ledger_entries", uid)
        )
    }

    fun observeTopupRequests(userId: String, isAdmin: Boolean): Flow<List<TopupRequest>> = flow {
        val uid = requireUserId()
        val query = if (isAdmin) {
            db.collection("topup_requests")
        } else {
            db.collection("topup_requests").whereEqualTo("userId", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(TopupRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreFlow(OperationType.LIST, "topup_requests", uid)
        )
    }

    fun observeAuditLogs(userId: String, isAdmin: Boolean): Flow<List<AuditLog>> = flow {
        val uid = requireUserId()
        val query = if (isAdmin) {
            db.collection("audit_logs")
        } else {
            db.collection("audit_logs").whereEqualTo("actorUid", userId)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .wrapFirestoreFlow(OperationType.LIST, "audit_logs", uid)
        )
    }

    // --- Bootstrap & Audit ---

    suspend fun bootstrapSession(context: Context): Result<UserProfile> {
        val path = "users/${auth.currentUser?.uid ?: "unknown"}"
        return try {
            val user = auth.currentUser ?: error("Not authenticated")
            val uid = user.uid
            val email = user.email ?: "operator@payvault.local"
            val name = user.displayName?.takeIf { it.isNotBlank() } ?: email.substringBefore("@")
            val deviceId = DeviceSecurityHelper.getDeviceId(context)
            val deviceName = DeviceSecurityHelper.getDeviceName()
            val ipLabel = DeviceSecurityHelper.getLocalIpAddress()
            val isOwner = isCurrentUserBootstrappedOwner()

            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            if (!userSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "displayName" to name,
                    "role" to if (isOwner) UserRole.OWNER.name else UserRole.AGENT.name,
                    "canTransact" to isOwner,
                    "accountLocked" to false,
                    "boundDeviceId" to deviceId,
                    "boundDeviceName" to deviceName,
                    "lastIpLabel" to ipLabel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                userRef.set(payload).await()
            } else {
                userRef.update(
                    mapOf(
                        "boundDeviceId" to deviceId,
                        "boundDeviceName" to deviceName,
                        "lastIpLabel" to ipLabel,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            // Initialize wallet if missing
            val walletRef = db.collection("wallets").document(uid)
            val walletSnap = walletRef.get().await()
            if (!walletSnap.exists()) {
                val initialBalance = if (isOwner) 1_000_000L else 0L // Rs 10,000 initial owner float
                walletRef.set(
                    mapOf(
                        "userId" to uid,
                        "balancePaise" to initialBalance,
                        "totalCreditedPaise" to initialBalance,
                        "totalDebitedPaise" to 0L,
                        "walletFrozen" to false,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                if (initialBalance > 0L) {
                    writeLedgerEntry(
                        userId = uid,
                        entryType = LedgerEntryType.TOPUP,
                        amountPaise = initialBalance,
                        openingBalance = 0L,
                        closingBalance = initialBalance,
                        refTxnId = "GENESIS_FLOAT",
                        idempotencyKey = "GENESIS-$uid",
                        note = "Initial Owner Vault Float",
                        createdBy = uid
                    )
                }
            }

            // Bootstrap Super Admin record, security config, owner secrets, and default commission rules
            if (isOwner) {
                val adminRef = db.collection("admins").document(uid)
                if (!adminRef.get().await().exists()) {
                    adminRef.set(
                        mapOf(
                            "email" to email,
                            "role" to "SUPER_ADMIN",
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
                val secRef = db.collection("system_config").document("security")
                if (!secRef.get().await().exists()) {
                    secRef.set(
                        mapOf(
                            "configType" to "SECURITY",
                            "ownerEmail" to email,
                            "killSwitchActive" to false,
                            "apiGatewayPaused" to false,
                            "ownerOnlyMode" to false,
                            "requireTwoFactor" to true,
                            "highValueThresholdPaise" to 200_000L,
                            "rateLimitPerMinute" to 12L,
                            "ipWhitelist" to emptyList<String>(),
                            "gatewayMode" to GatewayMode.SANDBOX.name,
                            "updatedBy" to uid,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
                val vaultRef = db.collection("owner_secrets").document("vault")
                if (!vaultRef.get().await().exists()) {
                    val totp = CryptoAnd2FA.generateTotpBase32Secret()
                    vaultRef.set(
                        mapOf(
                            "ownerUid" to uid,
                            "pinSalt" to "",
                            "pinHash" to "",
                            "totpBase32" to totp,
                            "liveGatewayUrl" to "",
                            "webhookCallbackUrl" to "",
                            "gatewayProviderName" to "Bharat Connect (BBPS) + Operator Hub",
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                }
                seedDefaultCommissionRules()
            }

            appendAuditLog(
                action = "LOGIN",
                targetId = uid,
                summary = "${if (isOwner) "Super Admin" else "Operator"} signed in ($deviceName)",
                deviceInfo = "$deviceName [$deviceId]",
                ipLabel = ipLabel,
                severity = AuditSeverity.INFO
            )

            val fresh = userRef.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(userId = uid, email = email, displayName = name)
            Result.success(fresh)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun seedDefaultCommissionRules() {
        val defaults = listOf(
            Triple(ServiceCategory.MOBILE_PREPAID, 2.0, 0L),
            Triple(ServiceCategory.MOBILE_POSTPAID, 1.0, 0L),
            Triple(ServiceCategory.DTH, 2.5, 0L),
            Triple(ServiceCategory.FASTAG, 0.75, 200L),
            Triple(ServiceCategory.ELECTRICITY_BBPS, 0.5, 0L),
            Triple(ServiceCategory.UTILITY_BILL, 0.5, 0L),
        )
        for ((cat, pct, fee) in defaults) {
            val ref = db.collection("commission_rules").document(cat.name)
            if (!ref.get().await().exists()) {
                ref.set(
                    mapOf(
                        "serviceCategory" to cat.name,
                        "commissionPercent" to pct,
                        "flatFeePaise" to fee,
                        "minAmountPaise" to 1_000L,
                        "maxAmountPaise" to 5_000_000L,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    suspend fun appendAuditLog(
        action: String,
        targetId: String,
        summary: String,
        deviceInfo: String,
        ipLabel: String,
        severity: AuditSeverity,
    ) {
        val user = auth.currentUser ?: return
        val logId = "LOG_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        try {
            db.collection("audit_logs").document(logId).set(
                mapOf(
                    "actorUid" to user.uid,
                    "actorEmail" to (user.email ?: "unknown@payvault.local"),
                    "action" to action.take(80),
                    "targetId" to targetId.take(128),
                    "summary" to summary.take(400),
                    "deviceInfo" to deviceInfo.take(160),
                    "ipLabel" to ipLabel.take(64),
                    "severity" to severity.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "audit_logs/$logId")
        }
    }

    private suspend fun writeLedgerEntry(
        userId: String,
        entryType: LedgerEntryType,
        amountPaise: Long,
        openingBalance: Long,
        closingBalance: Long,
        refTxnId: String,
        idempotencyKey: String,
        note: String,
        createdBy: String,
    ) {
        val entryId = "LED_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        db.collection("ledger_entries").document(entryId).set(
            mapOf(
                "userId" to userId,
                "entryType" to entryType.name,
                "amountPaise" to amountPaise,
                "openingBalancePaise" to openingBalance,
                "closingBalancePaise" to closingBalance,
                "referenceTxnId" to refTxnId,
                "idempotencyKey" to idempotencyKey,
                "note" to note.take(300),
                "createdBy" to createdBy,
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    // --- Atomic Recharge & BBPS Payment Execution ---

    suspend fun executeAtomicPayment(
        context: Context,
        category: ServiceCategory,
        operatorName: String,
        circleOrBoard: String,
        consumerNumber: String,
        consumerName: String,
        amountPaise: Long,
        bbpsFetchRefId: String?,
        billDueDate: String?,
        securityConfig: SecurityConfig,
        ownerSecrets: OwnerVaultSecrets?,
        commissionRule: CommissionRule?,
        userProfile: UserProfile?,
        isAdmin: Boolean,
    ): Result<PaymentTransaction> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val txnId = "TXN_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

        return try {
            // 1. Owner-First & Kill-Switch & RBAC Pre-Flight Checks
            if (securityConfig.killSwitchActive) {
                error("Emergency Kill Switch is ACTIVE. All transactions are frozen by the Owner.")
            }
            if (securityConfig.apiGatewayPaused) {
                error("API Gateway is PAUSED by the Owner. Resume gateway in Owner Command Center.")
            }
            if (securityConfig.ownerOnlyMode && !isAdmin) {
                error("Owner-Only Mode is active. Only the Super Admin can initiate transactions.")
            }
            if (!isAdmin && userProfile != null && (userProfile.accountLocked || !userProfile.canTransact)) {
                error("Your operator account is locked or awaiting Owner approval.")
            }
            val currentIp = DeviceSecurityHelper.getLocalIpAddress()
            if (!DeviceSecurityHelper.isIpAllowed(currentIp, securityConfig.ipWhitelist)) {
                error("Current IP ($currentIp) is not on the Owner's IP Whitelist.")
            }
            if (!rateLimiter.tryAcquire(securityConfig.rateLimitPerMinute)) {
                error("Rate limit exceeded (${securityConfig.rateLimitPerMinute} requests/min). Please wait.")
            }

            // 2. Duplicate Payment Guard (within 2 minutes for same consumer + amount + category)
            val cleanConsumer = consumerNumber.trim()
            val dedupKey = "${category.name}|$cleanConsumer|$amountPaise"
            val nowMs = System.currentTimeMillis()
            val lastAttempt = recentPaymentFingerprints[dedupKey]
            if (lastAttempt != null && (nowMs - lastAttempt) < 120_000L) {
                error("Duplicate payment blocked for $cleanConsumer (same amount within 2-minute cooldown).")
            }

            // 3. Fee & Commission Calculation
            val rule = commissionRule ?: CommissionRule(serviceCategory = category.name)
            if (!rule.active) {
                error("${category.label} is currently disabled by Owner commission rules.")
            }
            if (amountPaise < rule.minAmountPaise || amountPaise > rule.maxAmountPaise) {
                error("Amount out of Owner bounds (${rule.minAmountPaise / 100} - ${rule.maxAmountPaise / 100}).")
            }
            val feePaise = rule.flatFeePaise
            val commissionPaise = ((amountPaise * rule.commissionPercent) / 100.0).toLong().coerceAtLeast(0L)
            val netDebitPaise = amountPaise + feePaise
            val idempotencyKey = CryptoAnd2FA.generateIdempotencyKey(uid, cleanConsumer, amountPaise)

            // 4. Atomic Firestore Debit + Transaction PENDING Creation
            val walletRef = db.collection("wallets").document(uid)
            val txnRef = db.collection("transactions").document(txnId)
            val ledgerRef = db.collection("ledger_entries").document("LED_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")

            db.runTransaction { transaction ->
                val walletSnap = transaction.get(walletRef)
                val wallet = walletSnap.toObject(Wallet::class.java)
                    ?: throw IllegalStateException("Wallet not initialized.")
                if (wallet.walletFrozen) {
                    throw IllegalStateException("Wallet is frozen by the Owner.")
                }
                if (wallet.balancePaise < netDebitPaise) {
                    throw IllegalStateException("Insufficient wallet balance. Required: Rs ${netDebitPaise / 100.0}, Available: Rs ${wallet.balancePaise / 100.0}")
                }
                val newBalance = wallet.balancePaise - netDebitPaise
                val newTotalDebited = wallet.totalDebitedPaise + netDebitPaise

                transaction.update(
                    walletRef,
                    mapOf(
                        "balancePaise" to newBalance,
                        "totalDebitedPaise" to newTotalDebited,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )

                val txnMap = mapOf(
                    "userId" to uid,
                    "idempotencyKey" to idempotencyKey,
                    "serviceCategory" to category.name,
                    "operatorName" to operatorName,
                    "circleOrBoard" to circleOrBoard,
                    "consumerNumber" to cleanConsumer,
                    "consumerName" to consumerName,
                    "amountPaise" to amountPaise,
                    "feePaise" to feePaise,
                    "commissionPaise" to commissionPaise,
                    "netDebitPaise" to netDebitPaise,
                    "status" to TxnStatus.PENDING.name,
                    "operatorRefId" to "",
                    "bbpsRefId" to (bbpsFetchRefId ?: ""),
                    "gatewayMode" to securityConfig.gatewayMode,
                    "billDueDate" to billDueDate,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                transaction.set(txnRef, txnMap)

                transaction.set(
                    ledgerRef,
                    mapOf(
                        "userId" to uid,
                        "entryType" to LedgerEntryType.DEBIT.name,
                        "amountPaise" to netDebitPaise,
                        "openingBalancePaise" to wallet.balancePaise,
                        "closingBalancePaise" to newBalance,
                        "referenceTxnId" to txnId,
                        "idempotencyKey" to idempotencyKey,
                        "note" to "${category.shortLabel}: $operatorName ($cleanConsumer)",
                        "createdBy" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()

            recentPaymentFingerprints[dedupKey] = nowMs

            // 5. Execute Modular Gateway Call
            val gatewayRes = gateway.executePayment(
                idempotencyKey = idempotencyKey,
                category = category,
                operatorName = operatorName,
                circleOrBoard = circleOrBoard,
                consumerNumber = cleanConsumer,
                amountPaise = amountPaise,
                bbpsFetchRefId = bbpsFetchRefId,
                gatewayMode = securityConfig.parsedGatewayMode,
                liveBaseUrl = ownerSecrets?.liveGatewayUrl ?: "",
            ).getOrElse { ex ->
                com.example.data.model.GatewayExecutionResult(
                    status = TxnStatus.FAILED,
                    operatorRefId = "",
                    bbpsRefId = bbpsFetchRefId ?: "",
                    failureReason = ex.localizedMessage ?: "Gateway communication error"
                )
            }

            // 6. Update Transaction Status
            val updateMap = mapOf(
                "status" to gatewayRes.status.name,
                "operatorRefId" to gatewayRes.operatorRefId,
                "bbpsRefId" to gatewayRes.bbpsRefId,
                "failureReason" to gatewayRes.failureReason,
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            txnRef.update(updateMap).await()

            // 7. Auto-credit commission if Owner and SUCCESS, or Auto-Refund if Owner and FAILED
            if (isAdmin && gatewayRes.status == TxnStatus.SUCCESS && commissionPaise > 0L) {
                creditCommissionAtomic(uid, commissionPaise, txnId, idempotencyKey)
            } else if (isAdmin && gatewayRes.status == TxnStatus.FAILED) {
                issueAtomicRefund(txnId, "Auto-refund on gateway failure: ${gatewayRes.failureReason ?: "Upstream error"}")
            }

            appendAuditLog(
                action = "TXN_${gatewayRes.status.name}",
                targetId = txnId,
                summary = "${category.label} $operatorName $cleanConsumer Rs ${amountPaise / 100} -> ${gatewayRes.status.name}",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = currentIp,
                severity = if (gatewayRes.status == TxnStatus.FAILED) AuditSeverity.WARNING else AuditSeverity.INFO
            )

            val finalSnap = txnRef.get().await()
                .toObject(PaymentTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: PaymentTransaction(
                    id = txnId,
                    userId = uid,
                    idempotencyKey = idempotencyKey,
                    serviceCategory = category.name,
                    operatorName = operatorName,
                    circleOrBoard = circleOrBoard,
                    consumerNumber = cleanConsumer,
                    consumerName = consumerName,
                    amountPaise = amountPaise,
                    feePaise = feePaise,
                    commissionPaise = commissionPaise,
                    netDebitPaise = netDebitPaise,
                    status = gatewayRes.status.name,
                    operatorRefId = gatewayRes.operatorRefId,
                    bbpsRefId = gatewayRes.bbpsRefId,
                    gatewayMode = securityConfig.gatewayMode,
                    failureReason = gatewayRes.failureReason,
                    billDueDate = billDueDate,
                )
            Result.success(finalSnap)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "transactions/$txnId")
            Result.failure(e)
        }
    }

    private suspend fun creditCommissionAtomic(
        targetUid: String,
        commissionPaise: Long,
        txnId: String,
        idempotencyKey: String,
    ) {
        val walletRef = db.collection("wallets").document(targetUid)
        val ledgerRef = db.collection("ledger_entries").document("LED_COM_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}")
        db.runTransaction { tx ->
            val w = tx.get(walletRef).toObject(Wallet::class.java) ?: return@runTransaction
            val newBal = w.balancePaise + commissionPaise
            tx.update(
                walletRef,
                mapOf(
                    "balancePaise" to newBal,
                    "totalCreditedPaise" to (w.totalCreditedPaise + commissionPaise),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            tx.set(
                ledgerRef,
                mapOf(
                    "userId" to targetUid,
                    "entryType" to LedgerEntryType.COMMISSION.name,
                    "amountPaise" to commissionPaise,
                    "openingBalancePaise" to w.balancePaise,
                    "closingBalancePaise" to newBal,
                    "referenceTxnId" to txnId,
                    "idempotencyKey" to "COM-$idempotencyKey",
                    "note" to "Commission earned on $txnId",
                    "createdBy" to targetUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
        }.await()
    }

    // --- Wallet Top-Ups & Owner Controls ---

    suspend fun submitTopupRequest(amountPaise: Long, utrReference: String, mode: PaymentMode): Result<Unit> {
        val path = "topup_requests"
        return try {
            val uid = requireUserId()
            val email = auth.currentUser?.email ?: "operator@payvault.local"
            require(amountPaise in 100L..100_000_000L) { "Amount must be between Rs 1 and Rs 10,00,000." }
            require(utrReference.trim().length >= 4) { "Enter a valid UTR / transaction reference." }
            val reqId = "TOP_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            db.collection("topup_requests").document(reqId).set(
                mapOf(
                    "userId" to uid,
                    "userEmail" to email,
                    "amountPaise" to amountPaise,
                    "utrReference" to utrReference.trim(),
                    "paymentMode" to mode.name,
                    "status" to TopupStatus.PENDING.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "TOPUP_REQUESTED",
                targetId = reqId,
                summary = "Requested wallet load Rs ${amountPaise / 100} (UTR: ${utrReference.trim()})",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.INFO
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun approveOrRejectTopup(request: TopupRequest, approve: Boolean, note: String): Result<Unit> {
        val path = "topup_requests/${request.id}"
        return try {
            val ownerUid = requireUserId()
            val reqRef = db.collection("topup_requests").document(request.id)
            val walletRef = db.collection("wallets").document(request.userId)
            val ledgerRef = db.collection("ledger_entries").document("LED_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")

            db.runTransaction { tx ->
                val freshReq = tx.get(reqRef).toObject(TopupRequest::class.java)
                    ?: throw IllegalStateException("Request not found")
                if (freshReq.status != TopupStatus.PENDING.name) {
                    throw IllegalStateException("Top-up request already processed.")
                }
                if (approve) {
                    val wallet = tx.get(walletRef).toObject(Wallet::class.java)
                        ?: Wallet(userId = request.userId)
                    val newBal = wallet.balancePaise + freshReq.amountPaise
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to request.userId,
                            "balancePaise" to newBal,
                            "totalCreditedPaise" to (wallet.totalCreditedPaise + freshReq.amountPaise),
                            "totalDebitedPaise" to wallet.totalDebitedPaise,
                            "walletFrozen" to wallet.walletFrozen,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                    tx.set(
                        ledgerRef,
                        mapOf(
                            "userId" to request.userId,
                            "entryType" to LedgerEntryType.TOPUP.name,
                            "amountPaise" to freshReq.amountPaise,
                            "openingBalancePaise" to wallet.balancePaise,
                            "closingBalancePaise" to newBal,
                            "referenceTxnId" to request.id,
                            "idempotencyKey" to "TOPUP-${request.id}",
                            "note" to "Approved UTR ${freshReq.utrReference}",
                            "createdBy" to ownerUid,
                            "createdAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                tx.update(
                    reqRef,
                    mapOf(
                        "status" to if (approve) TopupStatus.APPROVED.name else TopupStatus.REJECTED.name,
                        "reviewedBy" to ownerUid,
                        "reviewNote" to note.ifBlank { if (approve) "Approved by Owner" else "Rejected by Owner" },
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()

            appendAuditLog(
                action = if (approve) "WALLET_TOPUP_APPROVED" else "WALLET_TOPUP_REJECTED",
                targetId = request.id,
                summary = "${if (approve) "Approved" else "Rejected"} Rs ${request.amountPaise / 100} for ${request.userEmail}",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.WARNING
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ownerAdjustWallet(targetUserId: String, amountPaise: Long, isCredit: Boolean, reason: String): Result<Unit> {
        val path = "wallets/$targetUserId"
        return try {
            val ownerUid = requireUserId()
            require(amountPaise > 0L) { "Adjustment amount must be positive." }
            require(reason.trim().length >= 3) { "Mandatory audit reason required for manual adjustment." }
            val walletRef = db.collection("wallets").document(targetUserId)
            val ledgerRef = db.collection("ledger_entries").document("LED_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}")

            db.runTransaction { tx ->
                val wallet = tx.get(walletRef).toObject(Wallet::class.java)
                    ?: Wallet(userId = targetUserId)
                val newBal = if (isCredit) wallet.balancePaise + amountPaise else wallet.balancePaise - amountPaise
                if (newBal < 0L) throw IllegalStateException("Debit adjustment exceeds wallet balance.")
                tx.set(
                    walletRef,
                    mapOf(
                        "userId" to targetUserId,
                        "balancePaise" to newBal,
                        "totalCreditedPaise" to (wallet.totalCreditedPaise + if (isCredit) amountPaise else 0L),
                        "totalDebitedPaise" to (wallet.totalDebitedPaise + if (!isCredit) amountPaise else 0L),
                        "walletFrozen" to wallet.walletFrozen,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    ledgerRef,
                    mapOf(
                        "userId" to targetUserId,
                        "entryType" to LedgerEntryType.ADJUSTMENT.name,
                        "amountPaise" to amountPaise,
                        "openingBalancePaise" to wallet.balancePaise,
                        "closingBalancePaise" to newBal,
                        "referenceTxnId" to "MANUAL_ADJ",
                        "idempotencyKey" to "ADJ-${System.currentTimeMillis()}",
                        "note" to "${if (isCredit) "Credit" else "Debit"}: ${reason.trim()}",
                        "createdBy" to ownerUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()

            appendAuditLog(
                action = "MANUAL_WALLET_ADJUSTMENT",
                targetId = targetUserId,
                summary = "Owner ${if (isCredit) "credited" else "debited"} Rs ${amountPaise / 100} ($reason)",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.CRITICAL
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun issueAtomicRefund(txnId: String, reason: String): Result<Unit> {
        val path = "transactions/$txnId"
        return try {
            val ownerUid = requireUserId()
            val txnRef = db.collection("transactions").document(txnId)
            val ledgerRef = db.collection("ledger_entries").document("LED_REF_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}")

            db.runTransaction { tx ->
                val txn = tx.get(txnRef).toObject(PaymentTransaction::class.java)
                    ?: throw IllegalStateException("Transaction not found")
                if (txn.status == TxnStatus.REFUNDED.name) {
                    throw IllegalStateException("Transaction is already refunded.")
                }
                val walletRef = db.collection("wallets").document(txn.userId)
                val wallet = tx.get(walletRef).toObject(Wallet::class.java)
                    ?: throw IllegalStateException("Target wallet not found")
                val newBal = wallet.balancePaise + txn.netDebitPaise

                tx.update(
                    walletRef,
                    mapOf(
                        "balancePaise" to newBal,
                        "totalCreditedPaise" to (wallet.totalCreditedPaise + txn.netDebitPaise),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(
                    txnRef,
                    mapOf(
                        "status" to TxnStatus.REFUNDED.name,
                        "failureReason" to reason.take(280),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    ledgerRef,
                    mapOf(
                        "userId" to txn.userId,
                        "entryType" to LedgerEntryType.REFUND.name,
                        "amountPaise" to txn.netDebitPaise,
                        "openingBalancePaise" to wallet.balancePaise,
                        "closingBalancePaise" to newBal,
                        "referenceTxnId" to txnId,
                        "idempotencyKey" to "REF-$txnId",
                        "note" to "Refund: ${reason.take(200)}",
                        "createdBy" to ownerUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()

            appendAuditLog(
                action = "REFUND_ISSUED",
                targetId = txnId,
                summary = "Atomic refund issued for $txnId ($reason)",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.WARNING
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Owner Security & RBAC Controls ---

    suspend fun updateSecurityConfig(
        killSwitchActive: Boolean,
        apiGatewayPaused: Boolean,
        ownerOnlyMode: Boolean,
        requireTwoFactor: Boolean,
        highValueThresholdPaise: Long,
        rateLimitPerMinute: Long,
        ipWhitelist: List<String>,
        gatewayMode: GatewayMode,
        auditSummary: String,
        severity: AuditSeverity = AuditSeverity.CRITICAL,
    ): Result<Unit> {
        val path = "system_config/security"
        return try {
            val uid = requireUserId()
            val cleanIps = ipWhitelist.map { it.trim() }.filter { it.isNotEmpty() }.take(20)
            db.collection("system_config").document("security").update(
                mapOf(
                    "killSwitchActive" to killSwitchActive,
                    "apiGatewayPaused" to apiGatewayPaused,
                    "ownerOnlyMode" to ownerOnlyMode,
                    "requireTwoFactor" to requireTwoFactor,
                    "highValueThresholdPaise" to highValueThresholdPaise.coerceIn(100L, 100_000_000L),
                    "rateLimitPerMinute" to rateLimitPerMinute.coerceIn(1L, 600L),
                    "ipWhitelist" to cleanIps,
                    "gatewayMode" to gatewayMode.name,
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "SECURITY_CONFIG_UPDATED",
                targetId = "security",
                summary = auditSummary,
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = severity
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveOwnerSecurityPin(newPin: String): Result<Unit> {
        val path = "owner_secrets/vault"
        return try {
            val uid = requireUserId()
            require(newPin.length in 4..8 && newPin.all { it.isDigit() }) {
                "PIN must be 4 to 8 digits."
            }
            val salt = CryptoAnd2FA.generateSaltHex()
            val hash = CryptoAnd2FA.hashPin(newPin, salt)
            db.collection("owner_secrets").document("vault").update(
                mapOf(
                    "ownerUid" to uid,
                    "pinSalt" to salt,
                    "pinHash" to hash,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "OWNER_PIN_UPDATED",
                targetId = uid,
                summary = "Owner updated salted SHA-256 Master Security PIN",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.CRITICAL
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun rotateTotpSecret(): Result<String> {
        val path = "owner_secrets/vault"
        return try {
            val uid = requireUserId()
            val newSecret = CryptoAnd2FA.generateTotpBase32Secret()
            db.collection("owner_secrets").document("vault").update(
                mapOf(
                    "totpBase32" to newSecret,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "TOTP_SECRET_ROTATED",
                targetId = uid,
                summary = "Owner rotated HMAC-SHA1 2FA TOTP secret",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.CRITICAL
            )
            Result.success(newSecret)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateLiveGatewayConfig(
        providerName: String,
        liveUrl: String,
        webhookUrl: String,
    ): Result<Unit> {
        val path = "owner_secrets/vault"
        return try {
            requireUserId()
            val cleanLive = liveUrl.trim()
            if (cleanLive.isNotEmpty()) {
                require(cleanLive.startsWith("https://")) { "Live Gateway URL must start with https://" }
            }
            val cleanWebhook = webhookUrl.trim()
            if (cleanWebhook.isNotEmpty()) {
                require(cleanWebhook.startsWith("https://")) { "Webhook Callback URL must start with https://" }
            }
            db.collection("owner_secrets").document("vault").update(
                mapOf(
                    "gatewayProviderName" to providerName.trim().take(100),
                    "liveGatewayUrl" to cleanLive.take(300),
                    "webhookCallbackUrl" to cleanWebhook.take(300),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "GATEWAY_CONFIG_UPDATED",
                targetId = "vault",
                summary = "Updated gateway adapter config ($providerName)",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.WARNING
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateOperatorRbac(
        targetUserId: String,
        role: UserRole,
        canTransact: Boolean,
        accountLocked: Boolean,
        freezeWallet: Boolean,
    ): Result<Unit> {
        val path = "users/$targetUserId"
        return try {
            requireUserId()
            db.collection("users").document(targetUserId).update(
                mapOf(
                    "role" to role.name,
                    "canTransact" to canTransact,
                    "accountLocked" to accountLocked,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            val walletRef = db.collection("wallets").document(targetUserId)
            if (walletRef.get().await().exists()) {
                walletRef.update(
                    mapOf(
                        "walletFrozen" to freezeWallet,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            appendAuditLog(
                action = "RBAC_USER_UPDATED",
                targetId = targetUserId,
                summary = "Role=${role.name}, canTransact=$canTransact, locked=$accountLocked, walletFrozen=$freezeWallet",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = if (accountLocked || freezeWallet) AuditSeverity.CRITICAL else AuditSeverity.WARNING
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCommissionRule(
        category: ServiceCategory,
        commissionPercent: Double,
        flatFeePaise: Long,
        active: Boolean,
    ): Result<Unit> {
        val path = "commission_rules/${category.name}"
        return try {
            requireUserId()
            require(commissionPercent in 0.0..15.0) { "Commission must be 0% - 15%." }
            require(flatFeePaise in 0L..100_000L) { "Flat fee out of bounds." }
            db.collection("commission_rules").document(category.name).set(
                mapOf(
                    "serviceCategory" to category.name,
                    "commissionPercent" to commissionPercent,
                    "flatFeePaise" to flatFeePaise,
                    "minAmountPaise" to 1_000L,
                    "maxAmountPaise" to 5_000_000L,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAuditLog(
                action = "COMMISSION_RULE_UPDATED",
                targetId = category.name,
                summary = "${category.label}: ${commissionPercent}% comm, Rs ${flatFeePaise / 100.0} fee, active=$active",
                deviceInfo = DeviceSecurityHelper.getDeviceName(),
                ipLabel = DeviceSecurityHelper.getLocalIpAddress(),
                severity = AuditSeverity.INFO
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }
}
