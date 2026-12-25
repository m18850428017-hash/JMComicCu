package com.jmcomiccu.platform

import kotlin.time.Clock
import kotlin.time.TimeSource

import kotlinx.atomicfu.atomic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Common IO exception used instead of the JVM-only java.io.IOException. */
open class IOException(message: String? = null, cause: Throwable? = null) : Exception(message, cause)
class SocketTimeoutException(message: String, cause: Throwable? = null) : IOException(message, cause)
class UnknownHostException(message: String = "Unknown host", cause: Throwable? = null) : IOException(message, cause)

@PublishedApi
internal val globalLock = SynchronizedObject()

/**
 * Common replacement for JVM `synchronized(lock) { ... }`. Serializes all callers on a
 * reentrant lock; the argument is kept so existing call sites stay unchanged.
 */
inline fun <T> platformSync(lock: Any, block: () -> T): T = synchronized(globalLock) { block() }

class AtomicInt(initial: Int = 0) {
    private val value = atomic(initial)
    fun get(): Int = value.value
    fun set(v: Int) { value.value = v }
    fun incrementAndGet(): Int { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur + 1)) return cur + 1 } }
    fun decrementAndGet(): Int { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur - 1)) return cur - 1 } }
    fun addAndGet(delta: Int): Int { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur + delta)) return cur + delta } }
    fun getAndSet(v: Int): Int { while (true) { val cur = value.value; if (value.compareAndSet(cur, v)) return cur } }
    fun compareAndSet(expect: Int, update: Int): Boolean = value.compareAndSet(expect, update)
    fun updateAndGet(f: (Int) -> Int): Int { while (true) { val cur = value.value; val next = f(cur); if (value.compareAndSet(cur, next)) return next } }
}

class AtomicLong(initial: Long = 0L) {
    private val value = atomic(initial)
    fun get(): Long = value.value
    fun set(v: Long) { value.value = v }
    fun incrementAndGet(): Long { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur + 1)) return cur + 1 } }
    fun decrementAndGet(): Long { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur - 1)) return cur - 1 } }
    fun addAndGet(delta: Long): Long { while (true) { val cur = value.value; if (value.compareAndSet(cur, cur + delta)) return cur + delta } }
    fun getAndSet(v: Long): Long { while (true) { val cur = value.value; if (value.compareAndSet(cur, v)) return cur } }
    fun compareAndSet(expect: Long, update: Long): Boolean = value.compareAndSet(expect, update)
    fun updateAndGet(f: (Long) -> Long): Long { while (true) { val cur = value.value; val next = f(cur); if (value.compareAndSet(cur, next)) return next } }
}

class AtomicBoolean(initial: Boolean = false) {
    private val value = atomic(initial)
    fun get(): Boolean = value.value
    fun set(v: Boolean) { value.value = v }
    fun getAndSet(v: Boolean): Boolean { while (true) { val cur = value.value; if (value.compareAndSet(cur, v)) return cur } }
    fun compareAndSet(expect: Boolean, update: Boolean): Boolean = value.compareAndSet(expect, update)
}

class AtomicReference<T>(initial: T) {
    private val value = atomic(initial)
    fun get(): T = value.value
    fun set(v: T) { value.value = v }
    fun getAndSet(v: T): T { while (true) { val cur = value.value; if (value.compareAndSet(cur, v)) return cur } }
    fun compareAndSet(expect: T, update: T): Boolean = value.compareAndSet(expect, update)
    fun updateAndGet(f: (T) -> T): T { while (true) { val cur = value.value; val next = f(cur); if (value.compareAndSet(cur, next)) return next } }
}

/** A small thread-safe map with the subset of ConcurrentHashMap used by the app. */
class SyncMap<K, V>(initial: Map<K, V> = emptyMap()) {
    private val lock = SynchronizedObject()
    private val map = HashMap<K, V>(initial)

    val size: Int get() = synchronized(lock) { map.size }
    val values: List<V> get() = synchronized(lock) { map.values.toList() }
    val keys: Set<K> get() = synchronized(lock) { map.keys.toSet() }
    val entries: List<Pair<K, V>> get() = synchronized(lock) { map.entries.map { it.key to it.value } }

    operator fun get(key: K): V? = synchronized(lock) { map[key] }
    operator fun set(key: K, value: V) { synchronized(lock) { map[key] = value } }
    fun put(key: K, value: V): V? = synchronized(lock) { map.put(key, value) }
    fun remove(key: K): V? = synchronized(lock) { map.remove(key) }
    fun remove(key: K, value: V): Boolean = synchronized(lock) {
        if (map.containsKey(key) && map[key] == value) { map.remove(key); true } else false
    }
    fun containsKey(key: K): Boolean = synchronized(lock) { map.containsKey(key) }
    fun putIfAbsent(key: K, value: V): V? = synchronized(lock) {
        val existing = map[key]
        if (existing == null) { map[key] = value; null } else existing
    }
    fun getOrPut(key: K, defaultValue: () -> V): V = synchronized(lock) {
        val existing = map[key]
        if (existing != null) existing else defaultValue().also { map[key] = it }
    }
    fun clear() { synchronized(lock) { map.clear() } }
    inline fun forEach(block: (K, V) -> Unit) { entries.forEach { block(it.first, it.second) } }
}

class SyncSet<T> {
    private val lock = SynchronizedObject()
    private val set = LinkedHashSet<T>()
    val size: Int get() = synchronized(lock) { set.size }
    fun add(value: T): Boolean = synchronized(lock) { set.add(value) }
    fun remove(value: T): Boolean = synchronized(lock) { set.remove(value) }
    fun contains(value: T): Boolean = synchronized(lock) { set.contains(value) }
    fun clear() { synchronized(lock) { set.clear() } }
    fun toList(): List<T> = synchronized(lock) { set.toList() }
    inline fun forEach(block: (T) -> Unit) { toList().forEach(block) }
}

enum class TimeUnit {
    NANOSECONDS,
    MICROSECONDS,
    MILLISECONDS,
    SECONDS,
    MINUTES;

    fun toMillis(value: Long): Long = when (this) {
        NANOSECONDS -> value / 1_000_000L
        MICROSECONDS -> value / 1_000L
        MILLISECONDS -> value
        SECONDS -> value * 1_000L
        MINUTES -> value * 60_000L
    }
}

/** Random alphanumeric name fragment for temporary files (best-effort, not security sensitive). */
fun secureRandomString(length: Int): String {
    val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
    val bytes = secureRandomBytesCompat(length)
    return buildString(length) { bytes.forEach { append(chars[(it.toInt() and 0x7F) % chars.length]) } }
}

expect fun secureRandomBytesCompat(size: Int): ByteArray


private val monotonicStart = TimeSource.Monotonic.markNow()

fun platformCurrentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()

fun platformNanoTime(): Long = monotonicStart.elapsedNow().inWholeNanoseconds
