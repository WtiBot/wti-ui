package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/// Package-private builder producing the context-aware menu entries for {@link WtiEditorContextMenu}.
final class WtiContextMenuBuilder {

    static final class MenuItem {
        final String label;
        final String shortcut;
        final boolean enabled;
        final boolean separator;
        final Runnable action;
        final BooleanSupplier navigate;

        private MenuItem(String label, String shortcut, boolean enabled, boolean separator, Runnable action, BooleanSupplier navigate) {
            this.label = label;
            this.shortcut = shortcut;
            this.enabled = enabled;
            this.separator = separator;
            this.action = action;
            this.navigate = navigate;
        }

        static MenuItem sep() {
            return new MenuItem("", "", false, true, null, null);
        }

        static MenuItem navigate(String label, BooleanSupplier action) {
            return new MenuItem(label, "", true, false, null, action);
        }

        static MenuItem action(String label, String shortcut, boolean enabled, Runnable action) {
            return new MenuItem(label, shortcut, enabled, false, action, null);
        }
    }

    interface Callbacks {
        void onSave();

        void onFind();

        void onRenameActive();

        void onJumpToCitation();

        void writeClipboard(String text);
    }

    private WtiContextMenuBuilder() {
    }

    static List<MenuItem> build(
            final WtiLiveEditorSession session,
            final DocumentSnapshot snap,
            final String clip,
            BooleanSupplier openPage,
            final Callbacks callbacks) {
        final List<MenuItem> items = new ArrayList<MenuItem>();
        final boolean hasSel = snap.hasSelection();
        final boolean hasClip = clip != null && !clip.isEmpty();
        final boolean insideSection = snap.getActiveEmbedId() > 0;
        final boolean clipHasBraces = hasClip && (clip.indexOf('{') >= 0 || clip.indexOf('}') >= 0);

        if (openPage != null) {
            items.add(MenuItem.navigate("Open page", openPage));
            items.add(MenuItem.sep());
        }
        addCitationGroup(items, session, callbacks);
        addClipboardAndSelectionGroup(items, session, snap, clip, hasSel, hasClip, insideSection, clipHasBraces, callbacks);
        items.add(MenuItem.sep());
        addAuthoringGroup(items, session, snap, hasSel);
        if (insideSection) {
            addActiveSectionGroup(items, session, snap.getActiveEmbedId(), callbacks);
        }
        items.add(MenuItem.sep());
        addDocumentGroup(items, session, snap, callbacks);
        return items;
    }

    private static void addCitationGroup(
            List<MenuItem> items,
            final WtiLiveEditorSession session,
            final Callbacks callbacks) {
        if (session.getCitationAtCaret() == null) {
            return;
        }
        items.add(MenuItem.action("Resize Citation Chunk\u2026", "Ctrl+Space", true, new Runnable() {
            @Override
            public void run() {
                session.engageCitationAtCaret();
            }
        }));
        items.add(MenuItem.action("Jump to Cited Source \u2197", "", callbacks != null, new Runnable() {
            @Override
            public void run() {
                if (callbacks != null) {
                    callbacks.onJumpToCitation();
                }
            }
        }));
        items.add(MenuItem.sep());
    }

