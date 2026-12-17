package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wrapped's card plan (#573): which cards a year deals, and what each one says.
 *
 * The web's story (`app/static/wrapped.js`) is the reference, and the server's own tests pin it —
 * `test_every_card_is_dealt_for_a_full_year`, `test_a_thin_year_skips_the_cards_it_cannot_fill`.
 * The same cases are here against [wrappedCards], so a phone and a browser cannot drift apart about
 * one account's year. The sentences below were checked against the web story run in Node over the
 * same payload; only the opening card's instruction differs, because a phone has no arrow key.
 */
class WrappedTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build().adapter(WrappedRecap::class.java)

    private fun recap(json: String): WrappedRecap = requireNotNull(adapter.fromJson(json))

    private val full by lazy { recap(WrappedPayloads.Full) }
    private val fixture by lazy { recap(WrappedPayloads.WebFixture) }

    @Test
    fun `the server's own recap decodes whole`() {
        assertEquals(2026, full.year)
        assertEquals(listOf(2026), full.years)
        assertEquals("Europe/Copenhagen", full.timezone)
        assertTrue(full.partial)
        assertEquals("17 December", full.throughLabel)
        assertTrue(full.hasData)
        assertEquals(WrappedMarked(chapters = 5, seconds = 4500.0, timeLabel = "1h 15m"), full.marked)
        assertEquals(32_000L, full.totals.words)
        assertEquals("5.3", full.totals.hoursLabel)
        assertEquals(19, full.totals.listeningDays)
        assertEquals("0.25×", full.hoursComparison?.value)
        assertEquals(listOf(1, 2, 3), full.topFictions.map { it.id })
        assertEquals(12, full.months.size)
        assertEquals(3, full.topMonth?.month)
        // Whole seconds on the wire, read as doubles.
        assertEquals(24, full.hours.size)
        assertEquals(9000.0, full.hours[22], 0.0)
        assertEquals(22, full.persona?.peakHour)
        assertEquals("Sunday 5 July", full.biggestDay?.dateLabel)
        assertEquals(WrappedStreak(10, "2026-03-02", "2026-03-11", "Monday 2 March", "Wednesday 11 March"), full.longestStreak)
        assertEquals(1, full.binge?.fictionId)
        assertEquals("Super Supportive 1", full.firstListen?.chapterTitle)
    }

    @Test
    fun `an empty year has the same keys, deals no cards, and offers the years that have some`() {
        val empty = recap(WrappedPayloads.Empty)

        assertFalse(empty.hasData)
        assertEquals(12, empty.months.size)
        assertEquals(24, empty.hours.size)
        assertNull(empty.persona)
        assertNull(empty.longestStreak.startLabel)
        assertTrue(wrappedCards(empty, "reader").isEmpty())
        assertEquals("Nothing heard in 2024. Pick another year above.", wrappedEmptyMessage(empty))
        // The year asked for is offered too, so the picker can show where you are.
        assertEquals(listOf(2026, 2024), wrappedYearChoices(empty))
    }

    @Test
    fun `an account that has heard nothing at all is told how the year starts`() {
        val nothing = recap(WrappedPayloads.Empty).copy(years = emptyList(), year = 2026)

        assertEquals("Nothing to wrap yet. Play a chapter and your year starts filling in.", wrappedEmptyMessage(nothing))
        assertEquals(listOf(2026), wrappedYearChoices(nothing))
    }

    @Test
    fun `every card is dealt for a full year, in the web's order`() {
        assertEquals(
            listOf(
                WrappedCardKind.Intro, WrappedCardKind.Opener, WrappedCardKind.Minutes, WrappedCardKind.Words,
                WrappedCardKind.Chapters, WrappedCardKind.TopStory, WrappedCardKind.TopStories, WrappedCardKind.Authors,
                WrappedCardKind.Tags, WrappedCardKind.Months, WrappedCardKind.Clock, WrappedCardKind.BiggestDay,
                WrappedCardKind.Habit, WrappedCardKind.Summary,
            ),
            wrappedCards(fixture, "reader").map { it.kind },
        )
    }

    @Test
    fun `a thin year skips the cards it cannot fill`() {
        val thin = fixture.copy(
            firstListen = null,
            persona = null,
            topTags = emptyList(),
            topAuthors = emptyList(),
            topFictions = fixture.topFictions.drop(1),
            binge = null,
            totals = fixture.totals.copy(words = 0),
        )

        assertEquals(
            listOf(
                WrappedCardKind.Intro, WrappedCardKind.Minutes, WrappedCardKind.Chapters, WrappedCardKind.TopStory,
                WrappedCardKind.Months, WrappedCardKind.BiggestDay, WrappedCardKind.Habit, WrappedCardKind.Summary,
            ),
            wrappedCards(thin).map { it.kind },
        )
    }

    @Test
    fun `one author heard in one story is the number one story again, so gets no card`() {
        val single = fixture.copy(topAuthors = listOf(WrappedAuthor(name = "A", seconds = 1.0, timeLabel = "1s", stories = 1)))
        assertFalse(wrappedCards(single).any { it.kind == WrappedCardKind.Authors })

        // One author across two stories is a fact about the year, and it is told.
        val loyal = fixture.copy(topAuthors = listOf(WrappedAuthor(name = "A", seconds = 1.0, timeLabel = "1s", stories = 2)))
        val card = wrappedCards(loyal).single { it.kind == WrappedCardKind.Authors }
        assertEquals("Your top author\nA\n1s across 2 stories.", card.text)
    }

    @Test
    fun `the cards say what the web's say`() {
        assertEquals(
            listOf(
                "Wrapped 2026\n2026\nreader, here is your year in stories so far.\n" +
                    "Counted through 17 December. Swipe or tap the arrow to begin.",
                "Where it began\nYour year opened with\nSuper Supportive\n“Super Supportive 1” · Saturday 3 January",
                "Time listened\n320 minutes\nThat is 5.3 hours of stories — about 54s a day.\n" +
                    "0.25× Dune, unabridged ≈ 21 hours",
                "Words heard\n32k words\n32,000 of them — about 128 pages at 250 words a page.\n" +
                    "0.34× The Hobbit ≈ 95,000 words",
                "Chapters\n21 chapters finished\n3 stories on the go\n3 new to you this year\n2 finished or caught up",
                "Your #1 story\nMother of Learning\nby nobody103\n3h 30m · 14 chapters\n" +
                    "66% of everything you heard this year.",
                "Your top stories\n1. Mother of Learning — nobody103 · 3h 30m\n" +
                    "2. The Wandering Inn — pirateaba · 1h 30m\n3. Super Supportive — Sleyca · 20m",
                "Your top author\nnobody103\n3h 30m across 1 story.\n2. pirateaba · 1h 30m\n3. Sleyca · 20m",
                "What you were into\nFantasy\nFantasy 94%\nTime Loop 66%\nSlice of Life 28%\nSci-fi 6%\n" +
                    "Share of your listening time. A story with several tags counts towards each.",
                "Month by month\nMarch was your month.\n2h 30m · 10 chapters\n" +
                    "Listening per month: January 15m, February 0s, March 2h 30m, April 0s, May 0s, June 0s, " +
                    "July 1h 0m, August 0s, September 1h 30m, October 0s, November 5m, December 0s",
                "Your listening clock\nEvening Unwinder\n" +
                    "When the day was done, the story started: more of your listening wrapped up between six " +
                    "and midnight than at any other time.\n" +
                    "Listening by hour of the day. Busiest hour: 10–11 pm.\n" +
                    "52% of your listening fell in those six hours. Busiest hour: 10–11 pm. " +
                    "And a weekend listener: 44% of it on Saturdays and Sundays.",
                "Your biggest day\nSunday 5 July\n1h 0m · 4 chapters finished\n" +
                    "Your biggest binge: 4 chapters of Mother of Learning on Sunday 5 July.",
                "Habit\n10 day streak\nMonday 2 March – Wednesday 11 March\nYou listened on 19 of 351 days\n" +
                    "You left 1 bookmark along the way",
                "Wrapped 2026\nMinutes listened: 320\n" +
                    "Top stories: Mother of Learning, The Wandering Inn, Super Supportive\n" +
                    "Chapters: 21\nWords: 32k\nTop tag: Fantasy\nListening clock: Evening Unwinder\nWatch again\n" +
                    "5 chapters marked as played in bulk this year (1h 15m) are not counted.",
            ),
            wrappedCards(full, "reader").map { it.text },
        )
    }

    @Test
    fun `the opening card names the listener, and says so far only while the year is running`() {
        fun intro(recap: WrappedRecap, name: String?) =
            wrappedCards(recap, name).first().blocks.drop(1).joinToString("\n") { it.text }

        assertEquals(
            "reader, here is your year in stories so far.\nCounted through 17 December. Swipe or tap the arrow to begin.",
            intro(full, "  reader "),
        )
        // No name: the sentence still starts with a capital, which the web's does not.
        assertEquals(
            "Here is your year in stories so far.\nCounted through 17 December. Swipe or tap the arrow to begin.",
            intro(full, null),
        )
        assertEquals(
            "Here is your year in stories.\nSwipe or tap the arrow to begin.",
            intro(full.copy(partial = false), " "),
        )
    }

    @Test
    fun `plurals follow the label, so one point five hours are hours`() {
        fun minutes(recap: WrappedRecap) = wrappedCards(recap).single { it.kind == WrappedCardKind.Minutes }

        val one = full.copy(totals = full.totals.copy(minutes = 1, minutesLabel = "1", hoursLabel = "1"))
        assertEquals("1 minute", minutes(one).blocks[0].text)
        assertTrue(minutes(one).text.contains("That is 1 hour of stories"))

        val oneAndAHalf = full.copy(totals = full.totals.copy(hoursLabel = "1.5"))
        assertTrue(minutes(oneAndAHalf).text.contains("That is 1.5 hours of stories"))
    }

    @Test
    fun `a word count with gaps says it is a floor, and no words means no card`() {
        fun words(recap: WrappedRecap) = wrappedCards(recap).singleOrNull { it.kind == WrappedCardKind.Words }

        assertEquals(
            "1 chapter has no word count yet, so this is a floor.",
            words(full.copy(totals = full.totals.copy(uncountedChapters = 1)))?.blocks?.last()?.text,
        )
        assertEquals(
            "4 chapters have no word count yet, so this is a floor.",
            words(full.copy(totals = full.totals.copy(uncountedChapters = 4)))?.blocks?.last()?.text,
        )
        assertNull(words(full.copy(totals = full.totals.copy(words = 0))))
    }

    @Test
    fun `a year without a streak counts its listening days instead`() {
        val scattered = full.copy(longestStreak = WrappedStreak(days = 1, start = "2026-03-02", end = "2026-03-02"))

        val habit = wrappedCards(scattered).single { it.kind == WrappedCardKind.Habit }

        assertEquals(WrappedBlock.Big("19", "days listening"), habit.blocks.first())
        assertFalse("no date range for a one-day streak", habit.text.contains("–"))
    }

    @Test
    fun `bulk marked chapters are owned up to on the last card and in the small print`() {
        val one = full.copy(marked = WrappedMarked(chapters = 1, seconds = 600.0, timeLabel = "10m"))
        val note = "1 chapter marked as played in bulk this year (10m) is not counted."

        assertEquals(note, wrappedMarkedNote(one))
        assertEquals(note, wrappedCards(one).last().blocks.last().text)
        assertTrue(wrappedSmallPrint(one)[1].endsWith(" $note"))

        val none = full.copy(marked = WrappedMarked())
        assertNull(wrappedMarkedNote(none))
        assertEquals(WrappedBlock.Restart, wrappedCards(none).last().blocks.last())
        assertTrue(wrappedSmallPrint(none)[1].endsWith("which real listening never does."))
    }

    @Test
    fun `the small print names the zone the server read the year in`() {
        assertEquals("Days, months and the time of day are in Europe/Copenhagen.", wrappedSmallPrint(full)[2])
        assertEquals("Days, months and the time of day are in your timezone.", wrappedSmallPrint(full.copy(timezone = ""))[2])
        assertEquals(5, wrappedSmallPrint(full).size)
    }

    @Test
    fun `a ranked story knows which book it is, so it can be opened`() {
        val cards = wrappedCards(full)
        val hero = cards.single { it.kind == WrappedCardKind.TopStory }.blocks.single() as WrappedBlock.Hero
        val ranking = cards.single { it.kind == WrappedCardKind.TopStories }.blocks.single() as WrappedBlock.Ranking

        assertEquals(1, hero.fictionId)
        assertEquals(listOf(1, 2, 3), ranking.entries.map { it.fictionId })
        assertEquals(listOf(1, 2, 3), ranking.entries.map { it.place })
    }

    @Test
    fun `the charts mark the peak and leave the future out of the description`() {
        val months = wrappedCards(full).single { it.kind == WrappedCardKind.Months }.blocks.last() as WrappedBlock.Bars
        assertEquals(listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"), months.bars.map { it.label })
        assertEquals(listOf(2), months.bars.withIndex().filter { it.value.highlight }.map { it.index })

        val withFuture = full.copy(months = full.months.map { if (it.month == 12) it.copy(future = true) else it })
        val chart = wrappedCards(withFuture).single { it.kind == WrappedCardKind.Months }.blocks.last() as WrappedBlock.Bars
        assertTrue(chart.bars.last().future)
        assertFalse(chart.description.contains("December"))

        val clock = wrappedCards(full).single { it.kind == WrappedCardKind.Clock }.blocks[2] as WrappedBlock.Bars
        assertEquals(24, clock.bars.size)
        assertEquals(listOf("0", "6", "12", "18"), clock.bars.map { it.label }.filter { it.isNotEmpty() })
        assertEquals(listOf(22), clock.bars.withIndex().filter { it.value.highlight }.map { it.index })
    }

    @Test
    fun `numbers are grouped as the server groups them, whatever the phone's locale`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1,234,567", wrappedNumber(1_234_567))
            assertEquals("7", wrappedNumber(7))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `the zone sent is the phone's, inside the bounds the route accepts`() {
        val summer = Instant.parse("2026-07-01T12:00:00Z")
        val winter = Instant.parse("2026-01-15T12:00:00Z")

        assertEquals(WrappedZone("Europe/Copenhagen", 120), WrappedZone.of(ZoneId.of("Europe/Copenhagen"), summer))
        assertEquals(WrappedZone("Europe/Copenhagen", 60), WrappedZone.of(ZoneId.of("Europe/Copenhagen"), winter))
        assertEquals(WrappedZone("America/St_Johns", -210), WrappedZone.of(ZoneId.of("America/St_Johns"), winter))
        // The route answers 422 past ±14 hours; Java allows ±18.
        assertEquals(840, WrappedZone.of(ZoneOffset.ofHours(18), winter).offsetMinutes)
        assertEquals(-840, WrappedZone.of(ZoneOffset.ofHours(-18), winter).offsetMinutes)
    }
}
