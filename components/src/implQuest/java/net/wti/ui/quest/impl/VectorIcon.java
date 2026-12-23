package net.wti.ui.quest.impl;

import java.util.ArrayList;
import java.util.List;

/**
 * SVG path data drawn as antialiased strokes with round ends, at exactly the pixels it will be shown with.
 * It needs neither an SVG library nor a graphics context, and knows only what stroke icons use: M L H V C A Z.
 */
final class VectorIcon {
    private static final int CURVE_STEPS = 24;
    /** Each line is a run of x, y pairs. */
    private final List<float[]> lines = new ArrayList<>();
    private final float grid, stroke;
    private String path;
    private int at;

    VectorIcon(final float grid, final float stroke, final String... paths) {
        this.grid = grid;
        this.stroke = stroke;
        for (final String each : paths) read(each);
        path = null;
    }

    /** How much of each pixel the icon covers, from 0 to 1, row by row from the top. */
    float[] cover(final int size) {
        final float[] result = new float[size * size];
        final float unit = grid / size, half = stroke / 2 / unit;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                final float distance = distance((x + .5f) * unit, (y + .5f) * unit) / unit;
                result[y * size + x] = Math.max(0, Math.min(1, half - distance + .5f));
            }
        }
        return result;
    }

    private float distance(final float x, final float y) {
        float best = Float.MAX_VALUE;
        for (final float[] line : lines) {
            for (int i = 0; i + 3 < line.length; i += 2) {
                final float dx = line[i + 2] - line[i], dy = line[i + 3] - line[i + 1];
                final float length = dx * dx + dy * dy;
                final float t = length == 0 ? 0
                        : Math.max(0, Math.min(1, ((x - line[i]) * dx + (y - line[i + 1]) * dy) / length));
                best = Math.min(best, (float) Math.hypot(x - line[i] - t * dx, y - line[i + 1] - t * dy));
            }
        }
        return best;
    }

    private void read(final String value) {
        path = value;
        at = 0;
        List<Float> line = new ArrayList<>();
        float x = 0, y = 0, startX = 0, startY = 0;
        char command = 0;
        while (skip()) {
            if (Character.isLetter(path.charAt(at))) command = path.charAt(at++);
            final boolean relative = Character.isLowerCase(command);
            final float fromX = relative ? x : 0, fromY = relative ? y : 0;
            switch (Character.toUpperCase(command)) {
                case 'M':
                    end(line);
                    line = new ArrayList<>();
                    startX = x = fromX + number();
                    startY = y = fromY + number();
                    point(line, x, y);
                    // Further pairs after a move are lines.
                    command = relative ? 'l' : 'L';
                    break;
                case 'L':
                    x = fromX + number();
                    y = fromY + number();
                    point(line, x, y);
                    break;
                case 'H':
                    x = fromX + number();
                    point(line, x, y);
                    break;
                case 'V':
                    y = fromY + number();
                    point(line, x, y);
                    break;
                case 'C': {
                    final float ax = fromX + number(), ay = fromY + number();
                    final float bx = fromX + number(), by = fromY + number();
                    final float endX = fromX + number(), endY = fromY + number();
                    for (int i = 1; i <= CURVE_STEPS; i++) {
                        final float t = i / (float) CURVE_STEPS, s = 1 - t;
                        point(line, s * s * s * x + 3 * s * s * t * ax + 3 * s * t * t * bx + t * t * t * endX,
                                s * s * s * y + 3 * s * s * t * ay + 3 * s * t * t * by + t * t * t * endY);
                    }
                    x = endX;
                    y = endY;
                    break;
                }
                case 'A': {
                    final float rx = number(), ry = number(), turn = number();
                    final boolean large = flag(), sweep = flag();
                    final float endX = fromX + number(), endY = fromY + number();
                    arc(line, x, y, rx, ry, turn, large, sweep, endX, endY);
                    x = endX;
                    y = endY;
                    break;
                }
                case 'Z':
                    x = startX;
                    y = startY;
                    point(line, x, y);
                    break;
                default:
                    throw new IllegalArgumentException("Unsupported path command " + command + " in " + path);
            }
        }
        end(line);
    }

    /** From end points to a center, as in the SVG 1.1 implementation notes, F.6.5. */
    private static void arc(final List<Float> line, final float x, final float y, final float width, final float height,
                            final float turn, final boolean large, final boolean sweep, final float endX, final float endY) {
        final double cos = Math.cos(Math.toRadians(turn)), sin = Math.sin(Math.toRadians(turn));
        final double hx = (x - endX) / 2d, hy = (y - endY) / 2d;
        final double px = cos * hx + sin * hy, py = cos * hy - sin * hx;
        double rx = Math.abs(width), ry = Math.abs(height);
        if (rx == 0 || ry == 0 || px == 0 && py == 0) {
            point(line, endX, endY);
            return;
        }
        final double reach = px * px / (rx * rx) + py * py / (ry * ry);
        if (reach > 1) {
            rx *= Math.sqrt(reach);
            ry *= Math.sqrt(reach);
        }
        final double under = rx * rx * py * py + ry * ry * px * px;
        final double scale = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, (rx * rx * ry * ry - under) / under));
        final double qx = scale * rx * py / ry, qy = -scale * ry * px / rx;
        final double centerX = cos * qx - sin * qy + (x + endX) / 2d, centerY = sin * qx + cos * qy + (y + endY) / 2d;
        final double from = Math.atan2((py - qy) / ry, (px - qx) / rx);
        double sweepBy = Math.atan2((-py - qy) / ry, (-px - qx) / rx) - from;
        if (sweep && sweepBy < 0) sweepBy += 2 * Math.PI;
        else if (!sweep && sweepBy > 0) sweepBy -= 2 * Math.PI;
        for (int i = 1; i < CURVE_STEPS; i++) {
            final double angle = from + sweepBy * i / CURVE_STEPS;
            final double ex = rx * Math.cos(angle), ey = ry * Math.sin(angle);
            point(line, (float) (centerX + cos * ex - sin * ey), (float) (centerY + sin * ex + cos * ey));
        }
        point(line, endX, endY);
    }

    private static void point(final List<Float> line, final float x, final float y) {
        line.add(x);
        line.add(y);
    }

    private void end(final List<Float> line) {
        if (line.size() < 4) return;
        final float[] copy = new float[line.size()];
        for (int i = 0; i < copy.length; i++) copy[i] = line.get(i);
        lines.add(copy);
    }

    /** False at the end of the path. */
    private boolean skip() {
        while (at < path.length() && (path.charAt(at) == ' ' || path.charAt(at) == ',')) at++;
        return at < path.length();
    }

    /** Flags are single digits and may touch what follows. */
    private boolean flag() {
        skip();
        return path.charAt(at++) == '1';
    }

    /** A sign or a second dot also starts the next number. */
    private float number() {
        skip();
        final int from = at;
        boolean dot = false;
        while (at < path.length()) {
            final char next = path.charAt(at);
            if (next == '.' && !dot) dot = true;
            else if (!Character.isDigit(next) && !(at == from && (next == '-' || next == '+'))) break;
            at++;
        }
        return Float.parseFloat(path.substring(from, at));
    }
}
