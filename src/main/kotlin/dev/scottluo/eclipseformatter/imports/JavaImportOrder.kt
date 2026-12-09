package dev.scottluo.eclipseformatter.imports

import com.intellij.java.syntax.element.SyntaxElementTypes.JAVA_COMMENT_BIT_SET
import com.intellij.java.syntax.lexer.JavaLexer
import com.intellij.pom.java.LanguageLevel
import dev.scottluo.eclipseformatter.eclipse.EclipseJavaScanner
import dev.scottluo.eclipseformatter.eclipse.EclipseJavaScanner.Token

internal object JavaImportOrder {
    private val unicodeEscape = Regex("""\\u+([0-9a-fA-F]{4})""")
    private val licenseNotice = Regex("""\b(SPDX-License-Identifier|SPDX-FileCopyrightText|Copyright|Licensed under)\b""", RegexOption.IGNORE_CASE)

    fun organize(
        source: String,
        tags: FormatterTags?,
        removeUnused: (String) -> String,
        sortNames: (List<String>) -> List<String>,
    ): String {
        val imports = readImports(source, tags)
        if (imports.none { it.sortable }) return source
        val moduleImports = imports.filter { it.name.startsWith("module ") }
        // Spotless uses the IDE's javac to find unused imports. JDK 21 cannot parse module imports.
        val input = if (moduleImports.isEmpty()) source else StringBuilder(source).apply {
            for (declaration in moduleImports) {
                for (index in declaration.keywordStart until declaration.semicolonEnd) {
                    if (this[index] != '\n') setCharAt(index, ' ')
                }
            }
        }.toString()
        val cleaned = removeUnused(input)
        val text = if (cleaned == input) source else removeUnusedDeclarations(source, imports, cleaned)
        val retained = if (text == source) imports else readImports(text, tags)
        val runs = retained.filter { it.sortable }.groupBy { it.segment }.values
        return buildString {
            var offset = 0
            for (run in runs) {
                append(text, offset, run.first().start)
                appendSortedRun(text, run, sortNames)
                offset = run.last().end
            }
            append(text, offset, text.length)
        }
    }

    private fun removeUnusedDeclarations(source: String, imports: List<ImportDeclaration>, cleaned: String): String {
        val retained = readImports(cleaned, null).mapTo(hashSetOf()) { it.name }
        return buildString {
            var offset = 0
            for (declaration in imports.filter { it.sortable && it.name !in retained }) {
                val lineStart = source.lastIndexOf('\n', declaration.keywordStart - 1) + 1
                val lineEnd = source.indexOf('\n', declaration.end).let { if (it < 0) source.length else it }
                val ownLine = source.substring(lineStart, declaration.keywordStart).isBlank()
                val endsLine = source.substring(declaration.end, lineEnd).isBlank()
                val hasLeading = declaration.start < declaration.keywordStart
                val comments = declaration.comments
                if (ownLine && endsLine && !hasLeading && comments.isEmpty()) {
                    append(source, offset, maxOf(lineStart, offset))
                    offset = minOf(lineEnd + 1, source.length)
                    continue
                }

                val hasComments = hasLeading || comments.isNotEmpty()
                val indent = if (ownLine) source.substring(lineStart, declaration.keywordStart) else ""
                val prefixEnd = if (ownLine) lineStart else declaration.keywordStart
                append(source, offset, maxOf(prefixEnd, offset))
                if (!ownLine) {
                    while (lastOrNull() == ' ' || lastOrNull() == '\t') deleteCharAt(lastIndex)
                }
                if (comments.isNotEmpty()) {
                    if (!ownLine) append('\n')
                    for ((index, comment) in comments.withIndex()) {
                        if (index != 0) append('\n')
                        append(indent).append(source, comment.first, comment.last + 1)
                    }
                }
                // Leave a blank line so an orphaned comment stays separate from the next import.
                if (hasComments) {
                    if (comments.isNotEmpty() || !ownLine) append('\n')
                    if (declaration.end < source.length && !(endsLine && lineEnd < source.length)) append('\n')
                }
                offset = if (endsLine) lineEnd else declaration.end
            }
            append(source, offset, source.length)
        }
    }

