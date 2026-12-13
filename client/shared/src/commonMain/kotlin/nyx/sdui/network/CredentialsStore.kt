package nyx.sdui.network

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import nyx.sdui.model.UserLogin

interface CredentialsStore {
    fun load(): UserLogin?
    fun save(user: UserLogin)
    fun saveToken(token: String)
    fun token(): String?
}

class EncryptedCredentialsStore(context: Context) : CredentialsStore {

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "prefs",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun load(): UserLogin? {
        val username = prefs.getString(KEY_USERNAME, null) ?: return null
        val password = prefs.getString(KEY_PASSWORD, null) ?: return null
        return UserLogin(username, password)
    }

    override fun save(user: UserLogin) {
        prefs.edit {
            putString(KEY_USERNAME, user.username)
            putString(KEY_PASSWORD, user.password)
        }
    }

    override fun saveToken(token: String) {
        prefs.edit { putString(KEY_TOKEN, token) }
    }

    override fun token(): String? = prefs.getString(KEY_TOKEN, null)

    private companion object {
        const val KEY_USERNAME = "userLogin_MAIL"
        const val KEY_PASSWORD = "userLogin_PASSWORD"
        const val KEY_TOKEN = "userLogin_TOKEN"
    }
}
