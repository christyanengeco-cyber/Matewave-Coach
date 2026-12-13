package cc.skysparkle.matewave.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.ReviewAnalyzer
import cc.skysparkle.matewave.analysis.ReviewSource
import cc.skysparkle.matewave.openings.OpeningBook
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Runs the review of one game at a time: the one just played, or one from the game history. */
class ReviewViewModel(app: Application) : AndroidViewModel(app) {
    private val _review = MutableStateFlow<GameReview?>(null)
    val review: StateFlow<GameReview?> = _review

    private var job: Job? = null
    private var currentKey: String? = null

    /** Starts the review of [source]; the same game asked for again keeps its progress. */
    fun open(source: ReviewSource) {
        if (source.key.isNotEmpty() && source.key == currentKey && _review.value != null) return
        job?.cancel()
        currentKey = source.key
        _review.value = null
        val analyzer = ReviewAnalyzer(source) { OpeningBook.bookDepth(it) }
        val context = getApplication<Application>()
        job = viewModelScope.launch {
            // Positions Lichess has already analysed deeply come from its cloud, when online.
            // The cloud mostly knows openings: after two misses in a row the rest is left to
            // Stockfish, so a long game does not send dozens of requests to Lichess.
            var misses = 0
            val cloud: suspend (cc.skysparkle.matewave.engine.Board) -> cc.skysparkle.matewave.analysis.PositionScore? = { board ->
                if (misses >= 2) {
                    null
                } else {
                    cc.skysparkle.matewave.lichess.LichessCloud.score(context, board).also { if (it == null) misses++ else misses = 0 }
                }
            }
            analyzer.run(cloud) { _review.value = it }
        }
    }
}