    private fun StringBuilder.appendSortedRun(
        source: String,
        imports: List<ImportDeclaration>,
        sortNames: (List<String>) -> List<String>,
    ) {
        val byName = imports.groupBy { it.name }
        val orderedNames = sortNames(byName.keys.toList())
        check(orderedNames.filter { it.isNotEmpty() }.toSet() == byName.keys) {
            "Import sorting did not preserve every declaration"
        }
        val orderedImports = orderedNames.flatMap { name ->
            if (name.isEmpty()) {
                listOf(null)
            } else {
                val matches = byName.getValue(name)
                matches.take(1) + matches.drop(1).filter { it.start < it.keywordStart || it.comments.isNotEmpty() }
            }
        }

        orderedImports.joinTo(this, "\n") { declaration ->
            declaration?.let { source.substring(it.start, it.end) }.orEmpty()
        }
        if (orderedImports.last()?.endsWithLineComment == true) {
            val end = imports.last().end
            val lineEnd = source.indexOf('\n', end).takeIf { it >= 0 } ?: source.length
            if (source.substring(end, lineEnd).isNotBlank()) {
                append('\n')
            }
        }
    }

    private fun readImports(source: String, tags: FormatterTags?): List<ImportDeclaration> = buildList {
        val lexer = EclipseJavaScanner(source)
        var segment = 0
        var enabled = true
        fun readTag(): Boolean {
            val state = tags?.enabledAfter(lexer.text()) ?: return false
            segment++
            enabled = state
            return true
        }

        var firstLeadingComment: Int? = null
        var afterCodeOnSameLine = false
        var inPreamble = true
        var inLicenseHeader = false
        var breaks = 0
        while (lexer.token != null && lexer.token != Token.IMPORT) {
            when (lexer.token) {
                Token.SPACE -> {
                    breaks += lineBreaks(lexer.text())
                    afterCodeOnSameLine = afterCodeOnSameLine && breaks == 0
                    if (breaks > 1) {
                        firstLeadingComment = null
                        inLicenseHeader = false
                    }
                }
                Token.COMMENT, Token.LINE_COMMENT -> {
                    if (inPreamble && licenseNotice.containsMatchIn(lexer.text())) {
                        inLicenseHeader = true
                    }
                    if (readTag() || inLicenseHeader) {
                        firstLeadingComment = null
                    } else if (!afterCodeOnSameLine && firstLeadingComment == null) {
                        firstLeadingComment = lexer.start
                    }
                }
                else -> {
                    firstLeadingComment = null
                    afterCodeOnSameLine = true
                    inPreamble = false
                    inLicenseHeader = false
                }
            }
            if (lexer.token != Token.SPACE) breaks = 0
            lexer.advance()
        }

        var start = firstLeadingComment ?: lexer.start
        while (lexer.token == Token.IMPORT) {
            val importSegment = segment
            var sortable = enabled
            val keywordStart = lexer.start
            val comments = mutableListOf<IntRange>()
            val tokens = mutableListOf<String>()
            lexer.advance()
            while (lexer.token != Token.SEMICOLON) {
                when (checkNotNull(lexer.token) { "Unterminated import declaration" }) {
                    Token.SPACE -> Unit
                    Token.COMMENT, Token.LINE_COMMENT -> {
                        comments.add(lexer.start until lexer.end)
                        if (readTag()) sortable = false
                    }
                    else -> tokens.add(lexer.decodedText())
                }
                lexer.advance()
            }

            val name = importName(tokens)
            if (name.startsWith("module ")) {
                sortable = false
                segment++
            }
            val semicolonEnd = lexer.end
            var end = semicolonEnd
            var nextLeadingComment: Int? = null
            var sameLine = true
            var endsWithLineComment = false
            breaks = 0
            lexer.advance()
            while (lexer.token == Token.SPACE || lexer.token == Token.COMMENT || lexer.token == Token.LINE_COMMENT) {
                if (lexer.token == Token.SPACE) {
                    breaks += lineBreaks(lexer.text())
                    sameLine = sameLine && breaks == 0
                    if (breaks > 1 && nextLeadingComment != null) {
                        nextLeadingComment = null
                        segment++
                    }
                } else {
                    breaks = 0
                    val tag = readTag()
                    if (sameLine) {
                        end = lexer.end
                        comments.add(lexer.start until end)
                        endsWithLineComment = lexer.token == Token.LINE_COMMENT
                        if (tag) sortable = false
                        sameLine = lineBreaks(lexer.text()) == 0
                    } else if (tag) {
                        nextLeadingComment = null
                    } else if (nextLeadingComment == null) {
                        nextLeadingComment = lexer.start
                    }
                }
                lexer.advance()
            }

            add(
                ImportDeclaration(
                    name = name,
                    start = start,
                    keywordStart = keywordStart,
                    semicolonEnd = semicolonEnd,
                    end = end,
                    comments = comments,
                    endsWithLineComment = endsWithLineComment,
                    segment = importSegment,
                    sortable = sortable,
                ),
            )
            start = nextLeadingComment ?: lexer.start
        }
    }

