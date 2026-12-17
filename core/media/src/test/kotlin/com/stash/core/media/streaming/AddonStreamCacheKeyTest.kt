package com.stash.core.media.streaming

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The add-on cache key must survive signed URL rotation while separating tracks/qualities. */
class AddonStreamCacheKeyTest {
    private fun stream(
        url: String = "https://cdn.example.test/music/track.flac?token=one&exp=1",
        origin: String = "addon:nullbeat-cache",
        bitrateKbps: Int? = null,
    ) = StreamUrl(
        url = url,
        expiresAtMs = System.currentTimeMillis() + 600_000L,
        codec = "flac",
        bitsPerSample = 16,
        sampleRateHz = 44100,
        bitrateKbps = bitrateKbps,
        origin = origin,
    )

    @Test
    fun signedQueryDoesNotChangeCacheKey() {
        val first = stream()
        val rotated = stream(url = "https://cdn.example.test/music/track.flac?token=two&exp=2")
        assertThat(addonStreamCacheKey(7L, first, first.url))
            .isEqualTo(addonStreamCacheKey(7L, rotated, rotated.url))
    }

    @Test
    fun trackOriginAndQualitySeparateCacheEntries() {
        val base = stream()
        val baseKey = addonStreamCacheKey(7L, base, base.url)
        assertThat(addonStreamCacheKey(8L, base, base.url)).isNotEqualTo(baseKey)
        assertThat(addonStreamCacheKey(7L, stream(origin = "addon:other"), base.url)).isNotEqualTo(baseKey)
        assertThat(addonStreamCacheKey(7L, stream(bitrateKbps = 320), base.url)).isNotEqualTo(baseKey)
    }
}
