package net.wti.ui.demo.wtilang.acceptance

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocLink
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.view.WtiDocPage
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog
import net.wti.ui.demo.wtilang.renderer.WtiDemoDocStyleFactory
import net.wti.ui.demo.wtilang.renderer.WtiLegacyDemoRendererAdapter
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import net.wti.ui.demo.wtilang.shell.WtiDemoSplitShell
import spock.lang.Specification
import spock.lang.Unroll

/// Independent acceptance specification for the WTI-lang Standalone Demo (Milestone 1).
///
/// ## What this headless Scene2D spec verifies
/// - Pinned dialect, parser, grammar, and SHA-256 metadata on both catalog and renderer.
/// - Catalog structural integrity, uniqueness, lookup, and honest status coverage.
/// - Every catalog example renders through the real `WtiLegacyDemoRendererAdapter` without
///   throwing, satisfying honest status invariants for WORKS, PARTIAL, malformed failure,
///   and unsupported-node marker entries.
/// - Verbatim source preservation through `WtiExampleEntry`, rendering, and raw failure
///   fallback labels (no trimming or EOL normalization).
/// - Nested inline small expansion, close rules, and cascade collapse on outer close.
/// - Inline large expansion, `(opened below)` indicator, `ScrollPane` `jumpTo`, and
///   `collapseAll`.
/// - Empty embed `(empty)` marker styling and refusal to stay open on `toggleEmbed`.
/// - Real Scene2D `ClickListener` activation for separate `[x]` embeds and links emitting
///   exact `WtiDemoInteractionListener` callbacks.
///
/// ## What still requires a real GL/LWJGL3 desktop window
/// - Actual layout legibility, wrapping proportions, and visual contrast at 1280x820 and
///   after resizing narrower/wider.
/// - Real font metrics, kerning, underline thickness, and glyph coverage (no missing-glyph
///   tofu boxes).
/// - Scroll feel, wheel responsiveness, and visual scroll positioning on both panes.
/// - Separate-embed overlay framing, Close button placement, and `Esc` key dismissal.
/// - Dropdown picker rendering, keyboard shortcuts, and visual footer/header alignment.
/// See `wti-lang-demo/docs/desktop-smoke-checklist.md` for the manual desktop sweep.
class WtiLangDemoAcceptanceSpec extends Specification {

    private static final String EXPECTED_WTI_UI_COMMIT = 'e537ad0e2a65a6a6d18ad55fddc3f8572c5f8ddc'
    private static final String EXPECTED_PARSER_COMMIT = 'WtiBot/wti@e80dc43f'
    private static final String EXPECTED_GRAMMAR_COMMIT = 'WtiBot/wti@a28cd19'
    private static final String EXPECTED_GRAMMAR_SHA256 = 'ab13f0184f4c7dbf8228ac5d9b7d5bd8df50acae3c3a447f02f370e985154191'

    private Application oldApp
    private Graphics oldGraphics
    private WtiDocStyle style
    private WtiExampleCatalog catalog
    private WtiDemoRendererAdapter renderer

