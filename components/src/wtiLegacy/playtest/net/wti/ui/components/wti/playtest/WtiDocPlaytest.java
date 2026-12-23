package net.wti.ui.components.wti.playtest;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Stack;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource;
import net.wti.ui.components.wti.view.WtiDocListener;
import net.wti.ui.components.wti.view.WtiDocPage;
import net.wti.ui.components.wti.view.WtiDocStyle;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/// Desktop playtest of the wti-lang viewer (WTI-UI-01.1 step 8, round 2): opens the WTI-UI-01
/// fixtures, or any `.wti` file passed on the command line or dropped on the window, in
/// {@link WtiDocPage} through today's parser.
///
/// Controls: `‹ ›` (or Left and Right) switch documents; Phone, Tablet and Fit (or 1, 2, 3)
/// set the page width; Esc closes a peek. A file opened from disk reloads when it changes.
/// Links and separate `[x]` embeds are host events: links show in the status line, and a
/// separate embed opens in a simple peek until the page rail (step 7) exists.
///
/// Not the product: a harness for James to judge the page by eye.
public final class WtiDocPlaytest extends ApplicationAdapter {

    private static final String[] BUNDLED = {"embeds", "m1-comparison", "arrows", "intent", "m1-malformed"};
    private static final float PHONE = 360f, TABLET = 600f;

    /// One document in the picker: its name, and where its text comes from.
    private static final class Entry {
        final String name;
        final File file;
        String text;
        long modified;

        Entry(String name, File file, String text) {
            this.name = name;
            this.file = file;
            this.text = text;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<String> args;
    private final WtiLegacyDocSource source = new WtiLegacyDocSource();
    private Stage stage;
    private WtiDocStyle style;
    private WtiDocPage page;
    private Container<WtiDocPage> pageBox;
    private ScrollPane scroll;
    private Table peek;
    private Label title, status;
    private TextButton.TextButtonStyle buttonStyle, buttonOnStyle;
    private TextButton phone, tablet, fit;
    private float pageWidth = PHONE;
    private int current;
    private float reloadClock;
    private Drawable white;

    private WtiDocPlaytest(List<String> args) {
        this.args = args;
    }

    public static void main(String[] argv) {
        final List<String> args = new ArrayList<>();
        for (String a : argv) {
            args.add(a);
        }
        final WtiDocPlaytest app = new WtiDocPlaytest(args);
        final Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("wti-lang viewer playtest, round 2");
        config.setWindowedMode(520, 900);
        config.setResizable(true);
        config.disableAudio(true);
        config.useVsync(true);
        config.setForegroundFPS(60);
        config.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public void filesDropped(String[] files) {
                app.openFiles(files);
            }
        });
        new Lwjgl3Application(app, config);
    }

    @Override
    public void create() {
        stage = new Stage(new ScreenViewport());
        final Pixmap px = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        px.setColor(Color.WHITE);
        px.fill();
        white = new TextureRegionDrawable(new TextureRegion(new Texture(px)));
        px.dispose();

        final BitmapFont regular = font("Carlito-Regular.ttf", 19);
        final Label.LabelStyle text = new Label.LabelStyle(regular, new Color(0.13f, 0.13f, 0.13f, 1f));
        style = new WtiDocStyle(text);
        style.bold = new Label.LabelStyle(font("Carlito-Bold.ttf", 19), text.fontColor);
        style.italic = new Label.LabelStyle(font("Carlito-Italic.ttf", 19), text.fontColor);
        style.boldItalic = new Label.LabelStyle(font("Carlito-BoldItalic.ttf", 19), text.fontColor);
        style.code = new Label.LabelStyle(font("DejaVuSansMono.ttf", 16), new Color(0.47f, 0.33f, 0.28f, 1f));
        style.rule = ((TextureRegionDrawable) white).tint(new Color(0.72f, 0.72f, 0.72f, 1f));
        // Carlito's space is narrow at reading sizes once FreeType hints it; widen word gaps a little.
        style.wordSpacing = 2f;
        style.indent = 18f;
        style.rowGap = 3f;
        style.sectionGap = 12f;

        final BitmapFont ui = font("Carlito-Regular.ttf", 17);
        buttonStyle = new TextButton.TextButtonStyle(((TextureRegionDrawable) white).tint(new Color(0.9f, 0.9f, 0.9f, 1f)),
            ((TextureRegionDrawable) white).tint(new Color(0.78f, 0.78f, 0.78f, 1f)), null, ui);
        buttonStyle.fontColor = new Color(0.15f, 0.15f, 0.15f, 1f);
        buttonOnStyle = new TextButton.TextButtonStyle(buttonStyle);
        buttonOnStyle.up = ((TextureRegionDrawable) white).tint(new Color(0.08f, 0.4f, 0.75f, 1f));
        buttonOnStyle.fontColor = Color.WHITE;

        loadEntries();
        build(ui);
        show(0);

        final InputMultiplexer input = new InputMultiplexer(new InputAdapter() {
            @Override
            public boolean keyDown(int key) {
                return onKey(key);
            }
        }, stage);
        Gdx.input.setInputProcessor(input);
    }

