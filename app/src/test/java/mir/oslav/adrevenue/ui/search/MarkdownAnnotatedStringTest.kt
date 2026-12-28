package mir.oslav.adrevenue.ui.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownAnnotatedStringTest {
    @Test
    fun previewKeepsTextWithoutMarkdownDelimitersOrLinkTargets() {
        val snippet = """
            ## Network reports
            Compare **eCPM** with `ESTIMATED_EARNINGS`.

            See [the reporting guide](/admob/api/v1/reporting).
        """.trimIndent()
        assertEquals(
            "Network reports Compare eCPM with ESTIMATED_EARNINGS. See the reporting guide.",
            snippet.searchPreview(),
        )
    }

    @Test
    fun readerPreservesListItemsAndIndentationInPartialCodeBlocks() {
        val blocks = "## Tips\n- First\n* Second\n\n```kotlin\nif (ready) {\n    show()".markdownBlocks()
        assertEquals(
            listOf(
                MarkdownBlock(kind = BlockKind.Heading, text = "Tips"),
                MarkdownBlock(kind = BlockKind.Paragraph, text = "• First\n• Second"),
                MarkdownBlock(kind = BlockKind.Code, text = "if (ready) {\n    show()"),
            ),
            blocks,
        )
    }

    @Test
    fun onlySafeAdMobLinksBecomeActionsAndRelativePathsResolveAgainstSource() {
        var opened: String? = null
        val source = "https://developers.google.com/admob/android/quick-start"
        val markdown = "**Read** [tests](test-ads) [other](https://example.com) [broken](%xx)"
        val formatted = markdown.inlineMarkdown(
            source = source,
            linkColor = Color.Blue,
            onOpenUrl = { opened = it },
        )

        assertEquals("Read tests other broken", formatted.text)
        assertEquals(FontWeight.Bold, formatted.spanStyles.first().item.fontWeight)
        val link = formatted.getLinkAnnotations(start = 0, end = formatted.length)
            .single().item as LinkAnnotation.Url
        link.linkInteractionListener?.onClick(link)
        assertEquals("https://developers.google.com/admob/android/test-ads", opened)
    }
}
