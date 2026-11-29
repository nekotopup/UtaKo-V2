package com.utako.app.data

import com.utako.app.data.db.HistoryDao
import com.utako.app.data.db.SongDao
import com.utako.app.data.db.toEntity
import com.utako.app.data.source.Song

/** Records every song that starts playing, wherever it was started from or reached. */
class HistoryRecorder(
    private val history: HistoryDao,
    private val songs: SongDao,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun onPlayed(song: Song) {
        songs.upsert(song.toEntity())
        history.record(song.id, now())
    }
}
