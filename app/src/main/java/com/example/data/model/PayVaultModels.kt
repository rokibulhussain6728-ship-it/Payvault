package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Locale

const val BOOTSTRAPPED_OWNER_EMAIL = "rokibulhussain6728@gmail.com"

enum class UserRole(val label: String) {
    OWNER("Super Admin (Owner)"),
    STAFF("Approved Staff"),
    AGENT("Operator / Agent");

    companion object {
        fun safeFrom(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: AGENT
    }
}

enum class ServiceCategory(val label: String, val shortLabel: String) {
    MOBILE_PREPAID("Mobile Prepaid", "Prepaid"),
    MOBILE_POSTPAID("Mobile Postpaid", "Postpaid"),
    DTH("DTH Recharge", "DTH"),
    FASTAG("FASTag Recharge", "FASTag"),
    ELECTRICITY_BBPS("Electricity (BBPS)", "Electricity"),
    UTILITY_BILL("Gas & Water (BBPS)", "Utility");

    companion object {
        fun safeFrom(raw: String?): ServiceCategory =
            entries.firstOrNull { it.name == raw } ?: MOBILE_PREPAID
    }
}

enum class TxnStatus(val label: String) {
    PENDING("Pending"),
    SUCCESS("Success"),
    FAILED("Failed"),
    REFUNDED("Refunded");

