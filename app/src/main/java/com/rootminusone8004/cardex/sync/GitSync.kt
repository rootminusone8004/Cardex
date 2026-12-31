package com.rootminusone8004.cardex.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.api.errors.GitAPIException
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.RefUpdate
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.Base64

/** The key that seals a repository's files, with what is needed to check it against the repository. */
class SyncKey(val key: ByteArray, val salt: ByteArray, val iterations: Int)

/**
 * Where the key comes from: the passphrase when connecting, the stored key afterwards; or
 * [None] for a repository that holds the cards unencrypted.
 */
sealed class KeySource {
    class Passphrase(val chars: CharArray) : KeySource()
    class Stored(val key: SyncKey) : KeySource()
    object None : KeySource()
}

data class SyncRemote(val url: String, val branch: String, val credentials: CredentialsProvider?)

/**
 * What a run does. A pull only changes this device; a push only changes the repository.
 *
 * [restoreDeleted]: a pull also brings back cards deleted on this device that the repository
 * still holds, which undoes deletions that were never pushed.
 * [confirmDeletions]: a push sends cards deleted on this device as deletions only if this
 * says yes, given the names of the cards that would go; without it they stay unsent.
 */
class SyncMode(
    val pull: Boolean,
    val push: Boolean,
    val restoreDeleted: Boolean = false,
    val confirmDeletions: (suspend (names: List<String>) -> Boolean)? = null,
) {
    companion object {
        /** Repository to device, restoring cards deleted here that were not pushed. */
        val PULL = SyncMode(pull = true, push = false, restoreDeleted = true)

        /** Both ways, but deletions made on this device are kept back. */
        val BOTH_KEEP_DELETIONS = SyncMode(pull = true, push = true)

        /** Device to repository; deletions go only if [confirm] allows them. */
        fun push(confirm: suspend (names: List<String>) -> Boolean) =
            SyncMode(pull = false, push = true, confirmDeletions = confirm)
    }
}

/**
 * [pending]: cards deleted on this device whose deletion has not reached the repository.
 * [key]: the repository's key, or null if it is not encrypted.
 */
class SyncOutcome(val received: Int, val sent: Int, val pending: Int, val key: SyncKey?)

/**
 * Sync between this device's cards and a git repository.
 *
 * An encrypted repository holds `cardex.json` (how the key is derived, and a value to check
 * it), `cards/<uid>.cdx` with one encrypted card or deletion each, and
 * `images/<fingerprint>.cdx` with the encrypted photos. An unencrypted one, chosen when it was
 * set up and marked so in `cardex.json`, holds the same as readable `cards/<uid>.json` and
 * `images/<sha-256>.jpg`. A run fetches the branch, makes the local copy match it exactly,
 * and compares every card: whichever side changed it last wins. A pull applies the
 * repository's winners to the device; a push writes the device's winners to the repository,
 * commits and pushes, starting over if someone pushed in between. Deletions made on this
 * device are only pushed when [SyncMode.confirmDeletions] allows it, so a card deleted by
 * mistake stays in the repository and a pull brings it back. The local copy of the
 * repository is only a cache and can be rebuilt at any time.
 */
