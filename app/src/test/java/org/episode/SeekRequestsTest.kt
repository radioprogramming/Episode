package org.episode

import org.junit.Assert.*
import org.junit.Test

class SeekRequestsTest {
    @Test fun dragCoalescesToNewestPosition() {
        val q=SeekRequests()
        q.request(0.1f);assertEquals(0.1f,q.take())
        repeat(100){q.request(it/100f);assertNull(q.take())}
        assertEquals(0.99f,q.indicator)
        q.complete();assertEquals(0.99f,q.take());q.complete();assertNull(q.take());assertNull(q.indicator)
    }
    @Test fun preparationKeepsOnlyLastRequest() {
        val q=SeekRequests()
        q.request(0.8f);q.request(0.2f);q.request(0.5f)
        assertEquals(0.5f,q.take());assertNull(q.take())
    }
    @Test fun switchingFilesDiscardsPendingAndInFlight() {
        val q=SeekRequests();q.request(0.2f);q.take();q.request(0.9f);q.clear()
        assertNull(q.indicator);assertNull(q.take())
        q.request(0.6f);assertEquals(0.6f,q.take())
    }
    @Test fun clampsEdgesAndInvalidInput() {
        assertEquals(0f,SeekRequests.normalized(-1f),0f)
        assertEquals(1f,SeekRequests.normalized(2f),0f)
        assertEquals(0f,SeekRequests.normalized(Float.NaN),0f)
        assertEquals(0f,SeekRequests.normalized(Float.POSITIVE_INFINITY),0f)
    }
    @Test fun seeksBeforeEndWithoutRoundingOverflow() {
        assertEquals(0L,SeekRequests.milliseconds(0f,1000))
        assertEquals(500L,SeekRequests.milliseconds(0.5f,1000))
        assertEquals(999L,SeekRequests.milliseconds(1f,1000))
        assertEquals(499L,SeekRequests.milliseconds(1f,500))
        assertEquals(0L,SeekRequests.milliseconds(1f,0))
        assertEquals(0L,SeekRequests.milliseconds(0.8f,1))
        assertEquals(2147483646L,SeekRequests.milliseconds(1f,Int.MAX_VALUE))
    }
}
