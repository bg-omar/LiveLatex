package com.omariskandarani.livelatex.html

import com.intellij.openapi.diagnostic.Logger
import java.util.LinkedHashMap
import kotlin.text.RegexOption

import com.omariskandarani.livelatex.html.latexProseToHtmlWithMath

/**
 * LaTeX block conversions (tables, figures, tcolorbox, etc.). Part of LatexHtml multi-file object.
 */

internal data class ColSpec(
    val align: String?,
    val widthPct: Int?,
    val widthCss: String? = null,
    val flexibleWeight: Double? = null,
)

internal fun peelTopLevelTextWrapper(raw: String): Pair<String, String?> {
    fun peel(cmd: String, tag: String): Pair<String,String?>? {
        val rx = Regex("""^\s*\\$cmd\s*\{""")
        val m = rx.find(raw) ?: return null
        val open = m.range.last
        val close = findBalancedBrace(raw, open)
        if (close < 0) return null
        val tail = raw.substring(close + 1).trim()
        if (tail.isNotEmpty()) return null
        val inner = raw.substring(open + 1, close)
        return inner to tag
    }
    return peel("textbf","strong")
        ?: peel("emph","em")
        ?: peel("textit","em")
        ?: (raw to null)
}

internal fun convertTcolorboxes(s: String): String {
    val rx = Regex("""\\begin\{tcolorbox\}(?:\[((?:\\]|[^\]])*?)\])?(.+?)\\end\{tcolorbox\}""",
        RegexOption.DOT_MATCHES_ALL)
    return rx.replace(s) { m ->
        val opts = (m.groupValues.getOrNull(1) ?: "").trim()
        val body = m.groupValues[2].trim()

        val kv = parseTcolorOptions(opts)

        val titleHtml = kv["title"]?.let { latexProseToHtmlWithMath(it) } ?: ""
        val colBack   = kv["colback"]?.let { xcolorToCss(it) } ?: "#f8fafc"
        val colFrame  = kv["colframe"]?.let { xcolorToCss(it) } ?: "#1e3a8a"

        val inner = latexProseToHtmlWithMath(body)

        buildString {
            append("<div class=\"tcb\" style=\"")
            append("background:").append(colBack).append(';')
            append("border:1px solid ").append(colFrame).append(';')
            append("border-left-width:4px;border-radius:8px;")
            append("padding:10px 12px;margin:12px 0;\">")
            if (titleHtml.isNotEmpty()) {
                append("<div class=\"tcb-title\" style=\"font-weight:600;margin-bottom:6px;\">")
                append(titleHtml).append("</div>")
            }
            append("<div class=\"tcb-body\">").append(inner).append("</div></div>")
        }
    }
}

internal fun parseTcolorOptions(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    var i = 0

    fun skipWs() { while (i < s.length && s[i].isWhitespace()) i++ }

    while (i < s.length) {
        skipWs()
        val eq = s.indexOf('=', i)
        if (eq < 0) break

        val key = s.substring(i, eq).trim()
        var j = eq + 1
        skipWs()

        val value: String
        if (j < s.length && s[j] == '{') {
            val close = findBalancedBrace(s, j)
            value = if (close > j) s.substring(j + 1, close) else ""
            i = if (close > j) close + 1 else s.length
        } else {
            var depth = 0
            var k = j
            while (k < s.length) {
                when (s[k]) {
                    '{' -> depth++
                    '}' -> depth = maxOf(0, depth - 1)
                    ',' -> if (depth == 0) break
                }
                k++
            }
            value = s.substring(j, k).trim()
            i = if (k < s.length && s[k] == ',') k + 1 else k
        }

        if (key.isNotEmpty()) out[key] = value
    }
    return out
}