    void setup() {
        oldApp = Gdx.app
        oldGraphics = Gdx.graphics
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.graphics = Stub(Graphics)

        // Provide non-zero font metrics so WtiDocPage layout and ScrollPane jumpTo math
        // behave deterministically under the headless backend (matches WtiJumpSpec).
        def fontData = new BitmapFont.BitmapFontData()
        fontData.capHeight = 14f
        fontData.lineHeight = 16f
        def font = new BitmapFont(fontData, new TextureRegion(), false)
        def baseText = new Label.LabelStyle(font, Color.WHITE)
        def rule = new BaseDrawable()
        style = WtiDemoDocStyleFactory.create(baseText, rule)

        catalog = new BuiltInWtiExampleCatalog()
        renderer = new WtiLegacyDemoRendererAdapter(style)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "catalog and renderer dialect pins match the exact pinned revisions"() {
        expect:
        verifyPin(catalog.dialectPin)
        verifyPin(renderer.dialectPin)
        catalog.dialectPin.toSummaryLine().contains('e537ad0e')
        catalog.dialectPin.toSummaryLine().contains(EXPECTED_PARSER_COMMIT)
        catalog.dialectPin.toSummaryLine().contains('ab13f018')
    }

    def "catalog entries are unique, populated, lookup-able, and represent all statuses"() {
        given:
        def entries = catalog.entries

        expect:
        !entries.empty
        entries*.id.unique().size() == entries.size()
        entries.every { WtiExampleEntry entry ->
            hasText(entry.id) &&
                hasText(entry.title) &&
                hasText(entry.featureArea) &&
                hasText(entry.expectedBehavior) &&
                hasText(entry.sourceText) &&
                entry.status != null &&
                catalog.findById(entry.id).is(entry)
        }
        catalog.findById('does-not-exist-example-id') == null
        entries*.status.toSet().containsAll(WtiFeatureStatus.values().toList())
    }

    @Unroll
    def "catalog example '#entry.id' (#entry.status) renders honestly without throwing"() {
        when:
        WtiRenderedDocument rendered = renderer.render(entry, WtiDemoInteractionListener.NONE)

        then:
        noExceptionThrown()
        rendered != null
        rendered.actor != null
        hasText(rendered.statusSummary)

        and:
        if (entry.status == WtiFeatureStatus.WORKS) {
            assert rendered.success
            assert rendered.document != null
            assert rendered.failure == null
            assert rendered.unsupportedNodes.empty
        } else if (entry.status == WtiFeatureStatus.PARTIAL) {
            assert rendered.success
            assert rendered.document != null
            assert rendered.failure == null
            assert hasText(entry.dialectLimitation)
        } else if (entry.status == WtiFeatureStatus.UNSUPPORTED) {
            if (!rendered.success) {
                assert rendered.failure != null
                assert rendered.document == null
            } else {
                assert !rendered.unsupportedNodes.empty
            }
        }

        where:
        entry << new BuiltInWtiExampleCatalog().entries
    }

    def "malformed catalog example reports honest failure and shows raw source verbatim"() {
        given:
        def target = catalog.entries.find { WtiExampleEntry entry ->
            if (entry.status != WtiFeatureStatus.UNSUPPORTED) {
                return false
            }
            def probe = renderer.render(entry, WtiDemoInteractionListener.NONE)
            return !probe.success
        }
        assert target != null : 'Catalog must include at least one malformed example that fails to parse'

        when:
        def rendered = renderer.render(target, WtiDemoInteractionListener.NONE)

        then:
        !rendered.success
        rendered.failure != null
        rendered.document == null
        rendered.statusSummary.toLowerCase() =~ /(fail|raw)/

        and:
        if (rendered.actor instanceof WtiDocPage) {
            def pageLabels = collectLabels(rendered.actor as Group)*.text*.toString()
            assert pageLabels.contains(target.sourceText)
        }
    }

    def "unsupported-nodes catalog example parses with marker nodes and honest summary"() {
        given:
        def target = catalog.entries.find { WtiExampleEntry entry ->
            def probe = renderer.render(entry, WtiDemoInteractionListener.NONE)
            return probe.success && !probe.unsupportedNodes.empty
        }
        assert target != null : 'Catalog must include at least one example producing unsupported marker nodes'

        when:
        def rendered = renderer.render(target, WtiDemoInteractionListener.NONE)

        then:
        rendered.success
        rendered.document != null
        !rendered.unsupportedNodes.empty
        rendered.statusSummary.toLowerCase() =~ /(unsupported|marker)/

        and:
        if (rendered.actor instanceof WtiDocPage) {
            def pageLabels = collectLabels(rendered.actor as Group)
            assert pageLabels.any { it.style.is(style.marker) }
        }
    }

    def "verbatim source characters including whitespace and CRLF are preserved unchanged"() {
        given:
        def trickySource = '  leading spaces\r\nsecond line with trailing spaces   \n} unmatched\r\n'
        def synthetic = new WtiExampleEntry(
            'synthetic-verbatim',
            'Synthetic Verbatim Check',
            'Source Fidelity',
            'WTI-DEMO-ACCEPT',
            WtiFeatureStatus.UNSUPPORTED,
            'Preserve exact bytes, spaces, and CRLF line endings on failure fallback.',
            'Intentional malformed input to exercise raw fallback.',
            'WtiLangDemoAcceptanceSpec',
            trickySource
        )

        when:
        def rendered = renderer.render(synthetic, WtiDemoInteractionListener.NONE)

        then:
        synthetic.sourceText == trickySource
        !rendered.success
        rendered.failure != null
        if (rendered.actor instanceof WtiDocPage) {
            def pageLabels = collectLabels(rendered.actor as Group)*.text*.toString()
            assert pageLabels.contains(trickySource)
        }

        and: 'every catalog entry retains exact source text before and after render'
        catalog.entries.every { WtiExampleEntry entry ->
            def before = entry.sourceText
            renderer.render(entry, WtiDemoInteractionListener.NONE)
            return entry.sourceText == before
        }
    }

    def "nested inline small embeds expand together and cascade collapse when outer closes"() {
        given:
        def found = findExampleWithNestedInlineEmbed()
        assert found != null : 'Catalog must include an example with a nested inline small embed'
        WtiExampleEntry entry = found.entry
        WtiDocEmbed outer = found.outer
        WtiDocEmbed inner = found.inner
        List<List<String>> stateSnapshots = []
        def listener = new WtiDemoInteractionListener() {
            @Override
            void onLinkOpened(WtiDocLink link) {
            }

            @Override
            void onSeparateEmbedOpened(WtiDocEmbed embed) {
            }

            @Override
            void onViewStateChanged(List<String> openAddresses) {
                stateSnapshots.add(new ArrayList<>(openAddresses))
            }
        }
        def rendered = renderer.render(entry, listener)
        assert rendered.success

        when: 'expand outer then inner'
        def outerOpened = rendered.toggleEmbed(outer.address)
        def innerOpened = rendered.toggleEmbed(inner.address)

        then:
        outerOpened
        innerOpened
        rendered.openEmbedAddresses.contains(outer.address)
        rendered.openEmbedAddresses.contains(inner.address)
        !stateSnapshots.empty
        if (rendered.actor instanceof WtiDocPage) {
            def page = rendered.actor as WtiDocPage
            def expectedRules = inner.small ? 2 : 4
            assert page.children.count { it.name == 'Close' } == expectedRules
        }

        when: 'close outer'
        def outerAfterClose = rendered.toggleEmbed(outer.address)

        then: 'inner collapses together with outer'
        !outerAfterClose
        !rendered.openEmbedAddresses.contains(outer.address)
        !rendered.openEmbedAddresses.contains(inner.address)
    }

    def "inline large embed shows opened below indicator, supports jumpTo in ScrollPane, and collapses"() {
        given:
        def found = findExampleWithEmbedMatching { WtiDocEmbed embed ->
            return embed.inline && !embed.small && !embed.body.empty
        }
        assert found != null : 'Catalog must include an example with a nonempty inline large embed'
        def rendered = renderer.render(found.entry, WtiDemoInteractionListener.NONE)
        assert rendered.success

        def pane = new ScrollPane(rendered.actor, new ScrollPane.ScrollPaneStyle())
        pane.setScrollingDisabled(true, false)
        pane.setSize(480f, 120f)

        when:
        def opened = rendered.toggleEmbed(found.embed.address)
        pane.validate()
        rendered.actor.validate()

        then:
        opened
        rendered.openEmbedAddresses.contains(found.embed.address)
        if (rendered.actor instanceof Group) {
            assert joinedRowTexts(rendered.actor as Group).any { it.contains('(opened below)') }
        }

        when:
        rendered.jumpTo(found.embed.address)

        then:
        noExceptionThrown()
        Float.isFinite(pane.getScrollY())
        pane.getScrollY() >= 0f

        when:
        rendered.collapseAll()

        then:
        rendered.openEmbedAddresses.empty
    }

    def "empty embed displays quiet (empty) marker and stays closed when toggled"() {
        given:
        def found = findExampleWithEmbedMatching { WtiDocEmbed embed ->
            return embed.body.empty
        }
        assert found != null : 'Catalog must include an example containing an empty embed'
        def listener = Mock(WtiDemoInteractionListener)
        def rendered = renderer.render(found.entry, listener)
        assert rendered.success
        if (rendered.actor instanceof WtiDocPage) {
            def emptyLabels = collectLabels(rendered.actor as Group).findAll {
                it.text.toString() == '(empty)'
            }
            assert !emptyLabels.empty
            assert emptyLabels.every { it.style.is(style.marker) }
        }

        when:
        def opened = rendered.toggleEmbed(found.embed.address)

        then:
        !opened
        !rendered.openEmbedAddresses.contains(found.embed.address)
        0 * listener.onSeparateEmbedOpened(_)
    }

    def "clicking separate embed labels invokes onSeparateEmbedOpened with matching embed"() {
        given:
        def targets = findSeparateEmbedExamples()
        assert !targets.empty : 'Catalog must include at least one nonempty separate [x] embed example'

        expect:
        targets.each { Map target ->
            WtiExampleEntry entry = target.entry
            WtiDocEmbed expected = target.embed
            List<WtiDocEmbed> received = []
            def listener = new WtiDemoInteractionListener() {
                @Override
                void onLinkOpened(WtiDocLink link) {
                }

                @Override
                void onSeparateEmbedOpened(WtiDocEmbed embed) {
                    received.add(embed)
                }

                @Override
                void onViewStateChanged(List<String> openAddresses) {
                }
            }
            def rendered = renderer.render(entry, listener)
            assert rendered.success
            assert rendered.actor instanceof Group

            Label clickable = findClickableLabelMatching(rendered.actor as Group, expected.label)
            assert clickable != null : "Could not find clickable label '${expected.label}' in example '${entry.id}'"

            fireClick(clickable)

            assert received.size() == 1
            assert received[0].address == expected.address
            assert received[0].label == expected.label
            assert received[0].small == expected.small
        }
    }

    def "clicking link label invokes onLinkOpened with matching link metadata"() {
        given:
        def found = findExampleWithLink()
        assert found != null : 'Catalog must include at least one example containing a link'
        WtiExampleEntry entry = found.entry
        WtiDocLink expected = found.link
        List<WtiDocLink> received = []
        def listener = new WtiDemoInteractionListener() {
            @Override
            void onLinkOpened(WtiDocLink link) {
                received.add(link)
            }

            @Override
            void onSeparateEmbedOpened(WtiDocEmbed embed) {
            }

            @Override
            void onViewStateChanged(List<String> openAddresses) {
            }
        }
        def rendered = renderer.render(entry, listener)
        assert rendered.success
        assert rendered.actor instanceof Group

        Label clickable = findClickableLabelMatching(rendered.actor as Group, expected.label)
        assert clickable != null : "Could not find clickable link label '${expected.label}' in example '${entry.id}'"

        when:
        fireClick(clickable)

        then:
        received.size() == 1
        received[0].address == expected.address
        received[0].target == expected.target
        received[0].label == expected.label
        received[0].external == expected.external
    }

    def "split shell integrates real catalog and legacy renderer across all 13 examples"() {
        given:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessShellTheme())

        expect:
        catalog.entries.every { WtiExampleEntry entry ->
            assert shell.selectExample(entry.id)
            assert shell.displayedSourceText == entry.sourceText
            assert shell.sourceLabel.text.toString() == entry.sourceText
            def current = shell.currentRender
            assert current != null
            def expectBanner = !current.success || !current.unsupportedNodes.empty
            assert !shell.warningBannerText.isEmpty() == expectBanner
            return true
        }
    }

