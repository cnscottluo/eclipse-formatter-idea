package dev.scottluo.eclipseformatter.eclipse

import dev.scottluo.eclipseformatter.EclipseFormatterBundle
import dev.scottluo.eclipseformatter.format.FormatterException
import java.lang.reflect.InvocationTargetException

internal class EclipseJavaScanner(private val source: String) {
    enum class Token { IMPORT, SEMICOLON, SPACE, COMMENT, LINE_COMMENT, OTHER }

    private val scanner = createScanner.invoke(null, true, true, false, sourceLevel)
    var token: Token? = null
        private set
    var start: Int = 0
        private set
    var end: Int = 0
        private set
    private var lineCommentEnd: Int? = null

    init {
        setSource.invoke(scanner, source.toCharArray())
        advance()
    }

    fun text(): String = source.substring(start, end)

    fun decodedText(): String = String(currentTokenSource.invoke(scanner) as CharArray)

    fun advance() {
        val commentEnd = lineCommentEnd
        if (commentEnd != null) {
            token = Token.SPACE
            start = end
            end = commentEnd
            lineCommentEnd = null
            return
        }
        val id = try {
            nextToken.invoke(scanner) as Int
        } catch (e: InvocationTargetException) {
            val cause = e.targetException
            throw FormatterException(EclipseFormatterBundle.message("error.format.failed", cause.message.orEmpty()), cause)
        }
        start = currentStart.invoke(scanner) as Int
        end = (currentEnd.invoke(scanner) as Int) + 1
        token = if (id == eof) null else recognized[id] ?: Token.OTHER
        if (token == Token.LINE_COMMENT) {
            val raw = text()
            val terminator = lineTerminator.find(raw)
            if (terminator != null && (end < source.length || raw.endsWith('\n') || raw.endsWith('\r') ||
                    decodedText().lastOrNull() in listOf('\n', '\r'))
            ) {
                lineCommentEnd = end
                end = start + terminator.range.first
            }
        }
    }

    private companion object {
        val loader = IsolatedEclipseRuntime.getInstance().classLoader
        val sourceLevel = loader.loadClass("org.eclipse.jdt.core.JavaCore")
            .getMethod("latestSupportedJavaVersion").invoke(null) as String
        val createScanner = loader.loadClass("org.eclipse.jdt.core.ToolFactory").getMethod(
            "createScanner", Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, String::class.java,
        )
        val scannerType = loader.loadClass("org.eclipse.jdt.core.compiler.IScanner")
        val symbols = loader.loadClass("org.eclipse.jdt.core.compiler.ITerminalSymbols")
        val setSource = scannerType.getMethod("setSource", CharArray::class.java)
        val nextToken = scannerType.getMethod("getNextToken")
        val currentStart = scannerType.getMethod("getCurrentTokenStartPosition")
        val currentEnd = scannerType.getMethod("getCurrentTokenEndPosition")
        val currentTokenSource = scannerType.getMethod("getCurrentTokenSource")
        val eof = symbol("EOF")
        val recognized = mapOf(
            symbol("import") to Token.IMPORT,
            symbol("SEMICOLON") to Token.SEMICOLON,
            symbol("WHITESPACE") to Token.SPACE,
            symbol("COMMENT_LINE") to Token.LINE_COMMENT,
            symbol("COMMENT_BLOCK") to Token.COMMENT,
            symbol("COMMENT_JAVADOC") to Token.COMMENT,
            symbol("COMMENT_MARKDOWN") to Token.LINE_COMMENT,
        )
        val lineTerminator = Regex("""(?:\r|\\u+000[dD])?(?:\n|\\u+000[aA])\z|(?:\r|\\u+000[dD])\z""")

        fun symbol(name: String): Int = symbols.getField("TokenName$name").getInt(null)
    }
}