internal fun findBalancedBraceAllowMath(s: String, open: Int): Int {
    if (open < 0 || open >= s.length || s[open] != '{') return -1
    var i = open
    var depth = 0
    var inDollar = false
    var inDoubleDollar = false
    var inBracket = false
    var inParen = false

    fun startsAt(idx: Int, tok: String) =
        idx >= 0 && idx + tok.length <= s.length && s.regionMatches(idx, tok, 0, tok.length)

    while (i < s.length) {
        if (startsAt(i, "$$")) { inDoubleDollar = !inDoubleDollar; i += 2; continue }
        if (!inDoubleDollar && s[i] == '$') { inDollar = !inDollar; i++; continue }
        if (!inDollar && !inDoubleDollar) {
            if (startsAt(i, "\\[")) { inBracket = true; i += 2; continue }
            if (startsAt(i, "\\]") && inBracket) { inBracket = false; i += 2; continue }
            if (startsAt(i, "\\(")) { inParen = true; i += 2; continue }
            if (startsAt(i, "\\)") && inParen) { inParen = false; i += 2; continue }
        }
        if (!inDollar && !inDoubleDollar && !inBracket && !inParen) {
            when (s[i]) {
                '{' -> { depth++ }
                '}' -> { depth--; if (depth == 0) return i }
                '\\' -> { if (i + 1 < s.length) i++ }
            }
        } else {
            if (s[i] == '\\' && i + 1 < s.length) i++
        }
        i++
    }
    return -1
}

internal fun xcolorToCss(x: String): String {
    fun base(c: String): IntArray = when (c.lowercase()) {
        "black"-> intArrayOf(0,0,0)
        "white"-> intArrayOf(255,255,255)
        "red"  -> intArrayOf(220,38,38)
        "green"-> intArrayOf(22,163,74)
        "blue" -> intArrayOf(37,99,235)
        "cyan" -> intArrayOf(6,182,212)
        "magenta","violet","purple" -> intArrayOf(168,85,247)
        "yellow"-> intArrayOf(234,179,8)
        "orange"-> intArrayOf(249,115,22)
        "gray","grey"-> intArrayOf(156,163,175)
        "brown"-> intArrayOf(150,95,59)
        else -> intArrayOf(30,58,138)
    }
    val m = Regex("""^\s*([A-Za-z]+)(?:!([0-9]{1,3})!([A-Za-z]+))?\s*$""").matchEntire(x)
    if (m != null) {
        val c1 = base(m.groupValues[1])
        val pct = m.groupValues[2].toIntOrNull()
        val c2Name = m.groupValues[3]
        val rgb = if (pct != null && c2Name.isNotEmpty()) {
            val t = pct.coerceIn(0,100)/100.0
            val c2 = base(c2Name)
            intArrayOf(
                (c1[0]*(1-t) + c2[0]*t).toInt(),
                (c1[1]*(1-t) + c2[1]*t).toInt(),
                (c1[2]*(1-t) + c2[2]*t).toInt()
            )
        } else c1
        return String.format("#%02x%02x%02x", rgb[0], rgb[1], rgb[2])
    }
    return "#1e3a8a"
}

