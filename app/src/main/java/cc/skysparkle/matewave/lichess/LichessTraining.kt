package cc.skysparkle.matewave.lichess

import cc.skysparkle.matewave.data.ProfileStore

/** How puzzles are picked when signed in to Lichess. */
object LichessTraining {
    /** The rating to pick puzzles by: the Lichess puzzle rating when signed in. */
    fun puzzleRating(): Int = LichessAccount.user.value?.rating("puzzle")?.rating ?: ProfileStore.get().elo
}
