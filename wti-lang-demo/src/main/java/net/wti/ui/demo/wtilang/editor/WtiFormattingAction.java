package net.wti.ui.demo.wtilang.editor;

/// Inline WTI-lang formatting snippets supported by the M3 editor toolbar and shortcuts.
public enum WtiFormattingAction {

    BOLD("B", "*", "*", "bold"),
    ITALIC("I", "_", "_", "italic"),
    UNDERLINE("U", "~", "~", "underline"),
    CODE("Code", "`", "`", "code"),
    BIGGER("++", "++", "++", "heading"),
    SMALLER("--", "--", "--", "note"),
    INLINE_EMBED("Embed", "(note)<-{", "}", "nested text");

    private final String buttonLabel;
    private final String prefix;
    private final String suffix;
    private final String placeholder;

    WtiFormattingAction(String buttonLabel, String prefix, String suffix, String placeholder) {
        this.buttonLabel = buttonLabel;
        this.prefix = prefix;
        this.suffix = suffix;
        this.placeholder = placeholder;
    }

    public String getButtonLabel() {
        return buttonLabel;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getSuffix() {
        return suffix;
    }

    public String getPlaceholder() {
        return placeholder;
    }
}
