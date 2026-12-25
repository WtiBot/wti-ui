package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.GreenElement;
import de.mocra.cy.lang.syntax.GreenNode;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayList;
import java.util.List;

import static de.mocra.cy.lang.syntax.SyntaxKind.DOCUMENT;

/// Re-parses the affected sections and reuses the rest.
///
/// Why this gives the same tree as a full parse: at a boundary between two children of a
/// block (a section or blank line of the document or of an embed body) the parser carries
/// nothing but its {@link EntryState}, so what follows a boundary parses the same as long
/// as the text after it and the entry state are the same. The reparser restarts at the
/// boundary before the earliest affected section and stops as soon as it lands on a
/// boundary of the old tree past the edit with the same entry state; everything after that
/// is the old green tree, shared, not copied. {@code ReparseTest} and
/// {@code BodyReparseTest} check equality with a full parse on random edits.
///
/// It tries the smallest unit first: a section of the innermost embed body holding the
/// edit. It reparses forward within that body until it reaches an old boundary of the
/// same body (shifted by the edit) in the same entry state, or the body's end at the same
/// shifted place, and then splices the new sections into the body and rebuilds the green
/// path above it (the embed, the row and section holding it, and so on up to the
/// document), sharing every untouched child. When that doesn't line up it falls back to
/// the next enclosing body, and finally to the document's top-level sections, where the
/// old reparse always succeeds (it may run to the end of the document).
///
/// Lookahead. No scan reaches past a restart point to decide a token: inside a body a
/// {@code """} quote ends at the first unescaped brace whatever follows (r2 default 3), so a
/// closer typed later can't change an earlier body. Scans are bounded by a real blank line before the restart section: a label scan
/// ({@code [..]}, {@code (..)}) may cross single line breaks but not a blank line, a code
/// span or quote continues only onto a non-blank line, and a section ends by peeking at
/// the first character of the next line. A {@code """} quote does cross blank lines, but
/// then they are inside it and no boundary. The body's first section is
/// never a restart point: a label scan that starts before the embed (on the opener's line)
/// can read into it, so an edit there restarts at the enclosing level, where that scan's
/// owner is parsed again. The one scan that can leave a body, a label in the body's last
/// section reading past its closing brace, only looks forward, into text that is either
/// parsed again or unchanged.
///
/// Fallbacks: the edit touches the body's braces, label or arrow (it is not inside the
/// body); the edit is in the body's first section, or in a blank line right after it; the
/// body ends at another place (a brace typed or deleted, a {@code """} opened); the new text
/// runs past the old body's end; the body is at {@link WtiParser#MAX_EMBED_DEPTH} or any
/// opener was flattened by the depth limit, before or after the edit.
///
/// Formats are resolved again for every top-level section whose green node is new (so the
/// whole top-level section holding an edited embed), and alignment commands reach across
/// sections.
public final class Reparser {
    private Reparser() {
    }

    /** The finest unit a reparse may restart at. */
    public enum Level {
        /** A section of the document itself. */
        TOP_LEVEL,
        /** A section inside an embed body. */
        EMBED_BODY
    }

    public static Reparse reparse(ParseResult old, TextEdit edit) {
        return reparse(old, edit, Level.EMBED_BODY);
    }

    /// Like {@link #reparse(ParseResult, TextEdit)}, but never restarts finer than
    /// {@code finest}; {@link Level#TOP_LEVEL} gives the plain top-level reparse.
    public static Reparse reparse(ParseResult old, TextEdit edit, Level finest) {
        final String text = edit.applyTo(old.source());
        final int from = edit.start();
        int parsed = 0;
        if (finest == Level.EMBED_BODY && !hasFlattenedOpeners(old.parserDiagnostics())) {
            final List<Frame> frames = framesHolding(old.green(), from, edit.end());
            for (int f = frames.size() - 1; f > 0; f--) {
                if (frames.get(f).green.kind() != SyntaxKind.EMBED_BODY) {
                    continue;
                }
                final BodyAttempt attempt = new BodyAttempt(old, edit, text, frames, f);
                final Reparse done = attempt.run(from);
                parsed += attempt.parsed;
                if (done != null) {
                    done.charsParsed = parsed;
                    return done;
                }
            }
        }
        final Reparse done = reparseTopLevel(old, edit, text, from);
        done.charsParsed = parsed + done.reparsed.length();
        return done;
    }

