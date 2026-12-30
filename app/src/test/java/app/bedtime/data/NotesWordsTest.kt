package app.bedtime.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotesWordsTest {
    @Test
    fun aWordGoesAtTheFootOnceOnly() {
        val text = "# words\n- **ephemeral** — lasting a very short time\n"
        assertEquals(
            "# words\n- **ephemeral** — lasting a very short time\n- **sonder** — the sense that every passer-by has a life\n",
            Notes.withWord(text, "sonder", "the sense that every passer-by has a life"),
        )
        assertNull(Notes.withWord(text, "Ephemeral", "again"))
        assertEquals("- **word**", Notes.wordLine("word", ""))
    }

    @Test
    fun multiLineDefinitionsAreKeptInFullAndParsedBack() {
        val full = StarDicts.fullText(Definition("katt", "SV–EN", "katt /kat/\nn. cat\n  en svart katt — a black cat"))
        assertEquals("n. cat\nen svart katt — a black cat", full)
        val entry = Notes.wordLine("katt", full)
        assertEquals("- **katt** — n. cat\n  en svart katt — a black cat", entry)
        val parsed = Notes.savedWords("# words\n$entry\n- **sonder** — fleeting realization\n")
        assertEquals(
            listOf(
                Notes.SavedWord("katt", "n. cat\nen svart katt — a black cat"),
                Notes.SavedWord("sonder", "fleeting realization"),
            ),
            parsed,
        )
    }

    @Test
    fun wordUnderCursorFindsWordsInsideMarkdown() {
        val text = "- **ephemeral** — lasting a short time"
        assertEquals("ephemeral", Notes.wordUnderCursor(text, 6))
        assertEquals("lasting", Notes.wordUnderCursor(text, 19))
        assertEquals("time", Notes.wordUnderCursor(text, text.length))
        assertNull(Notes.wordUnderCursor(text, 1))
    }
}
