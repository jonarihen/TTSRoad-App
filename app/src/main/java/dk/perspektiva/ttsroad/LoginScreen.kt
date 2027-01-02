package dk.perspektiva.ttsroad

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.data.LoginField
import dk.perspektiva.ttsroad.data.LoginResult
import dk.perspektiva.ttsroad.data.ServerCapabilities
import dk.perspektiva.ttsroad.data.SessionState
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.probeableBaseUrl
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.ErrorDetails
import dk.perspektiva.ttsroad.ui.MetaText
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Why the login form is in front of the user: a failed attempt, or the server's word on why the
 * session ended. A polite live region (#352): a blind user who pressed SIGN IN otherwise heard
 * nothing at all, and the form simply seemed to hang.
 */
@Composable
internal fun LoginNotice(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun LoginScreen(repository: TtsRoadRepository, session: SessionState) {
    val scope = rememberCoroutineScope()
    // Empty rather than pre-filled with "https://": a pasted address used to land after the
    // pre-filled scheme as https://https://… (#361). normalizeBaseUrl assumes https:// anyway.
    var serverUrl by rememberSaveable { mutableStateOf(session.serverUrl) }
    // The last account used on this phone, or nothing: a pre-filled "admin" left people who were
    // only given a password unsure whether to change it (#362).
    var username by rememberSaveable { mutableStateOf(session.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var deviceName by rememberSaveable { mutableStateOf("${Build.MANUFACTURER} ${Build.MODEL}".trim()) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var totpCode by remember { mutableStateOf("") }
    var twoFactorRequired by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf<Job?>(null) }
    val isBusy = attempt != null
    var errorField by remember { mutableStateOf<LoginField?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorDetails by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    val sessionEnd by repository.sessionEnd.collectAsStateWithLifecycle()
    // A failed attempt has more to say than "your old token went stale", so it wins. Otherwise the
    // server's own wording explains which of expiry, revocation or a reset put the user here.
    val notice = error ?: sessionEnd?.message
    var probed by remember { mutableStateOf<ServerCapabilities?>(null) }
    var unreachable by remember { mutableStateOf(false) }

    // Capability discovery is public, so the URL can be checked before any credentials are typed.
    // Only once the host could be a real one (#361), and debounced, because "https://n" is usually
    // on its way to "https://nas" and a finished-looking "home.ex" to "home.example.dk" (#513).
    // No answer at all is said quietly once typing pauses; it never blocks Sign in, since the
    // server may simply not be up yet. A 404 is an older server and stays silent.
    val probeUrl = remember(serverUrl) { probeableBaseUrl(serverUrl) }
    LaunchedEffect(probeUrl) {
        probed = null
        unreachable = false
        val url = probeUrl ?: return@LaunchedEffect
        delay(800)
        val found = repository.resolvedCapabilitiesFor(url)
        probed = found?.takeIf { it.serverVersion != null }
        unreachable = found == null
    }

    fun clearError() {
        error = null
        errorField = null
        errorDetails = null
    }

    fun resetChallenge() {
        attempt?.cancel()
        attempt = null
        twoFactorRequired = false
        totpCode = ""
        clearError()
    }

    val codeFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(twoFactorRequired) {
        if (twoFactorRequired) codeFocus.requestFocus()
    }
    val complete = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank() &&
        (!twoFactorRequired || totpCode.isNotBlank())
    fun signIn() {
        if (isBusy || !complete) return
        focus.clearFocus()
        clearError()
        attempt = scope.launch {
            try {
                val result = repository.login(
                    baseUrl = serverUrl,
                    username = username,
                    password = password,
                    deviceName = deviceName,
                    totpCode = if (twoFactorRequired) totpCode else null,
                )
                ensureActive()
                when (result) {
                    LoginResult.Success -> Unit // session change navigates away
                    LoginResult.TotpRequired -> {
                        error = if (twoFactorRequired && totpCode.isNotBlank()) {
                            errorField = LoginField.Code
                            "Invalid authentication code"
                        } else {
                            null
                        }
                        twoFactorRequired = true
                    }

                    is LoginResult.Failure -> {
                        error = result.message
                        errorField = result.field
                        errorDetails = result.details
                    }
                }
            } finally {
                if (attempt === coroutineContext[Job]) attempt = null
            }
        }
    }

    Box(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                Modifier.fillMaxWidth().heightIn(min = 136.dp).clip(MaterialTheme.shapes.large),
                contentAlignment = Alignment.BottomStart,
            ) {
                BookJacket("TTSRoad", Modifier.matchParentSize())
                Box(
                    Modifier.matchParentSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, AarisColor.Bg.copy(alpha = 0.94f)))),
                )
                Row(
                    Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoadMark(Modifier.size(64.dp))
                    BasicText(
                        text = "TTSRoad",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displaySmall.copy(color = AarisColor.Ink),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = MaterialTheme.typography.labelLarge.fontSize,
                            maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
                        ),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "Sign in to your private server",
                style = MaterialTheme.typography.bodyLarge,
                color = AarisColor.Muted,
            )
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                shape = MaterialTheme.shapes.medium,
                value = serverUrl,
                onValueChange = {
                    if (serverUrl != it) {
                        resetChallenge()
                        password = ""
                        serverUrl = it
                    }
                },
                isError = errorField == LoginField.Address,
                label = { Text("Server address") },
                placeholder = { Text("https://ttsroad.example.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                supportingText = probed?.let { found ->
                    { MetaText(text = "${found.serverName} ${found.serverVersion}", color = AarisColor.Accent) }
                } ?: if (unreachable) {
                    { MetaText(text = "Can't reach this address yet") }
                } else {
                    null
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                shape = MaterialTheme.shapes.medium,
                value = username,
                onValueChange = {
                    if (username != it) {
                        resetChallenge()
                        username = it
                    }
                },
                label = { Text("Username") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                shape = MaterialTheme.shapes.medium,
                value = password,
                onValueChange = { password = it; clearError() },
                readOnly = isBusy,
                label = { Text("Password") },
                singleLine = true,
                isError = errorField == LoginField.Password,
                modifier = Modifier.fillMaxWidth().then(
                    if (errorField == LoginField.Password) {
                        Modifier.semantics { error(error.orEmpty()) }
                    } else Modifier,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = if (showAdvanced || twoFactorRequired) ImeAction.Next else ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { signIn() }),
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(
                        onClick = { showPassword = !showPassword },
                        modifier = Modifier.semantics {
                            contentDescription = if (showPassword) "Hide password" else "Show password"
                        },
                    ) { Text(if (showPassword) "Hide" else "Show") }
                },
            )
            // The device name only labels this sign-in under Device sessions, and the default is fine;
            // shown up front it read like one more thing that had to be filled in (#362).
            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    stateDescription = if (showAdvanced) "Expanded" else "Collapsed"
                },
            ) {
                Text("Phone name")
                Icon(if (showAdvanced) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
            if (showAdvanced) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("Phone name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    supportingText = { MetaText(text = "How this phone is listed under Device sessions") },
                )
            }
            if (twoFactorRequired) {
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = totpCode,
                    onValueChange = { totpCode = it; clearError() },
                    readOnly = isBusy,
                    isError = errorField == LoginField.Code,
                    label = { Text("Sign-in code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(codeFocus),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { signIn() }),
                    supportingText = {
                        MetaText(text = "The code from your authenticator app, or a recovery code")
                    },
                )
            }
            notice?.let {
                Spacer(modifier = Modifier.height(12.dp))
                LoginNotice(text = it)
                if (error != null) ErrorDetails(details = errorDetails)
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = ::signIn,
                enabled = complete && !isBusy,
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = AarisColor.BgRaise,
                    disabledContentColor = AarisColor.Dim,
                ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    when {
                        isBusy && twoFactorRequired -> "Checking code"
                        isBusy -> "Signing in"
                        twoFactorRequired -> "Check code"
                        else -> "Sign in"
                    },
                )
            }
        }
    }
}
