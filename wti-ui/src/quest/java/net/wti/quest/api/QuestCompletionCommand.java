package net.wti.quest.api;

import java.util.Objects;

/// Captured wire identity. No client clock, actor or candidate model image is accepted.
public final class QuestCompletionCommand {
    /// First completion of an occurrence. It names no earlier completion, so it can never redo an unchecked one.
    public static final String PROTOCOL = "quest-complete-v1";
    /// Completion of an unchecked occurrence; generation is the completion time that was unchecked.
    public static final String AGAIN = "quest-complete-v2";
    /// Reopens one completion; generation is the completion time the user saw checked.
    public static final String UNCHECK = "quest-uncheck-v1";
    private final String protocol, operationId, dayKey, liveKey;
    private final Long generation;

    public QuestCompletionCommand(final String protocol, final String operationId, final String dayKey, final String liveKey) {
        this(protocol, operationId, dayKey, liveKey, null);
    }

    /// Null completes a never-checked occurrence; a time completes the occurrence unchecked from that time.
    public static QuestCompletionCommand complete(final String operationId, final String dayKey, final String liveKey,
                                                  final Long reopenedFrom) {
        return new QuestCompletionCommand(reopenedFrom == null ? PROTOCOL : AGAIN, operationId, dayKey, liveKey, reopenedFrom);
    }

    public QuestCompletionCommand(final String protocol, final String operationId, final String dayKey, final String liveKey,
                                  final Long generation) {
        final boolean plain = PROTOCOL.equals(protocol);
        if (!plain && !AGAIN.equals(protocol) && !UNCHECK.equals(protocol)
                || (plain ? generation != null : generation == null || generation <= 0)
                || operationId == null || !operationId.matches("[A-Za-z0-9._~-]{1,128}")) {
            throw new IllegalArgumentException("Invalid completion protocol or operation identity");
        }
        if (dayKey == null || dayKey.isEmpty() || liveKey == null || liveKey.isEmpty()) {
            throw new IllegalArgumentException("Full completion keys are required");
        }
        this.protocol = protocol; this.operationId = operationId; this.dayKey = dayKey; this.liveKey = liveKey;
        this.generation = generation;
    }
    public String getProtocol() { return protocol; }
    public String getOperationId() { return operationId; }
    public String getDayKey() { return dayKey; }
    public String getLiveKey() { return liveKey; }
    /// The exact completion time this command supersedes, or null for a first completion.
    public Long getGeneration() { return generation; }
    public boolean isUncheck() { return UNCHECK.equals(protocol); }
    @Override public boolean equals(final Object other) {
        if (!(other instanceof QuestCompletionCommand)) return false;
        final QuestCompletionCommand c = (QuestCompletionCommand) other;
        return protocol.equals(c.protocol) && operationId.equals(c.operationId)
                && dayKey.equals(c.dayKey) && liveKey.equals(c.liveKey) && Objects.equals(generation, c.generation);
    }
    @Override public int hashCode() { return Objects.hash(protocol, operationId, dayKey, liveKey, generation); }
}
