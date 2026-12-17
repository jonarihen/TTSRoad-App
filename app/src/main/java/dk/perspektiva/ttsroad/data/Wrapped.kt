package dk.perspektiva.ttsroad.data

import com.squareup.moshi.Json
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/*
 * Wrapped — one year of listening, told a card at a time (server 1.10.0, capability `wrapped`).
 *
 * `GET /api/me/wrapped` is the same recap the web's `/wrapped` page tells, and every number in it is
 * the server's: labels such as "3d 4h" and "1.2M" arrive ready-made so this client and the browser
 * cannot disagree about rounding. What this file decides is only which cards there are and what
 * each one says, and it decides that exactly as `app/static/wrapped.js` does — the same order, the
 * same `when` rules, the same sentences — so a phone and a laptop tell one account's year the same
 * way. Kept as plain data so the plan is tested as sentences rather than read off a screen.
 *
 * Read in the listener's own timezone: "your biggest day" and "Night Owl" mean the phone's midnight,
 * not the server's. The request carries the zone's name and, for a server whose build cannot read
 * that name, its current offset.
 */

/** One year's recap. Every field defaults, so an empty year and an older payload both decode. */
data class WrappedRecap(
    @param:Json(name = "api_version") val apiVersion: Int = 1,
    val year: Int = 0,
    /** Every year with something to show, newest first. */
    val years: List<Int> = emptyList(),
    /** The zone the server actually read the year in — the IANA name, or an offset if it fell back. */
    val timezone: String = "",
    /** The year is still going: counted through [throughLabel]. */
    val partial: Boolean = false,
    val through: String? = null,
    @param:Json(name = "through_label") val throughLabel: String = "",
    @param:Json(name = "generated_at") val generatedAt: String? = null,
    /** False for a year with nothing heard in it, which has the same keys with nothing in them. */
    @param:Json(name = "has_data") val hasData: Boolean = false,
    /** Chapters marked played in bulk this year — counted apart, never as listening. */
    val marked: WrappedMarked = WrappedMarked(),
    val totals: WrappedTotals = WrappedTotals(),
    @param:Json(name = "hours_comparison") val hoursComparison: ListeningComparison? = null,
    @param:Json(name = "words_comparison") val wordsComparison: ListeningComparison? = null,
    @param:Json(name = "top_fictions") val topFictions: List<WrappedFiction> = emptyList(),
    @param:Json(name = "top_authors") val topAuthors: List<WrappedAuthor> = emptyList(),
    @param:Json(name = "top_tags") val topTags: List<WrappedTag> = emptyList(),
    @param:Json(name = "finished_fictions") val finishedFictions: List<WrappedFinishedFiction> = emptyList(),
    val months: List<WrappedMonth> = emptyList(),
    @param:Json(name = "top_month") val topMonth: WrappedTopMonth? = null,
    /** Seconds per hour of the day, midnight first — whole numbers on the wire, read as doubles. */
    val hours: List<Double> = emptyList(),
    /** Seconds per weekday, Monday first. */
    val weekdays: List<Double> = emptyList(),
    /** The listening clock. Null below ten heard chapters: four data points are a horoscope. */
    val persona: WrappedPersona? = null,
    @param:Json(name = "biggest_day") val biggestDay: WrappedDay? = null,
    @param:Json(name = "longest_streak") val longestStreak: WrappedStreak = WrappedStreak(),
    val binge: WrappedBinge? = null,
    @param:Json(name = "first_listen") val firstListen: WrappedFirstListen? = null,
)

data class WrappedMarked(
    val chapters: Int = 0,
    val seconds: Double = 0.0,
    @param:Json(name = "time_label") val timeLabel: String = "",
)