    // At a boundary include the previous child. In a blank line include the
    // preceding section, since deleting whitespace can join two sections.
    private static int firstSection(GreenNode block, int[] starts, int from) {
        int first = 0;
        while (first < block.childCount() - 1 && starts[first + 1] < from) {
            first++;
        }
        while (first > 0 && block.child(first).kind() != SyntaxKind.SECTION) {
            first--;
        }
        return first;
    }

    private static Reparse reparseTopLevel(ParseResult old, TextEdit edit, String text, int from) {
        final GreenNode oldRoot = old.green();
        final int count = oldRoot.childCount();
        final int[] starts = new int[count + 1];
        for (int i = 0; i < count; i++) {
            starts[i + 1] = starts[i] + oldRoot.child(i).width();
        }

        final int first = firstSection(oldRoot, starts, from);
        final int editEndNew = edit.start() + edit.text().length();
        final int restart = starts[first];
        final int delta = edit.delta();

        final int firstChild = first;
        final int[] resumeAt = {-1};
        final WtiParser.TopLevel fresh = WtiParser.parseTopLevel(text, restart, pos -> {
            if (pos < editEndNew || pos == text.length()) {
                return false;
            }
            final int oldPos = pos - delta;
            if (oldPos < edit.end()) {
                return false;
            }
            final int j = java.util.Arrays.binarySearch(starts, firstChild, count, oldPos);
            if (j >= 0) {
                resumeAt[0] = j;
                return true;
            }
            return false;
        });

        final List<GreenElement> kids = new ArrayList<>();
        for (int i = 0; i < first; i++) {
            kids.add(oldRoot.child(i));
        }
        for (int i = 0; i < fresh.children.childCount(); i++) {
            kids.add(fresh.children.child(i));
        }
        final int suffixFrom = kids.size();
        final int resume = resumeAt[0] < 0 ? count : resumeAt[0];
        for (int i = resume; i < count; i++) {
            kids.add(oldRoot.child(i));
        }
        final GreenNode root = new GreenNode(DOCUMENT, kids.toArray(new GreenElement[0]));

        final List<Diagnostic> diagnostics = new ArrayList<>();
        final int oldSuffixStart = starts[resume];
        for (Diagnostic d : old.parserDiagnostics()) {
            if (d.span().start() < restart) {
                diagnostics.add(d);
            } else if (d.span().start() >= oldSuffixStart && resume < count) {
                diagnostics.add(new Diagnostic(d.code(),
                    new TextSpan(d.span().start() + delta, d.span().end() + delta)));
            }
        }
        diagnostics.addAll(fresh.diagnostics);
        final ParseResult result = new ParseResult(text, root, diagnostics, old.formats());
        return new Reparse(old, result, edit, new int[0], first, resume, suffixFrom,
            new TextSpan(restart, fresh.end), Level.TOP_LEVEL, 0);
    }

    private static boolean hasFlattenedOpeners(List<Diagnostic> diagnostics) {
        for (Diagnostic d : diagnostics) {
            if (d.code() == Diagnostic.Code.NESTING_TOO_DEEP) {
                return true;
            }
        }
        return false;
    }

    /** A node on the way down to the edit: its green node, absolute offset and index in its parent. */
    private static final class Frame {
        final GreenNode green;
        final int offset;
        final int index;

        Frame(GreenNode green, int offset, int index) {
            this.green = green;
            this.offset = offset;
            this.index = index;
        }
    }

