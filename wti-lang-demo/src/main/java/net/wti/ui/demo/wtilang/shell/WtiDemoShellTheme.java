package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.List.ListStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Disposable;
import net.wti.gdx.theme.raeleus.sgx.GdxThemeSgx;
import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.renderer.WtiDemoDocStyleFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Visual styles, surface drawables, and owned GPU texture lifecycle for the standalone
/// WTI-lang split demo shell.
///
/// Production desktop runs build an instance via {@link #fromSgx(GdxThemeSgx)} using the
/// existing SGX bitmap fonts and controls paired with a high-contrast light paper card for
/// rendered documents. Headless Spock specifications construct instances directly with
/// non-GL stub styles and an empty disposable list.
public final class WtiDemoShellTheme implements Disposable {

    public static final String APPEARANCE_PROPERTY = "wti.demo.appearance";

    private final boolean dark;
    private final LabelStyle ui;
    private final LabelStyle muted;
    private final LabelStyle badgeWorks;
    private final LabelStyle badgePartial;
    private final LabelStyle badgeUnsupported;
    private final LabelStyle source;
    private final LabelStyle heading;
    private final LabelStyle status;
    private final LabelStyle warning;
    private final SelectBoxStyle selectBox;
    private final ScrollPaneStyle scrollPane;
    private final TextButtonStyle button;
    private final TextFieldStyle editorField;
    private final Drawable panel;
    private final Drawable bar;
    private final Drawable paper;
    private final Drawable divider;
    private final Drawable overlayBackdrop;
    private final WtiDocStyle docStyle;
    private final List<Disposable> ownedDisposables;

    /// Constructs a theme from caller-provided styles without allocating any GL resources.
    public WtiDemoShellTheme(
            LabelStyle ui,
            LabelStyle muted,
            LabelStyle badgeWorks,
            LabelStyle badgePartial,
            LabelStyle badgeUnsupported,
            LabelStyle source,
            LabelStyle heading,
            LabelStyle status,
            LabelStyle warning,
            SelectBoxStyle selectBox,
            ScrollPaneStyle scrollPane,
            TextButtonStyle button,
            Drawable panel,
            Drawable bar,
            Drawable paper,
            Drawable divider,
            Drawable overlayBackdrop,
            WtiDocStyle docStyle,
            List<Disposable> ownedDisposables) {
        this(
                ui,
                muted,
                badgeWorks,
                badgePartial,
                badgeUnsupported,
                source,
                heading,
                status,
                warning,
                selectBox,
                scrollPane,
                button,
                defaultEditorFieldStyle(source, divider, panel, bar),
                panel,
                bar,
                paper,
                divider,
                overlayBackdrop,
                docStyle,
                ownedDisposables);
    }

    /// Constructs a theme with an explicit {@link TextFieldStyle} for the scoped M2 editor.
    public WtiDemoShellTheme(
            LabelStyle ui,
            LabelStyle muted,
            LabelStyle badgeWorks,
            LabelStyle badgePartial,
            LabelStyle badgeUnsupported,
            LabelStyle source,
            LabelStyle heading,
            LabelStyle status,
            LabelStyle warning,
            SelectBoxStyle selectBox,
            ScrollPaneStyle scrollPane,
            TextButtonStyle button,
            TextFieldStyle editorField,
            Drawable panel,
            Drawable bar,
            Drawable paper,
            Drawable divider,
            Drawable overlayBackdrop,
            WtiDocStyle docStyle,
            List<Disposable> ownedDisposables) {
        this(ui, muted, badgeWorks, badgePartial, badgeUnsupported, source, heading, status, warning,
                selectBox, scrollPane, button, editorField, panel, bar, paper, divider, overlayBackdrop,
                docStyle, ownedDisposables, false);
    }

    /// Explicit appearance for callers providing their own non-GL styles.
    public WtiDemoShellTheme(
            LabelStyle ui,
            LabelStyle muted,
            LabelStyle badgeWorks,
            LabelStyle badgePartial,
            LabelStyle badgeUnsupported,
            LabelStyle source,
            LabelStyle heading,
            LabelStyle status,
            LabelStyle warning,
            SelectBoxStyle selectBox,
            ScrollPaneStyle scrollPane,
            TextButtonStyle button,
            TextFieldStyle editorField,
            Drawable panel,
            Drawable bar,
            Drawable paper,
            Drawable divider,
            Drawable overlayBackdrop,
            WtiDocStyle docStyle,
            List<Disposable> ownedDisposables,
            boolean dark) {
        this.dark = dark;
        this.ui = requireNonNull(ui, "ui");
        this.muted = requireNonNull(muted, "muted");
        this.badgeWorks = requireNonNull(badgeWorks, "badgeWorks");
        this.badgePartial = requireNonNull(badgePartial, "badgePartial");
        this.badgeUnsupported = requireNonNull(badgeUnsupported, "badgeUnsupported");
        this.source = requireNonNull(source, "source");
        this.heading = requireNonNull(heading, "heading");
        this.status = requireNonNull(status, "status");
        this.warning = requireNonNull(warning, "warning");
        this.selectBox = requireNonNull(selectBox, "selectBox");
        this.scrollPane = requireNonNull(scrollPane, "scrollPane");
        this.button = requireNonNull(button, "button");
        this.editorField = requireNonNull(editorField, "editorField");
        this.panel = panel;
        this.bar = bar;
        this.paper = paper;
        this.divider = divider;
        this.overlayBackdrop = overlayBackdrop;
        this.docStyle = requireNonNull(docStyle, "docStyle");
        if (ownedDisposables == null || ownedDisposables.isEmpty()) {
            this.ownedDisposables = Collections.emptyList();
        } else {
            this.ownedDisposables = new ArrayList<Disposable>(ownedDisposables);
        }
    }