class GitSync(
    private val dir: File,
    private val remote: SyncRemote,
    private val store: LocalStore,
    private val newRepoIterations: Int = SyncCrypto.DEFAULT_ITERATIONS,
) {

    /** Deletions the user already allowed, so a retry does not ask again. */
    private val approved = HashSet<String>()

    suspend fun run(source: KeySource, mode: SyncMode): SyncOutcome = withContext(Dispatchers.IO) {
        approved.clear()
        try {
            repeat(ATTEMPTS) {
                val result = attempt(source, mode)
                if (result != null) return@withContext result
            }
            throw SyncException(SyncException.Reason.BUSY)
        } catch (e: SyncException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw classify(e)
        }
    }

    /** One fetch and merge, with commit and push if pushing; null if the push lost a race. */
    private suspend fun attempt(source: KeySource, mode: SyncMode): SyncOutcome? {
        var git = open()
        try {
            git.fetch()
                .setRemote(ORIGIN)
                .setRefSpecs(RefSpec("+refs/heads/*:refs/remotes/$ORIGIN/*"))
                .setCredentialsProvider(remote.credentials)
                .setTimeout(TIMEOUT)
                .call()
            val tracking = git.repository.exactRef("refs/remotes/$ORIGIN/${remote.branch}")
            if (tracking == null) {
                // Empty branch: start from nothing, even if an earlier push never got through.
                if (git.repository.resolve("HEAD") != null) {
                    git.close()
                    dir.deleteRecursively()
                    git = open()
                }
            } else {
                val update = git.repository.updateRef("refs/heads/${remote.branch}")
                update.setNewObjectId(tracking.objectId)
                update.forceUpdate().also { check(it != RefUpdate.Result.LOCK_FAILURE) { "Could not update the branch" } }
                git.reset().setMode(ResetCommand.ResetType.HARD).setRef(tracking.objectId.name).call()
                git.clean().setForce(true).setCleanDirectories(true).call()
            }

            val (key, codec) = resolveKey(source)
            val merged = merge(codec, mode)
            if (!mode.push) return SyncOutcome(merged.received, 0, merged.pending, key)

            git.add().addFilepattern(".").call()
            git.add().setUpdate(true).addFilepattern(".").call()
            val status = git.status().call()
            if (status.hasUncommittedChanges()) {
                val who = PersonIdent("Cardex", "cardex@localhost")
                git.commit()
                    .setMessage(if (tracking == null) "Start Cardex card store" else "Push ${merged.sent} card change(s)")
                    .setAuthor(who)
                    .setCommitter(who)
                    .call()
                val results = git.push()
                    .setRemote(ORIGIN)
                    .setRefSpecs(RefSpec("refs/heads/${remote.branch}:refs/heads/${remote.branch}"))
                    .setCredentialsProvider(remote.credentials)
                    .setTimeout(TIMEOUT)
                    .call()
                for (result in results) {
                    for (update in result.remoteUpdates) {
                        when (update.status) {
                            RemoteRefUpdate.Status.OK, RemoteRefUpdate.Status.UP_TO_DATE -> Unit
                            RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD,
                            RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED -> return null
                            else -> throw SyncException(
                                SyncException.Reason.OTHER, update.message ?: update.status.name,
                            )
                        }
                    }
                }
            }
            // The deletions are in the repository now; this device no longer needs to hold them.
            merged.sentDeletions.forEach { store.forget(it) }
            return SyncOutcome(merged.received, merged.sent, merged.pending, key)
        } finally {
            git.close()
        }
    }

    /** The local copy of the repository, made afresh if missing or set up for another remote. */
    private fun open(): Git {
        if (File(dir, ".git").isDirectory) {
            val git = Git.open(dir)
            val config = git.repository.config
            if (config.getString("remote", ORIGIN, "url") == remote.url &&
                config.getString("cardex", null, "branch") == remote.branch
            ) {
                return git
            }
            git.close()
        }
        dir.deleteRecursively()
        dir.mkdirs()
        val git = Git.init().setDirectory(dir).setInitialBranch(remote.branch).call()
        git.repository.config.apply {
            setString("remote", ORIGIN, "url", remote.url)
            setString("remote", ORIGIN, "fetch", "+refs/heads/*:refs/remotes/$ORIGIN/*")
            setString("cardex", null, "branch", remote.branch)
            // Housekeeping is not needed for a small cache, and needs Java parts Android lacks.
            setInt("gc", null, "auto", 0)
            setInt("gc", null, "autopacklimit", 0)
            setBoolean("core", null, "filemode", false)
            save()
        }
        return git
    }

    // region Key

    /** The repository's key (null if unencrypted) and how its files are read and written. */
    private fun resolveKey(source: KeySource): Pair<SyncKey?, Codec> {
        val metaFile = File(dir, META)
        val b64 = Base64.getEncoder()
        if (!metaFile.exists()) {
            // A new store, or one that was emptied: set it up with this key, or none.
            val key = when (source) {
                is KeySource.None -> null
                is KeySource.Stored -> source.key
                is KeySource.Passphrase -> {
                    val salt = SyncCrypto.newSalt()
                    SyncKey(SyncCrypto.deriveKey(source.chars, salt, newRepoIterations), salt, newRepoIterations)
                }
            }
            val meta = JSONObject().put("app", "Cardex").put("format", FORMAT)
            if (key == null) {
                meta.put("encryption", PLAIN)
            } else {
                meta.put("kdf", SyncCrypto.KDF)
                    .put("iterations", key.iterations)
                    .put("salt", b64.encodeToString(key.salt))
                    .put("check", b64.encodeToString(SyncCrypto.encrypt(key.key, CHECK, META)))
            }
            metaFile.writeText(meta.toString(2) + "\n")
            val readme = File(dir, "README.md")
            if (!readme.exists()) readme.writeText(if (key == null) README_PLAIN else README)
            return key to codec(key)
        }

        val meta = try {
            JSONObject(metaFile.readText())
        } catch (e: JSONException) {
            throw SyncException(SyncException.Reason.UNSUPPORTED)
        }
        if (meta.optInt("format") != FORMAT) throw SyncException(SyncException.Reason.UNSUPPORTED)
        if (meta.optString("encryption") == PLAIN) {
            if (source !is KeySource.None) throw SyncException(SyncException.Reason.NOT_ENCRYPTED)
            return null to codec(null)
        }
        if (meta.optString("kdf") != SyncCrypto.KDF) throw SyncException(SyncException.Reason.UNSUPPORTED)
        val b64d = Base64.getDecoder()
        val salt = b64d.decode(meta.getString("salt"))
        val iterations = meta.getInt("iterations")
        val check = b64d.decode(meta.getString("check"))
        val key = when (source) {
            is KeySource.None -> throw SyncException(SyncException.Reason.ENCRYPTED)
            is KeySource.Stored -> {
                val key = source.key
                if (!key.salt.contentEquals(salt) || !opens(key.key, check)) {
                    throw SyncException(SyncException.Reason.PASSPHRASE_CHANGED)
                }
                key
            }
            is KeySource.Passphrase -> {
                val key = SyncCrypto.deriveKey(source.chars, salt, iterations)
                if (!opens(key, check)) throw SyncException(SyncException.Reason.WRONG_PASSPHRASE)
                SyncKey(key, salt, iterations)
            }
        }
        return key to codec(key)
    }

    /** How files are stored: sealed with the key, or as they are. */
    private class Codec(
        val cardExt: String,
        val imageExt: String,
        val seal: (ByteArray, String) -> ByteArray,
        /** The plain bytes, or null if the file was not made by this store (or was altered). */
        val open: (ByteArray, String) -> ByteArray?,
        val imageName: (ByteArray) -> String,
        val cardText: (Record) -> String,
    )

    private fun codec(key: SyncKey?): Codec = if (key != null) {
        Codec(
            cardExt = EXT, imageExt = EXT,
            seal = { bytes, path -> SyncCrypto.encrypt(key.key, bytes, path) },
            open = { bytes, path -> SyncCrypto.decrypt(key.key, bytes, path) },
            imageName = { SyncCrypto.fingerprint(key.key, it) },
            cardText = { it.toJson() },
        )
    } else {
        Codec(
            cardExt = ".json", imageExt = ".jpg",
            seal = { bytes, _ -> bytes },
            open = { bytes, _ -> bytes },
            imageName = { bytes ->
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(40)
            },
            cardText = { JSONObject(it.toJson()).toString(2) + "\n" },
        )
    }

    private fun opens(key: ByteArray, check: ByteArray) =
        SyncCrypto.decrypt(key, check, META)?.contentEquals(CHECK) == true

    // endregion

    // region Merge

    private class Merged(val received: Int, val sent: Int, val pending: Int, val sentDeletions: List<String>)

    /** Applies [mode] to device and repository files; nothing is committed here. */
    private suspend fun merge(codec: Codec, mode: SyncMode): Merged {
        val cardsDir = File(dir, CARDS).apply { mkdirs() }
        val imagesDir = File(dir, IMAGES).apply { mkdirs() }

        val remote = HashMap<String, Record>()
        cardsDir.listFiles { f -> f.name.endsWith(codec.cardExt) }?.forEach { file ->
            val path = "$CARDS/${file.name}"
            val plain = codec.open(file.readBytes(), path)
                ?: throw SyncException(SyncException.Reason.CORRUPT, path)
            val record = try {
                Record.parse(String(plain))
            } catch (e: JSONException) {
                throw SyncException(SyncException.Reason.CORRUPT, path)
            }
            if (file.name == "${record.uid}${codec.cardExt}") remote[record.uid] = record
        }
        val local = store.cards().associateBy { it.card.uid }
        val deletions = store.deletions()

        // Cards deleted here that the repository still holds, unchanged since.
        val unsent = deletions.filter { (uid, at) ->
            uid !in local && (remote[uid] as? Record.Card)?.let { at >= it.card.updatedAt } == true
        }
        var sendDeletions = emptySet<String>()
        val confirm = mode.confirmDeletions
        if (mode.push && confirm != null && unsent.isNotEmpty()) {
            val ask = unsent.keys - approved
            if (ask.isNotEmpty()) {
                val names = ask.map { (remote.getValue(it) as Record.Card).card.label() }.sorted()
                if (!confirm(names)) throw SyncException(SyncException.Reason.CANCELLED)
                approved += ask
            }
            sendDeletions = unsent.keys
        }

        var received = 0
        var sent = 0
        var pending = 0
        val sentDeletions = ArrayList<String>()
        val final = HashMap<String, Record>(remote)

        fun write(record: Record) {
            val path = "$CARDS/${record.uid}${codec.cardExt}"
            File(dir, path).writeBytes(codec.seal(codec.cardText(record).toByteArray(), path))
            final[record.uid] = record
            sent++
        }

        fun sealImage(file: File?): String? {
            val bytes = file?.takeIf { it.isFile }?.readBytes() ?: return null
            val name = codec.imageName(bytes)
            val path = "$IMAGES/$name${codec.imageExt}"
            val target = File(dir, path)
            if (!target.exists()) target.writeBytes(codec.seal(bytes, path))
            return name
        }

        fun openImage(name: String?): ByteArray? {
            if (name == null) return null
            val path = "$IMAGES/$name${codec.imageExt}"
            val file = File(dir, path).takeIf { it.isFile } ?: return null
            return codec.open(file.readBytes(), path)
        }

        fun send(card: LocalCard) {
            if (mode.push) write(Record.Card(card.card, sealImage(card.front), sealImage(card.back)))
        }

        suspend fun take(card: Record.Card) {
            if (!mode.pull) return
            store.put(card.card, openImage(card.front), openImage(card.back))
            received++
        }

        for (uid in local.keys + deletions.keys + remote.keys) {
            val mine = local[uid]
            val deletedAt = deletions[uid]
            when (val theirs = remote[uid]) {
                null -> when {
                    mine != null -> send(mine)
                    // The repository never had it: nothing to delete there.
                    deletedAt != null -> store.forget(uid)
                }
                is Record.Card -> when {
                    mine != null && mine.card.updatedAt > theirs.card.updatedAt -> send(mine)
                    mine != null && mine.card.updatedAt == theirs.card.updatedAt -> Unit
                    mine == null && uid in unsent -> when {
                        uid in sendDeletions -> {
                            write(Record.Deleted(uid, deletedAt!!))
                            sentDeletions += uid
                        }
                        mode.pull && mode.restoreDeleted -> take(theirs)
                        else -> pending++
                    }
                    else -> take(theirs)
                }
                is Record.Deleted -> when {
                    // Edited here after it was deleted elsewhere: keep it.
                    mine != null && mine.card.updatedAt > theirs.deletedAt -> send(mine)
                    mine != null -> if (mode.pull) {
                        store.remove(uid)
                        received++
                    }
                    deletedAt != null -> store.forget(uid)
                }
            }
        }

        if (mode.push) {
            // Photos no card refers to any more.
            val used = final.values.filterIsInstance<Record.Card>().flatMap { listOfNotNull(it.front, it.back) }.toSet()
            imagesDir.listFiles { f -> f.name.endsWith(codec.imageExt) }?.forEach { file ->
                if (file.name.removeSuffix(codec.imageExt) !in used) file.delete()
            }
        }
        return Merged(received, sent, pending, sentDeletions)
    }

    // endregion

    private fun classify(e: Exception): SyncException {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        val text = chain.joinToString(" ") { it.message.orEmpty() }.lowercase()
        val reason = when {
            chain.any {
                it is UnknownHostException || it is ConnectException ||
                    it is SocketTimeoutException || it is NoRouteToHostException
            } -> SyncException.Reason.NETWORK
            "not authorized" in text || "authentication" in text || "401" in text || "403" in text ->
                SyncException.Reason.AUTH
            "not found" in text || "404" in text || "does not appear to be a git repository" in text ->
                SyncException.Reason.NOT_FOUND
            e is GitAPIException || e is IOException -> SyncException.Reason.OTHER
            else -> SyncException.Reason.OTHER
        }
        return SyncException(reason, chain.lastOrNull { !it.message.isNullOrBlank() }?.message, e)
    }

    private companion object {
        const val ORIGIN = "origin"
        const val META = "cardex.json"
        const val CARDS = "cards"
        const val IMAGES = "images"
        const val EXT = ".cdx"
        const val PLAIN = "none"
        const val FORMAT = 1
        const val ATTEMPTS = 3
        const val TIMEOUT = 30
        val CHECK = "cardex".toByteArray()
        val README = """
            |# Cardex cards
            |
            |This repository stores visiting cards synced by the Cardex app.
            |Everything under `cards/` and `images/` is encrypted with AES-256-GCM using a key derived
            |from a passphrase (see `cardex.json`), so it cannot be read here.
            |Do not edit these files by hand.
            |""".trimMargin()
        val README_PLAIN = """
            |# Cardex cards
            |
            |This repository stores visiting cards synced by the Cardex app, **unencrypted**:
            |anyone who can see this repository can read them. Each card is a JSON file under
            |`cards/`, and `images/` holds the card photos.
            |Do not edit these files by hand.
            |""".trimMargin()
    }
}
