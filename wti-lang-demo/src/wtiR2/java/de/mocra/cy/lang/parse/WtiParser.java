package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.GreenBuilder;
import de.mocra.cy.lang.syntax.GreenNode;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayList;
import java.util.List;

import static de.mocra.cy.lang.syntax.SyntaxKind.*;

/// Hand-written, lossless, error-tolerant parser for wti-lang.
///
/// It reads characters directly (there is no separate lexer pass) because what a
/// character means depends on where it is: a {@code -} can open a format, be part of an
/// arrow, or be plain text. Every character ends up in exactly one token, so the tree
/// prints back to the input unchanged, and no input is ever rejected: problems become
/// {@link Diagnostic}s and, where bytes don't fit anywhere, {@link SyntaxKind#ERROR} nodes.
///
/// See {@code lang/SYNTAX.md} for the rules this implements.
public final class WtiParser {

    public static ParseResult parse(String source) {
        final WtiParser p = new WtiParser(source);
        final GreenNode root = p.parseDocument();
        return new ParseResult(source, root, p.diagnostics);
    }

    /// Top-level children (sections, blank lines) parsed from {@code from}, which must be
    /// the start of a top-level child, until the end of input or until {@code stop} accepts
    /// the offset reached after a child. Used by {@link Reparser}: at a top-level boundary
    /// the parser carries no state, so what follows parses the same wherever it started.
    static TopLevel parseTopLevel(String source, int from, java.util.function.IntPredicate stop) {
        final WtiParser p = resume(source, from, EntryState.TOP_LEVEL, DOCUMENT);
        while (p.pos < p.n && !stop.test(p.pos)) {
            p.blockStep();
        }
        return new TopLevel(p.finishResumed(), p.pos, p.diagnostics);
    }

    /// A parser standing at a block boundary at {@code from} (the start of a blank line or
    /// section inside the document or an embed body) in {@code state}, collecting the
    /// children it parses into a {@code container} node. Drive it with {@link #resumeStep}.
    static WtiParser resume(String source, int from, EntryState state, SyntaxKind container) {
        final WtiParser p = new WtiParser(source);
        p.pos = from;
        p.embedDepth = state.depth();
        for (int i = 0; i < state.depth(); i++) {
            p.openers[i] = state.embed(i);
        }
        p.flatBraces = state.flatBraces();
        p.b.startNode(container);
        return p;
    }

    /// Parses one blank line or section of the resumed block. Returns false when the block
    /// ends here (the end of input, or the brace that closes the body).
    boolean resumeStep() {
        return pos < n && blockStep();
    }

    int position() {
        return pos;
    }

    /** The parser's state here; meaningful between {@link #resumeStep} calls. */
    EntryState entryState() {
        return new EntryState(java.util.Arrays.copyOf(openers, embedDepth), flatBraces);
    }

    List<Diagnostic> diagnosticsSoFar() {
        return diagnostics;
    }

    GreenNode finishResumed() {
        b.finishNode();
        return b.finish();
    }

    static final class TopLevel {
        final GreenNode children;
        final int end;
        final List<Diagnostic> diagnostics;

        TopLevel(GreenNode children, int end, List<Diagnostic> diagnostics) {
            this.children = children;
            this.end = end;
            this.diagnostics = diagnostics;
        }
    }

    private final String s;
    private final int n;
    private int pos;
    private final GreenBuilder b = new GreenBuilder();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    /// Embeds nest at most this deep. Deeper openers are kept as error nodes (and their
    /// closing braces too) so that the recursive parser can't overflow its stack.
    public static final int MAX_EMBED_DEPTH = 100;

    /** How many embed bodies we are inside; a {@code &#125;} closes the innermost. */
    private int embedDepth;
    /** Opening token of each embed we are inside, outermost first; see {@link EntryState}. */
    private final SyntaxKind[] openers = new SyntaxKind[MAX_EMBED_DEPTH];
    /** Openers past {@link #MAX_EMBED_DEPTH} still waiting for their closing brace. */
    private int flatBraces;
    /** Whether a TEXT node is open in the current row. */
    private boolean textOpen;
    /** Offset where the current row's content starts (after indentation and bullet). */
    private int rowContentStart;

