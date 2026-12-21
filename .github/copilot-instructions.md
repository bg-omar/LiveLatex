# LiveLatex repository instructions

## Build and test

This is a Kotlin/JVM JetBrains IDE plugin, built with the Gradle wrapper and the
IntelliJ Platform Gradle plugin. The compilation toolchain and bytecode target are
Java 25; the platform dependency is selected by `platformVersion` in
`gradle.properties`. Foojay resolves toolchains. The separately configured daemon
JVM is selected by `gradle/gradle-daemon-jvm.properties` (currently Java 22).

Run from the repository root:

```sh
./gradlew buildPlugin
./gradlew test
./gradlew test --tests 'com.omariskandarani.livelatex.html.PipelineOrderTest'
./gradlew test --tests 'com.omariskandarani.livelatex.html.PipelineOrderTest.inlineInputs_resolvesChildContent'
./gradlew runIde
```

`buildPlugin` produces the installable ZIP in `build/distributions/`. `runIde`
launches a sandbox IDE with TeXiFy installed, but TeXiFy is not a required runtime
dependency of LiveLatex. Before each sandbox launch,
`clearLiveLatexSandboxSettings` removes sandbox `livelatex.xml` so What's New
appears again. IntelliJ builds and tests should be delegated to Gradle.
On Windows use `gradlew.bat`. Keep the optional `Windows-ROOT` truststore
properties commented out on macOS/Linux.
Kotlin uses the official code style (`kotlin.code.style=official`); no separate
lint task or lint plugin is configured.

Tests use JUnit 4 (`org.junit.Test`), including plain Kotlin helper tests. For
pipeline changes consult `TEST_COVERAGE.md`, the characterization tests, and the
small fixtures in `src/test/resources/canon-fixtures/`. Characterization tests
can deliberately preserve imperfect existing behavior; inspect their `NOTE`
comments before changing expectations. Some integration tests use
`LiveLatex_full_probes/` and assumptions to skip unavailable fixtures/tools.
External TikZ rendering requires `pdflatex` and a PDF converter such as `dvisvgm`
or `pdf2svg` on PATH.

## Architecture

- `META-INF/plugin.xml` registers actions, the LaTeX Preview tool window,
  application settings, and the project preview service. JCEF is an optional
  descriptor dependency via `livelatex-jcef.xml`; the tool-window factory checks
  `JBCefApp.isSupported()` before creating the browser.
- `LatexPreviewToolWindowFactory` creates the JCEF/Swing UI and title actions,
  then attaches it to the project-scoped `LatexPreviewService`. The service
  binds editor/document events, debounces preview rebuilds, maintains caches,
  and connects editor navigation/selection and browser JavaScript through
  `JBCefJSQuery`.
- `LatexHtml.wrapWithInputs` resolves included TeX relative to the main file and
  prepares original-to-merged line/character maps. `LatexHtml.wrap` handles a
  standalone source string. Both feed the ordered conversion pipeline in
  `wrapInternal`: macro/preamble preparation, TikZ/picture conversion,
  prose/block conversion, inline formatting, source anchors, source mapping,
  then the HTML/MathJax shell in `LatexHtmlTemplate.kt`.
- Parsing, macros, prose, block conversion, and sanitization are split into
  `LatexHtml*.kt` helpers. Math is preserved for MathJax rather than compiled as
  a whole-document PDF. `SourceMapBuilder` and the template's JavaScript work
  together to implement source/preview synchronization.
- `TikzRenderer`, `PictureRenderer`, and `LatexHtmlTikz` handle external TeX
  rendering and cached images. With LiveRender off, placeholders register jobs
  in `LatexTikzJobStore` for per-figure browser requests. TikZ canvas editing
  lives separately in actions and writes figures back to editor documents.

## Cross-cutting conventions

- Preserve the `PIPELINE_ORDER` contract documented in `LatexHtml.kt`; conversion
  ordering is observable and covered by `PipelineOrderTest`. Keep math regions
  intact and use the existing balanced-brace parsing helpers for nested TeX
  arguments.
- Source anchors and original/merged maps must survive preprocessing and HTML
  conversion. Changes to input expansion, whitespace, or block structure can
  affect scroll, caret, selection, and section navigation, not just rendering.
- Preview rendering mutates shared `LatexHtml`/renderer state. The service uses
  a single-thread preview executor and a separate single-thread TikZ executor;
  preserve cancellation/generation checks so stale results cannot update the
  current page. Browser and Swing updates are posted to the EDT.
- Editor insertions/replacements use `WriteCommandAction` for undo support.
  Actions generally declare `ActionUpdateThread.BGT`; keep UI work out of
  background action updates.
- `LiveLatexSettings` is application-scoped persistent state in `livelatex.xml`;
  loading settings deliberately resets LiveRender to off. Preview state belongs
  to the project service, not to application settings.
- Plugin version and compatibility bounds come from `gradle.properties`.
  `patchPluginXml` extracts the description between the exact README plugin
  description markers. Change notes come from `CHANGELOG.md`, which is also
  packaged under `META-INF`; preserve those inputs when updating metadata.
