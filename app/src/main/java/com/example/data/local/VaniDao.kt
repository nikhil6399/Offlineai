package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CommandLogDao {
    @Query("SELECT * FROM command_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeAll(): Flow<List<CommandLogEntity>>

    @Insert
    suspend fun insert(log: CommandLogEntity): Long

    @Query("DELETE FROM command_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM command_logs")
    suspend fun clearAll()
}

@Dao
interface ModelAssetDao {
    @Query("SELECT * FROM model_assets ORDER BY CASE componentType WHEN 'APP' THEN 0 WHEN 'STT' THEN 1 WHEN 'TTS' THEN 2 ELSE 3 END, sizeMb ASC")
    fun observeAll(): Flow<List<ModelAssetEntity>>

    @Query("SELECT * FROM model_assets")
    suspend fun getAllOnce(): List<ModelAssetEntity>

    @Query("SELECT * FROM model_assets WHERE id = :id")
    suspend fun getById(id: String): ModelAssetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ModelAssetEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ModelAssetEntity)

    @Query("UPDATE model_assets SET status = :status, downloadedBytes = :downloaded, expectedBytes = :expected, localPath = :path, lastUpdatedMs = :updatedAt WHERE id = :id")
    suspend fun updateDownloadState(
        id: String,
        status: String,
        downloaded: Long,
        expected: Long,
        path: String?,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE model_assets SET downloadUrl = :url, lastUpdatedMs = :updatedAt WHERE id = :id")
    suspend fun updateUrl(id: String, url: String, updatedAt: Long = System.currentTimeMillis())
}

@Dao
interface CustomShortcutDao {
    @Query("SELECT * FROM custom_shortcuts ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CustomShortcutEntity>>

    @Query("SELECT * FROM custom_shortcuts")
    suspend fun getAllOnce(): List<CustomShortcutEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(shortcut: CustomShortcutEntity): Long

    @Update
    suspend fun update(shortcut: CustomShortcutEntity)

    @Delete
    suspend fun delete(shortcut: CustomShortcutEntity)
}

@Dao
interface LearnedBrainDao {
    @Query("SELECT * FROM learned_patterns ORDER BY CASE source WHEN 'USER_TAUGHT' THEN 0 WHEN 'REINFORCED' THEN 1 ELSE 2 END, hitCount DESC, lastUsedMs DESC")
    fun observePatterns(): Flow<List<LearnedPatternEntity>>

    @Query("SELECT * FROM learned_patterns")
    suspend fun getAllPatternsOnce(): List<LearnedPatternEntity>

    @Query("SELECT * FROM learned_patterns WHERE phrase = :phrase LIMIT 1")
    suspend fun findByPhrase(phrase: String): LearnedPatternEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPattern(pattern: LearnedPatternEntity): Long

    @Query("DELETE FROM learned_patterns WHERE id = :id")
    suspend fun deletePatternById(id: Long)

    @Query("DELETE FROM learned_patterns")
    suspend fun clearAllPatterns()

    @Query("SELECT * FROM token_weights")
    fun observeTokenWeights(): Flow<List<TokenWeightEntity>>

    @Query("SELECT * FROM token_weights")
    suspend fun getAllWeightsOnce(): List<TokenWeightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeight(weight: TokenWeightEntity)

    @Query("SELECT * FROM token_weights WHERE token = :token AND cmdCode = :cmdCode LIMIT 1")
    suspend fun findWeight(token: String, cmdCode: String): TokenWeightEntity?

    @Query("DELETE FROM token_weights")
    suspend fun clearAllWeights()
}
