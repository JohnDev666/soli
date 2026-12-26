package app.soli.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

const val DEFAULT_BASE_URL = "http://127.0.0.1:8787"

private val Context.dataStore by preferencesDataStore(name = "soli_session")

/** Guarda token, endereço do servidor e preferências visuais localmente (DataStore). */
class SessionStore(private val context: Context) {
    private val keyToken = stringPreferencesKey("token")
    private val keyBaseUrl = stringPreferencesKey("base_url")
    private val keyThemeMode = stringPreferencesKey("theme_mode")

    data class Saved(val token: String?, val baseUrl: String, val themeMode: String = "system")

    suspend fun load(): Saved {
        val prefs = context.dataStore.data.first()
        return Saved(
            token = prefs[keyToken],
            baseUrl = prefs[keyBaseUrl] ?: DEFAULT_BASE_URL,
            themeMode = prefs[keyThemeMode] ?: "system",
        )
    }

    suspend fun save(baseUrl: String, token: String) {
        context.dataStore.edit {
            it[keyBaseUrl] = baseUrl
            it[keyToken] = token
        }
    }

    /** Salva só o endereço (usado quando o manifesto traz o túnel novo e o token fica). */
    suspend fun saveBaseUrl(baseUrl: String) {
        context.dataStore.edit { it[keyBaseUrl] = baseUrl }
    }

    suspend fun saveThemeMode(mode: String) {
        context.dataStore.edit { it[keyThemeMode] = mode }
    }

    suspend fun clearToken() {
        context.dataStore.edit { it.remove(keyToken) }
    }
}
