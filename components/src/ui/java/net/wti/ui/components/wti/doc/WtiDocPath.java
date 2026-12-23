package net.wti.ui.components.wti.doc;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// Where a linkable item sits in one revision of a document, written with its labels
/// (WTI-UI-02 doc-path, option A as James chose on history #41).
///
/// A path is the document key followed by one step per ancestor label, joined by `/`, for
/// example `doc1/Packing%20list/Friday`. Each part is percent-encoded. A label that repeats
/// among its siblings gets `~n`, counting from 1 in document order, so the second of two
/// "Open" links under Objections is `doc1/Objections/Open~2`. A label that is unique among
/// its siblings is written without a number. An empty label always gets one.
///
/// A path is only meaningful with its exact revision; a later revision may give the same
/// path to another item, so a citation keeps the revision beside the path. Moves and renames
/// are carried by explicit relink records, never by guessing.
///
/// Option D is planned: an item that something cites may later also carry a small hidden id
/// so that its citations survive renames. {@link #getCitedId()} reserves that slot. It is
/// never part of the written path and nothing sets it yet.
///
/// Plain Java 8 with no toolkit or parser imports, like the rest of this package.
public final class WtiDocPath {

    /// How a resolver reads labels and children from any tree of linkable items.
    public interface Tree<N> {
        /// @return the item's label as written, never null (use "" for none)
        String label(N node);

        /// @return the item's linkable children in document order, never null
        List<N> children(N node);
    }

    /// One step: a label and, when the label repeats among its siblings or is empty, its
    /// 1-based position among the siblings with that label. 0 means no number.
    public static final class Step {
        private final String label;
        private final int ordinal;

        public Step(String label, int ordinal) {
            if (label == null) {
                throw new IllegalArgumentException("A step needs a label; use \"\" for none");
            }
            if (ordinal < 0 || ordinal > MAX_ORDINAL) {
                throw new IllegalArgumentException("A step number is at most " + MAX_ORDINAL);
            }
            if (label.isEmpty() && ordinal == 0) {
                throw new IllegalArgumentException("An empty label needs a number (~1, ~2, ...)");
            }
            requireWellFormed(label);
            this.label = label;
            this.ordinal = ordinal;
        }

        public String getLabel() {
            return label;
        }

        /// @return the 1-based number among equal labels, or 0 when the label is written alone
        public int getOrdinal() {
            return ordinal;
        }

        @Override
        public String toString() {
            return encode(label) + (ordinal == 0 ? "" : "~" + ordinal);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Step && ((Step) o).label.equals(label) && ((Step) o).ordinal == ordinal;
        }

        @Override
        public int hashCode() {
            return label.hashCode() * 31 + ordinal;
        }
    }

    private final String documentKey;
    private final List<Step> steps;
    private final String citedId;

    public WtiDocPath(String documentKey, List<Step> steps) {
        this(documentKey, steps, null);
    }

