package app.tumplanner.shared.model

/**
 * Room names with their codes. TUMonline writes `name (5602.EG.001) · name (…)`; a part without a code in
 * parentheses takes the code at the same position in [EventSource.roomCodes].
 */
fun EventSource.rooms(): List<Pair<String, String?>> {
    val location = location ?: return roomCodes.map { it to it }
    return location.split(" · ").filter { it.isNotBlank() }.mapIndexed { i, part ->
        val m = ROOM_IN_PARENS.find(part)
        if (m != null) {
            part
                .removeRange(m.range)
                .trim()
                .trimEnd(',')
                .ifEmpty { m.groupValues[1] } to m.groupValues[1]
        } else {
            part.trim() to roomCodes.getOrNull(i)
        }
    }
}

private val ROOM_IN_PARENS = Regex("""\(\s*(\d{4}\.[A-Z0-9]{2}\.\d{3}[A-Z]?)\s*\)\s*$""")