    /// The nodes from the root down to the deepest node whose span holds the whole edit
    /// (an insertion at a boundary goes to the node before it).
    private static List<Frame> framesHolding(GreenNode root, int start, int end) {
        final List<Frame> out = new ArrayList<>();
        out.add(new Frame(root, 0, -1));
        GreenNode node = root;
        int offset = 0;
        while (true) {
            Frame next = null;
            int at = offset;
            for (int i = 0; i < node.childCount() && at <= start; i++) {
                final GreenElement c = node.child(i);
                final int w = c.width();
                if (c instanceof GreenNode && end <= at + w) {
                    next = new Frame((GreenNode) c, at, i);
                    break;
                }
                at += w;
            }
            if (next == null) {
                return out;
            }
            out.add(next);
            node = next.green;
            offset = next.offset;
        }
    }

    /// One try at reparsing inside the embed body {@code frames[f]}.
    private static final class BodyAttempt {
        private final ParseResult old;
        private final TextEdit edit;
        private final String text;
        private final List<Frame> frames;
        private final int f;
        /** Characters parsed by this attempt, whether it worked or not. */
        int parsed;

        BodyAttempt(ParseResult old, TextEdit edit, String text, List<Frame> frames, int f) {
            this.old = old;
            this.edit = edit;
            this.text = text;
            this.frames = frames;
            this.f = f;
        }

        /** The reparse, or null to fall back to the enclosing level. */
        Reparse run(int from) {
            final Frame bodyFrame = frames.get(f);
            final GreenNode body = bodyFrame.green;
            final int count = body.childCount();
            if (count == 0) {
                return null;
            }
            // The entry state of every boundary of this body, read from the old tree.
            final List<SyntaxKind> openers = new ArrayList<>();
            for (int i = 1; i < f; i++) {
                final GreenNode g = frames.get(i).green;
                if (g.kind() == SyntaxKind.EMBED) {
                    openers.add(g.child(0).kind());
                }
            }
            if (openers.size() >= WtiParser.MAX_EMBED_DEPTH) {
                return null;
            }
            final EntryState entry = new EntryState(openers.toArray(new SyntaxKind[0]), 0);

            final int[] starts = new int[count + 1];
            starts[0] = bodyFrame.offset;
            for (int i = 0; i < count; i++) {
                starts[i + 1] = starts[i] + body.child(i).width();
            }
            final int bodyEnd = starts[count];
            final int first = firstSection(body, starts, from);
            if (first == 0 || body.child(first).kind() != SyntaxKind.SECTION
                || !blankLineBefore(old.source(), starts[first])) {
                return null;
            }
            final int restart = starts[first];
            final int delta = edit.delta();
            final int editEndNew = edit.start() + edit.text().length();

            final WtiParser p = WtiParser.resume(text, restart, entry, SyntaxKind.EMBED_BODY);
            int resume = -1;
            boolean ok = false;
            while (true) {
                final boolean more = p.resumeStep();
                final int pos = p.position();
                if (pos < editEndNew) {
                    if (more) {
                        continue;
                    }
                    break; // the body ended before the edit did
                }
                final int oldPos = pos - delta;
                if (!more) {
                    ok = oldPos == bodyEnd; // the body ends at the same place
                    break;
                }
                if (oldPos > bodyEnd) {
                    break; // ran past the old body's end
                }
                final int j = java.util.Arrays.binarySearch(starts, first + 1, count, oldPos);
                if (j >= 0 && p.entryState().equals(entry)) {
                    resume = j;
                    ok = true;
                    break;
                }
            }
            parsed = p.position() - restart;
            if (!ok || hasFlattenedOpeners(p.diagnosticsSoFar())) {
                return null;
            }
            final int resumeIndex = resume < 0 ? count : resume;
            final int oldSuffixStart = starts[resumeIndex];

            final List<Diagnostic> diagnostics = new ArrayList<>();
            for (Diagnostic d : old.parserDiagnostics()) {
                final int s = d.span().start();
                final int e = d.span().end();
                if (s < restart) {
                    if (e <= restart) {
                        diagnostics.add(d);
                    } else if (e >= oldSuffixStart) {
                        // an enclosing embed that never closed: it now ends later or earlier
                        diagnostics.add(new Diagnostic(d.code(), new TextSpan(s, e + delta)));
                    } else {
                        return null; // nothing should end inside the reparsed sections
                    }
                } else if (s >= oldSuffixStart) {
                    diagnostics.add(new Diagnostic(d.code(), new TextSpan(s + delta, e + delta)));
                }
            }
            diagnostics.addAll(p.diagnosticsSoFar());

            final GreenNode fresh = p.finishResumed();
            final GreenElement[] kids = new GreenElement[first + fresh.childCount() + count - resumeIndex];
            int at = 0;
            for (int i = 0; i < first; i++) {
                kids[at++] = body.child(i);
            }
            for (int i = 0; i < fresh.childCount(); i++) {
                kids[at++] = fresh.child(i);
            }
            for (int i = resumeIndex; i < count; i++) {
                kids[at++] = body.child(i);
            }
            GreenNode node = new GreenNode(SyntaxKind.EMBED_BODY, kids);
            final int[] spine = new int[f];
            for (int level = f - 1; level >= 0; level--) {
                final GreenNode parent = frames.get(level).green;
                final int index = frames.get(level + 1).index;
                spine[level] = index;
                final GreenElement[] siblings = parent.children().toArray(new GreenElement[0]);
                siblings[index] = node;
                node = new GreenNode(parent.kind(), siblings);
            }
            final ParseResult result = new ParseResult(text, node, diagnostics, old.formats());
            return new Reparse(old, result, edit, spine, first, resumeIndex, first + fresh.childCount(),
                new TextSpan(restart, p.position()), Level.EMBED_BODY, openers.size());
        }
    }

