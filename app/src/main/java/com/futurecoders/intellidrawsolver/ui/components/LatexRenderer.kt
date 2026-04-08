package com.futurecoders.intellidrawsolver.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.nio.charset.Charset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

private enum class BlockKind {
    TEXT,
    FORMULA,
}

private data class RenderBlock(
    val kind: BlockKind,
    val content: String,
)

@Composable
fun LatexRenderer(
    latexText: String,
    modifier: Modifier = Modifier,
) {
    InlineLatexText(text = latexText, modifier = modifier)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InlineLatexText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val html = remember(text) { buildKatexHtml(text) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL("file:///android_asset/katex/", html, "text/html", "utf-8", null)
        },
    )
}

private fun buildKatexHtml(raw: String): String {
    val safeRaw = fixPossibleMojibakePerLine(fixPossibleMojibake(raw))
    val body = splitIntoBlocks(safeRaw).joinToString("") { block ->
        when (block.kind) {
            BlockKind.TEXT -> """<p class="text">${toTextHtml(block.content)}</p>"""
            BlockKind.FORMULA -> {
                val expr = toKatexExpression(block.content)
                val fallbackHtml = toFallbackFormulaHtml(block.content)
                """
                    <div class="formula" data-expr="${escapeHtml(expr)}">$fallbackHtml</div>
                """.trimIndent()
            }
        }
    }

    return """
        <html>
        <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1.0" />
            <link rel="stylesheet" href="katex.min.css" />
            <script defer src="katex.min.js"></script>
            <style>
                body {
                    margin: 0;
                    padding: 0;
                    background: transparent;
                    color: #243042;
                    font-family: "Noto Sans SC", "Microsoft YaHei", sans-serif;
                    font-size: 17px;
                    line-height: 1.82;
                    word-break: break-word;
                }
                .text {
                    margin: 0 0 10px 0;
                }
                .formula {
                    margin: 12px 0;
                    padding: 14px 16px;
                    border-radius: 16px;
                    background: #f4f7ff;
                    border: 1px solid #dbe5ff;
                    overflow-x: auto;
                    font-family: "Cambria Math", "Times New Roman", serif;
                }
                .formula-fallback {
                    white-space: pre-wrap;
                }
                .matrix {
                    display: inline-flex;
                    align-items: stretch;
                    vertical-align: middle;
                    margin: 0 0.18em;
                    padding: 0 0.18em;
                }
                .matrix table {
                    border-collapse: collapse;
                }
                .matrix td {
                    padding: 2px 8px;
                    text-align: center;
                    white-space: nowrap;
                }
                .matrix.vmatrix {
                    border-left: 2px solid #243042;
                    border-right: 2px solid #243042;
                }
                .matrix.bmatrix::before,
                .matrix.pmatrix::before,
                .matrix.bmatrix::after,
                .matrix.pmatrix::after {
                    color: #243042;
                    font-size: 1.5em;
                    line-height: 1;
                    display: flex;
                    align-items: center;
                }
                .matrix.bmatrix::before { content: "["; margin-right: 4px; }
                .matrix.bmatrix::after { content: "]"; margin-left: 4px; }
                .matrix.pmatrix::before { content: "("; margin-right: 4px; }
                .matrix.pmatrix::after { content: ")"; margin-left: 4px; }
                .sqrt {
                    display: inline-flex;
                    align-items: flex-start;
                    vertical-align: middle;
                    margin: 0 0.04em;
                }
                .sqrt-sign {
                    font-size: 1.38em;
                    line-height: 0.92;
                    transform: translateY(0.08em);
                    margin-right: -0.16em;
                }
                .sqrt-body {
                    border-top: 0.1em solid #243042;
                    margin-left: 0;
                    padding: 0.08em 0.16em 0 0.22em;
                    display: inline-block;
                }
                .katex-display {
                    margin: 0.18em 0;
                }
                sub, sup {
                    font-size: 0.7em;
                    line-height: 1;
                    position: relative;
                    vertical-align: baseline;
                }
                sub { bottom: -0.25em; }
                sup { top: -0.35em; }
            </style>
        </head>
        <body>
            <div id="content">$body</div>
            <script>
                function renderAllFormulaBlocks() {
                    var nodes = document.querySelectorAll(".formula");
                    nodes.forEach(function(node) {
                        var expr = node.getAttribute("data-expr") || "";
                        try {
                            if (window.katex && typeof window.katex.render === "function") {
                                window.katex.render(expr, node, {
                                    throwOnError: false,
                                    strict: "ignore",
                                    displayMode: true
                                });
                            }
                        } catch (error) {
                        }
                    });
                }
                document.addEventListener("DOMContentLoaded", renderAllFormulaBlocks);
                window.addEventListener("load", renderAllFormulaBlocks);
                setTimeout(renderAllFormulaBlocks, 0);
                setTimeout(renderAllFormulaBlocks, 120);
            </script>
        </body>
        </html>
    """.trimIndent()
}