    private BitmapFont font(String file, int size) {
        final FreeTypeFontGenerator gen = new FreeTypeFontGenerator(Gdx.files.classpath("wti-playtest/fonts/" + file));
        final FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = size;
        p.characters = FreeTypeFontGenerator.DEFAULT_CHARS + "\u00d7\u2022\u2039\u203a\u2026\u2013\u2014\u201c\u201d\u2018\u2019\u2190\u2192";
        p.minFilter = Texture.TextureFilter.Linear;
        p.magFilter = Texture.TextureFilter.Linear;
        final BitmapFont f = gen.generateFont(p);
        gen.dispose();
        return f;
    }

    private void loadEntries() {
        for (String a : args) {
            addPath(new File(a));
        }
        for (String name : BUNDLED) {
            final String text = resource("wti-playtest/fixtures/" + name + ".wti");
            if (text != null) {
                entries.add(new Entry(name + ".wti (bundled)", null, text));
            }
        }
    }

    private void addPath(File f) {
        if (f.isDirectory()) {
            final File[] files = f.listFiles();
            if (files != null) {
                for (File c : files) {
                    if (c.getName().endsWith(".wti")) {
                        addPath(c);
                    }
                }
            }
        } else if (f.isFile()) {
            final Entry e = new Entry(f.getName(), f, null);
            read(e);
            entries.add(e);
        }
    }

    private static void read(Entry e) {
        try {
            e.text = new String(Files.readAllBytes(e.file.toPath()), StandardCharsets.UTF_8);
            e.modified = e.file.lastModified();
        } catch (Exception ex) {
            e.text = "Couldn't read " + e.file + ": " + ex.getMessage();
        }
    }

    private static String resource(String path) {
        try (InputStream in = WtiDocPlaytest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            final StringBuilder b = new StringBuilder();
            final BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            final char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) > 0) {
                b.append(buf, 0, n);
            }
            return b.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void build(BitmapFont ui) {
        final Label.LabelStyle uiLabel = new Label.LabelStyle(ui, new Color(0.15f, 0.15f, 0.15f, 1f));
        final Label.LabelStyle statusStyle = new Label.LabelStyle(ui, new Color(0.35f, 0.35f, 0.35f, 1f));

        page = new WtiDocPage(style, new WtiDocListener() {
            @Override
            public void linkOpened(WtiDocLink link) {
                status.setText("Link to \u201c" + link.getTarget() + "\u201d: the app would open it here.");
            }

            @Override
            public void separateEmbedOpened(WtiDocEmbed embed) {
                openPeek(embed);
            }
        });
        page.pad(16);
        pageBox = new Container<>(page);
        pageBox.top().background(white);
        pageBox.fillX();
        final Table centered = new Table();
        centered.top();
        centered.add(pageBox).top().padTop(10).padBottom(10);
        scroll = new ScrollPane(centered);
        scroll.setScrollingDisabled(true, false);
        scroll.setFadeScrollBars(false);
        scroll.setOverscroll(false, false);

        final TextButton prev = button("\u2039", new Runnable() {
            @Override
            public void run() {
                show(current - 1);
            }
        });
        final TextButton next = button("\u203a", new Runnable() {
            @Override
            public void run() {
                show(current + 1);
            }
        });
        title = new Label("", uiLabel);
        title.setEllipsis(true);
        title.setAlignment(Align.center);
        phone = button("Phone", widthAction(PHONE));
        tablet = button("Tablet", widthAction(TABLET));
        fit = button("Fit", widthAction(0));

        final Table bar = new Table();
        bar.setBackground(((TextureRegionDrawable) white).tint(new Color(0.97f, 0.97f, 0.97f, 1f)));
        bar.pad(6);
        bar.add(prev).width(40).height(34);
        bar.add(title).growX().minWidth(0).padLeft(6).padRight(6);
        bar.add(next).width(40).height(34).row();
        final Table widths = new Table();
        widths.add(phone).height(30).growX().pad(2);
        widths.add(tablet).height(30).growX().pad(2);
        widths.add(fit).height(30).growX().pad(2);
        bar.add(widths).colspan(3).growX().padTop(4);

        status = new Label("Drop a .wti file on this window to open it.", statusStyle);
        status.setWrap(true);

        peek = new Table();
        peek.setVisible(false);

        final Stack middle = new Stack();
        middle.add(scroll);
        middle.add(peek);

        final Table root = new Table();
        root.setFillParent(true);
        root.setBackground(((TextureRegionDrawable) white).tint(new Color(0.86f, 0.87f, 0.89f, 1f)));
        root.add(bar).growX().row();
        root.add(middle).grow().row();
        root.add(status).growX().pad(6, 10, 8, 10);
        stage.addActor(root);
        stage.setScrollFocus(scroll);
        setWidth(PHONE);
    }

    private TextButton button(String text, final Runnable action) {
        final TextButton b = new TextButton(text, buttonStyle);
        b.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return b;
    }

