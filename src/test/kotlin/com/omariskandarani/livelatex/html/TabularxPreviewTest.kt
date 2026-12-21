package com.omariskandarani.livelatex.html

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class TabularxPreviewTest {
    private val customTable = """
        \begin{table}[H]
        \centering
        \caption{Custom column mapping}
        \label{tab:custom_mapping}
        \begin{customtableformat}
        \begin{tabularx}{\textwidth}{@{}C{0.05\textwidth}B{0.20\textwidth}Y L{0.23\textwidth} C{0.10\textwidth}@{}}
        \customtableheader{\textbf{No.} & \textbf{Name} & \textbf{Meaning} & \textbf{Field} & \textbf{Type}}
        1 & Created & Creation date & \texttt{DATA-CREATED} & DATS \\
        2 & Reference & External reference & \texttt{DATA-REF} & CHAR 20 \\
        \customtablefooter
        \end{tabularx}
        \end{customtableformat}
        \end{table}
    """.trimIndent()

    private val customDefinitions = """
        \newcolumntype{C}[1]{>{\centering\arraybackslash}p{#1}}
        \newcolumntype{B}[1]{>{\bfseries\raggedright\arraybackslash}p{#1}}
        \newcolumntype{L}[1]{>{\raggedright\arraybackslash}p{#1}}
        \newcolumntype{Y}{>{\raggedright\arraybackslash}X}
        \newcommand{\customtableheader}[1]{\toprule\rowcolor{orange!30}[0pt][0pt]#1\\\midrule}
        \newcommand{\customtablefooter}{\bottomrule}
    """.trimIndent()

    @After
    fun tearDown() {
        currentBaseDir = null
        TikzRenderer.currentBaseDir = null
        lineMapOrigToMergedJson = null
        lineMapMergedToOrigJson = null
        charMapOrigToMergedJson = null
        charMapMergedToOrigJson = null
        srcMapJson = null
        lastCharOrigToMerged = intArrayOf()
        lastCharMergedToOrig = intArrayOf()
    }

    @Test
    fun xColumns_shareWidthAndWrapText() {
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{XX}First paragraph & Second paragraph \\ A & B\end{tabularx}"""
        )
        assertTrue(html.contains("width:100.0%;table-layout:fixed;"))
        assertEquals(2, Regex("""<col style="width:calc\(\(100%\) \* 0\.5\);">""").findAll(html).count())
        assertEquals(4, Regex("<td ").findAll(html).count())
        assertEquals(4, Regex("white-space:normal;overflow-wrap:anywhere;").findAll(html).count())
        assertFalse(html.contains("\\begin"))
        assertFalse(html.contains("\\end"))
    }

    @Test
    fun widthAndPosition_areParsedBeforeColumnSpec() {
        for ((width, css) in listOf(
            """0.75\textwidth""" to "75.0%",
            """\columnwidth""" to "100.0%",
            "250pt" to "250pt",
            "12cm" to "12cm",
        )) {
            val html = convertTabulars(
                """\begin{tabularx} {$width} [t] {lX} Label & A paragraph\end{tabularx}"""
            )
            assertTrue(html, html.contains("width:$css;"))
            assertEquals(2, Regex("<td ").findAll(html).count())
            assertTrue(html.contains("A paragraph"))
            assertFalse(html.contains("[t]"))
        }
    }

    @Test
    fun fixedAndFlexibleColumns_keepFixedWidthsAndShareRemainder() {
        val html = convertTabulars(
            """\begin{tabularx}{\textwidth}{p{2cm}XX}Label & One & Two\end{tabularx}"""
        )
        assertTrue(html.contains("""<col style="width:2cm;">"""))
        assertEquals(2, Regex("""width:calc\(\(100% - 2cm\) \* 0\.5\)""").findAll(html).count())
        assertTrue(html.contains("table-layout:fixed;"))
    }

    @Test
    fun fixedParagraphWidth_isRelativeToSurroundingLineNotTable() {
        val html = convertTabulars(
            """\begin{tabularx}{0.5\linewidth}{p{0.2\linewidth}X}Label & Paragraph\end{tabularx}"""
        )
        assertTrue(html.contains("""<col style="width:40.0%;">"""))
        assertTrue(html.contains("width:calc((100% - 40.0%) * 1.0);"))
    }

    @Test
    fun tabularnewline_isARowSeparator() {
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{XX}A & B\tabularnewline[2pt] C & D\tabularnewline\end{tabularx}"""
        )
        assertEquals(2, Regex("<tr>").findAll(html).count())
        assertEquals(4, Regex("<td ").findAll(html).count())
        assertTrue(html.contains(">D</td>"))
        assertFalse(html.contains("\\tabularnewline"))
    }

    @Test
    fun xModifiers_controlAlignmentAndRelativeWidths() {
        val cols = parseColSpecBalanced(
            """>{\raggedright\arraybackslash\hsize=.5\hsize}X>{\centering\arraybackslash\hsize=1.5\hsize}X>{\raggedleft\arraybackslash}X"""
        )
        assertEquals(listOf("left", "center", "right"), cols.map { it.align })
        assertEquals(listOf(0.5, 1.5, 1.0), cols.map { it.flexibleWeight })
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{>{\hsize=.5\hsize}X>{\hsize=1.5\hsize}X}One & Two\end{tabularx}"""
        )
        assertTrue(html.contains("width:calc((100%) * 0.25);"))
        assertTrue(html.contains("width:calc((100%) * 0.75);"))
    }

    @Test
    fun repeatedColumnSpecsAndAliases_keepAllCells() {
        val types = extractTableColumnTypes(
            """\newcolumntype{Y}{>{\centering\arraybackslash}X}\newcolumntype{Z}{Y}"""
        )
        val cols = parseColSpecBalanced("""@{}l*{2}{Z}@{}""", types)
        assertEquals(listOf("left", "center", "center"), cols.map { it.align })
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{l*{2}{Z}}Label & One & Two\end{tabularx}""", types
        )
        assertEquals(3, Regex("<td ").findAll(html).count())
        assertTrue(html.contains(">Two</td>"))
    }

    @Test
    fun parameterizedColumnAliases_preserveWidthsAndAlignment() {
        val types = extractTableColumnTypes(customDefinitions)
        val cols = parseColSpecBalanced(
            """@{}C{0.05\textwidth}B{0.20\textwidth}Y L{0.23\textwidth}C{0.10\textwidth}@{}""", types
        )
        assertEquals(5, cols.size)
        assertEquals(listOf("center", "left", "left", "left", "center"), cols.map { it.align })
        assertEquals(listOf("5.0%", "20.0%", null, "23.0%", "10.0%"), cols.map { it.widthCss })
        assertEquals(1.0, cols[2].flexibleWeight)
    }

    @Test
    fun parameterizedAliases_canUseMultipleArgumentsAndOtherAliases() {
        val types = extractTableColumnTypes(
            """
                \newcolumntype{P}[2]{>{#1}p{#2}}
                \newcolumntype{C}[1]{P{\centering\arraybackslash}{#1}}
                \renewcolumntype{Y}{X}
            """.trimIndent()
        )
        val cols = parseColSpecBalanced("""C{2cm}Y""", types)
        assertEquals(2, cols.size)
        assertEquals("center", cols[0].align)
        assertEquals("2cm", cols[0].widthCss)
        assertEquals(1.0, cols[1].flexibleWeight)
    }

    @Test
    fun unknownColumnsAndHeaderHelpers_stillShowEveryCell() {
        val html = LatexHtml.wrap(customTable)
        assertCustomTableContent(html)
        assertTrue(html.contains("width:5.0%;"))
        assertFalse(html.contains("\\customtableheader"))
        assertFalse(html.contains("\\customtablefooter"))
    }

    @Test
    fun tableMacrosAndParameterizedAliases_workFromPreamble() {
        val html = LatexHtml.wrap("$customDefinitions\n\\begin{document}\n$customTable\n\\end{document}")
        assertCustomTableContent(html)
        val table = Regex("""<table\b.*?</table>""", RegexOption.DOT_MATCHES_ALL).find(html)!!.value
        assertTrue(table.contains("text-align:center;"))
        assertFalse(table.contains("\\rowcolor"))
        assertFalse(table.contains("\\customtableheader"))
        assertFalse(table.contains("\\customtablefooter"))
    }

    @Test
    fun localClassAndPackageDefinitions_areLoadedWithoutChangingSourceMaps() {
        val directory = Files.createTempDirectory("ll-table-class").toFile()
        try {
            directory.resolve("base.cls").writeText("\\RequirePackage{columns}\n$customDefinitions")
            directory.resolve("columns.sty").writeText("""\newcolumntype{Z}[1]{p{#1}}""")
            directory.resolve("wrapper.cls").writeText("""\LoadClass{base}""")
            directory.resolve("chapter.tex").writeText(customTable)
            val source = "\\documentclass{wrapper}\n\\begin{document}\n\\input{chapter}\n\\end{document}"
            val html = LatexHtml.wrapWithInputs(source, directory.resolve("main.tex").absolutePath)
            assertCustomTableContent(html)
            val table = Regex("""<table\b.*?</table>""", RegexOption.DOT_MATCHES_ALL).find(html)!!.value
            assertTrue(table.contains("text-align:center;"))
            assertFalse(table.contains("\\rowcolor"))
            assertEquals(source.length + 1, lastCharOrigToMerged.size)
            val definitions = collectLocalTableDefinitions(source, directory.absolutePath)
            assertTrue(extractTableColumnTypes(definitions).containsKey("Z"))
        } finally {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
        }
    }

    @Test
    fun unknownSpecsAndExtraCells_areNotSilentlyDiscarded() {
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{Q{2cm}}One & Two & Three\\Four & Five & Six\end{tabularx}"""
        )
        assertEquals(6, Regex("<td ").findAll(html).count())
        assertTrue(html.contains(">Three</td>"))
        assertTrue(html.contains(">Six</td>"))
    }

    @Test
    fun recursiveColumnAliases_fallBackWithoutLooping() {
        val types = extractTableColumnTypes("""\newcolumntype{Y}{Z}\newcolumntype{Z}{Y}""")
        val html = convertTabulars("""\begin{tabularx}{\linewidth}{Y}Visible\end{tabularx}""", types)
        assertTrue(html.contains(">Visible</td>"))
    }

    private fun assertCustomTableContent(html: String) {
        val table = Regex("""<table\b.*?</table>""", RegexOption.DOT_MATCHES_ALL).find(html)!!.value
        assertEquals(table, 3, Regex("<tr>").findAll(table).count())
        assertEquals(table, 15, Regex("<td ").findAll(table).count())
        assertTrue(table.contains("No."))
        assertTrue(table.contains("CHAR 20"))
        assertTrue(table.contains("DATA-CREATED"))
        assertTrue(table.contains("<strong>"))
        assertTrue(html.contains("""id="tab:custom_mapping""""))
        assertFalse(table.contains("%%LLA{"))
    }

    @Test
    fun dimensions_rejectUnsafeOrUnsupportedCss() {
        assertNull(tableDimensionToCss("1cm;background:red"))
        assertNull(tableDimensionToCss("""\customlength"""))
        assertNull(tableDimensionToCss("-2cm"))
        assertNull(tableDimensionToCss("0cm"))
    }

    @Test
    fun escapedAmpersand_staysInsideCell() {
        val html = convertTabulars(
            """\begin{tabularx}{\linewidth}{XX}Research \& development & Other\end{tabularx}"""
        )
        assertTrue(html.contains("Research &amp; development"))
        assertTrue(html.contains(">Other</td>"))
        assertEquals(2, Regex("<td ").findAll(html).count())
    }

    @Test
    fun malformedHeader_preservesSourceAndStillConvertsFollowingTable() {
        val source = """\begin{tabularx} missing width \end{tabularx}"""
        assertEquals(source, convertTabulars(source))
        val html = convertTabulars(
            source + """\begin{tabularx}{\linewidth}{X}Valid\end{tabularx}"""
        )
        assertTrue(html.startsWith(source))
        assertTrue(html.contains(">Valid</td>"))
    }

    @Test
    fun sanitizerAndSourceAnchors_preserveTabularxSyntax() {
        val table = """
            \begin{tabularx}{\textwidth}{XX}
            First & Second \\
            One & Two
            \end{tabularx}
        """.trimIndent()
        assertEquals(table, sanitizeForMathJaxProse(table))
        val planted = plantSourceLineAnchors("Before\n$table\nAfter\n", absOffset = 1)
        val inside = planted.substringAfter("\\begin{tabularx}").substringBefore("\\end{tabularx}")
        assertFalse(inside.contains("%%LLA{"))
        assertTrue(planted.substringAfter("\\end{tabularx}").contains("%%LLA{"))
    }

    @Test
    fun wrap_rendersStandaloneAndFloatingTablesWithMathAndFormatting() {
        val source = """
            \documentclass{article}
            \usepackage{tabularx}
            \newcolumntype{Y}{>{\centering\arraybackslash}X}
            \begin{document}
            Before.
            \begin{tabularx}{0.8\textwidth}[b]{lYY}
            Label & \textbf{Bold} & ${'$'}\alpha${'$'} \\
            Next & One & Two
            \end{tabularx}
            \begin{table}[htbp]
            \centering
            \caption{A table}\label{tab:example}
            \begin{tabularx}{\linewidth}{>{\centering\arraybackslash}X X}
            Left & Right \\
            \end{tabularx}
            \end{table}
            After.
            \end{document}
        """.trimIndent()
        val fullHtml = LatexHtml.wrap(source)
        val tables = Regex("""<table\b.*?</table>""", RegexOption.DOT_MATCHES_ALL).findAll(fullHtml).toList()
        val html = tables.joinToString("") { it.value }
        assertEquals(2, Regex("<table ").findAll(html).count())
        assertEquals(8, Regex("<td ").findAll(html).count())
        assertTrue(html.contains("width:80.0%;"))
        assertTrue(html.contains("<strong>"))
        assertTrue(html.contains("""$\alpha$"""))
        assertTrue(fullHtml.contains("""id="tab:example""""))
        assertTrue(fullHtml.contains("<figcaption"))
        assertTrue(html.contains("text-align:center;"))
        assertTrue(tables[1].value.contains("text-align:center;"))
        assertFalse(html.contains("\\begin{tabularx}"))
        assertFalse(html.contains("\\end{tabularx}"))
        assertFalse(html.contains("\\arraybackslash"))
        assertFalse(html.contains("%%LLA{"))
    }

    @Test
    fun wrap_centeredTableRetainsColumnModifiersAndEscapedAmpersands() {
        val fullHtml = LatexHtml.wrap(
            """
                \begin{document}
                \begin{center}
                \begin{tabularx}{\linewidth}{>{\raggedleft\arraybackslash}X X}
                Research \& development & Other \\
                \end{tabularx}
                \end{center}
                \end{document}
            """.trimIndent()
        )
        val html = Regex("""<table\b.*?</table>""", RegexOption.DOT_MATCHES_ALL).find(fullHtml)!!.value
        assertEquals(2, Regex("<td ").findAll(html).count())
        assertTrue(html.contains("text-align:right;"))
        assertTrue(html.contains("Research"))
        assertTrue(html.contains("&amp;"))
        assertTrue(html.contains("Other"))
        assertFalse(html.contains("\\arraybackslash"))
    }
}