data class WrappedTotals(
    val seconds: Double = 0.0,
    val minutes: Int = 0,
    @param:Json(name = "minutes_label") val minutesLabel: String = "0",
    @param:Json(name = "hours_label") val hoursLabel: String = "0",
    @param:Json(name = "time_label") val timeLabel: String = "",
    @param:Json(name = "chapters_finished") val chaptersFinished: Int = 0,
    @param:Json(name = "chapters_in_progress") val chaptersInProgress: Int = 0,
    val words: Long = 0L,
    @param:Json(name = "words_label") val wordsLabel: String = "0",
    @param:Json(name = "words_exact_label") val wordsExactLabel: String = "0",
    val pages: Long = 0L,
    @param:Json(name = "pages_label") val pagesLabel: String = "0",
    @param:Json(name = "words_per_page") val wordsPerPage: Int = 0,
    /** Heard chapters with no word count yet: non-zero makes [words] a floor. */
    @param:Json(name = "uncounted_chapters") val uncountedChapters: Int = 0,
    val stories: Int = 0,
    @param:Json(name = "new_stories") val newStories: Int = 0,
    @param:Json(name = "finished_stories") val finishedStories: Int = 0,
    @param:Json(name = "listening_days") val listeningDays: Int = 0,
    @param:Json(name = "period_days") val periodDays: Int = 0,
    @param:Json(name = "daily_average_label") val dailyAverageLabel: String = "",
    val bookmarks: Int = 0,
)

data class WrappedFiction(
    val id: Int = 0,
    val title: String = "",
    val author: String = "",
    /** A server thumbnail (`/cover/thumb/384/…`) or a remote cover. Resolve before loading. */
    @param:Json(name = "cover_url") val coverUrl: String? = null,
    val seconds: Double = 0.0,
    @param:Json(name = "time_label") val timeLabel: String = "",
    val chapters: Int = 0,
    @param:Json(name = "share_percent") val sharePercent: Int = 0,
)

data class WrappedAuthor(
    val name: String = "",
    val seconds: Double = 0.0,
    @param:Json(name = "time_label") val timeLabel: String = "",
    val stories: Int = 0,
)

/** A tag's share of *all* the year's listening, so shares do not add up to 100. */
data class WrappedTag(
    val name: String = "",
    @param:Json(name = "share_percent") val sharePercent: Int = 0,
)

data class WrappedFinishedFiction(
    val id: Int = 0,
    val title: String = "",
    val author: String = "",
)

data class WrappedMonth(
    val month: Int = 0,
    val name: String = "",
    val short: String = "",
    val seconds: Double = 0.0,
    @param:Json(name = "time_label") val timeLabel: String = "",
    val chapters: Int = 0,
    /** Has not happened yet — drawn as absent, not as a quiet month. */
    val future: Boolean = false,
)

data class WrappedTopMonth(
    val month: Int = 0,
    val name: String = "",
    @param:Json(name = "time_label") val timeLabel: String = "",
    val chapters: Int = 0,
)

data class WrappedPersona(
    val key: String = "",
    val title: String = "",
    val description: String = "",
    @param:Json(name = "share_percent") val sharePercent: Int = 0,
    @param:Json(name = "peak_hour") val peakHour: Int = 0,
    @param:Json(name = "peak_label") val peakLabel: String = "",
    @param:Json(name = "weekend_percent") val weekendPercent: Int = 0,
    @param:Json(name = "weekend_listener") val weekendListener: Boolean = false,
)

data class WrappedDay(
    val date: String = "",
    @param:Json(name = "date_label") val dateLabel: String = "",
    @param:Json(name = "time_label") val timeLabel: String = "",
    val chapters: Int = 0,
)

data class WrappedStreak(
    val days: Int = 0,
    val start: String? = null,
    val end: String? = null,
    @param:Json(name = "start_label") val startLabel: String? = null,
    @param:Json(name = "end_label") val endLabel: String? = null,
)

data class WrappedBinge(
    @param:Json(name = "fiction_id") val fictionId: Int = 0,
    val title: String = "",
    val date: String = "",
    @param:Json(name = "date_label") val dateLabel: String = "",
    val chapters: Int = 0,
)

data class WrappedFirstListen(
    @param:Json(name = "fiction_id") val fictionId: Int = 0,
    val title: String = "",
    @param:Json(name = "chapter_title") val chapterTitle: String = "",
    val date: String = "",
    @param:Json(name = "date_label") val dateLabel: String = "",
)

