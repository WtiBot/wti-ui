package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.List;

/// Pure-Java-8 stateless text-transform policies returning minimal {@link EditPlan} splices.
///
/// Extracted from {@link WtiLiveEditorSession} so wrap/unwrap, link wrapping, section
/// extraction, rename, variant rewrite, URL paste, and find/replace transforms can be
/// understood and tested independently of session state and undo/reparse orchestration.
public final class WtiDocumentTransform {

    public static final class EditPlan {
        private final TextEdit edit;
        private final int newCaret;
        private final WtiLiveUndoStack.EditKind editKind;
        private final boolean structural;
        private final String statusMessage;

        public EditPlan(
                TextEdit edit,
                int newCaret,
                WtiLiveUndoStack.EditKind editKind,
                boolean structural,
                String statusMessage) {
            this.edit = edit;
            this.newCaret = newCaret;
            this.editKind = editKind;
            this.structural = structural;
            this.statusMessage = statusMessage == null ? "" : statusMessage;
        }

        public TextEdit getEdit() {
            return edit;
        }

        public int getNewCaret() {
            return newCaret;
        }

        public WtiLiveUndoStack.EditKind getEditKind() {
            return editKind;
        }

        public boolean isStructural() {
            return structural;
        }

        public String getStatusMessage() {
            return statusMessage;
        }
    }

    private WtiDocumentTransform() {
    }

    public static EditPlan wrapOrUnwrap(String source, int selStart, int selEnd, String prefix, String suffix) {
        final String p = prefix == null ? "" : prefix;
        final String s = suffix == null ? "" : suffix;
        final String inner = source.substring(selStart, selEnd);
        if (!p.isEmpty() && !s.isEmpty()
                && inner.length() >= p.length() + s.length()
                && inner.startsWith(p) && inner.endsWith(s)) {
            final String unwrapped = inner.substring(p.length(), inner.length() - s.length());
            return new EditPlan(
                    new TextEdit(selStart, selEnd, unwrapped),
                    selStart + unwrapped.length(),
                    WtiLiveUndoStack.EditKind.STRUCTURAL,
                    false,
                    "Removed formatting");
        }
        final String replacement = p + inner + s;
        final int newCaret = selStart == selEnd
                ? selStart + p.length()
                : selStart + replacement.length();
        return new EditPlan(
                new TextEdit(selStart, selEnd, replacement),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false,
                "");
    }

    public static EditPlan wrapAsLink(String source, int selStart, int selEnd) {
        final String inner = source.substring(selStart, selEnd);
        final String replacement = "[" + inner + "]";
        final int newCaret = selStart == selEnd
                ? selStart + 1
                : selStart + replacement.length();
        return new EditPlan(
                new TextEdit(selStart, selEnd, replacement),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false,
                "");
    }

    public static EditPlan extractToSection(
            String source,
            int selStart,
            int selEnd,
            WtiEmbedVariant variant,
            String defaultLabel) {
        final WtiEmbedVariant v = variant == null ? WtiEmbedVariant.SEPARATE_LARGE : variant;
        final String label = (defaultLabel == null || defaultLabel.trim().isEmpty()) ? "section" : defaultLabel.trim();
        final String inner = source.substring(selStart, selEnd);
        final String header = v.getOpenDelim() + label + v.getCloseDelim() + v.getArrow() + "{";
        final String replacement = header + inner + "}";
        final int bodyCaret = selStart + header.length() + inner.length();
        final String msg = inner.isEmpty()
                ? "Inserted " + v.getBadge() + " section"
                : "Extracted selection to " + v.getBadge() + " section";
        return new EditPlan(
                new TextEdit(selStart, selEnd, replacement),
                bodyCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                msg);
    }

    public static EditPlan renameEmbedLabel(
            String source,
            SyntaxNode embedNode,
            int caretOffset,
            String newRawLabel) {
        if (embedNode == null || newRawLabel == null) {
            return null;
        }
        final String trimmed = newRawLabel.replace("\r", "").replace("\n", "").trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        final TextSpan labelSpan = WtiParserContextHelper.labelSpan(embedNode);
        if (labelSpan == null) {
            return null;
        }
        final String current = source.substring(labelSpan.start(), labelSpan.end());
        if (current.equals(trimmed)) {
            return null;
        }
        final int delta = trimmed.length() - (labelSpan.end() - labelSpan.start());
        final int newCaret = caretOffset <= labelSpan.start()
                ? caretOffset
                : Math.max(labelSpan.start() + trimmed.length(), caretOffset + delta);
        return new EditPlan(
                new TextEdit(labelSpan.start(), labelSpan.end(), trimmed),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                "Renamed section to " + trimmed);
    }

