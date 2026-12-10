package com.crimsonlibrary.app

import kotlinx.coroutines.CancellationException

sealed class PositionSaveResult {
    data class Committed(val revision: Long) : PositionSaveResult()
    data object Superseded : PositionSaveResult()
    data class Failed(val reason: String) : PositionSaveResult()
}
/** The success result is emitted only after the database update call returns successfully. */
class PositionSaver(private val update: suspend (String, Int, Long, Long) -> Int) {
    suspend fun save(id: String, position: Int, opened: Long, revision: Long): PositionSaveResult = try {
        if (update(id, position, opened, revision) == 1) PositionSaveResult.Committed(revision)
        else PositionSaveResult.Superseded
    } catch (e: CancellationException) { throw e }
      catch (e: Exception) { PositionSaveResult.Failed(e.message ?: "database error") }
}
