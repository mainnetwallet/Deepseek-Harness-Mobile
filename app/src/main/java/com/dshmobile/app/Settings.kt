package com.dshmobile.app

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dshDataStore: DataStore<Preferences> by preferencesDataStore(name = "dsh_settings")

enum class DshMode(val id: String, val scriptArg: String?) {
    UBUNTU("ubuntu", "ubuntu"),
    TERMUX("termux", null);

    companion object {
        /** Ubuntu is the default for unknown or missing values. */
        fun fromId(id: String?): DshMode = values().firstOrNull { it.id == id } ?: UBUNTU
    }
}

data class DshSettings(
    val mode: DshMode = DshMode.UBUNTU,
    val onboarded: Boolean = false,
    val userStopped: Boolean = false,
    val keepAlive: Boolean = true,
    val desktopView: Boolean = false,
)

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dshDataStore

    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val USER_STOPPED = booleanPreferencesKey("user_stopped")
        val KEEP_ALIVE = booleanPreferencesKey("keep_alive")
        val DESKTOP_VIEW = booleanPreferencesKey("desktop_view")
    }

    val settings: Flow<DshSettings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            DshSettings(
                mode = DshMode.fromId(p[Keys.MODE]),
                onboarded = p[Keys.ONBOARDED] ?: false,
                userStopped = p[Keys.USER_STOPPED] ?: false,
                keepAlive = p[Keys.KEEP_ALIVE] ?: true,
                desktopView = p[Keys.DESKTOP_VIEW] ?: false,
            )
        }

    suspend fun current(): DshSettings = settings.first()
    suspend fun setMode(mode: DshMode) = store.edit { it[Keys.MODE] = mode.id }.let { }
    suspend fun setOnboarded(value: Boolean) = store.edit { it[Keys.ONBOARDED] = value }.let { }
    suspend fun setUserStopped(value: Boolean) = store.edit { it[Keys.USER_STOPPED] = value }.let { }
    suspend fun setKeepAlive(value: Boolean) = store.edit { it[Keys.KEEP_ALIVE] = value }.let { }
    suspend fun setDesktopView(value: Boolean) = store.edit { it[Keys.DESKTOP_VIEW] = value }.let { }
}
