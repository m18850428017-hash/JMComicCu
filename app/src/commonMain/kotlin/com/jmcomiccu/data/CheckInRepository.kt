package com.jmcomiccu.data

import kotlin.concurrent.Volatile

import androidx.compose.runtime.Immutable
import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.DailyCheckIn
import com.jmcomiccu.comic.DailyDay
import com.jmcomiccu.comic.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import com.jmcomiccu.platform.todayLocalDate

/** Check-in card state. */
@Immutable
data class CheckInState(
    val loading: Boolean = false,
    val info: DailyCheckIn? = null,
    val error: String? = null,
    val busy: Boolean = false,
    /** Message of the last check-in request. */
    val message: String? = null,
    /** True when [message] comes from an automatic check-in. */
    val automatic: Boolean = false,
)

/**
 * Check-in event of the signed-in account.
 *
 * While automatic check-in is on, the account checks in by itself at most once a day:
 * when it signs in, when the option is turned on and when the app comes to the foreground.
 *
 * @param autoStore account id and date of the last automatic check-in, as `id|yyyy-MM-dd`.
 */
class CheckInRepository(
    private val source: AccountSource,
    private val account: AccountRepository,
    autoEnabled: Flow<Boolean>,
    private val autoStore: TextStore,
    private val scope: CoroutineScope,
    private val today: () -> LocalDate = { todayLocalDate() },
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) {
    private val state = MutableStateFlow(CheckInState())
    private var loadJob: Job? = null
    private var loadedAt = 0L

    @Volatile
    private var autoOn = false

    val checkIn: StateFlow<CheckInState> = state.asStateFlow()

    init {
        scope.launch {
            combine(account.account.map { it?.id }.distinctUntilChanged(), autoEnabled.distinctUntilChanged()) { id, on ->
                id to on
            }.collect { (userId, on) ->
                autoOn = on
                if (userId == null) {
                    loadJob?.cancel()
                    state.value = CheckInState()
                } else {
                    load(userId, automatic = on && isDue(userId))
                }
            }
        }
    }

    /** Reloads the event; checks in when automatic check-in is due. */
    fun onForeground() {
        val userId = account.account.value?.id ?: return
        val due = autoOn && isDue(userId)
        if (due || clock() - loadedAt > RefreshIntervalMillis) load(userId, automatic = due)
    }

    fun refresh() {
        account.account.value?.id?.let { load(it, automatic = false) }
    }

    fun checkIn() {
        val userId = account.account.value?.id ?: return
        val info = state.value.info ?: return
        submit(userId, info, automatic = false)
    }

    /** Date of [day] in the current month when it is an unsigned day before today, or null. */
    fun makeUpDate(day: DailyDay): LocalDate? {
        if (day.signed) return null
        val number = day.dayOfMonth ?: return null
        val now = today()
        if (number < 1 || number >= now.day) return null
        return LocalDate(now.year, now.month, number)
    }

    /** Checks in for a past unsigned [day] of the event. */
    fun makeUp(day: DailyDay) {
        val userId = account.account.value?.id ?: return
        val info = state.value.info ?: return
        val date = makeUpDate(day) ?: return
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null, automatic = false) }
        scope.launch {
            when (val outcome = source.makeUpCheckIn(userId, info.dailyId, date)) {
                is Outcome.Ok -> {
                    state.update { it.copy(busy = false, message = outcome.value) }
                    load(userId, automatic = false, keepMessage = true)
                }
                is Outcome.Err -> state.update { it.copy(busy = false, message = outcome.message) }
            }
        }
    }

    private fun isDue(userId: String): Boolean = autoStore.read() != stamp(userId)

    private fun stamp(userId: String) = "$userId|${today()}"

    private fun load(userId: String, automatic: Boolean, keepMessage: Boolean = false) {
        loadJob?.cancel()
        state.update {
            it.copy(
                loading = true,
                error = null,
                message = if (keepMessage) it.message else null,
                automatic = keepMessage && it.automatic,
            )
        }
        loadJob = scope.launch {
            val outcome = source.dailyCheckIn(userId)
            loadedAt = clock()
            state.update { current ->
                when (outcome) {
                    is Outcome.Ok -> current.copy(loading = false, info = outcome.value, error = null)
                    is Outcome.Err -> current.copy(loading = false, error = outcome.message)
                }
            }
            if (automatic && outcome is Outcome.Ok) {
                val info = outcome.value
                if (info == null || info.signedToday) {
                    autoStore.write(stamp(userId))
                } else {
                    submit(userId, info, automatic = true)
                }
            }
        }
    }

    private fun submit(userId: String, info: DailyCheckIn, automatic: Boolean) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, message = null, automatic = false) }
        if (automatic) autoStore.write(stamp(userId))
        scope.launch {
            when (val outcome = source.checkIn(userId, info.dailyId)) {
                is Outcome.Ok -> {
                    autoStore.write(stamp(userId))
                    state.update { it.copy(busy = false, message = outcome.value, automatic = automatic) }
                    load(userId, automatic = false, keepMessage = true)
                }
                is Outcome.Err -> state.update { it.copy(busy = false, message = outcome.message, automatic = automatic) }
            }
        }
    }

    private companion object {
        const val RefreshIntervalMillis = 10 * 60 * 1000L
    }
}
