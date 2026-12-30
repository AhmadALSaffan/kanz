package com.kanz.data

import com.kanz.core.*
import com.kanz.domain.*
import com.kanz.platform.SignatureCheck
import com.kanz.platform.Vault
import kotlin.io.encoding.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * The profile picture, kept encrypted on the phone like other data. It is only shown when the server's signature fits this person and this picture.
 * The public key is fetched once after signing in and stays in the vault.
 */
class ProfilePhotos(private val api: ApiClient, feeds: Feeds, private val session: SessionRepository, private val vault: Vault, private val check: SignatureCheck, private val scope: CoroutineScope, private val work: CoroutineDispatcher = Dispatchers.Default) : PhotoRepository {
    private val wanted = session.state.map { it.userOrNull?.let { u -> u.id to u.photo } }.distinctUntilChanged()
    private var genuine: PhotoDto? = null
    private val feed = feeds.feed("photo", PhotoDto.serializer()) {
        val version = session.state.value.userOrNull?.photo
        // Pictures are big, so the same one is not loaded again.
        genuine?.takeIf { it.version == version }?.let { Outcome.Ok(it) } ?: api.get("me/photo")
    }

    override val photo: Flow<ByteArray?> = combine(wanted, feed.snapshot) { person, saved ->
        val (userId, version) = person ?: return@combine null
        if (version == null) return@combine null
        val picture = saved?.value?.takeIf { it.version == version }
        val image = picture?.let { verified(userId, it) }
        genuine = picture.takeIf { image != null }
        if (picture == null) scope.launch { feed.refresh() }
        image
    }.distinctUntilChanged { a, b -> a contentEquals b }.flowOn(work)

    private suspend fun verified(userId: String, photo: PhotoDto): ByteArray? {
        val key = vault.get("photoKey") ?: api.get<AuthConfig>("auth/config").valueOrNull?.photoKey?.also { vault.put("photoKey", it) } ?: return null
        return runCatching { Base64.decode(photo.image).takeIf { check.genuine(Base64.decode(key), PhotoRules.signed(userId, it), Base64.decode(photo.signature)) } }.getOrNull()
    }

    override suspend fun save(jpeg: ByteArray): Outcome<Unit> = api.put<UserDto>("me/photo", SavePhotoRequest(withContext(work) { Base64.encode(jpeg) })).map { session.refreshUser(); Unit }
    override suspend fun remove(): Outcome<Unit> = api.delete("me/photo").onOk { session.refreshUser() }
}
