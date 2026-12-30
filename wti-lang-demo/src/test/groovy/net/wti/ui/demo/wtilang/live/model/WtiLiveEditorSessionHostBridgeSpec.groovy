package net.wti.ui.demo.wtilang.live.model

import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.SaveAckResult
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.SaveAckStatus
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.SaveSubmission
import spock.lang.Specification

import java.nio.charset.StandardCharsets

class WtiLiveEditorSessionHostBridgeSpec extends Specification {

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8)
    }

    private static void appendText(WtiLiveEditorSession session, String text) {
        session.setCaret(session.getSource().length(), false)
        for (int i = 0; i < text.length(); i++) {
            session.typeChar(text.charAt(i))
        }
    }

    def 'synchronous standalone save and local read-only toggle behavior are preserved'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.loadDocument('standalone-doc', 'Alpha', utf8('Alpha'))
        List<byte[]> written = []
        WtiSaveTarget syncTarget = new WtiSaveTarget() {
            @Override
            WtiSaveReceipt save(String documentId, String expectedRevision, byte[] utf8Bytes, byte[] lastKnownDiskBytes) {
                written.add(utf8Bytes)
                return WtiSaveReceipt.saved('sync-1', utf8Bytes.length)
            }
        }

        when:
        appendText(session, ' beta')

        then:
        session.getSource() == 'Alpha beta'
        session.getSnapshot().getSource() == 'Alpha beta'
        session.isDirty()
        !syncTarget.isAsynchronous()

        when:
        WtiSaveReceipt receipt = session.save(syncTarget)

        then:
        receipt.isSuccess()
        receipt.getStatus() == WtiSaveReceipt.Status.SAVED
        written.size() == 1
        new String(written[0], StandardCharsets.UTF_8) == 'Alpha beta'
        !session.isDirty()
        !session.hasPendingSave()
        session.getLastSaveReceipt().isSuccess()

        when: 'standalone local read-only lock is toggled on and back off'
        session.toggleReadOnly()

        then:
        session.isReadOnly()
        !session.isHostReadOnly()

        when:
        session.toggleReadOnly()

        then:
        !session.isReadOnly()
        !session.isHostReadOnly()
    }

    def 'async host save stays dirty while pending and becomes clean only on matching ack'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.setHostBinding('lq-binding-1')
        session.loadDocument('doc-1', 'Alpha', utf8('Alpha'))
        List<SaveSubmission> inFlight = []
        WtiSaveTarget.Async hostTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                inFlight.add(submission)
            }
        }
        session.setDefaultSaveTarget(hostTarget)

        when:
        appendText(session, ' beta')
        SaveSubmission submission = session.submitSave()

        then: 'submission is pending and does not falsely mark the draft clean'
        hostTarget.isAsynchronous()
        inFlight.size() == 1
        inFlight[0].is(submission)
        submission.isSubmitted()
        submission.isPending()
        submission.getDocumentId() == 'doc-1'
        submission.getHostBinding() == 'lq-binding-1'
        submission.getExpectedRevision() == ''
        submission.getExpectedRevision() != 'v' + session.getVersion()
        submission.getSource() == 'Alpha beta'
        new String(submission.getUtf8Bytes(), StandardCharsets.UTF_8) == 'Alpha beta'
        new String(submission.getLastKnownDiskBytes(), StandardCharsets.UTF_8) == 'Alpha'
        session.hasPendingSave()
        session.isDirty()
        session.getLastSaveReceipt() == null

        when: 'host acknowledges the exact submitted revision'
        SaveAckResult ack = submission.acknowledge(WtiSaveReceipt.savedUnpublished('git123', submission.getUtf8Bytes().length))

        then:
        ack.getStatus() == SaveAckStatus.APPLIED
        ack.isAppliedClean()
        !ack.isStale()
        !ack.isFailed()
        !submission.isPending()
        submission.isSettled()
        !session.hasPendingSave()
        !session.isDirty()
        session.getHostRevision() == 'git123'
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.SAVED_UNPUBLISHED
    }

    def 'older async acknowledgment does not make later draft clean or erase it'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.setHostBinding('lq-card-1')
        session.loadDocument('doc-1', 'Alpha', utf8('Alpha'))
        List<SaveSubmission> inFlight = []
        WtiSaveTarget.Async hostTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                inFlight.add(submission)
            }
        }
        session.setDefaultSaveTarget(hostTarget)

        when: 'user edits to v1, submits async save, then continues typing v2 before ack'
        appendText(session, ' beta')
        SaveSubmission firstSubmission = session.submitSave()
        appendText(session, ' gamma')

        then:
        session.getSource() == 'Alpha beta gamma'
        session.getSnapshot().getSource() == 'Alpha beta gamma'
        session.isDirty()

        when: 'host asynchronously acknowledges the older v1 revision'
        SaveAckResult olderAck = session.acknowledgeSave(
                firstSubmission,
                WtiSaveReceipt.savedUnpublished('rev-v1', firstSubmission.getUtf8Bytes().length))

        then: 'later draft is preserved and remains dirty with no false-clean receipt'
        olderAck.getStatus() == SaveAckStatus.STALE_CONTENT
        olderAck.isStale()
        !olderAck.isAppliedClean()
        !olderAck.isFailed()
        session.getSource() == 'Alpha beta gamma'
        session.getSnapshot().getSource() == 'Alpha beta gamma'
        session.isDirty()
        session.getLastSaveReceipt() == null
        !session.hasPendingSave()

        when: 'user submits the newer v2 draft and host acknowledges it'
        SaveSubmission secondSubmission = session.submitSave()

        then: 'second submission carries the acknowledged v1 baseline bytes'
        secondSubmission.getSource() == 'Alpha beta gamma'
        new String(secondSubmission.getLastKnownDiskBytes(), StandardCharsets.UTF_8) == 'Alpha beta'
        session.isDirty()

        when:
        SaveAckResult secondAck = secondSubmission.acknowledge(
                WtiSaveReceipt.savedUnpublished('rev-v2', secondSubmission.getUtf8Bytes().length))

        then:
        secondAck.getStatus() == SaveAckStatus.APPLIED
        secondAck.isAppliedClean()
        session.getSource() == 'Alpha beta gamma'
        !session.isDirty()
        session.getLastSaveReceipt().getShortRevisionId() == 'rev-v2'
    }

    def 'out-of-order late acknowledgment after newer save succeeded is ignored'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.loadDocument('doc-1', 'Alpha', utf8('Alpha'))
        int snapshotNotifications = 0
        session.addListener(new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                snapshotNotifications++
            }
        })

        when:
        appendText(session, ' beta')
        SaveSubmission first = session.beginSaveSubmission()
        appendText(session, ' gamma')
        SaveSubmission second = session.beginSaveSubmission()

        SaveAckResult secondAck = second.acknowledge(WtiSaveReceipt.saved('rev-2', second.getUtf8Bytes().length))
        long versionAfterSecond = session.getVersion()
        int notificationsAfterSecond = snapshotNotifications

        then:
        secondAck.isAppliedClean()
        !session.isDirty()
        !session.hasPendingSave()
        !first.isPending()

        when: 'older first submission arrives late'
        SaveAckResult lateFirstAck = first.acknowledge(WtiSaveReceipt.saved('rev-1', first.getUtf8Bytes().length))

        then:
        lateFirstAck.getStatus() == SaveAckStatus.STALE_BINDING
        lateFirstAck.isIgnored()
        lateFirstAck.isStale()
        session.getSource() == 'Alpha beta gamma'
        !session.isDirty()
        session.getLastSaveReceipt().getShortRevisionId() == 'rev-2'
        session.getVersion() == versionAfterSecond
        snapshotNotifications == notificationsAfterSecond
    }

    def 'stale binding, other document, wrong editor, target change, and duplicate acks are ignored'() {
        given:
        WtiLiveEditorSession editorA = new WtiLiveEditorSession(null)
        WtiLiveEditorSession editorB = new WtiLiveEditorSession(null)
        editorA.setHostBinding('binding-A')
        editorA.loadDocument('doc-1', 'Alpha', utf8('Alpha'))
        editorB.setHostBinding('binding-B')
        editorB.loadDocument('doc-1', 'Bravo', utf8('Bravo'))

        int notificationsB = 0
        editorB.addListener(new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                notificationsB++
            }
        })

        when: 'editorA submits a save and that token is mistakenly sent to editorB'
        appendText(editorA, ' edited')
        SaveSubmission tokenA = editorA.beginSaveSubmission()
        appendText(editorB, ' draft')
        long versionB = editorB.getVersion()
        int countBeforeWrongAck = notificationsB
        SaveAckResult wrongEditorAck = editorB.acknowledgeSave(
                tokenA,
                WtiSaveReceipt.saved('rev-wrong', tokenA.getUtf8Bytes().length))

        then: 'editorB ignores it completely without poisoning tokenA'
        wrongEditorAck.getStatus() == SaveAckStatus.STALE_BINDING
        wrongEditorAck.isIgnored()
        editorB.getSource() == 'Bravo draft'
        editorB.isDirty()
        editorB.getVersion() == versionB
        notificationsB == countBeforeWrongAck
        tokenA.isPending()

        when: 'editorA switches to another document and late ack arrives for doc-1'
        editorA.loadDocument('doc-2', 'Other doc', utf8('Other doc'))
        long versionOtherDoc = editorA.getVersion()
        SaveAckResult otherDocAck = editorA.acknowledgeSave(
                tokenA,
                WtiSaveReceipt.saved('rev-stale', tokenA.getUtf8Bytes().length))

        then:
        otherDocAck.getStatus() == SaveAckStatus.STALE_BINDING
        otherDocAck.isIgnored()
        editorA.getDocumentId() == 'doc-2'
        editorA.getSource() == 'Other doc'
        !editorA.isDirty()
        editorA.getLastSaveReceipt() == null
        editorA.getVersion() == versionOtherDoc

        when: 'same document is reloaded while a save is pending and a late failure arrives'
        appendText(editorA, ' v1')
        SaveSubmission reloadToken = editorA.beginSaveSubmission()
        editorA.loadDocument('doc-2', 'Reloaded server content', utf8('Reloaded server content'))
        long versionAfterReload = editorA.getVersion()
        SaveAckResult staleReloadFailure = editorA.failSave(reloadToken, 'Late network timeout')

        then: 'even late failure ack from prior load is ignored'
        staleReloadFailure.getStatus() == SaveAckStatus.STALE_BINDING
        staleReloadFailure.isIgnored()
        editorA.getSource() == 'Reloaded server content'
        !editorA.isDirty()
        editorA.getLastSaveReceipt() == null
        editorA.getVersion() == versionAfterReload

        when: 'host binding key changes while a save is pending'
        appendText(editorA, ' pending')
        SaveSubmission bindingToken = editorA.beginSaveSubmission()
        editorA.setHostBinding('binding-A-rebound')
        long versionAfterRebind = editorA.getVersion()
        SaveAckResult staleBindingAck = bindingToken.acknowledge(
                WtiSaveReceipt.saved('rev-rebound', bindingToken.getUtf8Bytes().length))

        then:
        staleBindingAck.getStatus() == SaveAckStatus.STALE_BINDING
        staleBindingAck.isIgnored()
        editorA.isBindingAwaitingLoad()
        editorA.isDirty()
        editorA.getVersion() == versionAfterRebind

        when: 'matching document is loaded for the rebound host and default save target changes while a save is pending'
        editorA.loadDocument('doc-2-rebound', 'Rebound content', utf8('Rebound content'), 'rev-rebound-0')
        appendText(editorA, ' draft')
        WtiSaveTarget.Async targetOne = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission sub) {}
        }
        WtiSaveTarget.Async targetTwo = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission sub) {}
        }
        editorA.setDefaultSaveTarget(targetOne)
        SaveSubmission targetToken = editorA.submitSave()
        editorA.setDefaultSaveTarget(targetTwo)
        long versionAfterTargetSwitch = editorA.getVersion()
        SaveAckResult staleTargetAck = targetToken.acknowledge(
                WtiSaveReceipt.saved('rev-target1', targetToken.getUtf8Bytes().length))

        then:
        !editorA.isBindingAwaitingLoad()
        staleTargetAck.getStatus() == SaveAckStatus.STALE_BINDING
        staleTargetAck.isIgnored()
        editorA.isDirty()
        editorA.getVersion() == versionAfterTargetSwitch

        when: 'valid submission is acknowledged twice'
        SaveSubmission freshToken = editorA.beginSaveSubmission()
        SaveAckResult firstAck = freshToken.acknowledge(
                WtiSaveReceipt.saved('rev-fresh', freshToken.getUtf8Bytes().length))
        SaveAckResult duplicateAck = freshToken.acknowledge(
                WtiSaveReceipt.saved('rev-fresh-dup', freshToken.getUtf8Bytes().length))

        then:
        firstAck.isAppliedClean()
        duplicateAck.getStatus() == SaveAckStatus.STALE_BINDING
        duplicateAck.isIgnored()
        editorA.getLastSaveReceipt().getShortRevisionId() == 'rev-fresh'
    }

    def 'async save failure keeps draft dirty and preserves unsaved edits'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.loadDocument('doc-1', 'Alpha', utf8('Alpha'))

        when: 'async save fails with conflict'
        appendText(session, ' edited')
        SaveSubmission submission = session.beginSaveSubmission()
        SaveAckResult conflictResult = submission.acknowledge(
                WtiSaveReceipt.conflict('Remote revision changed', 'https://lifequest.example/diff'))

        then:
        conflictResult.getStatus() == SaveAckStatus.FAILED
        conflictResult.isFailed()
        !conflictResult.isAppliedClean()
        !conflictResult.isStale()
        session.getSource() == 'Alpha edited'
        session.isDirty()
        !session.hasPendingSave()
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT

        when: 'async save fails with IO error or missing receipt'
        SaveSubmission ioSub = session.beginSaveSubmission()
        SaveAckResult ioResult = ioSub.fail('Server unreachable')
        SaveSubmission nullReceiptSub = session.beginSaveSubmission()
        SaveAckResult nullReceiptResult = nullReceiptSub.acknowledge(null)

        then:
        ioResult.getStatus() == SaveAckStatus.FAILED
        ioResult.isFailed()
        nullReceiptResult.getStatus() == SaveAckStatus.FAILED
        nullReceiptResult.isFailed()
        session.getSource() == 'Alpha edited'
        session.isDirty()
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.IO_ERROR

        when: 'host target throws synchronously during async submission'
        WtiSaveTarget.Async throwingTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission sub) {
                throw new IllegalStateException('Host transport offline')
            }
        }
        SaveSubmission thrownSub = session.submitSave(throwingTarget)

        then:
        thrownSub.isSettled()
        !thrownSub.isPending()
        !session.hasPendingSave()
        session.getSource() == 'Alpha edited'
        session.isDirty()
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.IO_ERROR

        when: 'synchronous save is mistakenly invoked with an asynchronous target'
        WtiSaveReceipt wrongModeReceipt = session.save(throwingTarget)

        then:
        !wrongModeReceipt.isSuccess()
        wrongModeReceipt.getStatus() == WtiSaveReceipt.Status.IO_ERROR
        session.isDirty()
    }

    def 'host-mandated read-only lock cannot be toggled off locally or bypassed'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.loadDocument('locked-doc', 'Protected text', null)
        int targetCalls = 0
        WtiSaveTarget.Async hostTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                targetCalls++
            }
        }
        WtiSaveTarget syncTarget = new WtiSaveTarget() {
            @Override
            WtiSaveReceipt save(String documentId, String expectedRevision, byte[] utf8Bytes, byte[] lastKnownDiskBytes) {
                targetCalls++
                return WtiSaveReceipt.saved('sync-1', utf8Bytes.length)
            }
        }

        when: 'host mandates read-only'
        session.setHostReadOnly(true, 'Published card')

        then:
        session.isReadOnly()
        session.isHostReadOnly()
        session.getHostReadOnlyReason() == 'Published card'
        session.getSnapshot().getStatusMessage().contains('Published card')

        when: 'local toggle and direct setReadOnly(false) are attempted'
        session.toggleReadOnly()
        session.setReadOnly(false)
        session.setReadOnly(true)
        appendText(session, ' hacked')
        session.paste(' injected')

        then: 'lock stays enforced and edits are refused'
        session.isReadOnly()
        session.isHostReadOnly()
        session.getSource() == 'Protected text'
        !session.isDirty()

        when: 'saves and seed materialization are attempted while host-locked'
        WtiSaveReceipt syncRefused = session.save(syncTarget)
        SaveSubmission asyncRefused = session.submitSave(hostTarget)
        SaveSubmission directRefused = session.beginSaveSubmission()
        WtiSaveReceipt seedRefused = session.materializeCleanSeed(syncTarget)

        then: 'all persistence entry points refuse with READ_ONLY and never invoke targets'
        syncRefused.getStatus() == WtiSaveReceipt.Status.READ_ONLY
        !asyncRefused.isSubmitted()
        !asyncRefused.isPending()
        asyncRefused.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        !directRefused.isSubmitted()
        directRefused.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        seedRefused.getStatus() == WtiSaveReceipt.Status.READ_ONLY
        targetCalls == 0

        when: 'another document is loaded while host lock is mandated'
        session.loadDocument('locked-doc-2', 'Still protected', utf8('Still protected'))
        session.toggleReadOnly()

        then: 'loading does not expand authority or clear host lock'
        session.isHostReadOnly()
        session.isReadOnly()

        when: 'host explicitly releases the read-only mandate'
        session.setHostReadOnly(false)

        then: 'editing becomes available again (redundant setReadOnly(true) while host-locked did not stick)'
        !session.isHostReadOnly()
        !session.isReadOnly()

        when:
        appendText(session, ' editable')

        then:
        session.getSource() == 'Still protected editable'
        session.isDirty()

        when: 'a pre-existing local lock is wrapped by a host lock and then host lock is released'
        session.setReadOnly(true)
        session.setHostReadOnly(true)
        session.toggleReadOnly()

        then: 'local toggle is blocked while host lock is active'
        session.isHostReadOnly()
        session.isReadOnly()

        when: 'host releases its lock'
        session.setHostReadOnly(false)

        then: 'pre-existing local lock remains until toggled off locally'
        !session.isHostReadOnly()
        session.isReadOnly()

        when:
        session.toggleReadOnly()

        then:
        !session.isReadOnly()
    }

    def 'host binding switch suppresses edits and saves until matching load and binds host-owned CAS revision'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        List<SaveSubmission> asyncSubmissions = []
        WtiSaveTarget.Async asyncTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                asyncSubmissions.add(submission)
            }
        }
        int syncCalls = 0
        WtiSaveTarget syncTarget = new WtiSaveTarget() {
            @Override
            WtiSaveReceipt save(String documentId, String expectedRevision, byte[] utf8Bytes, byte[] lastKnownDiskBytes) {
                syncCalls++
                return WtiSaveReceipt.saved('sync-unexpected', utf8Bytes.length)
            }
        }
        session.setDefaultSaveTarget(asyncTarget)
        session.loadHostDocument('binding-A', 'doc-A', 'Old A body', utf8('Old A body'), 'srv-A-1')

        when: 'user edits document A and submits an async save'
        appendText(session, ' draft')
        long versionAfterEditA = session.getVersion()
        SaveSubmission tokenA = session.submitSave()

        then: 'submission carries host-owned CAS revision rather than session version'
        !session.isBindingAwaitingLoad()
        session.getHostBinding() == 'binding-A'
        session.getHostRevision() == 'srv-A-1'
        tokenA.isSubmitted()
        tokenA.isPending()
        tokenA.getHostBinding() == 'binding-A'
        tokenA.getDocumentId() == 'doc-A'
        tokenA.getExpectedRevision() == 'srv-A-1'
        tokenA.getExpectedRevision() != 'v' + versionAfterEditA
        asyncSubmissions.size() == 1

        when: 'host switches binding without loading the matching document yet'
        session.setHostBinding('binding-B')
        appendText(session, ' stray')
        session.paste(' injected')
        session.backspace()
        session.undo()
        session.revertToSaved()
        SaveSubmission blockedAsync = session.submitSave()
        SaveSubmission blockedDirect = session.beginSaveSubmission()
        WtiSaveReceipt blockedSync = session.save(syncTarget)
        WtiSaveReceipt blockedSeed = session.materializeCleanSeed(syncTarget)
        SaveAckResult staleAckA = tokenA.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-A-2', tokenA.getUtf8Bytes().length))

        then: 'edits and all persistence entry points are suppressed so old bytes cannot be tagged as binding-B'
        session.isBindingAwaitingLoad()
        session.getHostBinding() == 'binding-B'
        session.getHostRevision() == ''
        session.getSource() == 'Old A body draft'
        !session.hasPendingSave()
        !tokenA.isPending()
        !blockedAsync.isSubmitted()
        !blockedAsync.isPending()
        blockedAsync.isSettled()
        blockedAsync.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        !blockedDirect.isSubmitted()
        blockedDirect.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        blockedSync.getStatus() == WtiSaveReceipt.Status.CONFLICT
        blockedSeed.getStatus() == WtiSaveReceipt.Status.CONFLICT
        staleAckA.getStatus() == SaveAckStatus.STALE_BINDING
        staleAckA.isIgnored()
        asyncSubmissions.size() == 1
        syncCalls == 0

        when: 'matching document for binding-B is loaded and edited'
        session.loadDocument('doc-B', 'New B body', utf8('New B body'), 'srv-B-7')
        appendText(session, ' edited')
        long versionAfterEditB = session.getVersion()
        SaveSubmission tokenB = session.submitSave()

        then: 'editing and submission resume with binding-B document and host-owned CAS revision'
        !session.isBindingAwaitingLoad()
        session.getHostBinding() == 'binding-B'
        session.getDocumentId() == 'doc-B'
        session.getHostRevision() == 'srv-B-7'
        tokenB.isSubmitted()
        tokenB.isPending()
        tokenB.getHostBinding() == 'binding-B'
        tokenB.getDocumentId() == 'doc-B'
        tokenB.getExpectedRevision() == 'srv-B-7'
        tokenB.getExpectedRevision() != 'v' + versionAfterEditB
        tokenB.getSource() == 'New B body edited'
        new String(tokenB.getLastKnownDiskBytes(), StandardCharsets.UTF_8) == 'New B body'
        asyncSubmissions.size() == 2

        when: 'host atomically switches to binding-C while tokenB is still in flight'
        session.loadHostDocument('binding-C', 'doc-C', 'Atomic C', utf8('Atomic C'), 'srv-C-10')
        SaveAckResult staleAckB = tokenB.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-B-8', tokenB.getUtf8Bytes().length))

        then: 'transition is immediately usable with no intermediate window and invalidates tokenB'
        !session.isBindingAwaitingLoad()
        !session.hasPendingSave()
        !tokenB.isPending()
        staleAckB.getStatus() == SaveAckStatus.STALE_BINDING
        staleAckB.isIgnored()
        session.getHostBinding() == 'binding-C'
        session.getDocumentId() == 'doc-C'
        session.getSource() == 'Atomic C'
        session.getHostRevision() == 'srv-C-10'
        !session.isDirty()

        when: 'document C is edited, submitted, and acknowledged with an explicit full CAS revision'
        appendText(session, ' update')
        SaveSubmission tokenC1 = session.submitSave()
        SaveAckResult ackC1 = tokenC1.acknowledge(
                WtiSaveReceipt.savedUnpublished('c11short', tokenC1.getUtf8Bytes().length),
                'srv-C-11-full')
        WtiSaveReceipt ackC1Receipt = session.getLastSaveReceipt()
        appendText(session, ' more')
        SaveSubmission tokenC2 = session.submitSave()
        SaveSubmission overrideSub = session.beginSaveSubmission('srv-C-override')

        then: 'CAS revision tracks explicit host revision independently of display badge and session version'
        tokenC1.getExpectedRevision() == 'srv-C-10'
        ackC1.isAppliedClean()
        ackC1Receipt != null
        ackC1Receipt.getShortRevisionId() == 'c11short'
        session.getLastSaveReceipt() == null
        session.getHostRevision() == 'srv-C-11-full'
        tokenC2.getExpectedRevision() == 'srv-C-11-full'
        overrideSub.getExpectedRevision() == 'srv-C-override'
        session.getHostRevision() == 'srv-C-11-full'

        when: 'host atomically loads a new document without a prior CAS revision'
        session.loadHostDocument('binding-D', 'doc-D', 'Fresh D', null)
        appendText(session, ' text')
        SaveSubmission tokenD = session.submitSave()

        then: 'unset host revision stays empty and never fabricates session version'
        session.getHostRevision() == ''
        tokenD.getExpectedRevision() == ''
        tokenD.getExpectedRevision() != 'v' + session.getVersion()
    }

    def 'older async success arriving after newer save failure preserves visible latest failed outcome'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        session.loadHostDocument('lq-card-rev', 'doc-rev', 'Alpha', utf8('Alpha'), 'srv-0')

        when: 'two saves are in flight for v1 and v2 and the newer v2 save fails first'
        appendText(session, ' beta')
        SaveSubmission first = session.beginSaveSubmission()
        appendText(session, ' gamma')
        SaveSubmission second = session.beginSaveSubmission()

        SaveAckResult secondFailure = second.acknowledge(
                WtiSaveReceipt.conflict('Remote revision changed', 'https://lifequest.example/diff'))

        then: 'latest failure is visible and older submission remains pending'
        first.getExpectedRevision() == 'srv-0'
        second.getExpectedRevision() == 'srv-0'
        secondFailure.getStatus() == SaveAckStatus.FAILED
        secondFailure.isFailed()
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getLastSaveReceipt().getMessage() == 'Remote revision changed'
        session.getLastSaveReceipt().getActionUrl() == 'https://lifequest.example/diff'
        session.getSnapshot().getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getSnapshot().getStatusMessage() == 'Remote revision changed'
        session.isDirty()
        session.hasPendingSave()
        session.getHostRevision() == 'srv-0'

        when: 'older v1 submission succeeds after the newer v2 failure'
        SaveAckResult olderSuccess = first.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-1', first.getUtf8Bytes().length))

        then: 'proven older persisted baseline advances while visible latest failure and dirty draft stay preserved'
        olderSuccess.getStatus() == SaveAckStatus.STALE_CONTENT
        olderSuccess.isStale()
        !olderSuccess.isAppliedClean()
        !olderSuccess.isFailed()
        session.getSource() == 'Alpha beta gamma'
        session.getSnapshot().getSource() == 'Alpha beta gamma'
        session.isDirty()
        !session.hasPendingSave()
        session.getHostRevision() == 'srv-1'
        session.getLastSaveReceipt() != null
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getLastSaveReceipt().getMessage() == 'Remote revision changed'
        session.getLastSaveReceipt().getActionUrl() == 'https://lifequest.example/diff'
        session.getSnapshot().getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getSnapshot().getStatusMessage() == 'Remote revision changed'

        when: 'user retries saving the newer draft after seeing the conflict'
        SaveSubmission retry = session.beginSaveSubmission()

        then: 'retry carries the proven older persisted baseline bytes and host CAS revision'
        retry.getSource() == 'Alpha beta gamma'
        retry.getExpectedRevision() == 'srv-1'
        new String(retry.getLastKnownDiskBytes(), StandardCharsets.UTF_8) == 'Alpha beta'

        when: 'retry succeeds'
        SaveAckResult retryAck = retry.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-2', retry.getUtf8Bytes().length))

        then: 'session settles clean at the new revision'
        retryAck.isAppliedClean()
        !session.isDirty()
        session.getHostRevision() == 'srv-2'
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.SAVED_UNPUBLISHED
        session.getLastSaveReceipt().getShortRevisionId() == 'srv-2'

        when: 'two concurrent saves carry identical content and the newer fails before the older succeeds'
        appendText(session, ' delta')
        SaveSubmission dupOlder = session.beginSaveSubmission()
        SaveSubmission dupNewer = session.beginSaveSubmission()
        SaveAckResult dupNewerFail = dupNewer.fail('Gateway timeout')
        SaveAckResult dupOlderSuccess = dupOlder.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-3', dupOlder.getUtf8Bytes().length))

        then: 'visible latest failure is still preserved instead of being overwritten by the older success'
        dupNewerFail.isFailed()
        dupOlderSuccess.getStatus() == SaveAckStatus.STALE_CONTENT
        !dupOlderSuccess.isAppliedClean()
        session.getHostRevision() == 'srv-3'
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.IO_ERROR
        session.getLastSaveReceipt().getMessage() == 'Gateway timeout'
        session.getSnapshot().getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.IO_ERROR
        session.getSnapshot().getStatusMessage() == 'Gateway timeout'
    }

    def 'listener setting host read-only during pending notification prevents async dispatch while post-dispatch lock keeps in-flight write distinguishable'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        List<SaveSubmission> dispatched = []
        WtiSaveTarget.Async asyncTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                dispatched.add(submission)
            }
        }
        session.setDefaultSaveTarget(asyncTarget)
        session.loadHostDocument('binding-A', 'doc-A', 'Alpha', utf8('Alpha'), 'srv-1')
        appendText(session, ' beta')

        boolean lockOnPending = true
        WtiLiveEditorSession.Listener lockListener = new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                if (lockOnPending && snapshot.getStatusMessage().startsWith('Saving ')) {
                    lockOnPending = false
                    session.setHostReadOnly(true, 'Locked during pending publish')
                }
            }
        }
        session.addListener(lockListener)

        when: 'submitSave publishes pending state and listener locks host read-only before target dispatch'
        SaveSubmission aborted = session.submitSave()

        then: 'async target is never invoked and submission is rejected before dispatch'
        dispatched.isEmpty()
        !aborted.isSubmitted()
        !aborted.isPending()
        aborted.isSettled()
        aborted.getImmediateReceipt() != null
        aborted.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        session.isHostReadOnly()
        session.isReadOnly()
        !session.hasPendingSave()
        session.getSource() == 'Alpha beta'
        session.isDirty()
        session.getLastSaveReceipt() != null
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        aborted.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-never', utf8('Alpha beta').length)).getStatus() == SaveAckStatus.STALE_BINDING

        when: 'host unlocks, dispatches an async write, and listener locks host read-only during a second pending publish'
        session.setHostReadOnly(false)
        SaveSubmission firstInFlight = session.submitSave()
        lockOnPending = true
        SaveSubmission abortedSecond = session.submitSave()

        then: 'second save is not dispatched while the already-dispatched write remains pending and distinguishable'
        dispatched.size() == 1
        dispatched[0].is(firstInFlight)
        !abortedSecond.isSubmitted()
        !abortedSecond.isPending()
        abortedSecond.isSettled()
        abortedSecond.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        firstInFlight.isSubmitted()
        firstInFlight.isPending()
        !firstInFlight.isSettled()
        session.hasPendingSave()
        session.isHostReadOnly()
        session.isReadOnly()
        !session.getSnapshot().getStatusMessage().toLowerCase().contains('cancel')

        when: 'the already-dispatched write fails after the second save was aborted pre-dispatch'
        SaveAckResult firstFailure = firstInFlight.fail('Network timeout')

        then: 'already-dispatched write still settles as FAILED rather than being falsely treated as superseded or cancelled'
        firstFailure.getStatus() == SaveAckStatus.FAILED
        firstFailure.isFailed()
        !firstInFlight.isPending()
        firstInFlight.isSettled()
        !session.hasPendingSave()
        session.isDirty()
        session.isHostReadOnly()
        session.getLastSaveReceipt().getStatus() == WtiSaveReceipt.Status.IO_ERROR

        when: 'host unlocks, dispatches a write, locks host read-only post-dispatch, refuses a new save, and acknowledges the in-flight write'
        session.removeListener(lockListener)
        session.setHostReadOnly(false)
        SaveSubmission postDispatchInFlight = session.submitSave()
        session.setHostReadOnly(true, 'Locked after dispatch')
        boolean pendingWhileLocked = postDispatchInFlight.isPending() && session.hasPendingSave()
        String statusWhileLocked = session.getSnapshot().getStatusMessage()
        SaveSubmission blockedAfterLock = session.submitSave()
        SaveAckResult ack = postDispatchInFlight.acknowledge(
                WtiSaveReceipt.savedUnpublished('srv-2', postDispatchInFlight.getUtf8Bytes().length))

        then: 'post-dispatch lock keeps the dispatched write pending without claiming cancellation and still settles cleanly'
        dispatched.size() == 2
        dispatched[1].is(postDispatchInFlight)
        pendingWhileLocked
        !statusWhileLocked.toLowerCase().contains('cancel')
        !blockedAfterLock.isSubmitted()
        blockedAfterLock.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.READ_ONLY
        ack.getStatus() == SaveAckStatus.APPLIED
        ack.isAppliedClean()
        !postDispatchInFlight.isPending()
        postDispatchInFlight.isSettled()
        !session.hasPendingSave()
        !session.isDirty()
        session.getHostRevision() == 'srv-2'
        session.isHostReadOnly()
        session.isReadOnly()
    }

    def 'listener rebinding host, reloading document, or swapping save target during pending notification prevents stale async dispatch'() {
        given:
        WtiLiveEditorSession session = new WtiLiveEditorSession(null)
        List<SaveSubmission> oldTargetCalls = []
        List<SaveSubmission> newTargetCalls = []
        WtiSaveTarget.Async oldTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                oldTargetCalls.add(submission)
            }
        }
        WtiSaveTarget.Async newTarget = new WtiSaveTarget.Async() {
            @Override
            void submit(SaveSubmission submission) {
                newTargetCalls.add(submission)
            }
        }
        session.setDefaultSaveTarget(oldTarget)
        session.loadHostDocument('binding-A', 'doc-A', 'Doc A', utf8('Doc A'), 'rev-A-1')
        appendText(session, ' edit')

        boolean rebindOnPending = true
        WtiLiveEditorSession.Listener rebindListener = new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                if (rebindOnPending && snapshot.getStatusMessage().startsWith('Saving ')) {
                    rebindOnPending = false
                    session.setHostBinding('binding-B')
                }
            }
        }
        session.addListener(rebindListener)

        when: 'listener calls setHostBinding during pending notification'
        SaveSubmission abortedByRebind = session.submitSave()

        then: 'old async target is never invoked and rebound awaiting-load state is preserved'
        oldTargetCalls.isEmpty()
        !abortedByRebind.isSubmitted()
        !abortedByRebind.isPending()
        abortedByRebind.isSettled()
        abortedByRebind.getHostBinding() == 'binding-A'
        abortedByRebind.getDocumentId() == 'doc-A'
        abortedByRebind.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getHostBinding() == 'binding-B'
        session.isBindingAwaitingLoad()
        !session.hasPendingSave()
        session.getLastSaveReceipt() == null

        when: 'matching document is loaded and listener switches atomically to another host document during pending notification'
        session.removeListener(rebindListener)
        session.loadDocument('doc-B', 'Doc B', utf8('Doc B'), 'rev-B-1')
        appendText(session, ' draft')
        boolean loadDocCOnPending = true
        WtiLiveEditorSession.Listener loadDocCListener = new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                if (loadDocCOnPending && snapshot.getStatusMessage().startsWith('Saving ')) {
                    loadDocCOnPending = false
                    session.loadHostDocument('binding-C', 'doc-C', 'Doc C', utf8('Doc C'), 'rev-C-1')
                }
            }
        }
        session.addListener(loadDocCListener)
        SaveSubmission abortedByDocLoad = session.submitSave()

        then: 'old async target is never invoked and newly loaded doc-C stays clean and unpoisoned'
        oldTargetCalls.isEmpty()
        !abortedByDocLoad.isSubmitted()
        !abortedByDocLoad.isPending()
        abortedByDocLoad.isSettled()
        abortedByDocLoad.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getHostBinding() == 'binding-C'
        session.getDocumentId() == 'doc-C'
        session.getSource() == 'Doc C'
        session.getHostRevision() == 'rev-C-1'
        !session.isDirty()
        !session.hasPendingSave()
        session.getLastSaveReceipt() == null
        session.getSnapshot().getStatusMessage().startsWith('Loaded doc-C')

        when: 'listener swaps default save target during pending notification'
        session.removeListener(loadDocCListener)
        appendText(session, ' changed')
        boolean swapTargetOnPending = true
        WtiLiveEditorSession.Listener swapTargetListener = new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                if (swapTargetOnPending && snapshot.getStatusMessage().startsWith('Saving ')) {
                    swapTargetOnPending = false
                    session.setDefaultSaveTarget(newTarget)
                }
            }
        }
        session.addListener(swapTargetListener)
        SaveSubmission abortedByTargetSwap = session.submitSave()

        then: 'neither old nor new async target is invoked and stale saving status is cleared'
        oldTargetCalls.isEmpty()
        newTargetCalls.isEmpty()
        !abortedByTargetSwap.isSubmitted()
        !abortedByTargetSwap.isPending()
        abortedByTargetSwap.isSettled()
        abortedByTargetSwap.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        !session.hasPendingSave()
        session.isDirty()
        session.getLastSaveReceipt() == null
        !session.getSnapshot().getStatusMessage().startsWith('Saving ')

        when: 'direct beginSaveSubmission also sees a host rebind during pending notification'
        session.removeListener(swapTargetListener)
        boolean rebindDirect = true
        WtiLiveEditorSession.Listener directRebindListener = new WtiLiveEditorSession.Listener() {
            @Override
            void onSnapshotChanged(DocumentSnapshot snapshot) {
                if (rebindDirect && snapshot.getStatusMessage().startsWith('Saving ')) {
                    rebindDirect = false
                    session.setHostBinding('binding-D')
                }
            }
        }
        session.addListener(directRebindListener)
        SaveSubmission abortedDirect = session.beginSaveSubmission()

        then: 'direct async submission is also rejected before host dispatch'
        !abortedDirect.isSubmitted()
        !abortedDirect.isPending()
        abortedDirect.isSettled()
        abortedDirect.getImmediateReceipt().getStatus() == WtiSaveReceipt.Status.CONFLICT
        session.getHostBinding() == 'binding-D'
        session.isBindingAwaitingLoad()
        !session.hasPendingSave()

        when: 'matching document is loaded and subsequent save runs on the new target with no mutating listener'
        session.removeListener(directRebindListener)
        session.loadDocument('doc-D', 'Doc D', utf8('Doc D'), 'rev-D-1')
        appendText(session, ' final')
        SaveSubmission freshSub = session.submitSave()
        SaveAckResult freshAck = freshSub.acknowledge(
                WtiSaveReceipt.savedUnpublished('rev-D-2', freshSub.getUtf8Bytes().length))

        then: 'new target receives only the valid post-switch save and settles cleanly'
        oldTargetCalls.isEmpty()
        newTargetCalls.size() == 1
        newTargetCalls[0].is(freshSub)
        freshAck.isAppliedClean()
        !session.isDirty()
        session.getHostRevision() == 'rev-D-2'
    }
}