internal fun convertTabulars(
    text: String,
    columnTypes: Map<String, Macro> = emptyMap(),
    tableMacros: Map<String, Macro> = emptyMap(),
): String {
    val out = StringBuilder(text.length + 512)
    val beginRx = Regex("""\\begin\{(tabularx|tabular)\}""")
    var i = 0
    while (true) {
        val begin = beginRx.find(text, i)
        if (begin == null) { out.append(text.substring(i)); break }
        val start = begin.range.first
        out.append(text.substring(i, start))
        val environment = begin.groupValues[1]
        val isTabularx = environment == "tabularx"
        var afterBegin = begin.range.last + 1
        var tableWidth = "100%"
        if (isTabularx) {
            while (afterBegin < text.length && text[afterBegin].isWhitespace()) afterBegin++
            val widthClose = findBalancedBrace(text, afterBegin)
            if (widthClose < 0) {
                out.append(begin.value)
                i = begin.range.last + 1
                continue
            }
            val widthExpr = text.substring(afterBegin + 1, widthClose)
            tableWidth = tableDimensionToCss(widthExpr) ?: run {
                Logger.getInstance(LatexHtml::class.java)
                    .warn("Unsupported tabularx width '$widthExpr'; using full preview width")
                "100%"
            }
            afterBegin = widthClose + 1
        }
        val colOpen = skipBeginEnvBracketOptions(text, afterBegin).let { afterOptions ->
            var p = afterOptions
            while (p < text.length && text[p].isWhitespace()) p++
            p
        }
        val colClose = findBalancedBrace(text, colOpen)
        if (colClose < 0) {
            out.append(begin.value)
            i = begin.range.last + 1
            continue
        }

        val spec = text.substring(colOpen + 1, colClose)
        var cols = parseColSpecBalanced(spec, columnTypes)

        val endToken = "\\end{$environment}"
        val endTag = text.indexOf(endToken, colClose + 1)
        if (endTag < 0) { out.append(text.substring(start)); break }
        var body = expandTableRowMacros(text.substring(colClose + 1, endTag).trim(), tableMacros)

        // Use lambda replacements for TeX `\\` — Matcher treats `\` specially in string replacements,
        // so a plain `"\\\\"` insert would only emit one backslash and glue `\\$` into a fake `\$`.
        val texRowBreak = { _: MatchResult -> "\\\\" }
        body = body
            .replace("\\toprule", "")
            .replace("\\midrule", "")
            .replace("\\bottomrule", "")
            .replace(Regex("""(?m)^\s*\\hline\s*$"""), "")
            .replace(Regex("""\\hline\b"""), "")
            .replace(Regex("""\\rowcolor(?:\[[^\]]*])?\s*\{[^}]*}(?:\s*\[[^\]]*]){0,2}"""), "")
            .replace(Regex("""\\(?:cline|cmidrule)(?:\([^)]*\))?\s*\{[^}]*}"""), "")
            .replace(Regex("""\\tabularnewline\b(?:\s*\[[^\]]*])?"""), texRowBreak)
            .replace(Regex("""(?<!\\)\\\\\s*\[[^\]]*]"""), texRowBreak)
            .replace(Regex("""\\arraystretch\s*=\s*([0-9]*\.?[0-9]+)"""), "")
            .replace(Regex("""\\tabcolsep\s*=\s*([0-9]*\.?[0-9]+)"""), "")
            .replace(Regex("""(?m)^\s*\\setlength\{\\tabcolsep\}\{[^}]*}.*$"""), "")
            .replace(Regex("""(?m)^\s*\\renewcommand\{\\arraystretch\}\{[^}]*}.*$"""), "")
            .trim()

        body = body.replace(Regex("""(?i)<br\s*/?>"""), texRowBreak)
        // Keep `\\` row breaks from gluing onto the next row's `$…$` as a fake TeX `\$`.
        // Kotlin string templates: use ${'$'} so the regex lookahead is a literal dollar, not end-of-input.
        body = body.replace(Regex("""(?<!\\)\\\\\s*(?=\${'$'})""")) { "\\\\\n" }
        val rows = Regex("""(?<!\\)\\\\\s*""").split(body)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.matches(Regex("""[\s{}]*""")) }
            .filter { row ->
                if (row.matches(Regex("""\\[A-Za-z@]+"""))) {
                    Logger.getInstance(LatexHtml::class.java)
                        .warn("Ignoring unresolved standalone table command '$row'")
                    false
                } else true
            }

        val cellRows = rows.map(::splitTableCells)
        val columnCount = maxOf(cols.size, cellRows.maxOfOrNull { it.size } ?: 0)
        if (columnCount > cols.size) {
            Logger.getInstance(LatexHtml::class.java)
                .warn("Table has $columnCount cells but ${cols.size} columns; adding preview columns to preserve content")
            cols = cols + List(columnCount - cols.size) { ColSpec("left", null, flexibleWeight = 1.0) }
        }

        val trs = cellRows.joinToString("") { cells ->
            var cellIdx = 0
            val tds = cols.joinToString("") { col ->
                if (col.align == "space") {
                    "<td style=\"width:1em;border:none;\"></td>"
                } else {
                    val raw = if (cellIdx < cells.size) cells[cellIdx] else ""
                    cellIdx++
                    val style = buildString {
                        if (col.align != null) append("text-align:${col.align};")
                        if (!isTabularx && col.widthPct != null) append("width:${col.widthPct}%;")
                        if (isTabularx && col.flexibleWeight != null) {
                            append("white-space:normal;overflow-wrap:anywhere;")
                        } else if (isTabularx && col.widthCss == null) {
                            append("white-space:nowrap;")
                        }
                        append("padding:4px 8px;border:1px solid var(--border);vertical-align:top;")
                    }
                    val cellHtml = latexProseToHtmlWithMath(raw)
                    "<td style=\"$style\">$cellHtml</td>"
                }
            }
            "<tr>$tds</tr>"
        }

        val layout = if (isTabularx && cols.all { it.flexibleWeight != null || it.widthCss != null }) {
            "table-layout:fixed;"
        } else ""
        val colgroup = if (isTabularx) tabularxColgroup(cols, tableWidth) else ""
        out.append("""<table style="border:1px solid var(--border);margin:12px 0;width:$tableWidth;$layout">$colgroup$trs</table>""")
        i = endTag + endToken.length
    }
    return out.toString()
}