/**
 * The zone a recap is read in: the phone's IANA name, and its offset from UTC right now for a server
 * that cannot read the name. The route bounds both — 64 characters, ±14 hours — and answers 422
 * outside them, so a name that would not fit is left out rather than sent.
 */
data class WrappedZone(val name: String?, val offsetMinutes: Int) {
    companion object {
        private const val MaxNameLength = 64
        private const val MaxOffsetMinutes = 14 * 60

        fun of(zone: ZoneId, now: Instant = Instant.now()): WrappedZone = WrappedZone(
            name = zone.id.takeIf { it.isNotBlank() && it.length <= MaxNameLength },
            offsetMinutes = (zone.rules.getOffset(now).totalSeconds / 60)
                .coerceIn(-MaxOffsetMinutes, MaxOffsetMinutes),
        )

        fun current(): WrappedZone = of(ZoneId.systemDefault())
    }
}

// ── The cards ───────────────────────────────────────────────────────────────────────────────────

/** Which card, in the web's own vocabulary (`data-kind`). */
enum class WrappedCardKind {
    Intro, Opener, Minutes, Words, Chapters, TopStory, TopStories, Authors, Tags, Months, Clock,
    BiggestDay, Habit, Summary,
}

/** A run of text, emphasised or not — the web's `<strong>` inside a sentence. */
data class WrappedSpan(val text: String, val strong: Boolean = false)

/** A sentence made of [WrappedSpan]s, readable whole as [text]. */
data class WrappedText(val spans: List<WrappedSpan>) {
    val text: String get() = spans.joinToString("") { it.text }

    companion object {
        fun of(text: String) = WrappedText(listOf(WrappedSpan(text)))
    }
}

data class WrappedRankEntry(
    val place: Int,
    val fictionId: Int,
    val coverUrl: String?,
    val title: String,
    val detail: String,
)

data class WrappedShare(val name: String, val percent: Int)

/**
 * One bar of a chart. [value] is relative to the tallest bar; [label] is printed under it, and the
 * chart as a whole is described in a sentence, so a bar on its own says nothing to a screen reader.
 */
data class WrappedBar(
    val value: Double,
    val label: String,
    val highlight: Boolean = false,
    val future: Boolean = false,
)

/** A summary cell: a single value, or (for the top stories) an ordered list. */
data class WrappedSummaryCell(
    val label: String,
    val value: String? = null,
    val list: List<String> = emptyList(),
    val wide: Boolean = false,
)

/** The pieces a card is made of. Each mirrors a class in the web's stylesheet. */
sealed interface WrappedBlock {
    /** What the block says, as one string — what a test reads and what a screen reader hears. */
    val text: String

    /** A sentence in display type (`.wrapped-title`). */
    data class Title(override val text: String) : WrappedBlock

    /** The card's subject — a story, an author, a month (`.wrapped-feature`). */
    data class Feature(override val text: String) : WrappedBlock

    /** A headline number and its unit (`.wrapped-big`). */
    data class Big(val value: String, val unit: String? = null) : WrappedBlock {
        override val text: String get() = listOfNotNull(value, unit).joinToString(" ")
    }

    /** An ordinary line (`.wrapped-line`). */
    data class Line(val content: WrappedText) : WrappedBlock {
        override val text: String get() = content.text
    }

    /** A highlighted comparison, with its explanation under it (`.wrapped-compare`). */
    data class Compare(val content: WrappedText, val detail: String? = null) : WrappedBlock {
        override val text: String get() = listOfNotNull(content.text, detail).joinToString(" ")
    }

    /** Small print (`.wrapped-small`). */
    data class Small(override val text: String) : WrappedBlock

    /** A list of facts (`.wrapped-facts`). */
    data class Facts(val items: List<WrappedText>) : WrappedBlock {
        override val text: String get() = items.joinToString("\n") { it.text }
    }

