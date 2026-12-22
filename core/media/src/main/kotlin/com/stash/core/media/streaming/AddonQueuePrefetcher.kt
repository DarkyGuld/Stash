package com.stash.core.media.streaming

import android.util.Log
import com.stash.core.addons.AddonDialect
import com.stash.core.addons.AddonPrefetchTrack
import com.stash.core.addons.AddonRegistry
import com.stash.core.addons.HttpAddonClient
import com.stash.core.data.db.entity.TrackEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Tells add-ons that advertise the optional `prefetch` resource which songs come next in the
 * queue. Selah uses this to start the hosted NullBeat fill for the next song while the current
 * one is still playing, without making the player wait on a cold `/stream` request.
 *
 * Best effort only: a missing or slow `prefetch` route never blocks playback or the local URL
 * look-ahead in [PrefetchOrchestrator].
 */
@Singleton
class AddonQueuePrefetcher @Inject constructor(
    private val addons: AddonRegistry,
    private val client: HttpAddonClient,
) {
    suspend fun prefetchQueue(tracks: List<TrackEntity>) {
        val upcoming = tracks.take(MAX_TRACKS).map { track ->
            AddonPrefetchTrack(
                title = track.title,
                artist = track.artist,
                album = track.album.takeIf { it.isNotBlank() },
                durationMs = track.durationMs.takeIf { it > 0 },
                isrc = track.isrc?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        if (upcoming.isEmpty()) return
        for (addon in addons.generic()) {
            if (addon.dialect == AddonDialect.MORNYE) continue
            if (addon.manifest.resources.none { it.equals("prefetch", ignoreCase = true) }) continue
            try {
                withTimeoutOrNull(TIMEOUT_MS) { client.prefetchQueue(addon, upcoming) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "queue prefetch failed for ${addon.id}: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "AddonQueuePrefetch"
        const val MAX_TRACKS = 3
        const val TIMEOUT_MS = 2_500L
    }
}
