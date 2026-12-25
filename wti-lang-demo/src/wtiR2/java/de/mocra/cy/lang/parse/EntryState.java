package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.SyntaxKind;

import java.util.Arrays;

/// What {@link WtiParser} carries when it stands at a boundary between two children of a
/// block (the document, or an embed body): where the next blank line or section starts.
///
/// Reading the parser, that is all of it:
/// - the embeds it is inside, from the outside in (their opening token,
///   {@link SyntaxKind#LBRACKET} or {@link SyntaxKind#LPAREN}); their number is the
///   parser's embed depth, which decides whether a {@code &#125;} closes a body and
///   whether openers past {@link WtiParser#MAX_EMBED_DEPTH} are flattened;
/// - how many flattened openers (past the depth limit) still wait for their brace.
///
/// Nothing else survives a boundary: no text node is open (rows close it), no format is
/// open (formats are resolved after parsing, per section, by {@link FormatIndex}), no code
/// span or quote is open (they end before a blank line, or, for {@code """}, hold the blank
/// line inside them, so it is no boundary), and the row's content start is set again by
/// the next row before anything reads it.
///
/// Two boundaries with equal entry states and equal text after them parse the same.
public final class EntryState {
    /** The state at every top-level boundary. */
    public static final EntryState TOP_LEVEL = new EntryState(new SyntaxKind[0], 0);

    private final SyntaxKind[] embeds;
    private final int flatBraces;

    EntryState(SyntaxKind[] embeds, int flatBraces) {
        this.embeds = embeds.clone();
        this.flatBraces = flatBraces;
    }

    /** How many embed bodies the boundary is inside. */
    public int depth() {
        return embeds.length;
    }

    /** Opening token of the {@code i}-th enclosing embed, counted from the outside. */
    public SyntaxKind embed(int i) {
        return embeds[i];
    }

    /** Openers past the depth limit still waiting for their closing brace. */
    public int flatBraces() {
        return flatBraces;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof EntryState)) {
            return false;
        }
        final EntryState e = (EntryState) o;
        return flatBraces == e.flatBraces && Arrays.equals(embeds, e.embeds);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(embeds) * 31 + flatBraces;
    }

    @Override
    public String toString() {
        return "EntryState" + Arrays.toString(embeds) + (flatBraces == 0 ? "" : " flat " + flatBraces);
    }
}
