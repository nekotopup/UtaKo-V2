package com.utako.app.ui.components

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.utako.app.data.FakeMusicSource
import com.utako.app.data.db.toEntity
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.PageContent
import com.utako.app.data.source.PageLink
import com.utako.app.data.source.SearchType
import com.utako.app.data.testSong
import com.utako.app.ui.home.HomeContent
import com.utako.app.ui.home.PageActions
import com.utako.app.ui.home.PageScreen
import com.utako.app.ui.home.PageViewModel
import com.utako.app.ui.theme.MusicTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoadingShapesTest {
    @get:Rule val compose = createComposeRule()

    private val gate = CompletableDeferred<PageContent>()
    private fun page(type: SearchType = SearchType.PLAYLISTS) = PageViewModel(object : MusicSource by FakeMusicSource() {
        override suspend fun page(link: PageLink) = gate.await()
    }, PageLink(type, "u", "Name", "", null))

    private fun show(vm: PageViewModel) = compose.setContent {
        MusicTheme { PageScreen(vm, emptySet(), {}, { _, _, _ -> }, { _, _ -> }, {}, PageActions(), 0.dp) }
    }

    @Test fun aQuickLoadShowsNothingAndASlowOneHasOneDescription() {
        compose.mainClock.autoAdvance = false
        compose.setContent { MusicTheme { LoadingShapes { repeat(3) { LoadingRow() } } } }
        compose.mainClock.advanceTimeBy(100)
        compose.onAllNodesWithContentDescription("Loading").assertCountEquals(0)
        compose.mainClock.advanceTimeBy(100)
        compose.onAllNodesWithContentDescription("Loading").assertCountEquals(1)
    }

    @Test fun aShapeRowIsTheHeightARealRowHasWithItsCover() {
        compose.setContent { MusicTheme { LoadingRow() } }
        compose.onNodeWithTag("loading_row").assertHeightIsEqualTo(70.dp)
    }

    @Test fun theFirstSongLandsWhereTheFirstShapeWas() {
        val vm = page()
        show(vm)
        val shape = compose.onAllNodesWithTag("loading_row").onFirst().getUnclippedBoundsInRoot()
        gate.complete(PageContent("Name", "", "Playlist", null, listOf(testSong), emptyList()))
        compose.waitForIdle()
        // the title is merged into its whole row, so this is the top of the row
        assertEquals(shape.top.value, compose.onNodeWithText(testSong.title).getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test fun aFailedLoadSwapsTheShapesForItsMessage() {
        val vm = page()
        show(vm)
        compose.onAllNodesWithTag("loading_row").assertCountEquals(5)
        gate.completeExceptionally(RuntimeException("no network"))
        compose.waitForIdle()
        compose.onAllNodesWithTag("loading_row").assertCountEquals(0)
        compose.onNodeWithText("Retry").assertIsDisplayed()
    }

    @Test fun anEmptyPageKeepsItsWords() {
        val vm = page()
        show(vm)
        gate.complete(PageContent("Name", "", "Playlist", null, emptyList(), emptyList()))
        compose.waitForIdle()
        compose.onAllNodesWithTag("loading_row").assertCountEquals(0)
        compose.onNodeWithText("Nothing to play here.").assertIsDisplayed()
    }

    @Test fun homeOnlySaysItsEmptyOnceTheHistoryIsRead() {
        var loading by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { MusicTheme { HomeContent(emptyList(), emptySet(), { _, _, _ -> }, {}, loading = loading) } }
        val words = "Nothing played yet"
        compose.onNodeWithText(words).assertDoesNotExist()
        loading = false
        compose.onNodeWithText(words).assertIsDisplayed()
    }


    @Test fun onAnArtistPageTheFirstSongLandsWhereTheFirstShapeWas() {
        val vm = page(SearchType.ARTISTS)
        show(vm)
        val shape = compose.onAllNodesWithTag("loading_row").onFirst().getUnclippedBoundsInRoot()
        gate.complete(PageContent("Name", "", "Artist", null, listOf(testSong), emptyList()))
        compose.waitForIdle()
        assertEquals(shape.top.value, compose.onNodeWithText(testSong.title).getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test fun onYourOwnPlaylistTheFirstSongLandsWhereTheFirstShapeWas() {
        var songs by androidx.compose.runtime.mutableStateOf<List<com.utako.app.data.db.SongEntity>?>(null)
        compose.setContent {
            MusicTheme {
                com.utako.app.ui.playlists.PlaylistDetailContent(
                    "Mine", songs.orEmpty(), "", {}, com.utako.app.data.PlaylistOrder.CUSTOM, {}, {}, {}, { _, _ -> }, {}, {}, {}, loading = songs == null,
                )
            }
        }
        // Keep the first row in view even on small test screens with the playlist actions above it.
        compose.onNode(hasScrollAction()).performScrollToIndex(1)
        val shape = compose.onAllNodesWithTag("loading_row").onFirst().getUnclippedBoundsInRoot()
        // Keep enough rows below the viewport so replacing five loading rows cannot clamp the scroll position.
        songs = listOf(testSong.toEntity()) + (1..9).map { testSong.copy(id = "song-$it", title = "Other $it").toEntity() }
        compose.waitForIdle()
        assertEquals(shape.top.value, compose.onNodeWithText(testSong.title).getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test fun retryBringsTheShapesBackAndTheyLeaveAgain() {
        var attempt = CompletableDeferred<PageContent>()
        val vm = PageViewModel(object : MusicSource by FakeMusicSource() {
            override suspend fun page(link: PageLink) = attempt.await()
        }, PageLink(SearchType.PLAYLISTS, "u", "Name", "", null))
        show(vm)
        attempt.completeExceptionally(RuntimeException("no network"))
        compose.waitForIdle()
        attempt = CompletableDeferred()
        compose.onNodeWithText("Retry").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithTag("loading_row").assertCountEquals(5)
        attempt.complete(PageContent("Name", "", "Playlist", null, listOf(testSong), emptyList()))
        compose.waitForIdle()
        compose.onAllNodesWithTag("loading_row").assertCountEquals(0)
        compose.onNodeWithText(testSong.title).assertIsDisplayed()
    }
}
