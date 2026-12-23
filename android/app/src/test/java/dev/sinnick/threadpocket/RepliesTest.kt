package dev.sinnick.threadpocket

import dev.sinnick.threadpocket.data.Article
import dev.sinnick.threadpocket.data.TextCleaner
import dev.sinnick.threadpocket.ui.Block
import dev.sinnick.threadpocket.ui.parseMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The markdown shape server.js/conversation.js writes for "Incluir respuestas". */
class RepliesTest {
    private val md = """
# Thread by @boris

*BORIS* · [2026-Jan-1](https://x.com/boris/status/1)

---

Root tweet

---

## Respuestas (3)

> **JUAN** (@juan) · ♥ 50 · sobre el tweet 2
>
> question on 2
>
> more

> **ANA** (@ana) · ♥ 5
>
> Great!
>
> > **BORIS** (@boris) · ♥ 2
> >
> > thanks ana

> just a quote
""".trimIndent()

    @Test fun parsesNestedReplies() {
        val replies = parseMarkdown(md).filterIsInstance<Block.Reply>()
        assertEquals(3, replies.size)
        assertEquals(Block.Reply(1, "JUAN", "juan", "♥ 50 · sobre el tweet 2", "question on 2\n\nmore"), replies[0])
        assertEquals(Block.Reply(1, "ANA", "ana", "♥ 5", "Great!"), replies[1])
        assertEquals(Block.Reply(2, "BORIS", "boris", "♥ 2", "thanks ana"), replies[2])
        assertTrue(parseMarkdown(md).contains(Block.Quote("just a quote")))
    }

    @Test fun speechAnnouncesRepliers() {
        val text = TextCleaner.forSpeech(Article(filename = "x.md", author = "@boris", authorName = "BORIS", content = md))
        assertTrue(text, text.contains("Responde JUAN.\n\nquestion on 2"))
        assertTrue(text, text.contains("Responde BORIS.\n\nthanks ana"))
        assertTrue(text, !text.contains("♥") && !text.contains(">"))
    }
}