private fun splitTableCells(row: String): List<String> {
    val cells = mutableListOf<String>()
    var start = 0
    var i = 0
    while (i < row.length) {
        when (row[i]) {
            '\\' -> i++
            '{' -> {
                val close = findBalancedBrace(row, i)
                if (close >= 0) i = close
            }
            '&' -> {
                cells += row.substring(start, i).trim()
                start = i + 1
            }
        }
        i++
    }
    cells += row.substring(start).trim()
    return cells
}

private fun tabularxColgroup(cols: List<ColSpec>, tableWidth: String): String {
    val totalWeight = cols.sumOf { it.flexibleWeight ?: 0.0 }
    // TeX paragraph widths refer to the surrounding line, not to the requested table width.
    val tablePercent = tableWidth.removeSuffix("%").toDoubleOrNull().takeIf { tableWidth.endsWith("%") }
    fun fixedWidth(col: ColSpec): String? {
        val width = col.widthCss ?: return null
        val percent = width.removeSuffix("%").toDoubleOrNull().takeIf { width.endsWith("%") }
        return if (percent != null && tablePercent != null) "${percent / tablePercent * 100}%" else width
    }
    val fixedWidths = cols.mapNotNull { fixedWidth(it) }
    val remaining = (listOf("100%") + fixedWidths).joinToString(" - ")
    return cols.joinToString("", "<colgroup>", "</colgroup>") { col ->
        val width = when {
            col.flexibleWeight != null -> "calc(($remaining) * ${col.flexibleWeight / totalWeight})"
            col.widthCss != null -> fixedWidth(col)
            else -> null
        }
        if (width == null) "<col>" else """<col style="width:$width;">"""
    }
}

internal fun tableDimensionToCss(expr: String): String? {
    val compact = expr.replace(Regex("""\s+"""), "")
    val relative = Regex("""([0-9]*\.?[0-9]+)?\\(?:linewidth|textwidth|columnwidth|hsize)""")
        .matchEntire(compact)
    if (relative != null) {
        val factor = relative.groupValues[1].ifEmpty { "1" }.toDoubleOrNull() ?: return null
        val percent = factor * 100
        if (!percent.isFinite() || percent <= 0) return null
        return "$percent%"
    }
    val absolute = Regex("""([0-9]*\.?[0-9]+)(pt|pc|in|cm|mm|em|ex)""").matchEntire(compact)
        ?: return null
    val amount = absolute.groupValues[1].toDoubleOrNull() ?: return null
    return if (amount.isFinite() && amount > 0) compact else null
}

internal fun extractTableColumnTypes(source: String): Map<String, Macro> {
    val types = linkedMapOf<String, Macro>()
    val rx = Regex("""\\(?:new|renew)columntype\s*\{([^{}])\}\s*(?:\[\s*([0-9])\s*]\s*)?\{""")
    for (match in rx.findAll(source)) {
        val open = match.range.last
        val close = findBalancedBrace(source, open)
        if (close >= 0) types[match.groupValues[1]] = Macro(
            source.substring(open + 1, close),
            match.groupValues[2].toIntOrNull() ?: 0,
        )
    }
    return types
}

internal fun parseColSpecBalanced(
    spec: String,
    columnTypes: Map<String, Macro> = emptyMap(),
): List<ColSpec> = parseTableColumns(spec, columnTypes, emptySet())

