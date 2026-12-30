package net.wti.ui.demo.wtilang.editor

import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocFailure
import net.wti.ui.components.wti.doc.WtiDocInline
import net.wti.ui.components.wti.doc.WtiDocPath
import net.wti.ui.components.wti.doc.WtiDocResult
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.doc.WtiDocSource
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/// Tests {@link WtiScopedEditController}, {@link WtiUndoStack}, {@link WtiRegionDraft},
/// {@link WtiRegionDraftStore}, {@link InMemoryWtiDocumentStore}, and {@link FileWtiDocumentStore}
/// using a stub {@link WtiRegionLocator} alongside the real {@link WtiLegacyDocSource}.
class WtiScopedEditControllerSpec extends Specification {

    @TempDir
    Path tempDir

    private final WtiDocSource realDocSource = new WtiLegacyDocSource()
    private final WtiRegionLocator stubLocator = new StubEmbedRegionLocator()

    def "undo stack enforces bounded depth 200, ignores identical snapshots, and clears redo on new edit"() {
        given:
        def stack = new WtiUndoStack('v0', 0)

        expect:
        stack.maxDepth == WtiUndoStack.DEFAULT_MAX_DEPTH
        stack.maxDepth == 200
        !stack.canUndo()
        !stack.canRedo()
        stack.current() == new WtiUndoStack.Snapshot('v0', 0)

        when: 'recording an identical snapshot'
        def noOpRecorded = stack.record('v0', 0)

        then:
        !noOpRecorded
        !stack.canUndo()

        when: 'recording a caret-only change and a text change, then undoing and branching'
        def caretRecorded = stack.record('v0', 2)
        def editRecorded = stack.record('v1', 2)
        def afterUndo = stack.undo()

        then:
        caretRecorded
        editRecorded
        afterUndo == new WtiUndoStack.Snapshot('v0', 2)
        stack.canUndo()
        stack.canRedo()

        when: 'recording a new edit clears the redo tail'
        stack.record('v2', 2)

        then:
        !stack.canRedo()
        stack.current() == new WtiUndoStack.Snapshot('v2', 2)

        when: 'exceeding max depth drops oldest snapshots while keeping 200 undo transitions'
        def bounded = new WtiUndoStack('s0', 0)
        (1..205).each { int n ->
            bounded.record("s${n}", n)
        }

        then:
        bounded.undoCount == 200
        bounded.current().text == 's205'

        when: 'undoing all 200 retained steps'
        def earliest = null
        200.times {
            earliest = bounded.undo()
        }

        then:
        !bounded.canUndo()
        earliest.text == 's5'
    }

    def "open, edit, collapse, and reopen preserves draft text, caret, scrollY, and undo/redo history"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        def controller = new WtiScopedEditController(realDocSource, stubLocator, store)
        def source = 'Intro (note)<-{ alpha } outro\n'
        controller.loadDocument('doc-edit', source)
        def targetAddress = controller.currentRegions.regions[0].address

        when: 'opening, making two edits, and collapsing with caret and scroll state'
        def opened = controller.openRegion(targetAddress)
        controller.updateDraft(' beta ', 5, 18.5f)
        controller.updateDraft(' gamma ', 6, 42.25f)
        def collapsed = controller.collapseActiveRegion(4, 63.75f)

        then:
        opened != null
        collapsed
        !controller.regionOpen
        controller.activeRegion == null
        controller.activeDraft == null
        controller.draftStore.hasDirtyDrafts(controller.currentRevision)

        when: 'reopening the collapsed region'
        def reopened = controller.reopenRegion(targetAddress)

        then:
        controller.regionOpen
        reopened.draftText == ' gamma '
        reopened.caretPosition == 4
        reopened.scrollY == 63.75f
        reopened.dirty
        reopened.undoStack.canUndo()

        when: 'undoing twice after reopen'
        def undoneOnce = controller.undo()
        def afterFirstUndo = controller.activeDraft.draftText
        def afterFirstUndoCaret = controller.activeDraft.caretPosition
        def undoneTwice = controller.undo()
        def afterSecondUndo = controller.activeDraft.draftText

        then:
        undoneOnce
        afterFirstUndo == ' beta '
        afterFirstUndoCaret == 5
        undoneTwice
        afterSecondUndo == ' alpha '
        !controller.activeDraft.dirty

        when: 'redoing once'
        def redone = controller.redo()

