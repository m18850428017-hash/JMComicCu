package com.jmcomiccu.feature.lines

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.jmcomiccu.R
import com.jmcomiccu.comic.LineHost
import com.jmcomiccu.comic.LineSource
import com.jmcomiccu.comic.LineState
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.core.appViewModel
import com.jmcomiccu.core.vector
import com.zeroui.kit.components.Icon
import com.zeroui.kit.components.IconButton
import com.zeroui.kit.components.IconHue
import com.zeroui.kit.components.ListRow
import com.zeroui.kit.components.ListSection
import com.zeroui.kit.components.LoadingIndicator
import com.zeroui.kit.components.PreferenceIcon
import com.zeroui.kit.components.SettingIcon
import com.zeroui.kit.components.Text
import com.zeroui.kit.components.ZeroPage
import com.zeroui.kit.theme.ZeroTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ConnectionSpeed
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Router

/** State of the lines page. */
@Immutable
data class LinesUiState(
    val loading: Boolean = true,
    val lines: LineState? = null,
    val error: String? = null,
    val probing: Boolean = false,
    /** Latency of the last speed test by host; null values mark hosts that did not answer. */
    val probes: Map<String, Long?> = emptyMap(),
    /** Image source being switched to; empty string for automatic choice. */
    val switchingShunt: String? = null,
    val message: String? = null,
)

/** Loads servers and image sources, runs speed tests and applies choices. */
class LinesViewModel(private val source: LineSource) : ViewModel() {
    private val state = MutableStateFlow(LinesUiState())

    val ui: StateFlow<LinesUiState> = state.asStateFlow()

    init {
        reload(showLoading = true)
    }

    fun reload(showLoading: Boolean = false) {
        viewModelScope.launch {
            if (showLoading) state.update { it.copy(loading = true, error = null) }
            when (val outcome = source.lines()) {
                is Outcome.Ok -> state.update { it.copy(loading = false, lines = outcome.value, error = null) }
                is Outcome.Err -> state.update { it.copy(loading = false, error = outcome.message) }
            }
        }
    }

    fun probe() {
        if (state.value.probing) return
        state.update { it.copy(probing = true, probes = emptyMap()) }
        viewModelScope.launch {
            val results = try {
                source.probeApiHosts()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                emptyList()
            }
            state.update { current ->
                current.copy(probing = false, probes = results.associate { it.host to it.latencyMillis })
            }
            reload()
        }
    }

    fun useApiHost(host: String?) {
        when (val outcome = source.useApiHost(host)) {
            is Outcome.Ok -> reload()
            is Outcome.Err -> state.update { it.copy(message = outcome.message) }
        }
    }

    fun useShunt(id: String?) {
        if (state.value.switchingShunt != null) return
        state.update { it.copy(switchingShunt = id.orEmpty(), message = null) }
        viewModelScope.launch {
            val outcome = source.useShunt(id)
            state.update {
                it.copy(switchingShunt = null, message = (outcome as? Outcome.Err)?.message)
            }
            reload()
        }
    }
}

private val ApiIcon = SettingIcon({ MiuixIcons.Symbol.Router.vector() }, { MiuixIcons.Symbol.Router.vector() }, IconHue.Teal)
private val ImageIcon = SettingIcon({ MiuixIcons.Symbol.Photos.vector() }, { MiuixIcons.Symbol.Photos.vector() }, IconHue.Purple)

/** API servers with speed test, and image sources. */
@Composable
fun LinesScreen(onBack: () -> Unit) {
    val viewModel = appViewModel(key = "lines") { LinesViewModel(lines) }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val lines = ui.lines

    ZeroPage(
        title = stringResource(R.string.lines_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = viewModel::probe, enabled = !ui.probing && lines != null) {
                Icon(
                    imageVector = MiuixIcons.Symbol.ConnectionSpeed.vector(),
                    contentDescription = stringResource(R.string.lines_probe),
                    tint = ZeroTheme.colors.content,
                )
            }
        },
    ) {
        if (lines == null) {
            item(key = "state") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                    if (ui.loading) {
                        LoadingIndicator()
                    } else {
                        Text(
                            text = ui.error?.ifBlank { null } ?: stringResource(R.string.load_failed),
                            style = ZeroTheme.typography.label,
                            color = ZeroTheme.colors.contentMuted,
                        )
                    }
                }
            }
            return@ZeroPage
        }
        item(key = "api") {
            ListSection(title = stringResource(R.string.lines_api)) {
                ChoiceRow(
                    title = stringResource(R.string.lines_auto),
                    summary = lines.apiCurrent?.let { stringResource(R.string.lines_current, it) },
                    icon = ApiIcon,
                    selected = lines.apiManual == null,
                    onClick = { viewModel.useApiHost(null) },
                )
                lines.apiHosts.forEach { host ->
                    ChoiceRow(
                        title = host.host,
                        summary = latencyText(host, ui),
                        selected = lines.apiManual == host.host,
                        onClick = { viewModel.useApiHost(host.host) },
                    )
                }
            }
        }
        item(key = "image") {
            ListSection(title = stringResource(R.string.lines_image)) {
                ChoiceRow(
                    title = stringResource(R.string.lines_auto),
                    summary = lines.imageCurrent?.let { stringResource(R.string.lines_image_current, it) },
                    icon = ImageIcon,
                    selected = lines.shunt == null,
                    busy = ui.switchingShunt == "",
                    onClick = { viewModel.useShunt(null) },
                )
                if (lines.shunts.isEmpty()) {
                    ListRow(
                        title = stringResource(R.string.lines_image_none),
                        summary = stringResource(R.string.retry),
                        onClick = { viewModel.reload() },
                    )
                }
                lines.shunts.forEach { shunt ->
                    ChoiceRow(
                        title = shunt.name,
                        selected = lines.shunt == shunt.id,
                        busy = ui.switchingShunt == shunt.id,
                        onClick = { viewModel.useShunt(shunt.id) },
                    )
                }
            }
        }
        item(key = "note") {
            Text(
                text = ui.message?.ifBlank { null } ?: stringResource(R.string.lines_note),
                style = ZeroTheme.typography.caption,
                color = if (ui.message.isNullOrBlank()) ZeroTheme.colors.contentMuted else ZeroTheme.colors.danger,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun latencyText(host: LineHost, ui: LinesUiState): String {
    if (ui.probing) return stringResource(R.string.lines_probing)
    if (host.host in ui.probes) {
        return ui.probes[host.host]?.let { stringResource(R.string.lines_latency, it) }
            ?: stringResource(R.string.lines_timeout)
    }
    if (!host.available) return stringResource(R.string.lines_unavailable)
    return host.latencyMillis?.let { stringResource(R.string.lines_latency, it) }
        ?: stringResource(R.string.lines_untested)
}

/** Row of a single-choice list with a check mark on the selected row. */
@Composable
private fun ChoiceRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    summary: String? = null,
    icon: SettingIcon? = null,
    busy: Boolean = false,
) {
    ListRow(
        title = title,
        summary = summary,
        startAction = icon?.let { { PreferenceIcon(it) } },
        endActions = {
            when {
                busy -> LoadingIndicator(modifier = Modifier.size(20.dp))
                selected -> Icon(
                    imageVector = MiuixIcons.Symbol.Ok.vector(),
                    contentDescription = null,
                    tint = ZeroTheme.colors.accent,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
        onClick = onClick,
    )
}