    private Runnable widthAction(final float w) {
        return new Runnable() {
            @Override
            public void run() {
                setWidth(w);
            }
        };
    }

    private void setWidth(float w) {
        pageWidth = w;
        phone.setStyle(w == PHONE ? buttonOnStyle : buttonStyle);
        tablet.setStyle(w == TABLET ? buttonOnStyle : buttonStyle);
        fit.setStyle(w == 0 ? buttonOnStyle : buttonStyle);
        applyWidth();
    }

    private void applyWidth() {
        final float available = Math.max(200, stage.getViewport().getWorldWidth() - 20);
        final float w = pageWidth == 0 ? available : Math.min(pageWidth, available);
        pageBox.width(w);
        pageBox.invalidateHierarchy();
    }

    private void show(int index) {
        if (entries.isEmpty()) {
            return;
        }
        closePeek();
        current = (index % entries.size() + entries.size()) % entries.size();
        final Entry e = entries.get(current);
        title.setText((current + 1) + "/" + entries.size() + "  " + e.name);
        render(e);
        scroll.setScrollY(0);
    }

    private void render(Entry e) {
        final String revision = e.name + "@" + (e.file == null ? "bundled" : String.valueOf(e.modified));
        final WtiDocResult result = source.parse(revision, e.text);
        page.show(result, e.text);
        status.setText(result.isSuccess() ? "Parsed by today's parser." : "Today's parser rejected it at line "
            + result.getFailure().getLine() + ", so it's shown as written.");
    }

    private void openPeek(WtiDocEmbed embed) {
        final WtiDocPage body = new WtiDocPage(style, new WtiDocListener() {
            @Override
            public void linkOpened(WtiDocLink link) {
                status.setText("Link to \u201c" + link.getTarget() + "\u201d: the app would open it here.");
            }

            @Override
            public void separateEmbedOpened(WtiDocEmbed inner) {
                openPeek(inner);
            }
        });
        body.pad(14);
        body.setDocument(new WtiDoc(page.getDocument().getRevision() + "#" + embed.getAddress(), embed.getBody()));
        final Label.LabelStyle head = new Label.LabelStyle(style.bold);
        final Table card = new Table();
        card.setBackground(white);
        final Label name = new Label(embed.getLabel() + (embed.isSmall() ? "  (peek)" : "  (page)"), head);
        name.setEllipsis(true);
        card.add(name).growX().minWidth(0).pad(10, 14, 4, 6);
        card.add(button("Close", new Runnable() {
            @Override
            public void run() {
                closePeek();
            }
        })).height(30).pad(8).row();
        final ScrollPane inner = new ScrollPane(body);
        inner.setScrollingDisabled(true, false);
        card.add(inner).colspan(2).grow();
        peek.clearChildren();
        peek.setBackground(((TextureRegionDrawable) white).tint(new Color(0f, 0f, 0f, 0.25f)));
        final float w = Math.min(pageWidth == 0 ? 10000 : pageWidth, stage.getViewport().getWorldWidth() - 20);
        peek.add(card).width(w).height(Math.min(stage.getViewport().getWorldHeight() * 0.7f, 520)).expand().bottom();
        peek.setVisible(true);
        status.setText("Separate embed \u201c" + embed.getLabel() + "\u201d: a peek until the page rail lands. Esc closes it.");
    }

    private void closePeek() {
        if (peek != null) {
            peek.setVisible(false);
            peek.clearChildren();
        }
    }

    private boolean onKey(int key) {
        if (key == Input.Keys.LEFT) {
            show(current - 1);
        } else if (key == Input.Keys.RIGHT) {
            show(current + 1);
        } else if (key == Input.Keys.NUM_1) {
            setWidth(PHONE);
        } else if (key == Input.Keys.NUM_2) {
            setWidth(TABLET);
        } else if (key == Input.Keys.NUM_3) {
            setWidth(0);
        } else if (key == Input.Keys.ESCAPE && peek.isVisible()) {
            closePeek();
        } else {
            return false;
        }
        return true;
    }

    void openFiles(String[] files) {
        Gdx.app.postRunnable(new Runnable() {
            @Override
            public void run() {
                final int before = entries.size();
                for (String f : files) {
                    addPath(new File(f));
                }
                if (entries.size() > before) {
                    // Newly opened files go first in the list order shown; jump to the first.
                    show(before);
                }
            }
        });
    }

    @Override
    public void render() {
        final float delta = Gdx.graphics.getDeltaTime();
        reloadClock += delta;
        if (reloadClock > 1f && !entries.isEmpty()) {
            reloadClock = 0;
            final Entry e = entries.get(current);
            if (e.file != null && e.file.lastModified() != e.modified) {
                read(e);
                render(e);
                status.setText("Reloaded " + e.name + " after it changed on disk.");
            }
        }
        Gdx.gl.glClearColor(0.86f, 0.87f, 0.89f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        applyWidth();
    }

    @Override
    public void dispose() {
        stage.dispose();
    }
}
