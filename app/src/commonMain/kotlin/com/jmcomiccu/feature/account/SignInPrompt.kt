package com.jmcomiccu.feature.account

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jmcomiccu.R
import com.jmcomiccu.core.vector
import com.jmcomiccu.navigation.AppRoute
import com.jmcomiccu.navigation.LocalNavigate
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.theme.ZeroTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.Date
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.Recent
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.icon.symbol.Update

/** Feature behind a sign-in wall, with the text and icon shown on its prompt. */
enum class SignInFeature(@StringRes val messageRes: Int) {
    General(R.string.login_required),
    Favorites(R.string.signin_msg_favorites),
    History(R.string.signin_msg_history),
    Notifications(R.string.signin_msg_notifications),
    TagFavorites(R.string.signin_msg_tags),
    Tracking(R.string.signin_msg_tracking),
    Tasks(R.string.signin_msg_tasks),
    CheckIn(R.string.signin_msg_checkin),
    TagBlock(R.string.signin_msg_block),
}

private fun SignInFeature.icon(): ImageVector = when (this) {
    SignInFeature.General -> MiuixIcons.Symbol.Profile.vector()
    SignInFeature.Favorites -> MiuixIcons.Symbol.Favorites.vector()
    SignInFeature.History -> MiuixIcons.Symbol.Recent.vector()
    SignInFeature.Notifications -> MiuixIcons.Symbol.Notifications.vector()
    SignInFeature.TagFavorites -> MiuixIcons.Symbol.Tags.vector()
    SignInFeature.Tracking -> MiuixIcons.Symbol.Update.vector()
    SignInFeature.Tasks -> MiuixIcons.Symbol.Tasks.vector()
    SignInFeature.CheckIn -> MiuixIcons.Symbol.Date.vector()
    SignInFeature.TagBlock -> MiuixIcons.Symbol.Blocklist.vector()
}

/**
 * Sign-in prompt sized to its content, for use inside lists.
 *
 * @param feature Page the prompt stands in for; picks the icon and the explanation.
 */
@Composable
fun SignInPrompt(modifier: Modifier = Modifier, feature: SignInFeature = SignInFeature.General) {
    var signIn by rememberSaveable { mutableStateOf(false) }
    if (signIn) LoginDialog(onDismiss = { signIn = false })
    val navigate = LocalNavigate.current
    val colors = ZeroTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(76.dp).background(colors.content.copy(alpha = 0.06f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = feature.icon(),
                contentDescription = null,
                tint = colors.content.copy(alpha = 0.72f),
                modifier = Modifier.size(34.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.signin_title),
            color = colors.content,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(feature.messageRes),
            color = colors.contentMuted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
        Spacer(Modifier.height(28.dp))
        TextButton(
            text = stringResource(R.string.login_submit),
            onClick = { signIn = true },
            variant = ButtonVariant.Primary,
            minHeight = 48.dp,
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        TextButton(
            text = stringResource(R.string.signin_register),
            onClick = { navigate(AppRoute.Register) },
            minHeight = 48.dp,
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.signin_privacy),
            color = colors.contentMuted.copy(alpha = 0.8f),
            fontSize = 12.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
    }
}

/** Full-page sign-in prompt, centred in the space below the top bar. */
@Composable
fun SignInPage(padding: PaddingValues, feature: SignInFeature) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
    ) {
        val height = maxHeight
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth().heightIn(min = height), contentAlignment = Alignment.Center) {
                SignInPrompt(modifier = Modifier.padding(bottom = 40.dp), feature = feature)
            }
        }
    }
}
