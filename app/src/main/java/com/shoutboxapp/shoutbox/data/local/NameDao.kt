package com.shoutboxapp.shoutbox.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NameDao {
    @Query("SELECT name FROM name_table LIMIT 1")
    suspend fun getName(): String?

    /** Emits the saved name (or null) now and again whenever it changes. */
    @Query("SELECT name FROM name_table LIMIT 1")
    fun observeName(): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertName(nameEntity: NameEntity)

    @Query("DELETE FROM name_table")
    suspend fun clearName()
}
