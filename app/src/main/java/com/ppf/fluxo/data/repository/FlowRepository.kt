package com.ppf.fluxo.data.repository

import com.ppf.fluxo.data.local.TrackDao
import com.ppf.fluxo.data.local.toDomain
import com.ppf.fluxo.data.preferences.FlowPreferences
import com.ppf.fluxo.domain.model.TimeMoment
import com.ppf.fluxo.domain.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Contrato del Modo Flujo: configuración por momento del día y generación de la cola. */
interface FlowRepository {

    /** Observa si el Modo Flujo ya fue configurado (u omitido) por el usuario. */
    fun isFlowConfigured(): Flow<Boolean>

    /** Marca el Modo Flujo como configurado (o no). */
    suspend fun setFlowConfigured(configured: Boolean)

    /** Observa las carpetas asociadas a un momento del día. */
    fun getFoldersForMoment(moment: TimeMoment): Flow<Set<String>>

    /** Guarda las carpetas asociadas a un momento del día. */
    suspend fun setFoldersForMoment(moment: TimeMoment, folderPaths: Set<String>)

    /**
     * Restablece la configuración del Modo Flujo: lo marca como no configurado y borra las
     * carpetas asociadas a todos los momentos del día, para que el usuario pueda reconfigurar.
     */
    suspend fun resetFlowConfiguration()

    /**
     * Genera una cola de hasta [limit] canciones para [moment]: primero las de las carpetas
     * configuradas para ese momento (o heurísticas por nombre de carpeta si no hay ninguna)
     * y, si faltan, se completan con canciones aleatorias del resto de la biblioteca.
     */
    suspend fun generateFlowQueue(moment: TimeMoment, limit: Int = 25): List<Track>
}

/** Implementación de [FlowRepository] con DataStore (preferencias) y Room (pistas). */
class FlowRepositoryImpl(
    private val trackDao: TrackDao,
    private val flowPreferences: FlowPreferences
) : FlowRepository {

    override fun isFlowConfigured(): Flow<Boolean> = flowPreferences.isFlowConfigured

    override suspend fun setFlowConfigured(configured: Boolean) {
        flowPreferences.setFlowConfigured(configured)
    }

    override fun getFoldersForMoment(moment: TimeMoment): Flow<Set<String>> =
        flowPreferences.getFoldersForMoment(moment)

    override suspend fun setFoldersForMoment(moment: TimeMoment, folderPaths: Set<String>) {
        flowPreferences.setFoldersForMoment(moment, folderPaths)
    }

    override suspend fun resetFlowConfiguration() {
        flowPreferences.setFlowConfigured(false)
        // Borra también las carpetas asociadas a todos los momentos del día
        TimeMoment.values().forEach { moment ->
            flowPreferences.setFoldersForMoment(moment, emptySet())
        }
    }

    override suspend fun generateFlowQueue(moment: TimeMoment, limit: Int): List<Track> {
        if (limit <= 0) return emptyList()

        val folderPaths = flowPreferences.getFoldersForMoment(moment).first()
        val allTracks = trackDao.getAllTracksSync().map { entity -> entity.toDomain() }

        // Canciones de las carpetas asociadas al momento; si no hay ninguna configurada,
        // se usan heurísticas por nombre de carpeta/ruta
        val matchingTracks = if (folderPaths.isEmpty()) {
            allTracks.filter { track -> matchesMomentByHeuristic(track.path, moment) }
        } else {
            allTracks.filter { track ->
                folderPaths.any { folder ->
                    track.path.startsWith(folder.trimEnd('/') + "/")
                }
            }
        }

        // Si no hay suficientes canciones, complementar con canciones aleatorias del resto
        return if (matchingTracks.size < limit) {
            val remaining = limit - matchingTracks.size
            val others = (allTracks - matchingTracks.toSet()).shuffled().take(remaining)
            (matchingTracks + others).shuffled()
        } else {
            matchingTracks.shuffled().take(limit)
        }
    }

    /** Heurística por palabras clave en la ruta (nombre de carpeta incluido) según el momento. */
    private fun matchesMomentByHeuristic(path: String, moment: TimeMoment): Boolean {
        val pathLower = path.lowercase()
        return when (moment) {
            TimeMoment.MORNING -> listOf("rock", "pop", "electronic", "dance", "energi")
                .any { pathLower.contains(it) }
            TimeMoment.NOON -> listOf("jazz", "instrumental", "classical", "focus", "ambient")
                .any { pathLower.contains(it) }
            TimeMoment.AFTERNOON -> listOf("pop", "rock", "indie", "alternative")
                .any { pathLower.contains(it) }
            TimeMoment.EVENING -> listOf("jazz", "blues", "acoustic", "soul", "chill")
                .any { pathLower.contains(it) }
            TimeMoment.NIGHT -> listOf("ambient", "classical", "chill", "relax", "piano")
                .any { pathLower.contains(it) }
        }
    }
}
