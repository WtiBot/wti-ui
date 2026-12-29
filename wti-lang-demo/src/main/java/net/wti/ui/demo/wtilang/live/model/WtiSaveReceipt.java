package net.wti.ui.demo.wtilang.live.model;

/// Pluggable inline save receipt matching Git V1 and local store states (Dooit PR #46).
public final class WtiSaveReceipt {

    public enum Status {
        SAVED,
        SAVED_UNPUBLISHED,
        NOTHING_NEW,
        CONFLICT,
        INVALID_SYNTAX,
        READ_ONLY,
        IO_ERROR
    }

    private final Status status;
    private final String message;
    private final String shortRevisionId;
    private final String actionUrl;
    private final int writtenBytes;

    public WtiSaveReceipt(
            Status status,
            String message,
            String shortRevisionId,
            String actionUrl,
            int writtenBytes) {
        this.status = status == null ? Status.IO_ERROR : status;
        this.message = message == null ? "" : message;
        this.shortRevisionId = shortRevisionId == null ? "" : shortRevisionId;
        this.actionUrl = actionUrl == null ? "" : actionUrl;
        this.writtenBytes = Math.max(0, writtenBytes);
    }

    public static WtiSaveReceipt saved(String shortRev, int bytes) {
        return new WtiSaveReceipt(
                Status.SAVED,
                "Saved " + bytes + " bytes (exact UTF-8)",
                shortRev,
                "",
                bytes);
    }

    public static WtiSaveReceipt savedUnpublished(String shortCommitId, int bytes) {
        return new WtiSaveReceipt(
                Status.SAVED_UNPUBLISHED,
                "Saved to Git, Unpublished (" + shortCommitId + ")",
                shortCommitId,
                "",
                bytes);
    }

    public static WtiSaveReceipt nothingNew(String shortRev) {
        return new WtiSaveReceipt(
                Status.NOTHING_NEW,
                "Nothing new to save",
                shortRev,
                "",
                0);
    }

    public static WtiSaveReceipt conflict(String message, String actionUrl) {
        return new WtiSaveReceipt(Status.CONFLICT, message, "", actionUrl, 0);
    }

    public static WtiSaveReceipt invalid(String message) {
        return new WtiSaveReceipt(Status.INVALID_SYNTAX, message, "", "", 0);
    }

    public static WtiSaveReceipt readOnly() {
        return new WtiSaveReceipt(Status.READ_ONLY, "Read-only card: unlock it to save edits.", "", "", 0);
    }

    public static WtiSaveReceipt ioError(String message) {
        return new WtiSaveReceipt(Status.IO_ERROR, message, "", "", 0);
    }

    public Status getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    public String getShortRevisionId() {
        return shortRevisionId;
    }

    public String getActionUrl() {
        return actionUrl;
    }

    public int getWrittenBytes() {
        return writtenBytes;
    }

    public boolean isSuccess() {
        return status == Status.SAVED
                || status == Status.SAVED_UNPUBLISHED
                || status == Status.NOTHING_NEW;
    }

    public String toBadgeLabel() {
        switch (status) {
            case SAVED:
                return shortRevisionId.isEmpty() ? " Saved " : " Saved \u00b7 " + shortRevisionId + " ";
            case SAVED_UNPUBLISHED:
                return shortRevisionId.isEmpty()
                        ? " Saved (Unpub) "
                        : " Git \u00b7 " + shortRevisionId + " ";
            case NOTHING_NEW:
                return " Up to date ";
            case CONFLICT:
                return " Conflict ";
            case INVALID_SYNTAX:
                return " Syntax Issue ";
            case READ_ONLY:
                return " Read-only ";
            default:
                return " Save Failed ";
        }
    }
}