    /** The #1 story: its cover beside its title and figures (`.wrapped-hero`). */
    data class Hero(
        val fictionId: Int,
        val coverUrl: String?,
        val title: String,
        val lines: List<WrappedText>,
        val small: String,
    ) : WrappedBlock {
        override val text: String get() = (listOf(title) + lines.map { it.text } + small).joinToString("\n")
    }

    /** The top stories, ranked (`.wrapped-ranking`). */
    data class Ranking(val entries: List<WrappedRankEntry>) : WrappedBlock {
        override val text: String get() = entries.joinToString("\n") { "${it.place}. ${it.title} — ${it.detail}" }
    }

    /** The runners-up after a feature, numbered from [firstPlace] (`.wrapped-runners`). */
    data class Runners(val firstPlace: Int, val entries: List<WrappedText>) : WrappedBlock {
        override val text: String
            get() = entries.mapIndexed { index, entry -> "${firstPlace + index}. ${entry.text}" }.joinToString("\n")
    }

    /** Named shares with a bar each (`.wrapped-shares`). */
    data class Shares(val entries: List<WrappedShare>) : WrappedBlock {
        override val text: String get() = entries.joinToString("\n") { "${it.name} ${it.percent}%" }
    }

    /** A bar chart: a picture for the eye, [description] for everyone else (`.wrapped-bars`). */
    data class Bars(val bars: List<WrappedBar>, val description: String) : WrappedBlock {
        override val text: String get() = description
    }

    /** The closing grid (`.wrapped-summary`). */
    data class Summary(val cells: List<WrappedSummaryCell>) : WrappedBlock {
        override val text: String
            get() = cells.joinToString("\n") { cell ->
                "${cell.label}: " + (cell.value ?: cell.list.joinToString(", "))
            }
    }

    /** "Watch again" — back to the first card. */
    data object Restart : WrappedBlock {
        override val text: String get() = "Watch again"
    }
}

/** One card: its kind, its heading, and what is on it. */
data class WrappedCard(
    val kind: WrappedCardKind,
    val kicker: String,
    val blocks: List<WrappedBlock>,
) {
    /** Everything the card says, a block a line. */
    val text: String get() = (listOf(kicker) + blocks.map { it.text }).joinToString("\n")
}

private val Numbers: NumberFormat = NumberFormat.getIntegerInstance(Locale.US)

/** "1,234" — the separators the server's own labels use, whatever the phone's locale. */
internal fun wrappedNumber(value: Number): String = synchronized(Numbers) { Numbers.format(value) }

/**
 * The web's `plural`: singular only for exactly one. A label such as "1.5" or "1,234" is not one,
 * which is the point of reading the label rather than a rounded count.
 */
internal fun wrappedPlural(count: Number, one: String, many: String): String =
    if (count.toDouble() == 1.0) one else many

private fun wrappedPlural(label: String, one: String, many: String): String =
    if (label.trim().toDoubleOrNull() == 1.0) one else many

private fun plain(text: String) = WrappedSpan(text)
private fun strong(text: String) = WrappedSpan(text, strong = true)
private fun sentence(vararg spans: WrappedSpan) = WrappedText(spans.toList())
private fun line(text: String) = WrappedBlock.Line(WrappedText.of(text))
private fun line(vararg spans: WrappedSpan) = WrappedBlock.Line(WrappedText(spans.toList()))

private fun comparison(item: ListeningComparison?): WrappedBlock? = item?.let {
    WrappedBlock.Compare(sentence(strong(it.value), plain(" ${it.label}")), it.detail.ifBlank { null })
}

/**
 * The cards for [recap], in order, or none for a year with nothing in it.
 *
 * [username] opens the first card the way the web's does ("reader, here is your year…").
 */
