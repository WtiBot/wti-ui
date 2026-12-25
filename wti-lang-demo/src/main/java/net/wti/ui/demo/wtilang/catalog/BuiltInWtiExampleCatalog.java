package net.wti.ui.demo.wtilang.catalog;

import net.wti.ui.demo.wtilang.api.WtiDialectPin;
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Built-in ordered catalog of 13 WTI-lang demo examples bound to the pinned legacy parser
/// (`Wti.jjt` at `a28cd19` via `WtiLegacyDocSource`) and `WtiDocPage`.
///
/// Each example's source text is loaded verbatim as UTF-8 bytes from the classpath under
/// `wti-lang-demo/examples/*.wti` so line endings and trailing whitespace are never normalized.
/// Missing resources fail immediately with an {@link IllegalStateException}.
public final class BuiltInWtiExampleCatalog implements WtiExampleCatalog {

    private static final String RESOURCE_PREFIX = "wti-lang-demo/examples/";

    private final WtiDialectPin dialectPin;
    private final List<WtiExampleEntry> entries;
    private final Map<String, WtiExampleEntry> entriesById;

    /// Constructs the built-in catalog and eagerly loads all 13 example resources.
    public BuiltInWtiExampleCatalog() {
        this.dialectPin = WtiDialectPin.legacyPinned();
        final List<WtiExampleEntry> built = buildEntries();
        final Map<String, WtiExampleEntry> byId = new LinkedHashMap<String, WtiExampleEntry>();
        for (WtiExampleEntry entry : built) {
            if (byId.containsKey(entry.getId())) {
                throw new IllegalStateException("Duplicate example id: " + entry.getId());
            }
            byId.put(entry.getId(), entry);
        }
        this.entries = Collections.unmodifiableList(built);
        this.entriesById = byId;
    }

    /// @return the pinned legacy dialect, parser, and renderer revisions
    @Override
    public WtiDialectPin getDialectPin() {
        return dialectPin;
    }

    /// @return immutable ordered list of built-in demo examples
    @Override
    public List<WtiExampleEntry> getEntries() {
        return entries;
    }

    /// @param id unique example identifier
    /// @return the matching entry, or null when id is null or unknown
    @Override
    public WtiExampleEntry findById(String id) {
        if (id == null) {
            return null;
        }
        return entriesById.get(id);
    }