    private WtiParser(String source) {
        this.s = source;
        this.n = source.length();
    }

    // ------------------------------------------------------------------ structure

    private GreenNode parseDocument() {
        b.startNode(DOCUMENT);
        parseBlock();
        // parseBlock only stops early inside an embed body.
        b.finishNode();
        return b.finish();
    }

    /// Blank lines and sections, until the end of input or (inside an embed body) a
    /// {@code &#125;} that closes the body. Always called at the start of a line or
    /// right after an embed's opening brace.
    private void parseBlock() {
        while (pos < n && blockStep()) {
            // one blank line or one section per step
        }
    }

    /// Parses one blank line or one section. Returns false when the block ends here.
    private boolean blockStep() {
        final int q = skipSpaces(pos);
        if (q == n) {
            token(WS, q);
            return false;
        }
        final char c = s.charAt(q);
        if (isNewline(c)) {
            if (q > pos) {
                token(WS, q);
            }
            newline();
            return true;
        }
        if (closesBody(c)) {
            return false; // the embed takes the indentation and the brace
        }
        parseSection();
        // inside an embed, a row that ended at the brace ends the body
        return !(pos < n && closesBody(s.charAt(pos)));
    }

    /// Consecutive non-blank lines.
    private void parseSection() {
        b.startNode(SECTION);
        boolean first = true;
        while (true) {
            final int rowStart = pos;
            parseRow(first);
            if (first && isCommandOnly(rowStart, pos)) {
                // A section that opens with a command line takes the paragraph after the
                // blank lines below it, as the old parser did ("/center/" then a blank line).
                absorbBlankLines();
            }
            first = false;
            if (pos >= n || closesBody(s.charAt(pos))) {
                break;
            }
            final int q = skipSpaces(pos);
            if (q == n || isNewline(s.charAt(q)) || closesBody(s.charAt(q))) {
                break;
            }
        }
        b.finishNode();
    }

    /** True when the text from {@code from} to {@code to} is one command and whitespace. */
    private boolean isCommandOnly(int from, int to) {
        int i = skipSpaces(from);
        if (i >= to || s.charAt(i) != '/' || !isCommandStart(i)) {
            return false;
        }
        // The command runs to its closing slash or the line's end; after it only whitespace.
        int j = i + 1;
        while (j < to && !isNewline(s.charAt(j)) && s.charAt(j) != '/') {
            j++;
        }
        if (j < to && s.charAt(j) == '/') {
            j++;
        }
        while (j < to && (s.charAt(j) == ' ' || s.charAt(j) == '\t' || isNewline(s.charAt(j)))) {
            j++;
        }
        return j == to;
    }

    /// Takes the blank lines after a command line into the section, when content follows them.
    private void absorbBlankLines() {
        int q = pos;
        boolean sawBlank = false;
        while (q < n) {
            final int w = skipSpaces(q);
            if (w < n && isNewline(s.charAt(w))) {
                q = afterNewline(w);
                sawBlank = true;
            } else {
                break;
            }
        }
        final int next = skipSpaces(q);
        if (!sawBlank || next >= n || closesBody(s.charAt(next))) {
            return;
        }
        while (pos < q) {
            final int w = skipSpaces(pos);
            if (w > pos) {
                token(WS, w);
            }
            newline();
        }
    }

