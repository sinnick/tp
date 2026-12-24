package dev.sinnick.threadpocket

import dev.sinnick.threadpocket.data.Article
import dev.sinnick.threadpocket.data.TextCleaner
import dev.sinnick.threadpocket.ui.Block
import dev.sinnick.threadpocket.ui.parseMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Embeds article.js writes: fenced code (prompts, templates, diagrams) and quoted tweets. */
class ArticleBlocksTest {
    private val fence = "```"
    private val md = """
# Title

Intro paragraph.

> ![](https://pbs.twimg.com/profile_images/1/a_200x200.jpg) **Some One** [@someone](https://x.com/someone/status/1) · 17 nov 2026
>
> Quoted text
> second line
>
> ![](https://pbs.twimg.com/media/X.jpg)
>
> > ![](https://pbs.twimg.com/profile_images/2/b_200x200.jpg) **Gipp** [@gippp69](https://x.com/gippp69/status/2) · 27 oct 2026
> >
> > **Launch Anything**
> >
> > Preview…
> >
> > Artículo

${fence}text
                 SHARED SKILL LIBRARY
           ^                            |
           | save / update              | every bot reads
FRI 6:00 AM -> CHECK LIBRARY -> RESEARCH PASS
                       +--------------+
$fence

${fence}markdown
---
name: [prefix]-[topic]
---
# [Plain title]
- [trigger 1]
$fence

After the code.
""".trimIndent()

    @Test fun parsesCodeBlocksVerbatim() {
        val blocks = parseMarkdown(md)
        val code = blocks.filterIsInstance<Block.Code>()
        assertEquals(2, code.size)
        assertTrue(code[0].diagram)
        assertTrue(code[0].text.startsWith("                 SHARED SKILL LIBRARY"))
        assertFalse(code[1].diagram)
        assertEquals("---\nname: [prefix]-[topic]\n---\n# [Plain title]\n- [trigger 1]", code[1].text)
        // Nothing inside the fences leaked out as headings, rules or list items.
        assertFalse(blocks.any { it is Block.Heading || it == Block.Rule || it is Block.Item })
        val inner = Block.Tweet(
            "Gipp", "gippp69", "https://x.com/gippp69/status/2", "27 oct 2026", "https://pbs.twimg.com/profile_images/2/b_200x200.jpg",
            "**Launch Anything**\n\nPreview…\n\nArtículo", emptyList(), null,
        )
        assertEquals(Block.Tweet(
            "Some One", "someone", "https://x.com/someone/status/1", "17 nov 2026", "https://pbs.twimg.com/profile_images/1/a_200x200.jpg",
            "Quoted text\nsecond line", listOf("https://pbs.twimg.com/media/X.jpg"), inner,
        ), blocks.filterIsInstance<Block.Tweet>().single())
        assertTrue(blocks.none { it is Block.Reply || it is Block.Quote || it is Block.Image })
        assertEquals(Block.Para("After the code."), blocks.last())
    }

    @Test fun speechSkipsDiagramsAndAnnouncesQuotes() {
        val text = TextCleaner.forSpeech(Article(filename = "a.md", type = "article", title = "Title", content = md))
        assertTrue(text, text.contains("Tweet citado de Some One.\n\nQuoted text"))
        assertTrue(text, text.contains("Que cita a Gipp.\n\nLaunch Anything"))
        assertFalse(text, text.contains("Artículo") || text.contains("@gippp69") || text.contains("nov 2026"))
        assertFalse(text, text.contains("SHARED SKILL LIBRARY"))
        assertTrue(text, text.contains("name: [prefix]-[topic]."))
        assertTrue(text, text.contains("After the code."))
    }

    @Test fun taskListsGetBoxes() {
        val blocks = parseMarkdown("- [ ] Write the lane table\n- [x] Done thing\n- plain")
        assertEquals(listOf(Block.Item("☐", "Write the lane table"), Block.Item("☑", "Done thing"), Block.Item("•", "plain")), blocks)
        val text = TextCleaner.forSpeech(Article(filename = "a.md", title = "T", content = "# T\n\n- [ ] Write the lane table"))
        assertFalse(text, text.contains("["))
    }
}
