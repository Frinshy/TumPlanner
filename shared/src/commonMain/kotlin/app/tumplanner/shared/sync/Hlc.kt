package app.tumplanner.shared.sync

import kotlinx.serialization.Serializable

/**
 * Hybrid logical clock stamp. Total order: wall time, then counter, then node id.
 * Device clocks are not trusted on their own: [HlcClock.observe] moves a device past every stamp it has seen.
 */
@Serializable
data class Hlc(
    val wall: Long,
    val counter: Int,
    val node: String,
) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int = compareValuesBy(this, other, Hlc::wall, Hlc::counter, Hlc::node)
}

/** Issues strictly increasing [Hlc] stamps for one node. [now] returns epoch milliseconds. */
class HlcClock(
    private val node: String,
    private val now: () -> Long,
    start: Hlc? = null,
) {
    var last: Hlc = start?.copy(node = node) ?: Hlc(0, 0, node)
        private set

    fun tick(): Hlc {
        val physical = now()
        last = if (physical > last.wall) Hlc(physical, 0, node) else Hlc(last.wall, last.counter + 1, node)
        return last
    }

    fun observe(remote: Hlc) {
        if (remote.wall > last.wall || (remote.wall == last.wall && remote.counter > last.counter)) {
            last = Hlc(remote.wall, remote.counter, node)
        }
    }
}
