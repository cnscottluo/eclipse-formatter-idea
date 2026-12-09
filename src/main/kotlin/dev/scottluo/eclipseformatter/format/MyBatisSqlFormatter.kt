package dev.scottluo.eclipseformatter.format

internal fun formatSqlBody(body: MapperBody): String {
    val sql = body.text.singleOrNull()?.trim()
    if (sql != null && sql.startsWith("<![CDATA[") && sql.indexOf("]]>") == sql.length - 3) {
        val content = sql.substring(9, sql.length - 3)
        val command = tokenizeSql(content, xml = false).tokens.firstOrNull { !it.isComment }?.key
        if (command in statementStarts) {
            val formatted = MyBatisSqlFormatter(bodyIndent = 3, xml = false).format(MapperBody(listOf(content), emptyList()))
            return "\n${indent(2)}<![CDATA[$formatted]]>\n${indent(1)}"
        }
    }
    return MyBatisSqlFormatter().format(body)
}

private enum class Clause { NONE, LIST, SET_LIST, CTE_LIST, CTE_TAIL, VALUES_LIST, WINDOW_LIST, PREDICATE, JOIN_CONDITION, UNKNOWN }

private enum class Block { INLINE, DISTINCT_ON, SUBQUERY, CTE_BODY, CONDITION, WINDOW, SHORT_CASE, LONG_CASE }

private data class SqlContext(
    val base: Int,
    val clause: Clause = Clause.NONE,
    val block: SqlBlock? = null,
    val between: Boolean = false,
    val merge: Boolean = false,
) {
    val condition: Boolean get() = clause == Clause.PREDICATE || clause == Clause.JOIN_CONDITION
    val list: Boolean get() = clause in listClauses
}

private class SqlBlock(
    val kind: Block,
    val column: Int,
    val previous: SqlContext,
)

private class MyBatisSqlFormatter(private val bodyIndent: Int = 2, private val xml: Boolean = true) {
    private val output = StringBuilder()
    private var context = SqlContext(bodyIndent)
    private var minimumIndent = bodyIndent
    private var lineIndent = bodyIndent
    private var nextLine: Int? = bodyIndent
    private var trimDepth = 0

    fun format(body: MapperBody): String {
        if (body.tags.isEmpty() && body.text.single().isBlank()) {
            return body.text.single()
        }
        render(body)
        if (context.block != null || context.between) {
            throw UnsupportedMapperSql()
        }
        return output.append('\n').append(indent(bodyIndent - 1)).toString()
    }

    private fun render(body: MapperBody, choose: Boolean = false) {
        val segments = body.text.map { tokenizeSql(it, xml) }
        val branchClauses = if (choose) mutableSetOf<Clause>() else null
        val entry = context
        var hasOtherwise = false
        for ((index, segment) in segments.withIndex()) {
            if (choose && segment.tokens.any { !it.isXmlTrivia }) {
                throw UnsupportedMapperSql()
            }
            val tag = body.tags.getOrNull(index)
            renderTokens(segment.tokens, tag)
            if (tag == null) continue
            if (trimDepth > 0 && segment.tokens.lastOrNull()?.key in booleanOperators &&
                segment.trailingSpace.isEmpty()
            ) {
                throw UnsupportedMapperSql()
            }
            if (segment.tokens.lastOrNull()?.isLineComment == true && tag.name == "include") {
                throw UnsupportedMapperSql()
            }
            val previousTag = if (choose) null else body.tags.getOrNull(index - 1)
            val right = segments[index + 1]
            checkXmlBoundary(segment, tag, right, previousTag)
            if (!choose && (right.tokens.any { !it.isXmlTrivia } || index + 1 < body.tags.size) &&
                !right.hasLeadingSqlNewline() && tag.mayEndWithTrimmedLineComment()
            ) {
                throw UnsupportedMapperSql()
            }
            if (branchClauses != null) {
                if (tag.name !in chooseBranches || hasOtherwise) {
                    throw UnsupportedMapperSql()
                }
                context = entry
                branchClauses += renderBlock(tag, minimumIndent, entry).clause
                hasOtherwise = tag.name == "otherwise"
                nextLine = minimumIndent
            } else {
                renderTag(tag)
            }
        }
        if (branchClauses != null) {
            if (!hasOtherwise) {
                branchClauses += entry.clause
            }
            context = entry.copy(clause = branchClauses.singleOrNull() ?: Clause.UNKNOWN)
        }
    }