private fun parseTableColumns(
    spec: String,
    columnTypes: Map<String, Macro>,
    expanding: Set<String>,
): List<ColSpec> {
    val cols = mutableListOf<ColSpec>()
    var i = 0
    var prefix = ""
    fun skipGroup(openAt: Int): Int = findBalancedBrace(spec, openAt).coerceAtLeast(openAt)
    fun nextNonWhitespace(from: Int): Int {
        var p = from
        while (p < spec.length && spec[p].isWhitespace()) p++
        return p
    }
    fun prefixAlignment(default: String): String =
        when (Regex("""\\(raggedright|raggedleft|centering)\b""").findAll(prefix).lastOrNull()?.groupValues?.get(1)) {
            "raggedright" -> "left"
            "raggedleft" -> "right"
            "centering" -> "center"
            else -> default
        }
    while (i < spec.length) {
        val alias = spec[i].toString()
        if (alias in columnTypes && alias !in expanding) {
            val macro = columnTypes.getValue(alias)
            val arguments = readTableMacroArguments(spec, i + 1, macro.nargs)
            if (arguments != null) {
                val replacement = substituteTableMacroArguments(macro.def, arguments.first)
                cols += parseTableColumns(prefix + replacement, columnTypes, expanding + alias)
                i = arguments.second
            } else {
                Logger.getInstance(LatexHtml::class.java).warn("Missing arguments for table column '$alias'")
                cols += ColSpec("left", null, flexibleWeight = 1.0)
                i++
            }
            prefix = ""
            continue
        }
        when (spec[i]) {
            'l' -> { cols += ColSpec("left", null); prefix = ""; i++ }
            'c' -> { cols += ColSpec("center", null); prefix = ""; i++ }
            'r' -> { cols += ColSpec("right", null); prefix = ""; i++ }
            'X' -> {
                val weight = Regex("""\\hsize\s*=\s*([0-9]*\.?[0-9]+)\s*\\hsize""")
                    .find(prefix)?.groupValues?.get(1)?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it > 0 } ?: 1.0
                cols += ColSpec(
                    prefixAlignment("justify"),
                    null,
                    flexibleWeight = weight,
                )
                prefix = ""
                i++
            }
            'p', 'm', 'b' -> {
                val o = nextNonWhitespace(i + 1)
                if (o < spec.length && spec[o] == '{') {
                    val c = findBalancedBrace(spec, o)
                    val widthExpr = if (c > o) spec.substring(o + 1, c) else ""
                    cols += ColSpec(prefixAlignment("left"), linewidthToPercent(widthExpr), tableDimensionToCss(widthExpr))
                    i = if (c > o) c + 1 else i + 1
                } else i++
                prefix = ""
            }
            '|', ' ' -> i++
            '{' -> i = skipGroup(i) + 1
            '@', '!', '>', '<' -> {
                val modifier = spec[i]
                val o = nextNonWhitespace(i + 1)
                if (o < spec.length && spec[o] == '{') {
                    val close = skipGroup(o)
                    if (modifier == '>') prefix += spec.substring(i, close + 1)
                    i = close + 1
                } else i++
            }
            '*' -> {
                val countOpen = nextNonWhitespace(i + 1)
                val countClose = findBalancedBrace(spec, countOpen)
                val groupOpen = if (countClose >= 0) nextNonWhitespace(countClose + 1) else -1
                val groupClose = findBalancedBrace(spec, groupOpen)
                val count = if (countClose >= 0) spec.substring(countOpen + 1, countClose).trim().toIntOrNull() else null
                if (count != null && count >= 0 && groupClose >= 0) {
                    val repeated = parseTableColumns(spec.substring(groupOpen + 1, groupClose), columnTypes, expanding)
                    repeat(count) { cols += repeated }
                    i = groupClose + 1
                } else i++
                prefix = ""
            }
            else -> {
                if (spec[i].isLetter()) {
                    val argument = readTableMacroArguments(spec, i + 1, 1)
                    val width = argument?.first?.singleOrNull()?.let(::tableDimensionToCss)
                    Logger.getInstance(LatexHtml::class.java)
                        .warn("Unresolved table column '$alias'; using a plain preview column")
                    cols += ColSpec(
                        prefixAlignment("left"), null, width,
                        flexibleWeight = if (width == null) 1.0 else null,
                    )
                    i = argument?.second ?: (i + 1)
                    prefix = ""
                } else i++
            }
        }
    }
    return cols
}

internal fun linewidthToPercent(expr: String): Int? {
    Regex("""^\s*([0-9]*\.?[0-9]+)\s*\\linewidth\s*$""").matchEntire(expr)?.let {
        val f = it.groupValues[1].toDoubleOrNull() ?: return null
        return (f * 100).toInt().coerceIn(1, 100)
    }
    Regex("""^\s*([0-9]{1,3})\s*%\s*$""").matchEntire(expr)?.let {
        return it.groupValues[1].toInt().coerceIn(1, 100)
    }
    return null
}

