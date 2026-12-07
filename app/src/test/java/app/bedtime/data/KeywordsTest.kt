package app.bedtime.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeywordsTest {
    private val keywords = mapOf(
        "maps:g" to "m",
        "web:c" to "w",
        "wikipedia:org.wikipedia" to "wp",
        SearchOrder.CONTACTS to "@",
        "app:com.spotify" to "sp",
    )

    @Test
    fun aKeywordAndASpaceSendTheRestOn() {
        assertEquals(Keywords.Hit("maps:g", "cafe"), Keywords.match("m cafe", keywords))
        assertEquals(Keywords.Hit("maps:g", "cafe near me"), Keywords.match("M cafe near me", keywords))
        // The longer keyword wins over the shorter it begins with.
        assertEquals(Keywords.Hit("wikipedia:org.wikipedia", "tea"), Keywords.match("wp tea", keywords))
        assertEquals(Keywords.Hit("web:c", "tea"), Keywords.match("w tea", keywords))
    }

    @Test
    fun aSignNeedsNoSpaceAndAnAppsKeywordStandsAlone() {
        assertEquals(Keywords.Hit(SearchOrder.CONTACTS, "anna"), Keywords.match("@anna", keywords))
        assertEquals(Keywords.Hit(SearchOrder.CONTACTS, "anna"), Keywords.match("@ anna", keywords))
        assertEquals(Keywords.Hit("app:com.spotify", ""), Keywords.match("sp", keywords))
    }

    @Test
    fun nothingWithoutWordsOrInsideAWord() {
        assertNull(Keywords.match("m", keywords))
        assertNull(Keywords.match("m ", keywords))
        assertNull(Keywords.match("map", keywords))
        assertNull(Keywords.match("milk", keywords))
    }

    @Test
    fun aKeywordShowsUpAsSoonAsItIsTyped() {
        // Without a space yet: ready, not dedicated (apps starting with "m" can still appear below it).
        assertEquals(Keywords.Ready("maps:g", "m", dedicated = false), Keywords.ready("m", keywords))
        // With a trailing space, or for a symbol keyword: dedicated mode right away.
        assertEquals(Keywords.Ready("maps:g", "m", dedicated = true), Keywords.ready("m ", keywords))
        assertEquals(Keywords.Ready("wikipedia:org.wikipedia", "wp", dedicated = false), Keywords.ready("wp", keywords))
        assertEquals(Keywords.Ready("wikipedia:org.wikipedia", "wp", dedicated = true), Keywords.ready("wp ", keywords))
        assertEquals(Keywords.Ready(SearchOrder.CONTACTS, "@", dedicated = true), Keywords.ready("@", keywords))
        // Partial words and app keywords don't trigger ready.
        assertNull(Keywords.ready("map", keywords))
        assertNull(Keywords.ready("sp", keywords))
    }

    @Test
    fun suggestedOnesDontClash() {
        val choices = listOf(SearchChoice("web:c", true), SearchChoice("maps:g", false), SearchChoice("lookup:d", false))
        val d = Keywords.defaults(choices, listOf(NoteTarget("scratchpad", "x"), NoteTarget("movies list", "y"), NoteTarget("music", "z")))
        assertEquals("w", d["web:c"])
        assertEquals("m", d["maps:g"])
        assertEquals("d", d["lookup:d"])
        assertEquals("n", d[SearchOrder.REFUGE_NOTES])
        assertEquals("c", d[SearchOrder.CALENDAR])
        assertEquals("@", d[SearchOrder.CONTACTS])
        assertEquals("sc", d["note:x"])
        assertEquals("mo", d["note:y"])
        // "mu" is free too; a second "mo…" wouldn't be.
        assertEquals("mu", d["note:z"])
        assertEquals("m", Keywords.clean(" M "))
    }

    @Test
    fun aKeywordInUseIsntTakenAgain() {
        assertEquals("maps:g", Keywords.takenBy(keywords, "web:c", "m"))
        // Its own keyword again, a new one, or none at all are fine; so is one that only begins another.
        assertNull(Keywords.takenBy(keywords, "maps:g", "m"))
        assertNull(Keywords.takenBy(keywords, "web:c", "x"))
        assertNull(Keywords.takenBy(keywords, "web:c", ""))
        assertNull(Keywords.takenBy(keywords, "app:x", "wpx"))
    }
}
