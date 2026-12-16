package jp.fanbox.client

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun fanboxDeviceKey(owner: String): KeyPair = withContext(Dispatchers.IO) {
    val alias = "fanbox_device_$owner"
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val entry = store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
    if (entry != null) KeyPair(entry.certificate.publicKey, entry.privateKey)
    else KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
        initialize(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build(),
        )
        generateKeyPair()
    }
}