fun wrappedCards(recap: WrappedRecap, username: String? = null): List<WrappedCard> {
    if (!recap.hasData) return emptyList()
    val totals = recap.totals
    val cards = mutableListOf<WrappedCard>()
    fun card(kind: WrappedCardKind, kicker: String, vararg blocks: WrappedBlock?) {
        cards += WrappedCard(kind, kicker, blocks.filterNotNull())
    }

    val name = username?.trim().orEmpty()
    val year = recap.year.toString()
    card(
        WrappedCardKind.Intro,
        "Wrapped $year",
        WrappedBlock.Big(year),
        WrappedBlock.Title(
            when {
                name.isNotEmpty() && recap.partial -> "$name, here is your year in stories so far."
                name.isNotEmpty() -> "$name, here is your year in stories."
                recap.partial -> "Here is your year in stories so far."
                else -> "Here is your year in stories."
            },
        ),
        line(
            (if (recap.partial) "Counted through ${recap.throughLabel}. " else "") +
                "Swipe or tap the arrow to begin.",
        ),
    )

    recap.firstListen?.let { opener ->
        card(
            WrappedCardKind.Opener,
            "Where it began",
            WrappedBlock.Title("Your year opened with"),
            WrappedBlock.Feature(opener.title),
            line(
                (if (opener.chapterTitle.isNotBlank()) "“${opener.chapterTitle}” · " else "") + opener.dateLabel,
            ),
        )
    }

    card(
        WrappedCardKind.Minutes,
        "Time listened",
        WrappedBlock.Big(totals.minutesLabel, wrappedPlural(totals.minutes, "minute", "minutes")),
        line(
            "That is ${totals.hoursLabel} ${wrappedPlural(totals.hoursLabel, "hour", "hours")} of stories — " +
                "about ${totals.dailyAverageLabel} a day.",
        ),
        comparison(recap.hoursComparison),
    )

    if (totals.words > 0) {
        card(
            WrappedCardKind.Words,
            "Words heard",
            WrappedBlock.Big(totals.wordsLabel, "words"),
            line(
                "${totals.wordsExactLabel} of them — about ${totals.pagesLabel} pages " +
                    "at ${totals.wordsPerPage} words a page.",
            ),
            comparison(recap.wordsComparison),
            totals.uncountedChapters.takeIf { it > 0 }?.let { uncounted ->
                WrappedBlock.Small(
                    "$uncounted ${wrappedPlural(uncounted, "chapter has", "chapters have")} " +
                        "no word count yet, so this is a floor.",
                )
            },
        )
    }

    card(
        WrappedCardKind.Chapters,
        "Chapters",
        WrappedBlock.Big(
            wrappedNumber(totals.chaptersFinished),
            wrappedPlural(totals.chaptersFinished, "chapter finished", "chapters finished"),
        ),
        WrappedBlock.Facts(
            listOfNotNull(
                sentence(
                    strong(wrappedNumber(totals.stories)),
                    plain(" ${wrappedPlural(totals.stories, "story", "stories")} on the go"),
                ),
                totals.newStories.takeIf { it > 0 }?.let {
                    sentence(strong(wrappedNumber(it)), plain(" new to you this year"))
                },
                totals.finishedStories.takeIf { it > 0 }?.let {
                    sentence(strong(wrappedNumber(it)), plain(" finished or caught up"))
                },
            ),
        ),
    )

    recap.topFictions.firstOrNull()?.let { top ->
        card(
            WrappedCardKind.TopStory,
            "Your #1 story",
            WrappedBlock.Hero(
                fictionId = top.id,
                coverUrl = top.coverUrl,
                title = top.title,
                lines = listOfNotNull(
                    top.author.takeIf { it.isNotBlank() }?.let { WrappedText.of("by $it") },
                    sentence(
                        strong(top.timeLabel),
                        plain(" · ${wrappedNumber(top.chapters)} ${wrappedPlural(top.chapters, "chapter", "chapters")}"),
                    ),
                ),
                small = "${top.sharePercent}% of everything you heard this year.",
            ),
        )
    }

    if (recap.topFictions.size > 1) {
        card(
            WrappedCardKind.TopStories,
            "Your top stories",
            WrappedBlock.Ranking(
                recap.topFictions.mapIndexed { index, fiction ->
                    WrappedRankEntry(
                        place = index + 1,
                        fictionId = fiction.id,
                        coverUrl = fiction.coverUrl,
                        title = fiction.title,
                        detail = if (fiction.author.isNotBlank()) {
                            "${fiction.author} · ${fiction.timeLabel}"
                        } else {
                            fiction.timeLabel
                        },
                    )
                },
            ),
        )
    }

    // An author card for someone who heard one author in one story is the #1-story card again.
    val authors = recap.topAuthors
    if (authors.size > 1 || (authors.size == 1 && authors[0].stories > 1)) {
        val first = authors[0]
        val rest = authors.drop(1)
        card(
            WrappedCardKind.Authors,
            "Your top author",
            WrappedBlock.Feature(first.name),
            line("${first.timeLabel} across ${first.stories} ${wrappedPlural(first.stories, "story", "stories")}."),
            rest.takeIf { it.isNotEmpty() }?.let { runners ->
                WrappedBlock.Runners(
                    firstPlace = 2,
                    entries = runners.map { sentence(strong(it.name), plain(" · ${it.timeLabel}")) },
                )
            },
        )
    }

    recap.topTags.firstOrNull()?.let { top ->
        card(
            WrappedCardKind.Tags,
            "What you were into",
            WrappedBlock.Feature(top.name),
            WrappedBlock.Shares(recap.topTags.map { WrappedShare(it.name, it.sharePercent.coerceIn(0, 100)) }),
            WrappedBlock.Small("Share of your listening time. A story with several tags counts towards each."),
        )
    }

    recap.topMonth?.let { topMonth ->
        card(
            WrappedCardKind.Months,
            "Month by month",
            WrappedBlock.Title("${topMonth.name} was your month."),
            line(
                "${topMonth.timeLabel} · ${wrappedNumber(topMonth.chapters)} " +
                    wrappedPlural(topMonth.chapters, "chapter", "chapters"),
            ),
            WrappedBlock.Bars(
                bars = recap.months.map { month ->
                    WrappedBar(
                        value = month.seconds,
                        label = month.short.take(1),
                        highlight = month.month == topMonth.month,
                        future = month.future,
                    )
                },
                description = "Listening per month: " +
                    recap.months.filterNot { it.future }.joinToString(", ") { "${it.name} ${it.timeLabel}" },
            ),
        )
    }

    recap.persona?.let { persona ->
        card(
            WrappedCardKind.Clock,
            "Your listening clock",
            WrappedBlock.Feature(persona.title),
            line(persona.description),
            WrappedBlock.Bars(
                bars = recap.hours.mapIndexed { hour, value ->
                    WrappedBar(
                        value = value,
                        label = if (hour % 6 == 0) hour.toString() else "",
                        highlight = hour == persona.peakHour,
                    )
                },
                description = "Listening by hour of the day. Busiest hour: ${persona.peakLabel}.",
            ),
            WrappedBlock.Small(
                "${persona.sharePercent}% of your listening fell in those six hours. " +
                    "Busiest hour: ${persona.peakLabel}. " +
                    if (persona.weekendListener) {
                        "And a weekend listener: ${persona.weekendPercent}% of it on Saturdays and Sundays."
                    } else {
                        "${persona.weekendPercent}% of it at the weekend."
                    },
            ),
        )
    }

    recap.biggestDay?.let { day ->
        card(
            WrappedCardKind.BiggestDay,
            "Your biggest day",
            WrappedBlock.Feature(day.dateLabel),
            line(
                strong(day.timeLabel),
                plain(
                    " · ${wrappedNumber(day.chapters)} ${wrappedPlural(day.chapters, "chapter", "chapters")} finished",
                ),
            ),
            recap.binge?.let { binge ->
                WrappedBlock.Compare(
                    sentence(
                        plain("Your biggest binge: "),
                        strong("${binge.chapters} chapters"),
                        plain(" of "),
                        strong(binge.title),
                        plain(" on ${binge.dateLabel}."),
                    ),
                )
            },
        )
    }

    val streak = recap.longestStreak
    card(
        WrappedCardKind.Habit,
        "Habit",
        if (streak.days > 1) {
            WrappedBlock.Big(streak.days.toString(), "day streak")
        } else {
            WrappedBlock.Big(
                wrappedNumber(totals.listeningDays),
                wrappedPlural(totals.listeningDays, "day listening", "days listening"),
            )
        },
        if (streak.days > 1) line("${streak.startLabel.orEmpty()} – ${streak.endLabel.orEmpty()}") else null,
        WrappedBlock.Facts(
            listOfNotNull(
                sentence(
                    plain("You listened on "),
                    strong(wrappedNumber(totals.listeningDays)),
                    plain(" of ${wrappedNumber(totals.periodDays)} days"),
                ),
                totals.bookmarks.takeIf { it > 0 }?.let { bookmarks ->
                    sentence(
                        plain("You left "),
                        strong(wrappedNumber(bookmarks)),
                        plain(" ${wrappedPlural(bookmarks, "bookmark", "bookmarks")} along the way"),
                    )
                },
            ),
        ),
    )

    card(
        WrappedCardKind.Summary,
        "Wrapped $year",
        WrappedBlock.Summary(
            listOfNotNull(
                WrappedSummaryCell("Minutes listened", value = totals.minutesLabel, wide = true),
                recap.topFictions.takeIf { it.isNotEmpty() }?.let { fictions ->
                    WrappedSummaryCell("Top stories", list = fictions.map { it.title }, wide = true)
                },
                WrappedSummaryCell("Chapters", value = wrappedNumber(totals.chaptersFinished)),
                WrappedSummaryCell("Words", value = totals.wordsLabel),
                recap.topTags.firstOrNull()?.let { WrappedSummaryCell("Top tag", value = it.name) },
                recap.persona?.let { WrappedSummaryCell("Listening clock", value = it.title) },
            ),
        ),
        WrappedBlock.Restart,
        wrappedMarkedNote(recap)?.let { WrappedBlock.Small(it) },
    )

    return cards
}

