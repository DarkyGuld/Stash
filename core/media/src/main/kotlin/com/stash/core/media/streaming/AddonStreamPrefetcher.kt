package com.stash.core.media.streaming

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Warms the first ~2 MB of an add-on's direct (progressive) file into the shared [SimpleCache],
 * under the same key the player reads ([addonStreamCacheKey]). The next track then starts from
 * cached bytes instead of paying a new TLS connection and first-byte latency.
 *
 * The upstream is the guarded add-on media client ([AddonPlayback.dataSourceFactory]): warming
 * never bypasses the add-on's DNS/connection rules. DASH and HLS links are skipped here.
 */
@OptIn(UnstableApi::class)
@Singleton
class AddonStreamPrefetcher @Inject constructor(
    @StreamCache private val cache: SimpleCache,
    addonClient: com.stash.core.addons.HttpAddonClient,
) {
    private val upstream = AddonPlayback.dataSourceFactory(addonClient)

    suspend fun warm(trackId: Long, stream: StreamUrl, full: Boolean = false) {
        if (stream.isHls || stream.isDash) return
        if (!AddonPlayback.isAddonOrigin(stream.origin)) return
        if (!stream.url.startsWith("https://", ignoreCase = true) &&
            !stream.url.startsWith("http://", ignoreCase = true)
        ) {
            return
        }
        val cap = if (full) FULL_FILE_CAP_BYTES else FIRST_CHUNK_BYTES
        val key = addonStreamCacheKey(trackId, stream, stream.url)
        val before = cache.getCachedBytes(key, 0, cap)
        if (before >= cap) {
            Log.d(TAG, "addon file already cached ($before bytes, full=$full)")
            return
        }
        val dataSpec = DataSpec.Builder()
            .setUri(stream.url)
            .setPosition(0)
            .setLength(cap)
            .build()
        val cacheSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(cache))
            .setCacheKeyFactory(AddonStreamCacheKeyFactory(trackId, stream))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        val writer = CacheWriter(cacheSource, dataSpec, ByteArray(BUFFER_BYTES), null)
        try {
            withContext(Dispatchers.IO) { runInterruptible { writer.cache() } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A failed warm is not a playback error; the player fetches normally.
            Log.d(TAG, "first-chunk warm stopped: ${e::class.java.simpleName}")
        } finally {
            writer.cancel()
            cacheSource.close()
        }
        val cached = cache.getCachedBytes(key, 0, cap)
        Log.d(TAG, "addon first chunk $cached bytes warmed (${if (cached >= cap) "hit" else "partial"})")
    }

    private companion object {
        const val TAG = "AddonStreamPrefetcher"
        const val FIRST_CHUNK_BYTES = 2L * 1024 * 1024
        const val FULL_FILE_CAP_BYTES = 60L * 1024 * 1024
        const val BUFFER_BYTES = 64 * 1024
    }
}
