package cc.skysparkle.matewave

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The three puzzle paths: 100 levels each, every level a bundled puzzle, getting harder. */
class PuzzlePathsTest {
    private val paths = JSONObject(File("src/main/assets/puzzle_paths.json").readText())
    private val ratings: Map<Int, Int> = JSONArray(File("src/main/assets/puzzles.json").readText()).let { all ->
        (0 until all.length()).associate { i -> all.getJSONObject(i).let { it.getInt("id") to it.getInt("rating") } }
    }

    @Test
    fun everyPathHasHundredDistinctExistingLevels() {
        for (key in listOf("easy", "medium", "hard")) {
            val ids = paths.getJSONArray(key)
            assertEquals(key, 100, ids.length())
            val seen = HashSet<Int>()
            var last = 0
            for (i in 0 until ids.length()) {
                val id = ids.getInt(i)
                assertTrue("$key level ${i + 1}: puzzle $id is missing", id in ratings)
                assertTrue("$key: puzzle $id twice", seen.add(id))
                val rating = ratings.getValue(id)
                assertTrue("$key level ${i + 1} is easier than the one before", rating >= last)
                last = rating
            }
        }
    }
}
