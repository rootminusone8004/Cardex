package com.rootminusone8004.cardex.sync

import com.rootminusone8004.cardex.data.BusinessCard
import com.rootminusone8004.cardex.data.CardDao
import com.rootminusone8004.cardex.data.DeletedCard
import java.io.File
import java.util.UUID

/** The device's card database and image folder, as seen by [GitSync]. */
class RoomSyncStore(private val dao: CardDao, private val imageDir: File) : LocalStore {

    override suspend fun cards(): List<LocalCard> = dao.getAll().map { c ->
        LocalCard(
            SyncCard(
                uid = c.uid, name = c.name, jobTitle = c.jobTitle, company = c.company,
                phones = c.phones, emails = c.emails, websites = c.websites, address = c.address,
                notes = c.notes, rawText = c.rawText, createdAt = c.createdAt, updatedAt = c.updatedAt,
            ),
            c.frontImagePath?.let(::File),
            c.backImagePath?.let(::File),
        )
    }

    override suspend fun deletions(): Map<String, Long> = dao.getDeleted().associate { it.uid to it.deletedAt }

    override suspend fun put(card: SyncCard, front: ByteArray?, back: ByteArray?) {
        val existing = dao.getByUid(card.uid)
        val frontPath = image(existing?.frontImagePath, front)
        val backPath = image(existing?.backImagePath, back)
        dao.upsert(
            BusinessCard(
                id = existing?.id ?: 0,
                uid = card.uid,
                name = card.name,
                jobTitle = card.jobTitle,
                company = card.company,
                phones = card.phones,
                emails = card.emails,
                websites = card.websites,
                address = card.address,
                notes = card.notes,
                frontImagePath = frontPath,
                backImagePath = backPath,
                rawText = card.rawText,
                createdAt = card.createdAt,
                updatedAt = card.updatedAt,
            )
        )
        dao.unmarkDeleted(card.uid)
    }

    override suspend fun remove(uid: String, deletedAt: Long) {
        dao.getByUid(uid)?.let { card ->
            dao.delete(card)
            deleteImage(card.frontImagePath)
            deleteImage(card.backImagePath)
        }
        dao.markDeleted(DeletedCard(uid, deletedAt))
    }

    /** Keeps [current] if it already holds [bytes]; otherwise writes a new file and drops the old. */
    private fun image(current: String?, bytes: ByteArray?): String? {
        val file = current?.let(::File)
        if (bytes == null) {
            deleteImage(current)
            return null
        }
        if (file != null && file.isFile && file.length() == bytes.size.toLong() && file.readBytes().contentEquals(bytes)) {
            return current
        }
        val target = File(imageDir, "${UUID.randomUUID()}.jpg")
        target.writeBytes(bytes)
        deleteImage(current)
        return target.absolutePath
    }

    private fun deleteImage(path: String?) {
        if (path != null) File(path).takeIf { it.parentFile == imageDir }?.delete()
    }
}
