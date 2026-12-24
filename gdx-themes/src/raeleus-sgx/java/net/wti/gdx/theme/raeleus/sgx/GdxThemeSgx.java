package net.wti.gdx.theme.raeleus.sgx;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import net.wti.ui.gdx.theme.AbstractGdxTheme;

import java.util.function.Consumer;

/// GdxThemeSgx:
///
/// Adapted from theme example zip from [Raeleus blog](https://ray3k.wordpress.com/sgx-ui-skin-for-libgdx)
///
/// Created by James X. Nelson (James@WeTheInter.net) on 13/02/2025 @ 02:51
public class GdxThemeSgx extends AbstractGdxTheme {

    private final Skin skin;

    public GdxThemeSgx() {
        skin = loadSkin(Gdx.files.internal(getAssetPath()), data -> {});
    }

    static Skin loadSkin(final FileHandle root, final Consumer<TextureAtlas.TextureAtlasData> prepare) {
        final TextureAtlas atlas = new TextureAtlas();
        final Skin loaded = new Skin(atlas);
        try {
            loadAtlas(atlas, root, "sgx-ui.atlas", prepare);
            // BMFont glyph coordinates are relative to their region in this separate atlas.
            loadAtlas(atlas, root, "sgx-fonts.atlas", prepare);
            loaded.addRegions(atlas);
            loaded.load(root.child("sgx-ui.json"));
            return loaded;
        } catch (final RuntimeException failure) {
            loaded.dispose();
            throw failure;
        }
    }

    private static void loadAtlas(final TextureAtlas atlas, final FileHandle root, final String name,
                                  final Consumer<TextureAtlas.TextureAtlasData> prepare) {
        final TextureAtlas.TextureAtlasData data = new TextureAtlas.TextureAtlasData(root.child(name), root, false);
        prepare.accept(data);
        atlas.load(data);
    }

    @Override
    public String getAssetPath() {
        return "cc-by-4/raeleus/sgx";
    }

    @Override
    public Skin getSkin() {
        return skin;
    }
}
