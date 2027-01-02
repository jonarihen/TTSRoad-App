package dk.perspektiva.ttsroad

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dk.perspektiva.ttsroad.data.BookEnding
import dk.perspektiva.ttsroad.data.BrowseScope
import dk.perspektiva.ttsroad.data.browseEmptyMessage
import dk.perspektiva.ttsroad.data.FictionSort
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.LibraryProgress
import dk.perspektiva.ttsroad.player.formatListeningSpan
import dk.perspektiva.ttsroad.ui.AarisCard
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.AarisTag
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.ThinProgress
import kotlinx.coroutines.launch

/** A visit to Browse, including a trip into a book or passage, belongs to one login. */
internal class StoppedBrowseState(
    val regular: BrowseSearch = BrowseSearch(),
    val stopped: BrowseSearch = BrowseSearch(),
    private val dnfGrid: LazyGridState = LazyGridState(),
    private val neverAgainGrid: LazyGridState = LazyGridState(),
) {
    fun gridFor(ending: BookEnding) = if (ending == BookEnding.Dnf) dnfGrid else neverAgainGrid

    var ending by mutableStateOf<BookEnding?>(null)
    var tags by mutableStateOf(emptySet<String>())
    var sources by mutableStateOf(emptySet<String>())
    val returnToTop = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    companion object {
        fun saver(owner: String) = mapSaver(
            save = { visit: StoppedBrowseState ->
                mapOf(
                    "owner" to owner,
                    "ending" to visit.ending?.name,
                    "query" to visit.regular.query,
                    "pages" to visit.regular.savedDepth,
                    "stoppedQuery" to visit.stopped.query,
                    "stoppedPages" to visit.stopped.savedDepth,
                    "tags" to ArrayList(visit.tags),
                    "sources" to ArrayList(visit.sources),
                    "dnfIndex" to visit.dnfGrid.firstVisibleItemIndex,
                    "dnfOffset" to visit.dnfGrid.firstVisibleItemScrollOffset,
                    "neverIndex" to visit.neverAgainGrid.firstVisibleItemIndex,
                    "neverOffset" to visit.neverAgainGrid.firstVisibleItemScrollOffset,
                )
            },
            restore = { saved ->
                if (saved["owner"] != owner) StoppedBrowseState()
                else StoppedBrowseState(
                    regular = BrowseSearch(saved["query"] as String, saved["pages"] as Int),
                    stopped = BrowseSearch(saved["stoppedQuery"] as String, saved["stoppedPages"] as Int),
                    dnfGrid = LazyGridState(saved["dnfIndex"] as Int, saved["dnfOffset"] as Int),
                    neverAgainGrid = LazyGridState(saved["neverIndex"] as Int, saved["neverOffset"] as Int),
                ).apply {
                    ending = BookEnding.entries.find { it.name == saved["ending"] }
                    tags = (saved["tags"] as List<*>).filterIsInstance<String>().toSet()
                    sources = (saved["sources"] as List<*>).filterIsInstance<String>().toSet()
                }
            },
        )
    }
}

/** Only the shelf switch and jump back to search stay visible when the grid header scrolls off. */
@Composable
internal fun BrowseShelfShortcut(
    scope: BrowseScope,
    stopped: BookEnding?,
    showScopes: Boolean,
    showStopped: Boolean,
    chooseScope: (BrowseScope) -> Unit,
    chooseEnding: (BookEnding) -> Unit,
    onTop: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    fun label(value: BrowseScope) = if (value == BrowseScope.All) "All books" else "Following"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f, fill = false)) {
            if (showScopes) {
                TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                    Text(stopped?.title ?: label(scope))
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Switch shelf")
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    BrowseScope.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(label(option)) },
                            onClick = { expanded = false; chooseScope(option) },
                        )
                    }
                    if (showStopped) BookEnding.entries.forEach { ending ->
                        DropdownMenuItem(
                            text = { Text(ending.title) },
                            onClick = { expanded = false; chooseEnding(ending) },
                        )
                    }
                }
            } else {
                MetaText("All books")
            }
        }
        IconButton(onClick = onTop, modifier = Modifier.size(MinTouchTargetSize)) {
            Icon(Icons.Default.Search, contentDescription = "Back to search and filters")
        }
    }
}

