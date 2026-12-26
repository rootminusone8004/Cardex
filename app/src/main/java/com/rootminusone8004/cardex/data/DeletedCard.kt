package com.rootminusone8004.cardex.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A card deleted on this device whose deletion has not been pushed yet (see GitSync). */
@Entity(tableName = "deleted_cards")
data class DeletedCard(
    @PrimaryKey val uid: String,
    val deletedAt: Long,
)
