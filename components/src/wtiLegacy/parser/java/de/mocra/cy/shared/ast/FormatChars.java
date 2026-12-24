package de.mocra.cy.shared.ast;

import xapi.collect.X_Collect;
import xapi.collect.api.IntTo;
import xapi.fu.X_Fu;
import xapi.fu.itr.Chain;
import xapi.fu.itr.ChainBuilder;
import xapi.log.X_Log;

/**
 * Created by James X. Nelson (james @wetheinter.net) on 1/1/17.
 */
public enum FormatChars {
    /**
     * CLEAR state occurs _only_ at the beginning of a document.
     * <p>
     * This is the only time we want to consider an opening formatting char not preceded by whitespace.
     */
    CLEAR('\0', true, false) {
        @Override
        public FormatState handleInput(FormatState state, char input) {
            if (isFormatChar(state.getPrev(), input)) {
                FormatChars type = FormatChars.fromChar(input);
                final FormatState newState = new FormatState(type, state);
                newState.setPrev(input);
                newState.descending = true;
                return newState;
            } else {
                FormatState next = new FormatState(FormatChars.UNFORMATTED, state);
                next.setPrev(input);
                return next;
            }
        }
    },
    /**
     * UNFORMATTED state occurs any time we are reading non-format chars while not inside a formatting block.
     * In this state, we only consider opening format sequences (preceded by whitespace).
     */
    UNFORMATTED('\1', false, false) {
        @Override
        public FormatState handleInput(FormatState state, char input) {
            if (isFormatChar(state.getPrev(), input)) {
                FormatChars type = FormatChars.fromChar(input);
                if (Character.isWhitespace(state.getPrev())) {
                    final FormatState newState = new FormatState(type, state);
                    newState.setPrev(input);
                    // formatting preceded by whitespace should trigger a format descent
                    newState.descending = true;
                    return newState;
                }
            }
            state.setPrev(input);
            return state;
        }
    },
    /**
     * FORMATTED state occurs any time we are inside a format,
     * but aren't actively reading in format chars.
     *
     * In this state, we could encounter valid space-prefixed opening format,
     * valid, space-suffixed closing format,
     * or valid, non-space-suffixed usage of a format char.
     */
    FORMATTED('\2', false, false) {
        @Override
        public FormatState handleInput(FormatState state, char input) {
            if (isFormatChar(state.getPrev(), input)) {
                FormatChars type = FormatChars.fromChar(input);
                final FormatState newState = new FormatState(type, state);
                newState.setPrev(input);
                if (Character.isWhitespace(state.getPrev())) {
                    // formatting preceded by whitespace should trigger a format descent
                    newState.descending = true;
                } else {
                    // Might be a closing tag; if it isn't, the newState will unroll back to previous content state.
                    newState.descending = false;
                }
                return newState;
            } else {
                state.setPrev(input);
            }
            return state;
        }
    },

    // All below are chars for specific format states.
    // The default implementation of #handleInput is done for all chars (with the same rules)
    BOLD('*'),
    ITALIC('_'),
    BIGGER('+'),
    SMALLER('-'),
    UNDERLINE('~'),
    CODE('`'),
    // line-end only
    // THEE FOUR ALIGNMENT ITEMS BELOW MUST STAY IN THIS ORDER
    CENTER('=', true),
    LEFT('<', true),
    RIGHT('>', true),
    JUSTIFY('!', true),
    // THE FOUR ALIGNMENT ITEMS ABOVE MUST STAY IN THIS ORDER
    // IMPORTANT: do not add new items above without updating #isFormatChar below

    ;

    public static final int lowestAlignment = CENTER.ordinal();
    public static final int highestAlignment = JUSTIFY.ordinal();

    public static boolean isFormatChar(char prev, char c) {
        switch (c) {
            case '*':
            case '_':
            case '+':
            case '-':
            case '~':
                return true;
            case '=':
            case '<':
            case '>':
            case '!':
                // newline or clear (start of document)
                // Note that we preserve line start token across whitespace
                return prev == '\n' || prev == '\0';
        }
        return false;
    }

    public static int[] emptyFormat() {
        return new int[values().length];
    }

    public static int[] toFormats(FormatChars ... chars) {
        int[] ret = new int[values().length];
        for (FormatChars format : chars) {
            ret[format.ordinal()]++;
        }

        return ret;
    }

    private final char token;
    private final int slot;
    private final boolean formatting;
    private final boolean lineEndOnly;

    FormatChars(char token, boolean lineEndOnly, boolean isFormatting) {
        this.slot = 1 << (ordinal() + 1); // 1, 2, 4, 8, etc
        this.token = token;
        this.formatting = isFormatting;
        this.lineEndOnly = lineEndOnly;
    }

    FormatChars(char token) {
        this(token, false, true);
    }

    FormatChars(char token, boolean lineEndOnly) {
        this(token, lineEndOnly, true);
    }

    public boolean isSet(int state) {
        return (state & slot) != 0;
    }

    public char getToken() {
        return token;
    }

