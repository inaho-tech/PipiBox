package jp.fanbox.client

import kotlinx.coroutines.launch
import jp.fanbox.api.MockFanbox
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.ByteArrayOutputStream
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import jp.fanbox.api.Creator
import jp.fanbox.api.FanboxRepository
import jp.fanbox.api.Post
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class Preferences(
    val welcomeComplete: Boolean = false,
    val alwaysWelcome: Boolean = false,
    val mockUser: Boolean = false,
    val lockOnBackground: Boolean = false,
    val theme: String = "system",
    val dynamicColor: Boolean = true,
    val accentColor: String = "blue",
    val glass: Boolean = true,
    val hideNavigation: Boolean = false,
    val focusMode: Boolean = false,
    val cardStyle: String = "standard",
    val history: Boolean = true,
    val adultContent: Boolean = true,
    val recommendations: Boolean = true,
    val scrollbar: Boolean = true,
    val readingSize: Int = 18,
    val readingLine: Int = 27,
    val readingMargin: Int = 20,
)

@Serializable
data class ReadingPosition(val index: Int, val offset: Int)

@Serializable
data class SavedPost(
    val post: Post,
    val later: Boolean = false,
    val read: Boolean = false,
    val opened: Long = 0,
    val position: ReadingPosition? = null,
    val collections: Set<String> = emptySet(),
)

@Serializable
data class SavedCreator(
    val creator: Creator,
    val favorite: Boolean = false,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val note: String = "",
    val added: Long = 0,
    val opened: Long = 0,
)

@Serializable
data class LocalData(
    val preferences: Preferences = Preferences(),
    val creators: Map<String, SavedCreator> = emptyMap(),
    val posts: Map<String, SavedPost> = emptyMap(),
    val searches: List<String> = emptyList(),
    val collections: List<String> = emptyList(),
    @Transient val accountId: String? = null,
)

class ClientStore(application: Application) : AndroidViewModel(application) {
    private val json = Json { ignoreUnknownKeys = true }
    private val settings = application.getSharedPreferences("client_settings", 0)
    private val realGuest = application.getSharedPreferences("public_library", 0)
    private val initialPreferences = globalPreferences(load(realGuest).preferences)
    internal val mockMode = initialPreferences.mockUser
    internal val updates = AppUpdates(application, viewModelScope, mockMode)
    private val mock = if (mockMode) MockFanbox(mockArtwork(application, R.drawable.mock_artwork, 800, 480), mockArtwork(application, R.drawable.mock_avatar, 256, 256)) else null
    private val guest = if (mockMode) application.getSharedPreferences("mock_guest_library", 0) else realGuest
    private var partition = guest
    private val state = MutableStateFlow(load(guest).copy(preferences = initialPreferences))
    val local = state.asStateFlow()
    val repository = FanboxRepository(mock)
    internal val appLock = AppLock(application)
    internal val connection = ConnectionStatus(application)
    internal val accounts = Accounts(
        application, viewModelScope, ::switchLibrary, { mockMode || connection.online.value }, mock,
    ) { state.value.preferences.adultContent }

    private fun load(storage: android.content.SharedPreferences) = try {
        storage.getString("state", null)?.let { json.decodeFromString<LocalData>(it) } ?: LocalData()
    } catch (_: SerializationException) {
        LocalData()
    }

    private fun globalPreferences(fallback: Preferences) = try {
        settings.getString("preferences", null)?.let { json.decodeFromString<Preferences>(it) } ?: fallback
    } catch (_: SerializationException) {
        fallback
    }

    private fun switchLibrary(id: String?) {
        val preferences = state.value.preferences
        partition = if (id == null) guest else getApplication<Application>().getSharedPreferences(if (mockMode) "mock_library_$id" else "library_$id", 0)
        state.value = load(partition).copy(accountId = id, preferences = preferences)
        if (mockMode && id != null && !partition.contains("state")) seedMockLibrary(id, partition)
    }