    companion object {
        fun safeFrom(raw: String?): TxnStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class LedgerEntryType(val label: String) {
    TOPUP("Wallet Top-Up"),
    DEBIT("Service Debit"),
    REFUND("Refund Credit"),
    ADJUSTMENT("Owner Adjustment"),
    COMMISSION("Commission Credit");

    companion object {
        fun safeFrom(raw: String?): LedgerEntryType =
            entries.firstOrNull { it.name == raw } ?: DEBIT
    }
}

enum class TopupStatus(val label: String) {
    PENDING("Pending Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected");

    companion object {
        fun safeFrom(raw: String?): TopupStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class PaymentMode(val label: String) {
    UPI("UPI Transfer"),
    IMPS("IMPS"),
    NEFT("NEFT"),
    OWNER_DIRECT("Owner Direct Credit");

    companion object {
        fun safeFrom(raw: String?): PaymentMode =
            entries.firstOrNull { it.name == raw } ?: UPI
    }
}

enum class GatewayMode(val label: String) {
    SANDBOX("Owner Sandbox"),
    LIVE_HTTPS("Live HTTPS Gateway");

    companion object {
        fun safeFrom(raw: String?): GatewayMode =
            entries.firstOrNull { it.name == raw } ?: SANDBOX
    }
}

enum class AuditSeverity {
    INFO, WARNING, CRITICAL;

    companion object {
        fun safeFrom(raw: String?): AuditSeverity =
            entries.firstOrNull { it.name == raw } ?: INFO
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = UserRole.AGENT.name,
    val canTransact: Boolean = false,
    val accountLocked: Boolean = false,
    val boundDeviceId: String = "",
    val boundDeviceName: String = "",
    val lastIpLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedRole: UserRole get() = UserRole.safeFrom(role)
}

@Keep
@IgnoreExtraProperties
data class SecurityConfig(
    @DocumentId val id: String = "",
    val configType: String = "SECURITY",
    val ownerEmail: String = BOOTSTRAPPED_OWNER_EMAIL,
    val killSwitchActive: Boolean = false,
    val apiGatewayPaused: Boolean = false,
    val ownerOnlyMode: Boolean = true,
    val requireTwoFactor: Boolean = true,
    val highValueThresholdPaise: Long = 200_000L, // Rs 2,000
    val rateLimitPerMinute: Long = 12L,
    val ipWhitelist: List<String> = emptyList(),
    val gatewayMode: String = GatewayMode.SANDBOX.name,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedGatewayMode: GatewayMode get() = GatewayMode.safeFrom(gatewayMode)
}

@Keep
@IgnoreExtraProperties
data class OwnerVaultSecrets(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val pinSalt: String = "",
    val pinHash: String = "",
    val totpBase32: String = "",
    val liveGatewayUrl: String = "",
    val webhookCallbackUrl: String = "",
    val gatewayProviderName: String = "Bharat Connect (BBPS) + Operator Hub",
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CommissionRule(
    @DocumentId val id: String = "",
    val serviceCategory: String = ServiceCategory.MOBILE_PREPAID.name,
    val commissionPercent: Double = 1.5,
    val flatFeePaise: Long = 0L,
    val minAmountPaise: Long = 1000L, // Rs 10
    val maxAmountPaise: Long = 5_000_000L, // Rs 50,000
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedCategory: ServiceCategory get() = ServiceCategory.safeFrom(serviceCategory)
}

@Keep
@IgnoreExtraProperties
data class Wallet(
    @DocumentId val id: String = "",
    val userId: String = "",
    val balancePaise: Long = 0L,
    val totalCreditedPaise: Long = 0L,
    val totalDebitedPaise: Long = 0L,
    val walletFrozen: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LedgerEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val entryType: String = LedgerEntryType.DEBIT.name,
    val amountPaise: Long = 0L,
    val openingBalancePaise: Long = 0L,
    val closingBalancePaise: Long = 0L,
    val referenceTxnId: String = "",
    val idempotencyKey: String = "",
    val note: String = "",
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedType: LedgerEntryType get() = LedgerEntryType.safeFrom(entryType)
}

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val idempotencyKey: String = "",
    val serviceCategory: String = ServiceCategory.MOBILE_PREPAID.name,
    val operatorName: String = "",
    val circleOrBoard: String = "",
    val consumerNumber: String = "",
    val consumerName: String = "",
    val amountPaise: Long = 0L,
    val feePaise: Long = 0L,
    val commissionPaise: Long = 0L,
    val netDebitPaise: Long = 0L,
    val status: String = TxnStatus.PENDING.name,
    val operatorRefId: String = "",
    val bbpsRefId: String = "",
    val gatewayMode: String = GatewayMode.SANDBOX.name,
    val failureReason: String? = null,
    val billDueDate: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedCategory: ServiceCategory get() = ServiceCategory.safeFrom(serviceCategory)
    val parsedStatus: TxnStatus get() = TxnStatus.safeFrom(status)
    val parsedGatewayMode: GatewayMode get() = GatewayMode.safeFrom(gatewayMode)
}

@Keep
@IgnoreExtraProperties
data class TopupRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userEmail: String = "",
    val amountPaise: Long = 0L,
    val utrReference: String = "",
    val paymentMode: String = PaymentMode.UPI.name,
    val status: String = TopupStatus.PENDING.name,
    val reviewedBy: String? = null,
    val reviewNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedMode: PaymentMode get() = PaymentMode.safeFrom(paymentMode)
    val parsedStatus: TopupStatus get() = TopupStatus.safeFrom(status)
}

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val actorUid: String = "",
    val actorEmail: String = "",
    val action: String = "",
    val targetId: String = "",
    val summary: String = "",
    val deviceInfo: String = "",
    val ipLabel: String = "",
    val severity: String = AuditSeverity.INFO.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedSeverity: AuditSeverity get() = AuditSeverity.safeFrom(severity)
}

data class RechargePlan(
    val id: String,
    val operatorName: String,
    val amountPaise: Long,
    val validity: String,
    val dataBenefit: String,
    val categoryTag: String,
    val description: String,
)

data class OperatorDetection(
    val operatorName: String,
    val circle: String,
    val confidenceLabel: String,
)

data class BbpsBillDetails(
    val billerId: String,
    val billerName: String,
    val consumerNumber: String,
    val consumerName: String,
    val billNumber: String,
    val billDate: String,
    val dueDate: String,
    val dueAmountPaise: Long,
    val bbpsFetchRefId: String,
)

data class GatewayExecutionResult(
    val status: TxnStatus,
    val operatorRefId: String,
    val bbpsRefId: String,
    val failureReason: String? = null,
)

fun formatPaise(paise: Long): String {
    val rupees = paise / 100.0
    val formatter = NumberFormat.getCurrencyInstance(Locale.Builder().setLanguage("en").setRegion("IN").build())
    return formatter.format(rupees)
}

fun formatTimestamp(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
    return sdf.format(ts.toDate())
}