    /// One source line, plus the lines of any embed bodies, code or quotes that start on it.
    private void parseRow(boolean firstInSection) {
        b.startNode(ROW);
        final boolean lineStart = pos == 0 || isNewline(s.charAt(pos - 1));
        final int indentEnd = skipSpaces(pos);
        final boolean indented = indentEnd > pos;
        if (indented) {
            token(WS, indentEnd);
        }
        final int info = lineStart ? fenceOpener(pos) : -1;
        if (info >= 0) {
            parseCodeBlock(info);
            if (pos < n && isNewline(s.charAt(pos))) {
                newline();
            }
            b.finishNode();
            return;
        }
        if (indented && pos < n && (s.charAt(pos) == '*' || s.charAt(pos) == '#')) {
            final char mark = s.charAt(pos);
            int e = pos;
            while (e < n && s.charAt(e) == mark) {
                e++;
            }
            final int w = skipSpaces(e);
            if (w > e) {
                b.startNode(BULLET);
                token(BULLET_MARK, e);
                token(WS, w);
                b.finishNode();
            }
        }
        rowContentStart = pos;
        if (!firstInSection && s.startsWith("...", pos)) {
            final int after = skipSpaces(pos + 3);
            if (after == n || isNewline(s.charAt(after))) {
                b.startNode(FOLD);
                token(ELLIPSIS, pos + 3);
                b.finishNode();
                if (after > pos) {
                    token(WS, after);
                }
            }
        }
        parseInlines();
        closeText();
        if (pos < n && isNewline(s.charAt(pos))) {
            newline();
        }
        b.finishNode();
    }

    // ------------------------------------------------------------------ inline content

    private void parseInlines() {
        while (pos < n) {
            final char c = s.charAt(pos);
            if (isNewline(c)) {
                return;
            }
            switch (c) {
                case ' ':
                case '\t':
                    textToken(WS, skipSpaces(pos));
                    continue;
                case '}':
                    if (closesBody(c)) {
                        return;
                    }
                    closeText();
                    b.startNode(ERROR);
                    final int at = pos;
                    token(RBRACE, pos + 1);
                    b.finishNode();
                    if (flatBraces > 0) {
                        flatBraces--; // closes an opener that was too deep; already reported
                    } else {
                        diagnostics.add(new Diagnostic(Diagnostic.Code.STRAY_CLOSE_BRACE, new TextSpan(at, at + 1)));
                    }
                    continue;
                case '`':
                    closeText();
                    parseCode();
                    continue;
                case '"':
                    if (s.startsWith("\"\"\"", pos)) {
                        closeText();
                        parseTripleQuote();
                    } else if (s.startsWith("\"\"", pos)) {
                        textToken(PUNCT, pos + 2); // "" is plain text, as before
                    } else {
                        closeText();
                        parseQuote();
                    }
                    continue;
                case '@':
                    if (pos + 1 < n && isIdentStart(s.charAt(pos + 1))) {
                        closeText();
                        parseReference();
                    } else {
                        textToken(PUNCT, pos + 1);
                    }
                    continue;
                case '/':
                    if (isCommandStart(pos)) {
                        closeText();
                        parseCommand();
                    } else {
                        textToken(PUNCT, pos + 1);
                    }
                    continue;
                case '[':
                    if (!tryBracket()) {
                        textToken(PUNCT, pos + 1);
                    }
                    continue;
                case '(':
                    if (!tryParenEmbed()) {
                        textToken(PUNCT, pos + 1);
                    }
                    continue;
                case '\\':
                    if (pos + 1 < n && isEscapable(s.charAt(pos + 1))) {
                        textToken(ESCAPE, pos + 2);
                    } else {
                        textToken(PUNCT, pos + 1);
                    }
                    continue;
                default:
                    break;
            }
            if (isFormatChar(c)) {
                int e = pos;
                while (e < n && isFormatChar(s.charAt(e))) {
                    e++;
                }
                textToken(FORMAT_RUN, e);
                continue;
            }
            final int url = urlEnd(pos);
            if (url > 0) {
                closeText();
                b.startNode(LINK);
                token(URL, url);
                b.finishNode();
                continue;
            }
            if (isSpecial(c)) {
                textToken(PUNCT, pos + 1);
                continue;
            }
            int e = pos;
            while (e < n && !isSpecial(s.charAt(e)) && !isSpaceOrNewline(s.charAt(e)) && !isFormatChar(s.charAt(e))) {
                e++;
            }
            textToken(WORD, e);
        }
    }

