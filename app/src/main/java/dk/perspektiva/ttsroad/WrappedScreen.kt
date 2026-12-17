package dk.perspektiva.ttsroad

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.WrappedBar
import dk.perspektiva.ttsroad.data.WrappedBlock
import dk.perspektiva.ttsroad.data.WrappedCard
import dk.perspektiva.ttsroad.data.WrappedRecap
import dk.perspektiva.ttsroad.data.WrappedSummaryCell
import dk.perspektiva.ttsroad.data.WrappedText
import dk.perspektiva.ttsroad.data.wrappedCards
import dk.perspektiva.ttsroad.data.wrappedEmptyMessage
import dk.perspektiva.ttsroad.data.wrappedSmallPrint
import dk.perspektiva.ttsroad.data.wrappedYearChoices
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress
import dk.perspektiva.ttsroad.ui.labelCase
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Wrapped (#573): a year of listening, told one card at a time.
 *
 * The web has told it at `/wrapped` since server 1.10.0, built from a JSON payload made for exactly
 * this — so a phone tells one account's year from the same numbers rather than re-deriving them.
 * Which cards there are and what they say is `wrappedCards` in `data/Wrapped.kt`, kept to the web's
 * order and wording; this file only draws them.
 *
 * One card at a time, moved by a swipe, a tap on either side, or the arrows under it — the arrows
 * are what a screen reader uses, and each move is announced. "Show all cards" lays them out as one
 * page instead, which is also the way to read the whole year without moving through it.
 *
 * The recap is read in the phone's timezone. A year with nothing in it says so, and the small print
 * says how the year was counted, which is the one thing about this screen that is not obvious.
 */
@Composable
internal fun WrappedScreen(
    padding: PaddingValues,
    repository: TtsRoadRepository,
    username: String?,
    /** Opens a ranked story. Suspends because the book is fetched first; a throw is reported. */
    onOpenFiction: suspend (Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val capabilities by repository.currentCapabilities.collectAsStateWithLifecycle()
    // Null lets the server choose: December's own year, otherwise the last complete one.
    var requestedYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var recap by remember { mutableStateOf<WrappedRecap?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(capabilities.wrapped, requestedYear, attempt) {
        if (!capabilities.wrapped) return@LaunchedEffect
        isLoading = true
        error = null
        try {
            repository.wrapped(requestedYear)?.let { recap = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.userMessage("Your year could not be loaded. Check your connection and try again.")
        } finally {
            isLoading = false
        }
    }

    WrappedContent(
        supported = capabilities.wrapped,
        recap = recap,
        isLoading = isLoading,
        error = error,
        username = username,
        notice = notice,
        onRetry = { attempt++ },
        onPickYear = { year ->
            notice = null
            // The year already asked for is asked for again. After a switch that failed, its chip is
            // the natural thing to press, and setting the same year would change nothing.
            if (year == requestedYear) attempt++ else requestedYear = year
        },
        onOpenFiction = { fictionId ->
            notice = null
            scope.launch {
                try {
                    onOpenFiction(fictionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    notice = e.userMessage("That book could not be opened")
                }
            }
        },
        modifier = Modifier.padding(padding),
    )
}

/**
 * Everything below the network, so each state is rendered in a test.
 *
 * Four of them, and they are different things: a server without Wrapped, a first load that failed
 * (worth a retry), a first load still running, and an answer — which may be a year with nothing in
 * it. A failure while switching years keeps the year already on screen and says so above it.
 */
@Composable
internal fun WrappedContent(
    supported: Boolean,
    recap: WrappedRecap?,
    isLoading: Boolean,
    error: String?,
    username: String?,
    onRetry: () -> Unit,
    onPickYear: (Int) -> Unit,
    onOpenFiction: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    notice: String? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MetaText(text = "Your year on TTSRoad, one card at a time.", color = AarisColor.Dim)
        when {
            !supported -> EmptyCard(
                "This server does not tell Wrapped. It arrived with TTSRoad 1.10; your listening " +
                    "statistics are still counted.",
            )

            recap == null && error != null -> AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(text = error, color = AarisColor.Danger)
                    OutlinedButton(onClick = onRetry, shape = RectangleShape) {
                        Text(labelCase("Retry"))
                    }
                }
            }

            recap == null -> AarisCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetaText(text = "Gathering your year…")
                    ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
                }
            }

            else -> {
                WrappedYearPicker(
                    choices = wrappedYearChoices(recap),
                    selected = recap.year,
                    onPick = onPickYear,
                )
                // Switching years keeps the last one readable: a hairline, not a spinner.
                if (isLoading) ThinProgress(fraction = 1f, modifier = Modifier.fillMaxWidth(), height = 2.dp)
                // A switch that failed leaves the year already on screen and offers to try again.
                // Pressing the failed year's chip asks again too, but nothing says so, and with two
                // years the only other chip is the one already showing.
                error?.let { failed ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        MetaText(text = failed, color = AarisColor.Danger, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onRetry, shape = RectangleShape) {
                            Text(labelCase("Retry"))
                        }
                    }
                }
                notice?.let { MetaText(text = it, color = AarisColor.Danger) }
                if (recap.hasData) {
                    val cards = remember(recap, username) { wrappedCards(recap, username) }
                    WrappedStory(cards = cards, year = recap.year, onOpenFiction = onOpenFiction)
                } else {
                    EmptyCard(wrappedEmptyMessage(recap))
                }
                WrappedSmallPrint(recap)
            }
        }
    }
}

