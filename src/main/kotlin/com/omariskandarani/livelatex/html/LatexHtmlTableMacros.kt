package com.omariskandarani.livelatex.html

import com.intellij.openapi.diagnostic.Logger
import java.io.File
import java.io.IOException

internal fun readTableMacroArguments(text: String, start: Int, count: Int): Pair<List<String>, Int>? {
    val arguments = mutableListOf<String>()
    var p = start
    repeat(count) {
        while (p < text.length && text[p].isWhitespace()) p++
        val close = findBalancedBrace(text, p)
        if (close < 0) return null
        arguments += text.substring(p + 1, close)
        p = close + 1
    }
    return arguments to p
}

internal fun substituteTableMacroArguments(definition: String, arguments: List<String>): String =
    Regex("""#([1-9])""").replace(definition) { match ->
        arguments.getOrNull(match.groupValues[1].toInt() - 1) ?: match.value
    }

/** Read only explicitly referenced local classes/packages, without inserting them into source maps. */
internal fun collectLocalTableDefinitions(source: String, baseDir: String?): String {
    if (baseDir == null) return source
    val definitions = StringBuilder()
    val seen = mutableSetOf<String>()
    val reference = Regex(
        """\\(documentclass|LoadClass|LoadClassWithOptions|usepackage|RequirePackage|RequirePackageWithOptions|input|include)\s*(?:\[[^\]]*]\s*)?\{([^}]+)}"""
    )
    fun collect(text: String, directory: File, depth: Int) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException("Table definition loading cancelled")
        if (depth > 16) {
            Logger.getInstance(LatexHtml::class.java).warn("Table definition loading stopped at nesting depth 16")
            return
        }
        for (match in reference.findAll(stripLineComments(text))) {
            val extension = when (match.groupValues[1]) {
                "documentclass", "LoadClass", "LoadClassWithOptions" -> "cls"
                "input", "include" -> "tex"
                else -> "sty"
            }
            for (name in match.groupValues[2].split(',')) {
                val path = name.trim()
                if (path.isEmpty() || path.contains('\\') || path.contains('#')) continue
                val file = File(directory, if (File(path).extension.isEmpty()) "$path.$extension" else path)
                try {
                    if (!file.isFile || !seen.add(file.canonicalPath)) continue
                    val content = stripLineComments(file.readText())
                    collect(content, file.parentFile, depth + 1)
                    definitions.append(content).append('\n')
                } catch (e: IOException) {
                    Logger.getInstance(LatexHtml::class.java).warn("Cannot read table definitions from $file", e)
                }
            }
        }
    }
    collect(source, File(baseDir), 0)
    return definitions.append(source).toString()
}

/** Expand row-producing helpers only; arbitrary class macros remain outside this preview subset. */
internal fun expandTableRowMacros(body: String, macros: Map<String, Macro>): String {
    val command = Regex("""\\([A-Za-z@]+)""")
    val structural = Regex("""\\(?:toprule|midrule|bottomrule|hline|rowcolor|tabularnewline)\b|\\\\""")
    var text = body
    repeat(8) {
        val out = StringBuilder()
        var pos = 0
        for (match in command.findAll(text)) {
            if (match.range.first < pos) continue
            val name = match.groupValues[1]
            val macro = macros[name]
            val rowMacro = macro?.takeIf { structural.containsMatchIn(it.def) }
            val arguments = readTableMacroArguments(text, match.range.last + 1, rowMacro?.nargs ?: 1)
                ?: continue
            val replacement = if (rowMacro != null) {
                var expanded = substituteTableMacroArguments(rowMacro.def, arguments.first).trim()
                if (expanded.startsWith("{") && findBalancedBrace(expanded, 0) == expanded.lastIndex) {
                    expanded = expanded.substring(1, expanded.lastIndex)
                }
                expanded
            } else {
                val argument = arguments.first.single()
                if (!Regex("""(?<!\\)&""").containsMatchIn(argument) || name in setOf("multicolumn", "multirow")) continue
                Logger.getInstance(LatexHtml::class.java)
                    .warn("Unresolved table row wrapper '\\$name'; displaying its cells without custom styling")
                "$argument \\\\"
            }
            out.append(text, pos, match.range.first).append(replacement)
            pos = arguments.second
        }
        out.append(text, pos, text.length)
        val expanded = out.toString()
        if (expanded == text) return text
        text = expanded
    }
    Logger.getInstance(LatexHtml::class.java).warn("Table macro expansion stopped after eight passes")
    return text
}