    /// Builds the ordered example list with metadata grounded in `Wti.jjt`, `FormatChars`,
    /// `WtiLegacyDocSource`, and `WtiDocPage`.
    private static List<WtiExampleEntry> buildEntries() {
        final List<WtiExampleEntry> list = new ArrayList<WtiExampleEntry>();

        list.add(entry(
                "01-plain-and-sections",
                "01. Plain Text and Sections",
                "Sections & line endings",
                "History #13 (pointer); WTI UI #3 (pointer)",
                WtiFeatureStatus.WORKS,
                "Multiple sections render in source order separated by sectionGap; single newlines remain rows in the same section.",
                "Wti.jjt accepts LF, CR, and CRLF via NEWLINE; WtiDocPage replaces line breaks inside word pieces with spaces. Catalog preserves exact bytes.",
                "WtiLegacyDocSourceSpec (general parsing); none yet for dedicated section-gap layout",
                "01-plain-and-sections.wti"));

        list.add(entry(
                "02-inline-formatting",
                "02. Inline Formatting",
                "FormatChars & WtiDocFormat",
                "History #13 (pointer); WTI #3 (pointer); WTI #12 (pointer)",
                WtiFeatureStatus.PARTIAL,
                "Parses *bold*, _italic_, ~underline~, +bigger+, -smaller-, and *_bold italic_* into WtiDocFormat flags.",
                "WtiDocStyle leaves rule null by default, so underline draws no line unless a skin supplies rule; bold/italic default to color tints. END_FORMAT requires trailing whitespace or punctuation until whitespace.",
                "none yet — covered by new demo spec (load/metadata only)",
                "02-inline-formatting.wti"));

        list.add(entry(
                "03-inline-code",
                "03. Inline Code",
                "Code spans",
                "WTI #10 (pointer-only r2 ref); History #13 (pointer)",
                WtiFeatureStatus.PARTIAL,
                "Single-backtick inline code spans (including escaped backticks) parse into WtiDocCode and render with style.code.",
                "Legacy Wti.jjt has no fenced triple-backtick or two-backtick code block rule (discussed as r2 pointer WTI #10). CodeAst strips outer backticks only and keeps escaped \\` backslashes verbatim. Unclosed single backtick eats to EOF.",
                "none yet — covered by new demo spec (load/metadata only)",
                "03-inline-code.wti"));

        list.add(entry(
                "04-bullets",
                "04. Bullets and List Quirks",
                "Lists & EOL backup",
                "History #13 (pointer); WTI #11 (pointer); WTI UI #12 (pointer)",
                WtiFeatureStatus.PARTIAL,
                "Indented * / ** and # / ## bullets parse with bulletLevel >= 1 and indent left by bulletLevel * style.indent.",
                "ORDERED_LIST and UNORDERED_LIST both require leading and trailing whitespace. A column-zero * is dropped by EOL/FormatAst. WtiDocPage draws ordered and unordered bullets with the same bullet glyph.",
                "none yet — covered by new demo spec (load/metadata only)",
                "04-bullets.wti"));

        list.add(entry(
                "05-links",
                "05. Links",
                "Internal & external links",
                "History #13 (pointer); WTI UI #3 (pointer)",
                WtiFeatureStatus.WORKS,
                "Inline [label](target), [target], and external scheme://... URLs parse into WtiDocLink and emit listener.linkOpened on click.",
                "WtiDocPage delegates navigation to the host listener. A leading [id] at section start is captured as SectionAst permalink and dropped by WtiLegacyDocSource. Escaped ] or ) ends labels early.",
                "WtiLegacyDocSourceSpec (\"links and references keep their place in order\")",
                "05-links.wti"));

        list.add(entry(
                "06-nested-inline-small",
                "06. Nested Inline Small Embeds",
                "Inline embeds (small)",
                "History #13 (pointer); WTI UI #19 (pointer); WTI UI #22 (pointer)",
                WtiFeatureStatus.WORKS,
                "Small inline embeds (x)<-{} expand directly below their row. Opening an inner non-empty inline embed gives the outer body top and bottom close rules.",
                "Inline nesting state is managed in WtiDocViewState by dotted AST address. Empty children do not trigger parent close rules.",
                "WtiLegacyDocSourceSpec; WtiEmptyEmbedSpec (close-rule promotion)",
                "06-nested-inline-small.wti"));

        list.add(entry(
                "07-nested-inline-large",
                "07. Nested Inline Large Embeds",
                "Inline embeds (large)",
                "History #13 (pointer); WTI UI #22 (pointer); WTI UI #23 (pointer)",
                WtiFeatureStatus.WORKS,
                "Large inline embeds (x)->{} expand at the end of their section with close rules above and below, plus an \"(opened below)\" marker that calls jumpTo.",
                "Scroll jumping requires WtiDocPage to sit inside a ScrollPane with vertical scrolling enabled.",
                "WtiJumpSpec (\"opened below jumps to the top of the rule\")",
                "07-nested-inline-large.wti"));

        list.add(entry(
                "08-separate-embeds",
                "08. Separate Embeds",
                "Separate page & peek embeds",
                "History #13 (pointer); WTI UI #3 (pointer); WTI UI #19 (pointer)",
                WtiFeatureStatus.WORKS,
                "Separate embeds [x]->{} (large/page) and [x]<-{} (small/peek), including nested child pages, call listener.separateEmbedOpened on click.",
                "WtiDocPage does not open side cards or rails itself; opening and closing child pages is the host shell's responsibility.",
                "WtiLegacyDocSourceSpec; WtiEmptyEmbedSpec (\"still activates exactly once\")",
                "08-separate-embeds.wti"));

        list.add(entry(
                "09-empty-and-duplicate-embeds",
                "09. Empty and Duplicate Embeds",
                "Embed identity & empty state",
                "History #13 (pointer); WTI UI #22 (pointer)",
                WtiFeatureStatus.WORKS,
                "Empty embeds stay closed with an \"(empty)\" marker and no click listener; two identical embeds remain distinct by dotted AST address.",
                "Stale saved view state referencing an empty embed address is dropped during layout before rendering.",
                "WtiEmptyEmbedSpec (empty markers & stale-open cleanup)",
                "09-empty-and-duplicate-embeds.wti"));

        list.add(entry(
                "10-arrow-and-escape-quirks",
                "10. Arrow and Escape Quirks",
                "Legacy lexer quirks",
                "History #13 (pointer); WTI #1 (pointer); WTI #4-#6 (pointer)",
                WtiFeatureStatus.PARTIAL,
                "Demonstrates space-before-arrow, +>/<+ arrows, escaped ] and ) in labels, and trailing comma after }.",
                "NestedAst checks startsWith(\"->\") without trimming, so (spaced) ->{}, +>, and <+ all parse as small. LINK/NOTE match the full token, then NestedAst.split() truncates at \\] or \\) and flips small=true. A leading embed followed by a comma starts a separate comma row.",
                "WtiLegacyDocSourceSpec (arrows fixture parses cleanly)",
                "10-arrow-and-escape-quirks.wti"));

        list.add(entry(
                "11-unsupported-nodes",
                "11. Unsupported Nodes",
                "Marker-only AST nodes",
                "History #13 (pointer); History #38/#41/#47/#48/#50/#74 (pointer)",
                WtiFeatureStatus.UNSUPPORTED,
                "@ref, @ref: \"quote\", /center command, \"quoted\", \"\"\"triple\"\"\", and ... fold parse into AST nodes emitted as faint WtiDocUnsupported markers.",
                "QualifiedReferenceAst drops its child quote/link in WtiLegacyDocSource (only @id is emitted). /center mutates parser globalState alignment, which WtiDocPage ignores. FoldAst emits kind \"fold\" with empty text.",
                "WtiLegacyDocSourceSpec (simple @ref order only); none yet for quote/command/fold",
                "11-unsupported-nodes.wti"));

        list.add(entry(
                "12-malformed-syntax",
                "12. Malformed Syntax",
                "Parse failure handling",
                "History #13 (pointer); WTI UI #3 (pointer)",
                WtiFeatureStatus.UNSUPPORTED,
                "Unmatched closing brace } triggers ParseException in Wti.jjt, returning WtiDocFailure with line/column; WtiDocPage renders a note and raw source verbatim.",
                "Failure message intentionally omits offending source text; raw text is displayed separately below the marker note.",
                "WtiLegacyDocSourceSpec (\"a document today's parser rejects becomes one failure\")",
                "12-malformed-syntax.wti"));

        list.add(entry(
                "13-combined-showcase",
                "13. Combined Showcase",
                "End-to-end document",
                "History #13 (pointer); WTI #7-#12 (pointer); WTI UI #3/#12/#19/#22/#23 (pointer)",
                WtiFeatureStatus.PARTIAL,
                "Exercises sections, inline formatting, inline code, indented bullets, links, small and large inline embeds, a separate embed, and an @ref marker together.",
                "Combines working features with known legacy caveats (default null underline rule, shared bullet glyph, host-handled links/separate embeds, marker-only @ref).",
                "none yet — covered by new demo spec (load/metadata only)",
                "13-combined-showcase.wti"));

        return list;
    }