@Composable
internal fun BrowseEmptyCard(
    query: String,
    tags: Set<String>,
    sources: Set<String>,
    scope: BrowseScope,
    stopped: BookEnding?,
    regularEmpty: Boolean,
    firstStopped: BookEnding?,
    onClear: () -> Unit,
    onRefresh: () -> Unit,
    onAll: () -> Unit,
    onStopped: (BookEnding) -> Unit,
    onImport: (() -> Unit)?,
) {
    when {
        query.isNotBlank() || tags.isNotEmpty() || sources.isNotEmpty() -> EmptyCard(
            browseEmptyMessage(query, tags, scope, sources, stopped), "Clear filters", onClear,
        )
        stopped != null -> EmptyCard("No books in ${stopped.title}.", "See all books", onAll)
        regularEmpty && firstStopped != null -> EmptyCard(
            "Only stopped books are available. They stay separate until you choose to see them.",
            "Show stopped books",
            { onStopped(firstStopped) },
        )
        regularEmpty && onImport != null -> EmptyCard(
            "This server has no books yet. Add the first book to start listening.", "Add a book", onImport,
        )
        regularEmpty -> EmptyCard(
            "This server has no books yet. Ask the server owner to add a book, then refresh.",
            "Refresh", onRefresh,
        )
        scope == BrowseScope.Following -> EmptyCard(
            "You are not following anything yet. Open a book and choose Follow.", "See all books", onAll,
        )
        else -> EmptyCard("No books found", "Refresh", onRefresh)
    }
}

@Composable
internal fun BrowseSearchField(query: String, onChange: (String) -> Unit) {
    val compact = LocalDensity.current.fontScale > 1.15f
    TextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onChange("") }, modifier = Modifier.size(MinTouchTargetSize)) {
                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                }
            }
        },
        placeholder = {
            Text(if (compact) "Search" else "Title, author or tag", style = MaterialTheme.typography.bodyMedium)
        },
        shape = RoundedCornerShape(20.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = AarisColor.BgHover,
            unfocusedContainerColor = AarisColor.BgRaise,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search by title, author or tag" },
    )
}

@Composable
internal fun BrowseAddButton(canAddByUrl: Boolean, busy: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = !busy,
        modifier = Modifier.size(MinTouchTargetSize).background(AarisColor.Accent, CircleShape),
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = AarisColor.Bg, strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = if (canAddByUrl) "Add book" else "Import EPUB",
                tint = AarisColor.Bg,
            )
        }
    }
}

/** Counts describe the destination, independent of filters. Allow the count to wrap at large sizes. */
@Composable
internal fun BrowseScopeTabs(
    selected: BrowseScope,
    counts: Map<BrowseScope, Int>,
    onSelect: (BrowseScope) -> Unit,
    stoppedCounts: Map<BookEnding, Int>? = null,
    stopped: BookEnding? = null,
    onStopped: (BookEnding) -> Unit = {},
) {
    // Stopped is a temporary view. Keep the two persistent scopes and their counts intact.
    val scopes = buildList<BrowseScope?> {
        addAll(BrowseScope.entries)
        if (stoppedCounts != null) add(null)
    }
    val showingStopped = stoppedCounts != null && stopped != null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BoxWithConstraints {
            // Leave five em for “Following” so only its count needs to wrap.
            val labelSize = MaterialTheme.typography.labelLarge.fontSize
            val tabWidth = with(LocalDensity.current) { labelSize.toDp() * 5 + 8.dp }
            BookChoiceTabs(
                options = scopes,
                selected = if (showingStopped) null else selected,
                label = { option ->
                    val name = when (option) {
                        BrowseScope.Following -> "Following"
                        BrowseScope.All -> "All"
                        null -> "Stopped"
                    }
                    option?.let(counts::get)?.let { "$name  $it" } ?: name
                },
                onSelect = { option ->
                    if (option == null) onStopped(stopped ?: BookEnding.Dnf) else onSelect(option)
                },
                splitFirst = stoppedCounts != null && maxWidth < tabWidth * 3 + 6.dp,
            )
        }
        if (stoppedCounts != null && stopped != null) {
            BookChoiceTabs(
                options = BookEnding.entries,
                selected = stopped,
                label = { "${it.title}  ${stoppedCounts[it] ?: 0}" },
                onSelect = onStopped,
                secondary = true,
            )
        }
    }
}

