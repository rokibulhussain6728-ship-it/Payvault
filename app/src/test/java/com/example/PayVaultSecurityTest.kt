package com.example

import com.example.data.gateway.TelecomCatalog
import com.example.security.CryptoAnd2FA
import com.example.security.DeviceSecurityHelper
import com.example.security.SlidingWindowRateLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayVaultSecurityTest {

    @Test
    fun pinHashingAndConstantTimeVerification() {
        val salt = CryptoAnd2FA.generateSaltHex()
        val hash = CryptoAnd2FA.hashPin("482910", salt)
        assertTrue(CryptoAnd2FA.verifyPin("482910", salt, hash))
        assertFalse(CryptoAnd2FA.verifyPin("482911", salt, hash))
        assertFalse(CryptoAnd2FA.verifyPin("", salt, hash))
    }

    @Test
    fun totpRfc6238GeneratesAndVerifiesSixDigitCode() {
        val secret = CryptoAnd2FA.generateTotpBase32Secret()
        val now = 1_765_000_000_000L
        val code = CryptoAnd2FA.generateTotpCode(secret, now)
        assertEquals(6, code.length)
        assertTrue(code.all(Char::isDigit))
        assertTrue(CryptoAnd2FA.verifyTotpCode(secret, code, now))
        assertFalse(CryptoAnd2FA.verifyTotpCode(secret, "abcdef", now))
    }

    @Test
    fun ipCidrWhitelistEnforcement() {
        val list = listOf("192.168.1.0/24", "10.0.0.5")
        assertTrue(DeviceSecurityHelper.isIpAllowed("192.168.1.42", list))
        assertTrue(DeviceSecurityHelper.isIpAllowed("10.0.0.5", list))
        assertFalse(DeviceSecurityHelper.isIpAllowed("172.16.0.9", list))
        assertTrue(DeviceSecurityHelper.isIpAllowed("172.16.0.9", emptyList()))
    }

    @Test
    fun slidingWindowRateLimiterEnforcesMaxPerMinute() {
        val limiter = SlidingWindowRateLimiter()
        assertTrue(limiter.tryAcquire(2))
        assertTrue(limiter.tryAcquire(2))
        assertFalse(limiter.tryAcquire(2))
    }

    @Test
    fun operatorAutoDetectionWorksForMobileSeries() {
        val jio = TelecomCatalog.detectMobileOperator("7011223344")
        assertNotNull(jio)
        assertEquals("Jio", jio?.operatorName)

        val airtel = TelecomCatalog.detectMobileOperator("9811223344")
        assertNotNull(airtel)
        assertEquals("Airtel", airtel?.operatorName)
    }
}
