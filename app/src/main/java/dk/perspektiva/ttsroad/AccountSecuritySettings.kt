package dk.perspektiva.ttsroad

import dk.perspektiva.ttsroad.ui.labelCase
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.data.AccountActionResult
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.TwoFactorSetup
import dk.perspektiva.ttsroad.data.TwoFactorStatus
import dk.perspektiva.ttsroad.data.hasUnsavedRecoveryCodes
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.ErrorDetails
import dk.perspektiva.ttsroad.ui.ErrorLine
import dk.perspektiva.ttsroad.ui.lastErrorDetailsFor
import dk.perspektiva.ttsroad.core.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Password and two-factor controls backed by the native account-security contract (#118). */
@Composable
internal fun AccountSecuritySettings(repository: TtsRoadRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<TwoFactorStatus?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var localBusy by remember { mutableStateOf(false) }
    val recoveryCodesOwner = LocalRecoveryCodesOwner.current
    val recoveryState by recoveryCodesOwner.state.collectAsStateWithLifecycle()
    val busy = localBusy || recoveryState.busy

    var showPassword by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    var setup by remember { mutableStateOf<TwoFactorSetup?>(null) }
    var authenticationCode by remember { mutableStateOf("") }
    var showReissueConfirmation by remember { mutableStateOf(false) }
    var showDisable by remember { mutableStateOf(false) }
    val authenticationCodeFocus = remember { FocusRequester() }

    fun rejected(message: String) {
        error = message
        note = null
    }

    LaunchedEffect(recoveryState) {
        if (recoveryState.codes.isNotEmpty()) {
            setup = null
            authenticationCode = ""
            showReissueConfirmation = false
            status = TwoFactorStatus(enabled = true, recoveryCodesRemaining = recoveryState.codes.size)
            note = "Two-factor authentication is on."
        }
    }

    LaunchedEffect(Unit) {
        runCatching { repository.twoFactorStatus() }
            .onSuccess { status = it }
            .onFailure { rejected(it.message ?: "Could not read two-factor status") }
    }

    SettingsSectionHeader(SettingsSection.AccountSecurity)
    AarisCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetaText(text = "Password")
            MetaText(
                text = "Changing it signs every other browser and device out. This phone adopts " +
                    "the replacement session the server returns.",
                color = AarisColor.Dim,
            )
            OutlinedButton(
                onClick = {
                    error = null
                    showPassword = true
                },
                enabled = !busy,
                shape = RectangleShape,
            ) {
                Text(labelCase("Change password"))
            }

            HorizontalDivider(thickness = 1.dp, color = AarisColor.Line)

            MetaText(text = "Two-factor authentication")
            MetaText(
                text = when (val current = status) {
                    null -> "Checking this account…"
                    else -> if (current.enabled) {
                        "On · ${current.recoveryCodesRemaining} recovery codes left"
                    } else {
                        "Off · an authenticator code will be required after your password when on."
                    }
                },
                color = if (status?.enabled == true) AarisColor.Ok else AarisColor.Dim,
            )

            if (status?.enabled == true) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            error = null
                            showReissueConfirmation = true
                        },
                        enabled = !busy,
                        shape = RectangleShape,
                    ) {
                        Text(labelCase("New codes"))
                    }
                    OutlinedButton(
                        onClick = {
                            error = null
                            showDisable = true
                        },
                        enabled = !busy,
                        shape = RectangleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AarisColor.Danger),
                    ) {
                        Text(labelCase("Turn off"))
                    }
                }
            } else if (status != null) {
                OutlinedButton(
                    onClick = {
                        localBusy = true
                        error = null
                        scope.launch {
                            when (val result = repository.startTwoFactorSetup()) {
                                is AccountActionResult.Done -> {
                                    setup = result.value
                                    authenticationCode = ""
                                }
                                is AccountActionResult.Refused -> rejected(result.message)
                                AccountActionResult.Unsupported -> rejected(
                                    "This server no longer offers account security.",
                                )
                            }
                            localBusy = false
                        }
                    },
                    enabled = !busy,
                    shape = RectangleShape,
                ) {
                    Text(labelCase("Set up 2FA"))
                }
            }

            error?.let { ErrorLine(it) }
            recoveryState.error?.let { ErrorLine(it) }
            note?.let { MetaText(text = it, color = AarisColor.Ok) }
        }
    }

    if (showPassword) {
        AlertDialog(
            onDismissRequest = { if (!busy) showPassword = false },
            title = { Text("Change password") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PasswordField("Current password", currentPassword) { currentPassword = it }
                    PasswordField("New password", newPassword) { newPassword = it }
                    PasswordField("Repeat new password", confirmPassword) { confirmPassword = it }
                    if (newPassword.isNotEmpty() && confirmPassword.isNotEmpty() &&
                        newPassword != confirmPassword
                    ) {
                        MetaText(text = "The new passwords do not match.", color = AarisColor.Danger)
                    }
                    error?.let { ErrorLine(it) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && currentPassword.isNotBlank() && newPassword.isNotBlank() &&
                        newPassword == confirmPassword,
                    onClick = {
                        localBusy = true
                        error = null
                        scope.launch {
                            when (val result = repository.changePassword(currentPassword, newPassword)) {
                                is AccountActionResult.Done -> {
                                    showPassword = false
                                    currentPassword = ""
                                    newPassword = ""
                                    confirmPassword = ""
                                    note = "Password changed. Every other session was signed out."
                                }
                                is AccountActionResult.Refused -> rejected(result.message)
                                AccountActionResult.Unsupported -> rejected(
                                    "This server no longer offers password changes.",
                                )
                            }
                            localBusy = false
                        }
                    },
                ) { Text(labelCase("Change")) }
            },
            dismissButton = {
                TextButton(onClick = { showPassword = false }, enabled = !busy) { Text(labelCase("Cancel")) }
            },
        )
    }

    setup?.let { provisional ->
        LaunchedEffect(provisional) { authenticationCodeFocus.requestFocus() }
        SecureWindow()
        AlertDialog(
            onDismissRequest = { if (!busy) setup = null },
            properties = SecretDialogProperties,
            title = { Text("Connect an authenticator") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetaText(
                        text = "Open this account in your authenticator, then enter its six-digit code.",
                        color = AarisColor.Dim,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    // Only an authenticator link: the server names it, and opening whatever it
                    // named would let it start any activity that takes a URL.
                    provisional.otpauthUri?.takeIf { it.startsWith("otpauth:", ignoreCase = true) }?.let { uri ->
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
                                }.onFailure {
                                    rejected("No authenticator app could open the setup link.")
                                }
                            },
                            shape = RectangleShape,
                        ) { Text(labelCase("Open authenticator")) }
                    }
                    MetaText(text = "Manual key")
                    Text(provisional.secret)
                    OutlinedTextField(
                        value = authenticationCode,
                        onValueChange = { authenticationCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("Authentication code") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            imeAction = ImeAction.Done,
                        ),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(authenticationCodeFocus),
                    )
                    error?.let { ErrorLine(it) }
                    recoveryState.error?.let { ErrorLine(it) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && authenticationCode.length == 6,
                    onClick = {
                        error = null
                        recoveryCodesOwner.enable(authenticationCode)
                    },
                ) { Text(labelCase("Enable")) }
            },
            dismissButton = {
                TextButton(onClick = { setup = null }, enabled = !busy) { Text(labelCase("Cancel")) }
            },
        )
    }

    if (showReissueConfirmation) {
        ReplaceRecoveryCodesDialog(
            busy = busy,
            error = error ?: recoveryState.error,
            onDismiss = { showReissueConfirmation = false },
            onReplace = { password ->
                error = null
                recoveryCodesOwner.reissue(password)
            },
        )
    }

    if (showDisable) {
        DisableTwoFactorDialog(
            busy = busy,
            error = error,
            onDismiss = { showDisable = false },
            onDisable = { password, code ->
                localBusy = true
                error = null
                scope.launch {
                    // One attempt per tap, never retried: a wrong password or code counts against
                    // the server's login throttle, and the server's own words say which it was.
                    try {
                        when (val result = repository.disableTwoFactor(password, code)) {
                            is AccountActionResult.Done -> {
                                showDisable = false
                                status = TwoFactorStatus(enabled = false)
                                note = "Two-factor authentication is off."
                            }
                            is AccountActionResult.Refused -> rejected(result.message)
                            AccountActionResult.Unsupported -> rejected(
                                "This server no longer offers two-factor changes.",
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        rejected(e.userMessage("Could not turn off two-factor authentication"))
                    } finally {
                        localBusy = false
                    }
                }
            },
        )
    }
}

/**
 * Asks for the password before the codes are replaced: each one stands in for the authenticator,
 * so a signed-in phone alone must not be able to mint them. The field lives here so a dismissal
 * forgets it.
 */
@Composable
private fun ReplaceRecoveryCodesDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onReplace: (password: String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Replace recovery codes?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Every old recovery code will stop working immediately.")
                PasswordField("Current password", password) { password = it }
                error?.let { ErrorLine(it) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && password.isNotBlank(),
                onClick = { onReplace(password) },
            ) { Text(labelCase("Replace")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(labelCase("Cancel")) }
        },
    )
}

