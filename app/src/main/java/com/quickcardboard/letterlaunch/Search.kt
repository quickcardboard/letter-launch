package com.quickcardboard.letterlaunch

import java.text.Normalizer
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * An app as the search sees it. [uses] is how often it is opened, in any consistent unit. [names] are
 * what it can be found by; none means only by a gesture assigned to it.
 */
class SearchApp(
    val label: String,
    val component: String,
    val uses: Float = 0f,
    names: List<String> = listOf(label),
) {
    /** What can be drawn to find it: the name from each word onwards, letters only. */
    val starts: List<String> = names.flatMap { name ->
        Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").uppercase()
            .split(Regex("[^A-Z]+")).filter { it.isNotEmpty() }
            .let { words -> words.indices.map { words.drop(it).joinToString("") } }
    }.distinct()
}

/**
 * Finds apps from ink. Rather than deciding on letters first, every way of cutting the ink into
 * letters is scored against the names of the installed apps.
 *
 * One stroke is read as letters joined together without lifting, using [joined]. Several strokes are
 * read as separate letters of one or more strokes each, using [lifted].
 */
class Search(private val lifted: Recognizer, private val joined: Recognizer) {
    private val cache = HashMap<Pair<Int, Int>, Map<String, Float>>()

    /** Forget the previous drawing. */
    fun reset() = cache.clear()

    /**
     * Best app first. [assigned] maps [Keys] to app components. While a stroke is still being drawn,
     * pass [unfinished] so that its readings aren't remembered.
     */
    fun find(
        strokes: List<Stroke>,
        apps: List<SearchApp>,
        assigned: Map<String, String> = emptyMap(),
        unfinished: Boolean = false,
    ): List<SearchApp> {
        if (strokes.isEmpty()) return emptyList()
        val single = strokes.singleOrNull()
        val pieces = if (single != null) cutUp(single, unfinished) else group(strokes, unfinished)
        val whole = (if (single != null) joined else lifted).match(strokes).associate { it.key to it.score }
        val swipe = Recognizer.swipe(strokes)
        val mostUsed = apps.maxOfOrNull { it.uses } ?: 0f
        val hits = ArrayList<Hit>()
        for (app in apps) {
            var best = app.starts.minOfOrNull { spell(it, pieces, if (single != null) JOINED_LETTER else PER_LETTER, if (single != null) SEVERAL else 0f) } ?: NO_MATCH
            var uses = app.uses
            val learned = whole[Keys.app(app.component)]
            if (learned != null && learned < LEARNED_LIMIT && learned - LEARNED < best) {
                best = learned - LEARNED
                // The user has said what this drawing means, so habits don't outvote it.
                uses = mostUsed
            }
            for ((key, component) in assigned) {
                if (component != app.component) continue
                val cost = if (key == swipe) SWIPE_COST + PER_LETTER
                    else (whole[key] ?: continue) + PER_LETTER * if (Keys.isCustom(key)) strokes.size else 1
                if (cost <= best) { best = cost; uses = ASSIGNED_USES }
            }
            if (best < NO_MATCH) hits += Hit(app, best, best * CERTAINTY - ln(1 + uses))
        }
        val closest = hits.minOfOrNull { it.cost } ?: return emptyList()
        return hits.filter { it.cost < closest + SPREAD }
            .sortedWith(compareBy<Hit> { it.rank }.thenBy { it.app.label.lowercase() })
            .map { it.app }
    }

    /**
     * What to remember when the user picks [component] for a drawing, given the possible extents of
     * its ink, most likely first. Null if the drawing was read well enough, and the app only ranked too low
     * among others with the same letter. [shown] is the app that came first instead.
     */
    fun lesson(guesses: List<List<Stroke>>, component: String, apps: List<SearchApp>, shown: String? = null): List<Stroke>? {
        val app = apps.find { it.component == component }
        fun costs(drawing: List<Stroke>): (SearchApp) -> Float {
            val pieces = drawing.singleOrNull()?.let { cutUp(it, false) } ?: group(drawing, false)
            val letter = if (drawing.size == 1) JOINED_LETTER else PER_LETTER
            val several = if (drawing.size == 1) SEVERAL else 0f
            return { a -> a.starts.minOfOrNull { spell(it, pieces, letter, several) } ?: NO_MATCH }
        }
        // The app's own name is the best clue to where its last letter ended.
        val (drawing, cost) = guesses.filter { it.isNotEmpty() }.map { it to costs(it) }
            .minByOrNull { (_, cost) -> app?.let(cost) ?: NO_MATCH } ?: return null
        val own = app?.let(cost) ?: NO_MATCH
        val initials = app?.starts.orEmpty().map { it.first() }
        // Read as another letter, or read right but outvoted by habit: either way this is worth knowing.
        val first = apps.find { it.component == shown }
        if (first != null && first != app && first.starts.none { it.first() in initials }) return drawing
        // Well read means no other letter fits better. Names with the same initial get some slack, as a
        // plain C can look a little like the start of a longer word.
        val wellRead = own < NO_MATCH && apps.all { a ->
            own <= cost(a) + if (a.starts.any { it.first() in initials }) SAME_INITIAL else 0f
        }
        return drawing.takeUnless { wellRead }
    }