    private fun SqlText.hasLeadingSqlNewline(): Boolean {
        for (token in tokens) {
            if (token.gap.any { it == '\n' || it == '\r' }) return true
            if (!token.isXmlTrivia) return false
        }
        return trailingSpace.any { it == '\n' || it == '\r' }
    }

    // A trim removes a trailing line break before appending its SQL to the parent.
    private fun MapperTag.mayEndWithTrimmedLineComment(): Boolean {
        val content = body ?: return false
        if (name in trimmingTags) return content.mayEndWithLineComment()
        if (name == "choose") return content.tags.any { it.mayEndWithTrimmedLineComment() }
        return content.text.last().all { it == ' ' || it == '\t' } &&
            content.tags.lastOrNull()?.mayEndWithTrimmedLineComment() == true
    }

    private fun MapperBody.mayEndWithLineComment(): Boolean {
        for (index in text.indices.reversed()) {
            val last = tokenizeSql(text[index], xml).tokens.asReversed().firstNotNullOfOrNull { token ->
                when {
                    token.isXmlTrivia -> null
                    token.isCdata -> tokenizeSql(token.text.substring(9, token.text.length - 3), xml = false).tokens.lastOrNull()
                    else -> token
                }
            }
            if (last != null) return last.isLineComment
            val child = tags.getOrNull(index - 1) ?: continue
            if (child.name == "include" || child.body?.mayEndWithLineComment() == true) return true
        }
        return false
    }

    private fun renderTokens(tokens: List<SqlToken>, followingTag: MapperTag?) {
        val moreXml = followingTag != null
        var selectHeader = false
        var previousKey: String? = null
        var firstCteName: Int? = null
        for ((index, token) in tokens.withIndex()) {
            val previous = tokens.getOrNull(index - 1)
            val next = tokens.getOrNull(index + 1)
            val key = token.key
            val modifier = selectHeader && key in selectModifiers
            val distinctOn = selectHeader && previousKey == "DISTINCT" && key == "ON"
            val opensDistinctOn = selectHeader && previousKey == "ON" && key == "("
            val closesDistinctOn = key == ")" && currentBlock() == Block.DISTINCT_ON
            val commentBeforeCte = context.clause == Clause.CTE_LIST && nextLine == listIndent() && token.isComment
            var startsList = false
            if ((modifier || distinctOn || opensDistinctOn) && previous?.isLineComment != true) {
                nextLine = null
            }
            when {
                index == firstCteName -> breakAt(listIndent())
                distinctOn -> Unit
                key == "(" -> openParenthesis(previous, tokens, index, followingTag, opensDistinctOn)
                key == ")" -> closeParenthesis()
                currentBlock() == Block.WINDOW && isWindowClause(key, next) -> breakAt(context.base)
                key == "CASE" && previous?.key != "." -> openCase(tokens, index, moreXml)
                key == "END" && currentBlock() in caseBlocks && previous?.key != "." -> closeCase()
                key in caseBranches && currentBlock() == Block.LONG_CASE && previous?.key != "." -> breakAt(context.base)
                key == "BETWEEN" && context.condition && previous?.key != "." -> {
                    context = context.copy(between = true)
                }
                key == "AND" && context.between && previous?.key != "." -> {
                    context = context.copy(between = false)
                }
                key in booleanOperators && context.condition && previous?.key != "." -> breakAt(conditionIndent())
                key == "WITH" && hasQueryClauses() && previous?.key != "." -> {
                    firstCteName = cteNameIndex(tokens, index + 1, allowRecursive = true)
                    val dynamicCte = moreXml && tokens.drop(index + 1).all { it.isComment || it.key == "RECURSIVE" }
                    setClause(if (firstCteName != null || dynamicCte) Clause.CTE_LIST else Clause.NONE)
                }
                hasQueryClauses() && previousKey != "." -> startsList = renderClause(tokens, index, previousKey)
            }
            writeToken(token, previous)
            if (!token.isComment) {
                selectHeader = (key == "SELECT" && startsList) || modifier || distinctOn
                previousKey = key
            }
            if (startsList || modifier || closesDistinctOn || commentBeforeCte || (key == "," && context.list)) {
                nextLine = listIndent()
            }
            if (key == "," && context.clause == Clause.CTE_TAIL && cteNameIndex(tokens, index + 1) != null) {
                context = context.copy(clause = Clause.CTE_LIST)
                nextLine = listIndent()
            }
            if (key == "(" && currentBlock() in multilineParentheses) {
                nextLine = context.base
            }
            if (token.isLineComment) {
                nextLine = tagIndent()
            } else if (next?.kind == SqlTokenKind.XML_BOUNDARY && next.gap.isEmpty()) {
                nextLine = null
            }
        }
    }