    private fun seedMockLibrary(id: String, storage: android.content.SharedPreferences) {
        viewModelScope.launch {
            val post = repository.post("101").post
            val creator = repository.creator(post.creatorId)
            if (state.value.accountId == id && !storage.contains("state")) {
                update {
                    it.copy(
                        creators = mapOf(creator.id to SavedCreator(creator, favorite = true)),
                        posts = mapOf(post.id to SavedPost(post, later = true, collections = setOf("制作ノート"))),
                        searches = listOf("サンプル制作室"),
                        collections = listOf("制作ノート"),
                    )
                }
            }
        }
    }

    private fun update(transform: (LocalData) -> LocalData) {
        val previous = state.value
        val next = transform(previous)
        if (next == previous) return
        partition.edit().putString("state", json.encodeToString(next)).apply()
        state.value = next
    }

    fun preferences(transform: (Preferences) -> Preferences) {
        val current = state.value.preferences
        val next = transform(current)
        if (current.adultContent && !next.adultContent) accounts.clearArtworkCache()
        settings.edit().putString("preferences", json.encodeToString(next)).apply()
        update { it.copy(preferences = next) }
    }

    fun creator(creator: Creator, owner: String?, transform: (SavedCreator) -> SavedCreator) = update {
        if (it.accountId != owner) return@update it
        val current = it.creators[creator.id] ?: SavedCreator(creator, added = System.currentTimeMillis())
        it.copy(creators = it.creators + (creator.id to transform(current.copy(creator = creator))))
    }

    fun visit(creator: Creator, owner: String?) {
        if (local.value.preferences.history) creator(creator, owner) { it.copy(opened = System.currentTimeMillis()) }
    }

    fun post(post: Post, owner: String?, readable: Boolean = post.canRead, transform: (SavedPost) -> SavedPost) {
        if (readable) updateSavedPost(post, owner, transform)
    }

    fun toggleLater(post: Post, owner: String?) = updateSavedPost(post, owner) { it.copy(later = !it.later) }

    private fun updateSavedPost(post: Post, owner: String?, transform: (SavedPost) -> SavedPost) {
        if ((post.adult && owner == null) || state.value.accountId != owner) return
        update {
            val current = it.posts[post.id] ?: SavedPost(post)
            it.copy(posts = it.posts + (post.id to transform(current.copy(post = post))))
        }
    }

    fun visit(post: Post, owner: String?, readable: Boolean) = post(post, owner, readable) {
        it.copy(read = true, opened = if (local.value.preferences.history) System.currentTimeMillis() else it.opened)
    }

    fun search(query: String, owner: String?) = update {
        if (it.accountId != owner) return@update it
        if (it.preferences.history) it.copy(searches = (listOf(query) + (it.searches - query)).take(25)) else it
    }

    fun deleteSearch(owner: String?, query: String? = null) = update {
        if (it.accountId != owner) return@update it
        it.copy(searches = if (query == null) emptyList() else it.searches - query)
    }

    fun addCollection(name: String, owner: String?) = update {
        if (it.accountId != owner) return@update it
        it.copy(collections = (it.collections + name.trim().take(45)).filter(String::isNotBlank).distinct())
    }

    fun removeCollection(name: String, owner: String?) = update {
        if (it.accountId != owner) return@update it
        it.copy(collections = it.collections - name, posts = it.posts.mapValues { (_, post) ->
            post.copy(collections = post.collections - name)
        })
    }

    override fun onCleared() {
        connection.close()
        accounts.close()
        repository.close()
    }
}

private fun mockArtwork(application: Application, drawableId: Int, width: Int, height: Int): ByteArray {
    val artwork = requireNotNull(application.getDrawable(drawableId))
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    return try {
        artwork.setBounds(0, 0, bitmap.width, bitmap.height)
        artwork.draw(Canvas(bitmap))
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}
