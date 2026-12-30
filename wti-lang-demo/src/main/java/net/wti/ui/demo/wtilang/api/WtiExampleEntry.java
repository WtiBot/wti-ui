package net.wti.ui.demo.wtilang.api;

/// Immutable metadata and exact verbatim source text for one built-in demo example.
///
/// The source string is stored exactly as loaded (including CRLF/LF endings and trailing
/// whitespace) so the left pane always reflects the exact input passed to the parser.
public final class WtiExampleEntry {

    private final String id;
    private final String title;
    private final String featureArea;
    private final String questReferences;
    private final WtiFeatureStatus status;
    private final String expectedBehavior;
    private final String dialectLimitation;
    private final String testReference;
    private final String sourceText;

    public WtiExampleEntry(
            String id,
            String title,
            String featureArea,
            String questReferences,
            WtiFeatureStatus status,
            String expectedBehavior,
            String dialectLimitation,
            String testReference,
            String sourceText) {
        this.id = requireNonEmpty(id, "id");
        this.title = requireNonEmpty(title, "title");
        this.featureArea = nonNull(featureArea);
        this.questReferences = nonNull(questReferences);
        if (status == null) {
            throw new IllegalArgumentException("status must not be null");
        }
        this.status = status;
        this.expectedBehavior = nonNull(expectedBehavior);
        this.dialectLimitation = nonNull(dialectLimitation);
        this.testReference = nonNull(testReference);
        this.sourceText = sourceText == null ? "" : sourceText;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getFeatureArea() {
        return featureArea;
    }

    public String getQuestReferences() {
        return questReferences;
    }

    public WtiFeatureStatus getStatus() {
        return status;
    }

    public String getExpectedBehavior() {
        return expectedBehavior;
    }

    public String getDialectLimitation() {
        return dialectLimitation;
    }

    public String getTestReference() {
        return testReference;
    }

    /// @return the exact verbatim source text, never trimmed or normalized
    public String getSourceText() {
        return sourceText;
    }

    @Override
    public String toString() {
        return title + " [" + status.getDisplayLabel() + "]";
    }

    private static String requireNonEmpty(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty");
        }
        return value;
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