    def "split shell opens nested separate embed overlay with back navigation and close"() {
        given:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessShellTheme())
        assert shell.selectExample('08-separate-embeds')
        def mainTrigger = findClickableLabelMatching(shell.currentRender.actor as Group, 'main page')
        assert mainTrigger != null

        when:
        fireClick(mainTrigger)

        then:
        shell.isOverlayOpen()
        shell.overlay.depth == 1
        shell.overlay.currentEmbedLabel == 'main page (page)'
        shell.statusMessage.contains('main page')

        when:
        def childTrigger = findClickableLabelMatching(shell.overlay.currentPage, 'child page')
        assert childTrigger != null
        fireClick(childTrigger)

        then:
        shell.isOverlayOpen()
        shell.overlay.depth == 2
        shell.overlay.currentEmbedLabel == 'child page (page)'
        shell.statusMessage.contains('child page')

        when:
        def wentBack = shell.overlay.navigateBack()

        then:
        wentBack
        shell.isOverlayOpen()
        shell.overlay.depth == 1
        shell.overlay.currentEmbedLabel == 'main page (page)'
        shell.statusMessage.contains('main page')

        when:
        shell.closeOverlay()

        then:
        !shell.isOverlayOpen()
        shell.overlay.depth == 0
    }

    private WtiDemoShellTheme headlessShellTheme() {
        def font = style.text.font
        def labelStyle = new Label.LabelStyle(font, Color.WHITE)
        def listStyle = new GdxList.ListStyle(font, Color.WHITE, Color.LIGHT_GRAY, new BaseDrawable())
        def scrollStyle = new ScrollPane.ScrollPaneStyle()
        def selectBoxStyle = new SelectBox.SelectBoxStyle(font, Color.WHITE, new BaseDrawable(), scrollStyle, listStyle)
        def buttonStyle = new TextButton.TextButtonStyle(new BaseDrawable(), new BaseDrawable(), null, font)
        buttonStyle.fontColor = Color.WHITE
        return new WtiDemoShellTheme(
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                selectBoxStyle,
                scrollStyle,
                buttonStyle,
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                style,
                [])
    }

    private static void verifyPin(WtiDialectPin pin) {
        assert pin != null
        assert pin.wtiUiCommit == EXPECTED_WTI_UI_COMMIT
        assert pin.parserRepoCommit == EXPECTED_PARSER_COMMIT
        assert pin.grammarCommit == EXPECTED_GRAMMAR_COMMIT
        assert pin.grammarSha256 == EXPECTED_GRAMMAR_SHA256
        assert hasText(pin.dialectLabel)
        assert hasText(pin.rendererLabel)
    }

    private Map findExampleWithNestedInlineEmbed() {
        for (WtiExampleEntry entry : catalog.entries) {
            def rendered = renderer.render(entry, WtiDemoInteractionListener.NONE)
            if (!rendered.success || rendered.document == null) {
                continue
            }
            for (WtiDocEmbed embed : collectEmbeds(rendered.document.sections)) {
                if (embed.inline && embed.small && !embed.body.empty) {
                    def inner = collectEmbeds(embed.body).find { WtiDocEmbed child ->
                        return child.inline && !child.body.empty
                    }
                    if (inner != null) {
                        return [entry: entry, outer: embed, inner: inner]
                    }
                }
            }
        }
        return null
    }

    private Map findExampleWithEmbedMatching(Closure<Boolean> predicate) {
        for (WtiExampleEntry entry : catalog.entries) {
            def rendered = renderer.render(entry, WtiDemoInteractionListener.NONE)
            if (!rendered.success || rendered.document == null) {
                continue
            }
            def match = collectEmbeds(rendered.document.sections).find { WtiDocEmbed embed ->
                return predicate.call(embed)
            }
            if (match != null) {
                return [entry: entry, embed: match]
            }
        }
        return null
    }

    private List<Map> findSeparateEmbedExamples() {
        List<Map> results = []
        Set<Boolean> seenSizes = new HashSet<>()
        for (WtiExampleEntry entry : catalog.entries) {
            def rendered = renderer.render(entry, WtiDemoInteractionListener.NONE)
            if (!rendered.success || rendered.document == null) {
                continue
            }
            for (WtiDocEmbed embed : collectEmbeds(rendered.document.sections)) {
                if (!embed.inline && !embed.body.empty && seenSizes.add(embed.small)) {
                    results.add([entry: entry, embed: embed])
                }
            }
        }
        return results
    }

    private Map findExampleWithLink() {
        for (WtiExampleEntry entry : catalog.entries) {
            def rendered = renderer.render(entry, WtiDemoInteractionListener.NONE)
            if (!rendered.success || rendered.document == null) {
                continue
            }
            def link = collectLinks(rendered.document.sections).find { WtiDocLink candidate ->
                return hasText(candidate.label)
            }
            if (link != null) {
                return [entry: entry, link: link]
            }
        }
        return null
    }

    private static List<WtiDocEmbed> collectEmbeds(List<WtiDocSection> sections) {
        List<WtiDocEmbed> out = []
        for (WtiDocSection section : sections) {
            for (def row : section.rows) {
                for (def item : row.items) {
                    if (item instanceof WtiDocEmbed) {
                        WtiDocEmbed embed = item as WtiDocEmbed
                        out.add(embed)
                        out.addAll(collectEmbeds(embed.body))
                    }
                }
            }
        }
        return out
    }

    private static List<WtiDocLink> collectLinks(List<WtiDocSection> sections) {
        List<WtiDocLink> out = []
        for (WtiDocSection section : sections) {
            for (def row : section.rows) {
                for (def item : row.items) {
                    if (item instanceof WtiDocLink) {
                        out.add(item as WtiDocLink)
                    } else if (item instanceof WtiDocEmbed) {
                        out.addAll(collectLinks((item as WtiDocEmbed).body))
                    }
                }
            }
        }
        return out
    }

    private static List<Label> collectLabels(Group group) {
        List<Label> out = []
        for (Actor child : group.children) {
            if (child instanceof Group) {
                out.addAll(collectLabels(child as Group))
            } else if (child instanceof Label) {
                out.add(child as Label)
            }
        }
        return out
    }

    /// Joins non-empty label tokens within each immediate row group so multi-word pieces
    /// rendered by `WtiFlowPiece` (such as `"(opened"` + `"below)"`) can be asserted cleanly.
    private static List<String> joinedRowTexts(Group root) {
        List<String> rows = []
        for (Actor child : root.children) {
            if (child instanceof Group) {
                def tokens = collectLabels(child as Group)
                    .collect { it.text.toString().trim() }
                    .findAll { !it.isEmpty() }
                if (!tokens.isEmpty()) {
                    rows.add(tokens.join(' '))
                }
            }
        }
        return rows
    }

    /// Matches a single- or multi-word clickable label inside a rendered `WtiDocPage`,
    /// accounting for `WtiFlowPiece` splitting phrases on whitespace.
    private static Label findClickableLabelMatching(Group root, String targetLabel) {
        def expectedWords = normalizeWhitespace(targetLabel).split(' ').findAll { !it.isEmpty() }
        if (expectedWords.isEmpty()) {
            return null
        }
        List<Group> groups = [root]
        for (int g = 0; g < groups.size(); g++) {
            Group current = groups[g]
            List<Label> directLabels = []
            for (Actor child : current.children) {
                if (child instanceof Group) {
                    groups.add(child as Group)
                } else if (child instanceof Label) {
                    directLabels.add(child as Label)
                }
            }
            for (int i = 0; i <= directLabels.size() - expectedWords.size(); i++) {
                boolean matched = true
                for (int j = 0; j < expectedWords.size(); j++) {
                    Label candidate = directLabels[i + j]
                    def token = candidate.text.toString().trim()
                    if (token != expectedWords[j] || !hasClickListener(candidate)) {
                        matched = false
                        break
                    }
                }
                if (matched) {
                    return directLabels[i]
                }
            }
        }
        return null
    }

    private static boolean hasClickListener(Actor actor) {
        return actor.listeners.any { it instanceof ClickListener }
    }

    private static void fireClick(Label label) {
        ClickListener click = label.listeners.find { it instanceof ClickListener } as ClickListener
        assert click != null : "Label '${label.text}' has no ClickListener"
        click.clicked(new InputEvent(target: label, listenerActor: label), 0f, 0f)
    }

    private static String normalizeWhitespace(String value) {
        if (value == null) {
            return ''
        }
        return value.trim().replaceAll(/\s+/, ' ')
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty()
    }
}
