package net.wti.ui.demo.wtilang.shell;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

/// Package-private pure helpers for verbatim source byte/line-ending summaries.
final class WtiSourceStats {

    private WtiSourceStats() {
    }

    static String formatHeaderStats(String optionalPrefix, String text) {
        final String safe = text == null ? "" : text;
        final int bytes = safe.getBytes(StandardCharsets.UTF_8).length;
        final String endings = detectLineEndings(safe);
        if (optionalPrefix == null || optionalPrefix.isEmpty()) {
            return bytes + " B \u2022 " + endings;
        }
        return optionalPrefix + " \u2022 " + bytes + " B \u2022 " + endings;
    }

    /// Detects the exact line-ending convention present in a source string without altering it.
    static String detectLineEndings(String text) {
        if (text == null || text.isEmpty()) {
            return "None";
        }
        boolean hasCrlf = false;
        boolean hasLf = false;
        boolean hasCr = false;
        final int length = text.length();
        for (int i = 0; i < length; i++) {
            final char c = text.charAt(i);
            if (c == '\r') {
                if (i + 1 < length && text.charAt(i + 1) == '\n') {
                    hasCrlf = true;
                    i++;
                } else {
                    hasCr = true;
                }
            } else if (c == '\n') {
                hasLf = true;
            }
        }
        final int kinds = (hasCrlf ? 1 : 0) + (hasLf ? 1 : 0) + (hasCr ? 1 : 0);
        if (kinds == 0) {
            return "None";
        }
        if (kinds > 1) {
            final Set<String> found = new LinkedHashSet<String>();
            if (hasCrlf) {
                found.add("CRLF");
            }
            if (hasLf) {
                found.add("LF");
            }
            if (hasCr) {
                found.add("CR");
            }
            return "Mixed (" + joinStrings(found, "/") + ")";
        }
        if (hasCrlf) {
            return "CRLF";
        }
        if (hasLf) {
            return "LF";
        }
        return "CR";
    }

    static String joinStrings(Set<String> values, String separator) {
        final StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(separator);
            }
            builder.append(value);
        }
        return builder.toString();
    }
}