    /// When {@code at} starts a fence opener (exactly two backticks, an optional language
    /// name, optional trailing whitespace, then the line's end), the end of the language
    /// name (just after the backticks when there is none); otherwise -1. Grammar r2: a
    /// third backtick is never two plus one (xapi owns triple backticks).
    private int fenceOpener(int at) {
        if (!isFence(at)) {
            return -1;
        }
        int e = at + 2;
        while (e < n && !isSpaceOrNewline(s.charAt(e)) && s.charAt(e) != '`') {
            e++;
        }
        final int after = skipSpaces(e);
        return after == n || isNewline(s.charAt(after)) ? e : -1;
    }

    /** Exactly two backticks at {@code at}. */
    private boolean isFence(int at) {
        return s.startsWith("``", at) && (at + 2 >= n || s.charAt(at + 2) != '`');
    }

    /// A row holding only two backticks (indentation and trailing whitespace aside), from
    /// {@code at} at the start of a line.
    private boolean isFenceCloser(int at) {
        final int k = skipSpaces(at);
        if (!isFence(k)) {
            return false;
        }
        final int after = skipSpaces(k + 2);
        return after == n || isNewline(s.charAt(after));
    }

    /// A two-backtick code block (grammar r2), opened by the fence at {@code pos} whose
    /// language name ends at {@code info}. Its rows are opaque: no escapes, no formats, and
    /// a brace is code, so a body's brace inside it never closes the body (aIDE's default 3).
    /// It owns its closing row, trailing whitespace included; the row's line break stays
    /// with the row. An unclosed block runs to the end of the document.
    private void parseCodeBlock(int info) {
        final int start = pos;
        b.startNode(CODE_BLOCK);
        token(FENCE, pos + 2);
        if (info > pos) {
            token(FENCE_INFO, info);
        }
        final int ws = skipSpaces(pos);
        if (ws > pos) {
            token(WS, ws);
        }
        boolean closed = false;
        while (pos < n && isNewline(s.charAt(pos))) {
            newline();
            if (isFenceCloser(pos)) {
                final int k = skipSpaces(pos);
                if (k > pos) {
                    token(WS, k);
                }
                token(FENCE, k + 2);
                final int after = skipSpaces(pos);
                if (after > pos) {
                    token(WS, after);
                }
                closed = true;
                break;
            }
            int e = pos;
            while (e < n && !isNewline(s.charAt(e))) {
                e++;
            }
            if (e > pos) {
                token(CODE_TEXT, e);
            }
        }
        b.finishNode();
        if (!closed) {
            diagnostics.add(new Diagnostic(Diagnostic.Code.CODE_NOT_CLOSED, new TextSpan(start, pos)));
        }
    }

    /// {@code `code`}. Continues across single line breaks; a blank line or the end of
    /// input ends an unclosed span. {@code \`} and {@code \\} are escapes inside code.
    private void parseCode() {
        parseSpan(CODE, BACKTICK, '`', CODE_TEXT, false, Diagnostic.Code.CODE_NOT_CLOSED);
    }

    /// {@code "quote"}. Continues onto the next line when that line (after indentation)
    /// starts with something other than a quote mark; otherwise an unclosed quote ends
    /// at its line's end. {@code \"} and {@code \\} are escapes inside a quote.
    private void parseQuote() {
        parseSpan(QUOTE, QUOTE_MARK, '"', QUOTE_TEXT, true, Diagnostic.Code.QUOTE_NOT_CLOSED);
    }

    /// Code spans and quotes. Inside an embed body, an unclosed span never takes the
    /// body's closing brace: it doesn't continue past a line that holds an unescaped
    /// {@code &#125;} or onto a line that starts with one, and it stops before the last
    /// unescaped {@code &#125;} on its last line. A span closed on its line may hold braces.
    private void parseSpan(SyntaxKind node, SyntaxKind markKind, char mark, SyntaxKind textKind,
                           boolean quote, Diagnostic.Code unclosed) {
        final int start = pos;
        b.startNode(node);
        token(markKind, pos + 1);
        boolean closed = false;
        while (true) {
            int e = pos;
            while (e < n) {
                final char c = s.charAt(e);
                if (c == '\\' && e + 1 < n && (s.charAt(e + 1) == mark || s.charAt(e + 1) == '\\')) {
                    e += 2;
                } else if (c == mark || isNewline(c)) {
                    break;
                } else {
                    e++;
                }
            }
            if (e < n && s.charAt(e) == mark) {
                if (e > pos) {
                    token(textKind, e);
                }
                token(markKind, pos + 1);
                closed = true;
                break;
            }
            final boolean continues = e < n && continuesOnNextLine(e, quote)
                && !(embedDepth > 0 && (s.charAt(skipSpaces(afterNewline(e))) == '}' || lastBodyBrace(pos, e) >= 0));
            if (!continues && embedDepth > 0) {
                final int brace = lastBodyBrace(pos, e);
                if (brace >= 0) {
                    e = brace;
                }
            }
            if (e > pos) {
                token(textKind, e);
            }
            if (!continues) {
                break;
            }
            newline();
        }
        b.finishNode();
        if (!closed) {
            diagnostics.add(new Diagnostic(unclosed, new TextSpan(start, pos)));
        }
    }

