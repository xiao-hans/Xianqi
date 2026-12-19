package com.xianqi.music.catalog

enum class SourceAvailability {
    FullPlay,
    PreviewOnly,
    RequiresLicense,
    Unavailable,
}

data class CatalogTrack(
    val id: String,
    val title: String,
    val artist: String,
    val assetKey: String,
    val licenseUrl: String,
    val attribution: String? = null,
    val durationMs: Long? = null,
    val availability: SourceAvailability = SourceAvailability.Unavailable,
)

data class CatalogDocument(
    val version: Int,
    val tracks: List<CatalogTrack>,
)

object CatalogValidator {
    private val allowedRootKeys = setOf("version", "tracks")
    private val allowedTrackKeys = setOf("id", "title", "artist", "assetKey", "licenseUrl", "attribution", "durationMs")
    private val uriPattern = Regex("^[A-Za-z][A-Za-z0-9+.-]*:[^\\s]+$")

    sealed interface Result {
        data object Valid : Result
        data class Invalid(val reasons: List<String>) : Result
    }

    fun validate(
        document: CatalogDocument,
        rootKeys: Set<String> = allowedRootKeys,
        trackKeysList: List<Set<String>> = emptyList(),
    ): Result {
        val errors = mutableListOf<String>()
        val unknownRoot = rootKeys - allowedRootKeys
        if (unknownRoot.isNotEmpty()) {
            errors += "unknown root keys: ${unknownRoot.sorted().joinToString()}"
        }
        if (document.version != 1) {
            errors += "version must be 1"
        }
        val seenIds = mutableSetOf<String>()
        document.tracks.forEachIndexed { index, track ->
            val keys = trackKeysList.getOrNull(index)
            if (keys != null) {
                val unknownTrackKeys = keys - allowedTrackKeys
                if (unknownTrackKeys.isNotEmpty()) {
                    errors += "tracks[$index] has unknown keys: ${unknownTrackKeys.sorted().joinToString()}"
                }
            }
            if (track.id.isBlank()) errors += "tracks[$index].id must not be blank"
            if (track.id.isNotBlank() && !seenIds.add(track.id)) {
                errors += "tracks[$index].id duplicates '${track.id}'"
            }
            if (track.title.isBlank()) errors += "tracks[$index].title must not be blank"
            if (track.artist.isBlank()) errors += "tracks[$index].artist must not be blank"
            if (track.assetKey.isBlank()) errors += "tracks[$index].assetKey must not be blank"
            if (!uriPattern.matches(track.licenseUrl.trim())) {
                errors += "tracks[$index].licenseUrl must be a valid URI"
            }
            val duration = track.durationMs
            if (duration != null && duration <= 0L) {
                errors += "tracks[$index].durationMs must be positive"
            }
        }
        return if (errors.isEmpty()) Result.Valid else Result.Invalid(errors)
    }
}