@Composable
internal fun <T> BookChoiceTabs(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    splitFirst: Boolean = false,
    secondary: Boolean = false,
) {
    val style = if (secondary) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup().then(
            if (secondary) Modifier else Modifier.background(AarisColor.BgRaise, RoundedCornerShape(18.dp)).padding(3.dp),
        ),
    ) {
        val rows = if (splitFirst) listOf(options.take(1), options.drop(1)) else listOf(options)
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                row.forEach { option ->
                    val active = option == selected
                    Box(
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .heightIn(min = MinTouchTargetSize)
                            .clip(RoundedCornerShape(15.dp))
                            .background(if (active) AarisColor.Accent.copy(alpha = 0.14f) else Color.Transparent)
                            .selectable(selected = active, enabled = enabled, role = Role.Tab, onClick = { onSelect(option) })
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label(option),
                            modifier = Modifier.fillMaxWidth(),
                            color = if (active) AarisColor.Accent else AarisColor.Muted,
                            style = style,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Keep the usual controls together. Long sort names and larger text can claim a second line. */
@Composable
internal fun BrowseShelfTools(
    shown: Int,
    total: Int,
    sort: FictionSort,
    onSort: () -> Unit,
    tags: Set<String>?,
    onTags: () -> Unit,
    onClearTags: () -> Unit,
    sources: Set<String>?,
    onSources: () -> Unit,
    onClearSources: () -> Unit,
    onReset: (() -> Unit)?,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = when {
                shown != total -> "$shown of $total"
                total == 1 -> "1 book"
                else -> "$total books"
            },
            color = AarisColor.Muted,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.semantics { heading() },
        )
        ShelfPicker(sort.label, onSort, sort = true)
        // The small, inactive pickers share a line with sorting. Each selection gets
        // its own horizontally scrollable row beneath them.
        if (tags != null && tags.isEmpty()) TagFilterBar(tags, onTags, onClearTags)
        if (sources != null && sources.isEmpty()) SourceFilterBar(sources, onSources, onClearSources)
        if (onReset != null) {
            TextButton(onClick = onReset, modifier = Modifier.heightIn(min = MinTouchTargetSize)) {
                Text("Reset filters")
            }
        }
        if (!tags.isNullOrEmpty()) TagFilterBar(tags, onTags, onClearTags)
        if (!sources.isNullOrEmpty()) SourceFilterBar(sources, onSources, onClearSources)
    }
}

@Composable
private fun ShelfPicker(label: String, onOpen: () -> Unit, modifier: Modifier = Modifier, sort: Boolean = false) {
    Box(
        modifier = modifier.widthIn(min = MinTouchTargetSize).heightIn(min = MinTouchTargetSize)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = if (sort) "Sort books" else "Edit filter", onClick = onOpen),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.width(IntrinsicSize.Max)
                .background(AarisColor.BgHover, RoundedCornerShape(16.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = AarisColor.Ink,
                modifier = Modifier.weight(1f),
            )
            if (sort) {
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp), tint = AarisColor.Accent)
            }
        }
    }
}

@Composable
internal fun TagFilterBar(active: Set<String>, onOpen: () -> Unit, onClear: () -> Unit) =
    BrowseFilterBar(label = "Tags", clearLabel = "Clear tags", active = active, onOpen = onOpen, onClear = onClear)

@Composable
internal fun SourceFilterBar(active: Set<String>, onOpen: () -> Unit, onClear: () -> Unit) =
    BrowseFilterBar(label = "Source", clearLabel = "Clear sources", active = active, onOpen = onOpen, onClear = onClear)

/** Applied filters show their names and stay independently clearable without opening the sheet. */
@Composable
private fun BrowseFilterBar(
    label: String,
    clearLabel: String,
    active: Set<String>,
    onOpen: () -> Unit,
    onClear: () -> Unit,
) {
    val trigger = Modifier.testTag("${label.lowercase()}-filter-open")
    if (active.isEmpty()) {
        ShelfPicker(label, onOpen, modifier = trigger)
        return
    }
    // Leave room to read the selected names when the two buttons fill most of the row.
    val stacked = LocalDensity.current.fontScale > 1.4f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ShelfPicker("$label ${active.size}", onOpen, modifier = trigger)
            if (stacked) Spacer(Modifier.weight(1f)) else ActiveFilters(active, Modifier.weight(1f))
            TextButton(
                onClick = onClear,
                modifier = Modifier.heightIn(min = MinTouchTargetSize).semantics {
                    contentDescription = clearLabel
                },
            ) {
                Text("Clear")
            }
        }
        if (stacked) ActiveFilters(active, Modifier.fillMaxWidth())
    }
}

@Composable
private fun ActiveFilters(active: Set<String>, modifier: Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        active.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { value ->
            AarisTag(text = value, color = AarisColor.Accent)
        }
    }
}

/** Leave a small pixel-rounding margin for two columns at 320 dp, including fractional densities. */
@Composable
internal fun browseBookColumns(): GridCells =
    GridCells.Adaptive(minSize = 136.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.65f))

private fun chapterCount(count: Int) = if (count == 1) "1 chapter" else "$count chapters"

