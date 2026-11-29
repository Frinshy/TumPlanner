package app.tumplanner.shared.model

/**
 * Fills free time with work blocks ("Plan my week"). Pure and time-zone free: the caller passes the working
 * [Settings.windows] of each day and the busy times as epoch ms.
 *
 * Work goes in order (deadline, then priority, then the given order) into the earliest gap that fits, as soon as
 * possible: a block always ends before its item's deadline, keeps [Settings.breakMin] away from sessions and other
 * blocks, and a day never gets more than [Settings.dailyCapMin] of planned work. Items longer than
 * [Settings.maxBlockMin] split into parts; a part is never shorter than [Settings.minBlockMin] unless the item
 * itself is.
 */
object StudyPlanner {
    enum class Kind { TASK, RECORDING }

    data class Work(
        val id: String,
        val title: String,
        val minutes: Int,
        val kind: Kind,
        val due: Long? = null,
        val priority: Int = 0,
        val courseId: String? = null,
    )

    data class Block(
        val work: Work,
        val start: Long,
        val end: Long,
        /** 1-based part of [Work] when it was split, else 1 of 1. */
        val part: Int = 1,
        val parts: Int = 1,
    ) {
        val minutes: Int get() = ((end - start) / MINUTE).toInt()
    }

    data class Settings(
        /** One working window per day, in time order: from and until, epoch ms. */
        val windows: List<Pair<Long, Long>>,
        val dailyCapMin: Int = 4 * 60,
        val maxBlockMin: Int = 90,
        val minBlockMin: Int = 25,
        val breakMin: Int = 15,
        /** Block starts are rounded up to this many minutes. */
        val stepMin: Int = 5,
    )

    data class Plan(
        val blocks: List<Block>,
        /** Work that found no room (or not all of it), with the minutes left over. */
        val unplanned: List<Pair<Work, Int>>,
    )

    fun plan(
        work: List<Work>,
        busy: List<Pair<Long, Long>>,
        settings: Settings,
        now: Long,
    ): Plan {
        val s = settings
        val step = s.stepMin * MINUTE
        val gap = s.breakMin * MINUTE
        // Free gaps per day window, each a mutable [from, until) list; sessions keep a break around them.
        val days =
            s.windows.map { (from, until) ->
                Day(
                    from,
                    until,
                    free(maxOf(from, now), until, busy.map { (a, b) -> a - gap to b + gap }).toMutableList(),
                )
            }
        val order =
            work
                .withIndex()
                .sortedWith(
                    compareBy<IndexedValue<Work>> { it.value.due ?: Long.MAX_VALUE }
                        .thenByDescending { it.value.priority }
                        .thenBy { it.index },
                ).map { it.value }
        val placed = mutableListOf<Block>()
        val unplanned = mutableListOf<Pair<Work, Int>>()
        for (w in order) {
            if (w.minutes <= 0) continue
            var left = w.minutes
            val mine = mutableListOf<Block>()
            while (left > 0) {
                val block = place(w, left, days, s, step, gap) ?: break
                mine += block
                left -= block.minutes
            }
            if (left > 0) unplanned += w to left
            placed += mine.mapIndexed { i, b -> b.copy(part = i + 1, parts = mine.size) }
        }
        return Plan(placed.sortedBy { it.start }, unplanned)
    }

    private class Day(
        val from: Long,
        val until: Long,
        val free: MutableList<Pair<Long, Long>>,
        var usedMin: Int = 0,
    )

    /** The earliest block for [w] with [left] minutes to go, taken out of [days]; null when none fits. */
    private fun place(
        w: Work,
        left: Int,
        days: List<Day>,
        s: Settings,
        step: Long,
        gap: Long,
    ): Block? {
        val shortest = minOf(left, s.minBlockMin)
        for (day in days) {
            val room = s.dailyCapMin - day.usedMin
            if (room < shortest) continue
            for ((i, f) in day.free.withIndex()) {
                val start = roundUp(f.first, step)
                val limit = minOf(f.second, w.due ?: Long.MAX_VALUE)
                val fits = ((limit - start) / MINUTE).toInt()
                var len = minOf(left, s.maxBlockMin, room, fits)
                if (len < shortest) continue
                // Do not leave a stub shorter than the minimum for a later part.
                val rest = left - len
                if (rest in 1 until s.minBlockMin && len - (s.minBlockMin - rest) >= s.minBlockMin) len -= s.minBlockMin - rest
                val end = start + len * MINUTE
                day.usedMin += len
                day.free.removeAt(i)
                if (end + gap < f.second) day.free.add(i, end + gap to f.second)
                if (start - f.first >= s.minBlockMin * MINUTE) day.free.add(i, f.first to start)
                return Block(w, start, end)
            }
        }
        return null
    }

    /** [from, until) minus [busy], as sorted gaps. */
    internal fun free(
        from: Long,
        until: Long,
        busy: List<Pair<Long, Long>>,
    ): List<Pair<Long, Long>> {
        if (from >= until) return emptyList()
        val out = mutableListOf<Pair<Long, Long>>()
        var cursor = from
        for ((a, b) in busy.filter { it.second > from && it.first < until }.sortedBy { it.first }) {
            if (a > cursor) out += cursor to minOf(a, until)
            cursor = maxOf(cursor, b)
            if (cursor >= until) break
        }
        if (cursor < until) out += cursor to until
        return out
    }

    private fun roundUp(
        t: Long,
        step: Long,
    ): Long = (t + step - 1).floorDiv(step) * step

    const val MINUTE = 60_000L
}