    private int lastBodyBrace(int from, int to) {
        int found = -1;
        for (int i = from; i < to; i++) {
            final char c = s.charAt(i);
            if (c == '}') {
                found = i;
            }
        }
        return found;
    }

    /// {@code """quote"""}, which may hold anything, blank lines included.
    ///
    /// Inside an embed body a long citation never owns a structural brace (r2 default 3,
    /// aIDE's review of wti #3): it ends before the first unescaped {@code &#125;}, unclosed
    /// and diagnosed, and that brace closes the body. A literal brace is written
    /// {@code \&#125;}. Escape parity counts first: in a run of backslashes before a brace,
    /// each pair is one literal backslash, so {@code \\&#125;} is a backslash and then the
    /// closer. Those escapes are {@link SyntaxKind#ESCAPE} tokens; any other backslash in a
    /// long citation is plain text. The decision looks only at text before the brace, so a
    /// closer typed later can't take the brace back.
    private void parseTripleQuote() {
        final int start = pos;
        b.startNode(QUOTE);
        token(QUOTE_MARK, pos + 3);
        final boolean inBody = embedDepth > 0;
        boolean closed = false;
        while (pos < n) {
            if (s.startsWith("\"\"\"", pos)) {
                token(QUOTE_MARK, pos + 3);
                closed = true;
                break;
            }
            if (isNewline(s.charAt(pos))) {
                newline();
                continue;
            }
            // Plain quote text up to a line break, a closer or (in a body) a brace or the
            // backslash run in front of one.
            int e = pos;
            while (e < n && !isNewline(s.charAt(e)) && !s.startsWith("\"\"\"", e)) {
                final char c = s.charAt(e);
                if (inBody && c == '}') {
                    break;
                }
                if (inBody && c == '\\') {
                    final int run = backslashRunEnd(e);
                    if (run < n && s.charAt(run) == '}') {
                        break;
                    }
                    e = run;
                    continue;
                }
                e++;
            }
            if (e > pos) {
                token(QUOTE_TEXT, e);
            }
            if (pos < n && inBody && (s.charAt(pos) == '\\' || s.charAt(pos) == '}')) {
                final int brace = backslashRunEnd(pos);
                while (pos + 1 < brace) {
                    token(ESCAPE, pos + 2); // two backslashes: one literal backslash
                }
                if (pos == brace) {
                    break; // an unescaped brace closes the body; this quote stays unclosed
                }
                token(ESCAPE, pos + 2); // backslash and brace: a literal brace
            }
        }
        b.finishNode();
        if (!closed) {
            diagnostics.add(new Diagnostic(Diagnostic.Code.QUOTE_NOT_CLOSED, new TextSpan(start, pos)));
        }
    }

    /// End of the run of backslashes starting at {@code at} ({@code at} itself if none).
    private int backslashRunEnd(int at) {
        int e = at;
        while (e < n && s.charAt(e) == '\\') {
            e++;
        }
        return e;
    }

