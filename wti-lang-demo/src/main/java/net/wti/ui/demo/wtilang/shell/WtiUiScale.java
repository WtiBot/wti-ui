package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.utils.viewport.ScreenViewport;

/// Pure HiDPI display-scale and user-zoom model for the standalone WTI-lang demo.
///
/// Combines automatic display-density detection (avoiding double-scaling on Wayland/HiDPI
/// backends where `backBufferScale > 1`) with an optional `-Dwti.demo.uiScale=<factor>`
/// override and live stepped zoom (`A-`, `100%`, `A+` / `Ctrl+-`, `Ctrl+0`, `Ctrl+=`).
public final class WtiUiScale {

    /// JVM system property allowing explicit override of the base UI scale factor.
    public static final String UI_SCALE_PROPERTY = "wti.demo.uiScale";

    /// Minimum allowed interactive zoom multiplier.
    public static final float MIN_ZOOM = 0.75f;

    /// Maximum allowed interactive zoom multiplier.
    public static final float MAX_ZOOM = 2.50f;

    /// Default interactive zoom multiplier.
    public static final float DEFAULT_ZOOM = 1.00f;

    /// Lower bound on the combined effective UI scale factor.
    public static final float MIN_EFFECTIVE_SCALE = 0.75f;

    /// Upper bound on the combined effective UI scale factor.
    public static final float MAX_EFFECTIVE_SCALE = 4.00f;

    private static final float[] ZOOM_STEPS = {
            0.75f, 0.90f, 1.00f, 1.15f, 1.25f, 1.50f, 1.75f, 2.00f, 2.25f, 2.50f
    };
    private static final float STEP_EPSILON = 0.001f;
    private static final int DEFAULT_WINDOW_WIDTH = 1280;
    private static final int DEFAULT_WINDOW_HEIGHT = 820;

    private final float explicitOverride;
    private float displayScale = 1.0f;
    private float userZoom = DEFAULT_ZOOM;

    /// Creates a scale model with no explicit override (auto-detects display density).
    public WtiUiScale() {
        this(Float.NaN);
    }

    /// Creates a scale model with an optional explicit base scale override.
    ///
    /// Pass `Float.NaN` to use automatic display-density detection.
    public WtiUiScale(float explicitOverride) {
        if (Float.isFinite(explicitOverride)) {
            if (explicitOverride <= 0f) {
                throw new IllegalArgumentException("explicitOverride must be > 0, got " + explicitOverride);
            }
            this.explicitOverride = clamp(explicitOverride, MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE);
        } else {
            this.explicitOverride = Float.NaN;
        }
    }

    /// Creates a scale model configured from the {@value #UI_SCALE_PROPERTY} system property.
    public static WtiUiScale fromSystemProperty() {
        return new WtiUiScale(parseScaleOverride(System.getProperty(UI_SCALE_PROPERTY)));
    }

