package net.wti.ui.demo.wtilang.api;

/// Immutable revision pin identifying the exact wti-ui checkout, vendored parser, grammar,
/// and renderer backing a demo catalog or renderer adapter.
public final class WtiDialectPin {

    public static final String WTI_UI_COMMIT = "e537ad0e2a65a6a6d18ad55fddc3f8572c5f8ddc";
    public static final String PARSER_REPO_COMMIT = "WtiBot/wti@e80dc43f";
    public static final String GRAMMAR_COMMIT = "WtiBot/wti@a28cd19";
    public static final String GRAMMAR_SHA256 = "ab13f0184f4c7dbf8228ac5d9b7d5bd8df50acae3c3a447f02f370e985154191";
    public static final String LEGACY_DIALECT_LABEL = "wti-legacy (Wti.jjt a28cd19 via WtiLegacyDocSource)";
    public static final String R2_PARSER_REPO_COMMIT = "WtiBot/wti@d2dd13e4";
    public static final String R2_GRAMMAR_COMMIT = "WtiBot/wti@d2dd13e4 (r2 slices 1-3)";
    public static final String R2_MANIFEST_SHA256 = "44268e3b325caaa505835cc0f941aedd97e5a439b16778303f23fa420879dfba";
    public static final String R2_DIALECT_LABEL = "wti-r2 (de.mocra.cy.lang d2dd13e4 via WtiR2DocSource)";
    public static final String RENDERER_LABEL = "WtiDocPage (wti-ui components-ui)";

    private final String wtiUiCommit;
    private final String parserRepoCommit;
    private final String grammarCommit;
    private final String grammarSha256;
    private final String dialectLabel;
    private final String rendererLabel;

    public WtiDialectPin(
            String wtiUiCommit,
            String parserRepoCommit,
            String grammarCommit,
            String grammarSha256,
            String dialectLabel,
            String rendererLabel) {
        this.wtiUiCommit = requireNonEmpty(wtiUiCommit, "wtiUiCommit");
        this.parserRepoCommit = requireNonEmpty(parserRepoCommit, "parserRepoCommit");
        this.grammarCommit = requireNonEmpty(grammarCommit, "grammarCommit");
        this.grammarSha256 = requireNonEmpty(grammarSha256, "grammarSha256");
        this.dialectLabel = requireNonEmpty(dialectLabel, "dialectLabel");
        this.rendererLabel = requireNonEmpty(rendererLabel, "rendererLabel");
    }

    /// Returns the pinned legacy dialect metadata matching this repository checkout.
    public static WtiDialectPin legacyPinned() {
        return new WtiDialectPin(
                WTI_UI_COMMIT,
                PARSER_REPO_COMMIT,
                GRAMMAR_COMMIT,
                GRAMMAR_SHA256,
                LEGACY_DIALECT_LABEL,
                RENDERER_LABEL);
    }

    /// Returns the pinned r2 dialect metadata matching the vendored `de.mocra.cy.lang` copy.
    public static WtiDialectPin r2Pinned() {
        return new WtiDialectPin(
                WTI_UI_COMMIT,
                R2_PARSER_REPO_COMMIT,
                R2_GRAMMAR_COMMIT,
                R2_MANIFEST_SHA256,
                R2_DIALECT_LABEL,
                RENDERER_LABEL);
    }

    public String getWtiUiCommit() {
        return wtiUiCommit;
    }

    public String getParserRepoCommit() {
        return parserRepoCommit;
    }

    public String getGrammarCommit() {
        return grammarCommit;
    }

    public String getGrammarSha256() {
        return grammarSha256;
    }

    public String getDialectLabel() {
        return dialectLabel;
    }

    public String getRendererLabel() {
        return rendererLabel;
    }

    /// Builds a compact one-line summary suitable for the demo header bar.
    public String toSummaryLine() {
        final String uiShort = wtiUiCommit.length() > 8 ? wtiUiCommit.substring(0, 8) : wtiUiCommit;
        final String shaShort = grammarSha256.length() > 8 ? grammarSha256.substring(0, 8) : grammarSha256;
        return dialectLabel + " | " + rendererLabel + " | ui:" + uiShort + " | parser:" + parserRepoCommit + " | jjt:" + shaShort;
    }

    private static String requireNonEmpty(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        return value;
    }
}
