package com.fmswitch.fm1kit.wl82

/** Which non-favorited backup ids to delete when enforcing a keep limit (favorites are never returned). */
object FlashImageBackupRetention {
    fun idsToPrune(
        entries: List<RetentionEntry>,
        maxNonFavorite: Int,
    ): List<String> {
        if (maxNonFavorite <= 0) return emptyList()
        val nonFavorite = entries
            .filterNot { it.favorite }
            .sortedByDescending { it.createdAt }
        return nonFavorite.drop(maxNonFavorite).map { it.id }
    }
}

data class RetentionEntry(val id: String, val createdAt: Long, val favorite: Boolean)