    private fun renderClause(tokens: List<SqlToken>, index: Int, previous: String?): Boolean {
        val key = tokens[index].key
        val next = tokens.subList(index + 1, tokens.size).firstOrNull { !it.isComment }?.key
        when {
            context.clause in cteClauses && isCteTail(key, next, previous) -> {
                setClause(Clause.CTE_TAIL, extraIndent = 1)
            }
            key == "SET" && context.clause == Clause.CTE_TAIL -> Unit
            key == "SELECT" || key == "SET" -> {
                val extraIndent = if (context.merge && key == "SET") 1 else 0
                setClause(if (key == "SET") Clause.SET_LIST else Clause.LIST, extraIndent)
                return true
            }
            key == "VALUES" && context.clause !in expressionClauses -> {
                setClause(Clause.VALUES_LIST, extraIndent = if (context.merge) 1 else 0)
                return true
            }
            key == "VALUES" -> Unit
            key == "UPDATE" && previous == "KEY" && tokens.getOrNull(index - 2)?.key == "DUPLICATE" -> {
                context = context.copy(clause = Clause.SET_LIST)
            }
            key == "WINDOW" && tokens.getOrNull(index + 2)?.key == "AS" -> {
                setClause(Clause.WINDOW_LIST)
                return true
            }
            key == "MERGE" -> {
                setClause(Clause.NONE)
                context = context.copy(merge = true)
            }
            context.merge && key in mergeClauses || key in dmlStarts && context.clause in cteClauses -> setClause(Clause.NONE)
            key == "BY" && previous in listPrefixes -> {
                context = context.copy(clause = Clause.LIST, between = false)
                return true
            }
            key in listPrefixes && next == "BY" -> setClause(Clause.NONE)
            key in predicateClauses -> setClause(Clause.PREDICATE)
            key == "ON" && next in upsertKeywords -> setClause(Clause.NONE)
            key == "ON" -> setClause(Clause.JOIN_CONDITION, extraIndent = 1)
            key == "FROM" && previous in inlineFromPrefixes -> Unit
            isJoinStart(tokens, index, previous) || key in clauseStarts -> setClause(Clause.NONE)
        }
        return false
    }

    private fun setClause(clause: Clause, extraIndent: Int = 0) {
        val base = maxOf(context.base, minimumIndent)
        breakAt(base + extraIndent)
        context = context.copy(base = base, clause = clause, between = false)
    }

    private fun openParenthesis(
        previous: SqlToken?,
        tokens: List<SqlToken>,
        index: Int,
        followingTag: MapperTag?,
        distinctOn: Boolean,
    ) {
        val column = maxOf(nextLine ?: lineIndent, minimumIndent)
        val next = tokens.subList(index + 1, tokens.size).firstOrNull { !it.isComment }?.key
        when {
            distinctOn -> openBlock(Block.DISTINCT_ON, column, column)
            context.clause == Clause.CTE_LIST && followsCteHeader(tokens, index) -> {
                openBlock(Block.CTE_BODY, column, column + 1)
            }
            context.clause == Clause.WINDOW_LIST && previous?.key == "AS" -> {
                openBlock(Block.WINDOW, column, column + 1)
            }
            next == "SELECT" || next == "WITH" || next == "VALUES" && previous?.key in valuesSubqueryPrefixes ||
                next == null && followingTag?.startsQuery() == true -> {
                openBlock(Block.SUBQUERY, column, column + 1)
            }
            previous?.key == "OVER" && shouldExpandWindow(tokens, index) -> openBlock(Block.WINDOW, column, column + 1)
            (context.condition || context.clause == Clause.LIST && previous?.key == "NOT") &&
                previous?.key in conditionStarts && hasBooleanGroup(tokens, index, followingTag != null) -> {
                openBlock(Block.CONDITION, column, column + 1, Clause.PREDICATE)
            }
            else -> openBlock(Block.INLINE, column, column)
        }
    }

