package com.rootminusone8004.cardex.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Cards and their images on this device. [onChanged] is called after the user adds, edits or
 * deletes a card, so the change can be synced.
 */
class CardRepository(
    private val context: Context,
    private val dao: CardDao,
    private val onChanged: () -> Unit = {},
) {

    val imageDir = File(context.filesDir, "cards").apply { mkdirs() }

    fun observeCards(query: String): Flow<List<BusinessCard>> =
        if (query.isBlank()) dao.observeAll() else dao.search(query.trim())

    fun observeCard(id: Long): Flow<BusinessCard?> = dao.observe(id)

    suspend fun getCard(id: Long): BusinessCard? = dao.get(id)

    suspend fun save(card: BusinessCard): Long {
        val toSave = card.copy(updatedAt = System.currentTimeMillis())
        val rowId = dao.upsert(toSave)
        onChanged()
        // Upsert returns -1 when it updated an existing row.
        return if (card.id != 0L) card.id else rowId
    }

    suspend fun delete(card: BusinessCard) {
        dao.delete(card)
        dao.markDeleted(DeletedCard(card.uid, System.currentTimeMillis()))
        deleteImage(card.frontImagePath)
        deleteImage(card.backImagePath)
        onChanged()
    }

    /** Copies a scanner result (which lives in the scanner's cache) into app storage. */
    suspend fun importImage(uri: Uri): String = withContext(Dispatchers.IO) {
        val target = File(imageDir, "${UUID.randomUUID()}.jpg")
        context.contentResolver.openInputStream(uri)!!.use { input ->
            target.outputStream().use { input.copyTo(it) }
        }
        target.absolutePath
    }

    /** Deletes one of our stored images; ignores paths outside the app's card folder. */
    fun deleteImage(path: String?) {
        if (path != null) File(path).takeIf { it.parentFile == imageDir }?.delete()
    }
}