internal fun convertHref(s: String): String {
    var t = s.replace(Regex("""\\href\{([^}]*)\}\{([^}]*)\}""")) { m ->
        val url = m.groupValues[1]
        val txt = m.groupValues[2]
        """<a href="${TikzRenderer.escapeHtmlKeepBackslashes(url)}" target="_blank" rel="noopener">${TikzRenderer.escapeHtmlKeepBackslashes(txt)}</a>"""
    }
    t = t.replace(Regex("""\\url\{([^}]*)\}""")) { m ->
        val url = TikzRenderer.escapeHtmlKeepBackslashes(m.groupValues[1].trim())
        """<a href="$url" target="_blank" rel="noopener">$url</a>"""
    }
    return t
}

internal fun stripAuxDirectives(s: String): String {
    var t = s
    t = stripTitleAuthorDate(t)
    t = t.replace(Regex("""\\addcontentsline\{[^}]*\}\{[^}]*\}\{[^}]*\}"""), "")
    t = t.replace(Regex("""\\nocite\{[^}]*\}"""), "")
    t = t.replace(Regex("""\\bibliographystyle\{[^}]*\}"""), "")
    t = t.replace(
        Regex("""\\bibliography\{[^}]*\}"""),
        """<div style="opacity:.7;margin:8px 0;">[References: compile in PDF mode]</div>"""
    )
    return t
}

/** Strip \\title{}, \\author{}, \\date{} — they only set vars for \\maketitle, no visible output. */
internal fun stripTitleAuthorDate(s: String): String {
    var t = s
    for (cmd in listOf("title", "author", "date")) {
        val rx = Regex("""\\$cmd\s*\{""")
        var pos = 0
        val sb = StringBuilder(t.length)
        while (true) {
            val m = rx.find(t, pos) ?: break
            val open = m.range.last
            val close = findBalancedBrace(t, open)
            if (close < 0) {
                sb.append(t, pos, m.range.first + 1)
                pos = m.range.first + 1
                continue
            }
            sb.append(t, pos, m.range.first)
            pos = close + 1
        }
        sb.append(t, pos, t.length)
        t = sb.toString()
    }
    return t
}

internal fun convertTableEnvs(s: String): String {
    val rx = Regex("""\\begin\{table\}(?:\[[^\]]*])?(.+?)\\end\{table\}""", RegexOption.DOT_MATCHES_ALL)
    return rx.replace(s) { m ->
        var body = m.groupValues[1]
        var captionHtml = ""
        val capRx = Regex("""\\caption\{([^}]*)\}""")
        val cap = capRx.find(body)
        if (cap != null) {
            captionHtml = """<figcaption style="opacity:.8;margin:6px 0 10px;">${TikzRenderer.escapeHtmlKeepBackslashes(cap.groupValues[1])}</figcaption>"""
            body = body.replace(cap.value, "")
        }
        val labelMatch = Regex("""\\label\{([^}]*)\}""").find(body)
        val labelId = labelMatch?.groupValues?.getOrNull(1)?.trim()
        body = body.replace(Regex("""(?m)^\s*\\centering\b"""), "")
            .replace(Regex("""\\label\{[^}]*\}"""), "")
        val idAttr = if (labelId != null) """ id="$labelId" """ else " "
        """<figure style="margin:14px 0;"$idAttr>$body$captionHtml</figure>"""
    }
}

internal fun convertLongtablesToTables(s: String): String {
    val rx = Regex("""\\begin\{longtable\}\{(.*?)\}(.+?)\\end\{longtable\}""", RegexOption.DOT_MATCHES_ALL)
    return rx.replace(s) { m ->
        val colspec = m.groupValues[1]
        var body    = m.groupValues[2]

        val capRe = Regex("""\\caption\{([^}]*)\}\s*\\\\?""")
        var caption = ""
        capRe.find(body)?.let { cap ->
            caption = cap.value
            body    = body.replace(cap.value, "")
        }

        body = body
            .replace(Regex("""\\endfirsthead|\\endhead|\\endfoot|\\endlastfoot"""), "")
            .replace(Regex("""\\toprule|\\midrule|\\bottomrule"""), "")
            .trim()

        """
\begin{table}
$caption
\begin{tabular}{$colspec}
$body
\end{tabular}
\end{table}
        """.trimIndent()
    }
}

