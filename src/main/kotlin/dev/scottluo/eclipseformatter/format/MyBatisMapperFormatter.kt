package dev.scottluo.eclipseformatter.format

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.TextRange
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlComment
import com.intellij.psi.xml.XmlFile
import com.intellij.psi.xml.XmlTag

internal val XmlFile.myBatisMapper: XmlTag?
    get() = rootTag?.takeIf {
        it.name == "mapper" && !it.getAttributeValue("namespace").isNullOrBlank()
    }

internal data class MapperEdit(val range: TextRange, val text: String)

internal data class MapperFormatting(
    val edits: List<MapperEdit>,
    val skippedIds: List<String>,
)

private val mapperSqlTags = setOf("select", "insert", "update", "delete")
internal val xmlLanguageDrivers = setOf("XML", "org.apache.ibatis.scripting.xmltags.XMLLanguageDriver")

internal fun formatMapper(mapper: XmlTag, source: CharSequence): MapperFormatting {
    val edits = mutableListOf<MapperEdit>()
    val skipped = mutableListOf<String>()
    val tags = mapper.subTags
    val fragments = tags.asSequence()
        .filter { it.name == "sql" }
        .groupBy { it.getAttributeValue("id") }
    val namespace = mapper.getAttributeValue("namespace")
    val safeInclude: (String?) -> Boolean = { refid ->
        val fragment = fragments[refid?.removePrefix("$namespace.")]?.singleOrNull()
        val text = fragment?.value?.text.orEmpty()
        fragment != null && fragment.subTags.isEmpty() && text.firstOrNull()?.isWhitespace() == true &&
            text.lastOrNull()?.isWhitespace() == true && !text.contains("<!")
    }
    for ((index, tag) in tags.withIndex()) {
        ProgressManager.checkCanceled()
        addDefinitionSpacing(tags.getOrNull(index - 1), tag, source, edits)
        // Other mappers can include this fragment in whitespace-sensitive trims.
        if (tag.name !in mapperSqlTags || tag.isEmpty) {
            continue
        }
        val range = tag.value.textRange
        try {
            if (PsiTreeUtil.hasErrorElements(tag) || !tag.usesXmlDriver()) {
                throw UnsupportedMapperSql()
            }
            val body = readBody(tag, source, safeInclude)
            val formatted = formatSqlBody(body)
            if (formatted != range.subSequence(source).toString()) {
                edits += MapperEdit(range, formatted)
            }
        } catch (_: UnsupportedMapperSql) {
            skipped += tag.getAttributeValue("id") ?: tag.name
        }
    }
    return MapperFormatting(edits, skipped)
}

private fun addDefinitionSpacing(
    previous: XmlTag?,
    next: XmlTag,
    source: CharSequence,
    edits: MutableList<MapperEdit>,
) {
    val start = previous?.textRange?.endOffset ?: next.parentTag?.value?.textRange?.startOffset ?: return
    val comments = generateSequence(next.prevSibling) { it.prevSibling }
        .takeWhile { it.textRange.startOffset >= start }
        .filterIsInstance<XmlComment>()
        .map { it.textRange }
        .toList().asReversed()
    val gapStarts = listOf(start) + comments.map { it.endOffset }
    val gapEnds = comments.map { it.startOffset } + next.textRange.startOffset
    val gaps = gapStarts.zip(gapEnds, ::TextRange)
    if (gaps.any { gap -> gap.subSequence(source).any { it !in " \t\r\n" } }) {
        return
    }

    var needsBlankLine = true
    for ((index, gap) in gaps.withIndex()) {
        val whitespace = gap.subSequence(source).toString()
        // Keep comments on the previous definition's closing line attached to it.
        if (previous != null && needsBlankLine && index < comments.size && '\n' !in whitespace) {
            continue
        }
        val indent = whitespace.substringAfterLast('\n', "    ")
        val formatted = (if (needsBlankLine) "\n\n" else "\n") + indent
        if (formatted != whitespace) {
            edits += MapperEdit(gap, formatted)
        }
        needsBlankLine = false
    }
}

private fun XmlTag.usesXmlDriver(): Boolean =
    getAttributeValue("lang")?.let { it in xmlLanguageDrivers } ?: true

internal data class MapperBody(
    val text: List<String>,
    val tags: List<MapperTag>,
)

internal data class MapperTag(
    val name: String,
    val opening: String,
    val closing: String,
    val raw: String,
    val body: MapperBody?,
    val attributes: Map<String, String> = emptyMap(),
    val includeHasSafeBoundaries: Boolean = false,
)

private fun readBody(
    parent: XmlTag,
    source: CharSequence,
    safeInclude: (String?) -> Boolean,
): MapperBody {
    val text = mutableListOf<String>()
    val tags = mutableListOf<MapperTag>()
    val parentBody = parent.value.textRange
    var offset = parentBody.startOffset
    for (tag in parent.subTags) {
        val range = tag.textRange
        text += source.subSequence(offset, range.startOffset).toString()
        val raw = range.subSequence(source).toString()
        if (tag.name == "include" || tag.isEmpty) {
            tags += MapperTag(
                tag.name,
                raw,
                "",
                raw,
                null,
                includeHasSafeBoundaries = tag.name == "include" && safeInclude(tag.getAttributeValue("refid")),
            )
        } else {
            val bodyRange = tag.value.textRange
            tags += MapperTag(
                tag.name,
                source.subSequence(range.startOffset, bodyRange.startOffset).toString(),
                source.subSequence(bodyRange.endOffset, range.endOffset).toString(),
                raw,
                readBody(tag, source, safeInclude),
                tag.attributes.associate { it.name to it.value.orEmpty() },
            )
        }
        offset = range.endOffset
    }
    text += source.subSequence(offset, parentBody.endOffset).toString()
    return MapperBody(text, tags)
}
