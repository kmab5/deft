package com.kmab.deft.feature.settings

/** One piece of a license text. Each block is drawn by its own composable, so no single text grows too long. */
internal sealed interface NoticeBlock {
    data class Heading(
        val text: String,
        val title: Boolean = false,
    ) : NoticeBlock

    data class Copyright(
        val text: String,
    ) : NoticeBlock

    data class Paragraph(
        val text: String,
        val indented: Boolean = false,
    ) : NoticeBlock

    data class ListItem(
        val marker: String,
        val text: String,
    ) : NoticeBlock

    data object Rule : NoticeBlock
}

/** Longest text one block may hold, close to the 24 lines per text the screen used before formatting. */
internal const val MAX_BLOCK_CHARS = 2000

private const val TITLE_MAX = 80
private const val CAPS_HEADING_MAX = 70
private const val RULE_MIN = 3
private const val WRAPPED_MAX = 100
private const val NARROW_PARAGRAPH = 50
private const val CENTERED_INDENT = 16
private const val BLOCK_INDENT = 4
private const val DEEPER_INDENT = 2
private const val WRAP_SLACK = 12
private const val TAB = "    "

// "//" source comments, with the "C-" tag and boxed "| " margin that DjVuLibre puts on its file headers.
private val lineComment = Regex("^\\s*//+(C-)? ?(\\| ?|\\+(?=-))?")
private val blockCommentStart = Regex("^\\s*/?\\*+/? ?")
private val blockCommentEnd = Regex("(\\s*\\*+/?)+\\s*$")
private val markdownHeading = Regex("^#{1,6}\\s+(.+?)\\s*#*$")
private val listItem = Regex("^(\\(?[0-9]{1,2}[.)]|\\(?[a-z]\\)|\\(?[ivx]{2,4}\\)|[-*•])\\s+(\\S.*)$")
private val year = Regex("\\b(19|20)[0-9]{2}\\b")
private val copyrightSign = Regex("\\(c\\)|©", RegexOption.IGNORE_CASE)
private val copyrightStart = Regex("^(copyright\\b|\\(c\\)|©)", RegexOption.IGNORE_CASE)
private val url = Regex("^<?https?://\\S+$")
private val columns = Regex("\\S {5,}\\S")

private class Layout(
    val width: Int,
    val baseIndent: Int,
)

/**
 * Turn a plain license text into headings, copyright lines, list items and paragraphs.
 *
 * License files are wrapped by hand at about 72 columns. A line is joined to the next one when the next
 * line's first word would not have fitted on it, which is how a wrapped line differs from a deliberate break
 * such as an address. Centred lines, lines indented further than the one before, lines laid out in columns
 * and bare URLs keep their breaks.
 */
internal fun formatNotice(text: String): List<NoticeBlock> {
    val lines = cleanLines(text)
    val layout =
        Layout(
            width = lines.filter { it.length <= WRAPPED_MAX }.maxOfOrNull { it.length } ?: 0,
            baseIndent = lines.filter { it.isNotBlank() }.minOfOrNull(::indentOf) ?: 0,
        )
    val blocks = mutableListOf<NoticeBlock>()
    paragraphs(lines).forEach { paragraph ->
        blocks += ParagraphFormatter(paragraph, layout, first = blocks.isEmpty()).format()
    }
    return blocks.flatMap(::chunked)
}

/** Remove source comment markers, tabs and trailing spaces so the text itself decides the layout. */
private fun cleanLines(text: String): List<String> {
    var inComment = false
    return text
        .removePrefix("\uFEFF")
        .lineSequence()
        .map { raw ->
            val line = raw.replace("\t", TAB).trimEnd().removeSuffix("<br>")
            val opens = line.trimStart().startsWith("/*")
            val cleaned =
                when {
                    opens || inComment -> uncommented(line)
                    else -> line.replace(lineComment, "")
                }
            inComment = (opens || inComment) && "*/" !in line
            cleaned
        }.toList()
}

