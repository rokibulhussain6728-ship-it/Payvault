package com.example.util

object SelfHostDocsContent {

    val envExampleTemplate = """
# ============================================================
# PAYVAULT SELF-HOSTED GATEWAY & BBPS BACKEND (.env.example)
# Keep all provider keys strictly on your backend server.
# NEVER embed these secrets in the Android APK.
# ============================================================

PORT=8443
NODE_ENV=production

# 1. Owner Authority & Security
OWNER_EMAIL=rokibulhussain6728@gmail.com
FIREBASE_PROJECT_ID=gen-lang-client-0400332860
FIRESTORE_DATABASE_ID=ai-studio-android-payvault-e64eb0f9-92e0-42b5-b478-373e3dd92122
OWNER_IP_ALLOWLIST=10.0.0.0/8,192.168.1.0/24

# 2. Encrypted / Secret Provider Credentials (Plug Your Licensed APIs Here)
RECHARGE_PROVIDER_NAME=YOUR_LICENSED_AGGREGATOR
RECHARGE_API_BASE_URL=https://api.your-licensed-provider.example/v1
RECHARGE_API_KEY=REPLACE_WITH_SECRET_API_KEY
RECHARGE_API_SECRET=REPLACE_WITH_SECRET_SIGNING_KEY

# 3. Bharat Connect (BBPS) Operating Unit Credentials
BBPS_AGENT_ID=YOUR_BBPS_AGENT_ID
BBPS_OU_ID=YOUR_OPERATING_UNIT_ID
BBPS_CERT_PATH=/etc/payvault/certs/bbps_client.pem
BBPS_KEY_PATH=/etc/payvault/certs/bbps_client.key

# 4. Webhook Callback & HMAC Verification
WEBHOOK_CALLBACK_URL=https://api.yourdomain.com/v1/webhooks/provider
WEBHOOK_HMAC_SECRET=REPLACE_WITH_64_CHAR_RANDOM_HEX

# 5. Rate Limiting & Idempotency Store
RATE_LIMIT_WINDOW_MS=60000
RATE_LIMIT_MAX_REQ=20
IDEMPOTENCY_TTL_SECONDS=86400
    """.trimIndent()

    val securityChecklist = listOf(
        "Super Admin email verified via Firebase Auth + Credential Manager (email_verified == true enforced in firestore.rules).",
        "Master Security PIN hashed with 10,000-round salted SHA-256 and stored in Owner-only /owner_secrets/vault.",
        "RFC 6238 HMAC-SHA1 2FA TOTP + Android BiometricPrompt enforced on Admin unlock and high-value actions.",
        "Emergency Kill Switch and API Gateway Pause enforced in both UI and Firestore Security Rules (!isKillSwitchActive()).",
        "Immutable double-entry ledger (/ledger_entries) and immutable audit trail (/audit_logs) block all updates & deletes.",
        "Atomic Firestore transactions (db.runTransaction) prevent double-spend and race conditions on wallet debits & refunds.",
        "Idempotency keys + 2-minute duplicate payment guard prevent accidental double recharges or duplicate BBPS bill payments.",
        "Cleartext HTTP traffic disabled globally (android:usesCleartextTraffic=\"false\"); Live Gateway requires https://.",
        "IP/CIDR Whitelisting + sliding-window rate limiter + device binding logged on every session."
    )

    val backendStarterGuide = """
# PayVault Self-Hosting & Modular Gateway Architecture

## 1. Architecture Overview
- **Android Client (PayVault)**: Authenticates via Google Sign-In (Credential Manager), enforces 2FA/Biometric/PIN lock, executes atomic Firestore wallet transactions, and communicates exclusively over HTTPS/TLS.
- **Firestore Security Layer**: Enforces role-based isolation (`isSuperAdmin()`), `killSwitchActive` lockouts, `ownerOnlyMode` restrictions, immutable `ledger_entries` & `audit_logs`, and strict schema validation.
- **Self-Hosted Modular Backend (Node.js / Express / Cloud Run)**:
  Holds licensed Recharge & Bharat Connect (BBPS) API secrets in server environment variables, verifies Firebase ID tokens on every request, checks `X-Idempotency-Key`, verifies webhook HMAC-SHA256 signatures, and updates transaction statuses cleanly.

## 2. Modular Gateway Endpoints Expected by Android App
Configure your HTTPS base URL in **Owner Command Center -> Security & Gateway**:
- `POST /v1/bbps/fetch` — Fetches live consumer details, due amount, and due date from your BBPS Operating Unit.
- `POST /v1/payments/execute` — Validates `X-Idempotency-Key`, calls your licensed Recharge/BBPS API, and returns `operatorRefId` / `bbpsRefId`.
- `POST /v1/webhooks/provider` — Receives asynchronous operator/BBPS callbacks, verifies `X-Signature` HMAC, and triggers atomic refunds on `FAILED` webhooks.

## 3. Express Gateway Middleware Checklist
1. Verify `Authorization: Bearer <firebase_id_token>` using `firebase-admin`.
2. Enforce `req.ip` against `OWNER_IP_ALLOWLIST`.
3. Enforce `X-Idempotency-Key` uniqueness in Redis/Firestore before calling upstream provider APIs.
4. Return structured JSON `{ status, operatorRefId, bbpsRefId, failureReason }`.
    """.trimIndent()

    fun fullDownloadBundle(): String = buildString {
        appendLine(backendStarterGuide)
        appendLine()
        appendLine("## 4. .env.example Template")
        appendLine("```dotenv")
        appendLine(envExampleTemplate)
        appendLine("```")
        appendLine()
        appendLine("## 5. Verified Security Checklist")
        securityChecklist.forEachIndexed { idx, item ->
            appendLine("${idx + 1}. [x] $item")
        }
    }
}
