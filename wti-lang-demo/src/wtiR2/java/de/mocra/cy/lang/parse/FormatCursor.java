package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// Walks a document's resolved formats forward, for callers that visit every offset or
/// token in source order (such as a model builder) and should not pay for
/// {@link FormatIndex#formatsAt} on each step.
///
/// Call {@link #advanceTo} with offsets that never decrease, then ask {@link #count},
/// {@link #alignment}, {@link #formats} or {@link #role}. The answers are exactly those of
/// {@link FormatIndex#formatsAt} and {@link FormatIndex#roleAt} at the same offset; the
/// boundary events (span opens and closes, alignment changes) are sorted once, so a walk
/// over the whole document costs amortized O(1) per step.
///
/// The same rules hold as in {@link FormatIndex}: alignment carries across sections and
/// embed bodies; format spans stay in their section, and a mark left open counts to the
/// section's end.
public final class FormatCursor {
    private static final FormatKind[] KINDS = FormatKind.values();

    private final FormatIndex index;
    private final FormatIndex.Part[] parts;
    private final int[] starts;
    private final List<int[]> alignments;

    private boolean started;
    private int offset;
    /** Alignment commands applied so far. */
    private int alignPos;
    private FormatKind align;
    /** Number of part starts at or before {@link #offset}. */
    private int startPos;
    /** Current part, or -1 before the first step (or when there are no parts). */
    private int part = -1;
    private int[] events = new int[0];
    private int eventPos;
    private final Deque<TextSpan> enclosing = new ArrayDeque<>();
    private final Map<TextSpan, int[]> bySection = new HashMap<>();
    private int sectionPos;
    private int[] counts;

    FormatCursor(FormatIndex index) {
        this.index = index;
        this.parts = index.parts();
        this.starts = index.starts();
        this.alignments = index.alignments();
    }

    /// Moves the cursor to {@code offset}, which must not be less than the last offset
    /// given; the same offset again is allowed and changes nothing.
    public FormatCursor advanceTo(int offset) {
        if (started) {
            if (offset < this.offset) {
                throw new IllegalArgumentException("cursor moves forward only: " + offset + " < " + this.offset);
            }
            if (offset == this.offset) {
                return this;
            }
        }
        started = true;
        this.offset = offset;
        while (alignPos < alignments.size() && alignments.get(alignPos)[0] <= offset) {
            align = KINDS[alignments.get(alignPos)[1]];
            alignPos++;
        }
        if (parts.length == 0) {
            return this;
        }
        while (startPos < starts.length && starts[startPos] <= offset) {
            startPos++;
        }
        final int i;
        if (startPos > 0 && starts[startPos - 1] == offset) {
            // An exact hit: with zero-width parts several share a start, so ask the index
            // which one it picks (once per distinct start).
            i = index.partAt(offset);
        } else {
            i = Math.max(0, Math.min(startPos - 1, parts.length - 1));
        }
        if (i != part) {
            part = i;
            events = parts[i].events();
            eventPos = 0;
            bySection.clear();
            enclosing.clear();
            sectionPos = 0;
        }
        final int rel = offset - starts[part];
        // Sections are in preorder. Skip sections crossed entirely by a sparse jump.
        while (!enclosing.isEmpty() && enclosing.peek().end() <= rel) {
            bySection.remove(enclosing.pop());
        }
        final List<TextSpan> sections = parts[part].sections;
        while (sectionPos < sections.size() && sections.get(sectionPos).start() <= rel) {
            final TextSpan section = sections.get(sectionPos++);
            if (section.contains(rel)) {
                enclosing.push(section);
            }
        }
        while (eventPos < events.length && events[eventPos] <= rel) {
            final FormatSpan span = parts[part].spans.get(events[eventPos + 1]);
            if (span.section().contains(rel)) {
                final int[] active = bySection.computeIfAbsent(span.section(), ignored -> new int[KINDS.length]);
                active[span.kind().ordinal()] += events[eventPos + 2];
            }
            eventPos += 3;
        }
        counts = enclosing.isEmpty() ? null : bySection.get(enclosing.peek());
        return this;
    }

    /** The offset last given to {@link #advanceTo}. */
    public int offset() {
        checkStarted();
        return offset;
    }

    /** How many marks of {@code kind} are in effect here, the alignment counting as one. */
    public int count(FormatKind kind) {
        checkStarted();
        return (counts == null ? 0 : counts[kind.ordinal()]) + (align == kind ? 1 : 0);
    }

    /** The alignment in effect here ({@code CENTER}, {@code LEFT}, {@code RIGHT}, {@code JUSTIFY}), or null. */
    public FormatKind alignment() {
        checkStarted();
        return align;
    }

    /** Everything in effect here, equal to {@link FormatIndex#formatsAt} at this offset. */
    public Map<FormatKind, Integer> formats() {
        checkStarted();
        final Map<FormatKind, Integer> out = new EnumMap<>(FormatKind.class);
        for (FormatKind k : KINDS) {
            final int n = count(k);
            if (n > 0) {
                out.put(k, n);
            }
        }
        return out;
    }

    /** Role of the format run token starting here, or null; equal to {@link FormatIndex#roleAt}. */
    public FormatIndex.Role role() {
        checkStarted();
        if (part < 0) {
            return null;
        }
        return parts[part].roles.get(offset - starts[part]);
    }

    private void checkStarted() {
        if (!started) {
            throw new IllegalStateException("call advanceTo first");
        }
    }
}