    private class Hit(val app: SearchApp, val cost: Float, val rank: Float)

    /** Part of the ink, from one cut to a later one, and what each letter would cost there. */
    private class Piece(val to: Int, val scores: Map<String, Float>)

    /** Ink with [end] + 1 places it could be cut, numbered from 0. */
    private class Pieces(
        val end: Int,
        val letters: List<List<Piece>>,
        /** Cost of ink from one cut to another being only the move to the next letter. */
        val moves: List<List<Pair<Int, Float>>>,
    )

    private fun group(strokes: List<Stroke>, unfinished: Boolean): Pieces {
        val n = strokes.size
        val letters = List(n) { from ->
            (from + 1..min(n, from + MAX_STROKES)).map { to ->
                val ink = strokes.subList(from, to)
                Piece(to, if (unfinished && to == n) read(ink, lifted) else cache.getOrPut(from to to) { read(ink, lifted) })
            }
        }
        return Pieces(n, letters, List(n + 1) { emptyList() })
    }

    /** Cuts one stroke at its bends: letters, and the moves between them, start and end there. */
    private fun cutUp(s: Stroke, unfinished: Boolean): Pieces {
        val cuts = bends(s)
        val height = extent(s, 0, s.size / 2 - 1)
        val end = cuts.size - 1
        val letters = List(end) { from ->
            (from + 1..min(end, from + MAX_BENDS)).mapNotNull { to ->
                val size = extent(s, cuts[from], cuts[to])
                if (size < SMALLEST * height) return@mapNotNull null
                val direct = hypot(s[2 * cuts[to]] - s[2 * cuts[from]], s[2 * cuts[to] + 1] - s[2 * cuts[from] + 1])
                val straight = direct > 0.97f * length(s, cuts[from], cuts[to])
                val scores = cache.getOrPut(-1 - cuts[from] to cuts[to]) {
                    read(listOf(s.copyOfRange(2 * cuts[from], 2 * cuts[to] + 2)), joined)
                }
                Piece(to, if (straight) scores.mapValues { it.value + STRAIGHT } else scores)
            }
        }
        val moves = List(end + 1) { from ->
            (from + 1..min(end, from + 3)).mapNotNull { to ->
                val a = cuts[from]; val b = cuts[to]
                val direct = hypot(s[2 * b] - s[2 * a], s[2 * b + 1] - s[2 * a + 1])
                val bent = 1 - direct / max(1e-3f, length(s, a, b))
                val last = if (to == end && !unfinished) MOVE_LAST else 0f
                if (bent > 0.2f) null else to to MOVE + MOVE_BENT * bent + last
            }
        }
        return Pieces(end, letters, moves)
    }

    private fun length(s: Stroke, a: Int, b: Int): Float {
        var sum = 0f
        for (i in a until b) sum += hypot(s[2 * i + 2] - s[2 * i], s[2 * i + 3] - s[2 * i + 1])
        return sum
    }

    private fun extent(s: Stroke, a: Int, b: Int): Float {
        var x0 = s[2 * a]; var x1 = x0; var y0 = s[2 * a + 1]; var y1 = y0
        for (i in a..b) {
            x0 = min(x0, s[2 * i]); x1 = max(x1, s[2 * i])
            y0 = min(y0, s[2 * i + 1]); y1 = max(y1, s[2 * i + 1])
        }
        return max(min(x1 - x0, 1.5f * (y1 - y0)), y1 - y0)
    }

