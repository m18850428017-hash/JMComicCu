package com.jmcomiccu.data

import com.jmcomiccu.comic.AccountSource
import com.jmcomiccu.comic.Outcome
import com.jmcomiccu.comic.UserAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * Signed-in account, kept across launches.
 * The password lives only in [vault], encrypted, and is used to sign in again when the session expires.
 */
class AccountRepository(
    private val source: AccountSource,
    private val store: TextStore,
    private val vault: CredentialVault = MemoryCredentialVault(),
    private val refreshedAt: TextStore = MemoryTextStore(),
    private val clock: () -> Long = { com.jmcomiccu.platform.platformCurrentTimeMillis() },
) {
    private val mutable = MutableStateFlow(decode(store.read()))
    private val refreshLock = Mutex()

    /** Current account; null when signed out. */
    val account: StateFlow<UserAccount?> = mutable.asStateFlow()

    /** Signs in with [source], stores the returned account and the credentials. */
    suspend fun login(username: String, password: String): Outcome<UserAccount> {
        val name = username.trim()
        val outcome = source.login(name, password)
        if (outcome is Outcome.Ok) {
            save(outcome.value)
            runCatching { vault.save(Credentials(name, password)) }
            refreshedAt.write(clock().toString())
        }
        return outcome
    }

    /**
     * Signs in again with the saved credentials.
     * Returns true when a fresh session is in place, also when another caller refreshed it moments ago.
     * The account stays signed in on failure; only [logout] signs out.
     */
    suspend fun refreshSession(): Boolean = refreshLock.withLock {
        if (mutable.value == null) return@withLock false
        if (clock() - lastRefresh() < RecentRefreshMillis) return@withLock true
        val credentials = vault.read() ?: return@withLock false
        when (val outcome = source.login(credentials.username, credentials.password)) {
            is Outcome.Ok -> {
                save(outcome.value)
                refreshedAt.write(clock().toString())
                true
            }
            is Outcome.Err -> false
        }
    }

    /** Replaces the stored account summary, for example after the favorite count changed. */
    fun update(transform: (UserAccount) -> UserAccount) {
        mutable.value?.let { save(transform(it)) }
    }

    /** Signs out and forgets the account and its credentials. */
    fun logout() {
        source.logout()
        mutable.value = null
        store.write(null)
        vault.clear()
        refreshedAt.write(null)
    }

    private fun lastRefresh(): Long = refreshedAt.read()?.toLongOrNull() ?: 0L

    private fun save(account: UserAccount) {
        mutable.value = account
        store.write(JsonFormat.encodeToString(UserAccount.serializer(), account))
    }

    private fun decode(text: String?): UserAccount? =
        text?.let { runCatching { JsonFormat.decodeFromString(UserAccount.serializer(), it) }.getOrNull() }

    private companion object {
        val JsonFormat = Json { ignoreUnknownKeys = true }
        const val RecentRefreshMillis = 20_000L
    }
}
