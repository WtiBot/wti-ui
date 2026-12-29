package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.LocalStoreWtiSaveTarget;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;
import net.wti.ui.demo.wtilang.live.model.WtiSaveTarget;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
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
    private static final String HEADER_V1 = "# wti-board-manifest v1";
    private static final String ACTIVE_PREFIX = "# active=";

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
    private String savedActiveDocId = "";

    WtiBoardManifestStore(WtiDocumentStore store) {
        this.store = store;
        this.target = new LocalStoreWtiSaveTarget(store);
    }

    /// Loads and completely validates the persisted board manifest before adopting any
    /// manifest bytes, listed card IDs, or active page selection.
    ///
    /// Compatible with the actual persisted writer (`# wti-board-manifest v1`, optional
    /// `# active=<docId>`, and tab-separated `<docId>\t<true|false>\t<title>` rows) as well as
    /// valid legacy files (v1 without `# active=` and headerless row-only manifests). Fails closed
    /// on unknown `#` comments/headers (such as future versions or corrupted comment lines),
    /// malformed UTF-8, malformed row shape/ID/lock/title fields, duplicate canonical IDs,
    /// orphaned active page IDs, or empty existing manifests.
    List<CardSpec> loadManifest() {
        manifestBytes = null;
        manifestUnreadable = false;
        listed.clear();
        savedActiveDocId = "";
        if (store == null || !store.exists(MANIFEST_DOC_ID)) {
            return Collections.emptyList();
        }
        try {
            final byte[] rawBytes = store.load(MANIFEST_DOC_ID);
            if (rawBytes == null) {
                return failClosedManifest();
            }
            final String text = decodeStrictUtf8(rawBytes);
            final String[] lines = text.split("\\r?\\n", -1);
            final List<CardSpec> parsedSpecs = new ArrayList<CardSpec>();
            final Set<String> parsedListed = new HashSet<String>();
            boolean seenHeader = false;
            boolean seenActive = false;
            String parsedActive = "";
            for (int i = 0; i < lines.length; i++) {
                final String line = lines[i];
                if (line.isEmpty()) {
                    continue;
                }
                if (line.indexOf('\r') >= 0) {
                    return failClosedManifest();
                }
                if (HEADER_V1.equals(line)) {
                    if (seenHeader || seenActive || !parsedSpecs.isEmpty()) {
                        return failClosedManifest();
                    }
                    seenHeader = true;
                    continue;
                }
                if (line.startsWith(ACTIVE_PREFIX)) {
                    if (seenActive || !parsedSpecs.isEmpty()) {
                        return failClosedManifest();
                    }
                    final String candidateActive = line.substring(ACTIVE_PREFIX.length());
                    if (!isValidDocId(candidateActive)) {
                        return failClosedManifest();
                    }
                    parsedActive = candidateActive;
                    seenActive = true;
                    continue;
                }
                if (line.startsWith("#")) {
                    // Reject unknown headers/comments rather than silently dropping them on next save.
                    return failClosedManifest();
                }
                final String[] parts = line.split("\t", -1);
                if (parts.length != 3) {
                    return failClosedManifest();
                }
                final String docId = parts[0];
                if (!isValidDocId(docId)) {
                    return failClosedManifest();
                }
                final Boolean readOnly = parseStrictLockFlag(parts[1]);
                if (readOnly == null) {
                    return failClosedManifest();
                }
                // The v1 writer only normalizes tab, CR, LF, and trim. Preserve other
                // interior Unicode characters, as none can interfere with v1 framing.
                final String cleanTitle = sanitizeField(parts[2]);
                if (cleanTitle.isEmpty()) {
                    return failClosedManifest();
                }
                if (!parsedListed.add(docId)) {
                    return failClosedManifest();
                }
                parsedSpecs.add(new CardSpec(docId, cleanTitle, readOnly.booleanValue()));
            }
            if (parsedSpecs.isEmpty()) {
                return failClosedManifest();
            }
            if (seenActive && !parsedListed.contains(parsedActive)) {
                return failClosedManifest();
            }
            manifestBytes = Arrays.copyOf(rawBytes, rawBytes.length);
            listed.addAll(parsedListed);
            savedActiveDocId = seenActive ? parsedActive : "";
            return parsedSpecs;
        } catch (IOException ignored) {
            return failClosedManifest();
        }
    }

    private List<CardSpec> failClosedManifest() {
        manifestBytes = null;
        manifestUnreadable = true;
        listed.clear();
        savedActiveDocId = "";
        return Collections.emptyList();
    }

    /// Decodes UTF-8 strictly, failing on malformed byte sequences or unmappable characters.
    private static String decodeStrictUtf8(byte[] bytes) throws CharacterCodingException {
        final CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        return decoder.decode(ByteBuffer.wrap(bytes)).toString();
    }

    /// Validates that a manifest card ID is canonical, non-empty, non-reserved, and free of
    /// whitespace or control characters that would drift or break line/tab framing.
    private static boolean isValidDocId(String docId) {
        if (docId == null || docId.isEmpty() || MANIFEST_DOC_ID.equals(docId)) {
            return false;
        }
        if (docId.charAt(0) == '#') {
            return false;
        }
        if (!docId.equals(sanitizeField(docId))) {
            return false;
        }
        for (int i = 0; i < docId.length(); i++) {
            final char c = docId.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.isISOControl(c)) {
                return false;
            }
        }
        return true;
    }

    /// Parses only the exact lowercase boolean tokens emitted by {@link #saveManifest}.
    private static Boolean parseStrictLockFlag(String token) {
        if ("true".equals(token)) {
            return Boolean.TRUE;
        }
        if ("false".equals(token)) {
            return Boolean.FALSE;
        }
        return null;
    }

    /// True only when a manifest was present but could not be loaded and trusted.
    boolean requiresManifestRecovery() {
        return manifestUnreadable;
    }

    private static WtiSaveReceipt manifestRecoveryReceipt() {
        return WtiSaveReceipt.conflict("Unreadable manifest. Restore and reopen.", "");
    }

    private static WtiMultiPanelBoardView.SaveAllSummary manifestRecoverySummary() {
        final WtiSaveReceipt receipt = manifestRecoveryReceipt();
        return new WtiMultiPanelBoardView.SaveAllSummary(
                0, 0, Collections.singletonList("Board manifest: " + receipt.getMessage()),
                -1, receipt.getStatus());
    }

    /// Returns the persisted active page ID when it matches a listed board card.
    String getSavedActiveDocId() {
        return savedActiveDocId;
    }

    /// Returns true if `docId` is already listed in the loaded manifest or open on this board.
    boolean hasCardOrListedId(String docId) {
        if (docId == null || docId.isEmpty()) {
            return false;
        }
        if (listed.contains(docId)) {
            return true;
        }
        for (int i = 0; i < cards.size(); i++) {
            if (docId.equals(cards.get(i).id)) {
                return true;
            }
        }
        return false;
    }

    /// Returns true if the registered card matching `docId` has a persisted disk baseline.
    boolean hasDiskBaseline(String docId) {
        if (docId == null || docId.isEmpty()) {
            return false;
        }
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            if (docId.equals(card.id)) {
                return card.getDiskBytes() != null;
            }
        }
        return false;
    }

    /// Inspects manifest readability/baseline and all existing cards without writing any card.
    WtiMultiPanelBoardView.SaveAllSummary preflightAddCard() {
        return inspectForMetadataPersist();
    }

    /// Updates an unlocked card's display title while keeping its canonical `docId` immutable.
    boolean renameCard(String docId, String newTitle) {
        if (docId == null || docId.isEmpty()) {
            return false;
        }
        final String clean = sanitizeField(newTitle);
        if (clean.isEmpty()) {
            return false;
        }
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            if (docId.equals(card.id)) {
                if (card.session.isReadOnly()) {
                    return false;
                }
                card.title = clean;
                return true;
            }
        }
        return false;
    }

    /// Only an unlisted ID observed absent on open may start without a disk baseline.
    final class Card implements WtiSaveTarget {
        final String id;
        String title;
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
            if (requiresManifestRecovery()) {
                return manifestRecoveryReceipt();
            }
            if (!id.equals(documentId) || (!seed && diskBytes == null) || !Arrays.equals(expected, diskBytes)) {
                return WtiSaveReceipt.conflict("Missing or unreadable card. Restore and reopen before saving.", "");
            }
            final WtiSaveReceipt receipt = target.save(id, revision, bytes, expected);
            if (receipt.isSuccess()) {
                diskBytes = bytes;
            }
            return receipt;
        }

        /// Inspects this card's disk baseline without saving edits or materializing seeds.
        WtiSaveReceipt inspect() {
            final boolean dirty = session.getSnapshot().isDirty();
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
            if (store != null && store.exists(id)) {
                return WtiSaveReceipt.conflict("File changed or removed since load.", "");
            }
            return WtiSaveReceipt.nothingNew("seed");
        }

        WtiSaveReceipt materializeCleanSeed() {
            return session.materializeCleanSeed(this);
        }

        WtiSaveReceipt prepare(boolean saveEdits) {
            final boolean dirty = session.getSnapshot().isDirty();
            if (dirty && saveEdits) {
                return session.save(this);
            }
            final WtiSaveReceipt check = inspect();
            if (!check.isSuccess()) {
                return check;
            }
            if (diskBytes != null) {
                return check;
            }
            return materializeCleanSeed();
        }
    }

    Card openCard(String id, String title, WtiLiveEditorSession session) {
        final Card card = new Card(id, title, session);
        cards.add(card);
        return card;
    }

    /// Successful card writes remain saved if another card or the manifest fails.
    WtiMultiPanelBoardView.SaveAllSummary persist(boolean saveEdits) {
        return persist(saveEdits, savedActiveDocId);
    }

    /// Persists board cards and manifest metadata, recording `activeDocId` when it matches a card.
    WtiMultiPanelBoardView.SaveAllSummary persist(boolean saveEdits, String activeDocId) {
        if (requiresManifestRecovery()) {
            return manifestRecoverySummary();
        }
        if (!saveEdits) {
            return persistMetadata(activeDocId);
        }
        int saved = 0;
        int unchanged = 0;
        int firstFailed = -1;
        WtiSaveReceipt.Status firstFailureStatus = null;
        final List<String> failures = new ArrayList<String>();
        final List<CardSpec> specs = new ArrayList<CardSpec>();
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            final WtiSaveReceipt receipt = card.prepare(true);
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
            final WtiSaveReceipt receipt = saveManifest(specs, activeDocId);
            if (!receipt.isSuccess()) {
                firstFailureStatus = receipt.getStatus();
                failures.add("Board manifest: " + receipt.getMessage());
            }
        }
        return new WtiMultiPanelBoardView.SaveAllSummary(saved, unchanged, failures, firstFailed, firstFailureStatus);
    }

    private WtiMultiPanelBoardView.SaveAllSummary persistMetadata(String activeDocId) {
        final WtiMultiPanelBoardView.SaveAllSummary preflight = inspectForMetadataPersist();
        if (preflight.hasFailures()) {
            return preflight;
        }
        int saved = 0;
        int unchanged = 0;
        int firstFailed = -1;
        WtiSaveReceipt.Status firstFailureStatus = null;
        final List<String> failures = new ArrayList<String>();
        final List<CardSpec> specs = new ArrayList<CardSpec>();
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            if (card.getDiskBytes() != null) {
                unchanged++;
            } else if (failures.isEmpty()) {
                final WtiSaveReceipt receipt = card.materializeCleanSeed();
                if (!receipt.isSuccess()) {
                    firstFailed = i;
                    firstFailureStatus = receipt.getStatus();
                    failures.add(card.title + ": " + receipt.getMessage());
                } else if (receipt.getStatus() == WtiSaveReceipt.Status.NOTHING_NEW) {
                    unchanged++;
                } else {
                    saved++;
                }
            }
            specs.add(new CardSpec(card.id, card.title, card.session.isReadOnly()));
        }
        if (failures.isEmpty()) {
            final WtiSaveReceipt receipt = saveManifest(specs, activeDocId);
            if (!receipt.isSuccess()) {
                firstFailureStatus = receipt.getStatus();
                failures.add("Board manifest: " + receipt.getMessage());
            }
        }
        return new WtiMultiPanelBoardView.SaveAllSummary(saved, unchanged, failures, firstFailed, firstFailureStatus);
    }

    private WtiMultiPanelBoardView.SaveAllSummary inspectForMetadataPersist() {
        if (requiresManifestRecovery()) {
            return manifestRecoverySummary();
        }
        int unchanged = 0;
        int firstFailed = -1;
        WtiSaveReceipt.Status firstFailureStatus = null;
        final List<String> failures = new ArrayList<String>();
        for (int i = 0; i < cards.size(); i++) {
            final Card card = cards.get(i);
            final WtiSaveReceipt receipt = card.inspect();
            if (!receipt.isSuccess()) {
                if (firstFailed < 0) {
                    firstFailed = i;
                    firstFailureStatus = receipt.getStatus();
                }
                failures.add(card.title + ": " + receipt.getMessage());
            } else if (card.getDiskBytes() != null) {
                unchanged++;
            }
        }
        final WtiSaveReceipt manifestCheck = inspectManifestBaseline();
        if (!manifestCheck.isSuccess()) {
            if (firstFailureStatus == null) {
                firstFailureStatus = manifestCheck.getStatus();
            }
            failures.add("Board manifest: " + manifestCheck.getMessage());
        }
        return new WtiMultiPanelBoardView.SaveAllSummary(0, unchanged, failures, firstFailed, firstFailureStatus);
    }

    private WtiSaveReceipt inspectManifestBaseline() {
        if (requiresManifestRecovery()) {
            return manifestRecoveryReceipt();
        }
        if (store == null) {
            return WtiSaveReceipt.nothingNew("manifest-check");
        }
        try {
            if (manifestBytes != null) {
                if (Arrays.equals(manifestBytes, store.load(MANIFEST_DOC_ID))) {
                    return WtiSaveReceipt.nothingNew("manifest-check");
                }
                return WtiSaveReceipt.conflict("Manifest changed or removed since load.", "");
            }
            if (store.exists(MANIFEST_DOC_ID)) {
                return WtiSaveReceipt.conflict("Manifest changed or removed since load.", "");
            }
            return WtiSaveReceipt.nothingNew("manifest-check");
        } catch (IOException ex) {
            return WtiSaveReceipt.ioError("Cannot check board manifest: " + ex.getMessage());
        }
    }

    private WtiSaveReceipt saveManifest(List<CardSpec> specs, String activeDocId) {
        if (requiresManifestRecovery()) {
            return manifestRecoveryReceipt();
        }
        final String resolvedActive = resolveListedActiveDocId(specs, activeDocId);
        final StringBuilder sb = new StringBuilder();
        sb.append(HEADER_V1).append('\n');
        if (!resolvedActive.isEmpty()) {
            sb.append(ACTIVE_PREFIX).append(resolvedActive).append('\n');
        }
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
            savedActiveDocId = resolvedActive;
        }
        return receipt;
    }

    private static String resolveListedActiveDocId(List<CardSpec> specs, String activeDocId) {
        final String clean = sanitizeField(activeDocId);
        if (clean.isEmpty()) {
            return "";
        }
        for (int i = 0; i < specs.size(); i++) {
            if (clean.equals(specs.get(i).docId)) {
                return clean;
            }
        }
        return "";
    }

    static String sanitizeField(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    }
}
