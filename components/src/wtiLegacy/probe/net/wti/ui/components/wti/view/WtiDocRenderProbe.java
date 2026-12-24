package net.wti.ui.components.wti.view;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocSection;
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/// Headless check of {@link WtiDocPage} on today's parser: parses a `.wti` file, lays the page
/// out at a width, checks that no word passes the right edge, and writes a PNG so a person can
/// look at it (glyphs are copied from libGDX's bundled font page; the headless backend has no
/// GL). Not part of the component; a probe for agents and reviewers.
///
/// Args: `<file.wti> <width px> <out.png> [open]` (`open` expands every inline embed)
public final class WtiDocRenderProbe extends ApplicationAdapter {

    private final String file;
    private final int width;
    private final String png;
    private final boolean openAll;
    private volatile int exit;

    private WtiDocRenderProbe(String file, int width, String png, boolean openAll) {
        this.file = file;
        this.width = width;
        this.png = png;
        this.openAll = openAll;
    }

    public static void main(String[] args) throws Exception {
        final WtiDocRenderProbe probe = new WtiDocRenderProbe(args[0], Integer.parseInt(args[1]), args[2],
            args.length > 3 && "open".equals(args[3]));
        final HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        config.updatesPerSecond = -1;
        new HeadlessApplication(probe, config);
        while (probe.exit == 0) {
            Thread.sleep(20);
        }
        System.exit(probe.exit == 1 ? 0 : 1);
    }

