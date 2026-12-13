package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.AuditLog
import com.example.data.model.LedgerEntry
import com.example.data.model.PaymentTransaction
import com.example.data.model.formatPaise
import com.example.data.model.formatTimestamp
import java.io.File

object ExportAndShareUtil {

    fun formatReceiptText(txn: PaymentTransaction): String {
        return buildString {
            appendLine("==========================================")
            appendLine("         PAYVAULT OFFICIAL RECEIPT        ")
            appendLine("==========================================")
            appendLine("Transaction ID   : ${txn.id}")
            appendLine("Status           : ${txn.status}")
            appendLine("Service Category : ${txn.parsedCategory.label}")
            appendLine("Operator / Biller: ${txn.operatorName}")
            if (txn.circleOrBoard.isNotBlank()) appendLine("Circle / Board   : ${txn.circleOrBoard}")
            appendLine("Consumer / Number: ${txn.consumerNumber}")
            if (txn.consumerName.isNotBlank()) appendLine("Consumer Name    : ${txn.consumerName}")
            if (!txn.billDueDate.isNullOrBlank()) appendLine("Bill Due Date    : ${txn.billDueDate}")
            appendLine("------------------------------------------")
            appendLine("Base Amount      : ${formatPaise(txn.amountPaise)}")
            appendLine("Convenience Fee  : ${formatPaise(txn.feePaise)}")
            appendLine("Net Debited      : ${formatPaise(txn.netDebitPaise)}")
            appendLine("Commission Earned: ${formatPaise(txn.commissionPaise)}")
            appendLine("------------------------------------------")
            if (txn.operatorRefId.isNotBlank()) appendLine("Operator Ref ID  : ${txn.operatorRefId}")
            if (txn.bbpsRefId.isNotBlank()) appendLine("BBPS Ref ID      : ${txn.bbpsRefId}")
            appendLine("Idempotency Key  : ${txn.idempotencyKey}")
            appendLine("Gateway Mode     : ${txn.parsedGatewayMode.label}")
            appendLine("Timestamp        : ${formatTimestamp(txn.createdAt)}")
            if (!txn.failureReason.isNullOrBlank()) appendLine("Note / Reason    : ${txn.failureReason}")
            appendLine("==========================================")
        }
    }

    fun buildTransactionsCsv(txns: List<PaymentTransaction>): String {
        val header = "TxnID,Date,Category,Operator,ConsumerNumber,ConsumerName,AmountINR,FeeINR,CommissionINR,NetDebitINR,Status,OperatorRefID,BBPSRefID,IdempotencyKey,GatewayMode"
        val rows = txns.joinToString("\n") { t ->
            listOf(
                t.id,
                formatTimestamp(t.createdAt),
                t.serviceCategory,
                t.operatorName,
                t.consumerNumber,
                t.consumerName,
                "%.2f".format(t.amountPaise / 100.0),
                "%.2f".format(t.feePaise / 100.0),
                "%.2f".format(t.commissionPaise / 100.0),
                "%.2f".format(t.netDebitPaise / 100.0),
                t.status,
                t.operatorRefId,
                t.bbpsRefId,
                t.idempotencyKey,
                t.gatewayMode
            ).joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
        }
        return "$header\n$rows"
    }

    fun buildLedgerCsv(entries: List<LedgerEntry>): String {
        val header = "EntryID,Date,Type,AmountINR,OpeningINR,ClosingINR,ReferenceTxnID,IdempotencyKey,Note"
        val rows = entries.joinToString("\n") { e ->
            listOf(
                e.id,
                formatTimestamp(e.createdAt),
                e.entryType,
                "%.2f".format(e.amountPaise / 100.0),
                "%.2f".format(e.openingBalancePaise / 100.0),
                "%.2f".format(e.closingBalancePaise / 100.0),
                e.referenceTxnId,
                e.idempotencyKey,
                e.note
            ).joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
        }
        return "$header\n$rows"
    }

    fun buildAuditCsv(logs: List<AuditLog>): String {
        val header = "LogID,Date,Severity,ActorEmail,Action,TargetID,Summary,DeviceInfo,IP"
        val rows = logs.joinToString("\n") { l ->
            listOf(
                l.id,
                formatTimestamp(l.createdAt),
                l.severity,
                l.actorEmail,
                l.action,
                l.targetId,
                l.summary,
                l.deviceInfo,
                l.ipLabel
            ).joinToString(",") { cell -> "\"${cell.replace("\"", "\"\"")}\"" }
        }
        return "$header\n$rows"
    }

    /**
     * Saves a file directly to the device Downloads folder without requiring storage permissions
     * (uses MediaStore.Downloads on Android 10+ and app-scoped Downloads fallback on older APIs).
     */
    fun saveToDownloads(context: Context, fileName: String, mimeType: String, content: String): Result<String> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PayVault")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Unable to create download entry")
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: error("Unable to open download stream")
                Result.success("Saved to Downloads/PayVault/$fileName")
            } else {
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: File(context.filesDir, "exports").apply { mkdirs() }
                val target = File(dir, fileName)
                target.writeText(content, Charsets.UTF_8)
                Result.success("Saved to ${target.absolutePath}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareTextOrFile(context: Context, fileName: String, subject: String, content: String, mimeType: String = "text/plain") {
        try {
            val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(sharedDir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, content.take(4000))
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, subject))
        } catch (_: Exception) {
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, content)
            }
            context.startActivity(Intent.createChooser(fallback, subject))
        }
    }
}
