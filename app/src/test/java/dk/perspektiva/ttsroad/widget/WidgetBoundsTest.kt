package dk.perspektiva.ttsroad.widget

import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import dk.perspektiva.ttsroad.MainActivity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Measure real launcher RemoteViews. A nominal 48 dp button can still be clipped by its parent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w412dp-h892dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetBoundsTest {
    private val skips = skipButtonLabels(30_000L)

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun render(width: Int, height: Int, scale: Float, playing: Boolean, artwork: Boolean): FrameLayout {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val context = app.createConfigurationContext(Configuration(app.resources.configuration).apply { fontScale = scale })
        val note = NowPlayingSnapshot(
            mediaId = "chapter:42", chapterTitle = "Forty two, a very long chapter beneath the canopy of green",
            fictionTitle = "The clockwork forest and the road home", positionMs = 90_000L,
            durationMs = 600_000L, isPlaying = playing,
        )
        val view = widgetView(note, signedIn = true, now = 0L)
        val cover = if (artwork) Bitmap.createBitmap(60, 90, Bitmap.Config.ARGB_8888) else null
        // Compose this fixed input once. A live GlanceAppWidget session can copy its changing
        // tree concurrently with recomposition. The one-shot API joins its recomposer before
        // translating to the same launcher RemoteViews we measure and dispatch touches through.
        val open = Intent(context, MainActivity::class.java)
        val views = runBlocking {
            withTimeout(10_000) {
                GlanceRemoteViews().compose(context, DpSize(width.dp, height.dp)) {
                    GlanceTheme { WidgetBody(view, cover, open, skips) }
                }.remoteViews
            }
        }
        return FrameLayout(context).apply {
            addView(views.apply(context, this))
            measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private fun buttons(view: View): List<TextView> = when {
        view is TextView && view.isClickable -> listOf(view)
        view is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun checkButtons(host: FrameLayout, expected: Set<String>) {
        val buttons = buttons(host)
        assertEquals(expected, buttons.map { it.text.toString() }.toSet())
        for (button in buttons) {
            val label = "${host.width} × ${host.height} ${button.text}"
            val bounds = Rect()
            assertTrue(label, button.getGlobalVisibleRect(bounds))
            assertTrue("$label $bounds", bounds.width() >= 48 && bounds.height() >= 48)
            var accepted = 0
            button.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN) accepted++
                true
            }
            // Dispatch through the host, including the first and last pixel row, rather than
            // calling performClick() directly on a view that could be completely obscured.
            fun tap(x: Float, y: Float) {
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)) {
                    val event = MotionEvent.obtain(0L, 0L, action, x, y, 0)
                    host.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            for (y in bounds.top until bounds.bottom) tap(bounds.exactCenterX(), y + 0.5f)
            assertTrue("$label accepted $accepted rows", accepted >= 48)
            accepted = 0
            for (x in bounds.left until bounds.right) tap(x + 0.5f, bounds.exactCenterY())
            assertTrue("$label accepted $accepted columns", accepted >= 48)
        }
    }

    @Test
    fun `compact transition sizes preserve a full Play and expanded buttons all receive touches`() {
        for ((w, h) in listOf(180 to 60, 250 to 110, 290 to 123, 315 to 130, 320 to 153)) {
            checkButtons(render(w, h, 1f, playing = false, artwork = false), setOf("Play"))
        }
        for (artwork in listOf(false, true)) {
            checkButtons(render(320, 154, 1f, true, artwork), setOf("Sleep", skips.back, "Pause", skips.forward))
        }
    }

    @Test
    fun `enlarged type and artwork leave a tappable Pause in the smallest and transition hosts`() {
        for ((w, h) in listOf(180 to 60, 250 to 110, 320 to 154)) {
            checkButtons(render(w, h, 1.6f, playing = true, artwork = true), setOf("Pause"))
        }
        checkButtons(render(360, 250, 1.6f, true, true), setOf("Sleep", skips.back, "Pause", skips.forward))
    }
}
