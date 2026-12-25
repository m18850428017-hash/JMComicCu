package com.jmcomiccu.feature.agreement

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.jmcomiccu.R
import com.zeroui.kit.components.ButtonVariant
import com.zeroui.kit.components.Card
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.TextButton
import com.zeroui.kit.components.TextField
import com.zeroui.kit.components.ZeroPageFrame
import com.zeroui.kit.theme.ZeroTheme

/** Heading and paragraph of an agreement document. */
internal data class AgreementSection(val heading: String, val body: String)

/** Splits a document into sections: blocks separated by a blank line, the first line of each is its heading. */
internal fun parseAgreementSections(text: String): List<AgreementSection> =
    text.split("\n\n").mapNotNull { block ->
        val lines = block.trim().lines()
        val heading = lines.firstOrNull()?.trim().orEmpty()
        if (heading.isEmpty()) null else AgreementSection(heading, lines.drop(1).joinToString("\n").trim())
    }

/** True when [input] equals [phrase], ignoring whitespace and letter case. */
internal fun matchesAgreementPhrase(input: String, phrase: String): Boolean {
    val typed = input.filterNot(Char::isWhitespace)
    return typed.isNotEmpty() && typed.equals(phrase.filterNot(Char::isWhitespace), ignoreCase = true)
}

/** First-launch gate: the agreement documents and a field where the confirmation phrase has to be typed. */
@Composable
fun AgreementGate(onAccept: () -> Unit, onDecline: () -> Unit) {
    val phrase = stringResource(R.string.agreement_phrase)
    val field = rememberTextFieldState()
    val matched by remember(phrase) { derivedStateOf { matchesAgreementPhrase(field.text.toString(), phrase) } }
    val keyboard = LocalSoftwareKeyboardController.current

    ZeroPageFrame(title = stringResource(R.string.agreement_title)) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.agreement_intro),
                    style = ZeroTheme.typography.label,
                    color = ZeroTheme.colors.contentMuted,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            agreementDocuments()
            item(key = "confirm") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    val instruction = stringResource(R.string.agreement_instruction)
                    BasicText(
                        text = buildAnnotatedString {
                            append(instruction.substringBefore("%1\$s"))
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = ZeroTheme.colors.accent)) {
                                append(phrase)
                            }
                            append(instruction.substringAfter("%1\$s", ""))
                        },
                        style = ZeroTheme.typography.label.copy(lineHeight = 1.5.em, color = ZeroTheme.colors.content),
                    )
                    Spacer(Modifier.height(12.dp))
                    TextField(
                        state = field,
                        label = stringResource(R.string.agreement_input_hint),
                        useLabelAsPlaceholder = true,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { keyboard?.hide() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (field.text.isNotEmpty() && !matched) {
                        Text(
                            text = stringResource(R.string.agreement_mismatch),
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.danger,
                            modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(
                            text = stringResource(R.string.agreement_decline),
                            onClick = onDecline,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.agreement_accept),
                            onClick = {
                                keyboard?.hide()
                                onAccept()
                            },
                            enabled = matched,
                            variant = ButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** Read-only agreement documents for the settings stack. */
@Composable
fun AgreementPage(pad: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = pad.calculateTopPadding() + 4.dp, bottom = pad.calculateBottomPadding() + 24.dp),
    ) {
        agreementDocuments()
    }
}

private fun LazyListScope.agreementDocuments() {
    item(key = "disclaimer") {
        AgreementDocument(
            title = stringResource(R.string.agreement_disclaimer),
            text = stringResource(R.string.agreement_disclaimer_body),
        )
    }
    item(key = "terms") {
        AgreementDocument(
            title = stringResource(R.string.agreement_terms),
            text = stringResource(R.string.agreement_terms_body),
        )
    }
}

@Composable
private fun AgreementDocument(title: String, text: String) {
    val sections = remember(text) { parseAgreementSections(text) }
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = title,
            style = ZeroTheme.typography.body,
            fontWeight = FontWeight.SemiBold,
            color = ZeroTheme.colors.content,
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 12.dp)) {
            sections.forEach { section ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = section.heading,
                        style = ZeroTheme.typography.label,
                        fontWeight = FontWeight.Medium,
                        color = ZeroTheme.colors.content,
                    )
                    if (section.body.isNotEmpty()) {
                        Text(
                            text = section.body,
                            style = ZeroTheme.typography.label.copy(lineHeight = 1.6.em),
                            color = ZeroTheme.colors.contentMuted,
                        )
                    }
                }
            }
        }
    }
}
