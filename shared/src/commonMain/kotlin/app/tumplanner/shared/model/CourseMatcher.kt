package app.tumplanner.shared.model

/**
 * Links records from different sources to one course. TUMonline knows module codes (`IN0015`); Moodle only has its
 * own course short name (`DS 26/27`), so names and acronyms are matched too. Returns a course only when exactly one
 * fits; anything ambiguous stays unmatched and the user assigns it by hand.
 */
object CourseMatcher {
    data class Course(
        val id: String,
        val title: String,
        val code: String?,
    )

    fun match(
        courses: List<Course>,
        code: String?,
        name: String?,
    ): String? {
        code?.let { c -> courses.singleOrNull { it.code.equals(c, ignoreCase = true) }?.let { return it.id } }
        if (name.isNullOrBlank()) return null
        MODULE_CODE.findAll(name.uppercase()).forEach { m ->
            courses.singleOrNull { it.code.equals(m.value, ignoreCase = true) }?.let { return it.id }
        }
        val words = words(name)
        if (words.isEmpty()) return null
        val n = words.joinToString(" ")
        val rules: List<(Course) -> Boolean> =
            listOf(
                { words(it.title).joinToString(" ") == n },
                { c -> words.size == 1 && words[0].length in ACRONYM_LEN && acronyms(c.title).any { it == words[0] } },
                { c -> containsEither(words(c.title).joinToString(" "), n) },
                { overlap(words(it.title), words) >= MIN_OVERLAP },
            )
        for (rule in rules) {
            courses.filter(rule).singleOrNull()?.let { return it.id }
        }
        return null
    }

    /** Lowercase words without semester tags (`26/27`, `WiSe 2026`), module codes and punctuation. */
    fun words(s: String): List<String> =
        s
            .lowercase()
            .replace(SEMESTER, " ")
            .replace(MODULE_CODE_LOWER, " ")
            .split(NON_WORD)
            .filter { it.isNotEmpty() && !it.all(Char::isDigit) }

    /** "Einführung in die Informatik" gives `eidi` (every word) and `ei` (content words only). */
    fun acronyms(title: String): Set<String> {
        val w = words(title)
        val all = w.map { it.first() }.joinToString("")
        val content = w.filter { it !in STOP }.map { it.first() }.joinToString("")
        // Prefixes of the all-words form too: "EIDI" for "Einführung in die Informatik und das Programmieren".
        val prefixes = (ACRONYM_LEN.first..all.length).map { all.take(it) }
        return (prefixes + content).filter { it.length >= ACRONYM_LEN.first }.toSet()
    }

    /** Initials of the content words: "Diskrete Strukturen" gives `DS`. Falls back to the title when that is too short. */
    fun shortName(title: String): String {
        val initials = words(title).filter { it !in STOP }.joinToString("") { it.first().uppercase() }
        return if (initials.length >= ACRONYM_LEN.first) initials else title
    }

    private fun containsEither(
        a: String,
        b: String,
    ) = minOf(a.length, b.length) >= MIN_CONTAINED && (a.contains(b) || b.contains(a))

    private fun overlap(
        a: List<String>,
        b: List<String>,
    ): Double {
        val x = a.filter { it !in STOP }.toSet()
        val y = b.filter { it !in STOP }.toSet()
        val shared = (x intersect y).size
        // One shared word ("Einführung") says nothing; demand two.
        if (shared < MIN_SHARED) return 0.0
        return shared.toDouble() / (x union y).size
    }

    private val MODULE_CODE = Regex("""\b[A-Z]{2,4}\d{3,6}\b""")
    private val MODULE_CODE_LOWER = Regex("""\b[a-z]{2,4}\d{3,6}\b""")
    private val SEMESTER = Regex("""\b(?:wise|sose|ws|ss|wintersemester|sommersemester)\b\s*\d{0,4}(?:/\d{2,4})?|\b\d{2,4}/\d{2,4}\b""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ACRONYM_LEN = 2..6
    private const val MIN_CONTAINED = 8
    private const val MIN_OVERLAP = 0.5
    private const val MIN_SHARED = 2
    private val STOP =
        setOf("in", "die", "der", "das", "den", "und", "zu", "für", "von", "the", "of", "and", "to", "for", "übungen", "übung")
}
