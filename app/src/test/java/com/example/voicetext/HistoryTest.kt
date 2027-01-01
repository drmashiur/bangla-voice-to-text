package com.example.voicetext

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HistoryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun persistsSeparateResultsAndSkipsBlankText() {
        val dir = temp.newFolder()
        val history = History(dir)
        history.save("  ")
        history.save("কথা।")
        history.save("কথা।")
        val items = History(dir).entries()
        assertEquals(2, items.size)
        assertEquals("কথা।", items.first().preview)
        items.first().file.delete()
        assertEquals("কথা।", history.entries().single().file.readText())
    }
}