private fun fixPossibleMojibake(input: String): String {
    if (input.isBlank()) return input
    val suspicious = Regex("[鍙鍚鍒鍔鍜鍞鍟鍢鍤鍥鍦鍧鍪鍩鍫鍬鍭鏄鏈鏉鏍鏁鏃鎴璁楠]").containsMatchIn(input)
    if (!suspicious) return input
    return try {
        val repaired = String(input.toByteArray(Charset.forName("GBK")), Charsets.UTF_8)
        val oldHan = input.count { it in '\u4e00'..'\u9fff' }
        val newHan = repaired.count { it in '\u4e00'..'\u9fff' }
        if (newHan >= oldHan) repaired else input
    } catch (_: Exception) {
        input
    }
}

private fun fixPossibleMojibakePerLine(input: String): String {
    return input.lineSequence().map { fixPossibleMojibake(it) }.joinToString("\n")
}

private fun splitIntoBlocks(raw: String): List<RenderBlock> {
    val normalized = raw
        .replace("\r\n", "\n")
        .replace("\\n", "\n")
        .replace(Regex("\\$\\$(.*?)\\$\\$", RegexOption.DOT_MATCHES_ALL), "$1")
        .replace(Regex("[ \\t]+"), " ")
        .replace(" \n", "\n")
        .trim()

    val lines = normalized
        .replace("\u3002", "\u3002\n")
        .replace("\uFF1B", "\uFF1B\n")
        .replace("\uFF01", "\uFF01\n")
        .split("\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val blocks = mutableListOf<RenderBlock>()
    lines.forEach { line ->
        splitMixedLine(line).forEach { piece ->
            if (piece.isBlank()) {
                return@forEach
            }
            blocks += RenderBlock(
                kind = if (looksLikeFormula(piece)) BlockKind.FORMULA else BlockKind.TEXT,
                content = piece.trim(),
            )
        }
    }
    return mergeNeighborBlocks(blocks)
}

private fun splitMixedLine(line: String): List<String> {
    val parts = mutableListOf<String>()
    var pending = line.trim()

    for (separator in listOf("\uFF1A", ":")) {
        val index = pending.indexOf(separator)
        if (index >= 0 && index < pending.lastIndex) {
            val left = pending.substring(0, index + 1).trim()
            val right = pending.substring(index + 1).trim()
            if (left.isNotEmpty()) {
                parts += left
            }
            pending = right
            break
        }
    }

    if (pending.contains("=")) {
        val conclusionKeywords = listOf(
            "\u56e0\u6b64",
            "\u6240\u4ee5",
            "\u53ef\u5f97",
            "\u6545",
            "\u5219",
            "\u9009\u9879",
        )
        val keywordIndex = conclusionKeywords
            .map { keyword -> pending.indexOf(keyword) }
            .filter { it > pending.indexOf("=") }
            .minOrNull()

        if (keywordIndex != null) {
            val formula = pending.substring(0, keywordIndex).trim().trim('，', ',', '。')
            val text = pending.substring(keywordIndex).trim()
            if (formula.isNotEmpty()) {
                parts += formula
            }
            if (text.isNotEmpty()) {
                parts += text
            }
            return parts
        }
    }

    parts += pending
    return parts
}

private fun mergeNeighborBlocks(blocks: List<RenderBlock>): List<RenderBlock> {
    if (blocks.isEmpty()) {
        return emptyList()
    }

    val merged = mutableListOf<RenderBlock>()
    for (block in blocks) {
        val previous = merged.lastOrNull()
        if (previous != null && previous.kind == block.kind) {
            merged[merged.lastIndex] = previous.copy(content = previous.content + "\n" + block.content)
        } else {
            merged += block
        }
    }
    return merged
}

private fun looksLikeFormula(text: String): Boolean {
    if (text.isBlank()) {
        return false
    }

    val latexHints = listOf(
        "\\frac", "\\sqrt", "\\times", "\\cdot", "\\perp", "\\parallel",
        "\\theta", "\\alpha", "\\beta", "\\Delta", "\\begin", "\\end",
        "\\tan", "\\sin", "\\cos", "\\overrightarrow", "\\lVert", "\\rVert", "\\|",
        "vmatrix", "pmatrix", "bmatrix", "matrix", "\\\\", "&", "√",
    )
    if (latexHints.any { text.contains(it) }) {
        return true
    }

    val hasChinese = Regex("[\\u4e00-\\u9fa5]").containsMatchIn(text)
    if (text.contains("=")) {
        return true
    }
    if (hasChinese) {
        return false
    }

    val operatorCount = listOf("+", "-", "/", "^", "_", "(", ")")
        .sumOf { token -> text.windowed(token.length, 1).count { it == token } }
    val variableCount = Regex("[A-Z]{1,4}\\d*").findAll(text).count()
    return operatorCount >= 2 || (operatorCount >= 1 && variableCount >= 3)
}

private fun toTextHtml(input: String): String {
    var text = escapeHtml(toFallbackFormulaText(input))
    text = text.replace("\n", "<br/>")
    text = text.replace(Regex("([A-Za-z\\u4e00-\\u9fa5])_\\{?([0-9A-Za-z]+)\\}?")) {
        "${it.groupValues[1]}<sub>${escapeHtml(it.groupValues[2])}</sub>"
    }
    text = text.replace(Regex("([A-Za-z0-9\\)])\\^\\{?([0-9A-Za-z]+)\\}?")) {
        "${it.groupValues[1]}<sup>${escapeHtml(it.groupValues[2])}</sup>"
    }
    return text
}

private fun toFallbackFormulaHtml(input: String): String {
    val placeholders = mutableListOf<String>()
    var text = toFallbackFormulaText(input)
    text = extractMatrixPlaceholders(text, placeholders)
    text = extractSqrtPlaceholders(text, placeholders)
    text = escapeHtml(text)
    text = text.replace("\n", "<br/>")
    text = text.replace(Regex("([A-Za-z\\u4e00-\\u9fa5])_\\{?([0-9A-Za-z]+)\\}?")) {
        "${it.groupValues[1]}<sub>${escapeHtml(it.groupValues[2])}</sub>"
    }
    text = text.replace(Regex("([A-Za-z0-9\\)])\\^\\{?([0-9A-Za-z]+)\\}?")) {
        "${it.groupValues[1]}<sup>${escapeHtml(it.groupValues[2])}</sup>"
    }
    placeholders.forEachIndexed { index, html ->
        text = text.replace("@@PH${index}@@", html)
    }
    return """<div class="formula-fallback">$text</div>"""
}

private fun toFallbackFormulaText(input: String): String {
    var text = normalizeLooseMath(input, forKatex = false)
        .replace("\r\n", "\n")
        .replace("\\n", "\n")
        .replace(Regex("(?<![A-Za-z])n(?=(\\\\|[A-Z\\u4e00-\\u9fa5]))"), "\n")
        .replace("\\(", "")
        .replace("\\)", "")
        .replace("\\[", "")
        .replace("\\]", "")
        .replace("\\left", "")
        .replace("\\right", "")
        .replace("\\|", "|")
        .replace("\\,", " ")
        .replace("\\;", " ")
        .replace("\\:", " ")
        .replace("\\!", "")

    text = text.replace(Regex("[ ]{2,}"), " ")
    return text.trim()
}



private fun toKatexExpression(input: String): String {
    var text = normalizeLooseMath(input, forKatex = true)
        .replace("\r\n", "\n")
        .replace("\\n", "\n")
        .replace(Regex("(?<![A-Za-z])n(?=(\\\\|[A-Z\\u4e00-\\u9fa5]))"), "\n")
        .replace("\\(", "")
        .replace("\\)", "")
        .replace("\\[", "")
        .replace("\\]", "")
        .replace("\\left", "")
        .replace("\\right", "")
        .replace("\\,", " ")
        .replace("\\;", " ")
        .replace("\\:", " ")
        .replace("\\!", "")

    text = convertPseudoMatrix(text)
    text = normalizeVectorCommands(text)
    text = convertSqrtShorthandToLatex(text)
    text = convertSimpleFractionsToLatex(text)
    text = repairCommonFormulaMistakes(text)
    text = text.removePrefix("$$").removeSuffix("$$")
    text = text.replace(Regex("([A-Za-z0-9]+)\\^([0-9]+)")) {
        "${it.groupValues[1]}^{${it.groupValues[2]}}"
    }
    text = text.replace(Regex("([A-Za-z]+)_([0-9A-Za-z]+)")) {
        "${it.groupValues[1]}_{${it.groupValues[2]}}"
    }
    return text.replace(Regex("[ ]{2,}"), " ").trim()
}



private fun normalizeLooseMath(input: String, forKatex: Boolean): String {
    var text = input

    val greekLatex = mapOf(
        "alpha" to "\\alpha",
        "beta" to "\\beta",
        "gamma" to "\\gamma",
        "theta" to "\\theta",
        "lambda" to "\\lambda",
        "pi" to "\\pi",
    )
    val greekUnicode = mapOf(
        "alpha" to "\u03B1",
        "beta" to "\u03B2",
        "gamma" to "\u03B3",
        "theta" to "\u03B8",
        "lambda" to "\u03BB",
        "pi" to "\u03C0",
    )

    text = text.replace(
        Regex("(?i)\\b(sin|cos|tan|cot|sec|csc)\\s*\\\\?(alpha|beta|gamma|theta|lambda|pi)(?![a-z])")
    ) { m ->
        val trig = m.groupValues[1].lowercase()
        val g = m.groupValues[2].lowercase()
        if (forKatex) "\\$trig ${greekLatex[g] ?: "\\alpha"}" else "$trig${greekUnicode[g] ?: "\u03B1"}"
    }

    text = text.replace(Regex("(?i)\\\\vec\\s*\\{\\s*([A-Za-z][A-Za-z0-9_]*)\\s*\\}")) { m ->
        if (forKatex) "\\overrightarrow{${m.groupValues[1]}}" else "\u2192${m.groupValues[1]}"
    }
    text = text.replace(Regex("(?i)\\bvec\\s*([A-Za-z][A-Za-z0-9_]*)\\b")) { m ->
        if (forKatex) "\\overrightarrow{${m.groupValues[1]}}" else "\u2192${m.groupValues[1]}"
    }

    text = text.replace(Regex("(?i)\\\\sqrt\\s*\\{\\s*([^{}\\s]+)\\s*\\}")) { m ->
        if (forKatex) "\\sqrt{${m.groupValues[1]}}" else "\u221A${m.groupValues[1]}"
    }
    // Also handle compact forms like: 3sqrt12, Asqrtx
    text = text.replace(Regex("(?i)sqrt\\s*([A-Za-z0-9_]+)")) { m ->
        if (forKatex) "\\sqrt{${m.groupValues[1]}}" else "\u221A${m.groupValues[1]}"
    }
    text = text.replace(Regex("(?i)\\bsqrt\\s*([A-Za-z0-9_]+)\\b")) { m ->
        if (forKatex) "\\sqrt{${m.groupValues[1]}}" else "\u221A${m.groupValues[1]}"
    }

    return text
}


private fun convertPseudoMatrix(input: String): String {
    var text = input
    val envRegex = Regex("""(?is)(vmatrix|bmatrix|pmatrix|matrix)\s+(.*?)\s+\1""")

    while (true) {
        val match = envRegex.find(text) ?: break
        val env = match.groupValues[1]
        val rows = splitMatrixRows(match.groupValues[2])
        val body = rows.joinToString(" \\\\ ") { row ->
            row.joinToString(" & ") { cell -> cell.trim() }
        }
        val latex = "\\begin{$env} $body \\end{$env}"
        text = text.replaceRange(match.range, latex)
    }

    return text
}

private fun extractMatrixPlaceholders(input: String, placeholders: MutableList<String>): String {
    var text = input
    val patterns = listOf(
        Regex("""(?is)(vmatrix|bmatrix|pmatrix|matrix)\s+(.*?)\s+\1"""),
        Regex("""(?is)\\begin\{(vmatrix|bmatrix|pmatrix|matrix)\}(.*?)\\end\{\1\}"""),
    )

    patterns.forEach { pattern ->
        while (true) {
            val match = pattern.find(text) ?: break
            val env = match.groupValues[1]
            val body = match.groupValues[2].trim()
            val token = "@@PH${placeholders.size}@@"
            placeholders += buildMatrixHtml(env, body)
            text = text.replaceRange(match.range, token)
        }
    }

    return text
}

private fun extractSqrtPlaceholders(input: String, placeholders: MutableList<String>): String {
    val output = StringBuilder()
    var index = 0

    while (index < input.length) {
        if (input[index] == '√') {
            val parsed = parseRadicand(input, index + 1)
            if (parsed != null) {
                val token = "@@PH${placeholders.size}@@"
                placeholders += buildSqrtHtml(parsed.body)
                output.append(token)
                index = parsed.nextIndex
                continue
            }
        }

        output.append(input[index])
        index++
    }

    return output.toString()
}

private fun convertSqrtShorthandToLatex(input: String): String {
    val output = StringBuilder()
    var index = 0

    while (index < input.length) {
        when {
            input[index] == '√' -> {
                val parsed = parseRadicand(input, index + 1)
                if (parsed != null) {
                    output.append("\\sqrt{")
                    output.append(convertSqrtShorthandToLatex(parsed.body))
                    output.append("}")
                    index = parsed.nextIndex
                    continue
                }
            }

            input.regionMatches(index, "sqrt", 0, 4, ignoreCase = true) &&
                (index == 0 || input[index - 1] != '\\') -> {
                val parsed = parseRadicand(input, index + 4)
                if (parsed != null) {
                    output.append("\\sqrt{")
                    output.append(convertSqrtShorthandToLatex(parsed.body))
                    output.append("}")
                    index = parsed.nextIndex
                    continue
                }
            }
        }

        output.append(input[index])
        index++
    }

    return output.toString()
}

private fun normalizeVectorCommands(input: String): String {
    var text = input
    text = text.replace(Regex("""\\overrightarrow\s*\{?([A-Za-z](?:_[{]?[0-9A-Za-z]+[}]?)?[A-Za-z]?)\}?""")) {
        "\\overrightarrow{${it.groupValues[1]}}"
    }
    text = text.replace("\\|", "\\lVert ")

    val absPattern = Regex("""\|([^|]+)\|""")
    while (absPattern.containsMatchIn(text)) {
        text = text.replace(absPattern) {
            "\\lVert ${it.groupValues[1].trim()} \\rVert"
        }
    }
    return text
}

private data class RadicandParseResult(
    val body: String,
    val nextIndex: Int,
)

private fun parseRadicand(text: String, startIndex: Int): RadicandParseResult? {
    var index = startIndex
    while (index < text.length && text[index].isWhitespace()) {
        index++
    }
    if (index >= text.length) {
        return null
    }

    if (text[index] == '{' || text[index] == '(') {
        val open = text[index]
        val close = if (open == '{') '}' else ')'
        var depth = 0
        val bodyStart = index + 1
        while (index < text.length) {
            when (text[index]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) {
                        return RadicandParseResult(
                            body = text.substring(bodyStart, index),
                            nextIndex = index + 1,
                        )
                    }
                }
            }
            index++
        }
        return null
    }

    val tokenStart = index
    index = consumeFormulaAtom(text, index)
    if (index == tokenStart) {
        return null
    }
    return RadicandParseResult(
        body = text.substring(tokenStart, index),
        nextIndex = index,
    )
}

