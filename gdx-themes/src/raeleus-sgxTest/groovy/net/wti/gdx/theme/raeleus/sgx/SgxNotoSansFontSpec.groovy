package net.wti.gdx.theme.raeleus.sgx

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import spock.lang.Specification

/// Checks the packaged Noto Sans bitmap fonts the SGX skin points at, from the real .fnt, atlas and image files.
/// Metadata only: no window, GL context or native library is needed.
class SgxNotoSansFontSpec extends Specification {

    static final List<String> NOTO_STYLES = ['font', 'medium', 'small', 'title', 'task-title-font', 'task-preview-font', 'task-action-font']

    private FileHandle root() {
        return new FileHandle(getClass().getResource('/cc-by-4/raeleus/sgx/sgx-ui.atlas').toURI().path).parent()
    }

    private List<Integer> requiredChars() {
        // noto-sans-chars.txt lives at the repository root; find it above the working directory.
        // U+00AD (soft hyphen) is not a drawn glyph, so the generator output has none and the file omits it.
        File dir = new File('').absoluteFile
        while (dir != null && !new File(dir, 'noto-sans-chars.txt').exists()) {
            dir = dir.parentFile
        }
        assert dir != null: 'noto-sans-chars.txt not found above ' + new File('').absolutePath
        String text = new File(dir, 'noto-sans-chars.txt').getText('UTF-8').replace('\n', '').replace('\r', '')
        return text.codePoints().toArray().toList()
    }

    def "every text font the skin points at is Noto Sans with all required characters, a page image and an atlas region"() {
        given:
        def root = root()
        JsonValue skin = new JsonReader().parse(root.child('sgx-ui.json'))
        JsonValue fonts = skin.get(BitmapFont.name)
        def fontsAtlas = new TextureAtlas.TextureAtlasData(root.child('sgx-fonts.atlas'), root, false)
        Set<String> regions = fontsAtlas.regions.collect { it.name } as Set
        List<Integer> required = requiredChars()

        expect:
        required.size() > 300
        NOTO_STYLES.every { style ->
            String file = fonts.get(style).getString('file')
            assert file.startsWith('NotoSans-Regular-'): "$style -> $file"
            def data = new BitmapFont.BitmapFontData(root.child(file), false)
            def missing = required.findAll { data.getGlyph((char) it.intValue()) == null }
            assert missing.isEmpty(): "$file lacks ${missing.collect { Integer.toHexString(it) }}"
            assert root.child('sgx-fonts.png').exists()
            assert regions.contains(file - '.fnt'): "no atlas region for $file"
            true
        }

        and: 'symbol, emoji and Playfair fonts are untouched'
        fonts.get('font-symbol').getString('file') == 'NotoSansSymbols2-Regular-24.fnt'
        fonts.get('font-emoji').getString('file') == 'NotoEmoji-Regular-32.fnt'
        fonts.get('font-playfair').getString('file') == 'PlayfairDisplay-32.fnt'
        ['NotoSansSymbols2-Regular-24', 'NotoEmoji-Regular-32', 'PlayfairDisplay-32', 'Questrial-Regular-12'].every { regions.contains(it) }
    }
}