    /// {@code @name}, or {@code @name: [link] "quote"} with the link and quote optional.
    private void parseReference() {
        b.startNode(REFERENCE);
        token(AT, pos + 1);
        int e = pos + 1;
        while (e < n && isIdentPart(s.charAt(e))) {
            e++;
        }
        while (e > pos + 1 && s.charAt(e - 1) == '.') {
            e--; // a sentence's full stop is not part of the name
        }
        token(IDENT, e);
        final int colon = skipSpaces(pos);
        if (colon < n && s.charAt(colon) == ':') {
            if (colon > pos) {
                token(WS, colon);
            }
            token(COLON, colon + 1);
            final int after = skipSpaces(pos);
            if (after > pos) {
                token(WS, after);
            }
            if (pos < n && s.charAt(pos) == '[') {
                final int close = scanLabel(pos + 1, ']', '[');
                if (close > 0 && arrowAt(close + 1) == null) {
                    parseLink(close);
                    final int ws = skipSpaces(pos);
                    if (ws < n && s.charAt(ws) == '"' && ws > pos) {
                        token(WS, ws);
                    }
                }
            }
            if (pos < n && s.charAt(pos) == '"') {
                if (s.startsWith("\"\"\"", pos)) {
                    parseTripleQuote();
                } else if (!s.startsWith("\"\"", pos)) {
                    parseQuote();
                }
            }
        }
        b.finishNode();
    }

    /// {@code /name arg arg/}. Ends at a closing slash, the end of the line, or (inside
    /// an embed body) the brace that closes the body.
    private void parseCommand() {
        b.startNode(COMMAND);
        token(SLASH, pos + 1);
        int e = pos;
        while (e < n && isIdentPart(s.charAt(e))) {
            e++;
        }
        token(COMMAND_NAME, e);
        while (pos < n) {
            final char c = s.charAt(pos);
            if (isNewline(c) || (c == '}' && embedDepth > 0)) {
                break;
            }
            if (c == ' ' || c == '\t') {
                token(WS, skipSpaces(pos));
            } else if (c == '/') {
                token(SLASH, pos + 1);
                break;
            } else {
                int a = pos;
                while (a < n) {
                    final char x = s.charAt(a);
                    if (isSpaceOrNewline(x) || x == '/' || (x == '}' && embedDepth > 0)) {
                        break;
                    }
                    a++;
                }
                token(ARG, a);
            }
        }
        b.finishNode();
    }

    /// {@code [text]}, {@code [text](target)} or {@code [label]->{ body }}.
    private boolean tryBracket() {
        final int close = scanLabel(pos + 1, ']', '[');
        if (close < 0) {
            return false;
        }
        closeText();
        final int[] arrow = arrowAt(close + 1);
        if (arrow != null) {
            parseEmbed(close, arrow, LBRACKET, RBRACKET);
        } else {
            parseLink(close);
        }
        return true;
    }

    /// {@code (label)->{ body }}. A parenthesis without an arrow and brace is plain text.
    private boolean tryParenEmbed() {
        final int close = scanLabel(pos + 1, ')', '(');
        if (close < 0) {
            return false;
        }
        final int[] arrow = arrowAt(close + 1);
        if (arrow == null) {
            return false;
        }
        closeText();
        parseEmbed(close, arrow, LPAREN, RPAREN);
        return true;
    }

    private void parseLink(int close) {
        b.startNode(LINK);
        token(LBRACKET, pos + 1);
        label(close);
        token(RBRACKET, close + 1);
        if (pos < n && s.charAt(pos) == '(') {
            final int targetClose = scanLabel(pos + 1, ')', '(');
            if (targetClose > 0) {
                b.startNode(LINK_TARGET);
                token(LPAREN, pos + 1);
                label(targetClose);
                token(RPAREN, targetClose + 1);
                b.finishNode();
            }
        }
        b.finishNode();
    }