/** The years with something to show. One year is no choice, so it is not offered. */
@Composable
private fun WrappedYearPicker(choices: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    if (choices.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetaText(text = "// Choose a year", color = AarisColor.Accent)
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (year in choices) {
                ReaderOptionChip(year.toString(), selected = year == selected) {
                    if (year != selected) onPick(year)
                }
            }
        }
    }
}

/** Below this, a swipe is a wobble. The web's threshold, in density-independent pixels. */
private val SwipeThreshold = 48.dp

/** A card is at least this tall, so moving between cards does not make the page jump. */
private val WrappedCardMinHeight = 380.dp

/**
 * One card as the animation knows it: the card itself, not only where it is.
 *
 * The outgoing card is drawn by the same content lambda as the incoming one, and that lambda reads
 * whatever the story holds *now*. Indexing into the cards would therefore read the new year's list
 * while the old card slides out. Going from card 14 of a full year to a thin year of eight cards
 * would then read past the end of the list and crash.
 */
private data class ShownCard(val year: Int, val index: Int, val card: WrappedCard)

@Composable
private fun WrappedStory(cards: List<WrappedCard>, year: Int, onOpenFiction: ((Int) -> Unit)?) {
    if (cards.isEmpty()) return
    // Saved per year: a new year starts at its first card, a rotation keeps the one you were on.
    var current by rememberSaveable(year) { mutableIntStateOf(0) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val last = cards.lastIndex
    val index = current.coerceIn(0, last)
    fun go(to: Int) {
        current = to.coerceIn(0, last)
    }

    if (showAll) {
        cards.forEachIndexed { at, card ->
            WrappedCardView(
                card = card,
                index = at,
                onOpenFiction = onOpenFiction,
                onRestart = {
                    showAll = false
                    go(0)
                },
            )
        }
    } else {
        WrappedProgress(count = cards.size, index = index)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Tap the left third for the previous card, anywhere else for the next — the web's
                // rule. A tap on a ranked story is the story's own, so it never reaches this.
                .pointerInput(cards) {
                    detectTapGestures { offset ->
                        go(if (offset.x < size.width * 0.3f) current - 1 else current + 1)
                    }
                }
                .pointerInput(cards) {
                    var travelled = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { travelled = 0f },
                        onDragEnd = {
                            if (abs(travelled) >= SwipeThreshold.toPx()) {
                                go(if (travelled < 0) current + 1 else current - 1)
                            }
                        },
                        onDragCancel = { travelled = 0f },
                    ) { change, amount ->
                        change.consume()
                        travelled += amount
                    }
                },
        ) {
            AnimatedContent(
                targetState = ShownCard(year = year, index = index, card = cards[index]),
                transitionSpec = {
                    val forward = targetState.index > initialState.index
                    (slideInHorizontally { width -> if (forward) width / 4 else -width / 4 } + fadeIn())
                        .togetherWith(slideOutHorizontally { width -> if (forward) -width / 4 else width / 4 } + fadeOut())
                },
                label = "wrapped-card",
            ) { shown ->
                WrappedCardView(
                    card = shown.card,
                    index = shown.index,
                    onOpenFiction = onOpenFiction,
                    onRestart = { go(0) },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { go(index - 1) },
                enabled = index > 0,
                modifier = Modifier
                    .size(MinTouchTargetSize)
                    .testTag("wrapped-previous"),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous card")
            }
            MetaText(
                text = "${index + 1} / ${cards.size}",
                color = AarisColor.Ink,
                modifier = Modifier
                    .weight(1f)
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    // Moving is announced with where you landed, as the web's live region does.
                    .clearAndSetSemantics {
                        contentDescription = "Card ${index + 1} of ${cards.size}: ${cards[index].kicker}"
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            IconButton(
                onClick = { go(index + 1) },
                enabled = index < last,
                modifier = Modifier
                    .size(MinTouchTargetSize)
                    .testTag("wrapped-next"),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next card")
            }
        }
    }
    OutlinedButton(
        onClick = { showAll = !showAll },
        shape = RectangleShape,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTargetSize),
    ) {
        Text(labelCase(if (showAll) "One card at a time" else "Show all cards"))
    }
}

/** Segments, one per card, filled up to the one on screen. Decoration: the count says it. */
@Composable
private fun WrappedProgress(count: Int, index: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(count) { at ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .background(if (at <= index) AarisColor.Accent else AarisColor.Line),
            )
        }
    }
}