    /// Parses an optional base UI scale override string.
    ///
    /// @return `Float.NaN` when null/blank, or the parsed value clamped to
    ///         `[MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE]`
    /// @throws IllegalArgumentException when non-blank and invalid, non-finite, or `<= 0`
    public static float parseScaleOverride(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Float.NaN;
        }
        final String trimmed = raw.trim();
        final float parsed;
        try {
            parsed = Float.parseFloat(trimmed);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid " + UI_SCALE_PROPERTY + " value: " + raw, ex);
        }
        if (!Float.isFinite(parsed) || parsed <= 0f) {
            throw new IllegalArgumentException("Invalid " + UI_SCALE_PROPERTY + " value: " + raw);
        }
        return clamp(parsed, MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE);
    }

    /// Computes a safe automatic UI scale from LibGDX density and back-buffer scale metrics.
    ///
    /// Never shrinks below `1.0f` on 96 DPI / Xvfb displays, and divides by `backBufferScale`
    /// when `backBufferScale > 1f` to avoid double-scaling under logical HiDPI backends.
    public static float detectDisplayScale(float density, float backBufferScale) {
        if (!Float.isFinite(density) || density <= 0f) {
            return 1.0f;
        }
        final float safeBackBuffer = (Float.isFinite(backBufferScale) && backBufferScale > 0f)
                ? backBufferScale
                : 1.0f;
        final float effective = safeBackBuffer > 1f ? (density / safeBackBuffer) : density;
        return clamp(effective, 1.0f, 3.0f);
    }

    /// Computes a comfortable initial window size for the detected primary monitor mode.
    ///
    /// Returns `{1280, 820}` when monitor dimensions are unavailable or non-positive.
    public static int[] computeInitialWindowSize(int monitorWidth, int monitorHeight) {
        if (monitorWidth <= 0 || monitorHeight <= 0) {
            return new int[]{DEFAULT_WINDOW_WIDTH, DEFAULT_WINDOW_HEIGHT};
        }
        final int width = monitorWidth <= DEFAULT_WINDOW_WIDTH
                ? Math.min(DEFAULT_WINDOW_WIDTH, monitorWidth)
                : Math.min(Math.min(2200, Math.max(DEFAULT_WINDOW_WIDTH, Math.round(monitorWidth * 0.80f))),
                        Math.max(DEFAULT_WINDOW_WIDTH, monitorWidth - 80));
        final int height = monitorHeight <= DEFAULT_WINDOW_HEIGHT
                ? Math.min(DEFAULT_WINDOW_HEIGHT, monitorHeight)
                : Math.min(Math.min(1400, Math.max(DEFAULT_WINDOW_HEIGHT, Math.round(monitorHeight * 0.84f))),
                        Math.max(DEFAULT_WINDOW_HEIGHT, monitorHeight - 100));
        return new int[]{width, height};
    }

    /// Updates the detected display scale from current graphics metrics.
    public void updateDisplayMetrics(float density, float backBufferScale) {
        this.displayScale = detectDisplayScale(density, backBufferScale);
    }

    /// Advances interactive zoom to the next larger preset step.
    ///
    /// @return true if the zoom value changed
    public boolean zoomIn() {
        for (int i = 0; i < ZOOM_STEPS.length; i++) {
            final float step = ZOOM_STEPS[i];
            if (step > userZoom + STEP_EPSILON) {
                userZoom = clamp(step, MIN_ZOOM, MAX_ZOOM);
                return true;
            }
        }
        return false;
    }

    /// Steps interactive zoom down to the next smaller preset step.
    ///
    /// @return true if the zoom value changed
    public boolean zoomOut() {
        for (int i = ZOOM_STEPS.length - 1; i >= 0; i--) {
            final float step = ZOOM_STEPS[i];
            if (step < userZoom - STEP_EPSILON) {
                userZoom = clamp(step, MIN_ZOOM, MAX_ZOOM);
                return true;
            }
        }
        return false;
    }

    /// Resets interactive zoom back to {@value #DEFAULT_ZOOM}.
    ///
    /// @return true if the zoom value changed
    public boolean resetZoom() {
        if (Math.abs(userZoom - DEFAULT_ZOOM) <= STEP_EPSILON) {
            userZoom = DEFAULT_ZOOM;
            return false;
        }
        userZoom = DEFAULT_ZOOM;
        return true;
    }

    /// @return auto-detected display scale factor
    public float getDisplayScale() {
        return displayScale;
    }

    /// @return interactive user zoom multiplier
    public float getUserZoom() {
        return userZoom;
    }

    /// @return true when an explicit base scale override was supplied
    public boolean hasExplicitOverride() {
        return Float.isFinite(explicitOverride);
    }

    /// @return combined effective scale factor clamped to `[MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE]`
    public float getEffectiveScale() {
        final float base = hasExplicitOverride() ? explicitOverride : displayScale;
        return clamp(base * userZoom, MIN_EFFECTIVE_SCALE, MAX_EFFECTIVE_SCALE);
    }

    /// @return `ScreenViewport` `unitsPerPixel` value matching the current effective scale
    public float getUnitsPerPixel() {
        return 1.0f / getEffectiveScale();
    }

    /// @return compact rounded percentage label such as `"100%"` or `"175%"`
    public String formatPercentLabel() {
        return Math.round(getEffectiveScale() * 100f) + "%";
    }

    /// Applies the current effective scale to `viewport`, updating bounds when dimensions are positive.
    public void applyTo(ScreenViewport viewport, int screenWidth, int screenHeight) {
        if (viewport == null) {
            return;
        }
        viewport.setUnitsPerPixel(getUnitsPerPixel());
        if (screenWidth > 0 && screenHeight > 0) {
            viewport.update(screenWidth, screenHeight, true);
        }
    }

    private static float clamp(float value, float min, float max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
