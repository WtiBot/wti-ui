package net.wti.gdx.theme.raeleus.sgx

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.TextureData
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import spock.lang.Specification

class SgxFontAtlasLoadSpec extends Specification {
    def 'SGX skin resolves text to the packed subregion and owns both texture pages'() {
        given:
        def anchor = getClass().getResource('/cc-by-4/raeleus/sgx/sgx-ui.atlas')
        def root = new FileHandle(new File(anchor.toURI())).parent()
        def pages = [:]
        def data = Stub(TextureData) {
            isManaged() >> false
        }
        Skin skin

        when: 'real atlas and skin JSON loaders run without native textures or a window'
        skin = GdxThemeSgx.loadSkin(root, { TextureAtlas.TextureAtlasData atlas ->
            for (def page : atlas.pages) {
                String file = page.textureFile.name()
                int width = file == 'sgx-ui.png' ? 1024 : 770
                int height = file == 'sgx-ui.png' ? 1024 : 836
                pages[file] = new ProbeTexture(data, width, height)
                page.texture = pages[file]
            }
        })

        then:
        pages.keySet() == ['sgx-ui.png', 'sgx-fonts.png'] as Set
        skin.getRegion('font-export').texture.is(pages['sgx-ui.png'])
        def font = skin.get('font', BitmapFont)
        font.region.is(skin.getRegion('NotoSans-Regular-20'))
        font.region.texture.is(pages['sgx-fonts.png'])
        !font.ownsTexture()
        font.region.regionX == 2
        font.region.regionY == 416
        def h = font.data.getGlyph((char) 'H')
        closeTo(h.u, (2 + 121) / 770d)
        closeTo(h.u2, (2 + 121 + 13) / 770d)
        closeTo(Math.min(h.v, h.v2), (416 + 103) / 836d)
        closeTo(Math.max(h.v, h.v2), (416 + 103 + 16) / 836d)

        when:
        skin.dispose()
        skin = null

        then: 'one owner releases every atlas page once'
        pages.values()*.disposals == [1, 1]

        cleanup:
        skin?.dispose()
    }

    private static boolean closeTo(float actual, double expected) {
        Math.abs(actual - expected) < 0.00001d
    }

    private static class ProbeTexture extends Texture {
        final int width
        final int height
        int disposals

        ProbeTexture(TextureData data, int width, int height) {
            super(GL20.GL_TEXTURE_2D, 0, data)
            this.width = width
            this.height = height
        }

        @Override void load(TextureData data) {}
        @Override int getWidth() { width }
        @Override int getHeight() { height }
        @Override void setFilter(TextureFilter min, TextureFilter mag) {}
        @Override void setWrap(TextureWrap u, TextureWrap v) {}
        @Override void dispose() { disposals++ }
    }
}