    private void parseEmbed(int close, int[] arrow, SyntaxKind open, SyntaxKind shut) {
        final int start = pos;
        if (embedDepth >= MAX_EMBED_DEPTH) {
            b.startNode(ERROR);
            token(open, pos + 1);
            label(close);
            token(shut, close + 1);
            if (arrow[0] > pos) {
                token(WS, arrow[0]);
            }
            token(ARROW, arrow[0] + 2);
            if (arrow[1] > pos) {
                token(WS, arrow[1]);
            }
            token(LBRACE, arrow[1] + 1);
            b.finishNode();
            flatBraces++;
            diagnostics.add(new Diagnostic(Diagnostic.Code.NESTING_TOO_DEEP, new TextSpan(start, pos)));
            return;
        }
        b.startNode(EMBED);
        token(open, pos + 1);
        label(close);
        token(shut, close + 1);
        if (arrow[0] > pos) {
            token(WS, arrow[0]);
        }
        token(ARROW, arrow[0] + 2);
        if (arrow[1] > pos) {
            token(WS, arrow[1]);
        }
        token(LBRACE, arrow[1] + 1);
        b.startNode(EMBED_BODY);
        openers[embedDepth] = open;
        embedDepth++;
        final int savedRowStart = rowContentStart;
        parseBlock();
        rowContentStart = savedRowStart;
        embedDepth--;
        openers[embedDepth] = null;
        b.finishNode();
        final int q = skipSpaces(pos);
        if (q < n && s.charAt(q) == '}') {
            if (q > pos) {
                token(WS, q);
            }
            token(RBRACE, q + 1);
        } else {
            diagnostics.add(new Diagnostic(Diagnostic.Code.EMBED_NOT_CLOSED, new TextSpan(start, pos)));
        }
        b.finishNode();
    }

    /// Emits a LABEL node for the text between {@code pos} and {@code close}.
    private void label(int close) {
        b.startNode(LABEL);
        while (pos < close) {
            final char c = s.charAt(pos);
            if (c == '\\' && pos + 1 < close && isEscapable(s.charAt(pos + 1))) {
                token(ESCAPE, pos + 2);
            } else if (isNewline(c)) {
                newline();
            } else {
                int e = pos;
                while (e < close) {
                    final char x = s.charAt(e);
                    if (isNewline(x) || (x == '\\' && e + 1 < close && isEscapable(s.charAt(e + 1)))) {
                        break;
                    }
                    e++;
                }
                token(LABEL_TEXT, e);
            }
        }
        b.finishNode();
    }

    // ------------------------------------------------------------------ scanning helpers

    /// Index of the unescaped {@code close} that ends a label starting at {@code from},
    /// or -1 when there is none: an unescaped {@code open}, a blank line, a continuation
    /// line that starts with a bracket, or the end of input. Empty labels don't count.
    /// Inside an embed body an unescaped {@code &#125;} also ends the scan, so a label or
    /// link target never owns the body's brace (r2 defaults 2 and 3: the first unescaped
    /// brace closes the body; write {@code \&#125;} for a literal one).
    private int scanLabel(int from, char close, char open) {
        int i = from;
        if (i >= n || s.charAt(i) == close) {
            return -1;
        }
        while (i < n) {
            final char c = s.charAt(i);
            if (c == '\\' && i + 1 < n && isEscapable(s.charAt(i + 1))) {
                i += 2;
            } else if (c == close) {
                return i;
            } else if (c == open || (c == '}' && embedDepth > 0)) {
                return -1;
            } else if (isNewline(c)) {
                final int next = skipSpaces(afterNewline(i));
                if (next >= n) {
                    return -1;
                }
                final char x = s.charAt(next);
                if (isNewline(x) || x == open || x == close) {
                    return -1;
                }
                i = next;
            } else {
                i++;
            }
        }
        return -1;
    }

    /// When {@code from} starts {@code [ws] arrow [ws] &#123;}, returns
    /// {arrowStart, braceIndex}; otherwise null.
    private int[] arrowAt(int from) {
        final int a = skipSpaces(from);
        if (a + 1 >= n) {
            return null;
        }
        final char x = s.charAt(a);
        final char y = s.charAt(a + 1);
        final boolean arrow = (x == '-' && y == '>') || (x == '<' && y == '-')
            || (x == '+' && y == '>') || (x == '<' && y == '+');
        if (!arrow) {
            return null;
        }
        final int brace = skipSpaces(a + 2);
        if (brace < n && s.charAt(brace) == '{') {
            return new int[]{a, brace};
        }
        return null;
    }

