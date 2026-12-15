package dev.androiddex.feature.desktop

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.desktopPinsDataStore by preferencesDataStore(name = "desktop_pins")

/**
 * Apps fijadas en la barra de tareas y en los accesos del escritorio.
 */
class PinnedAppsStore(context: Context) {

    private val appContext = context.applicationContext

    val pinned: Flow<Set<String>> = appContext.desktopPinsDataStore.data
        .catch { failure ->
            if (failure is IOException) emit(emptyPreferences()) else throw failure
        }
        .map { preferences -> preferences[PINNED_KEY] ?: emptySet() }

    suspend fun toggle(packageName: String) {
        appContext.desktopPinsDataStore.edit { preferences ->
            val current = preferences[PINNED_KEY] ?: emptySet()
            preferences[PINNED_KEY] = if (packageName in current) {
                current - packageName
            } else {
                current + packageName
            }
        }
    }

    private companion object {
        val PINNED_KEY = stringSetPreferencesKey("pinned_packages")
    }
}
