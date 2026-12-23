package com.utako.app.ui.share

import com.utako.app.data.source.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PosterActivityTest {
    @Test fun intentTargetsPosterActivityAndCarriesTheSongs() {
        val context = RuntimeEnvironment.getApplication()
        val target = ShareTarget.of(Song("id1", "Judul", "Artis", 123_000, null))
        val intent = PosterActivity.intent(context, target, listOf(Song("id2", "Lain", "Band", 99_000, null)))
        assertEquals(PosterActivity::class.java.name, intent.component?.className)
        assertNotNull(intent.getStringExtra("poster_payload"))
    }
}
