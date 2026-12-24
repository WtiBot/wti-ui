package de.mocra.cy.shared.ast;

import xapi.collect.api.IntTo;
import xapi.fu.Lazy;
import xapi.fu.itr.MappedIterable;
import xapi.fu.Out1;
import xapi.fu.X_Fu;
import xapi.fu.itr.Chain;
import xapi.fu.itr.ChainBuilder;

/**
 * Created by James X. Nelson (james @wetheinter.net) on 12/15/16.
 */
public class FormatState {

    final FormatChars format;
    final FormatState parent;
    boolean descending;
    final ChainBuilder<Character> seen;
    private char prev = '\0';
    int depth = 0;
    int orderedDepth = 0;
    int unorderedDepth = 0;
    private volatile Lazy<int[]> computedFormat;
    private volatile int[] extras;

    public FormatState() {
        this(FormatChars.CLEAR);
    }

    public FormatState(FormatState state) {
        this(FormatChars.CLEAR, state);
    }

    public FormatState(FormatChars format) {
        this(format, null);
    }
    public FormatState(FormatChars format, FormatState state) {
        seen = Chain.startChain();
        assert format != null;
        this.format = format;
        this.parent = state;
        if (state != null) {
            this.orderedDepth = state.orderedDepth;
            this.unorderedDepth = state.unorderedDepth;
            this.extras = state.extras;
        }
        this.computedFormat = resetFormat();
    }

    private Lazy<int[]> resetFormat() {
        return Lazy.deferred1(this::computeFormat);
    }

    public FormatChars getFormatChar() {
        return format;
    }

    public int getDepth() {
        return depth;
    }

    public int[] getFormatting() {
        return computedFormat.out1();
    }

    private int[] computeFormat() {
        if (!format.isFormatting() && format != FormatChars.FORMATTED) {
            return extras == null ? new int[0] : extras;
        }
        int[] value = null;
        if (parent != null) {
            value = parent.getFormatting();
            if (value.length == 0) {
                value = null;
            } else {
                value = X_Fu.copy(value, value.length);
            }
        }
        if (value == null) {
            if (extras == null || extras.length == 0) {
                int len = FormatChars.values().length;
                value = new int[len];
                while (len --> 0) {
                    // javascript will leave undefined,
                    // which subsequently fails tests like `!=0`
                    value[len] = 0;
                }
            } else {
                value = extras;
            }
        }
        if (format != FormatChars.FORMATTED) {
            value[format.ordinal()] = depth + 1; // presence alone adds one to the array;
        }
        return value;
    }

    public FormatState maybeDescend(char input) {
        final FormatState newSlot;
        try {
            newSlot = format.handleInput(this, input);
            if (input != '\0') {
                newSlot.seen.add(input);
            }
            return newSlot;
        } finally {
            computedFormat = resetFormat();
            setPrev(input);
        }
    }

    char getPrev() {
        return prev;
    }

    char setPrev(char c) {
        if (Character.isWhitespace(c)) {
            switch (prev) {
                // We will preserve these start characters in place of arbitrary whitespace
                case '\0':
                    return prev='\n';
                case '\n':
                case '\r':
                    return prev;
            }
        }
        prev=c;
        return c;
    }

    protected boolean validateFormattingChains(IntTo<FormatState> closing, IntTo<FormatState> opening) {
        final MappedIterable<FormatState> closes = closing.forEachItem();
        final MappedIterable<FormatState> opens = opening.forItems(closing.size());
        assert closes.itemsEqualsMapped(FormatState::getFormatChar, opens);
        assert closes.itemsEqualsMapped(FormatState::getDepth, opens)
            : "Closing item depth != opening item depth; " +
            "\n\nOpening: " + opening +
            "\n\nClosing: " + closing
            ;
        return true;
    }

    public FormatState finished() {
        return maybeDescend('\0');
    }

    @Override
    public String toString() {
        String format = "0x" + Chain.toIntChain(getFormatting()).map(Integer::toHexString).join(" ");
        final String content = "|"+seen.join("|")+"|\n";
        if (content.isEmpty()) {
            return "[[" + format +"/]]";
        }
        if (descending) {
            return content + "[[" + format + "]]";
        } else {
            return "[[/" + format + "]]" + content;
        }
    }

    public FormatState parseToken(String token) {
        FormatState state = this;
        // Handle bullet tokens, " # ", " * ", " *** " first.
        if (token.length() > 2) {
            String trimmedToken = token.trim();
            if (trimmedToken.length() > 0 && Character.isWhitespace(token.charAt(0)) && Character.isWhitespace(token.charAt(token.length()-1))) {
                // This is probably a bullet token, like " # " or " ** "
                switch (trimmedToken.charAt(0)) {
                    case '*':
                        state.unorderedDepth = trimmedToken.length();
                        return state;
                    case '#':
                        state.orderedDepth = trimmedToken.length();
                        return state;
                    default:
                        // ignores / falls through to normal handling...
                }
            }
        }
        for (int i = 0; i < token.length(); i++) {
            state = state.maybeDescend(token.charAt(i));
        }
        return state;
    }

    public boolean formatsEqual(FormatState you) {
        if (you == this) {
            return true;
        }
        if (you == null) {
            return false;
        }
        final int[] myFmt = getFormatting();
        final int[] yourFmt = you.getFormatting();
        return X_Fu.equal(myFmt, yourFmt);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof FormatState &&
            formatsEqual((FormatState)obj);
    }

    @Override
    public int hashCode() {
        return (depth*31) ^ format.hashCode();
    }

    /**
     * @return all the chars seen by this FormatState,
     * then clearing all chars.
     * (This allows us to drain the state and reuse the FormatState).
     */
    public String eatChars() {
        return mutex(()->{
            try {
                return seen.join("");
            } finally {
                seen.clear();
            }
        });
    }

    protected <T> T mutex(Out1<T> job) {
        synchronized (seen) {
            return job.out1();
        }
    }

    public FormatState addOverride(int[] fmt) {
        return addOverride(fmt, true);
    }
    public FormatState addOverride(int[] fmt, boolean cumulative) {
        if (cumulative) {
            if (extras == null) {
                extras = fmt;
                // we still need to reset any -1 to 0
            }
            if (extras.length < fmt.length) {
                extras = X_Fu.copy(extras, fmt.length);
            }
            for (int i = 0; i < fmt.length; i++) {
                if (fmt[i] != 0) {
                    // only override values that are set.
                    if (fmt[i] == -1) {
                        // use -1, otherwise invalid, to clear state
                        extras[i] = 0;
                    } else {
                        extras[i] = fmt[i];
                    }
                }
            }
        } else {
            extras = fmt;
        }
        computedFormat = resetFormat();
        return this;
    }

    public static boolean hasAlignment(int[] fmt) {
        if (fmt.length < FormatChars.lowestAlignment) {
            return false;
        }
        if (fmt.length < FormatChars.highestAlignment) {
            // weird.  you sent an array up to the size of an alignment byte
            for (int i = FormatChars.lowestAlignment; i < fmt.length; i++) {
                if (fmt[i] > 0) {
                    return true;
                }
            }
        }
        return
            fmt[FormatChars.CENTER.ordinal()] > 0 ||
            fmt[FormatChars.LEFT.ordinal()] > 0 ||
            fmt[FormatChars.RIGHT.ordinal()] > 0 ||
            fmt[FormatChars.JUSTIFY.ordinal()] > 0
            ;
    }
}