    public static FormatChars fromChar(char input) {
        for (FormatChars choice : values()) {
            if (choice.token == input) {
                return choice;
            }
        }
        return FORMATTED;
    }

    public FormatState handleInput(FormatState state, char input) {
        if (isFormatChar(state.getPrev(), input)) {
            // A continuation of format nodes.
            // Check for depth (like +++Really Big+++ or **Really Bold**
            if (state.getPrev() == input) {
                state.depth++;
                return state;
            }
            // A different format node.
            final FormatChars nextFormat = FormatChars.fromChar(input);
            FormatState nextState = new FormatState(nextFormat, state);
            nextState.setPrev(input);
            nextState.descending = state.descending;
            return nextState;
        } else if (input == '\0' || Character.isWhitespace(input)) {
            if (state.descending) {
                // We went from whitespace to format char to whitespace
                // For now, we will treat this as ignored
                // In the future, we may implement semantics of
                // "if we can successfully close open formats, do so,
                // otherwise, open a new format".
                return unwind(state, input);
            }
            // Ah! definitely a format char on the end of a formatted block;
            // Return to content collection mode.
            FormatState parentState = state;
            IntTo<FormatState> closing = X_Collect.newList(FormatState.class);
            while (parentState.format.isFormatting()) {
                closing.insert(0, parentState);
                if (parentState.parent == null) {
                    X_Log.warn(FormatChars.class, "Malformed formatting state...", state, state.toString());
                    return parentState;
                }
                parentState = parentState.parent;
            }
            int i = closing.size();
            if (i > 0) {
                final IntTo<FormatState> opening = X_Collect.newList(FormatState.class);
                while (closing.isNotEmpty()) {
                    final FormatState nextParent = parentState.parent;
                    if (nextParent == null) {
                        // possibly malformed formatting; we have to remove only part of the formatting.
                        X_Log.warn(getClass(), "Malformed formatting state...", state, ". Tried to close ", closing,
                            "got as far as", opening, "found", parentState
                        );
                        assert false;
                        return parentState;
                    }
                    parentState = nextParent;
                    if (nextParent.format.isFormatting()) {
                        if (closing.removeOne(s->
                            s.format == nextParent.format
                        )) {
                            opening.add(nextParent);
                        } else {
                            // Eeek; we saw an opening format that isn't being closed.
                            // We're going to have to give up...
                            if (!closing.isEmpty()) {
                                // js logs objects, not toString() values, so we do that here
                                // (linked lists are annoying to debug).
                                X_Log.warn(getClass(), "Malformed formatting state...", state, state.toString(),". " +
                                        "Saw a format open ", nextParent, nextParent.toString(),
                                    "that we weren't closing (expected ", closing, closing.toString(), ")"
                                );
                                break;
                            }
                        }
                    }
                }
                parentState = parentState.parent;
                // The type to use depends on whether there is any formatting in any recent parents...
                final FormatChars newState;
                if (X_Fu.isZeroed(parentState.getFormatting())) {
                    // We are no longer in a formatted text state
                    newState = UNFORMATTED;
                } else {
                    // We are still in a formatted text state
                    newState = FORMATTED;
                }
                final FormatState nextState = new FormatState(newState, parentState);
                nextState.setPrev(input);
                // arguable whether we should set this to toCollapse.descending...  descending content does not make sense.
                nextState.descending = false;
                return nextState;
            }
        } else {
            // If we were in a formatting chain then hit a non-whitespace, non-format character,
            // then our behavior depends on whether:
            // we are descending, i.e. at parsing position $ in "The **+$Formatted+** text"
            //                                                                  +** should be ignored, re: no whitespace
            // we are ascending, i.e. at parsing position $ in "The **+Formatted+**$text"
            // the proper case of parsing position $ in "The **+Formatted+**$ text" is handle in the isWhitespace block above
            if (state.descending) {
                // Normal, expected "next char after formatting finishes is now a content block.
                final FormatState nextState = new FormatState(FORMATTED, state);
                nextState.setPrev(input);
                nextState.descending = false;
                return nextState;
            } else {
                // EEEP...  We hit formatting chars in the middle of another string...
                // unwind and discard all contiguous format states;
                // adding the chars seen back into the seen Chain.
                return unwind(state, input);
            }
        }
        return state;
    }

    private FormatState unwind(FormatState state, char input) {
        ChainBuilder<Chain<Character>> discarded = Chain.startChain();
        while (state.format.isFormatting()) {
            // puts characters in "backwards" by inserting into head; this leaves them in correct order to be appended.
            discarded.insert(state.seen.build());
            assert state != state.parent;
            state = state.parent;
        }
        state.seen.addMany(discarded);
        state.setPrev(input);
        return state;
    }

    public boolean isFormatting() {
        return formatting;
    }

    public static String removeFormat(String chars) {
        char before = '\0', next;
        int start = 0, end = chars.length() - 1;
        while (isFormatChar(before, next = chars.charAt(start))) {
            before = next;
            start++;
        }
        while (isFormatChar('a', chars.charAt(end))) {
            end--;
        }
        return chars.substring(start, end + 1);
    }
}