    private fun decodeEscapes(text: String): String = if ('\\' in text) {
        unicodeEscape.replace(text) { it.groupValues[1].toInt(16).toChar().toString() }
    } else {
        text
    }

    private fun lineBreaks(text: CharSequence): Int = if ('\\' in text) {
        decodeEscapes(text.toString()).replace("\r\n", "\n").count { it == '\n' || it == '\r' }
    } else {
        text.count { it == '\n' }
    }

    private fun importName(tokens: List<String>): String {
        val modifier = tokens.firstOrNull()
        return if (modifier == "static" || (modifier == "module" && tokens.getOrNull(1) != ".")) {
            modifier + " " + tokens.drop(1).joinToString("")
        } else {
            tokens.joinToString("")
        }
    }

    private data class ImportDeclaration(
        val name: String,
        val start: Int,
        val keywordStart: Int,
        val semicolonEnd: Int,
        val end: Int,
        val comments: List<IntRange>,
        val endsWithLineComment: Boolean,
        val segment: Int,
        val sortable: Boolean,
    )
}

internal data class FormatterTags(val disabling: String?, val enabling: String?) {
    fun trimEnabledLines(source: String, trim: (String) -> String): String {
        if (disabling == null || disabling !in source) return trim(source)

        val lexer = JavaLexer(LanguageLevel.HIGHEST)
        lexer.start(source)
        return buildString {
            var offset = 0
            var protectedStart: Int? = null
            fun appendProtected(until: Int) {
                val start = protectedStart ?: return
                append(trim(source.substring(offset, start)))
                append(source, start, until)
                offset = until
                protectedStart = null
            }

            while (lexer.getTokenType() != null) {
                if (lexer.getTokenType() in JAVA_COMMENT_BIT_SET) {
                    when (enabledAfter(lexer.getTokenSequence())) {
                        false -> if (protectedStart == null) {
                            val lineStart = source.lastIndexOf('\n', lexer.getTokenStart() - 1) + 1
                            protectedStart = maxOf(offset, lineStart)
                        }
                        true -> if (protectedStart != null) {
                            val lineEnd = source.indexOf('\n', lexer.getTokenEnd() - 1)
                            appendProtected(if (lineEnd < 0) source.length else lineEnd + 1)
                        }
                        null -> Unit
                    }
                }
                lexer.advance()
            }
            appendProtected(source.length)
            append(trim(source.substring(offset)))
        }
    }

    fun enabledAfter(comment: CharSequence?): Boolean? {
        if (comment == null) return null
        val disabledAt = disabling?.let { comment.lastIndexOf(it) } ?: -1
        val enabledAt = enabling?.let { comment.lastIndexOf(it) } ?: -1
        return when {
            disabledAt > enabledAt -> false
            enabledAt > disabledAt -> true
            else -> null
        }
    }
}
