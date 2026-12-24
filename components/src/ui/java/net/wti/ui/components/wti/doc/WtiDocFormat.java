package net.wti.ui.components.wti.doc;

/// Format flags on a {@link WtiDocPiece}, combined with bitwise or.
public final class WtiDocFormat {

    public static final int PLAIN = 0;
    public static final int BOLD = 1;
    public static final int ITALIC = 1 << 1;
    public static final int UNDERLINE = 1 << 2;
    public static final int BIGGER = 1 << 3;
    public static final int SMALLER = 1 << 4;

    private WtiDocFormat() {
    }

    /// @return true when every bit of `flag` is set in `format`
    public static boolean has(int format, int flag) {
        return (format & flag) == flag;
    }
}