private fun consumeFormulaAtom(text: String, startIndex: Int): Int {
    var index = startIndex

    when {
        index < text.length && text[index].isLetterOrDigit() -> {
            while (index < text.length && (text[index].isLetterOrDigit() || text[index] == '.')) {
                index++
            }
        }

        index < text.length && (text[index] == '(' || text[index] == '{') -> {
            val open = text[index]
            val close = if (open == '(') ')' else '}'
            var depth = 0
            while (index < text.length) {
                when (text[index]) {
                    open -> depth++
                    close -> {
                        depth--
                        if (depth == 0) {
                            index++
                            break
                        }
                    }
                }
                index++
            }
        }

        else -> return startIndex
    }

    while (index < text.length) {
        if (text[index] == '_' || text[index] == '^') {
            index++
            while (index < text.length && text[index].isWhitespace()) {
                index++
            }
            val next = consumeFormulaAtom(text, index)
            if (next == index) {
                break
            }
            index = next
            continue
        }
        break
    }

    return index
}

private fun convertSimpleFractionsToLatex(input: String): String {
    var text = input
    val fractionRegex = Regex("""\(([^()\n]+)\)\s*/\s*\(([^()\n]+)\)""")

    while (fractionRegex.containsMatchIn(text)) {
        text = text.replace(fractionRegex) {
            "\\frac{${it.groupValues[1]}}{${it.groupValues[2]}}"
        }
    }

    val plainFractionRegex = Regex("""(?<![\\\w}])([A-Za-z0-9_]+)\s*/\s*([A-Za-z0-9_]+)(?![\w{])""")
    while (plainFractionRegex.containsMatchIn(text)) {
        text = text.replace(plainFractionRegex) {
            "\\frac{${it.groupValues[1]}}{${it.groupValues[2]}}"
        }
    }

    return text
}


