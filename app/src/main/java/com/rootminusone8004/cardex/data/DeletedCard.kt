package com.rootminusone8004.cardex.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Remembers that a card was deleted, so the deletion reaches other devices through sync. */
@Entity(tableName = "deleted_cards")
data class DeletedCard(
    @PrimaryKey val uid: String,
    val deletedAt: Long,
)