    /// Changes the opener syntax without changing the label's displayed text or the body.
    public static EditPlan changeEmbedVariant(
            String source,
            SyntaxNode embedNode,
            int caretOffset,
            WtiEmbedVariant newVariant) {
        if (embedNode == null || embedNode.kind() != SyntaxKind.EMBED || newVariant == null) {
            return null;
        }
        final WtiEmbedVariant current = WtiParserContextHelper.variantOf(embedNode);
        if (current == newVariant) {
            return null;
        }
        final SyntaxNode label = embedNode.firstChildNode(SyntaxKind.LABEL);
        final SyntaxToken close = embedNode.firstChildToken(
                current.isInline() ? SyntaxKind.RPAREN : SyntaxKind.RBRACKET);
        final SyntaxToken arrow = embedNode.firstChildToken(SyntaxKind.ARROW);
        final SyntaxToken lbrace = embedNode.firstChildToken(SyntaxKind.LBRACE);
        if (label == null || close == null || arrow == null || lbrace == null) {
            return null;
        }
        final String newLabel = current.isInline() == newVariant.isInline()
                ? label.text()
                : escapeUnescapedLabelDelimiters(label, newVariant);
        final String newHeader = newVariant.getOpenDelim() + newLabel + newVariant.getCloseDelim()
                + source.substring(close.endOffset(), arrow.offset()) + newVariant.getArrow()
                + source.substring(arrow.endOffset(), lbrace.endOffset());
        final int headerStart = embedNode.offset();
        final int headerEnd = lbrace.endOffset();
        final int delta = newHeader.length() - (headerEnd - headerStart);
        final int newCaret = caretOffset <= headerStart
                ? caretOffset
                : Math.max(headerStart + newHeader.length(), caretOffset + delta);
        return new EditPlan(
                new TextEdit(headerStart, headerEnd, newHeader),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                "Mode set to " + newVariant.getBadge() + " (" + newVariant.formatHeader("label") + ")");
    }

    /// Escape only literal destination delimiters; copying ESCAPE tokens intact also
    /// preserves backslash parity and any punctuation the author already escaped.
    private static String escapeUnescapedLabelDelimiters(SyntaxNode label, WtiEmbedVariant variant) {
        final char open = variant.getOpenDelim().charAt(0);
        final char close = variant.getCloseDelim().charAt(0);
        final StringBuilder escaped = new StringBuilder();
        for (SyntaxToken token : label.tokens()) {
            final String text = token.text();
            if (token.kind() == SyntaxKind.LABEL_TEXT) {
                for (int i = 0; i < text.length(); i++) {
                    final char c = text.charAt(i);
                    if (c == open || c == close) {
                        escaped.append('\\');
                    }
                    escaped.append(c);
                }
            } else {
                escaped.append(text);
            }
        }
        return escaped.toString();
    }

    public static EditPlan replaceSelectionIfMatches(
            String source,
            int selStart,
            int selEnd,
            String query,
            String replacement,
            boolean caseSensitive) {
        if (query == null || query.isEmpty() || selStart == selEnd) {
            return null;
        }
        final String selected = source.substring(selStart, selEnd);
        final boolean matches = caseSensitive ? selected.equals(query) : selected.equalsIgnoreCase(query);
        if (!matches) {
            return null;
        }
        final String rep = replacement == null ? "" : replacement;
        return new EditPlan(
                new TextEdit(selStart, selEnd, rep),
                selStart + rep.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                "Replaced 1 match");
    }

    public static EditPlan replaceAllMatches(
            String source,
            String query,
            String replacement,
            int caretOffset,
            boolean caseSensitive) {
        return replaceAllMatches(source, replacement, caretOffset, WtiTextSearcher.findAll(source, query, caseSensitive));
    }

    static EditPlan replaceAllMatches(
            String source, String replacement, int caretOffset, List<WtiTextSearcher.MatchSpan> matches) {
        if (matches.isEmpty()) {
            return null;
        }
        final String rep = replacement == null ? "" : replacement;
        final StringBuilder sb = new StringBuilder(source.length() + matches.size() * rep.length());
        int cursor = 0;
        int mappedCaret = caretOffset;
        for (int i = 0; i < matches.size(); i++) {
            final WtiTextSearcher.MatchSpan m = matches.get(i);
            sb.append(source, cursor, m.getStart());
            // A fixed offset can end up inside an unrelated closed section after an earlier match grows.
            if (caretOffset >= m.getEnd()) {
                mappedCaret += rep.length() - (m.getEnd() - m.getStart());
            } else if (caretOffset > m.getStart()) {
                mappedCaret = sb.length() + Math.min(caretOffset - m.getStart(), rep.length());
            }
            sb.append(rep);
            cursor = m.getEnd();
        }
        sb.append(source, cursor, source.length());
        final String updated = sb.toString();
        final String msg = "Replaced " + matches.size() + " match" + (matches.size() == 1 ? "" : "es");
        return new EditPlan(
                new TextEdit(0, source.length(), updated),
                WtiParserContextHelper.clampToCodePointBoundary(updated, mappedCaret, true),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                msg);
    }

    public static EditPlan planPasteUrlOverSelection(String source, int selStart, int selEnd, String text) {
        if (selEnd <= selStart || text == null) {
            return null;
        }
        final String trimmed = text.trim();
        if (!isSingleUrl(trimmed)) {
            return null;
        }
        final String selected = source.substring(selStart, selEnd);
        if (selected.indexOf('\n') >= 0 || selected.indexOf('\r') >= 0) {
            return null;
        }
        final String linked = "[" + selected + "](" + trimmed + ")";
        return new EditPlan(
                new TextEdit(selStart, selEnd, linked),
                selStart + linked.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false,
                "Linked selection to " + trimmed);
    }

    public static boolean isSingleUrl(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (!(text.startsWith("http://") || text.startsWith("https://") || text.startsWith("mailto:"))) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean hasMoreClosingBraces(String text) {
        if (text == null) {
            return false;
        }
        int balance = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '{') {
                balance++;
            } else if (c == '}') {
                balance--;
                if (balance < 0) {
                    return true;
                }
            }
        }
        return false;
    }
}
