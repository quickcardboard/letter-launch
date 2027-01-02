package com.quickcardboard.letterlaunch

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun templates(name: String) = Recognizer.readLetters(File("src/main/res/raw/$name").inputStream())
    private val lifted = Recognizer(templates("letters.bin"))
    private val joined = Recognizer(templates("joined.bin"), Search.JOINED_SHORTLIST)
    private val search = Search(lifted, joined)
    private val names = """Amazon,Android Auto,Authenticator,Bitwarden,Calculator,Calendar,Camera,Chrome,Clock,
        Contacts,Discord,Drive,Duolingo,eBay,Facebook,Files,Find Hub,Firefox,Gemini,Gmail,Google,Google TV,Home,
        Instagram,Kindle,Lens,LinkedIn,Maps,Meet,Messages,Messenger,My Pixel,Netflix,News,Notion,Outlook,PayPal,
        Phone,Photos,Pinterest,Play Store,Podcasts,Recorder,Reddit,Safety,Settings,Shazam,Signal,Slack,Snapchat,
        Spotify,Steam,Strava,Teams,Telegram,Threads,TikTok,Translate,Twitch,Uber,Venmo,Wallet,Waze,Weather,
        WhatsApp,X,YouTube,YT Music,Zoom""".split(",").map { it.trim() }
    private val apps = names.map { SearchApp(it, it) }

    /** Writer -> character -> strokes. The file lists each writer's characters in the same order. */
    private val writers by lazy { read("/handwriting.tsv") }

    private fun read(file: String): List<Map<Char, List<Stroke>>> {
        val seen = HashMap<Char, Int>()
        val out = List(20) { HashMap<Char, List<Stroke>>() }
        javaClass.getResourceAsStream(file)!!.bufferedReader().forEachLine { row ->
            val (char, ink) = row.split("\t")
            val c = char.single()
            val w = seen.merge(c, 1, Int::plus)!! - 1
            out[w][c] = ink.split(";").map { s -> s.split(" ").map(String::toFloat).toFloatArray() }
        }
        return out
    }

    /** [step] is how far each letter moves along: 0 writes them all on the same spot. */
    private fun write(writer: Map<Char, List<Stroke>>, text: String, step: Float) = text.mapIndexed { i, c ->
        writer.getValue(c).map { s -> FloatArray(s.size) { k -> s[k] + if (k % 2 == 0) i * step else 0f } }
    }

    private fun find(ink: List<Stroke>, from: List<SearchApp> = apps, assigned: Map<String, String> = emptyMap()): List<String> {
        search.reset()
        return search.find(ink, from, assigned).map { it.label }
    }

    /** The same ink drawn without lifting: dots left out, and a line wherever the pen moved. */
    private fun withoutLifting(letters: List<List<Stroke>>): List<Stroke> = listOf(letters.flatMap { strokes ->
        fun size(s: Stroke) = (0..1).maxOf { axis ->
            val v = s.filterIndexed { i, _ -> i % 2 == axis }
            v.max() - v.min()
        }
        val height = size(strokes.reduce { a, b -> a + b })
        strokes.filter { size(it) > 0.12f * height }.ifEmpty { strokes }
    }.reduce { a, b -> a + b })

    /** Share of tries where the first result fits what was written, and where the app is in the top five. */
    private fun accuracy(length: Int, tries: Int, step: Float, lift: Boolean): Pair<Float, Float> {
        val outcomes = (0 until tries).toList().parallelStream().map { t ->
            val random = Random(1000 * length + t)
            val app = apps.filter { it.starts.first().length >= length }.random(random)
            val prefix = app.starts.first().take(length)
            val ink = write(writers.random(random), if (random.nextBoolean()) prefix.lowercase() else prefix, step)
                .let { if (lift) it.flatten() else withoutLifting(it) }
            val found = Search(lifted, joined).find(ink, apps)
            // Several apps can share a prefix; without usage data any of them is a correct first result.
            (found.firstOrNull()?.starts?.any { it.startsWith(prefix) } == true) to (app in found.take(5))
        }.toList()
        return outcomes.count { it.first }.toFloat() / tries to outcomes.count { it.second }.toFloat() / tries
    }

    @Test fun `names can be found from any word, without accents or digits`() {
        assertEquals(listOf("GOOGLEPLAYSTORE", "PLAYSTORE", "STORE"), SearchApp("Google Play Store", "").starts)
        assertEquals(listOf("POKEMON"), SearchApp("Pokémon", "").starts)
        assertEquals(listOf("PASSWORD"), SearchApp("1Password", "").starts)
    }

    private fun check(lift: Boolean, bars: List<Float>) {
        for ((i, case) in listOf(1 to 0f, 2 to 0f, 3 to 0f, 2 to 900f, 3 to 900f).withIndex()) {
            val (length, step) = case
            val (first, shown) = accuracy(length, 500, step, lift)
            println("ACCURACY lift $lift, $length letters, step $step: first $first, app listed $shown")
            assertTrue("$length letters, step $step: first $first", first >= bars[i])
        }
    }

    // Unseen handwriting, one to three letters on top of each other and then side by side.
    @Test fun `finds apps from separate strokes`() = check(lift = true, listOf(0.84f, 0.87f, 0.9f, 0.87f, 0.9f))
    @Test fun `finds apps from one stroke`() = check(lift = false, listOf(0.78f, 0.78f, 0.87f, 0.75f, 0.78f))

    // Neat, unambiguous ink for the ranking tests.
    private fun line(vararg xy: Int) = FloatArray(xy.size) { xy[it].toFloat() }
    private val l = line(0, 0, 0, 100, 60, 100)
    private val z = line(0, 0, 80, 0, 0, 100, 80, 100)

    @Test fun `the most used app comes first`() {
        val lens = SearchApp("Lens", "lens", 3f); val linked = SearchApp("LinkedIn", "in", 40f); val zoom = SearchApp("Zoom", "z", 900f)
        assertEquals(listOf("LinkedIn", "Lens"), find(listOf(l), listOf(lens, linked, zoom)))
    }

    @Test fun `an assigned app wins its letter but not longer words`() {
        val lens = SearchApp("Lens", "lens", 50f); val zoom = SearchApp("Zoom", "z"); val lz = SearchApp("LZ Tool", "lz")
        val assigned = mapOf(Keys.letter('L') to "z")
        assertEquals("Zoom", find(listOf(l), listOf(lens, zoom, lz), assigned).first())
        assertEquals("LZ Tool", find(listOf(l, z), listOf(lens, zoom, lz), assigned).first())
    }

    @Test fun `assigned swipes and custom gestures open their app`() {
        val apps = listOf(SearchApp("Lens", "lens", 50f), SearchApp("Zoom", "z"))
        assertEquals("Zoom", find(listOf(line(0, 0, 100, 3)), apps, mapOf(Keys.SWIPE_RIGHT to "z")).first())
        assertEquals("Zoom", find(listOf(line(0, 0, 3, 100)), apps, mapOf(Keys.SWIPE_DOWN to "z")).first())
        assertEquals(emptyList<String>(), find(listOf(line(0, 0, 100, 3)), apps))
        val key = Keys.custom("cross")
        val cross = listOf(line(0, 0, 100, 100, 100, 0, 0, 100, 0, 0), line(50, -20, 50, 120))
        val custom = Search(Recognizer(templates("letters.bin") + Template(key, Recognizer.normalize(cross)!!, 2, true)), joined)
        assertEquals("Zoom", custom.find(cross, apps, mapOf(key to "z")).first().label)
    }

    @Test fun `an unfinished stroke is not remembered`() {
        search.reset()
        search.find(listOf(line(0, 0, 0, 50)), apps, unfinished = true)
        val live = search.find(listOf(z), apps).map { it.label }
        assertEquals(find(listOf(z)), live)
        assertEquals("Zoom", live.first())
    }

    @Test fun `habit doesn't outvote a clear letter`() {
        val mine = apps.map { SearchApp(it.label, it.component, when (it.label) { "Reddit" -> 80f; "Phone" -> 1f; else -> 0f }) }
        var right = 0; var taught = 0; var then = 0
        val again = read("/handwriting2.tsv")
        for (w in writers.indices) for (c in "Pp") {
            val ink = withoutLifting(write(writers[w], c.toString(), 0f))
            val first = Search(lifted, joined).find(ink, mine).first().component
            if (first == "Phone") { right++; continue }
            val lesson = Search(lifted, joined).lesson(listOf(ink), "Phone", mine, first) ?: continue
            taught++
            val wiser = Recognizer(templates("joined.bin") + Template(Keys.app("Phone"), Recognizer.normalize(lesson)!!), Search.JOINED_SHORTLIST)
            if (Search(lifted, wiser).find(withoutLifting(write(again[w], c.toString(), 0f)), mine).first().component == "Phone") then++
        }
        println("HABIT P opens Phone $right/40; $taught corrected, then right $then")
        assertTrue("$right", right >= 34)
        assertEquals("every correction teaches", 40 - right, taught)
    }

    @Test fun `a letter that was read right is taught when habit put another first`() {
        val lens = SearchApp("Lens", "lens"); val lyft = SearchApp("Lyft", "lyft"); val zoom = SearchApp("Zoom", "z", 1e6f)
        val all = listOf(lens, lyft, zoom)
        assertEquals(null, search.lesson(listOf(listOf(l)), "lyft", all, "lens"))
        assertTrue(search.lesson(listOf(listOf(l)), "lyft", all, "z") != null)
    }

    @Test fun `correcting misread handwriting helps the next time`() {
        val plain = templates("joined.bin")
        val again = read("/handwriting2.tsv")
        var taught = 0; var before = 0; var after = 0; var others = 0; var othersBefore = 0; var othersAfter = 0
        val letters = ('A'..'Z').filter { c -> apps.any { it.starts.first()[0] == c } }
        fun drawn(from: List<Map<Char, List<Stroke>>>, w: Int, c: Char) = withoutLifting(write(from[w], c.toString(), 0f))
        fun right(app: SearchApp?, c: Char) = app?.starts?.any { it[0] == c.uppercaseChar() } == true
        for (w in writers.indices) for (char in letters + letters.map { it.lowercaseChar() }) {
            val ink = drawn(writers, w, char)
            if (right(Search(lifted, joined).find(ink, apps).firstOrNull(), char)) continue
            val wanted = apps.first { it.starts.first()[0] == char.uppercaseChar() }
            val lesson = Search(lifted, joined).lesson(listOf(ink), wanted.component, apps) ?: continue
            taught++
            val learned = Template(Keys.app(wanted.component), Recognizer.normalize(lesson)!!)
            val wiser = Recognizer(plain + learned, Search.JOINED_SHORTLIST)
            // The same letter, written by the same person another time.
            val next = drawn(again, w, char)
            if (right(Search(lifted, joined).find(next, apps).firstOrNull(), char)) before++
            if (Search(lifted, wiser).find(next, apps).firstOrNull() == wanted) after++
            // Their other letters.
            for (c in letters.filter { it != char.uppercaseChar() }.shuffled(Random(taught)).take(4)) {
                val other = drawn(again, w, c)
                others++
                if (right(Search(lifted, joined).find(other, apps).firstOrNull(), c)) othersBefore++
                if (right(Search(lifted, wiser).find(other, apps).firstOrNull(), c)) othersAfter++
            }
        }
        println("LEARNING $taught lessons: next time right $before -> $after; other letters $othersBefore -> $othersAfter of $others")
        assertTrue("$before -> $after of $taught", after > before + taught / 5)
        assertTrue("other letters $othersBefore -> $othersAfter of $others", othersAfter > othersBefore - others / 50)
    }
}
