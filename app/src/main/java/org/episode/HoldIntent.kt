package org.episode

import kotlin.math.abs

/** A horizontal scrub is locked for its entire gesture, including later stationary pauses. */
class HoldIntent(private val slop:Float) {
    enum class Mode { PENDING, SCRUB, SCROLL, REORDER }
    var mode=Mode.PENDING
        private set
    private var x=0f
    private var y=0f
    fun begin(x:Float,y:Float){this.x=x;this.y=y;mode=Mode.PENDING}
    fun move(x:Float,y:Float):Mode {
        if(mode==Mode.PENDING) {
            if(abs(x-this.x)>slop)mode=Mode.SCRUB
            else if(abs(y-this.y)>slop)mode=Mode.SCROLL
        }
        return mode
    }
    fun hold():Boolean {
        if(mode!=Mode.PENDING)return false
        mode=Mode.REORDER
        return true
    }
}