    /// Whether the text after the line break at {@code nl} continues a code span or quote:
    /// the next line, after its indentation, must not be empty, nor a fence row (nor start
    /// with a quote mark, for quotes).
    private boolean continuesOnNextLine(int nl, boolean quote) {
        final int next = skipSpaces(afterNewline(nl));
        if (next >= n) {
            return false;
        }
        final char c = s.charAt(next);
        // A fence row is decided by that row alone, so no span continues onto it.
        return !isNewline(c) && !(quote && c == '"') && fenceOpener(next) < 0;
    }

    /// End of an external link starting at {@code at} ({@code scheme://...}), or -1.
    private int urlEnd(int at) {
        if (at > 0 && Character.isLetterOrDigit(s.charAt(at - 1))) {
            return -1;
        }
        int i = at;
        while (i < n && s.charAt(i) >= 'a' && s.charAt(i) <= 'z') {
            i++;
        }
        if (i == at || !s.startsWith("://", i)) {
            return -1;
        }
        i += 3;
        final int body = i;
        int open = 0;
        while (i < n && !isSpaceOrNewline(s.charAt(i)) && s.charAt(i) != '}') {
            if (s.charAt(i) == '(') {
                open++;
            } else if (s.charAt(i) == ')') {
                if (open == 0) {
                    break; // "(see https://x.com)": the parenthesis is the sentence's
                }
                open--;
            }
            i++;
        }
        // A sentence's punctuation after an address is not part of it.
        while (i > body && ".,;:!?".indexOf(s.charAt(i - 1)) >= 0) {
            i--;
        }
        return i > body ? i : -1;
    }

    private boolean isCommandStart(int at) {
        if (at + 1 >= n || !isIdentStart(s.charAt(at + 1))) {
            return false;
        }
        if (at == 0 || at == rowContentStart) {
            return true;
        }
        final char prev = s.charAt(at - 1);
        // "++/center/Title": a command may follow format marks that open a row or word
        int k = at;
        while (k > 0 && isFormatChar(s.charAt(k - 1))) {
            k--;
        }
        if (k < at && (k == 0 || k == rowContentStart || isSpaceOrNewline(s.charAt(k - 1)) || s.charAt(k - 1) == '{')) {
            return true;
        }
        return prev == ' ' || prev == '\t' || prev == '{';
    }

    /** A brace that ends the current embed body (not one closing a too-deep opener). */
    private boolean closesBody(char c) {
        return c == '}' && embedDepth > 0 && flatBraces == 0;
    }

    private int skipSpaces(int i) {
        while (i < n && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private int afterNewline(int i) {
        return s.charAt(i) == '\r' && i + 1 < n && s.charAt(i + 1) == '\n' ? i + 2 : i + 1;
    }

    static boolean isNewline(char c) {
        return c == '\n' || c == '\r';
    }

    static boolean isSpaceOrNewline(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /** {@code * _ + - ~ =}. */
    public static boolean isFormatChar(char c) {
        return c == '*' || c == '_' || c == '+' || c == '-' || c == '~' || c == '=';
    }

    /** Characters that end a word because they may start or end a structure. */
    static boolean isSpecial(char c) {
        switch (c) {
            case '`':
            case '"':
            case '@':
            case '/':
            case '[':
            case ']':
            case '(':
            case ')':
            case '{':
            case '}':
            case '\\':
                return true;
            default:
                return false;
        }
    }

    static boolean isEscapable(char c) {
        return c < 128 && c > ' ' && !Character.isLetterOrDigit(c);
    }

    static boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '\\';
    }

    static boolean isIdentPart(char c) {
        return isIdentStart(c) || c == '.';
    }

    // ------------------------------------------------------------------ emitting

    private void token(SyntaxKind kind, int end) {
        b.token(kind, s.substring(pos, end));
        pos = end;
    }

    private void newline() {
        token(NEWLINE, afterNewline(pos));
    }

    private void textToken(SyntaxKind kind, int end) {
        if (!textOpen) {
            b.startNode(TEXT);
            textOpen = true;
        }
        token(kind, end);
    }

    private void closeText() {
        if (textOpen) {
            b.finishNode();
            textOpen = false;
        }
    }
}