/**
 * How many chapters were marked played in bulk this year and left out, or null when none were.
 * Said on the last card and in the small print, as the web does.
 */
fun wrappedMarkedNote(recap: WrappedRecap): String? {
    val marked = recap.marked
    if (marked.chapters <= 0) return null
    return "${wrappedNumber(marked.chapters)} ${wrappedPlural(marked.chapters, "chapter", "chapters")} " +
        "marked as played in bulk this year (${marked.timeLabel}) " +
        "${wrappedPlural(marked.chapters, "is", "are")} not counted."
}

/** What an empty year says: pick another, or go and listen to something. */
fun wrappedEmptyMessage(recap: WrappedRecap): String = if (recap.years.isNotEmpty()) {
    "Nothing heard in ${recap.year}. Pick another year above."
} else {
    "Nothing to wrap yet. Play a chapter and your year starts filling in."
}

/** The years to offer, newest first — this one included even when it has nothing in it. */
fun wrappedYearChoices(recap: WrappedRecap): List<Int> =
    (recap.years + recap.year).filter { it > 0 }.distinct().sortedDescending()

/** "How your year is counted", as the web's small print says it. */
fun wrappedSmallPrint(recap: WrappedRecap): List<String> = listOf(
    "TTSRoad keeps where you are in each chapter, not a log of every play. A chapter counts " +
        "towards the year you were last in it — so one heard across New Year's Eve lands in " +
        "January, and re-listening counts once.",
    "Chapters marked as played several at a time are not counted as listening. They share one " +
        "exact moment, which real listening never does." +
        (wrappedMarkedNote(recap)?.let { " $it" } ?: ""),
    "Days, months and the time of day are in ${recap.timezone.ifBlank { "your timezone" }}.",
    "\"Finished\" means every converted chapter is played and you heard the last of them this " +
        "year — for a serial still being written, that is caught up. Chapters you marked as " +
        "played earlier in the book still count towards it; a book whose last chapter was only " +
        "marked does not.",
    "Nothing here compares you with anyone else on this server.",
)
