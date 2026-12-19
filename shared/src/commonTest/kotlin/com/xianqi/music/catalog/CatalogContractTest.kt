package com.xianqi.music.catalog

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogContractTest {
    private val validTrack = CatalogTrack(
        id = "track-1",
        title = "月光",
        artist = "Alice",
        assetKey = "owned/moonlight.mp3",
        licenseUrl = "https://example.org/license/cc-by-4.0",
        attribution = "Alice",
        durationMs = 12_000,
    )

    @Test
    fun acceptsValidCatalogV1() {
        val doc = CatalogDocument(version = 1, tracks = listOf(validTrack))
        assertEquals(CatalogValidator.Result.Valid, CatalogValidator.validate(doc))
    }

    @Test
    fun rejectsUnknownFieldsAndInvalidValues() {
        val invalid = CatalogDocument(
            version = 2,
            tracks = listOf(
                validTrack.copy(licenseUrl = "not-a-uri", durationMs = 0),
                validTrack,
            ),
        )
        val result = CatalogValidator.validate(
            invalid,
            rootKeys = setOf("version", "tracks", "extra"),
            trackKeysList = listOf(setOf("id", "unknown"), setOf("id")),
        )
        assertTrue(result is CatalogValidator.Result.Invalid)
        assertTrue(result.reasons.any { "unknown root keys" in it })
        assertTrue(result.reasons.any { "version must be 1" in it })
        assertTrue(result.reasons.any { "unknown keys" in it })
        assertTrue(result.reasons.any { "licenseUrl" in it })
        assertTrue(result.reasons.any { "durationMs" in it })
    }

    @Test
    fun rejectsDuplicateTrackIds() {
        val doc = CatalogDocument(version = 1, tracks = listOf(validTrack, validTrack))
        val result = CatalogValidator.validate(doc)
        assertTrue(result is CatalogValidator.Result.Invalid)
        assertTrue(result.reasons.any { "duplicates" in it })
    }
}
