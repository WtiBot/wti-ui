package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Persists ordered multi-panel board card metadata (stable doc IDs, titles, read-only flags)
/// inside {@link WtiDocumentStore} and loads exact saved bytes per card ID.
final class WtiBoardManifestStore {

    static final String MANIFEST_DOC_ID = "__wti-board-manifest__";

    static final class CardSpec {
        final String docId;
        final String title;
        final boolean readOnly;

        CardSpec(String docId, String title, boolean readOnly) {
            this.docId = sanitizeField(docId);
            this.title = sanitizeField(title);
            this.readOnly = readOnly;
        }
    }

    private WtiBoardManifestStore() {
    }

    static List<CardSpec> loadManifest(WtiDocumentStore store) {
        if (store == null) {
            return Collections.emptyList();
        }
        try {
            if (!store.exists(MANIFEST_DOC_ID)) {
                return Collections.emptyList();
            }
            final byte[] raw = store.load(MANIFEST_DOC_ID);
            if (raw == null || raw.length == 0) {
                return Collections.emptyList();
            }
            final String text = new String(raw, StandardCharsets.UTF_8);
            final String[] lines = text.split("\\r?\\n");
            final List<CardSpec> out = new ArrayList<CardSpec>();
            for (int i = 0; i < lines.length; i++) {
                final String line = lines[i];
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                final String[] parts = line.split("\t", 3);
                if (parts.length < 3 || parts[0].isEmpty()) {
                    continue;
                }
                out.add(new CardSpec(parts[0], parts[2], Boolean.parseBoolean(parts[1])));
            }
            return out;
        } catch (IOException ignored) {
            return Collections.emptyList();
        }
    }

    static boolean saveManifest(WtiDocumentStore store, List<CardSpec> specs) {
        if (store == null || specs == null) {
            return false;
        }
        final StringBuilder sb = new StringBuilder();
        sb.append("# wti-board-manifest v1\n");
        for (int i = 0; i < specs.size(); i++) {
            final CardSpec s = specs.get(i);
            sb.append(sanitizeField(s.docId)).append('\t')
                    .append(s.readOnly).append('\t')
                    .append(sanitizeField(s.title)).append('\n');
        }
        try {
            store.save(MANIFEST_DOC_ID, "manifest", sb.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    /// Loads exact stored bytes for `docId`, or returns `null` if absent or unreadable.
    static byte[] loadCardBytes(WtiDocumentStore store, String docId) {
        if (store == null || docId == null || docId.isEmpty()) {
            return null;
        }
        try {
            if (store.exists(docId)) {
                return store.load(docId);
            }
        } catch (IOException ignored) {
            // Keep seed visible; Save refuses overwrite because lastKnownDiskBytes stays null.
        }
        return null;
    }

    private static String sanitizeField(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    }
}
