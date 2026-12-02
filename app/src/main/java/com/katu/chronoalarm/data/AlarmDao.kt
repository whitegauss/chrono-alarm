package com.katu.chronoalarm.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms WHERE deleted = 0 AND dateEpochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY dateEpochDay ASC, hour ASC, minute ASC")
    fun observeAlarmsInRange(startEpochDay: Long, endEpochDay: Long): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE deleted = 0 AND dateEpochDay BETWEEN :startEpochDay AND :endEpochDay ORDER BY dateEpochDay ASC, hour ASC, minute ASC")
    suspend fun getAlarmsInRange(startEpochDay: Long, endEpochDay: Long): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE deleted = 0 AND dateEpochDay = :epochDay ORDER BY hour ASC, minute ASC")
    suspend fun getAlarmsForDate(epochDay: Long): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE deleted = 0 AND enabled = 1 AND dateEpochDay >= :fromEpochDay ORDER BY dateEpochDay ASC, hour ASC, minute ASC")
    suspend fun getEnabledAlarmsFrom(fromEpochDay: Long): List<AlarmEntity>

    @Query("SELECT * FROM alarms")
    suspend fun getAllAlarmsIncludingDeleted(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id AND deleted = 0 LIMIT 1")
    suspend fun getById(id: Long): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): AlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Query("UPDATE alarms SET deleted = 1, enabled = 0, updatedAtMillis = :nowMillis WHERE id = :id AND deleted = 0")
    suspend fun markDeletedById(id: Long, nowMillis: Long): Int

    @Query("UPDATE alarms SET deleted = 1, enabled = 0, updatedAtMillis = :nowMillis WHERE dateEpochDay = :epochDay AND deleted = 0")
    suspend fun markDeletedByDate(epochDay: Long, nowMillis: Long): Int

    @Insert
    suspend fun insertLog(log: AgentLogEntity): Long

    @Query("SELECT * FROM agent_logs ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 50): Flow<List<AgentLogEntity>>

    @Query("DELETE FROM agent_logs")
    suspend fun clearLogs()
}