/** Strip `\\resizebox{w}{h}{body}` wrappers; keep inner body for TikZ/img rendering. */
internal fun unwrapResizebox(s: String): String {
    val token = "\\resizebox"
    val sb = StringBuilder(s.length)
    var i = 0
    var guard = 0
    while (i < s.length && guard++ < 5000) {
        val j = s.indexOf(token, i)
        if (j < 0) {
            sb.append(s, i, s.length)
            return sb.toString()
        }
        sb.append(s, i, j)
        var p = j + token.length
        repeat(2) {
            while (p < s.length && s[p].isWhitespace()) p++
            if (p >= s.length || s[p] != '{') {
                sb.append(s, j, s.length)
                return sb.toString()
            }
            val close = findBalancedBrace(s, p)
            if (close < 0) {
                sb.append(s, j, s.length)
                return sb.toString()
            }
            p = close + 1
        }
        while (p < s.length && s[p].isWhitespace()) p++
        if (p >= s.length || s[p] != '{') {
            sb.append(s, j, s.length)
            return sb.toString()
        }
        val bodyClose = findBalancedBrace(s, p)
        if (bodyClose < 0) {
            sb.append(s, j, s.length)
            return sb.toString()
        }
        sb.append(s, p + 1, bodyClose)
        i = bodyClose + 1
    }
    if (i < s.length) sb.append(s, i, s.length)
    return sb.toString()
}

internal fun convertSubfloats(s: String): String {
    val token = "\\subfloat"
    val sb = StringBuilder(s.length + 64)
    var i = 0
    var guard = 0
    val row = mutableListOf<String>()
    fun flushRow() {
        if (row.isEmpty()) return
        if (row.size == 1) {
            sb.append(row.single())
        } else {
            sb.append("""<div class="subfloat-row" style="display:flex;flex-wrap:wrap;gap:8px;justify-content:center;align-items:flex-start;">""")
            row.forEach { sb.append(it) }
            sb.append("</div>")
        }
        row.clear()
    }
    while (i < s.length && guard++ < 5000) {
        val j = s.indexOf(token, i)
        if (j < 0) {
            flushRow()
            sb.append(s, i, s.length)
            break
        }
        if (j > i) {
            val between = s.substring(i, j).trim()
            if (between.isNotEmpty() && !Regex("""^(\\hfill\s*)+$""").matches(between)) {
                flushRow()
                sb.append(s, i, j)
            }
        }
        var p = j + token.length
        var caption = ""
        if (p < s.length && s[p] == '[') {
            val rb = s.indexOf(']', p)
            if (rb < 0) {
                sb.append(s, j, s.length)
                return sb.toString()
            }
            caption = s.substring(p + 1, rb).trim()
            p = rb + 1
        }
        while (p < s.length && s[p].isWhitespace()) p++
        if (p >= s.length || s[p] != '{') {
            sb.append(s, j, s.length)
            return sb.toString()
        }
        val bodyClose = findBalancedBrace(s, p)
        if (bodyClose < 0) {
            sb.append(s, j, s.length)
            return sb.toString()
        }
        var body = s.substring(p + 1, bodyClose).trim()
        body = body.replace(Regex("""\\includegraphics(?:\[[^\]]*])?\{([^}]*)\}""")) { m ->
            val opts = Regex("""\\includegraphics(?:\[([^\]]*)])?\{([^}]*)\}""").find(m.value)
            val (optStr, path) = if (opts != null) opts.groupValues[1] to opts.groupValues[2] else "" to m.groupValues[1]
            val style = includeGraphicsStyle(optStr)
            when (val resolved = resolveImageForPreview(path)) {
                is PreviewImageResult.Ready -> """<img src="${resolved.url}" alt="" style="$style">"""
                is PreviewImageResult.Unavailable -> resolved.html
            }
        }
        if (body.contains("\\begin{tikzpicture}")) {
            // leave TikZ for later pass
        } else if (!body.contains("<img")) {
            body = latexProseToHtmlWithMath(body)
        }
        val capHtml = if (caption.isNotEmpty()) {
            """<figcaption style="font-size:0.85em;opacity:0.85;margin-top:4px;">${latexProseToHtmlWithMath(caption)}</figcaption>"""
        } else ""
        row.add("""<figure class="subfloat" style="flex:1;min-width:120px;text-align:center;margin:0;">$body$capHtml</figure>""")
        i = bodyClose + 1
    }
    flushRow()
    return sb.toString()
}

