package com.myassistant.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ReminderEntity): Long

    @Update
    suspend fun update(entity: ReminderEntity)

    @Query("SELECT * FROM reminders ORDER BY trigger_time_ms ASC")
    fun getAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: Long): ReminderEntity?

    @Query(
        "SELECT * FROM reminders WHERE item_type = 'REMINDER' AND is_completed = 0 AND notified_at_ms IS NULL ORDER BY trigger_time_ms ASC"
    )
    suspend fun getPendingReminders(): List<ReminderEntity>

    @Query("UPDATE reminders SET is_completed = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("UPDATE reminders SET notified_at_ms = :timeMs WHERE id = :id")
    suspend fun setNotified(id: Long, timeMs: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders WHERE is_completed = 1")
    suspend fun deleteCompleted()
}