/** Describe one listening quantity. The ready count is a fallback for servers without progress. */
internal fun libraryProgressMeta(progress: LibraryProgress): String {
    val time = progress.remainingLabel?.takeIf(String::isNotBlank) ?: formatListeningSpan(progress.remainingSeconds)
    val chapters = chapterCount(progress.chaptersUnplayed)
    return when {
        progress.chaptersUnplayed == 0 && progress.remainingSeconds > 0.0 -> "$time left"
        progress.chaptersUnplayed == 0 -> "Caught up"
        progress.chaptersPlayed == 0 && progress.remainingFraction == 1.0 -> "$chapters · $time"
        else -> "$chapters left · $time"
    }
}

@Composable
internal fun FictionGridCard(
    fiction: FictionSummary,
    onClick: () -> Unit,
    showProgress: Boolean,
    onTagClick: ((String) -> Unit)?,
) {
    val density = LocalDensity.current
    val largeText = density.fontScale >= 1.35f
    val progress = fiction.progress.takeIf { showProgress }
    val heard = progress?.remainingFraction?.let { 1.0 - it }
        ?.takeIf { it.isFinite() && it > 0.0 }?.toFloat()
    val available = when {
        fiction.doneChapters == 0 -> "No audio yet"
        fiction.doneChapters == fiction.totalChapters -> "${chapterCount(fiction.doneChapters)} ready"
        else -> "${fiction.doneChapters} of ${fiction.totalChapters} ready"
    }
    val listening = progress?.takeIf { fiction.doneChapters > 0 }?.let(::libraryProgressMeta)
    AarisCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics {
            if (listening != null && fiction.doneChapters < fiction.totalChapters) stateDescription = available
        },
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(if (largeText) 1f else 0.76f)) {
                CoverFill(
                    imageUrl = fiction.coverImageUrl,
                    fallback = fiction.title,
                    modifier = Modifier.fillMaxSize(),
                    bordered = false,
                )
                // Only the listener's elapsed time earns a bar, even on a fully narrated book.
                if (heard != null) {
                    ThinProgress(
                        fraction = heard,
                        modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                            .testTag("book-progress-${fiction.id}").progressSemantics(heard),
                        height = 4.dp,
                    )
                }
            }
            val titleStyle = MaterialTheme.typography.titleMedium
            val detailStyle = MaterialTheme.typography.bodySmall
            val titleLines = if (largeText) 3 else 2
            // Share the caption height across title, author and up to two lines of listening
            // time. Rounding can add a pixel to each line. Keep it a minimum so text can grow.
            val captionHeight = with(density) {
                titleStyle.lineHeight.toDp() * titleLines + detailStyle.lineHeight.toDp() * 3 + 2.dp
            }
            Column(
                modifier = Modifier.padding(horizontal = 10.dp)
                    .padding(top = 6.dp, bottom = if (onTagClick != null) 0.dp else 10.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(min = captionHeight),
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Text(
                        text = fiction.title,
                        style = titleStyle,
                        color = AarisColor.Ink,
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    fiction.author?.takeIf(String::isNotBlank)?.let { author ->
                        Text(
                            text = author,
                            style = detailStyle,
                            color = AarisColor.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    MetaText(text = listening ?: available, color = AarisColor.Muted)
                }
                if (onTagClick != null) BookTagStrip(fiction, onTagClick)
            }
        }
    }
}

/** Snap to a whole tag, with a second way to see the rest without making a precise swipe. */
@Composable
private fun BookTagStrip(fiction: FictionSummary, onTagClick: (String) -> Unit) {
    val tags = fiction.tags
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTargetSize),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (tags.size) {
            0 -> Unit // Keep adjacent cards aligned when only one book has tags.
            1 -> BookTag(tags.single(), onTagClick)
            else -> {
                val pager = rememberPagerState(pageCount = { tags.size })
                val scope = rememberCoroutineScope()
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.weight(1f).testTag("book-tags-${fiction.id}"),
                ) { index ->
                    BookTag(tags[index], onTagClick)
                }
                IconButton(
                    onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage + 1) % tags.size) } },
                    modifier = Modifier.size(MinTouchTargetSize).semantics {
                        contentDescription = "Next tag for ${fiction.title}"
                        stateDescription = "${pager.currentPage + 1} of ${tags.size}"
                    },
                ) {
                    Text("+${tags.size - 1}", style = MaterialTheme.typography.labelMedium, color = AarisColor.Muted)
                }
            }
        }
    }
}

@Composable
private fun BookTag(tag: String, onTagClick: (String) -> Unit) {
    Box(
        modifier = Modifier.clickable(
            role = Role.Button,
            onClickLabel = "Show everything tagged $tag",
        ) { onTagClick(tag.trim().lowercase()) }.minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        AarisTag(text = tag)
    }
}