/**
 * Asks for the password **and** a current second factor before the factor can be removed
 * (TTSRoad#423): a stolen session plus a phished password must not be enough on their own.
 *
 * The fields live here rather than in the caller so that a dismissal forgets them — the password
 * and a still-valid code should not sit in composition state after the dialog is gone.
 */
@Composable
internal fun DisableTwoFactorDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onDisable: (password: String, code: String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Turn off two-factor authentication?") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "Enter your current password and a code from your authenticator app, " +
                        "or one of your recovery codes.",
                )
                PasswordField("Current password", password) { password = it }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Authenticator code or recovery code") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    MetaText(
                        text = it,
                        color = AarisColor.Danger,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    ErrorDetails(details = lastErrorDetailsFor(it))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && password.isNotBlank() && code.isNotBlank(),
                onClick = { onDisable(password, code.trim()) },
            ) { Text(labelCase("Turn off")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(labelCase("Cancel")) }
        },
    )
}

@Composable
internal fun RecoveryCodesDialog(owner: RecoveryCodesOwner) {
    val recoveryState by owner.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    if (hasUnsavedRecoveryCodes(recoveryState.codes)) {
        val codes = recoveryState.codes
        SecureWindow()
        AlertDialog(
            onDismissRequest = {},
            properties = SecretDialogProperties,
            title = { Text("Save these recovery codes") },
            text = {
                Column {
                    Text("Each code works once. Store them somewhere outside this phone.")
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(codes.joinToString("\n"))
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { shareRecoveryCodes(context, codes) },
                        shape = RectangleShape,
                    ) { Text(labelCase("Share a copy")) }
                }
            },
            confirmButton = {
                TextButton(onClick = owner::acknowledge) { Text(labelCase("I saved them")) }
            },
        )
    }
}

@Composable
private fun PasswordField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun shareRecoveryCodes(context: android.content.Context, codes: List<String>) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "TTSRoad recovery codes")
        putExtra(Intent.EXTRA_TEXT, codes.joinToString("\n"))
    }
    context.startActivity(Intent.createChooser(intent, "Save recovery codes"))
}
