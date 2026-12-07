package com.utako.app.data.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.utako.app.data.BackupFile
import com.utako.app.data.BackupPlaylist
import com.utako.app.data.BackupPlaylistSong
import com.utako.app.data.decodeBackup
import com.utako.app.data.encode
import com.utako.app.data.source.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The same database the phone uses, opened the way the desktop app opens it: plain Java, bundled SQLite. */
class DesktopDbTest {
    private lateinit var db: AppDatabase

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder<AppDatabase>(factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
    }

    @After fun close() = db.close()

    @Test fun playlistsKeepSongsInOrder() = runBlocking {
        db.songs().upsert(Song("a", "Atap Rumah", "Rumah Timur", 190, null).toEntity())
        db.songs().upsert(Song("b", "Lampu Kota", "Nara Senja", 197, null).toEntity())
        val id = db.playlists().create("Road trip")
        db.playlists().addSong(id, "b"); db.playlists().addSong(id, "a")
        assertEquals(listOf("b", "a"), db.playlists().observeSongs(id).first().map { it.id })
    }

    @Test fun aBackupMergesTwiceWithoutDoubling() = runBlocking {
        val file = BackupFile(
            "0.13.0", 1L, listOf(SongEntity("a", "Atap Rumah", "Rumah Timur", 190, null, 5L, null, null)),
            listOf(BackupPlaylist("Road trip", 1L, null, listOf(BackupPlaylistSong("a", 2L)))),
            emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(),
        ).let { decodeBackup(it.encode()) }
        db.backup().merge(file); db.backup().merge(file)
        assertEquals(1, db.backup().playlists().size)
        assertEquals(1, db.backup().playlistSongs().size)
        assertEquals(1, db.backup().songs().size)
    }

    @Test fun relatedReplaceKeepsOnlyTheNewList() = runBlocking {
        db.related().replace("s", listOf(RelatedEntity("s", "a", 0, 1), RelatedEntity("s", "b", 1, 1), RelatedEntity("s", "c", 2, 1)))
        db.related().replace("s", listOf(RelatedEntity("s", "y", 1, 2), RelatedEntity("s", "x", 0, 2)))
        assertEquals(listOf("x", "y"), db.related().forSeed("s").map { it.songId })
    }
    @Test fun aFileAtVersionNineGetsTheAccountId() = runBlocking {
        val file = java.io.File.createTempFile("music", ".db").also { it.deleteOnExit() }
        fun open() = Room.databaseBuilder<AppDatabase>(file.path, factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
        val id = open().run { playlists().create("Road trip").also { close() } }
        BundledSQLiteDriver().open(file.path).use { c ->
            c.prepare("ALTER TABLE playlists DROP COLUMN remoteId").use { it.step() }
            c.prepare("PRAGMA user_version = 9").use { it.step() }
        }
        open().apply {
            assertEquals(null, playlists().byId(id)!!.remoteId)
            playlists().setRemoteId(id, "3f0c2f9e-0000-4000-8000-000000000000")
            assertEquals("3f0c2f9e-0000-4000-8000-000000000000", playlists().byRemote("3f0c2f9e-0000-4000-8000-000000000000")!!.remoteId)
            close()
        }
        Unit
    }

    @Test fun theAccountsSongsReplaceTheOnesHere() = runBlocking {
        db.songs().upsert(Song("a", "A", "X", 1, null).toEntity()); db.songs().upsert(Song("b", "B", "X", 1, null).toEntity())
        val id = db.playlists().create("Mine")
        db.playlists().addSong(id, "a")
        db.playlists().setSongs(id, listOf("b" to 5L, "a" to 6L))
        assertEquals(listOf("b", "a"), db.playlists().rows(id).map { it.songId })
    }

    @Test fun aPlaylistBroughtFromTheAccountKeepsItsId() = runBlocking {
        val first = db.playlists().createFromAccount("remote-1", "From web", 10L)
        val again = db.playlists().createFromAccount("remote-1", "From web", 10L)
        assertEquals(first, again)
        assertEquals("From web", db.playlists().byId(first)!!.name)
    }
}

/** An older desktop file is upgraded by the steps, the way the phone's older files are. */
class DesktopUpgradeTest {
    /** The playlist name columns came with version 9, the account id with version 10. */
    private fun dropNameColumns(c: androidx.sqlite.SQLiteConnection) =
        ("nameStyle nameLogo logoTint nameShow remoteId").split(' ').forEach { col -> c.prepare("ALTER TABLE playlists DROP COLUMN $col").use { it.step() } }

    @Test fun aFileAtVersionEightGetsTheNameColumns() = runBlocking {
        val file = java.io.File.createTempFile("music", ".db").also { it.deleteOnExit() }
        fun open() = Room.databaseBuilder<AppDatabase>(file.path, factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
        val id = open().run { playlists().create("Road trip").also { close() } }
        BundledSQLiteDriver().open(file.path).use { c ->
            dropNameColumns(c)
            c.prepare("PRAGMA user_version = 8").use { it.step() }
        }
        open().apply {
            val p = playlists().byId(id)!!
            assertEquals(null, p.nameStyle); assertEquals(true, p.logoTint); assertEquals(null, p.nameShow)
            playlists().setNameStyle(id, "gothic")
            assertEquals(com.utako.app.data.NameLook(com.utako.app.data.NameShow.TEXT, com.utako.app.data.NameStyle.GOTHIC, tint = true), playlists().byId(id)!!.look())
            playlists().setNameLogo(id, "l.png")
            val l = playlists().byId(id)!!.look()
            assertEquals(com.utako.app.data.NameShow.OWN, l.show); assertEquals(com.utako.app.data.NameStyle.GOTHIC, l.style)
            playlists().setLogoTint(id, false)
            assertEquals(false, playlists().observePlaylists().first().single().look().tint)
            close()
        }
        Unit
    }

    @Test fun aFileAtVersionSevenGetsTheRelatedTable() = runBlocking {
        val file = java.io.File.createTempFile("music", ".db").also { it.deleteOnExit() }
        fun open() = Room.databaseBuilder<AppDatabase>(file.path, factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
        open().apply { songs().upsert(Song("s", "T", "A", 100, null).toEntity()); close() }
        BundledSQLiteDriver().open(file.path).use { c ->
            c.prepare("DROP TABLE related").use { it.step() }
            dropNameColumns(c)
            c.prepare("PRAGMA user_version = 7").use { it.step() }
        }
        open().apply {
            related().replace("s", listOf(RelatedEntity("s", "x", 0, 1)))
            assertEquals(listOf("x"), related().forSeed("s").map { it.songId })
            assertEquals("T", songs().get("s")!!.title)
            close()
        }
        Unit
    }

    @Test fun aFileAtVersionFiveGetsTheNotesTable() = runBlocking {
        val file = java.io.File.createTempFile("music", ".db").also { it.deleteOnExit() }
        fun open() = Room.databaseBuilder<AppDatabase>(file.path, factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
        open().apply { songs().upsert(Song("s", "T", "A", 100, null).toEntity()); close() }
        // wind the file back to how version 5 left it
        BundledSQLiteDriver().open(file.path).use { c ->
            c.prepare("DROP TABLE song_notes").use { it.step() }
            c.prepare("ALTER TABLE playlists DROP COLUMN cover").use { it.step() }
            dropNameColumns(c)
            c.prepare("PRAGMA user_version = 5").use { it.step() }
        }
        open().apply {
            notes().put(SongNoteEntity("s", "kept", 1))
            assertEquals("kept", notes().observe("s").first())
            assertEquals("T", songs().get("s")!!.title)
            close()
        }
        Unit
    }
}