private fun repairCommonFormulaMistakes(input: String): String {
    var text = input
        .replace("。", "")
        .replace("，", ",")

    val openParen = text.count { it == '(' }
    val closeParen = text.count { it == ')' }
    if (openParen > closeParen) {
        text += ")".repeat(openParen - closeParen)
    }

    val openBrace = text.count { it == '{' }
    val closeBrace = text.count { it == '}' }
    if (openBrace > closeBrace) {
        text += "}".repeat(openBrace - closeBrace)
    }

    return text
}

private fun buildSqrtHtml(rawBody: String): String {
    val bodyHtml = toTextHtml(rawBody.trim())
    return """<span class="sqrt"><span class="sqrt-sign">√</span><span class="sqrt-body">$bodyHtml</span></span>"""
}

private fun buildMatrixHtml(env: String, rawBody: String): String {
    val rows = splitMatrixRows(rawBody)
    val rowHtml = rows.joinToString("") { row ->
        val cells = row
            .map { cell -> toTextHtml(cell.trim()) }
            .joinToString("") { cell -> "<td>$cell</td>" }
        "<tr>$cells</tr>"
    }

    return """<span class="matrix $env"><table>$rowHtml</table></span>"""
}

private fun splitMatrixRows(rawBody: String): List<List<String>> {
    val normalized = rawBody.replace("\\\\", "\n").trim()
    val explicitRows = normalized
        .split("\n")
        .map { row -> row.trim() }
        .filter { row -> row.isNotEmpty() }
        .map { row -> row.split("&").map { it.trim() }.filter { it.isNotEmpty() } }
        .filter { it.isNotEmpty() }

    if (explicitRows.size > 1) {
        return explicitRows
    }

    val flatCells = normalized.split("&").map { it.trim() }.filter { it.isNotEmpty() }
    if (flatCells.isEmpty()) {
        return listOf(listOf(normalized))
    }

    val columnCount = when {
        flatCells.size % 3 == 0 -> 3
        flatCells.size % 2 == 0 -> 2
        else -> flatCells.size
    }

    return flatCells.chunked(columnCount)
}

private fun escapeHtml(text: String): String {
    return buildString(text.length) {
        text.forEach { ch ->
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
