package net.wti.ui.quest.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import spock.lang.Isolated
import spock.lang.Specification
import spock.lang.Unroll

import java.util.List
import java.util.function.Consumer

/**
 * Focused fake-actor specifications for the optional saved-note editor factory on
 * {@link ChecklistTreeView.Notes} mounted inside {@link ChecklistNoteRow.EntryActions}.
 */
@Isolated
class ChecklistSavedNoteEditorSpec extends Specification {
    interface FactoryNotes extends ChecklistTreeView.Notes, ChecklistTreeView.Notes.SavedNoteEditorFactory {}

    static class FakeRichEditor implements ChecklistTreeView.Notes.SavedNoteEditor {
        final Table container
        final Actor focusable
        final ChecklistTreeView.Notes.SavedNoteEditorCallbacks callbacks
        final String initialText
        final int initialCursor
        String value
        int cursor
        boolean disabled
        int disposeCount
        boolean detachedBeforeDispose

        FakeRichEditor(Skin skin, String initialText, int initialCursor,
                       ChecklistTreeView.Notes.SavedNoteEditorCallbacks callbacks) {
            this.initialText = initialText
            this.initialCursor = initialCursor
            this.value = initialText
            this.cursor = initialCursor
            this.callbacks = callbacks
            this.container = new Table(skin)
            this.container.name = 'fake-rich-editor-root'
            this.focusable = new Actor()
            this.focusable.name = 'fake-rich-editor-focus'
            this.container.add(focusable).growX().minHeight(80)
        }

        void edit(String text, int caret = text.length()) {
            value = text
            cursor = caret
            callbacks.changed()
        }

        void triggerCtrlS() {
            callbacks.requestSave()
        }

        @Override Actor actor() { container }
        @Override String text() { value }
        @Override int cursorPosition() { cursor }
        @Override Actor focusTarget() { focusable }
        @Override void setDisabled(boolean disabled) { this.disabled = disabled }
        @Override void dispose() {
            detachedBeforeDispose = (container.stage == null && container.parent == null)
            disposeCount++
        }
    }

    def previousApp, previousGraphics, previousInput
    Skin skin
    Stage stage
    ChecklistTreeView view
    final List<Runnable> uiQueue = []

