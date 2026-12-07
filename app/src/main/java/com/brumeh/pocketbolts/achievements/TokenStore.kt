package com.brumeh.pocketbolts.achievements

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The RetroAchievements account (name and token, never the password), the token sealed with an
 * Android Keystore key so it is not readable from a copy of the app's files.
 */
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("achievements", 0)

    fun load(): RaLogin? {
        val user = prefs.getString(USER, null) ?: return null
        val sealed = prefs.getString(TOKEN, null) ?: return null
        val token = runCatching { open(sealed) }.getOrNull() ?: return null
        com.brumeh.pocketbolts.Secrets.add(token)
        return RaLogin(user, token, prefs.getInt(SCORE, 0), prefs.getInt(SOFTCORE, 0))
    }

    fun save(login: RaLogin) = com.brumeh.pocketbolts.Secrets.add(login.token).let { prefs.edit() }.putString(USER, login.user).putString(TOKEN, seal(login.token)).putInt(SCORE, login.score).putInt(SOFTCORE, login.softcore).apply()

    fun clear() = prefs.edit().remove(USER).remove(TOKEN).remove(SCORE).remove(SOFTCORE).apply()

    /** The user's Web API key (for progress); sealed like the token. */
    var webKey: String?
        get() = prefs.getString(WEB_KEY, null)?.let { runCatching { open(it) }.getOrNull() }?.also(com.brumeh.pocketbolts.Secrets::add)
        set(v) = com.brumeh.pocketbolts.Secrets.add(v).let { prefs.edit() }.apply { if (v == null) remove(WEB_KEY) else putString(WEB_KEY, seal(v)) }.apply()

    var hardcore: Boolean
        get() = prefs.getBoolean(HARDCORE, false)
        set(v) = prefs.edit().putBoolean(HARDCORE, v).apply()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun seal(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun open(sealed: String): String {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12)) }
        return String(c.doFinal(bytes, 12, bytes.size - 12))
    }

    private companion object {
        const val ALIAS = "retroachievements-token"
        const val USER = "user"
        const val TOKEN = "token"
        const val SCORE = "score"
        const val SOFTCORE = "softcore"
        const val HARDCORE = "hardcore"
        const val WEB_KEY = "web_key"
    }
}