    private fun MapperTag.startsQuery(): Boolean {
        val content = body ?: return false
        if (name == "choose") {
            return content.tags.isNotEmpty() && content.tags.all { it.startsQuery() }
        }
        if (name != "if" && name !in chooseBranches) return false
        val first = tokenizeSql(content.text.first(), xml).tokens.firstOrNull { !it.isComment }
        return if (first == null) content.tags.firstOrNull()?.startsQuery() == true else first.key in queryStarts
    }

    private fun closeParenthesis() {
        val block = context.block ?: throw UnsupportedMapperSql()
        if (block.kind in caseBlocks) {
            throw UnsupportedMapperSql()
        }
        if (block.kind in multilineParentheses) {
            breakAt(block.column)
        }
        context = block.previous
    }

    private fun openCase(tokens: List<SqlToken>, start: Int, moreXml: Boolean) {
        val column = maxOf(nextLine ?: lineIndent, minimumIndent)
        val expanded = shouldExpandCase(tokens, start, moreXml) ?: return
        if (expanded) {
            openBlock(Block.LONG_CASE, column, column + 1, Clause.PREDICATE)
        } else {
            openBlock(Block.SHORT_CASE, column, column)
        }
    }

    private fun closeCase() {
        val block = checkNotNull(context.block)
        if (block.kind == Block.LONG_CASE) {
            breakAt(block.column)
        }
        context = block.previous
    }

    private fun openBlock(kind: Block, column: Int, base: Int, clause: Clause = Clause.NONE) {
        val block = SqlBlock(kind, column, context)
        context = SqlContext(base, clause, block)
    }

    private fun renderTag(tag: MapperTag) {
        val outer = context
        val tagIndent = maxOf(minimumIndent, if (tag.name == "where") outer.base else nextLine ?: tagIndent())
        breakAt(tagIndent)
        when (tag.name) {
            "include" -> {
                write(tag.raw)
                context = context.copy(clause = Clause.UNKNOWN)
            }
            "bind" -> write(tag.raw)
            "if" -> {
                val inner = renderBlock(tag, tagIndent, outer)
                if (inner.clause != outer.clause) {
                    context = outer.copy(clause = Clause.UNKNOWN)
                }
            }
            "choose" -> context = renderBlock(tag, tagIndent, outer, choose = true)
            "where" -> {
                renderTrim(tag, tagIndent, Clause.PREDICATE)
                context = outer.copy(clause = Clause.PREDICATE, between = false)
            }
            "set" -> {
                renderTrim(tag, tagIndent, Clause.SET_LIST)
                context = outer.copy(clause = Clause.SET_LIST, between = false)
            }
            "trim" -> renderCustomTrim(tag, tagIndent)
            "foreach" -> renderBlock(
                tag,
                tagIndent,
                SqlContext(tagIndent + 1, if (outer.list) outer.clause else Clause.NONE),
            )
            "selectKey" -> {
                if (tag.attributes["lang"]?.let { it !in xmlLanguageDrivers } == true) {
                    throw UnsupportedMapperSql()
                }
                renderBlock(tag, tagIndent, SqlContext(tagIndent + 1))
            }
            else -> throw UnsupportedMapperSql()
        }
        nextLine = tagIndent()
    }

    private fun renderCustomTrim(tag: MapperTag, tagIndent: Int) {
        val prefix = tag.attributes["prefix"].orEmpty().trim().uppercase()
        val overridePatterns = overrideAttributes.flatMap { tag.attributes[it].orEmpty().split('|') }
        val prefixKeyword = prefix.substringBefore(' ')
        val clause = when {
            prefixKeyword in conditionStarts -> Clause.PREDICATE
            prefix == "SET" -> Clause.SET_LIST
            overridePatterns.any { it.trim().uppercase() in booleanOperators } -> Clause.PREDICATE
            else -> context.clause
        }
        val customPattern = overridePatterns.any { it.isNotEmpty() && it.uppercase() !in simpleOverrides }
        val spacedPrefix = tag.attributes["prefixOverrides"].orEmpty().split('|').any {
            it.uppercase() in spacedBooleanPrefixes
        }
        // A dynamic child can supply the space required by a prefix override.
        if (customPattern || spacedPrefix && tag.body?.splitsBooleanPrefix() == true) {
            write(tag.raw)
        } else {
            renderTrim(tag, tagIndent, clause)
        }
        if (prefix == "WHERE" || prefix == "SET") {
            context = context.copy(clause = clause, between = false)
        }
    }

