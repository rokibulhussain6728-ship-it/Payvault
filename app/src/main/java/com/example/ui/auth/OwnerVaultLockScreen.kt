package com.example.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.OwnerVaultSecrets
import com.example.security.BiometricLockHelper
import com.example.security.CryptoAnd2FA
import kotlinx.coroutines.delay

@Composable
fun OwnerVaultLockScreen(
    ownerEmail: String,
    secrets: OwnerVaultSecrets?,
    isBusy: Boolean,
    onSetupPin: (String) -> Unit,
    onUnlocked: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val needsPinSetup = secrets != null && secrets.pinHash.isBlank()

    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var totpInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var liveTotpPreview by remember { mutableStateOf("------") }
    var secondsRemaining by remember { mutableIntStateOf(30) }

    LaunchedEffect(secrets?.totpBase32) {
        val secret = secrets?.totpBase32.orEmpty()
        if (secret.isNotBlank()) {
            while (true) {
                liveTotpPreview = CryptoAnd2FA.generateTotpCode(secret)
                secondsRemaining = CryptoAnd2FA.totpRemainingSeconds()
                delay(1000L)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_security_shield_1797167985302),
                contentDescription = "Super Admin Vault Shield",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
            )

            Text(
                text = if (needsPinSetup) "Initialize Owner Vault 2FA" else "Super Admin Vault Locked",
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Verified Owner: $ownerEmail",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (secrets == null) {
                        Text(
                            text = "Loading encrypted Owner Vault metadata...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else if (needsPinSetup) {
                        Text(
                            text = "Set a 4–8 digit Master Security PIN. It is stored as a 10,000-round salted SHA-256 hash—never plaintext.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text("Create Master PIN (4-8 digits)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("setup_pin_input")
                        )
                        OutlinedTextField(
                            value = confirmPinInput,
                            onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPinInput = it },
                            label = { Text("Confirm Master PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input")
                        )
                        Button(
                            onClick = {
                                when {
                                    pinInput.length < 4 -> errorMsg = "PIN must be at least 4 digits."
                                    pinInput != confirmPinInput -> errorMsg = "PINs do not match."
                                    else -> {
                                        errorMsg = null
                                        onSetupPin(pinInput)
                                    }
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_pin_button")
                        ) {
                            Icon(Icons.Filled.Shield, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Lock & Initialize Owner Vault")
                        }
                    } else {
                        Text(
                            text = "Mandatory 2FA: Unlock with your Master Security PIN, Authenticator 6-digit TOTP, or Device Biometric.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                            label = { Text("Master Security PIN") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("unlock_pin_input")
                        )

                        OutlinedTextField(
                            value = totpInput,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) totpInput = it },
                            label = { Text("Or 6-Digit 2FA TOTP Code") },
                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("unlock_totp_input")
                        )

                        if (secrets.totpBase32.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Authenticator TOTP: $liveTotpPreview",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        text = "${secondsRemaining}s",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val pinOk = CryptoAnd2FA.verifyPin(pinInput, secrets.pinSalt, secrets.pinHash)
                                val totpOk = CryptoAnd2FA.verifyTotpCode(secrets.totpBase32, totpInput)
                                if (pinOk || totpOk) {
                                    errorMsg = null
                                    onUnlocked()
                                } else {
                                    errorMsg = "Invalid Security PIN or 2FA TOTP code."
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("unlock_vault_button")
                        ) {
                            Text("Verify & Enter Owner Command Center")
                        }

                        OutlinedButton(
                            onClick = {
                                BiometricLockHelper.launchBiometricPrompt(
                                    context = context,
                                    title = "PayVault Super Admin Auth",
                                    subtitle = "Confirm Owner identity for $ownerEmail",
                                    onSuccess = {
                                        errorMsg = null
                                        onUnlocked()
                                    },
                                    onError = { errorMsg = it }
                                )
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("biometric_unlock_button")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Biometric")
                        }
                    }

                    errorMsg?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            TextButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("lock_sign_out_button")
            ) {
                Text("Switch Google Account / Sign Out")
            }
        }
    }
}

@Composable
fun HighValueTwoFactorDialog(
    title: String,
    subtitle: String,
    secrets: OwnerVaultSecrets?,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
) {
    BackHandler { onDismiss() }
    val context = LocalContext.current
    var pinOrTotp by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = pinOrTotp,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinOrTotp = it },
                    label = { Text("Enter Master PIN or 6-Digit TOTP") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("high_value_2fa_input")
                )
                err?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(
                    onClick = {
                        BiometricLockHelper.launchBiometricPrompt(
                            context = context,
                            title = title,
                            subtitle = "Authorize high-value action",
                            onSuccess = onVerified,
                            onError = { err = it }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Fingerprint, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Approve with Biometric")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val s = secrets
                    val ok = s != null && (
                        (s.pinHash.isNotBlank() && CryptoAnd2FA.verifyPin(pinOrTotp, s.pinSalt, s.pinHash)) ||
                            (s.totpBase32.isNotBlank() && CryptoAnd2FA.verifyTotpCode(s.totpBase32, pinOrTotp))
                        )
                    if (ok) onVerified() else err = "Verification failed. Check PIN or 6-digit TOTP."
                },
                modifier = Modifier.testTag("high_value_confirm_button")
            ) {
                Text("Authorize")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
