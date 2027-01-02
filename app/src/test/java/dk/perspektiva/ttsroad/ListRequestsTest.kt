package dk.perspektiva.ttsroad

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListRequestsTest {
    @Test
    fun `a late refresh cannot put a removed row back or roll back a reorder`() = runTest {
        val requests = ListRequests(this)
        val delayed = CompletableDeferred<List<Int>>()
        var queue = listOf(1, 2, 3)
        requests.load("refresh", { delayed.await() }) { queue = it }
        runCurrent()
        requests.write("remove") { queue = listOf(2, 3) }
        runCurrent()
        requests.write("reorder") { queue = listOf(3, 2) }
        delayed.complete(listOf(1, 2, 3))
        advanceUntilIdle()
        assertEquals(listOf(3, 2), queue)
        assertFalse(requests.loading)
        assertFalse(requests.busy)
    }

    @Test
    fun `a superseded filter response cannot display resolved reports on Open`() = runTest {
        val requests = ListRequests(this)
        val all = CompletableDeferred<List<String>>()
        var reports = emptyList<String>()
        requests.load("all", { all.await() }) { reports = it }
        runCurrent()
        requests.load("open", { listOf("open") }) { reports = it }
        runCurrent()
        all.complete(listOf("open", "resolved"))
        advanceUntilIdle()
        assertEquals(listOf("open"), reports)
    }

    @Test
    fun `a failed deletion reloads once without repeating the action or hiding its error`() = runTest {
        val requests = ListRequests(this)
        var writes = 0
        var reads = 0
        requests.write("delete", after = { requests.load("refresh", { ++reads }) {} }) {
            writes++
            error("Could not delete the report")
        }
        requests.write("delete") { writes++ }
        advanceUntilIdle()
        assertEquals(1, writes)
        assertEquals(1, reads)
        assertEquals("Could not delete the report", requests.error)
        requests.dismiss()
        assertNull(requests.error)
    }

    @Test
    fun `keep going and stop are sent in order and the latest acknowledgement wins`() = runTest {
        val requests = ListRequests(this)
        val choice = QueueEndChoice(requests)
        val first = CompletableDeferred<Boolean>()
        val writes = mutableListOf<String>()
        var saved = "stop"
        fun choose(value: String) = choice.select(value, save = {
            writes.add(it)
            if (writes.size == 1) first.await() else true
        }, saved = { saved = it }, refresh = { error("unexpected refresh") })
        choose("continue")
        runCurrent()
        choose("stop")
        runCurrent()
        assertEquals("stop", choice.pending)
        assertEquals(listOf("continue"), writes)
        assertTrue(requests.busy)
        first.complete(true)
        advanceUntilIdle()
        assertEquals(listOf("continue", "stop"), writes)
        assertEquals("stop", saved)
        assertFalse(requests.busy)
        assertNull(choice.pending)
    }

    @Test
    fun `a failed end choice reads the actual setting and announces the failure`() = runTest {
        val requests = ListRequests(this)
        val choice = QueueEndChoice(requests)
        var saved = "stop"
        choice.select("stop", save = { false }, saved = { error("unexpected confirmation") }) {
            requests.load("refresh", { "continue" }) { saved = it }
        }
        advanceUntilIdle()
        assertEquals("continue", saved)
        assertNotNull(requests.error)
        assertNull(choice.pending)
    }
}
