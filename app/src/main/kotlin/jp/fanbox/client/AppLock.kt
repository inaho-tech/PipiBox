package jp.fanbox.client

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val PinLength = 6
internal enum class LockEntry { Pin, Legacy, EnrollPin }
internal fun CharSequence.isAppPin() = length == PinLength && all { it in '0'..'9' }

internal class AppLock(context: Context) {
    private val storage = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val enabledState = MutableStateFlow(storage.contains("verifier"))
    val enabled = enabledState.asStateFlow()
    private val lockedState = MutableStateFlow(enabledState.value)
    val locked = lockedState.asStateFlow()
    private val entryState = MutableStateFlow(
        if (enabledState.value && !storage.getBoolean("pin", false)) LockEntry.Legacy else LockEntry.Pin,
    )
    val entry = entryState.asStateFlow()
    private var retryAfter = 0L
    private var lockGeneration = 0L

    fun backgrounded() {
        if (!enabledState.value) return
        lockGeneration++
        if (entryState.value == LockEntry.EnrollPin) entryState.value = LockEntry.Legacy
        lockedState.value = true
    }

    suspend fun unlock(value: String): String? = mutex.withLock {
        val mode = entryState.value
        if (!lockedState.value || mode == LockEntry.EnrollPin) return@withLock null
        if (mode == LockEntry.Pin && !value.isAppPin()) return@withLock "数字6桁のPINを入力してください。"
        if (SystemClock.elapsedRealtime() < retryAfter) return@withLock "少し待ってから再試行してください。"
        val generation = lockGeneration
        val matches = matches(value)
        if (generation != lockGeneration) return@withLock null
        if (!matches) {
            retryAfter = SystemClock.elapsedRealtime() + 2_000L
            return@withLock if (mode == LockEntry.Pin) "PINが違います。" else "以前のパスワードが違います。"
        }
        if (mode == LockEntry.Legacy) entryState.value = LockEntry.EnrollPin else lockedState.value = false
        null
    }

    suspend fun enroll(pin: String): String? = mutex.withLock {
        if (!lockedState.value || entryState.value != LockEntry.EnrollPin) return@withLock "ロックを解除してください。"
        withContext(NonCancellable) {
            val generation = lockGeneration
            val error = save(pin)
            if (error == null && generation == lockGeneration) lockedState.value = false
            error
        }
    }

    suspend fun change(current: String, replacement: String?): String? = mutex.withLock {
        if (lockedState.value) return@withLock "ロックを解除してください。"
        if (enabledState.value && !matches(current)) return@withLock "現在のPINが違います。"
        withContext(NonCancellable) { save(replacement) }
    }

    private suspend fun save(pin: String?): String? {
        if (pin != null && !pin.isAppPin()) return "数字6桁のPINを入力してください。"
        val saved = withContext(Dispatchers.IO) {
            val edit = storage.edit()
            if (pin == null) edit.remove("verifier").remove("pin")
            else {
                val salt = SecureRandom().generateSeed(16)
                val record = salt + hash(pin, salt)
                edit.putString("verifier", Base64.encodeToString(record, Base64.NO_WRAP)).putBoolean("pin", true)
            }
            edit.commit()
        }
        if (!saved) return "PINの設定を保存できませんでした。"
        enabledState.value = pin != null
        entryState.value = LockEntry.Pin
        return null
    }

    private suspend fun matches(value: String): Boolean = withContext(Dispatchers.Default) {
        if (value.length > 128) return@withContext false
        val stored = storage.getString("verifier", null) ?: return@withContext false
        val record = try {
            Base64.decode(stored, Base64.NO_WRAP)
        } catch (_: IllegalArgumentException) {
            return@withContext false
        }
        if (record.size != 48) return@withContext false
        MessageDigest.isEqual(record.copyOfRange(16, 48), hash(value, record.copyOfRange(0, 16)))
    }

    private fun hash(value: String, salt: ByteArray): ByteArray {
        val chars = value.toCharArray()
        val spec = PBEKeySpec(chars, salt, 600_000, 256)
        chars.fill('\u0000')
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

