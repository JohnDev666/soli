package app.soli.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

const val DEFAULT_BASE_URL = "http://127.0.0.1:8787"

private val Context.dataStore by preferencesDataStore(name = "soli_session")

/** Guarda token e endereço do servidor localmente (DataStore). */
class SessionStore(private val context: Context) {
    private val keyToken = stringPreferencesKey("token")
    private val keyBaseUrl = stringPreferencesKey("base_url")

    data class Saved(val token: String?, val baseUrl: String)

    suspend fun load(): Saved {
        val prefs = context.dataStore.data.first()
        return Saved(prefs[keyToken], prefs[keyBaseUrl] ?: DEFAULT_BASE_URL)
    }

    suspend fun save(baseUrl: String, token: String) {
        context.dataStore.edit {
            it[keyBaseUrl] = baseUrl
            it[keyToken] = token
        }
    }

    suspend fun clearToken() {
        context.dataStore.edit { it.remove(keyToken) }
    }
}