    private static void addClipboardAndSelectionGroup(
            List<MenuItem> items,
            final WtiLiveEditorSession session,
            final DocumentSnapshot snap,
            final String clip,
            boolean hasSel,
            boolean hasClip,
            boolean insideSection,
            boolean clipHasBraces,
            final Callbacks callbacks) {
        items.add(MenuItem.action("Cut", "Ctrl+X", hasSel, new Runnable() {
            @Override
            public void run() {
                callbacks.writeClipboard(session.cutSelection());
            }
        }));
        items.add(MenuItem.action("Copy", "Ctrl+C", hasSel, new Runnable() {
            @Override
            public void run() {
                callbacks.writeClipboard(session.getSelectedText());
            }
        }));
        items.add(MenuItem.action("Paste", "Ctrl+V", hasClip && !snap.isReadOnly(), new Runnable() {
            @Override
            public void run() {
                session.paste(clip);
            }
        }));
        if (hasSel && hasClip && WtiLiveEditorSession.isSingleUrl(clip.trim()) && !snap.isReadOnly()) {
            items.add(MenuItem.action("Paste raw URL text", "", true, new Runnable() {
                @Override
                public void run() {
                    session.pasteRaw(clip);
                }
            }));
        }
        if (insideSection && clipHasBraces && !snap.isReadOnly()) {
            items.add(MenuItem.action("Paste (escape braces)", "", true, new Runnable() {
                @Override
                public void run() {
                    session.pasteEscapingBraces(clip);
                }
            }));
        }
        items.add(MenuItem.action("Select Word", "2x Click", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectWordAt(snap.getCaretOffset());
            }
        }));
        items.add(MenuItem.action("Select Line", "3x Click", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectLineAt(snap.getCaretOffset());
            }
        }));
        items.add(MenuItem.action("Select All", "Ctrl+A", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectAll();
            }
        }));
    }

    private static void addAuthoringGroup(
            List<MenuItem> items,
            final WtiLiveEditorSession session,
            DocumentSnapshot snap,
            boolean hasSel) {
        if (hasSel) {
            items.add(MenuItem.action("Wrap as [Link]", "Ctrl+K", true, new Runnable() {
                @Override
                public void run() {
                    session.wrapSelectionAsLink();
                }
            }));
            items.add(MenuItem.action("Extract to [Section]->{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.SEPARATE_LARGE, "section");
                }
            }));
            items.add(MenuItem.action("Extract to (Inline Note)<-{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
            items.add(MenuItem.action("Extract & Rename", "Ctrl+Shift+E", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
            items.add(MenuItem.action("Bold (*...*)", "Ctrl+B", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("*", "*");
                }
            }));
            items.add(MenuItem.action("Italic (_..._)", "Ctrl+I", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("_", "_");
                }
            }));
            items.add(MenuItem.action("Underline (__...__)", "Ctrl+U", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("__", "__");
                }
            }));
            items.add(MenuItem.action("Inline Code (`...`)", "Ctrl+Shift+C", true, new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("`", "`");
                }
            }));
        } else {
            if (session.hasLinkAtCaret()) {
                items.add(MenuItem.action("Edit Link / Convert...", "Ctrl+Space", true, new Runnable() {
                    @Override
                    public void run() {
                        session.engageLinkPopover(false);
                    }
                }));
            }
            items.add(MenuItem.action("Insert [Section]->{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.insertSectionAtCaret(WtiEmbedVariant.SEPARATE_LARGE, "section");
                }
            }));
            items.add(MenuItem.action("Insert (Inline Note)<-{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.insertSectionAtCaret(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
        }
    }

    private static void addActiveSectionGroup(
            List<MenuItem> items,
            final WtiLiveEditorSession session,
            final long activeId,
            final Callbacks callbacks) {
        items.add(MenuItem.sep());
        items.add(MenuItem.action("Rename Section", "F2", callbacks != null, new Runnable() {
            @Override
            public void run() {
                callbacks.onRenameActive();
            }
        }));
        items.add(MenuItem.action("Mode: [page]  ->", "Alt+1", true, new Runnable() {
            @Override
            public void run() {
                session.changeEmbedVariant(activeId, WtiEmbedVariant.SEPARATE_LARGE);
            }
        }));
        items.add(MenuItem.action("Mode: [peek]  <-", "Alt+2", true, new Runnable() {
            @Override
            public void run() {
                session.changeEmbedVariant(activeId, WtiEmbedVariant.SEPARATE_SMALL);
            }
        }));
        items.add(MenuItem.action("Mode: (below) ->", "Alt+3", true, new Runnable() {
            @Override
            public void run() {
                session.changeEmbedVariant(activeId, WtiEmbedVariant.INLINE_LARGE);
            }
        }));
        items.add(MenuItem.action("Mode: (note)  <-", "Alt+4", true, new Runnable() {
            @Override
            public void run() {
                session.changeEmbedVariant(activeId, WtiEmbedVariant.INLINE_SMALL);
            }
        }));
        items.add(MenuItem.action("Exit Bottom", "}", true, new Runnable() {
            @Override
            public void run() {
                session.escape();
            }
        }));
        items.add(MenuItem.action("Collapse Section", "", true, new Runnable() {
            @Override
            public void run() {
                session.collapseEmbed(activeId);
            }
        }));
    }

    private static void addDocumentGroup(
            List<MenuItem> items,
            final WtiLiveEditorSession session,
            DocumentSnapshot snap,
            final Callbacks callbacks) {
        items.add(MenuItem.action("Find...", "Ctrl+F", callbacks != null, new Runnable() {
            @Override
            public void run() {
                callbacks.onFind();
            }
        }));
        items.add(MenuItem.action(
                snap.isReadOnly() ? "Unlock Card (Edit)" : "Lock Card (Read-only)",
                "Ctrl+Shift+R",
                true,
                new Runnable() {
                    @Override
                    public void run() {
                        session.toggleReadOnly();
                    }
                }));
        items.add(MenuItem.action("Undo", "Ctrl+Z", snap.canUndo(), new Runnable() {
            @Override
            public void run() {
                session.undo();
            }
        }));
        items.add(MenuItem.action("Redo", "Ctrl+Y", snap.canRedo(), new Runnable() {
            @Override
            public void run() {
                session.redo();
            }
        }));
        items.add(MenuItem.action("Save", "Ctrl+S", true, new Runnable() {
            @Override
            public void run() {
                callbacks.onSave();
            }
        }));
        if (snap.isDirty()) {
            items.add(MenuItem.action("Revert to Saved", "", true, new Runnable() {
                @Override
                public void run() {
                    session.revertToSaved();
                }
            }));
        }
    }
}
