package com.sevenstudio.klok.ui

import com.sevenstudio.klok.ui.settings.InlineMarkdownSpan
import com.sevenstudio.klok.ui.settings.MarkdownBlock
import com.sevenstudio.klok.ui.settings.parseInlineMarkdown
import com.sevenstudio.klok.ui.settings.parseReleaseNotesMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownReleaseNotesTest {

    @Test
    fun parseReleaseNotesMarkdown_parsesHeadingsBulletsInlineBoldAndCodeWithoutRawSyntax() {
        val raw = """
            ## Klok v1.2.0

            ### Highlights

            - **Material 3 color alignment**: crisp `surfaceContainerHigh` hero card
            * Free weather providers including **Météo-France** and `MET_NORWAY`

            Upgrade safely with zero data loss.
        """.trimIndent()

        val blocks = parseReleaseNotesMarkdown(raw)
        assertEquals(5, blocks.size)

        val h2 = blocks[0] as MarkdownBlock.Heading
        assertEquals(2, h2.level)
        assertEquals("Klok v1.2.0", h2.spans.joinToString("") { it.text })

        val h3 = blocks[1] as MarkdownBlock.Heading
        assertEquals(3, h3.level)
        assertEquals("Highlights", h3.spans.joinToString("") { it.text })

        val bullet1 = blocks[2] as MarkdownBlock.Bullet
        assertTrue(bullet1.spans.any { it is InlineMarkdownSpan.Bold && it.text == "Material 3 color alignment" })
        assertTrue(bullet1.spans.any { it is InlineMarkdownSpan.Code && it.text == "surfaceContainerHigh" })

        val bullet2 = blocks[3] as MarkdownBlock.Bullet
        assertTrue(bullet2.spans.any { it is InlineMarkdownSpan.Bold && it.text == "Météo-France" })
        assertTrue(bullet2.spans.any { it is InlineMarkdownSpan.Code && it.text == "MET_NORWAY" })

        val para = blocks[4] as MarkdownBlock.Paragraph
        assertEquals("Upgrade safely with zero data loss.", para.spans.joinToString("") { it.text })

        // Verify zero raw markdown tokens leak into rendered span text
        val allRenderedText = blocks.flatMap { block ->
            when (block) {
                is MarkdownBlock.Heading -> block.spans
                is MarkdownBlock.Bullet -> block.spans
                is MarkdownBlock.Paragraph -> block.spans
            }
        }.joinToString(" ") { it.text }

        assertFalse(allRenderedText.contains("###"))
        assertFalse(allRenderedText.contains("##"))
        assertFalse(allRenderedText.contains("**"))
        assertFalse(allRenderedText.contains("`"))
    }

    @Test
    fun parseInlineMarkdown_handlesPlainTextAndAdjacentTokens() {
        val spans = parseInlineMarkdown("Use **Open-Meteo** or `BRIGHT_SKY` today")
        assertEquals(5, spans.size)
        assertEquals(InlineMarkdownSpan.Plain("Use "), spans[0])
        assertEquals(InlineMarkdownSpan.Bold("Open-Meteo"), spans[1])
        assertEquals(InlineMarkdownSpan.Plain(" or "), spans[2])
        assertEquals(InlineMarkdownSpan.Code("BRIGHT_SKY"), spans[3])
        assertEquals(InlineMarkdownSpan.Plain(" today"), spans[4])
    }

    @Test
    fun parseReleaseNotesMarkdown_handlesGitHubCrlfLinksItalicAndFullChangelog() {
        val githubBody = "## [1.2.0] - 2026-12-22\r\n\r\n" +
            "### Added\r\n" +
            "- **GPU AGSL Weather Shaders** with *volumetric clouds* and `RuntimeShader`\r\n" +
            "• __Météo-France__ AROME 1.5km via [Open-Meteo](https://open-meteo.com)\r\n" +
            "#### Notes\r\n" +
            "**Full Changelog**: [v1.1.0...v1.2.0](https://github.com/7sStudio/klok/compare/v1.1.0...v1.2.0)\r\n"

        val blocks = parseReleaseNotesMarkdown(githubBody)
        assertEquals(6, blocks.size)

        val h2 = blocks[0] as MarkdownBlock.Heading
        assertEquals(2, h2.level)
        assertEquals("[1.2.0] - 2026-12-22", h2.spans.joinToString("") { it.text })

        val bullet1 = blocks[2] as MarkdownBlock.Bullet
        assertTrue(bullet1.spans.any { it is InlineMarkdownSpan.Bold && it.text == "GPU AGSL Weather Shaders" })
        assertTrue(bullet1.spans.any { it is InlineMarkdownSpan.Italic && it.text == "volumetric clouds" })
        assertTrue(bullet1.spans.any { it is InlineMarkdownSpan.Code && it.text == "RuntimeShader" })

        val bullet2 = blocks[3] as MarkdownBlock.Bullet
        assertTrue(bullet2.spans.any { it is InlineMarkdownSpan.Bold && it.text == "Météo-France" })
        assertTrue(bullet2.spans.any { it is InlineMarkdownSpan.Link && it.label == "Open-Meteo" && it.url == "https://open-meteo.com" })

        val h4 = blocks[4] as MarkdownBlock.Heading
        assertEquals(4, h4.level)
        assertEquals("Notes", h4.spans.joinToString("") { it.text })

        val changelog = blocks[5] as MarkdownBlock.Paragraph
        assertTrue(changelog.spans.any { it is InlineMarkdownSpan.Bold && it.text == "Full Changelog" })
        assertTrue(changelog.spans.any { it is InlineMarkdownSpan.Link && it.label == "v1.1.0...v1.2.0" })

        val rendered = blocks.flatMap { block ->
            when (block) {
                is MarkdownBlock.Heading -> block.spans
                is MarkdownBlock.Bullet -> block.spans
                is MarkdownBlock.Paragraph -> block.spans
            }
        }.joinToString(" ") { it.text }

        assertFalse(rendered.contains("###"))
        assertFalse(rendered.contains("####"))
        assertFalse(rendered.contains("**"))
        assertFalse(rendered.contains("__"))
        assertFalse(rendered.contains("`"))
        assertFalse(rendered.contains("]("))
    }
}
