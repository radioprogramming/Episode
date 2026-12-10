package org.episode

/** One asynchronous seek at a time; movement replaces the queued target, never appends to it. */
class SeekRequests {
    private var pending: Float? = null
    private var inFlight: Float? = null
    val indicator: Float? get() = pending ?: inFlight
    fun request(fraction: Float) { pending = normalized(fraction) }
    fun take(): Float? {
        if(inFlight != null) return null
        val target = pending ?: return null
        pending = null
        inFlight = target
        return target
    }
    fun complete() { inFlight = null }
    fun clear() { pending = null; inFlight = null }
    companion object {
        fun normalized(value: Float): Float = if(value.isFinite()) value.coerceIn(0f,1f) else 0f
        fun milliseconds(fraction: Float, duration: Int): Long =
            (normalized(fraction).toDouble() * duration.coerceAtLeast(0)).toLong()
                .coerceIn(0L, (duration.toLong()-1L).coerceAtLeast(0L))
    }
}
