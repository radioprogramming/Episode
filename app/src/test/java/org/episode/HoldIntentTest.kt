package org.episode

import org.junit.Assert.*
import org.junit.Test

class HoldIntentTest {
    @Test fun stationaryHoldRequestsReorder() {
        val g=HoldIntent(8f);g.begin(100f,100f)
        g.move(103f,98f);assertTrue(g.hold());assertEquals(HoldIntent.Mode.REORDER,g.mode)
    }
    @Test fun horizontalScrubNeverTurnsIntoReorder() {
        val g=HoldIntent(8f);g.begin(100f,100f)
        assertEquals(HoldIntent.Mode.SCRUB,g.move(120f,102f))
        repeat(100){g.move(100f,100f);assertFalse(g.hold())}
    }
    @Test fun earlyVerticalMotionLeavesGestureForScrolling() {
        val g=HoldIntent(8f);g.begin(100f,100f)
        assertEquals(HoldIntent.Mode.SCROLL,g.move(101f,130f));assertFalse(g.hold())
    }
    @Test fun newTouchResetsPriorScrub() {
        val g=HoldIntent(8f);g.begin(0f,0f);g.move(20f,0f);assertFalse(g.hold())
        g.begin(30f,40f);assertTrue(g.hold())
    }
    @Test fun horizontalMovementAfterHoldKeepsReorder() {
        val g=HoldIntent(8f);g.begin(100f,100f);assertTrue(g.hold())
        assertEquals(HoldIntent.Mode.REORDER,g.move(400f,300f))
    }
}
