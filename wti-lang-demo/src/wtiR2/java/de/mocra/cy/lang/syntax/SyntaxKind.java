package de.mocra.cy.lang.syntax;

/// Every kind of token and node in a wti-lang concrete syntax tree.
///
/// Tokens are leaves that own source text; nodes own children. Every character of the
/// source belongs to exactly one token, so printing the tokens in order gives the
/// source back unchanged.
///
/// Every constant has an explicit {@link #code}: a frozen wire value that model builders
/// write in place of the ordinal. Codes are never reused or renumbered, even when a
/// constant is removed; a new constant gets a new code. Tokens use codes from 1 and nodes
/// from 100, so new tokens can be added without colliding with nodes. The golden table in
/// {@code KindCodesTest} pins every code.
///
/// Grammar 2 (lang/GRAMMAR-r2.md, wti PR #3): the constants marked "grammar 2" reserve
/// codes for constructs the r2 draft adds; no parser produces them yet. Commands
/// ({@code /name args/}) are removed in grammar 2 (James, Dec 24): {@link #SLASH},
/// {@link #COMMAND_NAME}, {@link #ARG} and {@link #COMMAND} stay only while grammar 1 is
/// parsed, and their codes are retired, never reused. See {@link #retiredInGrammar2()}.
public enum SyntaxKind {
    // ---- tokens: trivia and plain text ----
    /** Spaces and tabs. */
    WS(1, true),
    /** One line break: "\n", "\r\n" or "\r". */
    NEWLINE(2, true),
    /** A run of ordinary characters. */
    WORD(3, true),
    /** One character that has a structural meaning elsewhere but is plain text here. */
    PUNCT(4, true),
    /** A backslash followed by one ASCII punctuation character, read as that character. */
    ESCAPE(5, true),
    /** A run of format characters: {@code * _ + - ~ =}. Its role (open, close, literal) is resolved later. */
    FORMAT_RUN(6, true),

    // ---- tokens: structure ----
    /** Leading run of {@code *} or {@code #} that makes an indented row a bullet. */
    BULLET_MARK(7, true),
    /** {@code ...} alone on a row (not the first row of a section). */
    ELLIPSIS(8, true),
    BACKTICK(9, true),
    /** Text inside a code span (may include escapes; never a line break). */
    CODE_TEXT(10, true),
    /** {@code "} or {@code """}. */
    QUOTE_MARK(11, true),
    /** Text inside a quote (never a line break, except inside triple quotes). */
    QUOTE_TEXT(12, true),
    AT(13, true),
    /** Identifier after {@code @}. */
    IDENT(14, true),
    COLON(15, true),
    SLASH(16, true),
    /** Name after the {@code /} of a command. */
    COMMAND_NAME(17, true),
    /** One argument of a command. */
    ARG(18, true),
    LBRACKET(19, true),
    RBRACKET(20, true),
    LPAREN(21, true),
    RPAREN(22, true),
    LBRACE(23, true),
    RBRACE(24, true),
    /** {@code ->}, {@code <-}, {@code +>} or {@code <+}. */
    ARROW(25, true),
    /** Text of an embed label or link (escapes are separate tokens). */
    LABEL_TEXT(26, true),
    /** An external link such as {@code https://example.com/x}. */
    URL(27, true),

    // ---- tokens reserved for grammar 2 (not produced yet unless marked) ----
    /** Grammar 2: {@code #} to {@code ######} plus whitespace at the start of a row. */
    HEADING_MARK(28, true),
    /** Grammar 2: a numbered item's marker, such as {@code 1)}, {@code a)} or {@code A)}. */
    NUMBER_MARK(29, true),
    /** Grammar 2: a row's alignment mark: {@code =}, {@code =>}, {@code <=} or {@code <=>}. */
    ALIGN_MARK(30, true),
    /** Grammar 2: a row of three or more dashes. */
    RULE_MARK(31, true),
    /** Grammar 2: two backticks that open or close a code block. Produced since r2 slice 3. */
    FENCE(32, true),
    /** Grammar 2: the language name after an opening fence. Produced since r2 slice 3. */
    FENCE_INFO(33, true),
    /** Grammar 2: a {@code wti:} action target. Parsed and shown inertly; it runs only on an explicit user action. */
    ACTION_TARGET(34, true),

    // ---- nodes ----
    DOCUMENT(100, false),
    SECTION(101, false),
    ROW(102, false),
    BULLET(103, false),
    FOLD(104, false),
    /** Plain text and format marks, in order. */
    TEXT(105, false),
    CODE(106, false),
    QUOTE(107, false),
    REFERENCE(108, false),
    COMMAND(109, false),
    /** {@code [text]}, {@code [text](target)} or an external URL. */
    LINK(110, false),
    /** The {@code (target)} part of {@code [text](target)}. */
    LINK_TARGET(111, false),
    /** {@code [label]->{ ... }} (separate) or {@code (label)->{ ... }} (inline). */
    EMBED(112, false),
    LABEL(113, false),
    /** Sections between an embed's braces. */
    EMBED_BODY(114, false),
    /** Bytes that could not be read as anything else; parsing resumed after them. */
    ERROR(115, false),

    // ---- nodes reserved for grammar 2 (not produced yet unless marked) ----
    /** Grammar 2: a heading row. */
    HEADING(116, false),
    /** Grammar 2: a numbered item. */
    NUMBERED(117, false),
    /** Grammar 2: a separator row ({@code ---}). */
    RULE(118, false),
    /** Grammar 2: a two-backtick code block. Produced since r2 slice 3. */
    CODE_BLOCK(119, false),
    /** Grammar 2: a citation, {@code @name: "..."}, {@code @"..."} or {@code @name: """..."""}. */
    CITATION(120, false);

    /** Frozen wire value; see the class comment. */
    public final int code;
    private final boolean token;

    SyntaxKind(int code, boolean token) {
        this.code = code;
        this.token = token;
    }

    /** Frozen wire value; see the class comment. */
    public int code() {
        return code;
    }

    /** The constant with this {@link #code}; throws {@link IllegalArgumentException} for an unknown code. */
    public static SyntaxKind fromCode(int code) {
        for (SyntaxKind k : values()) {
            if (k.code == code) {
                return k;
            }
        }
        throw new IllegalArgumentException("unknown SyntaxKind code: " + code);
    }

    /** True for constants that grammar 2 removes (commands). Their codes are never reused. */
    public boolean retiredInGrammar2() {
        return this == SLASH || this == COMMAND_NAME || this == ARG || this == COMMAND;
    }

    public boolean isToken() {
        return token;
    }
}