    def setup() {
        previousApp = Gdx.app
        previousGraphics = Gdx.graphics
        previousInput = Gdx.input
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            postRunnable(_) >> { Runnable task -> uiQueue.add(task) }
        }
        Gdx.graphics = Stub(Graphics) { getWidth() >> 640; getHeight() >> 480 }
        Gdx.input = null
        skin = new ChecklistHookSkin()
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch))
    }

    def cleanup() {
        stage?.dispose()
        Gdx.app = previousApp
        Gdx.graphics = previousGraphics
        Gdx.input = previousInput
    }

    private ChecklistTreeView mountBoard(ChecklistTreeView.Notes notes) {
        view = new ChecklistTreeView(skin, { }, notes, true)
        def root = new ChecklistSnapshot.Entry('trip', 'trip-live', 'Trip', null, 1, null, false, false)
        def a = new ChecklistSnapshot.Entry('a', 'live-a', 'Pack', null, 1, null, false, false, 'member-a')
        def b = new ChecklistSnapshot.Entry('b', 'live-b', 'Book', null, 1, null, false, false, 'member-b')
        view.setGoal('trip', new ChecklistSnapshot(root, [a, b], true))
        view.setSize(640, 480)
        stage.addActor(view)
        view
    }

    static List actors(Group group) {
        group.children.toList().collectMany { [it] + (it instanceof Group ? actors(it) : []) }
    }

    Actor find(String name) { actors(view).find { it.name == name } }
    void click(String name) { find(name).fire(new ChangeListener.ChangeEvent()) }
    void drainUi() { while (!uiQueue.empty) uiQueue.remove(0).run() }

    @Unroll
    def 'optional factory mounts a non-TextArea editor and saves exact text once via #trigger'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def first = new ChecklistTreeView.NoteItem('n1', 1L, 'First')
        def second = new ChecklistTreeView.NoteItem('n2', 2L, 'Second')
        FakeRichEditor fake = null
        String operation = null
        Consumer<ChecklistTreeView.NoteResult> reply = null
        def editedText = '  exact line 1\nline 2  '
        def updated = new ChecklistTreeView.NoteItem('n2', 3L, editedText)

        when:
        click('open:task:a')
        click('quest-saved-note:n2')

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(2L, [first, second], null))
        }
        1 * notes.savedNotePreview('trip', 'member-a', first, skin) >> null
        1 * notes.savedNotePreview('trip', 'member-a', second, skin) >> null
        1 * notes.createSavedNoteEditor('trip', 'member-a', second, 'Second', 6, skin, _) >> { args ->
            fake = new FakeRichEditor(args[5] as Skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
            fake
        }
        0 * notes._
        fake != null
        !(fake.actor() instanceof TextArea)
        !(fake.focusTarget() instanceof TextArea)
        find('fake-rich-editor-root').is(fake.container)
        stage.keyboardFocus.is(fake.focusable)
        !fake.disabled
        actors(view).count { it.name == 'Save' } == 1

        when: 'text changes and save is triggered while a duplicate trigger arrives in flight'
        fake.edit(editedText, 5)
        if (trigger == 'Save button') {
            click('Save')
        } else {
            fake.triggerCtrlS()
            drainUi()
        }
        // Duplicate Save button and Ctrl+S while pending must not issue a second persistence call.
        click('Save')
        fake.triggerCtrlS()
        drainUi()

        then:
        1 * notes.change('trip', 'member-a', 2L, _, 'n2', editedText, false, _) >> { args ->
            operation = args[3] as String
            reply = args[7] as Consumer
        }
        0 * notes._
        fake.disabled
        find('Save').disabled
        find('Cancel').disabled
        actors(view).any { it instanceof Label && it.text.toString() == 'Saving edit...' }

        when: 'the save is acknowledged'
        reply.accept(new ChecklistTreeView.NoteResult(3L, [first, updated], null, operation))
        // Stale callback after completion must stay inert.
        fake.triggerCtrlS()
        drainUi()

        then:
        1 * notes.savedNotePreview('trip', 'member-a', first, skin) >> null
        1 * notes.savedNotePreview('trip', 'member-a', updated, skin) >> null
        0 * notes._
        fake.disposeCount == 1
        fake.detachedBeforeDispose
        find('fake-rich-editor-root') == null
        find('quest-saved-note:n2').text.toString() == editedText
        stage.keyboardFocus.is(find('quest-saved-note:n2'))

        where:
        trigger << ['Save button', 'Ctrl+S callback']
    }

    def 'Escape keeps the session draft and cursor via NoteEditResume while Cancel discards it'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def rev1 = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        def rev5 = new ChecklistTreeView.NoteItem('n1', 5L, 'Changed elsewhere')
        List<FakeRichEditor> created = []
        notes.createSavedNoteEditor('trip', 'member-a', _, _, _, skin, _) >> { args ->
            def editor = new FakeRichEditor(args[5] as Skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
            created << editor
            editor
        }

        when: 'editing and pressing Escape on the stage'
        click('open:task:a')
        click('quest-saved-note:n1')
        created[0].edit('Session draft\nline 2', 7)
        stage.keyDown(Input.Keys.ESCAPE)
        stage.keyUp(Input.Keys.ESCAPE)

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [rev1], null))
        }
        0 * notes.change(*_)
        created.size() == 1
        created[0].disposeCount == 1
        created[0].detachedBeforeDispose
        find('fake-rich-editor-root') == null
        stage.keyboardFocus.is(find('quest-saved-note:n1'))

        when: 'reopening the same note resumes exact text and cursor, and Cancel discards it'
        click('quest-saved-note:n1')
        def resumedText = created[1].initialText
        def resumedCursor = created[1].initialCursor
        click('Cancel')
        click('quest-saved-note:n1')

        then:
        resumedText == 'Session draft\nline 2'
        resumedCursor == 7
        created[1].disposeCount == 1
        created[1].detachedBeforeDispose
        created[2].initialText == 'Original'
        created[2].initialCursor == 'Original'.length()
        stage.keyboardFocus.is(created[2].focusable)
        0 * notes.change(*_)

        when: 'Escape via callback keeps a draft that is dropped once the note revision advances'
        created[2].edit('Kept on rev 1', 4)
        created[2].callbacks.requestEscape()
        drainUi()
        view.reloadOpenNotes('trip', 'member-a')
        click('quest-saved-note:n1')

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(5L, [rev5], null))
        }
        created[2].disposeCount == 1
        created[3].initialText == 'Changed elsewhere'
        created[3].initialCursor == 'Changed elsewhere'.length()

        when:
        click('Cancel')

        then:
        created[3].disposeCount == 1
        created[3].detachedBeforeDispose
        0 * notes.change(*_)
    }

    def 'conflict status blocks switch and stale controls or old rows cannot save after switching'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def noteA = new ChecklistTreeView.NoteItem('a1', 1L, 'First')
        def noteB = new ChecklistTreeView.NoteItem('b1', 1L, 'Other row note')
        List<FakeRichEditor> created = []
        notes.createSavedNoteEditor('trip', _, _, _, _, skin, _) >> { args ->
            def editor = new FakeRichEditor(args[5] as Skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
            created << editor
            editor
        }

        when: 'a save hits a -409 conflict'
        click('open:task:a')
        click('quest-saved-note:a1')
        created[0].edit('Conflicting change')
        def conflictSaveButton = find('Save')
        created[0].triggerCtrlS()
        drainUi()

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [noteA], null))
        }
        1 * notes.change('trip', 'member-a', 1L, _, 'a1', 'Conflicting change', false, _) >> { args ->
            (args[7] as Consumer).accept(new ChecklistTreeView.NoteResult(-409L, [], 'Conflict'))
        }
        conflictSaveButton.disabled
        !find('Cancel').disabled
        actors(view).any { it instanceof Label && it.text.toString() == 'This note changed. Cancel and reload before trying again.' }

        when: 'switching away while in conflict is blocked and duplicate saves are ignored'
        created[0].triggerCtrlS()
        drainUi()
        conflictSaveButton.fire(new ChangeListener.ChangeEvent())
        click('open:task:b')

        then:
        1 * notes.switchBlocked()
        0 * notes.change(*_)
        0 * notes.load('trip', 'member-b', _)
        created[0].disposeCount == 0

        when: 'cancelling, reloading, opening cleanly, then switching to row b detaches and neutralizes old row controls'
        click('Cancel')
        click('Reload notes')
        click('quest-saved-note:a1')
        def oldRowSaveButton = find('Save')
        def oldRowEditor = created[1]
        click('open:task:b')

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(2L, [new ChecklistTreeView.NoteItem('a1', 2L, 'First')], null))
        }
        1 * notes.load('trip', 'member-b', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [noteB], null))
        }
        created[0].disposeCount == 1
        created[0].detachedBeforeDispose
        oldRowEditor.disposeCount == 1
        oldRowEditor.detachedBeforeDispose
        !stage.keyboardFocus?.is(oldRowEditor.focusable)

        when: 'stale buttons and callbacks from the previous row are fired after switch'
        oldRowEditor.value = 'Stale edit after switch'
        conflictSaveButton.fire(new ChangeListener.ChangeEvent())
        oldRowSaveButton.fire(new ChangeListener.ChangeEvent())
        created[0].triggerCtrlS()
        drainUi()
        oldRowEditor.triggerCtrlS()
        drainUi()

        then:
        0 * notes.change(*_)
    }

    def 'reopening the same row after Cancel and Escape only activates the new actor and controls'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def item = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        List<FakeRichEditor> editors = []
        notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        notes.createSavedNoteEditor('trip', 'member-a', item, _, _, skin, _) >> { args ->
            def editor = new FakeRichEditor(skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
            editors.add(editor)
            editor
        }

        when:
        click('open:task:a')
        click('quest-saved-note:n1')
        editors[0].edit('Discarded')
        def staleSave = find('Save')
        def staleCancel = find('Cancel')
        click('Cancel')
        click('quest-saved-note:n1')
        editors[0].callbacks.requestSave()
        drainUi()
        editors[0].callbacks.requestCancel()
        drainUi()
        staleSave.fire(new ChangeListener.ChangeEvent())
        staleCancel.fire(new ChangeListener.ChangeEvent())

        then:
        0 * notes.change(*_)
        editors.size() == 2
        editors[0].disposeCount == 1
        editors[1].initialText == 'Original'
        editors[1].disposeCount == 0

        when:
        editors[1].edit('Retained', 3)
        editors[1].callbacks.requestEscape()
        drainUi()
        click('quest-saved-note:n1')
        editors[1].callbacks.requestSave()
        drainUi()
        editors[1].callbacks.requestEscape()
        drainUi()

        then:
        0 * notes.change(*_)
        editors.size() == 3
        editors[1].disposeCount == 1
        editors[2].initialText == 'Retained'
        editors[2].initialCursor == 3
        editors[2].disposeCount == 0

        when: "the currently mounted actor intentionally cancels"
        editors[2].callbacks.requestCancel()
        drainUi()
        click("quest-saved-note:n1")

        then:
        0 * notes.change(*_)
        editors[2].disposeCount == 1
        editors[3].initialText == "Original"
    }

    def 'Cancel retires the actor before focus loss can request Save or recursive Cancel'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def item = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        FakeRichEditor editor
        notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        notes.createSavedNoteEditor('trip', 'member-a', item, _, _, skin, _) >> { args ->
            editor = new FakeRichEditor(skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
        }
        click('open:task:a')
        click('quest-saved-note:n1')
        editor.edit('Discard me')
        int focusLosses = 0
        editor.focusable.addListener(new FocusListener() {
            @Override void keyboardFocusChanged(FocusListener.FocusEvent event, Actor actor, boolean focused) {
                if (!focused) {
                    focusLosses++
                    if (focusLosses == 1) {
                        editor.callbacks.requestSave()
                        editor.callbacks.requestCancel()
                    }
                }
            }
        })

        when:
        click('Cancel')

        then:
        0 * notes.change(*_)
        focusLosses == 1
        editor.disposeCount == 1
        editor.detachedBeforeDispose
        find('quest-saved-note:n1') != null
    }

    @Unroll
    def 'late success cannot reach a retired saved-note editor after #detach'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def item = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        FakeRichEditor editor
        Consumer pending
        String operation
        notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        notes.createSavedNoteEditor('trip', 'member-a', item, _, _, skin, _) >> { args ->
            editor = new FakeRichEditor(skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
        }
        click('open:task:a')
        click('quest-saved-note:n1')
        editor.edit('Pending')
        def row = find('open:task:a').parent
        while (!(row instanceof ChecklistNoteRow) && row != null) row = row.parent

        when:
        editor.callbacks.requestSave()
        drainUi()

        then:
        1 * notes.change('trip', 'member-a', 1L, _, 'n1', 'Pending', false, _) >> { args ->
            operation = args[3]
            pending = args[7] as Consumer
        }
        editor.disabled

        when:
        if (detach == 'goal removal') view.setGoalOrder([])
        else view.remove()
        assert row.stage == null
        pending.accept(new ChecklistTreeView.NoteResult(2L,
                [new ChecklistTreeView.NoteItem('n2', 2L, 'Late only')], null, operation))
        while (!uiQueue.empty) uiQueue.remove(0).run()
        editor.callbacks.requestSave()
        drainUi()

        then:
        0 * notes.change(*_)
        editor.disposeCount == 1
        editor.detachedBeforeDispose
        !actors(row).any { it.name == 'quest-saved-note:n2' }

        where:
        detach << ['goal removal', 'tree removal']
    }

    @Unroll
    def 'focus loss on dirty #action never dispatches Save, Escape or Cancel'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def item = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        FakeRichEditor editor
        notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        notes.createSavedNoteEditor('trip', 'member-a', item, _, _, skin, _) >> { args ->
            editor = new FakeRichEditor(skin, args[3] as String, args[4] as int,
                    args[6] as ChecklistTreeView.Notes.SavedNoteEditorCallbacks)
        }
        click('open:task:a')
        click('quest-saved-note:n1')
        editor.edit('Dirty draft')
        stage.keyboardFocus = editor.focusable
        int focusLosses = 0
        editor.focusable.addListener(new FocusListener() {
            @Override void keyboardFocusChanged(FocusListener.FocusEvent event, Actor actor, boolean focused) {
                if (!focused) {
                    focusLosses++
                    editor.callbacks.requestSave()
                    editor.callbacks.requestEscape()
                    editor.callbacks.requestCancel()
                }
            }
        })

        when:
        if (action == 'tree detach') view.remove()
        else view.setGoalOrder(['another', 'trip'])
        drainUi()

        then:
        0 * notes.change(*_)
        focusLosses >= 1
        editor.disposeCount == (action == 'tree detach' ? 1 : 0)
        editor.value == 'Dirty draft'
        (editor.container.stage == stage) == (action == 'retained reorder')

        where:
        action << ['tree detach', 'retained reorder']
    }

    def 'detaching a dirty editor on #removal keeps only a recoverable edit (deleting #deleting)'() {
        given:
        def notes = Mock(FactoryNotes)
        mountBoard(notes)
        def item = new ChecklistTreeView.NoteItem('n1', 1L, 'Original')
        List<FakeRichEditor> opened = []
        notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        notes.createSavedNoteEditor('trip', 'member-a', item, _, _, skin, _) >> { args ->
            def editor = new FakeRichEditor(skin, args[3], args[4], args[6])
            opened << editor
            editor
        }
        click('open:task:a')
        click('quest-saved-note:n1')
        opened.first().edit('Draft\nsecond line', 3)
        if (deleting) {
            stage.keyDown(Input.Keys.F8)
            stage.keyUp(Input.Keys.F8)
            assert stage.keyboardFocus.text.toString() == 'Delete note'
        }

        when:
        if (removal == 'goal') view.setGoalOrder([])
        else view.remove()
        drainUi()

        then:
        opened.first().disposeCount == 1
        opened.first().detachedBeforeDispose
        !find('fake-rich-editor-root')
        0 * notes.switchBlocked()
        0 * notes.change(*_)

        when:
        if (removal == 'goal') {
            view.remove()
            mountBoard(notes)
        } else stage.addActor(view)
        click('open:task:a')
        click('quest-saved-note:n1')
        drainUi()

        then:
        opened.size() == 2
        opened.last().initialText == (deleting ? item.text : 'Draft\nsecond line')
        opened.last().initialCursor == (deleting ? item.text.length() : 3)
        opened.first().disposeCount == 1
        0 * notes.change(*_)

        where:
        removal | deleting
        'tree'  | false
        'goal'  | false
        'tree'  | true
    }

    def 'a detached composer restores unsent text only for its member until explicitly discarded'() {
        given:
        def notes = Mock(ChecklistTreeView.Notes)
        notes.load('trip', _, _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [], null))
        }
        mountBoard(notes)
        click('open:task:a')
        click('note-pane-add')
        def draft = '  First line\nsecond line  '
        find('quest-note-text').text = draft

        when:
        view.remove()
        drainUi()
        stage.addActor(view)
        click('open:task:b')
        click('note-pane-add')

        then:
        find('quest-note-text').text.empty
        0 * notes.switchBlocked()
        0 * notes.storeDraft(*_)
        0 * notes.append(*_)

        when:
        click('open:task:a')

        then:
        find('quest-note-text').text == draft

        when:
        stage.keyboardFocus = find('quest-note-text')
        stage.keyDown(Input.Keys.ESCAPE)
        stage.keyUp(Input.Keys.ESCAPE)
        view.remove()
        drainUi()
        stage.addActor(view)
        click('open:task:a')
        click('note-pane-add')

        then:
        find('quest-note-text').text.empty
        0 * notes.append(*_)
    }

    def 'an editor that declines the slot cannot control the built-in draft (null actor #nullActor)'() {
        given:
        def notes = Mock(FactoryNotes)
        def editor = Mock(ChecklistTreeView.Notes.SavedNoteEditor)
        def item = new ChecklistTreeView.NoteItem('p1', 1L, 'Plain text')
        ChecklistTreeView.Notes.SavedNoteEditorCallbacks declined
        mountBoard(notes)

        when:
        click('open:task:a')
        click('quest-saved-note:p1')

        then:
        1 * notes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        1 * notes.createSavedNoteEditor(_, _, _, _, _, _, _) >> { args ->
            declined = args[6]
            nullActor ? editor : null
        }
        (nullActor ? 1 : 0) * editor.actor() >> null
        (nullActor ? 1 : 0) * editor.dispose()
        def fallback = find('quest-note-edit')
        fallback instanceof NoteTextArea

        when:
        fallback.text = 'Draft in progress'
        declined.changed()
        declined.requestSave()
        declined.requestEscape()
        declined.requestCancel()
        drainUi()

        then:
        0 * notes.change(_, _, _, _, _, _, _, _)
        0 * editor._
        find('quest-note-edit').is(fallback)
        fallback.text == 'Draft in progress'
        !fallback.disabled

        where:
        nullActor << [false, true]
    }

    def 'no factory and null factory preserve NoteTextArea, preview, delete cancel, and append composer'() {
        given:
        def plainNotes = Mock(ChecklistTreeView.Notes)
        def nullFactory = Mock(FactoryNotes)
        def updatedItem = new ChecklistTreeView.NoteItem('p1', 2L, 'Fallback edit')
        mountBoard(plainNotes)
        def item = new ChecklistTreeView.NoteItem('p1', 1L, 'Plain text')
        def preview = new Table(skin)
        preview.name = 'plain-preview'

        when: 'a plain Notes host opens and edits a saved note'
        click('open:task:a')

        then:
        1 * plainNotes.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        1 * plainNotes.savedNotePreview('trip', 'member-a', item, skin) >> preview
        0 * plainNotes._
        find('plain-preview').is(preview)

        when:
        click('quest-saved-note:p1')

        then: 'plain Notes never sees any factory invocation and keeps built-in NoteTextArea'
        0 * plainNotes._
        def builtIn = find('quest-note-edit')
        builtIn instanceof NoteTextArea
        builtIn.text == 'Plain text'

        when: 'delete confirmation cancel preserves the draft and append composer still opens'
        builtIn.text = 'Draft before delete cancel'
        stage.keyDown(Input.Keys.F8)
        stage.keyUp(Input.Keys.F8)
        stage.keyDown(Input.Keys.ESCAPE)
        stage.keyUp(Input.Keys.ESCAPE)

        then:
        builtIn.text == 'Draft before delete cancel'
        !builtIn.disabled

        when:
        click('Cancel')
        click('note-pane-add')

        then:
        find('quest-note-text') instanceof NoteTextArea
        0 * plainNotes._

        when: 'a factory host returns null to opt out dynamically'
        stage.clear()
        mountBoard(nullFactory)
        click('open:task:a')
        click('quest-saved-note:p1')
        def fallback = find('quest-note-edit')
        fallback.text = 'Fallback edit'
        click('Save')

        then:
        1 * nullFactory.load('trip', 'member-a', _) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [item], null))
        }
        1 * nullFactory.savedNotePreview('trip', 'member-a', item, skin) >> null
        1 * nullFactory.createSavedNoteEditor('trip', 'member-a', item, 'Plain text', 10, skin, _) >> null
        1 * nullFactory.change('trip', 'member-a', 1L, _, 'p1', 'Fallback edit', false, _) >> { args ->
            (args[7] as Consumer).accept(new ChecklistTreeView.NoteResult(2L, [updatedItem], null, args[3] as String))
        }
        1 * nullFactory.savedNotePreview('trip', 'member-a', updatedItem, skin) >> null
        0 * nullFactory._
        fallback instanceof NoteTextArea
        find('quest-saved-note:p1').text.toString() == 'Fallback edit'
    }
}
