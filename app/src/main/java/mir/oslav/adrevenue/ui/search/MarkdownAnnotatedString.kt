package mir.oslav.adrevenue.ui.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import mir.oslav.adrevenue.data.search.isAdMobUrl
import java.net.URI

internal enum class BlockKind { Heading, Paragraph, Code }

internal data class MarkdownBlock(val kind: BlockKind, val text: String)

// Chunks can start or end inside an article. Keep partial paragraphs and unfinished code blocks.
internal fun String.markdownBlocks(): List<MarkdownBlock> = buildList {
    val lines = mutableListOf<String>()
    var inCode = false

    fun flush() {
        if (lines.isNotEmpty()) {
            val kind = if (inCode) BlockKind.Code else BlockKind.Paragraph
            add(MarkdownBlock(kind = kind, text = lines.joinToString(separator = "\n")))
            lines.clear()
        }
    }

    for (line in trim().lines()) {
        val text = line.trim()
        when {
            text.startsWith(prefix = "```") -> {
                flush()
                inCode = !inCode
            }
            inCode -> lines.add(line.trimEnd())
            text.isEmpty() -> flush()
            heading.matches(input = text) -> {
                flush()
                add(MarkdownBlock(kind = BlockKind.Heading, text = text.substringAfter(' ').trim()))
            }
            else -> lines.add(text.replaceFirst(regex = bullet, replacement = "• "))
        }
    }
    flush()
}

internal fun String.searchPreview(): String = markdownBlocks()
    .joinToString(separator = " ") { block ->
        if (block.kind == BlockKind.Code) block.text
        else block.text.replace(regex = inline) { token -> token.label() }
    }
    .replace(regex = spaces, replacement = " ")
    .trim()

internal fun String.inlineMarkdown(
    source: String,
    linkColor: Color,
    onOpenUrl: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in inline.findAll(input = this@inlineMarkdown)) {
        append(this@inlineMarkdown.substring(startIndex = cursor, endIndex = match.range.first))
        val label = match.label()
        when {
            match.groups[1] != null -> withStyle(style = SpanStyle(fontWeight = FontWeight.Bold)) {
                append(label)
            }
            match.groups[2] != null -> withStyle(style = SpanStyle(fontFamily = FontFamily.Monospace)) {
                append(label)
            }
            match.groups[3] != null -> withStyle(style = SpanStyle(fontStyle = FontStyle.Italic)) {
                append(label)
            }
            else -> {
                val url = try {
                    URI.create(source).resolve(match.groupValues[5]).toString()
                } catch (_: IllegalArgumentException) {
                    null
                }
                if (url != null && url.isAdMobUrl()) {
                    val link = LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(
                            style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                        ),
                        linkInteractionListener = { onOpenUrl(url) },
                    )
                    withLink(link = link) { append(label) }
                } else {
                    append(label)
                }
            }
        }
        cursor = match.range.last + 1
    }
    append(this@inlineMarkdown.substring(startIndex = cursor))
}

private fun MatchResult.label(): String = groupValues.drop(n = 1).first { it.isNotEmpty() }

private val heading = Regex(pattern = "^#{1,6} +.+$")
private val bullet = Regex(pattern = "^[-*+]\\s+")
private val spaces = Regex(pattern = "\\s+")
private val inline = Regex(
    pattern = """\*\*([^*\n]+)\*\*|`([^`\n]+)`|\*([^*\n]+)\*|!?\[([^]\n]+)]\(([^)\n]+)\)""",
)