    private static WtiExampleEntry entry(
            String id,
            String title,
            String featureArea,
            String questReferences,
            WtiFeatureStatus status,
            String expectedBehavior,
            String dialectLimitation,
            String testReference,
            String resourceFileName) {
        final String source = loadUtf8Resource(RESOURCE_PREFIX + resourceFileName);
        return new WtiExampleEntry(
                id,
                title,
                featureArea,
                questReferences,
                status,
                expectedBehavior,
                dialectLimitation,
                testReference,
                source);
    }

    /// Reads exact UTF-8 bytes of a classpath resource without altering line endings or whitespace.
    private static String loadUtf8Resource(String resourcePath) {
        ClassLoader loader = BuiltInWtiExampleCatalog.class.getClassLoader();
        if (loader == null) {
            loader = Thread.currentThread().getContextClassLoader();
        }
        if (loader == null) {
            throw new IllegalStateException("No ClassLoader available to load resource: " + resourcePath);
        }
        final InputStream stream = loader.getResourceAsStream(resourcePath);
        if (stream == null) {
            throw new IllegalStateException("Missing built-in WTI example resource: " + resourcePath);
        }
        try {
            return readAllUtf8(stream, resourcePath);
        } finally {
            try {
                stream.close();
            } catch (IOException ignored) {
                // Closing a classpath stream must not mask the original result or error.
            }
        }
    }

    private static String readAllUtf8(InputStream stream, String resourcePath) {
        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        final byte[] chunk = new byte[4096];
        try {
            int read = stream.read(chunk);
            while (read != -1) {
                buffer.write(chunk, 0, read);
                read = stream.read(chunk);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read built-in WTI example resource: " + resourcePath, e);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
