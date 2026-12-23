package com.utako.app.data

import com.utako.app.data.db.ListenDao
import com.utako.app.player.ListenWrite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** Where playback writes its listen log lines: the local database, or the signed-in account cache. */
interface ListenSink {
    fun write(event: ListenWrite?)
    fun write(events: List<ListenWrite>)
}

/**
 * Writes log lines one at a time, in order: an update must not pass the line it updates. It outlives the player's
 * service, so the last line of a stopped song still lands. A failed write never touches the music.
 */
class ListenLog(private val dao: ListenDao, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) : ListenSink {
    private val writes = Channel<ListenWrite>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (w in writes) try {
                when (w) {
                    is ListenWrite.New -> dao.insert(w.listen)
                    is ListenWrite.Heard -> dao.update(w.startedAt, w.seconds, w.skipped)
                }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("ListenLog", "couldn't write: $e") }
        }
    }

    override fun write(event: ListenWrite?) { if (event != null) writes.trySend(event) }
    override fun write(events: List<ListenWrite>) = events.forEach(::write)
}