    private fun MapperBody.splitsBooleanPrefix(): Boolean =
        text.any { tokenizeSql(it, xml).tokens.lastOrNull()?.key in booleanOperators } ||
            tags.any { it.body?.splitsBooleanPrefix() == true }

    private fun renderTrim(tag: MapperTag, tagIndent: Int, clause: Clause) {
        trimDepth++
        renderBlock(tag, tagIndent, SqlContext(tagIndent + 1, clause))
        trimDepth--
    }

    private fun renderBlock(
        tag: MapperTag,
        tagIndent: Int,
        inner: SqlContext,
        choose: Boolean = false,
    ): SqlContext {
        val body = tag.body
        if (body == null || body.tags.isEmpty() && body.text.single().isBlank()) {
            write(tag.raw)
            return inner
        }
        val outer = context
        val previousMinimum = minimumIndent
        write(tag.opening)
        minimumIndent = tagIndent + 1
        context = inner
        nextLine = minimumIndent
        render(body, choose)
        if (context.block !== inner.block || context.between != inner.between) {
            throw UnsupportedMapperSql()
        }
        val end = context
        context = outer
        minimumIndent = previousMinimum
        breakAt(tagIndent)
        write(tag.closing)
        return end
    }

    private fun checkXmlBoundary(left: SqlText, tag: MapperTag, right: SqlText, previousTag: MapperTag?) {
        val rightToken = right.tokens.firstOrNull()
        if (tag.name == "include") {
            // MyBatis expands includes before parsing the SQL.
            val adjacent = (left.tokens.isNotEmpty() && left.trailingSpace.isEmpty()) ||
                (rightToken != null && rightToken.gap.isEmpty())
            if (!tag.includeHasSafeBoundaries && (adjacent || trimDepth > 0)) {
                throw UnsupportedMapperSql()
            }
            return
        }
        if (trimDepth == 0) {
            return
        }
        val joinsLeft = left.tokens.isNotEmpty() && left.trailingSpace.isEmpty() &&
            !tag.startsWithSqlSpace
        val joinsRight = rightToken != null && rightToken.gap.isEmpty() && !tag.endsWithSqlSpace
        val joinsTags = previousTag != null && left.tokens.isEmpty() && left.trailingSpace.isEmpty() &&
            !previousTag.endsWithSqlSpace && !tag.startsWithSqlSpace
        if (joinsLeft || joinsRight || joinsTags) {
            throw UnsupportedMapperSql()
        }
    }

    // Nested trims strip their body's outer whitespace. Choose only emits its selected branch.
    private val MapperTag.startsWithSqlSpace: Boolean
        get() = includeHasSafeBoundaries || name !in tagsWithoutOuterWhitespace &&
            body?.text?.firstOrNull()?.firstOrNull()?.isWhitespace() == true

    private val MapperTag.endsWithSqlSpace: Boolean
        get() = includeHasSafeBoundaries || name !in tagsWithoutOuterWhitespace &&
            body?.text?.lastOrNull()?.lastOrNull()?.isWhitespace() == true

    private fun writeToken(token: SqlToken, previous: SqlToken?) {
        if (previous != null && !previous.isLineComment) {
            val xmlBoundary = token.kind == SqlTokenKind.XML_BOUNDARY || previous.kind == SqlTokenKind.XML_BOUNDARY
            val followsTrimOperator = trimDepth > 0 && previous.key in booleanOperators
            val gap = when {
                xmlBoundary || followsTrimOperator -> token.gap
                isString(token) && isString(previous) -> token.gap
                token.gap.isNotEmpty() || needsAliasSpace(token, previous) -> " "
                else -> ""
            }
            if (followsTrimOperator || xmlBoundary && (token.gap.isEmpty() || token.isCdata || previous.isCdata)) {
                nextLine = null
            }
            write(token.text, gap)
        } else {
            write(token.text)
        }
    }

