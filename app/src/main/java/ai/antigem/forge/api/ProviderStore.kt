package ai.antigem.forge.api

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The saved providers, keys included, as one AES-256-GCM encrypted file. The AES key lives in the Android Keystore and
 * never leaves it. Android backup is off for the app (manifest allowBackup=false).
 */
class ProviderStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "providers.enc"))
    private val serializer = ListSerializer(ProviderConfig.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    /** Fails (rather than returning an empty list) when a saved file can't be decrypted, so it is not overwritten. */
    fun load(): Result<List<ProviderConfig>> = runCatching {
        if (!file.baseFile.exists()) return@runCatching emptyList()
        val data = file.readFully()
        val ivSize = data[0].toInt()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 1, ivSize))
        json.decodeFromString(serializer, String(cipher.doFinal(data, 1 + ivSize, data.size - 1 - ivSize), Charsets.UTF_8))
    }

    fun save(list: List<ProviderConfig>): Result<Unit> = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.doFinal(json.encodeToString(serializer, list).toByteArray(Charsets.UTF_8))
        val out = file.startWrite()
        try {
            out.write(cipher.iv.size)
            out.write(cipher.iv)
            out.write(sealed)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    /** Deletes an unreadable file (the Keystore key was lost), after the user asked for it. */
    fun reset() = file.delete()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ALIAS = "tealforge_providers"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
