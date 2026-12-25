package com.jmcomiccu.feature.comic

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.Text
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Send

private val CommentFieldShape = RoundedCornerShape(24.dp)
private val CommentFieldHeight = 48.dp
private val SendSize = 36.dp
private val SendInset = 6.dp

/**
 * Floating capsule input with the send button inside its trailing edge.
 * A non-null [onSignIn] turns the capsule into a sign-in button.
 */
@Composable
internal fun CommentField(
    state: TextFieldState,
    placeholder: String,
    canSend: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    sending: Boolean = false,
    focus: FocusRequester? = null,
    inputTransformation: InputTransformation? = null,
    sendOnEnter: Boolean = false,
    onSignIn: (() -> Unit)? = null,
) {
    val colors = ZeroTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val container = modifier
        .padding(horizontal = 12.dp, vertical = 8.dp)
        .heightIn(min = CommentFieldHeight)
        .clip(CommentFieldShape)
        .background(colors.card.copy(alpha = 0.85f))
    if (onSignIn != null) {
        Box(container.clickable(onClick = onSignIn).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
            Text(text = placeholder, style = ZeroTheme.typography.body, color = colors.contentMuted)
        }
        return
    }
    Row(modifier = container, verticalAlignment = Alignment.Bottom) {
        BasicTextField(
            state = state,
            enabled = enabled,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = CommentFieldHeight)
                .then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            textStyle = ZeroTheme.typography.body.copy(color = colors.content),
            cursorBrush = SolidColor(colors.accent),
            interactionSource = interaction,
            inputTransformation = inputTransformation,
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
            keyboardOptions = if (sendOnEnter) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
            onKeyboardAction = if (sendOnEnter) {
                { onSend() }
            } else {
                null
            },
            decorator = TextFieldDecorator { inner ->
                Box(Modifier.padding(start = 18.dp, end = 8.dp, top = 13.dp, bottom = 13.dp), contentAlignment = Alignment.CenterStart) {
                    if (state.text.isEmpty() && !focused) {
                        Text(
                            text = placeholder,
                            style = ZeroTheme.typography.body,
                            color = colors.contentMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        Box(
            modifier = Modifier
                .padding(SendInset)
                .size(SendSize)
                .clip(CircleShape)
                .background(if (canSend) colors.accent else colors.content.copy(alpha = 0.06f))
                .clickable(enabled = canSend && !sending, onClick = onSend),
            contentAlignment = Alignment.Center,
        ) {
            if (sending) {
                LoadingIndicator(modifier = Modifier.size(18.dp))
            } else {
                Icon(
                    imageVector = MiuixIcons.Symbol.Send.vector(),
                    contentDescription = stringResource(R.string.comments_send),
                    tint = if (canSend) colors.onAccent else colors.contentMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
