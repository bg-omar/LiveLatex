# LiveLatex JetBrains Plugin
<!-- Plugin description -->
**LiveLatex** is a little JetBrains sidekick for LaTeX: you type, you peek at a live HTML preview, and you don’t have to context-switch to a PDF every two minutes.

[<img src="https://raw.githubusercontent.com/bg-omar/LiveLatex/refs/heads/main/src/main/resources/META-INF/pluginIcon-64px.png?raw=true"/>]()

Writing [<img src="https://raw.githubusercontent.com/bg-omar/LiveLatex/refs/heads/main/src/main/resources/icons/LaTeX_logo-64px.png?raw=true"/>]() with fewer tab hops.

### What’s the idea? 🤔
- Open the **LaTeX Preview** tool window and watch the document update as you go (math, tables, figures — most everyday stuff works).
- **TikZ** gets extra love: there’s a click-and-drag canvas (knots and diagrams), and you can turn **LiveRender** on when you want TikZ compiled in the preview, or leave it off if you’d rather keep the IDE snappy.
- Tables, **insert image**, **\ref / \cite** from the right-click menu, and a shortcut to yank a section into its own file — basically the shortcuts I got tired of typing by hand.
- Runs anywhere JetBrains runs plugins (IDEA, PyCharm, WebStorm, …).

### Cool bits 🚀
- Live preview next to your editor  
- TikZ canvas (draw, knots, export) + optional LiveRender for TikZ in the preview  
- Table wizard + image insert  
- Zoom, jump to section, and preview options from the tool window  

### Honest disclaimer 😎
I built this for my own LaTeX workflow first — if it helps you too, great. Issues and ideas welcome on GitHub; stars and marketplace ratings always appreciated.
<!-- Plugin description end -->

## Building and running

The project targets Java 25 and IntelliJ Platform 2026.2. Install a JDK 25; Gradle's
Foojay toolchain resolver can also provision the required compiler. Use the checked-in
Gradle wrapper rather than a separately installed Gradle.

```sh
./gradlew buildPlugin       # Installable ZIP in build/distributions/
./gradlew test              # JUnit tests
./gradlew test --tests 'com.omariskandarani.livelatex.html.PipelineOrderTest'
./gradlew runIde            # Launch a sandbox IDE with LiveLatex and TeXiFy
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

In IntelliJ, open the repository as a Gradle project, set the Project SDK to JDK 25,
and reload the Gradle project. Under **Settings -> Build, Execution, Deployment ->
Build Tools -> Gradle**, use the wrapper and set both **Build and run using** and
**Run tests using** to **Gradle**. Use the **Run IDE with Plugin** run configuration
to try the plugin, or run `buildPlugin` from the Gradle tool window to package it.
The checked-in daemon JVM criteria select Java 22 separately from the Java 25
compilation toolchain; changing only IntelliJ's Gradle JVM does not override those criteria.

## Table preview

The HTML preview supports `tabular` and the
[`tabularx` package](https://texdoc.org/serve/tabularx/0). A `tabularx` table has a
target width; its `X` columns share the remaining space and wrap paragraph text:

```latex
\usepackage{tabularx}
\newcolumntype{Y}{>{\raggedright\arraybackslash}X}

% In the document body:
\begin{tabularx}{\linewidth}{lYY}
\textbf{Item} & \textbf{Description} & \textbf{Notes} \\
Example & A longer description wraps in this column. & More text here. \\
\end{tabularx}
```

Preview support includes mixed `l`/`c`/`r`, fixed-width paragraph and `X` columns,
`>{\raggedright\arraybackslash}X` (also `\raggedleft` and `\centering`),
`\hsize` weight modifiers, repeated specs such as `*{2}{X}`, and
`\newcolumntype`/`\renewcolumntype` aliases, including parameterized columns such
as `\newcolumntype{C}[1]{>{\centering\arraybackslash}p{#1}}`.
The optional `[t]`/`[b]` position
argument is accepted. Tables also work inside `table` and `center` environments.

When previewing a document, table definitions are also read from explicitly
referenced local `.cls`, `.sty`, and input files, including inherited classes.
Row-producing helpers defined with `\newcommand` are expanded for table preview;
custom row colors and rules are simplified. These definitions are not inserted
into the source text or its navigation maps.

When previewing a chapter without its preamble, unresolved column types still
produce plain columns (a braced width is used when recognizable). Unknown
single-argument row helpers containing `&` are displayed as a row, and unresolved
standalone table commands are omitted. Additional cells are retained even if the
column spec could not be fully resolved. These fallbacks log warnings and favor
readable content over matching custom styling.

Widths can use `\linewidth`, `\textwidth`, `\columnwidth`, or `\hsize`, optionally
with a numeric factor, or explicit `pt`, `pc`, `in`, `cm`, `mm`, `em`, or `ex`
dimensions. Layout uses browser table sizing rather than TeX's iterative
measurement, so it is an approximation of PDF output. Arbitrary TeX length
expressions are not evaluated; unsupported table widths use the full preview
width and log a warning. The Generate Table wizard continues to emit `tabular`.

## Build troubleshooting

### "PKIX path building failed" / "unable to find valid certification path"

This means your JVM does not trust the SSL certificate for Gradle’s servers (common behind corporate proxies or custom CAs).

Use the default JVM truststore on macOS/Linux. The `Windows-ROOT` settings in
`gradle.properties` are optional Windows-only settings and must remain commented out
on other operating systems.

**Option A – Use a trusted JDK for Gradle**
Configure a Gradle daemon JDK that trusts your network's certificates. This repository
uses `gradle/gradle-daemon-jvm.properties` to select the daemon JVM, which takes
precedence over IntelliJ's **Gradle JVM** setting.

**Option B – Import the CA certificate into your JDK**  
1. Find your JDK’s `cacerts` (e.g. `C:\Program Files\Java\jdk-21\lib\security\cacerts`).  
2. Export the root/CA certificate your proxy or company uses (e.g. from browser: lock icon → Certificate → export).  
3. Import it:  
   `keytool -import -alias gradle -keystore "C:\path\to\jdk\lib\security\cacerts" -file your-ca.cer`  
   Default password is `changeit`.  
4. Restart the Gradle daemon: `.\gradlew --stop`, then sync again.

**Option C – Point Gradle at a custom truststore**  
If you use a separate truststore file, add to `gradle.properties` (with your paths):