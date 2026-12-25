package com.jmcomiccu.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.Outcome
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch

/** Content shown by [LoginDialog]. */
internal enum class AccountDialogMode { SignIn, Forgot }

private val Mask = OutputTransformation { replace(0, length, "•".repeat(length)) }

/** Tappable accent text. */
@Composable
internal fun LinkText(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val accent = ZeroTheme.colors.accent
    Text(
        text = text,
        style = ZeroTheme.typography.caption,
        fontWeight = FontWeight.Medium,
        color = if (enabled) accent else ZeroTheme.colors.contentMuted,
        modifier = Modifier
            .clip(LinkShape)
            .background(accent.copy(alpha = if (enabled) 0.1f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

private val LinkShape = RoundedCornerShape(50)

@Composable
private fun DialogField(state: TextFieldState, label: String, enabled: Boolean, password: Boolean = false, email: Boolean = false) {
    TextField(
        state = state,
        label = label,
        useLabelAsPlaceholder = true,
        enabled = enabled,
        lineLimits = TextFieldLineLimits.SingleLine,
        outputTransformation = if (password) Mask else null,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = when {
                password -> KeyboardType.Password
                email -> KeyboardType.Email
                else -> KeyboardType.Text
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun DialogMessage(text: String?, error: Boolean) {
    text?.takeIf { it.isNotBlank() }?.let {
        Text(
            text = it,
            style = ZeroTheme.typography.caption,
            color = if (error) ZeroTheme.colors.danger else ZeroTheme.colors.success,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/** Sends a password reset mail. */
@Composable
internal fun ForgotPasswordDialog(onDismiss: () -> Unit, onSignIn: () -> Unit) {
    val member = appContainer().member
    val scope = rememberCoroutineScope()
    val email = rememberTextFieldState()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val fallback = stringResource(R.string.load_failed)

    ManagedDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.forgot_title),
        summary = stringResource(R.string.forgot_hint),
        dismissible = !busy,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogField(email, stringResource(R.string.register_email), !busy, email = true)
            DialogMessage(message, failed)
            LinkText(stringResource(R.string.register_have_account), enabled = !busy) { close(onSignIn) }
            DialogButtons(
                confirmText = stringResource(R.string.forgot_submit),
                confirmEnabled = !busy && email.text.isNotBlank(),
                onCancel = { close(onDismiss) },
                onConfirm = {
                    busy = true
                    message = null
                    scope.launch {
                        val outcome = member.forgotPassword(email.text.toString().trim())
                        busy = false
                        when (outcome) {
                            is Outcome.Ok -> {
                                failed = false
                                message = outcome.value
                            }
                            is Outcome.Err -> {
                                failed = true
                                message = outcome.message.ifBlank { fallback }
                            }
                        }
                    }
                },
            )
        }
    }
}