    /// Whether the line just before {@code at} (a line start) is blank and itself starts a
    /// line, so that no scan from before it can reach {@code at}.
    private static boolean blankLineBefore(String s, int at) {
        int p = at;
        if (p == 0 || !WtiParser.isNewline(s.charAt(p - 1))) {
            return false;
        }
        p--;
        if (s.charAt(p) == '\n' && p > 0 && s.charAt(p - 1) == '\r') {
            p--;
        }
        while (p > 0 && (s.charAt(p - 1) == ' ' || s.charAt(p - 1) == '\t')) {
            p--;
        }
        return p > 0 && WtiParser.isNewline(s.charAt(p - 1));
    }

    /// The outcome of one edit: the new parse, and how nodes of the old tree map into it.
    public static final class Reparse {
        private final ParseResult old;
        private final ParseResult result;
        /** Child indices from the root down to the block whose children were replaced. */
        private final int[] spine;
        private final int oldPrefixEnd;
        private final int oldSuffixStart;
        private final TextEdit edit;
        private final int newSuffixStart;
        private final TextSpan reparsed;
        private final Level level;
        private final int depth;
        private int charsParsed;

        Reparse(ParseResult old, ParseResult result, TextEdit edit, int[] spine, int oldPrefixEnd, int oldSuffixStart,
                int newSuffixStart, TextSpan reparsed, Level level, int depth) {
            this.old = old;
            this.result = result;
            this.spine = spine;
            this.oldPrefixEnd = oldPrefixEnd;
            this.oldSuffixStart = oldSuffixStart;
            this.edit = edit;
            this.newSuffixStart = newSuffixStart;
            this.reparsed = reparsed;
            this.level = level;
            this.depth = depth;
        }

        public ParseResult result() {
            return result;
        }

        public TextEdit edit() {
            return edit;
        }

        /** The part of the NEW text that was parsed again; everything else was reused. */
        public TextSpan reparsed() {
            return reparsed;
        }

        /// Characters parsed for this edit: {@link #reparsed()} plus whatever attempts at a
        /// finer level parsed before falling back.
        public int charsParsed() {
            return charsParsed;
        }

        /** Where the reparse restarted: inside an embed body, or at the top level. */
        public Level level() {
            return level;
        }

        /** How many embed bodies the restart point is inside (0 at the top level). */
        public int depth() {
            return depth;
        }

