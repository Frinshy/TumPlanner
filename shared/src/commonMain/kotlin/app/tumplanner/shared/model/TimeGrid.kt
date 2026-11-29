package app.tumplanner.shared.model

/**
 * Places overlapping events of one day side by side. Each event gets a [lane] in a cluster of mutually overlapping
 * events that is [lanes] wide; the UI draws it at `lane / lanes` of the column width.
 */
object TimeGrid {
    data class Slot<T>(
        val item: T,
        val start: Long,
        val end: Long,
        val lane: Int,
        val lanes: Int,
    )

    fun <T> layout(
        items: List<T>,
        start: (T) -> Long,
        end: (T) -> Long,
    ): List<Slot<T>> {
        val sorted = items.sortedWith(compareBy(start, { -end(it) }))
        val out = mutableListOf<Slot<T>>()
        var cluster = mutableListOf<Slot<T>>()
        var clusterEnd = Long.MIN_VALUE
        // Lane end times of the current cluster.
        val laneEnds = mutableListOf<Long>()

        fun flush() {
            val width = laneEnds.size
            out += cluster.map { it.copy(lanes = width) }
            cluster = mutableListOf()
            laneEnds.clear()
        }
        for (item in sorted) {
            val s = start(item)
            // Zero-length events still need room to be drawn and tapped.
            val e = maxOf(end(item), s + 1)
            if (s >= clusterEnd && cluster.isNotEmpty()) flush()
            val lane = laneEnds.indexOfFirst { it <= s }.takeIf { it >= 0 } ?: laneEnds.size.also { laneEnds += 0L }
            laneEnds[lane] = e
            cluster += Slot(item, s, e, lane, 0)
            clusterEnd = if (cluster.size == 1) e else maxOf(clusterEnd, e)
        }
        if (cluster.isNotEmpty()) flush()
        return out
    }
}