    @Override
    public void create() {
        try {
            final com.badlogic.gdx.graphics.GL20 gl = (com.badlogic.gdx.graphics.GL20) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {com.badlogic.gdx.graphics.GL20.class}, (proxy, method, a) -> {
                    final Class<?> r = method.getReturnType();
                    if (r == int.class) {
                        return 1;
                    }
                    if (r == boolean.class) {
                        return false;
                    }
                    if (r == float.class) {
                        return 0f;
                    }
                    if (r == String.class) {
                        return "";
                    }
                    return null;
                });
            Gdx.gl = gl;
            Gdx.gl20 = gl;
            run();
            exit = 1;
        } catch (Throwable t) {
            t.printStackTrace();
            exit = 2;
        }
        Gdx.app.exit();
    }

    private void run() throws Exception {
        final String text = new String(Files.readAllBytes(Paths.get(file)), StandardCharsets.UTF_8);
        final WtiDocResult result = new WtiLegacyDocSource().parse("probe", text);
        final BitmapFont font = new BitmapFont();
        final WtiDocStyle style = new WtiDocStyle(new Label.LabelStyle(font, new Color(0.13f, 0.13f, 0.13f, 1f)));
        // libGDX's bundled font has neither the multiplication sign nor a bullet; a theme's
        // Noto fonts do, so only this probe swaps them for plain letters.
        style.closeGlyph = "x";
        style.bullet = "- ";
        final WtiDocPage page = new WtiDocPage(style, WtiDocListener.NONE);
        page.pad(12);
        page.show(result, text);
        if (openAll && result.isSuccess()) {
            for (String a : inlineEmbeds(result.getDoc())) {
                page.getViewState().open(a);
            }
            page.rebuild();
        }
        layoutAt(page);
        final List<Actor> all = new ArrayList<>();
        collect(page, all);
        int pieces = 0, rules = 0, tooWide = 0;
        final Vector2 pos = new Vector2();
        for (Actor a : all) {
            pos.set(0, 0);
            a.localToAscendantCoordinates(page, pos);
            if (a instanceof WtiFlowPiece) {
                pieces++;
                final WtiFlowPiece p = (WtiFlowPiece) a;
                if (pos.x + p.getPrefWidth() - p.getTrailingSpace() > width - 12 + 0.5f) {
                    tooWide++;
                }
            } else if (a instanceof WtiCloseRule) {
                rules++;
            }
        }
        System.out.println(Paths.get(file).getFileName() + " at " + width + " px" + (openAll ? " (inline embeds open)" : "")
            + ": " + (result.isSuccess() ? "parsed" : "shown as written (" + result.getFailure().getMessage() + " line "
            + result.getFailure().getLine() + ")") + ", " + pieces + " words, " + rules + " close rules, "
            + (int) page.getHeight() + " px tall, words past the right edge: " + tooWide);
        rasterize(page, all, font, style);
    }

    private static void layout(WtiDocPage page) {
        // A wrapping row learns its height from its width, so lay out until heights settle.
        for (int i = 0; i < 4; i++) {
            page.setHeight(page.getPrefHeight());
            page.invalidate();
            page.validate();
        }
    }

    private void layoutAt(WtiDocPage page) {
        page.setWidth(width);
        layout(page);
    }

    private static List<String> inlineEmbeds(WtiDoc doc) {
        final List<String> out = new ArrayList<>();
        for (WtiDocSection s : doc.getSections()) {
            inlineEmbeds(s, out);
        }
        return out;
    }

    private static void inlineEmbeds(WtiDocSection section, List<String> out) {
        for (WtiDocRow row : section.getRows()) {
            for (WtiDocInline item : row.getItems()) {
                if (item instanceof WtiDocEmbed) {
                    final WtiDocEmbed e = (WtiDocEmbed) item;
                    if (e.isInline()) {
                        out.add(e.getAddress());
                    }
                    for (WtiDocSection b : e.getBody()) {
                        inlineEmbeds(b, out);
                    }
                }
            }
        }
    }

    private static void collect(Group g, List<Actor> out) {
        for (Actor a : g.getChildren()) {
            out.add(a);
            if (a instanceof Group) {
                collect((Group) a, out);
            }
        }
    }

    private void rasterize(WtiDocPage page, List<Actor> all, BitmapFont font, WtiDocStyle style) {
        final int height = Math.max(1, (int) Math.ceil(page.getHeight()));
        final Pixmap fontPage = new Pixmap(Gdx.files.classpath("com/badlogic/gdx/utils/lsans-15.png"));
        final Pixmap out = new Pixmap(width, height, Pixmap.Format.RGBA8888);
        out.setColor(Color.WHITE);
        out.fill();
        out.setColor(new Color(0.85f, 0.85f, 0.85f, 1f));
        out.drawRectangle(0, 0, width, height);
        final Vector2 pos = new Vector2();
        final Color grey = new Color(0.6f, 0.6f, 0.6f, 1f);
        for (Actor a : all) {
            pos.set(0, 0);
            a.localToAscendantCoordinates(page, pos);
            final int top = Math.round(page.getHeight() - (pos.y + a.getHeight()));
            if (a instanceof WtiCloseRule) {
                final WtiCloseRule r = (WtiCloseRule) a;
                final int cy = top + Math.round(a.getHeight() / 2f);
                final GlyphLayout g = new GlyphLayout(font, style.closeGlyph);
                drawGlyphs(g, fontPage, out, pos.x, cy - g.height / 2f - 2, 1f, grey);
                out.setColor(grey);
                out.drawLine(Math.round(pos.x + r.getGlyphWidth()), cy, Math.round(pos.x + a.getWidth()), cy);
            } else if (a instanceof Label) {
                final Label l = (Label) a;
                final Color tint = l.getStyle().fontColor;
                drawGlyphs(l.getGlyphLayout(), fontPage, out, pos.x, top, l.getFontScaleX(), tint);
                if (a instanceof WtiFlowPiece && ((WtiFlowPiece) a).isUnderlined()) {
                    out.setColor(tint);
                    final int uy = top + Math.round(a.getHeight()) - 3;
                    out.drawLine(Math.round(pos.x), uy, Math.round(pos.x + a.getWidth() - ((WtiFlowPiece) a).getTrailingSpace()), uy);
                }
            }
        }
        PixmapIO.writePNG(Gdx.files.absolute(png), out);
        out.dispose();
        fontPage.dispose();
    }

    /// Copies a laid-out text's glyphs from the font page into the picture. `top` is the
    /// picture row of the text's top edge.
    private static void drawGlyphs(GlyphLayout layout, Pixmap src, Pixmap dst, float left, float top, float scale, Color tint) {
        for (GlyphLayout.GlyphRun run : layout.runs) {
            float x = left + run.x;
            for (int i = 0; i < run.glyphs.size; i++) {
                x += run.xAdvances.get(i);
                final BitmapFont.Glyph g = run.glyphs.get(i);
                if (g.width == 0 || g.height == 0) {
                    continue;
                }
                // Glyph y offsets are relative to the first line's baseline, measured downward.
                final float gy = top - (run.y + g.yoffset * scale + g.height * scale);
                blit(src, g, dst, Math.round(x + g.xoffset * scale), Math.round(gy), scale, tint);
            }
        }
    }

    private static void blit(Pixmap src, BitmapFont.Glyph g, Pixmap dst, int dx, int dy, float scale, Color tint) {
        final int w = Math.max(1, Math.round(g.width * scale)), h = Math.max(1, Math.round(g.height * scale));
        final Color c = new Color(), under = new Color();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float a = 0;
                int n = 0;
                for (int sy = (int) (y / scale); sy < Math.min(g.height, (int) ((y + 1) / scale + 0.999f)); sy++) {
                    for (int sx = (int) (x / scale); sx < Math.min(g.width, (int) ((x + 1) / scale + 0.999f)); sx++) {
                        Color.rgba8888ToColor(c, src.getPixel(g.srcX + sx, g.srcY + sy));
                        a += c.a;
                        n++;
                    }
                }
                a = n == 0 ? 0 : a / n;
                final int px = dx + x, py = dy + y;
                if (a <= 0.02f || px < 0 || py < 0 || px >= dst.getWidth() || py >= dst.getHeight()) {
                    continue;
                }
                Color.rgba8888ToColor(under, dst.getPixel(px, py));
                under.r += (tint.r - under.r) * a;
                under.g += (tint.g - under.g) * a;
                under.b += (tint.b - under.b) * a;
                under.a = 1f;
                dst.drawPixel(px, py, Color.rgba8888(under));
            }
        }
    }
}
