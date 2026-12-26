package jp.fanbox.client

import jp.fanbox.api.Plan
import jp.fanbox.api.MockFanbox
import jp.fanbox.api.AccountTimelinePage
import jp.fanbox.api.Creator
import jp.fanbox.api.PageRef
import jp.fanbox.api.Detail
import jp.fanbox.api.FanboxImage
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import jp.fanbox.api.SupportedCreators
import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.LruCache
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import jp.fanbox.api.AccountTimeline
import jp.fanbox.api.FanboxAccount
import jp.fanbox.api.FanboxAccountApi
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.AccountFeed
import jp.fanbox.api.isFanboxSessionValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal enum class AccountStatus { Guest, Checking, SignedIn, Expired, Unverified }

internal data class AccountState(
    val current: FanboxAccount? = null,
    val saved: List<FanboxAccount> = emptyList(),
    val status: AccountStatus = AccountStatus.Guest,
    val busy: Boolean = true,
    val initialized: Boolean = false,
    val error: String? = null,
)

internal class Accounts(
    context: Context,
    private val scope: CoroutineScope,
    private val onSelection: (String?) -> Unit,
    private val isOnline: () -> Boolean,
    mock: MockFanbox? = null,
    private val showAdult: () -> Boolean,
) {
    val isMock = mock != null
    private val vault = if (isMock) null else SessionVault(context)
    private val api = FanboxAccountApi(::fanboxDeviceKey, mock) { android.util.Log.i("FanboxLike", it) }
    private val imageRequests = Semaphore(4)
    private val imageLocks = Array(16) { Mutex() }
    private data class ImageKey(val owner: String, val image: FanboxImage)
    private data class CachedImage(val data: ByteArray, val expiresAt: Long)
    private val imageCache = object : LruCache<ImageKey, CachedImage>(32 * 1024 * 1024) {
        override fun sizeOf(key: ImageKey, value: CachedImage): Int = value.data.size
    }
    private var imageCacheGeneration = 0L
    private val state = MutableStateFlow(AccountState())
    val ui = state.asStateFlow()
    private val followChanges = MutableStateFlow(0)
    val followRevision = followChanges.asStateFlow()
    private var accounts = StoredAccounts()
    private val storageLock = Mutex()
    private var lastCheck = -300_000L
    private var supportingIcons = emptyMap<String, FanboxImage>()

    init {
        scope.launch {
            try {
                accounts = if (isMock) StoredAccounts(
                    MockFanbox.users.first().id,
                    MockFanbox.users.map { StoredAccount(it, MockFanbox.session(it.id)) },
                ) else withContext(Dispatchers.IO) { requireNotNull(vault).read() }
                onSelection(accounts.activeId)
                checkActive()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                publish(AccountStatus.Guest, error = "保存したログイン情報を読み取れません。公式ログイン画面で再登録してください。")
            }
        }
    }

    fun recheck(force: Boolean = false) {
        if (state.value.busy || accounts.activeId == null || !isOnline() ||
            (!force && SystemClock.elapsedRealtime() - lastCheck < 300_000L)
        ) return
        val silent = !force && state.value.status == AccountStatus.SignedIn
        if (!silent) publish(AccountStatus.Checking, busy = true)
        scope.launch { checkActive(silent) }
    }

    fun select(id: String?) {
        if (id == accounts.activeId || (id != null && accounts.entries.none { it.profile.id == id })) return
        runAction { commit(accounts.copy(activeId = id)); checkActive() }
    }

    fun enterGuest(onSelected: () -> Unit) {
        runAction {
            commit(accounts.copy(activeId = null))
            publish(AccountStatus.Guest)
            onSelected()
        }
    }

    fun logout(id: String) {
        runAction {
            val removedSession = accounts.entries.firstOrNull { it.profile.id == id }?.session
            val removesActive = accounts.activeId == id
            commit(accounts.copy(
                activeId = accounts.activeId.takeUnless { removesActive },
                entries = accounts.entries.filterNot { it.profile.id == id },
            ))
            removedSession?.let(api::forgetSession)
            if (removesActive) publish(AccountStatus.Guest)
            else publish(state.value.status)
        }
    }

    suspend fun signIn(session: String): String? {
        if (state.value.busy || !isFanboxSessionValue(session)) return "ログインの準備ができていません。"
        val previous = state.value
        state.value = previous.copy(busy = true, error = null)
        return try {
            val verified = api.verifySession(session) ?: return "公式ページでログインを完了してください。"
            val profile = verified.account
            val entry = StoredAccount(profile, verified.session)
            withContext(NonCancellable) {
                clearArtworkCache()
                commit(accounts.copy(
                    activeId = profile.id,
                    entries = listOf(entry) + accounts.entries.filterNot { it.profile.id == profile.id },
                ))
                lastCheck = SystemClock.elapsedRealtime()
                publish(AccountStatus.SignedIn)
            }
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: FanboxProblem) {
            e.message ?: "ログイン状態を確認できませんでした。"
        } catch (_: Exception) {
            if (isOnline()) "ログインを保存できませんでした。接続または端末の設定をご確認ください。" else "オフラインです。接続が戻ってからログインしてください。"
        } finally {
            if (state.value.busy) state.value = previous.copy(busy = false)
        }
    }

    suspend fun timeline(id: String, source: AccountTimeline, page: AccountTimelinePage? = null): AccountFeed =
        withActiveSession(id) { session, profile -> api.timeline(session, source, profile.showAdultContent && showAdult(), page) }

    suspend fun searchCreators(id: String, query: String, page: Int) =
        withActiveSession(id) { session, profile ->
            api.searchCreators(session, query, page, profile.showAdultContent && showAdult())
        }

    suspend fun recommendedCreators(id: String) =
        withActiveSession(id) { session, profile ->
            api.recommendedCreators(session, profile.showAdultContent && showAdult())
        }

    suspend fun creator(id: String, creatorId: String): Creator =
        withActiveSession(id) { session, profile ->
            val allowAdult = profile.showAdultContent
            val creator = api.creator(session, creatorId, allowAdult)
            val fallbackIcon = supportingIcons[creatorId]?.takeIf { !it.adult || allowAdult }
            creator.copy(accountIcon = creator.accountIcon ?: fallbackIcon)
        }

    suspend fun creatorPages(id: String, creatorId: String): List<PageRef> =
        withActiveSession(id) { session, _ -> api.creatorPages(session, creatorId) }

    suspend fun creatorPosts(id: String, page: PageRef): AccountFeed =
        withActiveSession(id) { session, profile -> api.creatorPosts(session, page, profile.showAdultContent && showAdult()) }

    suspend fun plans(id: String, creatorId: String): List<Plan> =
        withActiveSession(id) { session, profile -> api.plans(session, creatorId, profile.showAdultContent && showAdult()) }

    suspend fun supportedCreators(id: String): SupportedCreators =
        withActiveSession(id) { session, profile ->
            api.supportedCreators(session, profile.showAdultContent)
        }.also { result ->
            supportingIcons = result.creators.mapNotNull { creator ->
                val creatorId = creator.creatorId
                val icon = creator.icon
                if (creatorId != null && icon != null) creatorId to icon else null
            }.toMap()
        }

    suspend fun post(id: String, postId: String): Detail =
        withActiveSession(id) { session, profile -> api.post(session, postId, profile.showAdultContent && showAdult()) }

    private fun canLoadImage(id: String, image: FanboxImage): Boolean {
        val current = state.value
        val profile = current.current ?: return false
        return current.status == AccountStatus.SignedIn && profile.id == id &&
            (!image.adult || (profile.showAdultContent && (image.avatar || showAdult())))
    }

    fun cachedImage(id: String, image: FanboxImage): ByteArray? {
        if (!canLoadImage(id, image)) return null
        val key = ImageKey(id, image)
        val cached = imageCache.get(key) ?: return null
        if (cached.expiresAt > SystemClock.elapsedRealtime()) return cached.data
        imageCache.remove(key)
        return null
    }

    fun clearArtworkCache() {
        imageCacheGeneration++
        imageCache.evictAll()
    }

    suspend fun image(id: String, image: FanboxImage): ByteArray? {
        val key = ImageKey(id, image)
        val lock = imageLocks[(key.hashCode() and Int.MAX_VALUE) % imageLocks.size]
        return lock.withLock {
            cachedImage(id, image)?.let { return@withLock it }
            val generation = imageCacheGeneration
            val bytes = imageRequests.withPermit {
                withActiveSession(id) { session, profile ->
                    if (image.adult && (!profile.showAdultContent || (!image.avatar && !showAdult()))) null
                    else api.image(session, image)
                }
            }
            if (generation != imageCacheGeneration || !canLoadImage(id, image)) return@withLock null
            bytes?.let { imageCache.put(key, CachedImage(it, SystemClock.elapsedRealtime() + 600_000)) }
            bytes
        }
    }

    suspend fun following(id: String): List<Creator> =
        withActiveSession(id) { session, profile -> api.following(session, profile.showAdultContent && showAdult()) }

    suspend fun follow(id: String, creator: Creator, following: Boolean): Creator =
        withActiveSession(id) { session, profile ->
            val creatorUserId = creator.userId ?: throw FanboxProblem("フォローに必要な情報を確認できません。")
            api.setFollow(session, id, creatorUserId, following)
            followChanges.value++
            val updated = api.creator(session, creator.id, profile.showAdultContent)
            if (updated.followed != following) throw FanboxProblem("フォローの反映を確認できませんでした。")
            updated
        }

    suspend fun storedAccountAvatar(id: String): ByteArray? = imageRequests.withPermit {
        val entry = accounts.entries.firstOrNull { it.profile.id == id } ?: return@withPermit null
        val session = entry.session ?: return@withPermit null
        val avatarUrl = entry.profile.icon ?: api.verifySession(session, id)?.account?.icon.also { saveRotation(session) }
        val avatar = avatarUrl?.let { jp.fanbox.api.fanboxImage(it, adult = false) } ?: return@withPermit null
        if (entry !in accounts.entries) return@withPermit null
        val bytes = api.image(session, avatar)
        bytes.takeIf { entry in accounts.entries }
    }

    suspend fun signInMock(id: String): String? {
        check(isMock)
        return signIn(MockFanbox.session(id))
    }

    fun officialBrowserSession(id: String?): String? =
        active()?.takeIf { it.profile.id == id && state.value.status == AccountStatus.SignedIn }?.session?.let(api::currentSession)

    fun browserSessionChanged(id: String, original: String, candidate: String) {
        if (isMock || original == candidate || officialBrowserSession(id) != original) return
        scope.launch {
            try {
                api.refreshFromBrowser(original, candidate, id)
            } catch (_: java.io.IOException) {
                // The pending rotation can be confirmed on the next online check.
            } finally {
                saveRotation(original)
            }
        }
    }

    suspend fun like(id: String, postId: String): Int? =
        withActiveSession(id) { session, profile ->
            val allowAdult = profile.showAdultContent && showAdult()
            try {
                api.likePost(session, id, postId)
            } catch (failure: FanboxProblem) {
                val latest = try { api.post(session, postId, allowAdult) } catch (_: java.io.IOException) { null }
                if (latest?.liked == true) return@withActiveSession latest.post.likes
                throw failure
            }
            val latest = try { api.post(session, postId, allowAdult) } catch (_: java.io.IOException) { null }
            if (latest?.liked == false) throw FanboxProblem("FANBOXでいいねの反映を確認できませんでした。")
            latest?.post?.likes
        }

    suspend fun comments(id: String, postId: String, offset: Int = 0) =
        withActiveSession(id) { session, _ -> api.comments(session, postId, offset) }

    suspend fun addComment(id: String, postId: String, message: String) =
        withActiveSession(id) { session, _ -> api.addComment(session, id, postId, message) }

    fun canExport(id: String, adult: Boolean): Boolean {
        val current = state.value
        return current.status == AccountStatus.SignedIn && current.current?.id == id &&
            (!adult || (current.current.showAdultContent && showAdult()))
    }

    suspend fun exportImage(id: String?, image: FanboxImage): ByteArray? =
        if (id == null) {
            if (image.adult) null else api.exportImage(null, image)
        } else withActiveSession(id) { session, profile ->
            if (image.adult && (!profile.showAdultContent || !showAdult())) null
            else api.exportImage(session, image)
        }

    private suspend fun <T> withActiveSession(id: String, request: suspend (String, FanboxAccount) -> T): T {
        val entry = active()?.takeIf { it.profile.id == id && state.value.status == AccountStatus.SignedIn }
        val session = entry?.session ?: if (!isOnline()) throw java.io.IOException("Offline")
            else throw FanboxProblem("ログイン状態を確認できません。マイページから確認してください。")
        val result = try {
            request(session, entry.profile)
        } finally {
            saveRotation(session)
        }
        val current = active()
        if (current?.profile?.id != id || state.value.status != AccountStatus.SignedIn ||
            current.profile.showAdultContent != entry.profile.showAdultContent
        ) throw CancellationException("FANBOX account changed")
        return result
    }

    private fun saveRotation(session: String) {
        if (api.currentSession(session) == session) return
        // A screen's request may be cancelled just after verification. Save in the account scope.
        scope.launch {
            try {
                storageLock.withLock { persist(accounts) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = state.value.copy(error = "更新されたログイン情報を保存できませんでした。")
            }
        }
    }

    private suspend fun checkActive(silent: Boolean = false) {
        val entry = active()
        if (entry == null) {
            publish(AccountStatus.Guest)
            return
        }
        val session = entry.session
        if (session == null) {
            publish(AccountStatus.Expired)
            return
        }
        if (!isOnline()) {
            publish(AccountStatus.Unverified, error = "オフラインです。接続が戻るとログイン状態を確認します。")
            return
        }
        lastCheck = SystemClock.elapsedRealtime()
        if (!silent) publish(AccountStatus.Checking, busy = true)
        try {
            val verified = api.verifySession(session, expectedId = entry.profile.id)
            if (silent && (state.value.busy || active() !== entry)) return
            if (verified == null) {
                publish(AccountStatus.Expired)
            } else {
                val updated = StoredAccount(verified.account, verified.session)
                if (updated != entry) {
                    commit(accounts.copy(entries = accounts.entries.map {
                        if (it.profile.id == verified.account.id) updated else it
                    }))
                }
                publish(AccountStatus.SignedIn)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            if (!silent) publish(AccountStatus.Unverified, error = e.connectionMessage(isOnline()))
            else lastCheck = -300_000L
        } finally {
            saveRotation(session)
        }
    }

    private fun runAction(action: suspend () -> Unit) {
        if (state.value.busy) return
        val previous = state.value
        state.value = previous.copy(busy = true, error = null)
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                state.value = previous.copy(busy = false, error = "アカウントの変更を保存できませんでした。")
            }
        }
    }

    private suspend fun commit(next: StoredAccounts) = storageLock.withLock { persist(next) }

    private suspend fun persist(requested: StoredAccounts) {
        val next = requested.copy(entries = requested.entries.map { entry ->
            val latest = entry.session?.let(api::currentSession)
            if (latest == entry.session) entry else entry.copy(session = latest)
        })
        if (next == accounts) return
        val changed = next.activeId != accounts.activeId
        val nextProfile = next.entries.firstOrNull { it.profile.id == next.activeId }?.profile
        if (changed || nextProfile?.showAdultContent != active()?.profile?.showAdultContent) {
            supportingIcons = emptyMap()
            clearArtworkCache()
        }
        // 書き込み途中にログイン画面を閉じても、永続状態と選択中のアカウントを一致させる。
        withContext(NonCancellable) {
            if (vault != null) withContext(Dispatchers.IO) { vault.write(next) }
            accounts = next
            if (changed) onSelection(next.activeId)
        }
    }

    private fun active() = accounts.entries.firstOrNull { it.profile.id == accounts.activeId }

    private fun publish(status: AccountStatus, busy: Boolean = false, error: String? = null) {
        if (status == AccountStatus.Expired) clearArtworkCache()
        state.value = AccountState(active()?.profile, accounts.entries.map { it.profile }, status, busy, initialized = true, error = error)
    }

    fun close() {
        clearArtworkCache()
        api.close()
    }
}

@Serializable
private data class StoredAccount(val profile: FanboxAccount, val session: String?) {
    override fun toString() = "StoredAccount(${profile.id})"
}

@Serializable
private data class StoredAccounts(val activeId: String? = null, val entries: List<StoredAccount> = emptyList())

private class SessionVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "fanbox-accounts-v1"))
    private val alias = "fanbox-account-aes-v1"

    fun read(): StoredAccounts {
        val sealed = try {
            file.readFully()
        } catch (_: java.io.FileNotFoundException) {
            return StoredAccounts()
        }
        require(sealed.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        return Json.decodeFromString(cipher.doFinal(sealed, 12, sealed.size - 12).decodeToString())
    }

    fun write(data: StoredAccounts) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        check(cipher.iv.size == 12)
        val encrypted = cipher.iv + cipher.doFinal(Json.encodeToString(data).encodeToByteArray())
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
    }
}

