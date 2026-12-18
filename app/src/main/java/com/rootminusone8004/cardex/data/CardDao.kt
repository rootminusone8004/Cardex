package com.rootminusone8004.cardex.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BusinessCard>>

    @Query(
        """SELECT * FROM cards WHERE
           name LIKE '%' || :q || '%' OR company LIKE '%' || :q || '%' OR
           jobTitle LIKE '%' || :q || '%' OR phones LIKE '%' || :q || '%' OR
           emails LIKE '%' || :q || '%' OR notes LIKE '%' || :q || '%' OR
           rawText LIKE '%' || :q || '%'
           ORDER BY updatedAt DESC"""
    )
    fun search(q: String): Flow<List<BusinessCard>>

    @Query("SELECT * FROM cards WHERE id = :id")
    fun observe(id: Long): Flow<BusinessCard?>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun get(id: Long): BusinessCard?

    @Upsert
    suspend fun upsert(card: BusinessCard): Long

    @Delete
    suspend fun delete(card: BusinessCard)

    // Sync

    @Query("SELECT * FROM cards")
    suspend fun getAll(): List<BusinessCard>

    @Query("SELECT * FROM cards WHERE uid = :uid")
    suspend fun getByUid(uid: String): BusinessCard?

    @Query("SELECT * FROM deleted_cards")
    suspend fun getDeleted(): List<DeletedCard>

    @Upsert
    suspend fun markDeleted(deleted: DeletedCard)

    @Query("DELETE FROM deleted_cards WHERE uid = :uid")
    suspend fun unmarkDeleted(uid: String)
}
