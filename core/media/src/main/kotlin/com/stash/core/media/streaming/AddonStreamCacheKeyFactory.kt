package com.stash.core.media.streaming

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheKeyFactory

/**
 * Stable cache key for an add-on's progressive file: the signed query changes every time the
 * add-on signs a URL, so it must not fragment the cache. The player and the first-chunk
 * prefetcher build the same key.
 */
@OptIn(UnstableApi::class)
internal class AddonStreamCacheKeyFactory(
    private val trackId: Long?,
    private val stream: StreamUrl,
) : CacheKeyFactory {
    override fun buildCacheKey(dataSpec: DataSpec): String =
        addonStreamCacheKey(trackId, stream, dataSpec.uri.toString())
}

@OptIn(UnstableApi::class)
internal fun addonStreamCacheKey(trackId: Long?, stream: StreamUrl, url: String): String {
    val path = url.substringBefore('?').substringBefore('#')
    val quality = listOfNotNull(
        stream.codec,
        stream.bitsPerSample?.toString(),
        stream.sampleRateHz?.toString(),
        stream.bitrateKbps?.toString(),
    ).joinToString("/")
    return "addon|${trackId ?: 0}|${stream.origin.orEmpty()}|$quality|$path"
}
