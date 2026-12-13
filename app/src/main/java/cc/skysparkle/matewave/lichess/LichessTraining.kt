package cc.skysparkle.matewave.lichess

import android.content.Context
import cc.skysparkle.matewave.data.ProfileStore
import cc.skysparkle.matewave.puzzles.Puzzle

/**
 * Puzzles fetched from Lichess for one theme (a weak one from the dashboard, or the daily
 * puzzle), played one after the other; results count on Lichess.
 */
object LichessTraining {
    private val queue = ArrayDeque<Puzzle>()
    private val ids = HashSet<Int>()

    /** Fetches a batch of puzzles of [theme] ("mix" for any) and returns the first. */
    suspend fun start(context: Context, theme: String): Puzzle? {
        val batch = LichessClient.puzzleBatch(context, theme, 15).map { LichessPuzzleSync.toPuzzle(it) }
        synchronized(this) {
            queue.clear(); ids.clear()
            queue.addAll(batch)
            batch.forEach { ids.add(it.id) }
            return queue.removeFirstOrNull()
        }
    }

    /** The next queued puzzle after [current], if [current] came from the queue. */
    fun next(current: Puzzle?): Puzzle? = synchronized(this) {
        if (current == null || current.id !in ids) null else queue.removeFirstOrNull()
    }

    /** The rating to pick puzzles by: the Lichess puzzle rating when signed in. */
    fun puzzleRating(): Int = LichessAccount.user.value?.rating("puzzle")?.rating ?: ProfileStore.get().elo
}
