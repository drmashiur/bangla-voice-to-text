package com.example.voicetext

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptTest {
    private val t = Transcript()

    @Test fun dotAfterDandaAcrossEvents() {
        t.applyEvents("""[{"type":"commit","words":[{"text":"শেষ।"}]},{"type":"partial","open":[{"text":"."},{"text":"আবার"}]}]""")
        assertEquals(" আবার", t.partialText)
        t.applyEvents("""[{"type":"commit","words":[{"text":".","join":true},{"text":"আবার"}]}]""")
        assertEquals("শেষ। আবার", t.finalText)
        t.applyEvents("""[{"type":"replace","words":[{"text":"শেষ। ."}]}]""")
        assertEquals("শেষ।", t.finalText)
    }

    @Test fun fileKeepsOtherPeriods() {
        t.appendWords("""[{"text":"হ্যাঁ।."},{"text":"3.14"},{"text":"example.com."}]""")
        assertEquals("হ্যাঁ। 3.14 example.com.", t.finalText)
    }

    @Test
    fun commitAppends() {
        t.applyEvents("""[{"type":"commit","words":[{"text":"আমি"},{"text":"বাংলায়"}]}]""")
        t.applyEvents("""[{"type":"commit","words":[{"text":"গান"}]},{"type":"eou","at":1.0,"p":0.9}]""")
        assertEquals("আমি বাংলায় গান", t.finalText)
    }

    @Test
    fun partialReplacesPreviousPartial() {
        t.applyEvents("""[{"type":"partial","open":[{"text":"আমি"}],"tail":[]}]""")
        t.applyEvents("""[{"type":"partial","open":[{"text":"আমি"}],"tail":[{"text":"যাই"}]}]""")
        assertEquals("", t.finalText)
        assertEquals("আমি যাই", t.partialText)
        t.clearPartial()
        assertEquals("", t.partialText)
    }

    @Test
    fun partialFollowsFinalWithASpace() {
        t.applyEvents(
            """[{"type":"commit","words":[{"text":"আমি"}]},{"type":"partial","open":[],"tail":[{"text":"যাই"}]}]""",
        )
        assertEquals("আমি যাই", t.finalText + t.partialText)
    }

    @Test
    fun replaceReplacesAllFinalWords() {
        t.applyEvents("""[{"type":"commit","words":[{"text":"ভুল"}]}]""")
        t.applyEvents("""[{"type":"replace","words":[{"text":"ঠিক"}]}]""")
        assertEquals("ঠিক", t.finalText)
    }

    @Test
    fun severalFilesBecomeParagraphs() {
        t.startParagraph() // nothing yet: no leading blank lines
        t.appendWords("""[{"text":"এক"}]""")
        t.startParagraph()
        t.appendWords("""[]""")
        t.startParagraph() // a file without speech adds nothing
        t.appendWords("""[{"text":"দুই"},{"text":"তিন"}]""")
        assertEquals("এক\n\nদুই তিন", t.finalText)
    }

    @Test
    fun joinSkipsTheSpace() {
        t.appendWords("""[{"text":"বাংলা"},{"text":"দেশ","join":true},{"text":"।","join":true}]""")
        assertEquals("বাংলাদেশ।", t.finalText)
    }
}
