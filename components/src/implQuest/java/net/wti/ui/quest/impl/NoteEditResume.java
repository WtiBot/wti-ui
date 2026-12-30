package net.wti.ui.quest.impl;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

/// R022: an edit to a saved note that Esc closed, kept in memory so reopening the same note
/// resumes it. Session only: nothing is written to disk or sent anywhere.
///
/// Scoped by the host's note service, goal, member, note id and the note's exact revision, so a
/// note that changed since, or another board or profile, never receives someone else's text.
final class NoteEditResume {
    private static final Map<ChecklistTreeView.Notes, Map<String, NoteEditResume>> BY_HOST = new WeakHashMap<>();

    // An unsent addition has no note id or revision. Keep its operation with its text
    // so a reload can reconcile an append whose receipt arrived after detachment.
    private static final Map<ChecklistTreeView.Notes, Map<List<String>, ChecklistTreeView.NoteDraft>> COMPOSERS =
            new WeakHashMap<>();

    static synchronized void keepComposer(ChecklistTreeView.Notes notes, String root, String member,
                                          ChecklistTreeView.NoteDraft draft) {
        COMPOSERS.computeIfAbsent(notes, ignored -> new HashMap<>()).put(Arrays.asList(root, member), draft);
    }

    static synchronized ChecklistTreeView.NoteDraft takeComposer(ChecklistTreeView.Notes notes,
                                                                 String root, String member) {
        final Map<List<String>, ChecklistTreeView.NoteDraft> drafts = COMPOSERS.get(notes);
        return drafts == null ? null : drafts.remove(Arrays.asList(root, member));
    }

    final String text;
    final int cursor;

    private NoteEditResume(String text, int cursor) {
        this.text = text;
        this.cursor = Math.max(0, Math.min(cursor, text.length()));
    }

    private static String key(String root, String member, String noteId, long revision) {
        return root + '\u0000' + member + '\u0000' + noteId + '\u0000' + revision;
    }

    private static String noteKey(String root, String member, String noteId) {
        return root + '\u0000' + member + '\u0000' + noteId + '\u0000';
    }

    private static synchronized Map<String, NoteEditResume> host(ChecklistTreeView.Notes notes) {
        return BY_HOST.computeIfAbsent(notes, ignored -> new HashMap<>());
    }

    /// Keeps the edit, replacing any older kept edit of the same note.
    static synchronized void keep(ChecklistTreeView.Notes notes, String root, String member, String noteId,
                                  long revision, String text, int cursor) {
        forget(notes, root, member, noteId);
        host(notes).put(key(root, member, noteId, revision), new NoteEditResume(text, cursor));
    }

    /// @return the kept edit for exactly this revision, or null; an edit kept against an older
    /// revision is dropped rather than applied to text it never saw
    static synchronized NoteEditResume take(ChecklistTreeView.Notes notes, String root, String member,
                                            String noteId, long revision) {
        final NoteEditResume kept = host(notes).remove(key(root, member, noteId, revision));
        forget(notes, root, member, noteId);
        return kept;
    }

    /// Drops every kept edit of this note: an explicit discard or a successful save.
    static synchronized void forget(ChecklistTreeView.Notes notes, String root, String member, String noteId) {
        final String prefix = noteKey(root, member, noteId);
        for (Iterator<String> keys = host(notes).keySet().iterator(); keys.hasNext(); ) {
            if (keys.next().startsWith(prefix)) keys.remove();
        }
    }
}