private fun uncommented(line: String): String {
    val inner = line.replace(blockCommentStart, "").replace(blockCommentEnd, "")
    return if (inner.startsWith("**")) inner.trimStart('*').trimStart() else inner
}

private fun paragraphs(lines: List<String>): List<List<String>> {
    val result = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    lines.forEach { line ->
        if (line.isNotBlank()) {
            current += line
        } else if (current.isNotEmpty()) {
            result += current
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) result += current
    return result
}

private fun indentOf(line: String): Int = line.length - line.trimStart().length

private fun isRule(line: String): Boolean = line.length >= RULE_MIN && line[0] in "-=_*~" && line.all { it == line[0] }

private fun isUnderline(line: String?): Boolean = line != null && isRule(line.trim()) && line.trim()[0] in "-="

// "(c) You must" opens a clause and "Copyright Holder" opens a sentence, so the line also needs a year or a sign.
private fun isCopyright(line: String): Boolean {
    val signed = line.startsWith("copyright", ignoreCase = true) && copyrightSign.containsMatchIn(line)
    return copyrightStart.containsMatchIn(line) && (signed || year.containsMatchIn(line))
}

// One paragraph is classified by a chain of small line tests that share its lines and layout.
@Suppress("TooManyFunctions")
private class ParagraphFormatter(
    private val lines: List<String>,
    private val layout: Layout,
    private val first: Boolean,
) {
    private val blocks = mutableListOf<NoticeBlock>()
    private val plain = mutableListOf<String>()

    // A short paragraph, such as an address, says nothing about the wrap width, so the whole text decides.
    private val width =
        lines
            .maxOf { it.length }
            .let { widest -> if (widest >= NARROW_PARAGRAPH) widest else maxOf(widest, layout.width) }

    fun format(): List<NoticeBlock> {
        if (lines.size == 1 && isRule(lines[0].trim())) return listOf(NoticeBlock.Rule)
        lines.indices.forEach { index ->
            val line = lines[index].trim()
            val block = structured(index, line)
            when {
                // A rule beside text only decorates a heading.
                isRule(line) -> flush()
                block != null -> {
                    flush()
                    blocks += block
                }
                !continued(line) -> plain += lines[index]
            }
        }
        flush()
        return blocks
    }

    private fun structured(
        index: Int,
        line: String,
    ): NoticeBlock? {
        val markdown = markdownHeading.find(line)
        val item = listItem.find(line)
        val startsParagraph = blocks.isEmpty() && plain.isEmpty()
        return when {
            isRule(line) -> null
            markdown != null -> NoticeBlock.Heading(markdown.groupValues[1], title = opensNotice())
            // Only an opening line is underlined. A rule after later lines closes a box or a section.
            startsParagraph && isUnderline(lines.getOrNull(index + 1)) -> NoticeBlock.Heading(line, title = first)
            midSentence(index) -> null
            isCopyright(line) -> NoticeBlock.Copyright(line)
            isTitle(index, line) -> NoticeBlock.Heading(line, title = true)
            isCapsHeading(index, line) -> NoticeBlock.Heading(line)
            item != null -> NoticeBlock.ListItem(item.groupValues[1], item.groupValues[2])
            else -> null
        }
    }

    private fun opensNotice(): Boolean = first && blocks.isEmpty() && plain.isEmpty()

    /** A wrapped sentence can carry "(2)" or "Copyright" to the start of a line without starting anything. */
    private fun midSentence(index: Int): Boolean =
        plain.isNotEmpty() && !lines[index - 1].trimEnd().endsWith(':') && wrapped(lines[index - 1], lines[index])

    private fun endsSentence(line: String): Boolean = line.last() in ".,;:"

    private fun wordsOnly(line: String): Boolean = line.any { it.isLetter() } && line.none { it.isLowerCase() }

    private fun isTitle(
        index: Int,
        line: String,
    ): Boolean {
        val next = lines.getOrNull(index + 1)
        return opensNotice() &&
            line.length <= TITLE_MAX &&
            !endsSentence(line) &&
            !listItem.containsMatchIn(line) &&
            (next == null || !wrapped(lines[index], next))
    }

    private fun isCapsHeading(
        index: Int,
        line: String,
    ): Boolean {
        val next = lines.getOrNull(index + 1)
        // A capital line that runs on into more capitals is a disclaimer, not a heading.
        val runsOn = next != null && next.none { it.isLowerCase() } && wrapped(lines[index], next)
        val alone = lines.size == 1 || (index == 0 && !runsOn)
        return alone && wordsOnly(line) && line.length <= CAPS_HEADING_MAX && !endsSentence(line)
    }

    /** Fold a wrapped line into the list item or copyright line it continues. */
    private fun continued(line: String): Boolean {
        val last = blocks.lastOrNull().takeIf { plain.isEmpty() }
        val merged =
            when {
                last is NoticeBlock.ListItem -> last.copy(text = "${last.text} $line")
                last is NoticeBlock.Copyright && (last.text.endsWith(',') || line[0].isLowerCase()) ->
                    last.copy(text = "${last.text} $line")
                else -> null
            }
        if (merged != null) blocks[blocks.lastIndex] = merged
        return merged != null
    }

    private fun flush() {
        if (plain.isEmpty()) return
        val text = StringBuilder(plain[0].trim())
        for (index in 1 until plain.size) {
            text.append(if (wrapped(plain[index - 1], plain[index])) ' ' else '\n').append(plain[index].trim())
        }
        val indent = plain.minOf(::indentOf) - layout.baseIndent
        // Centred lines sit far to the right in the file. Only a modest indent marks a set-off block.
        blocks += NoticeBlock.Paragraph(text.toString(), indented = indent in BLOCK_INDENT until CENTERED_INDENT)
        plain.clear()
    }

    private fun wrapped(
        line: String,
        next: String,
    ): Boolean {
        val indent = indentOf(line) - layout.baseIndent
        val nextIndent = indentOf(next) - layout.baseIndent
        val word = next.trim().substringBefore(' ')
        return when {
            indent >= CENTERED_INDENT || nextIndent >= CENTERED_INDENT -> false
            nextIndent - indent >= DEEPER_INDENT -> false
            url.matches(line.trim()) || url.matches(next.trim()) -> false
            columns.containsMatchIn(line) || columns.containsMatchIn(next) -> false
            // Hand-wrapped text often breaks a word or two early, so a nearly full line counts as wrapped.
            else -> line.length + 1 + word.length > width - WRAP_SLACK
        }
    }
}

/** Split a block that is too long for one text layout at the nearest space before the limit. */
private fun chunked(block: NoticeBlock): List<NoticeBlock> =
    when (block) {
        is NoticeBlock.Paragraph -> pieces(block.text).map { block.copy(text = it) }
        is NoticeBlock.ListItem ->
            pieces(block.text).mapIndexed { index, piece ->
                block.copy(marker = if (index == 0) block.marker else "", text = piece)
            }
        is NoticeBlock.Heading -> pieces(block.text).map { block.copy(text = it) }
        is NoticeBlock.Copyright -> pieces(block.text).map { block.copy(text = it) }
        NoticeBlock.Rule -> listOf(block)
    }

private fun pieces(text: String): List<String> {
    if (text.length <= MAX_BLOCK_CHARS) return listOf(text)
    val result = mutableListOf<String>()
    var rest = text
    while (rest.length > MAX_BLOCK_CHARS) {
        val space = rest.lastIndexOfAny(charArrayOf(' ', '\n'), MAX_BLOCK_CHARS)
        val cut = if (space > 0) space else MAX_BLOCK_CHARS
        result += rest.substring(0, cut).trimEnd()
        rest = rest.substring(cut).trimStart()
    }
    if (rest.isNotEmpty()) result += rest
    return result
}