    private fun write(text: String, gap: String = "") {
        val indent = nextLine
        if (indent == null) {
            output.append(gap)
        } else {
            lineIndent = maxOf(indent, minimumIndent)
            output.append('\n').append(indent(lineIndent))
        }
        output.append(text)
        nextLine = null
    }

    private fun breakAt(indent: Int) {
        nextLine = indent
    }

    private fun tagIndent(): Int = when (context.clause) {
        Clause.JOIN_CONDITION -> context.base + 1
        in listClauses -> listIndent()
        else -> context.base
    }

    private fun listIndent(): Int = context.base + when {
        context.merge && context.clause in mergeLists -> 2
        trimDepth > 0 && context.clause == Clause.SET_LIST -> 0
        else -> 1
    }

    private fun conditionIndent(): Int =
        context.base + if (currentBlock() in setOf(Block.CONDITION, Block.LONG_CASE)) 0 else 1

    private fun currentBlock(): Block? = context.block?.kind

    private fun hasQueryClauses(): Boolean =
        currentBlock() == null || currentBlock() in queryBlocks
}

private fun indent(level: Int): String = "    ".repeat(level)

private fun isString(token: SqlToken): Boolean =
    token.kind == SqlTokenKind.VALUE && token.text.first() == '\''

private fun needsAliasSpace(token: SqlToken, previous: SqlToken): Boolean =
    (token.key == "AS" && previous.kind == SqlTokenKind.VALUE) ||
        (previous.key == "AS" && token.kind == SqlTokenKind.VALUE)

private fun cteNameIndex(tokens: List<SqlToken>, start: Int, allowRecursive: Boolean = false): Int? {
    val header = tokens.asSequence().withIndex().drop(start).filterNot { it.value.isComment }.iterator()
    fun nextToken() = if (header.hasNext()) header.next() else null

    val first = nextToken() ?: return null
    val name = if (allowRecursive && first.value.key == "RECURSIVE") nextToken() ?: return null else first
    if (name.value.kind != SqlTokenKind.WORD && name.value.text.first() !in "\"`[") {
        return null
    }
    var key = nextToken()?.value?.key
    if (key == "(") {
        do {
            key = nextToken()?.value?.key ?: return null
        } while (key != ")")
        key = nextToken()?.value?.key
    }
    if (key != "AS") {
        return null
    }
    key = nextToken()?.value?.key
    if (key == "NOT") {
        key = nextToken()?.value?.key
    }
    if (key == "MATERIALIZED") {
        key = nextToken()?.value?.key
    }
    return name.index.takeIf { key == "(" }
}

private fun followsCteHeader(tokens: List<SqlToken>, openingParenthesis: Int): Boolean =
    tokens.subList(0, openingParenthesis).asReversed().firstOrNull { !it.isComment }?.key in cteBodyPrefixes

private fun isCteTail(key: String, next: String?, previous: String?): Boolean =
    key == "SEARCH" && next in searchModes || key == "CYCLE" && previous !in cteColumnPrefixes

private fun isWindowClause(key: String, next: SqlToken?): Boolean =
    key in windowPrefixes && next?.key == "BY" ||
        key in windowFrames && next != null && (next.key in windowFrameStarts || next.text.first().isDigit())

private fun hasBooleanGroup(tokens: List<SqlToken>, start: Int, moreXml: Boolean): Boolean {
    var depth = 0
    var between = false
    var nestedGroup = false
    for (index in start + 1 until tokens.size) {
        when (tokens[index].key) {
            "(" -> {
                if (depth == 0 && tokens[index - 1].key in conditionStarts) {
                    nestedGroup = true
                }
                depth++
            }
            ")" -> if (depth == 0) return nestedGroup else depth--
            "BETWEEN" -> if (depth == 0 && tokens[index - 1].key != ".") between = true
            "AND" -> if (depth == 0 && tokens[index - 1].key != ".") {
                if (!between) return true
                between = false
            }
            "OR" -> if (depth == 0 && tokens[index - 1].key != ".") return true
        }
    }
    return moreXml
}

private fun shouldExpandCase(tokens: List<SqlToken>, start: Int, moreXml: Boolean): Boolean? {
    var length = 0
    var whens = 0
    for (index in start + 1 until tokens.size) {
        val token = tokens[index]
        if (token.key == "END") {
            return false
        }
        length += token.text.length + if (token.gap.isEmpty()) 0 else 1
        if (token.key == "WHEN") {
            whens++
        }
        if (length > 80 || whens > 1 || token.key in setOf("CASE", "SELECT", "WITH") ||
            token.isLineComment
        ) {
            return true
        }
    }
    return true.takeIf { moreXml || whens > 0 }
}

