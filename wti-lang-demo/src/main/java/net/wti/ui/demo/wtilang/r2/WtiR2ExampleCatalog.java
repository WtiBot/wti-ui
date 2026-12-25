package net.wti.ui.demo.wtilang.r2;

import net.wti.ui.demo.wtilang.api.WtiDialectPin;
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus;
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Default example catalog for the r2 MVP demo.
///
/// Leads with the representative r2 structured document (`14-r2-fenced-code-blocks`) and
/// appends the existing built-in catalog entries verbatim so {@link BuiltInWtiExampleCatalog}
/// remains untouched.
public final class WtiR2ExampleCatalog implements WtiExampleCatalog {

    public static final String R2_MVP_EXAMPLE_ID = "14-r2-fenced-code-blocks";
    public static final String SCRATCH_REPORT_EXAMPLE_ID = "local-playtest-report";
    private static final String R2_MVP_RESOURCE = "/wti-lang-demo/examples/14-r2-fenced-code-blocks.wti";
    private static final String SCRATCH_REPORT_SOURCE = "# Playtest Notes\n\nWrite notes here. Use the toolbar for links, or type a label in brackets followed by an arrow and a matched pair of braces for an inline section.\n";

    private final List<WtiExampleEntry> entries;

    public WtiR2ExampleCatalog() {
        final List<WtiExampleEntry> combined = new ArrayList<WtiExampleEntry>();
        combined.add(new WtiExampleEntry(
                R2_MVP_EXAMPLE_ID,
                "00. R2 Structured Document (MVP)",
                "r2 fenced code, citations, & nested editing",
                "WTI-PARSER-01 r2 slices 1-3 (WtiBot/wti@d2dd13e4)",
                WtiFeatureStatus.WORKS,
                "Renders two-backtick fenced code, keeps @alice quote text and leading comma on one row, and supports scoped editing of the nested (review note) region with byte-exact saves.",
                "Strict edit validation rejects error diagnostics, unclosed quotes, and unclosed code spans so malformed drafts never overwrite the last good document.",
                "WtiR2BridgeSpec; WtiLangR2MvpAcceptanceSpec",
                loadExactUtf8Resource(R2_MVP_RESOURCE)));
        combined.add(new WtiExampleEntry(
                SCRATCH_REPORT_EXAMPLE_ID,
                "01. Local Playtest Report (Scratch)",
                "Disposable scratch document for local dogfooding",
                "LOCAL-GIT-EDITOR-DOGFOOD-01",
                WtiFeatureStatus.WORKS,
                "Clean editable starter for recording playtest notes, testing Save/reopen exact UTF-8 bytes, and switching examples safely.",
                "Saves go only to the configured disposable store directory (never LifeQuest or live boards).",
                "Playtest dogfooding",
                SCRATCH_REPORT_SOURCE));
        combined.addAll(new BuiltInWtiExampleCatalog().getEntries());
        this.entries = Collections.unmodifiableList(combined);
    }

    @Override
    public WtiDialectPin getDialectPin() {
        return WtiDialectPin.r2Pinned();
    }

    @Override
    public List<WtiExampleEntry> getEntries() {
        return entries;
    }

    @Override
    public WtiExampleEntry findById(String id) {
        if (id == null) {
            return null;
        }
        for (int i = 0; i < entries.size(); i++) {
            final WtiExampleEntry entry = entries.get(i);
            if (id.equals(entry.getId())) {
                return entry;
            }
        }
        return null;
    }

    private static String loadExactUtf8Resource(String resourcePath) {
        final InputStream stream = WtiR2ExampleCatalog.class.getResourceAsStream(resourcePath);
        if (stream == null) {
            throw new IllegalStateException("Missing r2 example resource: " + resourcePath);
        }
        try {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[1024];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read r2 example resource: " + resourcePath, ex);
        } finally {
            try {
                stream.close();
            } catch (IOException ignored) {
                // Close best-effort after read completes.
            }
        }
    }
}