/**
 * The web's six card backgrounds (`.wrapped-slide.theme-N`): two soft glows on the dark card, so
 * consecutive cards are told apart at a glance. Positions are fractions of the card.
 */
private class WrappedTheme(
    val first: Color,
    val firstAt: Offset,
    val second: Color,
    val secondAt: Offset,
) {
    fun draw(scope: DrawScope) = with(scope) {
        val radius = size.maxDimension * 0.75f
        // CSS paints the first gradient on top, so it is drawn last.
        for ((color, at) in listOf(second to secondAt, first to firstAt)) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = Offset(size.width * at.x, size.height * at.y),
                    radius = radius,
                ),
            )
        }
    }
}

private val WrappedThemes = listOf(
    WrappedTheme(Color(0x8CFF5A1F), Offset(.18f, .12f), Color(0x52A78BFA), Offset(.92f, .92f)),
    WrappedTheme(Color(0x80A78BFA), Offset(.85f, .15f), Color(0x472DD4BF), Offset(.10f, .90f)),
    WrappedTheme(Color(0x613FD97F), Offset(.15f, .85f), Color(0x4DFFB224), Offset(.90f, .10f)),
    WrappedTheme(Color(0x73FFB224), Offset(.80f, .80f), Color(0x52FF5A1F), Offset(.12f, .15f)),
    WrappedTheme(Color(0x6BEC4899), Offset(.20f, .20f), Color(0x5C6366F1), Offset(.88f, .88f)),
    WrappedTheme(Color(0x6B38BDF8), Offset(.88f, .20f), Color(0x4DFF5A1F), Offset(.12f, .88f)),
)

/** Text on the glows is Ink, never Muted or the accent: the glow behind it can be either colour. */
private val CardInk = AarisColor.Ink
private val CardSoft = AarisColor.Ink.copy(alpha = 0.8f)

@Composable
private fun WrappedCardView(
    card: WrappedCard,
    index: Int,
    onOpenFiction: ((Int) -> Unit)?,
    onRestart: () -> Unit,
) {
    val theme = WrappedThemes[index % WrappedThemes.size]
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WrappedCardMinHeight)
            .background(AarisColor.BgRaise)
            .drawBehind { theme.draw(this) }
            .border(1.dp, AarisColor.Line)
            .padding(20.dp)
            .testTag("wrapped-card-${card.kind.name}"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // The kicker is the card's heading (the `//` marks it so), as each card is an h2 on the web.
        MetaText(text = "// ${card.kicker}", color = CardInk)
        for (block in card.blocks) {
            WrappedBlockView(block = block, onOpenFiction = onOpenFiction, onRestart = onRestart)
        }
    }
}

private fun WrappedText.annotated(): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        if (span.strong) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(span.text) }
        } else {
            append(span.text)
        }
    }
}