private fun shouldExpandWindow(tokens: List<SqlToken>, start: Int): Boolean {
    var depth = 0
    var clauses = 0
    var length = 0
    for (index in start + 1 until tokens.size) {
        val token = tokens[index]
        when (token.key) {
            "(" -> depth++
            ")" -> if (depth == 0) return clauses > 1 || clauses == 1 && length > 80 else depth--
            in windowPrefixes -> if (depth == 0 && tokens.getOrNull(index + 1)?.key == "BY") clauses++
        }
        length += token.text.length + if (token.gap.isEmpty()) 0 else 1
    }
    return false
}

private fun isJoinStart(tokens: List<SqlToken>, index: Int, previous: String?): Boolean {
    val key = tokens[index].key
    if (key != "JOIN" && key !in joinModifiers || previous in joinModifiers) {
        return false
    }
    return tokens.subList(index, tokens.size).firstOrNull { !it.isComment && it.key !in joinModifiers }?.key == "JOIN"
}

private val listPrefixes = setOf("ORDER", "GROUP")
private val listClauses = setOf(Clause.LIST, Clause.SET_LIST, Clause.CTE_LIST, Clause.VALUES_LIST, Clause.WINDOW_LIST)
private val expressionClauses = setOf(Clause.LIST, Clause.SET_LIST, Clause.PREDICATE, Clause.JOIN_CONDITION)
private val cteClauses = setOf(Clause.CTE_LIST, Clause.CTE_TAIL)
private val dmlStarts = setOf("INSERT", "UPDATE", "DELETE", "MERGE", "TABLE")
private val queryStarts = setOf("WITH", "SELECT", "VALUES")
private val statementStarts = dmlStarts + queryStarts
private val valuesSubqueryPrefixes = setOf("FROM", "JOIN", "LATERAL", "IN", "EXISTS", ",")
private val mergeClauses = setOf("USING", "WHEN")
private val mergeLists = setOf(Clause.SET_LIST, Clause.VALUES_LIST)
private val searchModes = setOf("BREADTH", "DEPTH")
private val cteColumnPrefixes = setOf("BY", "SET", ",", ".")
private val cteBodyPrefixes = setOf("AS", "MATERIALIZED")
private val windowPrefixes = setOf("PARTITION", "ORDER")
private val windowFrames = setOf("ROWS", "RANGE", "GROUPS")
private val windowFrameStarts = setOf("BETWEEN", "UNBOUNDED", "CURRENT")
private val queryBlocks = setOf(Block.SUBQUERY, Block.CTE_BODY)
private val multilineParentheses = queryBlocks + setOf(Block.CONDITION, Block.WINDOW)
private val predicateClauses = setOf("WHERE", "HAVING", "QUALIFY")
private val selectModifiers = setOf("DISTINCT", "ALL")
private val clauseStarts = setOf(
    "FROM", "UNION", "INTERSECT", "EXCEPT", "LIMIT", "OFFSET", "FETCH", "RETURNING",
    "VALUES", "WITH", "WINDOW",
)
private val upsertKeywords = setOf("CONFLICT", "DUPLICATE")
private val joinModifiers = setOf("LEFT", "RIGHT", "FULL", "INNER", "OUTER", "CROSS", "NATURAL")
private val booleanOperators = setOf("AND", "OR")
private val conditionStarts = booleanOperators + setOf("WHERE", "ON", "HAVING", "WHEN", "NOT", "(")
private val caseBranches = setOf("WHEN", "ELSE")
private val chooseBranches = setOf("when", "otherwise")
private val trimmingTags = setOf("trim", "where", "set")
private val tagsWithoutOuterWhitespace = trimmingTags + "choose"
private val caseBlocks = setOf(Block.SHORT_CASE, Block.LONG_CASE)
private val inlineFromPrefixes = setOf("DELETE", "DISTINCT")
private val overrideAttributes = setOf("prefixOverrides", "suffixOverrides")
private val spacedBooleanPrefixes = setOf("AND ", "OR ")
private val simpleOverrides = spacedBooleanPrefixes + booleanOperators + ","