    /** Point indexes where the stroke turns away from a straight line, including both ends. */
    private fun bends(s: Stroke): List<Int> {
        val last = s.size / 2 - 1
        val tolerance = BEND * max(extent(s, 0, last), 1e-3f)
        val keep = sortedSetOf(0, last)
        val todo = ArrayDeque(listOf(0 to last))
        while (todo.isNotEmpty()) {
            val (a, b) = todo.removeLast()
            var worst = tolerance; var at = -1
            val dx = s[2 * b] - s[2 * a]; val dy = s[2 * b + 1] - s[2 * a + 1]
            val span = dx * dx + dy * dy
            for (i in a + 1 until b) {
                val px = s[2 * i] - s[2 * a]; val py = s[2 * i + 1] - s[2 * a + 1]
                val t = if (span > 0) ((px * dx + py * dy) / span).coerceIn(0f, 1f) else 0f
                val off = hypot(px - t * dx, py - t * dy)
                if (off > worst) { worst = off; at = i }
            }
            if (at >= 0) { keep += at; todo += a to at; todo += at to b }
        }
        return keep.toList()
    }

    private fun read(strokes: List<Stroke>, recognizer: Recognizer): Map<String, Float> {
        // A lone line is a crossbar or a move, unless it goes down like an I.
        val swipe = Recognizer.swipe(strokes)
        if (swipe != null && swipe != Keys.SWIPE_DOWN) return emptyMap()
        return recognizer.match(strokes).associate { it.key to it.score }
    }

    /** Cheapest way to read all the ink as the first few letters of [name]. */
    private fun spell(name: String, ink: Pieces, perLetter: Float, several: Float): Float {
        val n = ink.end
        var reached = FloatArray(n + 1) { if (it == 0) 0f else NO_MATCH }
        var best = NO_MATCH
        var length = 0
        for (char in name.take(n)) {
            val key = Keys.letter(char)
            val next = FloatArray(n + 1) { NO_MATCH }
            var any = false
            for (from in 0 until n) {
                if (reached[from] >= NO_MATCH) continue
                for (piece in ink.letters[from]) {
                    val cost = reached[from] + perLetter + (piece.scores[key] ?: continue)
                    if (cost < next[piece.to]) { next[piece.to] = cost; any = true }
                }
            }
            if (!any) break
            // Backwards, so that one move can't follow another.
            for (from in n - 1 downTo 1) if (next[from] < NO_MATCH)
                for ((to, cost) in ink.moves[from]) next[to] = min(next[to], next[from] + cost)
            best = min(best, next[n] + if (length++ > 0) several else 0f)
            reached = next
        }
        return best
    }

    companion object {
        /** How many templates the reading of joined letters looks at closely. */
        const val JOINED_SHORTLIST = 48

        private const val NO_MATCH = 1e6f
        private const val MAX_STROKES = 4
        private const val SWIPE_COST = 0.02f
        /** An app the user assigned beats anything found by name, unless the ink clearly disagrees. */
        private const val ASSIGNED_USES = 5000f
        /** Matches this much worse than the closest are not shown. */
        private const val SPREAD = 0.12f
        /** Credit per letter, since reading strokes as more letters otherwise adds up to a worse score. */
        private const val PER_LETTER = -0.15f
        /** How strongly neat ink outweighs a habit of opening some other app. */
        private const val CERTAINTY = 90f

        /** Credit for matching a learned drawing: a bit more than one letter gets. */
        private const val LEARNED = 0.13f
        /** Learned drawings only count when this close. */
        private const val LEARNED_LIMIT = 0.16f
        private const val SAME_INITIAL = 0.02f

        // Reading one stroke as joined letters.
        /** Most bends one letter can have. */
        private const val MAX_BENDS = 14
        /** How far, relative to the drawing's height, ink strays from a line before it counts as a bend. */
        private const val BEND = 0.04f
        /** Anything smaller than this share of the drawing isn't a letter. */
        private const val SMALLEST = 0.25f
        /** Any line fits I and L perfectly, so such matches mean less. */
        private const val STRAIGHT = 0.05f
        private const val MOVE = -0.03f
        private const val MOVE_BENT = 0.2f
        /** A finished drawing rarely ends with a move to a letter that never came. */
        private const val MOVE_LAST = 0.16f
        private const val JOINED_LETTER = -0.09f
        /** Prefers one letter over several that happen to look the same, such as d over c and l. */
        private const val SEVERAL = 0.03f
    }
}