        then:
        redone
        controller.activeDraft.draftText == ' beta '
        controller.activeDraft.caretPosition == 5
        controller.activeDraft.dirty
    }

    def "malformed syntax retains draft and WtiDocFailure line and column without splicing or writing store"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        def controller = new WtiScopedEditController(realDocSource, stubLocator, store)
        def originalSource = 'Header\n(note)<-{ valid body } footer\n'
        controller.loadDocument('doc-malformed', originalSource)
        def initialRevision = controller.currentRevision
        def address = controller.currentRegions.regions[0].address
        controller.openRegion(address)

        when: 'live-editing malformed syntax inside the embed body'
        def draft = controller.updateDraft('\nsecond line\n}', 14, 12.0f)

        then:
        draft.draftText == '\nsecond line\n}'
        draft.caretPosition == 14
        draft.scrollY == 12.0f
        draft.dirty
        draft.lastFailure != null
        draft.lastFailure.line > 0
        draft.lastFailure.column > 0
        draft.lastErrorMessage.contains("Line ${draft.lastFailure.line}")
        controller.currentSource == originalSource
        controller.currentRevision == initialRevision
        !store.exists('doc-malformed')

        when: 'attempting to save while malformed'
        def outcome = controller.save(initialRevision)

        then:
        outcome.status == WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE
        !outcome.saved
        outcome.failure != null
        outcome.failure.line > 0
        outcome.failure.column > 0
        controller.currentSource == originalSource
        controller.currentRevision == initialRevision
        controller.activeDraft.draftText == '\nsecond line\n}'
        !store.exists('doc-malformed')

        when: 'undoing back to valid text clears the failure'
        controller.undo()

        then:
        controller.activeDraft.draftText == ' valid body '
        controller.activeDraft.lastFailure == null
        controller.activeDraft.lastErrorMessage == ''
    }

    def "unbalanced closing brace creating a second embed is rejected as structural mismatch and keeps draft intact"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        def controller = new WtiScopedEditController(realDocSource, stubLocator, store)
        def originalSource = 'Before (note)<-{ clean } after\n'
        controller.loadDocument('doc-escape', originalSource)
        def revision = controller.currentRevision
        def address = controller.currentRegions.regions[0].address
        controller.openRegion(address)

        when: 'an unbalanced brace closes the embed early and opens a sibling embed that still parses'
        def draft = controller.updateDraft(' clean } and (rogue)<-{ injected ', 10, 5.0f)

        then:
        draft.lastFailure == null
        draft.lastErrorMessage.contains('embed count')
        draft.draftText == ' clean } and (rogue)<-{ injected '
        controller.regionOpen

        when:
        def outcome = controller.save(revision)

        then:
        outcome.status == WtiSaveOutcome.Status.REJECTED_STRUCTURAL_MISMATCH
        !outcome.saved
        controller.currentSource == originalSource
        controller.currentRevision == revision
        controller.activeDraft.draftText == ' clean } and (rogue)<-{ injected '
        !store.exists('doc-escape')
    }

    def "stale-revision save is refused without writing store or discarding the active draft"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        def controller = new WtiScopedEditController(realDocSource, stubLocator, store)
        def originalSource = 'Prefix (note)<-{ original } suffix\n'
        controller.loadDocument('doc-stale', originalSource)
        def revision1 = controller.currentRevision
        def address = controller.currentRegions.regions[0].address
        controller.openRegion(address)
        controller.updateDraft(' edited ', 4, 20.0f)

        when:
        def outcome = controller.save('doc-stale@0000000000000000')

        then:
        outcome.status == WtiSaveOutcome.Status.REJECTED_STALE_REVISION
        !outcome.saved
        controller.currentRevision == revision1
        controller.currentSource == originalSource
        controller.activeDraft.draftText == ' edited '
        controller.activeDraft.dirty
        !store.exists('doc-stale')
    }

    def "cross-revision structural shift drops unprovable drafts with explicit warning and never silently reattaches"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        def controller = new WtiScopedEditController(realDocSource, stubLocator, store)
        def sourceV1 = 'First (note)<-{ old body } tail\n'
        controller.loadDocument('doc-shift', sourceV1)
        def rev1 = controller.currentRevision
        def oldRegion = controller.currentRegions.regions[0]
        controller.openRegion(oldRegion.address)
        controller.updateDraft(' unsaved work ', 6, 33.0f)
        controller.collapseActiveRegion(6, 33.0f)

        when: 'reloading a new revision where an added sibling embed shifts both address and docPath ordinal'
        def sourceV2 = 'Added (note)<-{ intruder } then (note)<-{ old body } tail\n'
        controller.loadDocument('doc-shift', sourceV2)
        def rev2 = controller.currentRevision

        then:
        rev2 != rev1
        controller.currentRegions.resolved
        controller.currentRegions.regions.size() == 2
        !controller.lastReconcileWarning.empty
        controller.lastReconcileWarning.contains(oldRegion.address)
        controller.draftStore.get(rev1, oldRegion.address) == null
        controller.draftStore.get(rev2, oldRegion.address) == null
        !controller.draftStore.hasDirtyDrafts(rev1)
        !controller.draftStore.hasDirtyDrafts(rev2)

        when: 'opening the region at the old address in rev2 yields a clean region, never the old draft'
        def freshDraft = controller.openRegion(oldRegion.address)

        then:
        freshDraft != null
        freshDraft.draftText == ' intruder '
        !freshDraft.dirty
        !freshDraft.undoStack.canUndo()
    }

    def "atomic FileWtiDocumentStore save and reopen preserves exact prefix and suffix UTF-8 bytes"() {
        given: 'a real WtiLegacyDocSource document with CRLF, mixed line endings, trailing spaces, and UTF-8 text'
        def fileStore = new FileWtiDocumentStore(tempDir)
        def controller = new WtiScopedEditController(realDocSource, stubLocator, fileStore)
        def prefix = 'Line 1 \u00e9\r\nLeading   (peek)<-{'
        def body = ' old \u00fc '
        def suffix = '} trailing\r\nLine 3 mixed\nEnd \u00df  '
        def originalSource = prefix + body + suffix
        def docId = '../unsafe/doc:id'
        controller.loadDocument(docId, originalSource)
        def rev1 = controller.currentRevision
        def address = controller.currentRegions.regions[0].address

        when: 'saving an in-body edit with mixed line endings'
        controller.openRegion(address)
        def newBody = ' updated \u00e4\r\nnext '
        controller.updateDraft(newBody, 8, 10.0f)
        def outcome = controller.save(rev1)

        then:
        outcome.status == WtiSaveOutcome.Status.SAVED
        outcome.saved
        outcome.newSource == prefix + newBody + suffix
        outcome.newRevision == WtiScopedEditController.computeRevision(docId, outcome.newSource)
        !controller.activeDraft.dirty
        controller.activeDraft.revision == outcome.newRevision
        controller.activeDraft.undoStack.canUndo()
        fileStore.exists(docId)
        Files.list(tempDir).count() == 1L
        fileStore.resolveDocumentPath(docId).parent == tempDir.toAbsolutePath().normalize()
        fileStore.load(docId) == outcome.newSource.getBytes(StandardCharsets.UTF_8)

        when: 'reopening from disk in a fresh controller'
        def reloadedController = new WtiScopedEditController(realDocSource, stubLocator, fileStore)
        def loaded = reloadedController.reopenFromStore(docId)

        then:
        loaded
        reloadedController.currentSource == outcome.newSource
        reloadedController.currentRevision == outcome.newRevision
        reloadedController.currentRegions.resolved
        reloadedController.currentRegions.regions[0].bodyText == newBody
    }

    def "FileWtiDocumentStore and WtiSourceSpan preserve non-BMP emoji UTF-8 bytes verbatim"() {
        given: 'a surrogate-capable WtiDocSource and WtiRegionLocator modeling non-BMP emoji outside legacy Wti.jjt'
        def fileStore = new FileWtiDocumentStore(tempDir)
        def prefix = 'Line 1 \uD83D\uDE00\r\nLeading   (peek)<-{'
        def body = ' old \uD83D\uDE80 '
        def suffix = '} trailing\r\nEnd \uD83D\uDE00  '
        def originalSource = prefix + body + suffix
        def docId = 'emoji-doc'
        WtiDocSource emojiDocSource = { String rev, String src ->
            WtiDocEmbed embed = new WtiDocEmbed('0.0.1', 'peek', true, true, Collections.emptyList())
            WtiDocRow row = new WtiDocRow('0.0', Collections.<WtiDocInline> singletonList(embed), 0)
            WtiDocSection section = new WtiDocSection('0.loose', Collections.singletonList(row))
            return WtiDocResult.of(new WtiDoc(rev, Collections.singletonList(section)))
        } as WtiDocSource
        def controller = new WtiScopedEditController(emojiDocSource, stubLocator, fileStore)
        controller.loadDocument(docId, originalSource)
        def rev1 = controller.currentRevision
        def address = controller.currentRegions.regions[0].address

        when:
        controller.openRegion(address)
        def newBody = ' updated \uD83C\uDF1F\r\nnext '
        controller.updateDraft(newBody, 11, 2.0f)
        def outcome = controller.save(rev1)

        then:
        outcome.status == WtiSaveOutcome.Status.SAVED
        outcome.newSource == prefix + newBody + suffix
        fileStore.load(docId) == outcome.newSource.getBytes(StandardCharsets.UTF_8)

        when:
        def reopenedController = new WtiScopedEditController(emojiDocSource, stubLocator, fileStore)
        def loaded = reopenedController.reopenFromStore(docId)

        then:
        loaded
        reopenedController.currentSource == outcome.newSource
        reopenedController.currentRegions.regions[0].bodyText == newBody
    }

    def "unmapped or ambiguous lookup and io failures keep controller state and drafts safe"() {
        given:
        WtiRegionLocator ambiguousLocator = { String id, String rev, String src, WtiDoc doc ->
            return WtiRegionLookupResult.ambiguous('duplicate embed anchor')
        } as WtiRegionLocator
        WtiDocumentStore failingStore = new WtiDocumentStore() {
            @Override
            void save(String documentId, String revision, byte[] utf8Bytes) throws IOException {
                throw new IOException('disk full')
            }

            @Override
            byte[] load(String documentId) {
                return null
            }

            @Override
            boolean exists(String documentId) {
                return false
            }
        }

        when: 'opening a region on an ambiguous lookup'
        def badController = new WtiScopedEditController(realDocSource, ambiguousLocator, failingStore)
        badController.loadDocument('ambig', 'Hi (x)<-{ y }\n')
        def opened = badController.openRegion('0.0.1')

        then:
        opened == null
        !badController.regionOpen
        badController.lastErrorMessage.contains('AMBIGUOUS')
        !badController.reopenFromStore()

        when: 'save encounters an IOException'
        def ioController = new WtiScopedEditController(realDocSource, stubLocator, failingStore)
        ioController.loadDocument('io-doc', 'Hi (x)<-{ y }\n')
        def rev = ioController.currentRevision
        def addr = ioController.currentRegions.regions[0].address
        ioController.openRegion(addr)
        assert ioController.save(rev).status == WtiSaveOutcome.Status.NO_CHANGES
        ioController.updateDraft(' changed ', 3, 1.0f)
        def ioOutcome = ioController.save(rev)

        then:
        ioOutcome.status == WtiSaveOutcome.Status.REJECTED_IO_ERROR
        ioOutcome.message.contains('disk full')
        ioController.currentRevision == rev
        ioController.activeDraft.draftText == ' changed '
        ioController.activeDraft.dirty
    }

    /// Minimal test-only {@link WtiRegionLocator} scanning embed delimiters against the parsed
    /// {@link WtiDoc} embed tree in document order.
    private static final class StubEmbedRegionLocator implements WtiRegionLocator {

        private static final class AstEmbedEntry {
            final WtiDocEmbed embed
            final WtiDocPath docPath

            AstEmbedEntry(WtiDocEmbed embed, WtiDocPath docPath) {
                this.embed = embed
                this.docPath = docPath
            }
        }

        private static final class ScannedEmbed {
            final String label
            final boolean inline
            final boolean small
            final int outerStart
            final int outerEnd
            final int bodyStart
            final int bodyEnd

            ScannedEmbed(
                    String label,
                    boolean inline,
                    boolean small,
                    int outerStart,
                    int outerEnd,
                    int bodyStart,
                    int bodyEnd) {
                this.label = label
                this.inline = inline
                this.small = small
                this.outerStart = outerStart
                this.outerEnd = outerEnd
                this.bodyStart = bodyStart
                this.bodyEnd = bodyEnd
            }
        }

        @Override
        WtiRegionLookupResult locate(String documentId, String revision, String sourceText, WtiDoc document) {
            if (document == null || sourceText == null) {
                return WtiRegionLookupResult.unmapped('Missing document or source.')
            }
            if (!revision.equals(document.revision)) {
                return WtiRegionLookupResult.staleRevision('Revision mismatch.')
            }

            List<AstEmbedEntry> astEntries = []
            collectAstEmbeds(document.sections, new WtiDocPath(documentId, Collections.emptyList()), astEntries)

            List<ScannedEmbed> scanned = []
            if (!scanRange(sourceText, 0, sourceText.length(), scanned)) {
                return WtiRegionLookupResult.ambiguous('Unbalanced embed delimiters in source.')
            }
            if (astEntries.size() != scanned.size()) {
                return WtiRegionLookupResult.ambiguous(
                        "AST embed count (${astEntries.size()}) != scanned (${scanned.size()}).")
            }

            List<WtiEditableRegion> regions = new ArrayList<WtiEditableRegion>(astEntries.size())
            for (int i = 0; i < astEntries.size(); i++) {
                AstEmbedEntry ast = astEntries[i]
                ScannedEmbed span = scanned[i]
                if (ast.embed.inline != span.inline
                        || ast.embed.small != span.small
                        || ast.embed.label != span.label) {
                    return WtiRegionLookupResult.ambiguous("Embed mismatch at index ${i}.")
                }
                WtiSourceSpan outerSpan = new WtiSourceSpan(span.outerStart, span.outerEnd)
                WtiSourceSpan bodySpan = new WtiSourceSpan(span.bodyStart, span.bodyEnd)
                String bodyText = bodySpan.extract(sourceText)
                regions.add(new WtiEditableRegion(
                        documentId,
                        revision,
                        ast.embed.address,
                        ast.docPath,
                        ast.embed.label,
                        ast.embed.inline,
                        ast.embed.small,
                        outerSpan,
                        bodySpan,
                        bodyText))
            }
            return WtiRegionLookupResult.resolved(regions)
        }

        private static void collectAstEmbeds(
                List<WtiDocSection> sections,
                WtiDocPath parentPath,
                List<AstEmbedEntry> out) {
            List<WtiDocEmbed> directEmbeds = []
            for (WtiDocSection section : sections) {
                for (WtiDocRow row : section.rows) {
                    for (WtiDocInline item : row.items) {
                        if (item instanceof WtiDocEmbed) {
                            directEmbeds.add((WtiDocEmbed) item)
                        }
                    }
                }
            }
            List<String> labels = []
            for (WtiDocEmbed embed : directEmbeds) {
                labels.add(embed.label)
            }
            List<WtiDocPath.Step> steps = WtiDocPath.stepsFor(labels)
            for (int i = 0; i < directEmbeds.size(); i++) {
                WtiDocEmbed embed = directEmbeds[i]
                WtiDocPath path = parentPath.child(steps[i])
                out.add(new AstEmbedEntry(embed, path))
                collectAstEmbeds(embed.body, path, out)
            }
        }

        private static boolean scanRange(String text, int start, int end, List<ScannedEmbed> out) {
            int i = start
            while (i < end) {
                char c = text.charAt(i)
                if (c == '\\' && i + 1 < end) {
                    i += 2
                    continue
                }
                if (c == '(' || c == '[') {
                    boolean inline = (c == '(')
                    char closeDelim = inline ? (')' as char) : (']' as char)
                    int closePos = findUnescapedChar(text, i + 1, end, closeDelim)
                    if (closePos > i && closePos + 3 < end) {
                        String arrow = text.substring(closePos + 1, closePos + 4)
                        if (arrow == '<-{' || arrow == '->{') {
                            boolean small = (arrow == '<-{')
                            int bodyStart = closePos + 4
                            int bodyEnd = findMatchingBrace(text, bodyStart, end)
                            if (bodyEnd < 0) {
                                return false
                            }
                            String label = text.substring(i + 1, closePos)
                            out.add(new ScannedEmbed(label, inline, small, i, bodyEnd + 1, bodyStart, bodyEnd))
                            if (!scanRange(text, bodyStart, bodyEnd, out)) {
                                return false
                            }
                            i = bodyEnd + 1
                            continue
                        }
                    }
                }
                i++
            }
            return true
        }

        private static int findUnescapedChar(String text, int from, int limit, char target) {
            int i = from
            while (i < limit) {
                char c = text.charAt(i)
                if (c == '\\' && i + 1 < limit) {
                    i += 2
                    continue
                }
                if (c == target) {
                    return i
                }
                if (c == '\n' || c == '\r') {
                    return -1
                }
                i++
            }
            return -1
        }

        private static int findMatchingBrace(String text, int bodyStart, int limit) {
            int depth = 1
            int i = bodyStart
            while (i < limit) {
                char c = text.charAt(i)
                if (c == '\\' && i + 1 < limit) {
                    i += 2
                    continue
                }
                if (c == '{') {
                    depth++
                } else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        return i
                    }
                }
                i++
            }
            return -1
        }
    }
}
