package com.example.security

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedDeque
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object CryptoAnd2FA {
    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private val secureRandom = SecureRandom()

    fun generateSaltHex(bytes: Int = 16): String {
        val raw = ByteArray(bytes)
        secureRandom.nextBytes(raw)
        return raw.joinToString("") { "%02x".format(it) }
    }

    /**
     * Multi-round salted SHA-256 hash for Owner Security PIN.
     */
    fun hashPin(pin: String, saltHex: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var current = "$saltHex:$pin".toByteArray(Charsets.UTF_8)
        repeat(10_000) {
            digest.reset()
            current = digest.digest(current)
        }
        return current.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, saltHex: String, expectedHash: String): Boolean {
        if (pin.isBlank() || saltHex.isBlank() || expectedHash.isBlank()) return false
        val actual = hashPin(pin, saltHex).toByteArray(Charsets.UTF_8)
        val expected = expectedHash.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected)
    }

    fun generateTotpBase32Secret(numBytes: Int = 20): String {
        val raw = ByteArray(numBytes)
        secureRandom.nextBytes(raw)
        return encodeBase32(raw)
    }

    fun buildOtpAuthUri(accountEmail: String, secretBase32: String, issuer: String = "PayVault"): String {
        return "otpauth://totp/$issuer:$accountEmail?secret=$secretBase32&issuer=$issuer&algorithm=SHA1&digits=6&period=30"
    }

    /**
     * Generates an RFC 6238 6-digit TOTP code for the given epoch millis.
     */
    fun generateTotpCode(secretBase32: String, timeMillis: Long = System.currentTimeMillis()): String {
        val keyBytes = decodeBase32(secretBase32)
        if (keyBytes.isEmpty()) return "000000"
        val timeStep = timeMillis / 1000L / 30L
        val data = ByteBuffer.allocate(8).putLong(timeStep).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA1"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 1_000_000
        return "%06d".format(otp)
    }

    /**
     * Verifies a 6-digit TOTP code allowing +-1 30-second step for minor clock skew.
     */
    fun verifyTotpCode(secretBase32: String, code: String, timeMillis: Long = System.currentTimeMillis()): Boolean {
        val trimmed = code.trim()
        if (trimmed.length != 6 || !trimmed.all { it.isDigit() }) return false
        for (stepOffset in -1..1) {
            val candidate = generateTotpCode(secretBase32, timeMillis + stepOffset * 30_000L)
            if (MessageDigest.isEqual(candidate.toByteArray(), trimmed.toByteArray())) {
                return true
            }
        }
        return false
    }

    fun totpRemainingSeconds(timeMillis: Long = System.currentTimeMillis()): Int {
        val elapsed = ((timeMillis / 1000L) % 30L).toInt()
        return 30 - elapsed
    }

    fun generateIdempotencyKey(userId: String, consumerNumber: String, amountPaise: Long): String {
        val raw = "$userId|$consumerNumber|$amountPaise|${UUID.randomUUID()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return "IDEM-" + digest.take(10).joinToString("") { "%02X".format(it) }
    }

    private fun encodeBase32(bytes: ByteArray): String {
        val result = StringBuilder()
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer shr (bitsLeft - 5)) and 0x1F
                bitsLeft -= 5
                result.append(BASE32_ALPHABET[index])
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            result.append(BASE32_ALPHABET[index])
        }
        return result.toString()
    }

    private fun decodeBase32(base32: String): ByteArray {
        val clean = base32.uppercase().filter { it in BASE32_ALPHABET }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>()
        var buffer = 0
        var bitsLeft = 0
        for (c in clean) {
            val value = BASE32_ALPHABET.indexOf(c)
            buffer = (buffer shl 5) or value
            bitsLeft += 5
            if (bitsLeft >= 8) {
                out.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return out.toByteArray()
    }
}

object DeviceSecurityHelper {
    @SuppressLint("HardwareIds")
    fun getDeviceId(context: Context): String {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?: "unknown-device"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return "DEV-" + digest.take(8).joinToString("") { "%02X".format(it) }
    }

    fun getDeviceName(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return "$manufacturer $model (API ${Build.VERSION.SDK_INT})".take(120)
    }

    fun getLocalIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
            for (intf in interfaces) {
                val addrs = intf.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "127.0.0.1"
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    /**
     * Checks whether the current IP satisfies the owner's IP / CIDR whitelist.
     * Empty whitelist permits all IPs.
     */
    fun isIpAllowed(currentIp: String, whitelist: List<String>): Boolean {
        if (whitelist.isEmpty()) return true
        return whitelist.any { rule ->
            val trimmed = rule.trim()
            if (trimmed == currentIp) true
            else if (trimmed.contains("/")) matchesCidr(currentIp, trimmed)
            else false
        }
    }

    private fun matchesCidr(ip: String, cidr: String): Boolean {
        return try {
            val parts = cidr.split("/")
            if (parts.size != 2) return false
            val prefix = parts[1].toIntOrNull() ?: return false
            if (prefix !in 0..32) return false
            val ipInt = ipv4ToInt(ip) ?: return false
            val netInt = ipv4ToInt(parts[0]) ?: return false
            val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
            (ipInt and mask) == (netInt and mask)
        } catch (_: Exception) {
            false
        }
    }

    private fun ipv4ToInt(ip: String): Int? {
        val octets = ip.split(".")
        if (octets.size != 4) return null
        var result = 0
        for (o in octets) {
            val v = o.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            result = (result shl 8) or v
        }
        return result
    }
}

class SlidingWindowRateLimiter {
    private val timestamps = ConcurrentLinkedDeque<Long>()

    fun tryAcquire(maxPerMinute: Long): Boolean {
        val now = System.currentTimeMillis()
        val windowStart = now - 60_000L
        while (timestamps.peekFirst()?.let { it < windowStart } == true) {
            timestamps.pollFirst()
        }
        if (timestamps.size >= maxPerMinute.coerceAtLeast(1L)) {
            return false
        }
        timestamps.addLast(now)
        return true
    }
}

object BiometricLockHelper {
    private tailrec fun Context?.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    fun launchBiometricPrompt(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometric prompt requires Android 9+; use Security PIN + 2FA code.")
            return
        }
        val activity = context.findActivity() ?: run {
            onError("No active screen found for biometric check.")
            return
        }
        try {
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButton("Use PIN / 2FA", activity.mainExecutor) { _, _ ->
                    onError("Switched to PIN / 2FA verification")
                }
                .build()
            prompt.authenticate(
                CancellationSignal(),
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onError(errString?.toString() ?: "Biometric cancelled")
                    }

                    override fun onAuthenticationFailed() {
                        onError("Biometric not recognized. Try again or use PIN.")
                    }
                }
            )
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Biometric hardware unavailable on this device")
        }
    }
}