@Composable
private fun WrappedBlockView(block: WrappedBlock, onOpenFiction: ((Int) -> Unit)?, onRestart: () -> Unit) {
    when (block) {
        is WrappedBlock.Title -> Text(
            text = block.text,
            style = MaterialTheme.typography.headlineSmall,
            color = CardInk,
        )

        is WrappedBlock.Feature -> Text(
            text = block.text,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = CardInk,
        )

        is WrappedBlock.Big -> Column {
            Text(
                text = block.value,
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Black,
                color = CardInk,
            )
            block.unit?.let {
                Text(text = it, style = MaterialTheme.typography.titleMedium, color = CardInk)
            }
        }

        is WrappedBlock.Line -> Text(
            text = block.content.annotated(),
            style = MaterialTheme.typography.bodyLarge,
            color = CardInk,
        )

        is WrappedBlock.Compare -> Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(AarisColor.Accent),
            )
            Column(
                modifier = Modifier.padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = block.content.annotated(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = CardInk,
                )
                block.detail?.let {
                    Text(text = it, style = MaterialTheme.typography.bodySmall, color = CardSoft)
                }
            }
        }

        is WrappedBlock.Small -> Text(
            text = block.text,
            style = MaterialTheme.typography.bodySmall,
            color = CardSoft,
        )

        is WrappedBlock.Facts -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in block.items) {
                Text(text = item.annotated(), style = MaterialTheme.typography.bodyLarge, color = CardInk)
            }
        }

        is WrappedBlock.Hero -> Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CoverFill(
                imageUrl = block.coverUrl,
                fallback = block.title,
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(2f / 3f),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = block.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = CardInk,
                )
                for (line in block.lines) {
                    Text(text = line.annotated(), style = MaterialTheme.typography.bodyLarge, color = CardInk)
                }
                Text(text = block.small, style = MaterialTheme.typography.bodySmall, color = CardSoft)
            }
        }

        is WrappedBlock.Ranking -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (entry in block.entries) {
                val open = onOpenFiction?.takeIf { entry.fictionId > 0 }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = MinTouchTargetSize)
                        .then(
                            if (open != null) {
                                Modifier.clickable(onClickLabel = "Open book") { open(entry.fictionId) }
                            } else {
                                Modifier
                            },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.place.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = CardInk,
                        modifier = Modifier.widthIn(min = 20.dp),
                    )
                    CoverFill(
                        imageUrl = entry.coverUrl,
                        fallback = entry.title,
                        modifier = Modifier
                            .width(40.dp)
                            .aspectRatio(2f / 3f),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = CardInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(text = entry.detail, style = MaterialTheme.typography.bodySmall, color = CardSoft)
                    }
                }
            }
        }

        is WrappedBlock.Runners -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.entries.forEachIndexed { at, entry ->
                Text(
                    text = buildAnnotatedString {
                        append("${block.firstPlace + at}. ")
                        append(entry.annotated())
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = CardInk,
                )
            }
        }

        is WrappedBlock.Shares -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (share in block.entries) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = share.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = CardInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .background(CardInk.copy(alpha = 0.18f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(share.percent / 100f)
                                .background(CardInk),
                        )
                    }
                    Text(
                        text = "${share.percent}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CardInk,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 40.dp),
                    )
                }
            }
        }

        is WrappedBlock.Bars -> WrappedBars(block.bars, block.description)

        is WrappedBlock.Summary -> WrappedSummary(block.cells)

        WrappedBlock.Restart -> OutlinedButton(
            onClick = onRestart,
            shape = RectangleShape,
            modifier = Modifier.heightIn(min = MinTouchTargetSize),
        ) {
            Text(labelCase("Watch again"))
        }
    }
}

/**
 * A bar chart that is a picture for the eye and a sentence for everyone else: the bars are hidden
 * from assistive technology and the description carries the numbers, as on the web.
 */
@Composable
private fun WrappedBars(bars: List<WrappedBar>, description: String) {
    val tallest = bars.maxOfOrNull { it.value }?.takeIf { it > 0 } ?: 0.0
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (bar in bars) {
                // A heard month is never drawn as nothing: 4% is the least a non-zero bar gets.
                val fraction = when {
                    tallest <= 0.0 || bar.value <= 0.0 -> 0f
                    else -> maxOf(0.04, bar.value / tallest).toFloat()
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    when {
                        // A month that has not happened yet is absent, not quiet: an outline.
                        bar.future -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(AarisColor.Line),
                        )

                        fraction > 0f -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(fraction)
                                .background(if (bar.highlight) AarisColor.Accent else CardInk.copy(alpha = 0.45f)),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (bar in bars) {
                Box(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bar.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = CardSoft,
                        maxLines = 1,
                        softWrap = false,
                        // An hour label ("18") is wider than its bar; let it run past it.
                        modifier = Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                    )
                }
            }
        }
    }
}

/** The closing grid: wide cells on their own row, the rest two to a row. */
@Composable
private fun WrappedSummary(cells: List<WrappedSummaryCell>) {
    val rows = mutableListOf<List<WrappedSummaryCell>>()
    var pending: WrappedSummaryCell? = null
    for (cell in cells) {
        val waiting = pending
        when {
            cell.wide -> {
                waiting?.let { rows.add(listOf(it)) }
                pending = null
                rows.add(listOf(cell))
            }

            waiting == null -> pending = cell
            else -> {
                rows.add(listOf(waiting, cell))
                pending = null
            }
        }
    }
    pending?.let { rows.add(listOf(it)) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (cell in row) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .border(1.dp, CardInk.copy(alpha = 0.2f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MetaText(text = cell.label, color = CardSoft)
                        cell.value?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = CardInk,
                            )
                        }
                        cell.list.forEachIndexed { at, title ->
                            Text(
                                text = "${at + 1}. $title",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CardInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "How your year is counted" — the web's small print, word for word. */
@Composable
private fun WrappedSmallPrint(recap: WrappedRecap) {
    AarisCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MetaText(text = "// How your year is counted", color = AarisColor.Accent)
            for (note in wrappedSmallPrint(recap)) {
                MetaText(text = note, color = AarisColor.Dim)
            }
        }
    }
}