    private WtiDocPath(String documentKey, List<Step> steps, String citedId) {
        if (documentKey == null || documentKey.isEmpty()) {
            throw new IllegalArgumentException("A path needs a document key");
        }
        requireWellFormed(documentKey);
        this.documentKey = documentKey;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps == null ? Collections.<Step>emptyList() : steps));
        this.citedId = citedId;
    }

    public String getDocumentKey() {
        return documentKey;
    }

    /// @return the steps from the document root down; empty for the document itself
    public List<Step> getSteps() {
        return steps;
    }

    /// @return the reserved option-D id, or null; never part of {@link #toString()}
    public String getCitedId() {
        return citedId;
    }

    /// @return this path with the reserved option-D id set (planned; nothing calls this yet)
    public WtiDocPath withCitedId(String id) {
        return new WtiDocPath(documentKey, steps, id);
    }

    /// @return this path extended by one step
    public WtiDocPath child(Step step) {
        final List<Step> next = new ArrayList<>(steps);
        next.add(step);
        return new WtiDocPath(documentKey, next, null);
    }

    /// Computes the canonical step for each sibling: no number for a unique non-empty label,
    /// `~n` in document order for a repeated or empty one.
    ///
    /// @param labels the siblings' labels in document order
    /// @return one step per label, in the same order
    public static List<Step> stepsFor(List<String> labels) {
        final Map<String, Integer> totals = new HashMap<>();
        for (String raw : labels) {
            final String label = raw == null ? "" : raw;
            final Integer seen = totals.get(label);
            totals.put(label, seen == null ? 1 : seen + 1);
        }
        final Map<String, Integer> counts = new HashMap<>();
        final List<Step> out = new ArrayList<>(labels.size());
        for (String raw : labels) {
            final String label = raw == null ? "" : raw;
            final Integer seen = counts.get(label);
            final int ordinal = seen == null ? 1 : seen + 1;
            counts.put(label, ordinal);
            out.add(new Step(label, totals.get(label) == 1 && !label.isEmpty() ? 0 : ordinal));
        }
        return out;
    }

    /// Computes the canonical path of `target` inside the tree rooted at `root`.
    ///
    /// @return the path, or null when `target` is not in the tree
    public static <N> WtiDocPath of(String documentKey, N root, N target, Tree<N> tree) {
        final List<Step> trail = new ArrayList<>();
        return root == target ? new WtiDocPath(documentKey, trail) : find(documentKey, root, target, tree, trail);
    }

    private static <N> WtiDocPath find(String key, N node, N target, Tree<N> tree, List<Step> trail) {
        final List<N> children = tree.children(node);
        final List<String> labels = new ArrayList<>(children.size());
        for (N child : children) {
            labels.add(tree.label(child));
        }
        final List<Step> stepsHere = stepsFor(labels);
        for (int i = 0; i < children.size(); i++) {
            trail.add(stepsHere.get(i));
            if (children.get(i) == target) {
                return new WtiDocPath(key, trail);
            }
            final WtiDocPath found = find(key, children.get(i), target, tree, trail);
            if (found != null) {
                return found;
            }
            trail.remove(trail.size() - 1);
        }
        return null;
    }

    /// Finds the item this path names. A step without a number must match exactly one sibling;
    /// a numbered step must name an existing position among equal labels. Never guesses.
    ///
    /// The caller passes the key of the document it verified `root` to be; a path written for
    /// another document is refused before any lookup. The exact revision stays the host's check.
    ///
    /// @param rootKey the verified document key of `root`
    /// @throws IllegalArgumentException when the key differs, or a step matches no item or more than one
    public <N> N resolve(String rootKey, N root, Tree<N> tree) {
        if (!documentKey.equals(rootKey)) {
            throw new IllegalArgumentException("Path is for document " + encode(documentKey)
                + ", not " + (rootKey == null ? "null" : encode(rootKey)));
        }
        N node = root;
        final StringBuilder walked = new StringBuilder(encode(documentKey));
        for (Step step : steps) {
            walked.append('/').append(step);
            N match = null;
            int seen = 0;
            for (N child : tree.children(node)) {
                if (!step.label.equals(tree.label(child))) {
                    continue;
                }
                seen++;
                if (step.ordinal == 0 ? seen == 1 : seen == step.ordinal) {
                    match = child;
                }
            }
            if (match == null) {
                throw new IllegalArgumentException("No item at " + walked);
            }
            if (step.ordinal == 0 && seen > 1) {
                throw new IllegalArgumentException(seen + " items share the label at " + walked
                    + "; add ~1 to ~" + seen + " to pick one");
            }
            node = match;
        }
        return node;
    }

    /// Reads a written path. The first part is the document key; empty parts are rejected.
    ///
    /// @throws IllegalArgumentException for malformed text or escapes
    public static WtiDocPath parse(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("Empty path");
        }
        final String[] parts = text.split("/", -1);
        final String key = decode(parts[0]);
        final List<Step> steps = new ArrayList<>(parts.length - 1);
        for (int i = 1; i < parts.length; i++) {
            final String part = parts[i];
            final int tilde = part.indexOf('~');
            if (part.isEmpty()) {
                throw new IllegalArgumentException("Empty step in " + text);
            }
            if (tilde < 0) {
                steps.add(new Step(decode(part), 0));
                continue;
            }
            final String digits = part.substring(tilde + 1);
            if (digits.isEmpty() || digits.charAt(0) == '0' || !allDigits(digits) || digits.length() > 10
                || Long.parseLong(digits) > MAX_ORDINAL) {
                throw new IllegalArgumentException("Bad number after ~ in " + text);
            }
            steps.add(new Step(decode(part.substring(0, tilde)), Integer.parseInt(digits)));
        }
        return new WtiDocPath(key, steps);
    }

    @Override
    public String toString() {
        final StringBuilder b = new StringBuilder(encode(documentKey));
        for (Step step : steps) {
            b.append('/').append(step);
        }
        return b.toString();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof WtiDocPath && ((WtiDocPath) o).documentKey.equals(documentKey)
            && ((WtiDocPath) o).steps.equals(steps);
    }

    @Override
    public int hashCode() {
        return documentKey.hashCode() * 31 + steps.hashCode();
    }

    /// Percent-encodes everything outside A-Z, a-z, 0-9, `-`, `.` and `_`, as UTF-8.
    /// `~` and `/` are always encoded because they separate numbers and steps.
    ///
    /// @throws IllegalArgumentException for text with an unpaired surrogate
    public static String encode(String raw) {
        requireWellFormed(raw);
        final StringBuilder b = new StringBuilder(raw.length());
        for (byte octet : raw.getBytes(StandardCharsets.UTF_8)) {
            final int c = octet & 0xff;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                || c == '-' || c == '.' || c == '_') {
                b.append((char) c);
            } else {
                b.append('%').append(HEX[c >> 4]).append(HEX[c & 0xf]);
            }
        }
        return b.toString();
    }

    /// Reverses {@link #encode}. Rejects a raw `~` or `/`, a broken escape or invalid UTF-8.
    public static String decode(String encoded) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(encoded.length());
        for (int i = 0; i < encoded.length(); i++) {
            final char c = encoded.charAt(i);
            if (c == '%') {
                if (i + 2 >= encoded.length()) {
                    throw new IllegalArgumentException("Broken escape in " + encoded);
                }
                final int hi = Character.digit(encoded.charAt(i + 1), 16);
                final int lo = Character.digit(encoded.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) {
                    throw new IllegalArgumentException("Broken escape in " + encoded);
                }
                out.write(hi << 4 | lo);
                i += 2;
            } else if (c == '~' || c == '/' || c > 0x7e || c < 0x20) {
                throw new IllegalArgumentException("Unencoded character in " + encoded);
            } else {
                out.write(c);
            }
        }
        final byte[] bytes = out.toByteArray();
        final String text = new String(bytes, StandardCharsets.UTF_8);
        if (!java.util.Arrays.equals(text.getBytes(StandardCharsets.UTF_8), bytes)) {
            throw new IllegalArgumentException("Invalid UTF-8 in " + encoded);
        }
        return text;
    }

    /// Refuses text with an unpaired UTF-16 surrogate, which UTF-8 can't carry and would
    /// otherwise encode the same as a literal question mark.
    private static void requireWellFormed(String text) {
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (Character.isSurrogate(c)) {
                throw new IllegalArgumentException("Unpaired surrogate at index " + i);
            }
        }
    }

    private static boolean allDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /// The largest step number a path writes or reads.
    public static final int MAX_ORDINAL = 999_999_999;

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
}
