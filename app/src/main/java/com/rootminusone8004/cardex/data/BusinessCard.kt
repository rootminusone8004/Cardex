package com.rootminusone8004.cardex.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * A saved visiting card. Multi-value fields (phones, emails, websites) are stored
 * newline-separated so the user can edit them as plain multi-line text. [uid] names the card
 * the same way on every device it is synced to.
 */
@Entity(tableName = "cards", indices = [Index(value = ["uid"], unique = true)])
data class BusinessCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "") val uid: String = UUID.randomUUID().toString(),
    val name: String = "",
    val jobTitle: String = "",
    val company: String = "",
    val phones: String = "",
    val emails: String = "",
    val websites: String = "",
    val address: String = "",
    val notes: String = "",
    val frontImagePath: String? = null,
    val backImagePath: String? = null,
    val rawText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val phoneList get() = phones.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val emailList get() = emails.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val websiteList get() = websites.lines().map { it.trim() }.filter { it.isNotEmpty() }
}
