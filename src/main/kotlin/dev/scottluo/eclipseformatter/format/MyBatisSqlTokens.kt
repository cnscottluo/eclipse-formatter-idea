package dev.scottluo.eclipseformatter.format

import java.util.Locale

internal enum class SqlTokenKind { WORD, SYMBOL, VALUE, COMMENT, XML_BOUNDARY }

internal data class SqlToken(val text: String, val kind: SqlTokenKind, val gap: String) {
    val key: String = if (kind == SqlTokenKind.WORD || kind == SqlTokenKind.SYMBOL) {
        text.uppercase(Locale.ROOT)
    } else {
        ""
    }
    val isCdata: Boolean get() = kind == SqlTokenKind.XML_BOUNDARY && text.startsWith("<![CDATA[")
    val isXmlTrivia: Boolean get() = kind == SqlTokenKind.XML_BOUNDARY && !isCdata
    val isComment: Boolean get() = kind == SqlTokenKind.COMMENT || isXmlTrivia
    val isLineComment: Boolean get() = kind == SqlTokenKind.COMMENT && !text.startsWith("/*")
}

internal data class SqlText(val tokens: List<SqlToken>, val trailingSpace: String)

internal class UnsupportedMapperSql : RuntimeException()

internal fun tokenizeSql(text: String, xml: Boolean = true): SqlText {
    val tokens = mutableListOf<SqlToken>()
    var cursor = 0
    while (cursor < text.length) {
        val gapStart = cursor
        while (cursor < text.length && text[cursor].isSqlSpace()) {
            cursor++
        }
        val gap = text.substring(gapStart, cursor)
        if (cursor == text.length) {
            return SqlText(tokens, gap)
        }
        val markup = if (xml && text[cursor] == '<') xmlMarkup.matchAt(text, cursor) else null
        val literalStart = specialLiteralStart.matchAt(text, cursor)
        val blockComment = text.startsWith("/*", cursor)
        val end = when {
            markup != null -> markup.range.last + 1
            literalStart != null -> specialLiteralEnd(text, literalStart)
            blockComment -> blockCommentEnd(text, cursor)
            else -> (sqlToken.matchAt(text, cursor) ?: throw UnsupportedMapperSql()).range.last + 1
        }
        val value = text.substring(cursor, end)
        val kind = when {
            markup != null -> SqlTokenKind.XML_BOUNDARY
            literalStart != null -> SqlTokenKind.VALUE
            value.startsWith("--") || value.startsWith("/*") ||
                (value.startsWith("#") && !value.startsWith("#{")) -> SqlTokenKind.COMMENT
            value.startsWith("#{") || value.startsWith("\${") || value.startsWith("&") ||
                value.first() in "'\"`[" -> SqlTokenKind.VALUE
            value.first().isLetterOrDigit() || value.first() == '_' -> SqlTokenKind.WORD
            else -> SqlTokenKind.SYMBOL
        }
        if (xml && kind == SqlTokenKind.VALUE && value.startsWith("&") && value !in comparisonEntities) {
            throw UnsupportedMapperSql()
        }
        if (xml && markup == null && xmlMarkupStart.containsMatchIn(value)) {
            throw UnsupportedMapperSql()
        }
        val protected = kind == SqlTokenKind.COMMENT || kind == SqlTokenKind.VALUE && value.first() in "'\"`["
        if (xml && protected && sensitiveEntity.containsMatchIn(value)) {
            throw UnsupportedMapperSql()
        }
        tokens += SqlToken(value, kind, gap)
        cursor = end
    }
    return SqlText(tokens, "")
}

private val specialLiteralStart = Regex("""(?:[nN]?[qQ]'[^\s]|\$(?:[\p{L}_][\p{L}\p{N}_]*)?\$)""")

private fun specialLiteralEnd(text: String, opening: MatchResult): Int {
    val start = opening.range.last + 1
    val marker = opening.value
    val closing = if (marker.startsWith('$')) {
        marker
    } else {
        val delimiter = marker.last()
        "${pairedDelimiters[delimiter] ?: delimiter}'"
    }
    val end = text.indexOf(closing, start)
    if (end < 0) {
        throw UnsupportedMapperSql()
    }
    return end + closing.length
}

private fun blockCommentEnd(text: String, start: Int): Int {
    var depth = 1
    var cursor = start + 2
    while (cursor < text.lastIndex) {
        when {
            text.startsWith("/*", cursor) -> {
                depth++
                cursor += 2
            }
            text.startsWith("*/", cursor) -> {
                depth--
                cursor += 2
                if (depth == 0) return cursor
            }
            else -> cursor++
        }
    }
    throw UnsupportedMapperSql()
}

private val pairedDelimiters = mapOf('[' to ']', '{' to '}', '<' to '>', '(' to ')')

private fun Char.isSqlSpace(): Boolean = this == ' ' || this == '\t' || this == '\n' || this == '\r'

private val comparisonEntities = setOf("&lt;", "&gt;", "&amp;")
private val sensitiveEntity = Regex(
    """&(?:apos|quot|#0*(?:10|13|34|39|42|45|47|91|93)|#[xX]0*(?:[aAdD]|22|27|2[aAdDfF]|5[bBdD]));""",
)
private val xmlMarkupStart = Regex("""<(?:!\[CDATA\[|!--|\?)""")
private val xmlMarkup = Regex("""(?:<!\[CDATA\[[\s\S]*?]]>|<!--[\s\S]*?-->|<\?[\s\S]*?\?>)""")
// Possessive repetitions keep long quoted values and placeholders off the regex backtracking stack.
private val sqlToken = Regex(
    """(?:--[^\r\n]*(?=[\r\n])|""" +
        """\#(?!\{)[^\r\n]*(?=[\r\n])|[#$]\{(?:\\[\s\S]|[^}\\])*+}|""" +
        """'(?:''|\\[\s\S]|[^'\\])*+'|"(?:""|\\[\s\S]|[^"\\])*+"|""" +
        """`(?:``|\\[\s\S]|[^`\\])*+`|\[(?:]]|[^\]])*+]|&(?:\w+|\#[xX]?\w+);|""" +
        """[\p{L}\p{N}_][\p{L}\p{N}_$]*|(?!/\*|--)[.,()=+*/%<>!~^|:?;@\\-])""",
)
