package com.univault.app.data.parser

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale

data class SyntaxColors(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val typeOrAnnotation: Color,
    val key: Color,
    val punctuation: Color,
    val plain: Color
) {
    companion object {
        val Dark = SyntaxColors(
            keyword = Color(0xFFC792EA),
            string = Color(0xFFC3E88D),
            comment = Color(0xFF6B7280),
            number = Color(0xFFF78C6C),
            typeOrAnnotation = Color(0xFF82AAFF),
            key = Color(0xFF7DD3FC),
            punctuation = Color(0xFF94A3B8),
            plain = Color(0xFFE2E8F0)
        )
        val Light = SyntaxColors(
            keyword = Color(0xFF7C3AED),
            string = Color(0xFF059669),
            comment = Color(0xFF94A3B8),
            number = Color(0xFFD97706),
            typeOrAnnotation = Color(0xFF2563EB),
            key = Color(0xFF0284C7),
            punctuation = Color(0xFF475569),
            plain = Color(0xFF0F172A)
        )
    }
}

object SyntaxHighlighter {

    private val commonKeywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
        "override", "private", "public", "protected", "internal", "open", "abstract",
        "final", "static", "const", "let", "function", "def", "lambda", "import", "export",
        "package", "from", "as", "return", "if", "else", "elif", "when", "switch", "case",
        "default", "for", "while", "do", "break", "continue", "try", "catch", "finally",
        "except", "raise", "throw", "throws", "new", "this", "super", "self", "null", "nil",
        "None", "true", "false", "True", "False", "void", "int", "long", "float", "double",
        "boolean", "bool", "char", "byte", "short", "string", "String", "Int", "Long",
        "Boolean", "Float", "Double", "async", "await", "yield", "struct", "impl", "fn",
        "pub", "mod", "use", "match", "mut", "ref", "type", "extends", "implements",
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE",
        "CREATE", "TABLE", "DROP", "ALTER", "JOIN", "LEFT", "RIGHT", "INNER", "ON", "AND",
        "OR", "NOT", "ORDER", "BY", "GROUP", "HAVING", "LIMIT", "AS", "select", "from",
        "where", "insert", "update", "delete", "create", "table", "join", "and", "or",
        "in", "is", "not", "with", "pass", "echo", "fi", "done", "then", "esac"
    )

    private val hashCommentExts = setOf("py", "sh", "bash", "zsh", "yaml", "yml", "properties", "toml", "ini", "r", "rb", "dockerfile", "makefile")
    private val dashCommentExts = setOf("sql", "lua")

    private val tokenRegex = Regex(
        """(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*|--[^\n]*|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`|@[A-Za-z_]\w*|<[/]?[A-Za-z0-9:_-]+|/?\>|\b\d+(?:\.\d+)?[fFLl]?\b|\b[A-Za-z_][A-Za-z0-9_]*\b)"""
    )

    fun highlightLine(line: String, extension: String, isDark: Boolean): AnnotatedString {
        val colors = if (isDark) SyntaxColors.Dark else SyntaxColors.Light
        val ext = extension.lowercase(Locale.ROOT)
        if (ext == "txt" || ext == "log" || line.length > 2000) {
            return AnnotatedString(line, SpanStyle(color = colors.plain))
        }
        val usesHash = ext in hashCommentExts
        val usesDash = ext in dashCommentExts
        val isJson = ext == "json" || ext == "ipynb"
        val isMarkup = ext == "html" || ext == "htm" || ext == "xml"

        return buildAnnotatedString {
            append(line)
            addStyle(SpanStyle(color = colors.plain), 0, line.length)

            val trimmed = line.trimStart()
            if (ext == "md" || ext == "markdown") {
                if (trimmed.startsWith("#")) {
                    addStyle(SpanStyle(color = colors.typeOrAnnotation, fontWeight = FontWeight.Bold), 0, line.length)
                    return@buildAnnotatedString
                }
                if (trimmed.startsWith(">")) {
                    addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), 0, line.length)
                    return@buildAnnotatedString
                }
            }

            if ((usesHash && trimmed.startsWith("#")) || (usesDash && trimmed.startsWith("--")) || trimmed.startsWith("//")) {
                val start = line.indexOf(trimmed)
                addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), start, line.length)
                return@buildAnnotatedString
            }

            for (m in tokenRegex.findAll(line)) {
                val value = m.value
                val start = m.range.first
                val end = m.range.last + 1

                val style = when {
                    value.startsWith("//") || value.startsWith("/*") ->
                        SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic)
                    usesHash && value.startsWith("#") ->
                        SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic)
                    usesDash && value.startsWith("--") ->
                        SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic)
                    value.startsWith("\"") || value.startsWith("'") || value.startsWith("`") -> {
                        if (isJson && end < line.length && line.substring(end).trimStart().startsWith(":")) {
                            SpanStyle(color = colors.key, fontWeight = FontWeight.Medium)
                        } else {
                            SpanStyle(color = colors.string)
                        }
                    }
                    value.startsWith("@") -> SpanStyle(color = colors.typeOrAnnotation)
                    isMarkup && (value.startsWith("<") || value.endsWith(">")) ->
                        SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium)
                    value[0].isDigit() -> SpanStyle(color = colors.number)
                    value in commonKeywords -> SpanStyle(color = colors.keyword, fontWeight = FontWeight.SemiBold)
                    value[0].isUpperCase() && value.length > 1 && value.any { it.isLowerCase() } ->
                        SpanStyle(color = colors.typeOrAnnotation)
                    else -> null
                }
                if (style != null) {
                    addStyle(style, start, end)
                }
            }
        }
    }
}
