package com.rootminusone8004.cardex.sync

import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class GitSyncTest {

    /** A device's cards, kept in memory. */
    private class Device(val root: File) : LocalStore {
        val cards = LinkedHashMap<String, LocalCard>()
        val deleted = HashMap<String, Long>()
        private var n = 0

        fun add(card: SyncCard, front: ByteArray? = null) {
            cards[card.uid] = LocalCard(card, front?.let { image(it) }, null)
        }

        fun edit(uid: String, change: (SyncCard) -> SyncCard) {
            val c = cards.getValue(uid)
            cards[uid] = c.copy(card = change(c.card))
        }

        fun delete(uid: String, at: Long) {
            cards.remove(uid)
            deleted[uid] = at
        }

        private fun image(bytes: ByteArray) = File(root, "img${n++}.jpg").apply { writeBytes(bytes) }

        override suspend fun cards() = cards.values.toList()
        override suspend fun deletions() = HashMap(deleted)
        override suspend fun put(card: SyncCard, front: ByteArray?, back: ByteArray?) {
            cards[card.uid] = LocalCard(card, front?.let { image(it) }, back?.let { image(it) })
            deleted.remove(card.uid)
        }
        override suspend fun remove(uid: String, deletedAt: Long) {
            cards.remove(uid)
            deleted[uid] = deletedAt
        }
    }

    private lateinit var tmp: File
    private lateinit var url: String

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("cardex-sync").toFile()
        val bare = File(tmp, "remote.git")
        Git.init().setBare(true).setDirectory(bare).call().close()
        url = bare.toURI().toString()
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun device(name: String) = Device(File(tmp, name).apply { mkdirs() })

    private fun engine(device: Device, branch: String = "main") =
        GitSync(File(device.root, "repo"), SyncRemote(url, branch, null), device, newRepoIterations = 1000)

    private fun pass(p: String = "correct horse") = KeySource.Passphrase(p.toCharArray())

    private fun card(uid: String, name: String, t: Long) = SyncCard(uid = uid, name = name, createdAt = t, updatedAt = t)

    @Test
    fun cardsAndPhotosReachASecondDevice() = runBlocking {
        val a = device("a")
        val photo = ByteArray(5000) { (it * 7).toByte() }
        a.add(card("u1", "Rahim Uddin", 100), front = photo)
        a.add(card("u2", "Jane Doe", 200))
        val first = engine(a).sync(pass())
        assertEquals(0, first.received)
        assertEquals(2, first.sent)

        val b = device("b")
        val joined = engine(b).sync(pass())
        assertEquals(2, joined.received)
        assertEquals(0, joined.sent)
        assertEquals("Rahim Uddin", b.cards.getValue("u1").card.name)
        assertArrayEquals(photo, b.cards.getValue("u1").front!!.readBytes())
        assertNull(b.cards.getValue("u2").front)

        // Nothing changed: nothing to send, and no new commit.
        val again = engine(a).sync(KeySource.Stored(first.key))
        assertEquals(0, again.received + again.sent)
    }

    @Test
    fun latestChangeWinsInBothDirections() = runBlocking {
        val a = device("a")
        val b = device("b")
        a.add(card("u1", "Old", 100))
        a.add(card("u2", "Keep", 100))
        val key = engine(a).sync(pass()).key
        engine(b).sync(pass())

        b.edit("u1") { it.copy(name = "New", updatedAt = 300) }
        engine(b).sync(KeySource.Stored(key))
        a.delete("u2", at = 400)
        engine(a).sync(KeySource.Stored(key))

        engine(a).sync(KeySource.Stored(key))
        engine(b).sync(KeySource.Stored(key))
        assertEquals("New", a.cards.getValue("u1").card.name)
        assertFalse("u2" in b.cards)
        assertEquals(400L, b.deleted["u2"])
    }

    @Test
    fun editAfterDeletionElsewhereKeepsTheCard() = runBlocking {
        val a = device("a")
        val b = device("b")
        a.add(card("u1", "Card", 100))
        val key = engine(a).sync(pass()).key
        engine(b).sync(pass())

        a.delete("u1", at = 200)
        engine(a).sync(KeySource.Stored(key))
        b.edit("u1") { it.copy(notes = "met at the fair", updatedAt = 300) } // b hasn't synced the deletion
        engine(b).sync(KeySource.Stored(key))
        engine(a).sync(KeySource.Stored(key))

        assertEquals("met at the fair", a.cards.getValue("u1").card.notes)
        assertTrue("u1" in b.cards)
    }

    @Test
    fun wrongPassphraseIsRejected() = runBlocking {
        val a = device("a")
        a.add(card("u1", "Card", 100))
        engine(a).sync(pass())
        val b = device("b")
        try {
            engine(b).sync(pass("wrong"))
            fail("expected a wrong passphrase")
        } catch (e: SyncException) {
            assertEquals(SyncException.Reason.WRONG_PASSPHRASE, e.reason)
        }
        assertTrue(b.cards.isEmpty())
    }

    @Test
    fun storeSetUpAgainWithAnotherPassphraseIsNoticed() = runBlocking {
        val a = device("a")
        a.add(card("u1", "Card", 100))
        val key = engine(a).sync(pass()).key

        // Someone empties the branch and starts over with another passphrase.
        val b = device("b")
        engine(b, branch = "main").sync(pass()) // joins first
        val c = device("c")
        GitSync(File(c.root, "repo"), SyncRemote(url, "other", null), c, 1000).sync(pass("different"))
        val other = File(tmp, "clone")
        Git.cloneRepository().setURI(url).setBranch("other").setDirectory(other).call().use { git ->
            git.push().setRefSpecs(org.eclipse.jgit.transport.RefSpec("+refs/heads/other:refs/heads/main")).call()
        }
        try {
            engine(a).sync(KeySource.Stored(key))
            fail("expected a changed passphrase")
        } catch (e: SyncException) {
            assertEquals(SyncException.Reason.PASSPHRASE_CHANGED, e.reason)
        }
    }

    @Test
    fun repositoryFilesRevealNothing() = runBlocking {
        val a = device("a")
        a.add(card("u1", "Rahim Uddin", 100).copy(phones = "01712-345678"), front = "JPEGDATA".toByteArray())
        engine(a).sync(pass())

        val clone = File(tmp, "look")
        Git.cloneRepository().setURI(url).setBranch("main").setDirectory(clone).call().close()
        val files = clone.walkTopDown().filter { it.isFile && !it.path.contains("/.git/") }.toList()
        assertTrue(files.any { it.path.endsWith("cardex.json") })
        assertEquals(1, files.count { it.parentFile?.name == "cards" })
        assertEquals(1, files.count { it.parentFile?.name == "images" })
        for (f in files.filter { it.extension == "cdx" }) {
            val text = String(f.readBytes(), Charsets.ISO_8859_1)
            assertFalse(f.name, "Rahim" in text || "01712" in text || "JPEGDATA" in text)
        }
    }

    @Test
    fun tamperedFileIsRejected() {
        val key = SyncCrypto.deriveKey("p".toCharArray(), SyncCrypto.newSalt(), 1000)
        val sealed = SyncCrypto.encrypt(key, "hello".toByteArray(), "cards/a.cdx")
        assertArrayEquals("hello".toByteArray(), SyncCrypto.decrypt(key, sealed, "cards/a.cdx"))
        assertNull(SyncCrypto.decrypt(key, sealed, "cards/b.cdx")) // moved to another name
        sealed[sealed.size - 1] = (sealed.last() + 1).toByte()
        assertNull(SyncCrypto.decrypt(key, sealed, "cards/a.cdx")) // altered
    }
}
