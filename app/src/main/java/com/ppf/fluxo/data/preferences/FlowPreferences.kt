package com.ppf.fluxo.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ppf.fluxo.domain.model.TimeMoment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// DataStore de preferencias del Modo Flujo (un único archivo "flow_preferences" por app)
private val Context.flowDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "flow_preferences"
)

/**
 * Preferencias persistentes del Modo Flujo: si ya se configuró y qué carpetas de música
 * corresponden a cada momento del día. El proyecto no usa Hilt, así que se instancia
 * manualmente desde MainActivity con el contexto de la aplicación.
 */
class FlowPreferences(
    private val context: Context
) {
    companion object {
        val FLOW_CONFIGURED = booleanPreferencesKey("flow_configured")
        val MORNING_FOLDERS = stringSetPreferencesKey("morning_folders")
        val NOON_FOLDERS = stringSetPreferencesKey("noon_folders")
        val AFTERNOON_FOLDERS = stringSetPreferencesKey("afternoon_folders")
        val EVENING_FOLDERS = stringSetPreferencesKey("evening_folders")
        val NIGHT_FOLDERS = stringSetPreferencesKey("night_folders")

        private fun foldersKey(moment: TimeMoment): Preferences.Key<Set<String>> = when (moment) {
            TimeMoment.MORNING -> MORNING_FOLDERS
            TimeMoment.NOON -> NOON_FOLDERS
            TimeMoment.AFTERNOON -> AFTERNOON_FOLDERS
            TimeMoment.EVENING -> EVENING_FOLDERS
            TimeMoment.NIGHT -> NIGHT_FOLDERS
        }
    }

    /** Observa si el usuario ya configuró (o omitió) el Modo Flujo. */
    val isFlowConfigured: Flow<Boolean> = context.flowDataStore.data
        .map { preferences -> preferences[FLOW_CONFIGURED] ?: false }

    suspend fun setFlowConfigured(configured: Boolean) {
        context.flowDataStore.edit { preferences ->
            preferences[FLOW_CONFIGURED] = configured
        }
    }

    /** Observa las rutas de carpeta asociadas al momento indicado. */
    fun getFoldersForMoment(moment: TimeMoment): Flow<Set<String>> =
        context.flowDataStore.data.map { preferences ->
            preferences[foldersKey(moment)] ?: emptySet()
        }

    /** Guarda las rutas de carpeta asociadas al momento indicado. */
    suspend fun setFoldersForMoment(moment: TimeMoment, folderPaths: Set<String>) {
        context.flowDataStore.edit { preferences ->
            preferences[foldersKey(moment)] = folderPaths
        }
    }
}
