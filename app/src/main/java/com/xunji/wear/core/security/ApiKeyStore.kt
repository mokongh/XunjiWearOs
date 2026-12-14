package com.xunji.wear.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.xunji.wear.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "xunji_wear_secure_prefs"
)

data class UserPreferences(
    val trainApiKey: String = "",
    val templateApiKey: String = "",
    val nickname: String = "",
    val defaultRestSeconds: Int = 90,
    val defaultWarmupRestSeconds: Int = 45,
    val enableSound: Boolean = true,
    val enableVibration: Boolean = true
) {
    val hasAnyApiKey: Boolean
        get() = trainApiKey.isNotBlank() || templateApiKey.isNotBlank()
}

/**
 * Stores Xunji Open API keys encrypted with Android Keystore (AES-256-GCM) inside DataStore.
 * Keys are never logged or exposed in query/body parameters.
 */
class ApiKeyStore(private val context: Context) {

    private object Keys {
        val TRAIN_API_KEY_ENC = stringPreferencesKey("train_api_key_enc")
        val TEMPLATE_API_KEY_ENC = stringPreferencesKey("template_api_key_enc")
        val NICKNAME = stringPreferencesKey("nickname")
        val DEFAULT_REST_SEC = intPreferencesKey("default_rest_sec")
        val DEFAULT_WARMUP_REST_SEC = intPreferencesKey("default_warmup_rest_sec")
        val ENABLE_SOUND = booleanPreferencesKey("enable_sound")
        val ENABLE_VIBRATION = booleanPreferencesKey("enable_vibration")
    }

    // Keystore 的 AES-GCM 解密较慢（首次还会触发 KeyStore 初始化），
    // 必须 flowOn 到 IO，否则会在 Compose 收集方（主线程）执行。
    val preferencesFlow: Flow<UserPreferences> = context.settingsDataStore.data.map { prefs ->
        UserPreferences(
            trainApiKey = decryptOrEmpty(prefs[Keys.TRAIN_API_KEY_ENC]),
            templateApiKey = decryptOrEmpty(prefs[Keys.TEMPLATE_API_KEY_ENC]),
            nickname = prefs[Keys.NICKNAME].orEmpty(),
            defaultRestSeconds = prefs[Keys.DEFAULT_REST_SEC] ?: 90,
            defaultWarmupRestSeconds = prefs[Keys.DEFAULT_WARMUP_REST_SEC] ?: 45,
            enableSound = prefs[Keys.ENABLE_SOUND] ?: true,
            enableVibration = prefs[Keys.ENABLE_VIBRATION] ?: true
        )
    }.flowOn(Dispatchers.IO)

    // 秒级震动提示只读开关，不触发 API 密钥解密。
    val vibrationEnabledFlow: Flow<Boolean> = context.settingsDataStore.data
        .map { it[Keys.ENABLE_VIBRATION] ?: true }
        .distinctUntilChanged()

    /**
     * In debug builds, if local.properties supplied keys and store is empty, seed them securely.
     */
    suspend fun seedDebugKeysIfNeeded() {
        if (!BuildConfig.DEBUG) return
        val current = preferencesFlow.first()
        if (current.trainApiKey.isBlank() && BuildConfig.DEBUG_TRAIN_API_KEY.isNotBlank()) {
            saveTrainApiKey(BuildConfig.DEBUG_TRAIN_API_KEY)
        }
        if (current.templateApiKey.isBlank() && BuildConfig.DEBUG_TEMPLATE_API_KEY.isNotBlank()) {
            saveTemplateApiKey(BuildConfig.DEBUG_TEMPLATE_API_KEY)
        }
    }

    suspend fun saveTrainApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        context.settingsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.TRAIN_API_KEY_ENC)
            } else {
                prefs[Keys.TRAIN_API_KEY_ENC] = encrypt(trimmed)
            }
        }
    }

    suspend fun saveTemplateApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        context.settingsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.TEMPLATE_API_KEY_ENC)
            } else {
                prefs[Keys.TEMPLATE_API_KEY_ENC] = encrypt(trimmed)
            }
        }
    }

    suspend fun updateNickname(value: String) {
        val trimmed = value.trim().take(24)
        context.settingsDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(Keys.NICKNAME)
            } else {
                prefs[Keys.NICKNAME] = trimmed
            }
        }
    }

    suspend fun updateDefaultRestSeconds(seconds: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_REST_SEC] = seconds.coerceIn(15, 600)
        }
    }

    suspend fun updateFeedbackSettings(enableSound: Boolean, enableVibration: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ENABLE_SOUND] = enableSound
            prefs[Keys.ENABLE_VIBRATION] = enableVibration
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptOrEmpty(encoded: String?): String {
        if (encoded.isNullOrBlank()) return ""
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            val ivSize = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivSize)
            val ciphertext = combined.copyOfRange(1 + ivSize, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "xunji_wear_api_key_aes_gcm"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