internal fun convertFigureEnvs(s: String): String {
    val rx = Regex("""\\begin\{figure\}(?:\[[^\]]*])?(.+?)\\end\{figure\}""", RegexOption.DOT_MATCHES_ALL)
    return rx.replace(s) { m ->
        var body = m.groupValues[1]

        body = convertSubfloats(body)

        body = body.replace(Regex("""(?m)^\s*\\setlength\{\\tabcolsep\}\{[^}]*}.*$"""), "")
            .replace(Regex("""(?m)^\s*\\renewcommand\{\\arraystretch\}\{[^}]*}.*$"""), "")

        var imgHtml = ""
        val inc = Regex("""\\includegraphics(?:\[[^\]]*])?\{([^}]*)\}""").find(body)
        if (inc != null) {
            val opts = Regex("""\\includegraphics(?:\[([^\]]*)])?\{([^}]*)\}""").find(inc.value)
            val (optStr, path) = if (opts != null) opts.groupValues[1] to opts.groupValues[2] else "" to inc.groupValues[1]
            val style = includeGraphicsStyle(optStr)
            when (val resolved = resolveImageForPreview(path)) {
                is PreviewImageResult.Ready ->
                    imgHtml = """<img src="${resolved.url}" alt="" style="$style">"""
                is PreviewImageResult.Unavailable -> imgHtml = resolved.html
            }
            body = body.replace(inc.value, "")
        }

        var captionHtml = ""
        run {
            val capIdx = body.indexOf("\\caption{")
            if (capIdx >= 0) {
                val open = body.indexOf('{', capIdx + "\\caption".length)
                val close = findBalancedBraceAllowMath(body, open)
                if (open >= 0 && close > open) {
                    val capTex = body.substring(open + 1, close)
                    captionHtml = """<figcaption style="opacity:.8;margin:6px 0 10px;">${latexProseToHtmlWithMath(capTex)}</figcaption>"""
                    body = body.removeRange(capIdx, close + 1)
                }
            }
        }

        val labelMatch = Regex("""\\label\{([^}]*)\}""").find(body)
        val labelId = labelMatch?.groupValues?.getOrNull(1)?.trim()
        body = body.replace(Regex("""\\centering"""), "")
            .replace(Regex("""\\label\{[^}]*\}"""), "")
            .trim()

        val hasSubEnv = Regex("""\\begin\{""").containsMatchIn(body)
        val rest = if (body.isNotEmpty()) {
            if (hasSubEnv) "<div>$body</div>" else "<div>${latexProseToHtmlWithMath(body)}</div>"
        } else ""

        val idAttr = if (labelId != null) """ id="$labelId" """ else " "
        """<figure style="margin:14px 0;text-align:center;"$idAttr>$imgHtml$captionHtml$rest</figure>"""
    }
}

internal fun convertTheBibliography(s: String): String {
    val rx = Regex(
        """\\begin\{thebibliography\}\{[^}]*\}(.+?)\\end\{thebibliography\}""",
        RegexOption.DOT_MATCHES_ALL
    )
    return rx.replace(s) { m ->
        val body = m.groupValues[1]
        val bibitemRx = Regex("""\\bibitem(?:\[[^\]]*\])?\{([^}]*)\}\s*(.*?)(?=\\bibitem(?:\[[^\]]*\])?\{|\z)""", RegexOption.DOT_MATCHES_ALL)
        val entries = bibitemRx.findAll(body).map { bm ->
            val key = htmlEscapeAll(bm.groupValues[1].trim())
            val content = convertUrlsInBibliography(bm.groupValues[2].trim())
            """<li id="$key">${TikzRenderer.escapeHtmlKeepBackslashes(content)}</li>"""
        }.toList()
        if (entries.isEmpty()) return@replace ""
        val lis = entries.joinToString("")
        """<h4>References</h4><ol style="margin:12px 0 12px 24px;">$lis</ol>"""
    }
}

private fun convertUrlsInBibliography(s: String): String =
    Regex("""\\url\{([^}]*)\}""").replace(s) { m ->
        val url = htmlEscapeAll(m.groupValues[1].trim())
        """<a href="$url">$url</a>"""
    }