    private static TextFieldStyle defaultEditorFieldStyle(
            LabelStyle source,
            Drawable divider,
            Drawable panel,
            Drawable bar) {
        final TextFieldStyle style = new TextFieldStyle();
        if (source != null) {
            style.font = source.font;
            style.fontColor = source.fontColor == null ? Color.WHITE : new Color(source.fontColor);
        } else {
            style.fontColor = Color.WHITE;
        }
        style.cursor = divider;
        style.selection = bar;
        style.background = panel;
        return style;
    }

    /// Builds a desktop theme from an initialized {@link GdxThemeSgx} skin.
    ///
    /// Chrome surfaces match SGX's dark slate controls, while rendered documents sit on a
    /// light paper card so {@link net.wti.ui.components.wti.view.WtiDocPage}'s ink tints
    /// remain crisp and legible.
    public static WtiDemoShellTheme fromSgx(GdxThemeSgx sgx) {
        return fromSgx(sgx, false);
    }

    public static WtiDemoShellTheme fromSgx(GdxThemeSgx sgx, boolean dark) {
        requireNonNull(sgx, "sgx");
        final Skin skin = sgx.getSkin();

        final BitmapFont mediumFont = skin.getFont("medium");
        final BitmapFont bodyFont = skin.getFont("font");

        final Pixmap whitePixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        whitePixmap.setColor(Color.WHITE);
        whitePixmap.fill();
        final Texture whiteTexture = new Texture(whitePixmap);
        whitePixmap.dispose();
        final TextureRegionDrawable white = new TextureRegionDrawable(new TextureRegion(whiteTexture));

        final List<Disposable> disposables = new ArrayList<Disposable>(1);
        disposables.add(whiteTexture);

        // Dark slate chrome tuned for SGX controls and light-on-dark source text.
        final Drawable barDrawable = white.tint(new Color(0.11f, 0.14f, 0.18f, 1f));
        final Drawable panelDrawable = white.tint(new Color(0.14f, 0.17f, 0.22f, 1f));
        final Drawable dividerDrawable = white.tint(new Color(0.24f, 0.29f, 0.37f, 1f));
        final Drawable paperDrawable = white.tint(dark ? new Color(0x171F2DFF) : new Color(0.97f, 0.96f, 0.94f, 1f));
        final Drawable backdropDrawable = white.tint(new Color(0.05f, 0.07f, 0.10f, 0.62f));

        final Drawable badgeWorksBg = white.tint(new Color(0.14f, 0.37f, 0.24f, 1f));
        final Drawable badgePartialBg = white.tint(new Color(0.50f, 0.33f, 0.10f, 1f));
        final Drawable badgeUnsupportedBg = white.tint(new Color(0.49f, 0.17f, 0.17f, 1f));
        final Drawable warningBg = white.tint(new Color(0.32f, 0.22f, 0.11f, 1f));

        // Promote chrome/status off 14px smallFont to 17px mediumFont, and source/editor/headings to 20px bodyFont.
        final LabelStyle uiStyle = new LabelStyle(mediumFont, new Color(0.84f, 0.89f, 0.96f, 1f));
        final LabelStyle mutedStyle = new LabelStyle(mediumFont, new Color(0.60f, 0.68f, 0.78f, 1f));
        final LabelStyle headingStyle = new LabelStyle(bodyFont, new Color(0.94f, 0.96f, 0.99f, 1f));
        final LabelStyle statusStyle = new LabelStyle(mediumFont, new Color(0.75f, 0.84f, 0.96f, 1f));
        final LabelStyle sourceStyle = new LabelStyle(bodyFont, new Color(0.91f, 0.94f, 0.98f, 1f));

        final LabelStyle badgeWorksStyle = new LabelStyle(mediumFont, new Color(0.86f, 0.98f, 0.90f, 1f));
        badgeWorksStyle.background = badgeWorksBg;
        final LabelStyle badgePartialStyle = new LabelStyle(mediumFont, new Color(1.00f, 0.93f, 0.76f, 1f));
        badgePartialStyle.background = badgePartialBg;
        final LabelStyle badgeUnsupportedStyle = new LabelStyle(mediumFont, new Color(1.00f, 0.86f, 0.86f, 1f));
        badgeUnsupportedStyle.background = badgeUnsupportedBg;

        final LabelStyle warningStyle = new LabelStyle(mediumFont, new Color(1.00f, 0.89f, 0.68f, 1f));
        warningStyle.background = warningBg;

        // Deep-copy SelectBoxStyle and its nested ListStyle so skin-owned styles are never mutated.
        final SelectBoxStyle selectBoxStyle = new SelectBoxStyle(
                skin.get("default", SelectBoxStyle.class));
        selectBoxStyle.font = mediumFont;
        selectBoxStyle.listStyle = new ListStyle(selectBoxStyle.listStyle);
        selectBoxStyle.listStyle.font = mediumFont;
        // Use the background-free ScrollPane style so our explicit surface colors remain visible.
        final ScrollPaneStyle scrollPaneStyle = new ScrollPaneStyle(
                skin.get("no-bg", ScrollPaneStyle.class));
        final TextButtonStyle buttonStyle = new TextButtonStyle(
                skin.get("default", TextButtonStyle.class));
        buttonStyle.font = mediumFont;

        final Drawable editorBg = white.tint(new Color(0.10f, 0.13f, 0.17f, 1f));
        editorBg.setLeftWidth(8f);
        editorBg.setRightWidth(8f);
        editorBg.setTopHeight(8f);
        editorBg.setBottomHeight(8f);
        final Drawable editorCursor = white.tint(new Color(0.92f, 0.96f, 1.00f, 1f));
        editorCursor.setMinWidth(2f);
        final Drawable editorSelection = white.tint(new Color(0.22f, 0.45f, 0.78f, 0.55f));
        final TextFieldStyle editorFieldStyle = new TextFieldStyle(
                bodyFont,
                new Color(0.95f, 0.97f, 1.00f, 1f),
                editorCursor,
                editorSelection,
                editorBg);

        final WtiDocStyle docStyle = WtiDemoDocStyleFactory.create(
                new LabelStyle(bodyFont, Color.WHITE),
                mediumFont,
                white.tint(dark ? new Color(0x899DB7FF) : new Color(0.68f, 0.70f, 0.74f, 1f)),
                1.5f,
                dark);

        return new WtiDemoShellTheme(
                uiStyle,
                mutedStyle,
                badgeWorksStyle,
                badgePartialStyle,
                badgeUnsupportedStyle,
                sourceStyle,
                headingStyle,
                statusStyle,
                warningStyle,
                selectBoxStyle,
                scrollPaneStyle,
                buttonStyle,
                editorFieldStyle,
                panelDrawable,
                barDrawable,
                paperDrawable,
                dividerDrawable,
                backdropDrawable,
                docStyle,
                disposables,
                dark);
    }

