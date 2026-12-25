package com.jmcomiccu.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.vector
import com.jmcomiccu.feature.explore.TextEdge
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Show

private val RegisterMask = OutputTransformation { replace(0, length, "•".repeat(length)) }

/** Registration page: the account form, then the code sent by mail; signs in after the code is accepted. */
@Composable
fun RegisterScreen(onBack: () -> Unit) {
    val container = appContainer()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val username = rememberTextFieldState()
    val email = rememberTextFieldState()
    val password = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    val code = rememberTextFieldState()
    var female by rememberSaveable { mutableStateOf(false) }
    var codeStep by rememberSaveable { mutableStateOf(false) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var done by rememberSaveable { mutableStateOf(false) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val mismatch = stringResource(R.string.register_mismatch)
    val fallback = stringResource(R.string.load_failed)
    val sentText = stringResource(R.string.register_code_sent)
    val doneText = stringResource(R.string.register_done)

    val sendForm: () -> Unit = {
        if (password.text.toString() != confirm.text.toString()) {
            message = mismatch
            failed = true
        } else {
            keyboard?.hide()
            busy = true
            message = null
            scope.launch {
                val outcome = container.member.register(
                    username.text.toString().trim(),
                    email.text.toString().trim(),
                    password.text.toString(),
                    if (female) "Female" else "Male",
                )
                busy = false
                when (outcome) {
                    is Outcome.Ok -> {
                        failed = false
                        message = outcome.value.ifBlank { sentText }
                        codeStep = true
                    }
                    is Outcome.Err -> {
                        failed = true
                        message = outcome.message.ifBlank { fallback }
                    }
                }
            }
        }
    }
    val sendCode: () -> Unit = {
        keyboard?.hide()
        busy = true
        message = null
        scope.launch {
            val name = username.text.toString().trim()
            when (val outcome = container.member.confirmRegister(name, code.text.toString().trim())) {
                is Outcome.Ok -> {
                    val secret = password.text.toString()
                    if (secret.isNotEmpty() && container.account.login(name, secret) is Outcome.Ok) {
                        onBack()
                    } else {
                        busy = false
                        failed = false
                        done = true
                        message = outcome.value.ifBlank { doneText }
                    }
                }
                is Outcome.Err -> {
                    busy = false
                    failed = true
                    message = outcome.message.ifBlank { fallback }
                }
            }
        }
    }

    ZeroPageFrame(title = stringResource(R.string.register_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding() + 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = when {
                        !codeStep -> stringResource(R.string.register_intro)
                        email.text.isNotBlank() -> stringResource(R.string.register_code_hint, email.text.toString().trim())
                        else -> stringResource(R.string.register_code_hint_plain)
                    },
                    style = ZeroTheme.typography.label,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(horizontal = TextEdge, vertical = 8.dp),
                )
            }
            item(key = "form") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        RegisterField(username, stringResource(R.string.login_username), enabled = !busy && !done)
                        if (!codeStep) {
                            RegisterField(email, stringResource(R.string.register_email), enabled = !busy, keyboardType = KeyboardType.Email)
                            RegisterField(
                                state = password,
                                label = stringResource(R.string.login_password),
                                enabled = !busy,
                                keyboardType = KeyboardType.Password,
                                masked = !showPassword,
                                trailing = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) MiuixIcons.Symbol.Hide.vector() else MiuixIcons.Symbol.Show.vector(),
                                            contentDescription = stringResource(R.string.login_toggle_password),
                                            tint = ZeroTheme.colors.contentMuted,
                                        )
                                    }
                                },
                            )
                            RegisterField(
                                state = confirm,
                                label = stringResource(R.string.register_password_again),
                                enabled = !busy,
                                keyboardType = KeyboardType.Password,
                                masked = !showPassword,
                            )
                            Text(
                                text = stringResource(R.string.register_gender),
                                style = ZeroTheme.typography.caption,
                                color = ZeroTheme.colors.contentMuted,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    text = stringResource(R.string.register_male),
                                    onClick = { female = false },
                                    variant = if (female) ButtonVariant.Secondary else ButtonVariant.Primary,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.register_female),
                                    onClick = { female = true },
                                    variant = if (female) ButtonVariant.Primary else ButtonVariant.Secondary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            RegisterField(code, stringResource(R.string.register_code), enabled = !busy && !done)
                        }
                    }
                }
            }
            message?.takeIf { it.isNotBlank() }?.let { text ->
                item(key = "message") {
                    Text(
                        text = text,
                        style = ZeroTheme.typography.label,
                        color = if (failed) ZeroTheme.colors.danger else ZeroTheme.colors.success,
                        modifier = Modifier.padding(horizontal = TextEdge, vertical = 6.dp),
                    )
                }
            }
            item(key = "actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        done -> TextButton(
                            text = stringResource(R.string.register_have_account),
                            onClick = onBack,
                            variant = ButtonVariant.Primary,
                            minHeight = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        codeStep -> TextButton(
                            text = stringResource(if (busy) R.string.login_busy else R.string.register_finish),
                            onClick = sendCode,
                            enabled = !busy && username.text.isNotBlank() && code.text.isNotBlank(),
                            variant = ButtonVariant.Primary,
                            minHeight = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        else -> TextButton(
                            text = stringResource(R.string.register_submit),
                            onClick = sendForm,
                            enabled = !busy && username.text.isNotBlank() && email.text.isNotBlank() &&
                                password.text.isNotEmpty() && confirm.text.isNotEmpty(),
                            variant = ButtonVariant.Primary,
                            minHeight = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (!done) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            if (codeStep) {
                                LinkText(stringResource(R.string.register_restart), enabled = !busy) {
                                    codeStep = false
                                    message = null
                                }
                            } else {
                                LinkText(stringResource(R.string.register_have_code), enabled = !busy) {
                                    codeStep = true
                                    message = null
                                }
                            }
                            LinkText(stringResource(R.string.register_have_account), enabled = !busy, onClick = onBack)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegisterField(
    state: TextFieldState,
    label: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    masked: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    TextField(
        state = state,
        label = label,
        useLabelAsPlaceholder = true,
        enabled = enabled,
        lineLimits = TextFieldLineLimits.SingleLine,
        outputTransformation = if (masked) RegisterMask else null,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboardType),
        trailingIcon = trailing,
        modifier = Modifier.fillMaxWidth(),
    )
}
