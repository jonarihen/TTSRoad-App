package dk.perspektiva.ttsroad

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import dk.perspektiva.ttsroad.core.ServerUrls
import dk.perspektiva.ttsroad.core.userMessage
import dk.perspektiva.ttsroad.data.FictionEditResult
import dk.perspektiva.ttsroad.data.FictionSummary
import dk.perspektiva.ttsroad.data.PickedCover
import dk.perspektiva.ttsroad.data.TtsRoadRepository
import dk.perspektiva.ttsroad.data.readPickedCover
import dk.perspektiva.ttsroad.ui.AarisColor
import dk.perspektiva.ttsroad.ui.MetaText
import dk.perspektiva.ttsroad.ui.MinTouchTargetSize
import dk.perspektiva.ttsroad.ui.labelCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The cover, at a size it can actually be looked at (#564).
 *
 * A book's screen draws its cover 120 dp wide and the player rations it further, which is enough to
 * recognise a book by and not enough to see what is on it — and what is on it is usually the main
 * character. The web console opens the artwork full size when it is clicked; this is that, with the
 * pinch a phone adds.
 *
 * It is also the short way to *change* the cover. The upload has existed since the editor did, but
 * three taps deep (MORE, Edit details, Choose image), which is far enough that it read as missing.
 * An admin looking at a cover they want to replace is already in the right place to say so.
 */

/** Unzoomed: the whole cover, fitted to the screen. Nothing is gained by going smaller. */
internal const val MinCoverZoom = 1f

/**
 * As far in as a pinch goes.
 *
 * Covers arrive a few hundred pixels wide, so past this there is nothing more to see — only the
 * same pixels larger.
 */
internal const val MaxCoverZoom = 5f

/** Where a double tap lands: close enough to read a face, not so close the context is lost. */
internal const val DoubleTapCoverZoom = 2.5f

/**
 * How far in the viewer is, and which part of the cover is under the middle of the screen.
 *
 * The offsets are in pixels of the *viewport*, and are what `graphicsLayer` translates by after
 * scaling about the viewport's centre. Plain numbers rather than Compose's `Offset` so the
 * arithmetic — the only part of the viewer that can be wrong without looking wrong — runs in a unit
 * test with no Android on the classpath.
 */
internal data class CoverZoom(
    val scale: Float = MinCoverZoom,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
) {
    val isZoomed: Boolean get() = scale > MinCoverZoom
}

/**
 * Keep the cover on the screen.
 *
 * At scale `s` the picture is `s` times the viewport, so it can travel `(s - 1) / 2` of a viewport
 * each way before an edge comes inside the frame. At 1× that is nowhere, which is what stops a
 * one-finger drag from sliding an unzoomed cover around.
 */
internal fun CoverZoom.clampedTo(width: Float, height: Float): CoverZoom {
    val safeScale = scale.coerceIn(MinCoverZoom, MaxCoverZoom)
    val maxX = (safeScale - 1f) * width / 2f
    val maxY = (safeScale - 1f) * height / 2f
    return CoverZoom(
        scale = safeScale,
        // "+ 0f" turns a negative zero into zero. Clamping a drag to the left at 1x lands on -0.0,
        // which draws the same and compares unequal — and "is this the resting state" is asked by
        // comparison.
        offsetX = offsetX.coerceIn(-maxX, maxX) + 0f,
        offsetY = offsetY.coerceIn(-maxY, maxY) + 0f,
    )
}

/**
 * Apply one step of a pinch or a drag.
 *
 * The point under the fingers stays under the fingers: zooming about the viewport's centre instead
 * is the version where pinching on a face in the corner sends the face off the screen. [centroidX]
 * and [centroidY] are where the gesture is, in viewport pixels from the top left.
 */
internal fun CoverZoom.after(
    zoomChange: Float,
    panX: Float,
    panY: Float,
    centroidX: Float,
    centroidY: Float,
    width: Float,
    height: Float,
): CoverZoom {
    val newScale = (scale * zoomChange).coerceIn(MinCoverZoom, MaxCoverZoom)
    // What the scale actually changed by, which is not [zoomChange] once a limit has been hit —
    // and using the requested factor there would walk the picture sideways against the stop.
    val applied = newScale / scale
    val fromCentreX = centroidX - width / 2f
    val fromCentreY = centroidY - height / 2f
    return CoverZoom(
        scale = newScale,
        offsetX = offsetX * applied + fromCentreX * (1f - applied) + panX,
        offsetY = offsetY * applied + fromCentreY * (1f - applied) + panY,
    ).clampedTo(width, height)
}

/** A double tap: in on the spot that was tapped, or back out to the whole cover. */
internal fun CoverZoom.afterDoubleTap(tapX: Float, tapY: Float, width: Float, height: Float): CoverZoom =
    if (isZoomed) {
        CoverZoom()
    } else {
        after(DoubleTapCoverZoom, 0f, 0f, tapX, tapY, width, height)
    }

internal const val CoverViewerImageTag = "cover-viewer-image"

/** What the viewer's button says: there is nothing to "change" on a book that has no cover yet. */
internal fun coverChangeLabel(isUploading: Boolean, hasCover: Boolean): String = when {
    isUploading -> "Uploading"
    hasCover -> "Change cover"
    else -> "Choose a cover"
}

/**
 * What a cover upload is doing, or the last thing it said.
 *
 * Held by the screen rather than by the viewer, because the two have different lifetimes: closing
 * the viewer in the middle of an upload must not cancel it — the bytes may already have landed, and
 * a cancelled request is one whose answer nobody read.
 */
@Stable
internal class CoverChangeState {
    var isUploading by mutableStateOf(false)
        internal set
    var message by mutableStateOf<String?>(null)
        internal set
    var isError by mutableStateOf(false)
        internal set

    /** Open the system photo picker. Set by [rememberCoverChange]; a no-op until then. */
    var pick: () -> Unit = {}
        internal set

    /** Forget the last outcome, unless one is still being worked out. */
    fun acknowledge() {
        if (!isUploading) {
            message = null
            isError = false
        }
    }
}

internal const val CoverUploadUnsupportedMessage =
    "This server is older than cover uploads. Ask whoever set up your server to update it to change " +
        "cover art from here."

/**
 * Read a picked image and send it as [fictionId]'s cover.
 *
 * One function for both places a cover can be changed from — the editor and the viewer — so that
 * "what counts as too big" and "what a 404 means" cannot come to differ between them. An image that
 * cannot be read comes back as [FictionEditResult.Refused] with the reason, exactly as the server's
 * own refusal would, because to the person holding the phone they are the same event.
 */
internal suspend fun uploadPickedCover(
    resolver: ContentResolver,
    repository: TtsRoadRepository,
    fictionId: Int,
    uri: Uri,
): FictionEditResult {
    // Off the main thread: the bytes may be coming from a cloud provider, not a file.
    val picked = withContext(Dispatchers.IO) { readPickedCover(resolver, uri) }
    return when (picked) {
        is PickedCover.Rejected -> FictionEditResult.Refused(picked.message)
        is PickedCover.Ready -> try {
            repository.uploadFictionCover(fictionId, picked.bytes, picked.mimeType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FictionEditResult.Refused(e.userMessage("Could not upload that image."))
        }
    }
}

/**
 * The picker, the upload and what became of it, for a screen that shows a cover.
 *
 * Registered by the screen and not by the viewer, for the reason [CoverChangeState] gives — and
 * because an activity-result launcher has to be registered again after the activity is recreated
 * for the picked image to have anywhere to arrive. The photo picker is another app's screen; a
 * rotation while it is open is ordinary.
 *
 * [onSaved] receives the server's copy of the fiction. Its `cover_image_url` is new, which is what
 * makes every image of it reload: the address is the cache key.
 */
@Composable
internal fun rememberCoverChange(
    fictionId: Int,
    repository: TtsRoadRepository,
    onSaved: (FictionSummary) -> Unit,
): CoverChangeState {
    val context = LocalContext.current
    val scope: CoroutineScope = rememberCoroutineScope()
    val state = remember(fictionId) { CoverChangeState() }
    val currentOnSaved by rememberUpdatedState(onSaved)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        // A cancelled picker is not an event: no message, no state change.
        if (uri != null && !state.isUploading) {
            scope.launch {
                state.isUploading = true
                state.message = null
                try {
                    when (val result = uploadPickedCover(context.contentResolver, repository, fictionId, uri)) {
                        is FictionEditResult.Saved -> {
                            result.fiction?.let { currentOnSaved(it) }
                            state.isError = false
                            state.message = "Cover updated."
                        }

                        is FictionEditResult.Refused -> {
                            state.isError = true
                            state.message = result.message
                        }

                        FictionEditResult.Unsupported -> {
                            state.isError = true
                            state.message = CoverUploadUnsupportedMessage
                        }
                    }
                } finally {
                    state.isUploading = false
                }
            }
        }
    }
    state.pick = {
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    return state
}

/**
 * The cover on its own, as large as the screen allows.
 *
 * Full-window rather than Material's inset dialog: the whole point is size, and a margin all round
 * gives a third of it away on a phone. [imageUrl] is the server's value, untouched —
 * [ServerUrls.resolveCoverOrNull] decides here whether it is an address this app may load, the same
 * as for every other cover, so the bearer token still never follows artwork to another host.
 *
 * [onChangeCover] is null for anyone who cannot change it, and then there is no button rather than
 * a disabled one.
 */
@Composable
internal fun CoverViewerDialog(
    imageUrl: String?,
    title: String,
    onDismiss: () -> Unit,
    onChangeCover: (() -> Unit)? = null,
    isUploading: Boolean = false,
    message: String? = null,
    isError: Boolean = false,
) {
    val model = ServerUrls.resolveCoverOrNull(imageUrl, LocalServerUrl.current)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CoverViewerContent(
            model = model,
            title = title,
            onDismiss = onDismiss,
            onChangeCover = onChangeCover,
            isUploading = isUploading,
            message = message,
            isError = isError,
        )
    }
}

/**
 * What the viewer draws, without the window it is drawn in.
 *
 * Separate so it can be rendered in a test at a stated size: a dialog is its own window, and what
 * needs checking — who is offered the button, what an upload says — does not depend on one.
 */
@Composable
internal fun CoverViewerContent(
    /** An address already cleared for loading, or null when the book has no cover to show. */
    model: String?,
    title: String,
    onDismiss: () -> Unit,
    onChangeCover: (() -> Unit)? = null,
    isUploading: Boolean = false,
    message: String? = null,
    isError: Boolean = false,
) {
    // Keyed on the address: a new cover starts whole, not at the old one's zoom.
    var zoom by remember(model) { mutableStateOf(CoverZoom()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AarisColor.Bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetaText(
                text = title,
                color = AarisColor.Muted,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                shape = RectangleShape,
                modifier = Modifier.heightIn(min = MinTouchTargetSize),
            ) {
                Text(labelCase("Close"))
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                // A zoomed cover is larger than this box; without the clip it would be drawn over
                // the title above and the button below.
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            if (model == null) {
                MetaText(text = "This book has no cover yet.", color = AarisColor.Dim)
            } else {
                val width = constraints.maxWidth.toFloat()
                val height = constraints.maxHeight.toFloat()
                AsyncImage(
                    model = model,
                    contentDescription = "Cover of $title",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(CoverViewerImageTag)
                        // Both gesture detectors sit outside the layer that moves the picture, so
                        // their coordinates are the viewport's and not the zoomed image's — which
                        // is what CoverZoom's arithmetic is written in.
                        .pointerInput(width, height) {
                            detectTapGestures(
                                onDoubleTap = { tap ->
                                    zoom = zoom.afterDoubleTap(tap.x, tap.y, width, height)
                                },
                            )
                        }
                        .pointerInput(width, height) {
                            detectTransformGestures { centroid, pan, zoomChange, _ ->
                                zoom = zoom.after(
                                    zoomChange = zoomChange,
                                    panX = pan.x,
                                    panY = pan.y,
                                    centroidX = centroid.x,
                                    centroidY = centroid.y,
                                    width = width,
                                    height = height,
                                )
                            }
                        }
                        .graphicsLayer {
                            scaleX = zoom.scale
                            scaleY = zoom.scale
                            translationX = zoom.offsetX
                            translationY = zoom.offsetY
                        },
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            message?.let {
                MetaText(
                    text = it,
                    color = if (isError) AarisColor.Danger else AarisColor.Accent,
                    // An upload finishes while the eyes are on the picture, not on this line.
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (onChangeCover != null) {
                OutlinedButton(
                    onClick = onChangeCover,
                    enabled = !isUploading,
                    shape = RectangleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(labelCase(coverChangeLabel(isUploading = isUploading, hasCover = model != null)))
                }
                MetaText(
                    text = "JPEG, PNG, WEBP or GIF, up to 10 MB. It replaces the cover everywhere, " +
                        "for everyone.",
                    color = AarisColor.Dim,
                )
            } else if (model != null) {
                MetaText(text = "Pinch or double-tap to zoom.", color = AarisColor.Dim)
            }
        }
    }
}