    public static boolean isDarkPreference(String value) {
        return value != null && "dark".equalsIgnoreCase(value.trim());
    }

    public boolean isDark() {
        return dark;
    }

    public LabelStyle getUi() {
        return ui;
    }

    public LabelStyle getMuted() {
        return muted;
    }

    public LabelStyle getBadgeWorks() {
        return badgeWorks;
    }

    public LabelStyle getBadgePartial() {
        return badgePartial;
    }

    public LabelStyle getBadgeUnsupported() {
        return badgeUnsupported;
    }

    public LabelStyle getSource() {
        return source;
    }

    public LabelStyle getHeading() {
        return heading;
    }

    public LabelStyle getStatus() {
        return status;
    }

    public LabelStyle getWarning() {
        return warning;
    }

    public SelectBoxStyle getSelectBox() {
        return selectBox;
    }

    public ScrollPaneStyle getScrollPane() {
        return scrollPane;
    }

    public TextButtonStyle getButton() {
        return button;
    }

    public TextFieldStyle getEditorField() {
        return editorField;
    }

    public Drawable getPanel() {
        return panel;
    }

    public Drawable getBar() {
        return bar;
    }

    public Drawable getPaper() {
        return paper;
    }

    public Drawable getDivider() {
        return divider;
    }

    public Drawable getOverlayBackdrop() {
        return overlayBackdrop;
    }

    public WtiDocStyle getDocStyle() {
        return docStyle;
    }

    /// Disposes any GPU resources created by {@link #fromSgx(GdxThemeSgx)}. Safe to call more
    /// than once and a no-op when no owned resources were supplied.
    @Override
    public void dispose() {
        for (int i = 0; i < ownedDisposables.size(); i++) {
            final Disposable disposable = ownedDisposables.get(i);
            if (disposable != null) {
                disposable.dispose();
            }
        }
        ownedDisposables.clear();
    }

    private static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return value;
    }
}
