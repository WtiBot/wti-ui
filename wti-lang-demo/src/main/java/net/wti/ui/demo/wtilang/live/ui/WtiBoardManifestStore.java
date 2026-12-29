package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.LocalStoreWtiSaveTarget;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;
import net.wti.ui.demo.wtilang.live.model.WtiSaveTarget;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    private final WtiDocumentStore store;
    private final LocalStoreWtiSaveTarget target;
    private final List<Card> cards = new ArrayList<Card>();
    private final Set<String> listed = new HashSet<String>();
    private byte[] manifestBytes;
    private boolean manifestUnreadable;

    WtiBoardManifestStore(WtiDocumentStore store) {
        this.store = store;
        this.target = new LocalStoreWtiSaveTarget(store);
    }

    List<CardSpec> loadManifest() {
        if (store == null || !store.exists(MANIFEST_DOC_ID)) {
            return Collections.emptyList();
        }
        try {
            manifestBytes = store.load(MANIFEST_DOC_ID);
            if (manifestBytes == null) {
                throw new IOException("Missing manifest");
            }
            final String text = new String(manifestBytes, StandardCharsets.UTF_8);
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
                listed.add(parts[0]);
                out.add(new CardSpec(parts[0], parts[2], Boolean.parseBoolean(parts[1])));
            }
            return out;
        } catch (IOException ignored) {
            manifestUnreadable = true;
            return Collections.emptyList();
        }
    }

    /// Only an unlisted ID observed absent on open may start without a disk baseline.
    final class Card implements WtiSaveTarget {
        final String id;
        final String title;
        final WtiLiveEditorSession session;
        private byte[] diskBytes;
        private final boolean seed;

        Card(String id, String title, WtiLiveEditorSession session) {
            this.id = id;
            this.title = title;
            this.session = session;
            final boolean exists = store != null && store.exists(id);
            seed = !exists && !listed.contains(id) && !manifestUnreadable;
            if (exists) {
                try {
                    diskBytes = store.load(id);
                } catch (IOException ignored) {
                    // No trusted baseline. Refuse even if the file disappears later.
                }
            }
        }

        byte[] getDiskBytes() {
            return diskBytes;
        }

        @Override
        public WtiSaveReceipt save(String documentId, String revision, byte[] bytes, byte[] expected) {
            if (!id.equals(documentId) || (!seed && diskBytes == null) || !Arrays.equals(expected, diskBytes)) {
                return WtiSaveReceipt.conflict("Missing or unreadable card. Restore and reopen before saving.", "");
            }
            final WtiSaveReceipt receipt = target.save(id, revision, bytes, expected);
            if (receipt.isSuccess()) {
                diskBytes = bytes;
            }
            return receipt;
        }

        WtiSaveReceipt prepare(boolean saveEdits) {
            final boolean dirty = session.getSnapshot().isDirty();
            if (dirty && saveEdits) {
                return session.save(this);
            }
            if (diskBytes != null) {
                // Add Panel and lock must never flush a draft or recreate a deleted file.
                try {
                    if (Arrays.equals(diskBytes, store.load(id))) {
                        return WtiSaveReceipt.nothingNew("check");
                    }
                    return WtiSaveReceipt.conflict("File changed or removed since load.", "");
                } catch (IOException ex) {
                    return WtiSaveReceipt.ioError("Cannot check saved card: " + ex.getMessage());
                }
            }
            if (!seed || dirty) {
                return WtiSaveReceipt.conflict("No saved copy. Restore missing cards or save new edits.", "");
            }
            return session.materializeCleanSeed(this);
        }
    }

    Card openCard(String id, String title, WtiLiveEditorSession session) {
        final Card card = new Card(id, title, session);
        cards.add(card);
        return card;
    }

    /// Successful card writes remain saved if another card or the manifest fails.
    WtiMultiPanelBoardView.SaveAllSummary persist(boolean saveEdits) {
        int saved = 0;
        int unchanged = 0;
        int firstFailed = -1;
        WtiSaveReceipt.Status firstFailureStatus = null;
        final List<String> failures = new ArrayList<String>();
        final List<CardSpec> specs = new ArrayList<CardSpec>();
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            final WtiSaveReceipt receipt = card.prepare(saveEdits);
            if (!receipt.isSuccess()) {
                if (firstFailed < 0) {
                    firstFailed = i;
                    firstFailureStatus = receipt.getStatus();
                }
                failures.add(card.title + ": " + receipt.getMessage());
            } else if (receipt.getStatus() == WtiSaveReceipt.Status.NOTHING_NEW) {
                unchanged++;
            } else {
                saved++;
            }
            specs.add(new CardSpec(card.id, card.title, card.session.isReadOnly()));
        }
        if (failures.isEmpty()) {
            final WtiSaveReceipt receipt = saveManifest(specs);
            if (!receipt.isSuccess()) {
                firstFailureStatus = receipt.getStatus();
                failures.add("Board manifest: " + receipt.getMessage());
            }
        }
        return new WtiMultiPanelBoardView.SaveAllSummary(saved, unchanged, failures, firstFailed, firstFailureStatus);
    }

    private WtiSaveReceipt saveManifest(List<CardSpec> specs) {
        if (manifestUnreadable) {
            return WtiSaveReceipt.ioError("Unreadable manifest. Restore and reopen.");
        }
        final StringBuilder sb = new StringBuilder();
        sb.append("# wti-board-manifest v1\n");
        for (int i = 0; i < specs.size(); i++) {
            final CardSpec s = specs.get(i);
            sb.append(sanitizeField(s.docId)).append('\t')
                    .append(s.readOnly).append('\t')
                    .append(sanitizeField(s.title)).append('\n');
        }
        final byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        final WtiSaveReceipt receipt = target.save(MANIFEST_DOC_ID, "manifest", bytes, manifestBytes);
        if (receipt.isSuccess()) {
            manifestBytes = bytes;
        }
        return receipt;
    }

    private static String sanitizeField(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    }
}
