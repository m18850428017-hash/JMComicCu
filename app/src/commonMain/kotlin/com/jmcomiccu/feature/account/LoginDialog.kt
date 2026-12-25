package com.jmcomiccu.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.vector
import com.jmcomiccu.navigation.AppRoute
import com.jmcomiccu.navigation.LocalNavigate
import com.zeroui.kit.components.DialogButtons
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.ManagedDialog
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextField
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Show

private val PasswordMask = OutputTransformation { replace(0, length, "•".repeat(length)) }

/** Sign-in dialog with links to the registration page and password reset. */
@Composable
fun LoginDialog(onDismiss: () -> Unit) {
    var mode by remember { mutableStateOf(AccountDialogMode.SignIn) }
    val navigate = LocalNavigate.current
    when (mode) {
        AccountDialogMode.SignIn -> SignInDialog(
            onDismiss = onDismiss,
            onRegister = {
                onDismiss()
                navigate(AppRoute.Register)
            },
            onForgot = { mode = AccountDialogMode.Forgot },
        )
        AccountDialogMode.Forgot -> ForgotPasswordDialog(onDismiss = onDismiss, onSignIn = { mode = AccountDialogMode.SignIn })
    }
}

/** Sign-in dialog: account and password; closes itself after a successful sign-in. */
@Composable
private fun SignInDialog(onDismiss: () -> Unit, onRegister: () -> Unit, onForgot: () -> Unit) {
    val account = appContainer().account
    val scope = rememberCoroutineScope()
    val username = rememberTextFieldState()
    val password = rememberTextFieldState()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showPassword by remember { mutableStateOf(false) }
    val passwordFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val failedText = stringResource(R.string.login_failed)
    val canSubmit = !busy && username.text.isNotBlank() && password.text.isNotEmpty()

    ManagedDialog(onDismiss = onDismiss, title = stringResource(R.string.login_title), dismissible = !busy) {
        val submit: () -> Unit = {
            if (canSubmit) {
                keyboard?.hide()
                busy = true
                error = null
                scope.launch {
                    when (val outcome = account.login(username.text.toString(), password.text.toString())) {
                        is Outcome.Ok -> close(onDismiss)
                        is Outcome.Err -> {
                            error = outcome.message.ifBlank { failedText }
                            busy = false
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                state = username,
                label = stringResource(R.string.login_username),
                useLabelAsPlaceholder = true,
                enabled = !busy,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                onKeyboardAction = { passwordFocus.requestFocus() },
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                state = password,
                label = stringResource(R.string.login_password),
                useLabelAsPlaceholder = true,
                enabled = !busy,
                lineLimits = TextFieldLineLimits.SingleLine,
                outputTransformation = if (showPassword) null else PasswordMask,
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = { submit() },
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) MiuixIcons.Symbol.Hide.vector() else MiuixIcons.Symbol.Show.vector(),
                            contentDescription = stringResource(R.string.login_toggle_password),
                            tint = ZeroTheme.colors.contentMuted,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().focusRequester(passwordFocus),
            )
            error?.let {
                Text(
                    text = it,
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.danger,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LinkText(stringResource(R.string.register_title), enabled = !busy) { close(onRegister) }
                LinkText(stringResource(R.string.forgot_title), enabled = !busy) { close(onForgot) }
            }
            DialogButtons(
                confirmText = stringResource(if (busy) R.string.login_busy else R.string.login_submit),
                onConfirm = submit,
                onCancel = { close(onDismiss) },
                confirmEnabled = canSubmit,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