        /// The node in the new tree that is the same as {@code oldNode}, or null when that
        /// can't be shown. Null means "let go of the anchor": it never guesses.
        ///
        /// - {@code oldNode} must belong to the tree this edit was applied to; a node from
        ///   any other parse gives null.
        /// - Outside the re-parsed sections, the node is the same green object, moved by the
        ///   edit, and is found by its path.
        /// - Inside them, a node the edit didn't touch is kept when the new tree has a node
        ///   of the same kind with the same text exactly where the edit moved it.
        /// - A node that contains the edit (typing inside an open embed's body) is kept when
        ///   the new tree has a node of the same kind starting where it started and ending
        ///   where the edit moved its end, and for an embed the same bracket and label.
        /// - Anything else (the edit overlaps the node's edge, replaces it, or swaps it with a
        ///   twin) gives null.
        public SyntaxNode track(SyntaxNode oldNode) {
            if (!belongsTo(oldNode, old)) {
                return null;
            }
            final List<Integer> path = path(oldNode);
            for (int i = 0; i < spine.length; i++) {
                if (i == path.size() || path.get(i) != spine[i]) {
                    return follow(result.root(), path); // off the rebuilt path, or on it
                }
            }
            if (path.size() == spine.length) {
                return follow(result.root(), path);
            }
            final int index = path.get(spine.length);
            if (index < oldPrefixEnd) {
                return follow(result.root(), path);
            }
            if (index >= oldSuffixStart) {
                path.set(spine.length, index - oldSuffixStart + newSuffixStart);
                return follow(result.root(), path);
            }
            return matchInRegion(oldNode);
        }

        private SyntaxNode matchInRegion(SyntaxNode oldNode) {
            final int start = oldNode.offset();
            final int end = oldNode.endOffset();
            final int delta = edit.delta();
            if (end <= edit.start() || start >= edit.end()) {
                // untouched: same kind and text exactly where the edit moved it
                final int at = start >= edit.end() ? start + delta : start;
                if (end == start) {
                    return null;
                }
                final SyntaxNode candidate = nodeAt(at, at + (end - start), oldNode.kind());
                return candidate != null && candidate.text().equals(oldNode.text()) ? candidate : null;
            }
            if (start < edit.start() && edit.end() < end) {
                // the edit is strictly inside: same kind, same start, end moved by the edit
                final SyntaxNode candidate = nodeAt(start, end + delta, oldNode.kind());
                if (candidate == null) {
                    return null;
                }
                if (oldNode.kind() == SyntaxKind.EMBED && !embedKey(oldNode).equals(embedKey(candidate))) {
                    return null;
                }
                return candidate;
            }
            return null;
        }

        /** The node of {@code kind} spanning exactly {@code [start, end)} in the new tree, or null. */
        private SyntaxNode nodeAt(int start, int end, SyntaxKind kind) {
            if (start < 0 || end > result.source().length()) {
                return null;
            }
            for (SyntaxNode n : result.root().ancestorsAtOrEnd(start)) {
                for (SyntaxNode c : n.childNodes()) {
                    if (c.offset() == start && c.endOffset() == end && c.kind() == kind) {
                        return c;
                    }
                }
            }
            return null;
        }

        private static boolean belongsTo(SyntaxNode node, ParseResult tree) {
            SyntaxNode root = node;
            while (root.parent() != null) {
                root = root.parent();
            }
            return root.green() == tree.green();
        }

        private static String embedKey(SyntaxNode embed) {
            final SyntaxNode label = embed.firstChildNode(SyntaxKind.LABEL);
            return (embed.firstChildToken(SyntaxKind.LPAREN) != null ? "(" : "[") + (label == null ? "" : label.text());
        }

        private static SyntaxNode follow(SyntaxNode root, List<Integer> path) {
            SyntaxElement e = root;
            for (int i : path) {
                e = ((SyntaxNode) e).child(i);
            }
            return (SyntaxNode) e;
        }

        private static List<Integer> path(SyntaxNode n) {
            final List<Integer> out = new ArrayList<>();
            for (SyntaxElement e = n; e.parent() != null; e = e.parent()) {
                out.add(0, e.indexInParent());
            }
            return out;
        }
    }
}
