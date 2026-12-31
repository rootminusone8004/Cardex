package com.rootminusone8004.cardex.sync

import org.json.JSONObject
import java.io.File

/** A card's contents as they travel between devices; images are referred to separately. */
data class SyncCard(
    val uid: String,
    val name: String = "",
    val jobTitle: String = "",
    val company: String = "",
    val phones: String = "",
    val emails: String = "",
    val websites: String = "",
    val address: String = "",
    val notes: String = "",
    val rawText: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    /** How to name the card to the user. */
    fun label(): String = name.ifBlank { company }.ifBlank { emails.lineSequence().firstOrNull().orEmpty() }.ifBlank { uid }
}

/** A card on this device with its image files. */
data class LocalCard(val card: SyncCard, val front: File?, val back: File?)

/** This device's cards, as the sync engine sees them. */
interface LocalStore {
    suspend fun cards(): List<LocalCard>

    /** Cards deleted on this device: uid to time of deletion. */
    suspend fun deletions(): Map<String, Long>

    /** Adds or replaces the card with [SyncCard.uid], keeping its timestamps. */
    suspend fun put(card: SyncCard, front: ByteArray?, back: ByteArray?)

    /** Removes the card with [uid], which was deleted elsewhere. */
    suspend fun remove(uid: String)

    /** Drops this device's record that [uid] was deleted, once nothing more needs it. */
    suspend fun forget(uid: String)
}

/** What a card file in the repository holds: a card with its image fingerprints, or a deletion. */
internal sealed class Record {
    abstract val uid: String
    abstract val time: Long

    data class Card(val card: SyncCard, val front: String?, val back: String?) : Record() {
        override val uid get() = card.uid
        override val time get() = card.updatedAt
    }

    data class Deleted(override val uid: String, val deletedAt: Long) : Record() {
        override val time get() = deletedAt
    }

    fun toJson(): String = when (this) {
        is Card -> JSONObject()
            .put("uid", card.uid)
            .put("name", card.name)
            .put("jobTitle", card.jobTitle)
            .put("company", card.company)
            .put("phones", card.phones)
            .put("emails", card.emails)
            .put("websites", card.websites)
            .put("address", card.address)
            .put("notes", card.notes)
            .put("rawText", card.rawText)
            .put("createdAt", card.createdAt)
            .put("updatedAt", card.updatedAt)
            .put("front", front ?: JSONObject.NULL)
            .put("back", back ?: JSONObject.NULL)
        is Deleted -> JSONObject().put("uid", uid).put("deleted", true).put("deletedAt", deletedAt)
    }.toString()

    companion object {
        fun parse(json: String): Record {
            val o = JSONObject(json)
            val uid = o.getString("uid")
            if (o.optBoolean("deleted")) return Deleted(uid, o.getLong("deletedAt"))
            return Card(
                SyncCard(
                    uid = uid,
                    name = o.optString("name"),
                    jobTitle = o.optString("jobTitle"),
                    company = o.optString("company"),
                    phones = o.optString("phones"),
                    emails = o.optString("emails"),
                    websites = o.optString("websites"),
                    address = o.optString("address"),
                    notes = o.optString("notes"),
                    rawText = o.optString("rawText"),
                    createdAt = o.optLong("createdAt"),
                    updatedAt = o.optLong("updatedAt"),
                ),
                front = o.optString("front").takeIf { !o.isNull("front") && it.isNotEmpty() },
                back = o.optString("back").takeIf { !o.isNull("back") && it.isNotEmpty() },
            )
        }
    }
}

/** Why a sync failed, in terms the user can act on. */
class SyncException(val reason: Reason, message: String? = null, cause: Throwable? = null) :
    Exception(message ?: reason.name, cause) {
    enum class Reason {
        AUTH, NOT_FOUND, NETWORK, WRONG_PASSPHRASE, PASSPHRASE_CHANGED, UNSUPPORTED, ENCRYPTED, NOT_ENCRYPTED, CORRUPT, BUSY, CANCELLED, OTHER
    }
}
