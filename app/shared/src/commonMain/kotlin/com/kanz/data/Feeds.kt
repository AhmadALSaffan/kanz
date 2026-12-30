package com.kanz.data

import com.kanz.domain.*
import com.kanz.platform.Vault
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

val KanzJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** Encrypted copies of the server's answers, for opening the app without a connection. */
class SnapshotStore(private val dao: SnapshotDao, private val vault: Vault) {
    /** Goes up when the person signs out, so an answer that was on its way is not saved for the next person. */
    var owner = 0; private set
    suspend fun <T> read(name: String, serializer: KSerializer<T>): Snapshot<T>? {
        val row = dao.find(name) ?: return null
        val plain = vault.open(row.payload) ?: return null
        return runCatching { Snapshot(KanzJson.decodeFromString(serializer, plain.decodeToString()), Instant.fromEpochMilliseconds(row.savedAt)) }.getOrNull()
    }
    suspend fun <T> save(name: String, serializer: KSerializer<T>, value: Snapshot<T>) = dao.save(SnapshotEntity(name, vault.seal(KanzJson.encodeToString(serializer, value.value).encodeToByteArray()), value.at.toEpochMilliseconds()))
    suspend fun clear() { owner++; dao.clear() }
}

class CachedFeed<T>(private val name: String, private val serializer: KSerializer<T>, private val store: SnapshotStore, private val fetch: suspend () -> Outcome<T>) : Feed<T> {
    private val memory = MutableStateFlow<Snapshot<T>?>(null)
    private val lock = Mutex()
    private var opened = false
    val isWatched get() = memory.subscriptionCount.value > 0

    override val snapshot: Flow<Snapshot<T>?> = flow { open(); emitAll(memory) }
    private suspend fun open() = lock.withLock { if (!opened) { opened = true; if (memory.value == null) memory.value = store.read(name, serializer) } }

    override suspend fun refresh(): Problem? {
        open()
        val owner = store.owner
        return when (val answer = fetch()) {
            is Outcome.Ok -> { if (owner == store.owner) save(answer.value); null }
            is Outcome.Failed -> answer.problem
        }
    }
    suspend fun save(value: T) { val s = Snapshot(value, Clock.System.now()); memory.value = s; store.save(name, serializer, s) }
    suspend fun edit(change: (T) -> T) { memory.value?.let { save(change(it.value)) } }
    fun forget() { memory.value = null; opened = false }
}

/** Every feed of the app. After a change, the ones on screen refresh by themselves. */
class Feeds(private val store: SnapshotStore, private val scope: CoroutineScope) {
    private val all = mutableListOf<CachedFeed<*>>()
    private val sent = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val changes: SharedFlow<Unit> = sent.asSharedFlow()
    fun <T> feed(name: String, serializer: KSerializer<T>, fetch: suspend () -> Outcome<T>) = CachedFeed(name, serializer, store, fetch).also(all::add)
    fun changed() { sent.tryEmit(Unit); all.filter { it.isWatched }.forEach { scope.launch { it.refresh() } } }
    suspend fun clear() { store.clear(); all.forEach { it.forget() } }
}
