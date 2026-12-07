package app.bedtime.data

/**
 * Short words typed before what you're looking for, sending it straight to one place: "m cafe" to
 * maps, "n buy milk" to your notes, "@anna" to contacts. Apps can have one too, and theirs works alone:
 * "sp" opens Spotify. Keyed like [SearchOrder] choices, apps as "app:" + package.
 */
object Keywords {
    const val APP = "app:"

    fun appKey(pkg: String) = "$APP$pkg"

    /** Where something typed with a keyword goes ([key]), and the words left after the keyword. */
    data class Hit(val key: String, val words: String)

    /**
     * A keyword typed on its own before any query words follow it ("m", "m ", "wp", "@").
     * [dedicated] is true once a trailing space was typed or the keyword is a sign ("@"), meaning
     * the user unambiguously entered keyword mode rather than starting to type an app's name.
     */
    data class Ready(val key: String, val keyword: String, val dedicated: Boolean)

    /** A few to start with, each only where it doesn't clash with one already taken. */
    fun defaults(choices: List<SearchChoice>, notes: List<NoteTarget>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        fun put(key: String?, keyword: String) {
            if (key != null && keyword.isNotBlank() && keyword !in out.values) out[key] = keyword
        }
        put(choices.firstOrNull { it.key.startsWith("web:") }?.key, "w")
        put(choices.firstOrNull { it.key.startsWith("maps:") }?.key, "m")
        put(choices.firstOrNull { it.key.startsWith("wikipedia:") }?.key, "wp")
        put(choices.firstOrNull { it.key.startsWith("lookup:") }?.key, "d")
        put(choices.firstOrNull { it.key.startsWith("spotify:") }?.key, "s")
        put(choices.firstOrNull { it.key == SearchOrder.OBSIDIAN }?.key, "o")
        put(choices.firstOrNull { it.key == SearchOrder.FILES }?.key, "f")
        put(choices.firstOrNull { it.key == SearchOrder.BLOCKS }?.key, "b")
        put(SearchOrder.REFUGE_NOTES, "n")
        put(SearchOrder.CALENDAR, "c")
        put(SearchOrder.CONTACTS, "@")
        notes.forEach { put(SearchOrder.noteKey(it), if (it.uri == Notes.TODO.uri) "td" else it.name.filter { c -> c.isLetterOrDigit() }.take(2).lowercase()) }
        return out
    }

    /** Your keywords once you've changed any, otherwise the suggested ones. */
    fun effective(saved: Map<String, String>, custom: Boolean, defaults: Map<String, String>): Map<String, String> =
        if (custom) saved else defaults

    /**
     * Only the keywords of what's still there: actions the search still offers ([choices]), and apps
     * [installed] says are on the phone. An app's search action ("look up in …") leaves with the app,
     * and its keyword shouldn't stay behind, taken and out of reach.
     */
    fun live(keywords: Map<String, String>, choices: Set<String>, installed: (String) -> Boolean): Map<String, String> =
        keywords.filterKeys { key -> if (key.startsWith(APP)) installed(key.removePrefix(APP)) else key in choices }

    /** What already has [keyword], other than [key] itself; null when it's free (or empty). */
    fun takenBy(keywords: Map<String, String>, key: String, keyword: String): String? =
        if (keyword.isEmpty()) null else keywords.entries.firstOrNull { it.key != key && it.value == keyword }?.key

    /** A keyword as kept: lowercase, no spaces, at most a few characters. */
    fun clean(keyword: String): String = keyword.filterNot { it.isWhitespace() }.lowercase().take(4)

    /**
     * The keyword [query] starts with, if any: a keyword, a space, then words ("m cafe"); a sign needs
     * no space ("@anna"); an app's keyword can be the whole query ("sp"). Longer keywords win over
     * shorter ones they begin with ("wp" over "w"). Nothing until there are words after it.
     */
    fun match(query: String, keywords: Map<String, String>): Hit? {
        val q = query.trimStart()
        for ((key, keyword) in keywords.entries.sortedByDescending { it.value.length }) {
            if (keyword.isEmpty()) continue
            val words = when {
                q.startsWith("$keyword ", ignoreCase = true) -> q.substring(keyword.length + 1)
                keyword.none { it.isLetterOrDigit() } && q.startsWith(keyword) -> q.substring(keyword.length)
                key.startsWith(APP) && q.trim().equals(keyword, ignoreCase = true) -> ""
                else -> continue
            }.trim()
            if (words.isNotEmpty() || key.startsWith(APP)) return Hit(key, words)
        }
        return null
    }

    /**
     * Recognises a non-app keyword as soon as it is typed ("m", "m ", "wp", "@"), before any query
     * words follow. Longer keywords win over shorter ones.
     */
    fun ready(query: String, keywords: Map<String, String>): Ready? {
        val q = query.trimStart()
        if (q.isEmpty()) return null
        val trimmed = q.trimEnd()
        val hasTrailingSpace = q.length > trimmed.length
        for ((key, keyword) in keywords.entries.sortedByDescending { it.value.length }) {
            if (keyword.isEmpty() || key.startsWith(APP)) continue
            if (trimmed.equals(keyword, ignoreCase = true)) {
                val isSign = keyword.none { it.isLetterOrDigit() }
                return Ready(key, keyword, dedicated = hasTrailingSpace || isSign)
            }
        }
        return null
    }
}
