package net.wti.ui.demo.wtilang.editor

import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocPath
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog
import spock.lang.Specification
import spock.lang.Unroll

import java.nio.charset.StandardCharsets
import java.util.Arrays

/// Comprehensive Spock specification for {@link WtiLegacyEmbedSpanScanner} exercising the real
/// {@link WtiLegacyDocSource} parser, {@link BuiltInWtiExampleCatalog}, and {@link WtiDocPath}.
class WtiLegacyEmbedSpanScannerSpec extends Specification {

    private final WtiLegacyDocSource docSource = new WtiLegacyDocSource()
    private final WtiLegacyEmbedSpanScanner scanner = new WtiLegacyEmbedSpanScanner()
    private final BuiltInWtiExampleCatalog catalog = new BuiltInWtiExampleCatalog()

    @Unroll
    def "built-in example #exampleId maps every parsed WtiDocEmbed 1:1 with exact spans"() {
        given:
        def entry = catalog.findById(exampleId)
        assert entry != null
        def revision = "${exampleId}@r1"
        def parsed = docSource.parse(revision, entry.sourceText)

        expect:
        parsed.success

        when:
        def result = scanner.locate(exampleId, revision, entry.sourceText, parsed.doc)
        def expectedEmbeds = flattenEmbeds(parsed.doc)

        then:
        result.resolved
        result.status == WtiRegionLookupResult.Status.RESOLVED
        result.regions.size() == expectedEmbeds.size()
        result.regions*.address == expectedEmbeds*.address
        result.regions.every { region ->
            def extracted = region.bodySpan.extract(entry.sourceText)
            def outer = region.outerSpan.extract(entry.sourceText)
            entry.sourceText.charAt(region.bodySpan.start - 1) == '{' as char &&
                    entry.sourceText.charAt(region.bodySpan.end) == '}' as char &&
                    outer.startsWith(region.inline ? '(' : '[') &&
                    outer.endsWith('}') &&
                    extracted == region.bodyText &&
                    region.docPath.documentKey == exampleId
        }
        result.regions*.isInline() == expectedEmbeds*.isInline()
        result.regions*.isSmall() == expectedEmbeds*.isSmall()
        result.regions*.label == expectedEmbeds*.label

        where:
        exampleId << [
                '01-plain-and-sections',
                '02-inline-formatting',
                '03-inline-code',
                '04-bullets',
                '05-links',
                '06-nested-inline-small',
                '07-nested-inline-large',
                '08-separate-embeds',
                '09-empty-and-duplicate-embeds',
                '10-arrow-and-escape-quirks',
                '11-unsupported-nodes',
                '13-combined-showcase'
        ]
    }

    def "built-in example 12 malformed syntax fails parsing and scanner fails closed on stray brace"() {
        given:
        def entry = catalog.findById('12-malformed-syntax')
        assert entry != null

        when:
        def parsed = docSource.parse('malformed@r1', entry.sourceText)
        def syntheticDoc = WtiDoc.empty('malformed@r1')
        def lookup = scanner.locate('12-malformed-syntax', 'malformed@r1', entry.sourceText, syntheticDoc)

        then:
        !parsed.success
        parsed.failure != null
        !lookup.resolved
        lookup.status in [WtiRegionLookupResult.Status.UNMAPPED, WtiRegionLookupResult.Status.AMBIGUOUS]
        lookup.regions.empty
        lookup.reason.contains("'}'")
    }

    def "duplicate sibling titles get ~1 and ~2 WtiDocPaths and edit independently"() {
        given:
        def entry = catalog.findById('09-empty-and-duplicate-embeds')
        def rev = 'dup-catalog@r1'
        def parsed = docSource.parse(rev, entry.sourceText)
        assert parsed.success

        when:
        def result = scanner.locate('dup-doc', rev, entry.sourceText, parsed.doc)

        then:
        result.resolved
        result.regions*.docPath*.toString() == [
                'dup-doc/empty%20note',
                'dup-doc/empty%20page',
                'dup-doc/same~1',
                'dup-doc/same~2'
        ]

        when: 'editing only sibling ~1 in example 09'
        def first = result.regions.find { it.docPath.toString() == 'dup-doc/same~1' }
        def second = result.regions.find { it.docPath.toString() == 'dup-doc/same~2' }
        def splicedFirst = first.bodySpan.splice(entry.sourceText, '\n  Updated first sibling.\n')
        def parsedAfterFirst = docSource.parse('dup-catalog@r2', splicedFirst)
        def afterFirst = scanner.locate('dup-doc', 'dup-catalog@r2', splicedFirst, parsedAfterFirst.doc)

        then:
        parsedAfterFirst.success
        afterFirst.resolved
        afterFirst.findByAddress(first.address).bodyText == '\n  Updated first sibling.\n'
        afterFirst.findByAddress(second.address).bodyText == second.bodyText
        Arrays.equals(
                entry.sourceText.substring(0, first.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                splicedFirst.substring(0, first.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        def firstSuffixOriginal = entry.sourceText.substring(first.bodySpan.end).getBytes(StandardCharsets.UTF_8)
        def firstSuffixUpdated = splicedFirst.substring(
                first.bodySpan.start + '\n  Updated first sibling.\n'.length()).getBytes(StandardCharsets.UTF_8)
        Arrays.equals(firstSuffixOriginal, firstSuffixUpdated)

        when: 'editing only sibling ~2 in a custom duplicate-title fixture'
        def customSource = 'Lead (Item)<-{Alpha} mid (Item)<-{Alpha} tail'
        def parsedCustom = docSource.parse('custom@r1', customSource)
        def customResult = scanner.locate('custom', 'custom@r1', customSource, parsedCustom.doc)
        def sib1 = customResult.regions[0]
        def sib2 = customResult.regions[1]
        def splicedSecond = sib2.bodySpan.splice(customSource, 'Beta')
        def parsedAfterSecond = docSource.parse('custom@r2', splicedSecond)
        def afterSecond = scanner.locate('custom', 'custom@r2', splicedSecond, parsedAfterSecond.doc)

        then:
        customResult.resolved
        customResult.regions*.docPath*.toString() == ['custom/Item~1', 'custom/Item~2']
        splicedSecond == 'Lead (Item)<-{Alpha} mid (Item)<-{Beta} tail'
        afterSecond.resolved
        afterSecond.findByAddress(sib1.address).bodyText == 'Alpha'
        afterSecond.findByAddress(sib2.address).bodyText == 'Beta'
        Arrays.equals(
                customSource.substring(0, sib2.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                splicedSecond.substring(0, sib2.bodySpan.start).getBytes(StandardCharsets.UTF_8))
    }

    def "nested inline and separate embeds to depth 3 map recursively with exact paths"() {
        given:
        def source = 'Top [Outer]->{\n  Intro (Middle)<-{\n    Deep [Leaf]->{inner text}\n  }\n  Sibling (Empty)<-{}\n}\n'
        def parsed = docSource.parse('nest@r1', source)
        assert parsed.success

        when:
        def result = scanner.locate('nest', 'nest@r1', source, parsed.doc)

        then:
        result.resolved
        result.regions*.docPath*.toString() == [
                'nest/Outer',
                'nest/Outer/Middle',
                'nest/Outer/Middle/Leaf',
                'nest/Outer/Empty'
        ]
        result.regions*.inline == [false, true, false, true]
        result.regions*.small == [false, true, false, true]

        and: 'empty inline embed has zero-length bodySpan between { and }'
        def empty = result.regions[3]
        empty.bodySpan.length == 0
        empty.bodyText == ''
        source.charAt(empty.bodySpan.start - 1) == '{' as char
        source.charAt(empty.bodySpan.end) == '}' as char

        and: 'editing depth-3 leaf leaves outer prefix and suffix untouched byte-for-byte'
        def leaf = result.regions[2]
        def replacement = 'updated leaf'
        def updated = leaf.bodySpan.splice(source, replacement)
        Arrays.equals(
                source.substring(0, leaf.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                updated.substring(0, leaf.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                source.substring(leaf.bodySpan.end).getBytes(StandardCharsets.UTF_8),
                updated.substring(leaf.bodySpan.start + replacement.length()).getBytes(StandardCharsets.UTF_8))
    }

    def "arrow quirks and escaped delimiter quirks in example 10 match legacy Wti.jjt flags and labels"() {
        given:
        def entry = catalog.findById('10-arrow-and-escape-quirks')
        def parsed = docSource.parse('quirks@r1', entry.sourceText)
        assert parsed.success

        when:
        def result = scanner.locate('quirks', 'quirks@r1', entry.sourceText, parsed.doc)

        then:
        result.resolved
        result.regions.size() == 6
        result.regions*.label == ['spaced', 'plus right', 'plus left', 'a \\', 'a \\', 'before comma']
        result.regions*.inline == [true, true, true, false, true, true]
        result.regions*.small == [true, true, true, true, true, true]
        result.regions[3].docPath.toString() == 'quirks/a%20%5C~1'
        result.regions[4].docPath.toString() == 'quirks/a%20%5C~2'
    }

    def "fake embeds inside code spans, quotes, triple quotes, commands, and URLs are ignored"() {
        given:
        def source = [
                'Code `(fake)<-{no}` and `say \\` (nope)->{no} \\``.',
                'Quoted "(fake)<-{no}" and "with \\" (nope)->{no} \\"".',
                'Triple """(fake)<-{no} and } inside""" here.',
                'Command /center (fake)<-{no}/ then https://example.org/(also-url)<-{no}',
                'Real (Target)<-{actual body}'
        ].join('\n')
        def parsed = docSource.parse('ignore@r1', source)
        assert parsed.success

        when:
        def result = scanner.locate('ignore', 'ignore@r1', source, parsed.doc)

        then:
        result.resolved
        result.regions.size() == 1
        result.regions[0].label == 'Target'
        result.regions[0].bodyText == 'actual body'
    }

    def "UTF-8 multibyte text, emoji surrogate pairs, and surrogate-splitting spans are handled safely"() {
        given: 'Latin-1 multibyte parses cleanly in legacy Wti.jjt; non-BMP emoji uses a surrogate-capable WtiDoc'
        def emoji = '\uD83D\uDE00'
        def rocket = '\uD83D\uDE80'
        def latinSource = "Café (note)<-{héllo naïve}\nTrailing über\r\n"
        def latinParsed = docSource.parse('latin@r1', latinSource)
        assert latinParsed.success
        def latinResult = scanner.locate('latin', 'latin@r1', latinSource, latinParsed.doc)
        assert latinResult.resolved
        assert latinResult.regions[0].bodyText == 'héllo naïve'

        def source = "Café ${emoji} (note ${rocket})<-{héllo ${emoji} world}\nTrailing ${rocket} naïve\r\n"
        def legacyEmojiParse = docSource.parse('utf8@r1', source)
        assert !legacyEmojiParse.success
        def syntheticEmojiDoc = new WtiDoc('utf8@r1', [
                new WtiDocSection('0.0', [
                        new WtiDocRow('0.0.0', [
                                new WtiDocEmbed('0.0.0.0', "note ${rocket}", true, true, [
                                        new WtiDocSection('0.0.0.0.body.0', [
                                                new WtiDocRow('0.0.0.0.body.0.0', [], 0)
                                        ])
                                ])
                        ], 0)
                ])
        ])

        when:
        def result = scanner.locate('utf8', 'utf8@r1', source, syntheticEmojiDoc)

        then:
        result.resolved
        result.regions.size() == 1
        def region = result.regions[0]
        region.bodyText == "héllo ${emoji} world"
        region.bodySpan.extract(source) == region.bodyText
        region.docPath.steps[0].label == "note ${rocket}"
        WtiDocPath.decode(region.docPath.steps[0].toString()) == "note ${rocket}"

        when: 'splicing multibyte replacement preserves UTF-8 prefix and suffix byte-for-byte'
        def replacement = "über ${rocket} 東京"
        def updated = region.bodySpan.splice(source, replacement)

        then:
        Arrays.equals(
                source.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                updated.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                source.substring(region.bodySpan.end).getBytes(StandardCharsets.UTF_8),
                updated.substring(region.bodySpan.start + replacement.length()).getBytes(StandardCharsets.UTF_8))

        when: 'WtiSourceSpan attempts to start or end inside an emoji surrogate pair'
        def emojiIndex = source.indexOf(emoji)
        new WtiSourceSpan(emojiIndex + 1, emojiIndex + 2).validateAgainst(source)

        then:
        thrown(IllegalArgumentException)

        when: 'unpaired surrogate appears inside source immediately after {'
        def brokenLabelSource = "Bad (ok)<-{\uDE00tail}"
        def brokenSyntheticDoc = new WtiDoc('bad-sur@r1', [
                new WtiDocSection('0.0', [
                        new WtiDocRow('0.0.0', [
                                new WtiDocEmbed('0.0.0.0', 'ok', true, true, [
                                        new WtiDocSection('0.0.0.0.body.0', [
                                                new WtiDocRow('0.0.0.0.body.0.0', [], 0)
                                        ])
                                ])
                        ], 0)
                ])
        ])
        def brokenResult = scanner.locate('bad-sur', 'bad-sur@r1', brokenLabelSource, brokenSyntheticDoc)

        then:
        !brokenResult.resolved
        brokenResult.status == WtiRegionLookupResult.Status.UNMAPPED
        brokenResult.reason.toLowerCase().contains('surrogate')
    }

    @Unroll
    def "line ending style #style preserves prefix and suffix bytes verbatim on splice"() {
        given:
        def source = "Header${nl}Intro (Box)<-{old${nl}line} after${nl}Footer${nl}"
        def parsed = docSource.parse("nl-${style}@r1", source)
        def docForScan = parsed.success ? parsed.doc : new WtiDoc("nl-${style}@r1", [
                new WtiDocSection('0.0', [
                        new WtiDocRow('0.0.0', [
                                new WtiDocEmbed('0.0.0.0', 'Box', true, true, [
                                        new WtiDocSection('0.0.0.0.body.0', [
                                                new WtiDocRow('0.0.0.0.body.0.0', [], 0)
                                        ])
                                ])
                        ], 0)
                ])
        ])
        if (style != 'CR') {
            assert parsed.success
        }

        when:
        def result = scanner.locate('nl-doc', "nl-${style}@r1", source, docForScan)
        def box = result.regions[0]
        def replacement = "new${nl}body"
        def updated = box.bodySpan.splice(source, replacement)

        then:
        result.resolved
        box.bodyText == "old${nl}line"
        Arrays.equals(
                source.substring(0, box.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                updated.substring(0, box.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                source.substring(box.bodySpan.end).getBytes(StandardCharsets.UTF_8),
                updated.substring(box.bodySpan.start + replacement.length()).getBytes(StandardCharsets.UTF_8))
        updated == "Header${nl}Intro (Box)<-{new${nl}body} after${nl}Footer${nl}"

        where:
        style   | nl
        'LF'    | '\n'
        'CRLF'  | '\r\n'
        'CR'    | '\r'
    }

    def "mixed LF, CRLF, and CR line endings preserve every untouched byte verbatim"() {
        given:
        def source = "A\r\nB\rC\n(One)<-{x\r\ny}\rD\n(Two)<-{z\rw}\r\nEnd\n"
        def parsed = docSource.parse('mixed@r1', source)
        assert parsed.success

        when:
        def result = scanner.locate('mixed', 'mixed@r1', source, parsed.doc)
        def one = result.regions[0]
        def replacement = 'P\r\nQ'
        def updated = one.bodySpan.splice(source, replacement)

        then:
        result.resolved
        result.regions.size() == 2
        one.bodyText == 'x\r\ny'
        result.regions[1].bodyText == 'z\rw'
        Arrays.equals(
                source.substring(0, one.bodySpan.start).getBytes(StandardCharsets.UTF_8),
                updated.substring(0, one.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                source.substring(one.bodySpan.end).getBytes(StandardCharsets.UTF_8),
                updated.substring(one.bodySpan.start + replacement.length()).getBytes(StandardCharsets.UTF_8))
    }

    def "refuses null or empty inputs, revision mismatch, synthetic mismatched WtiDoc, and unbalanced braces"() {
        given:
        def source = 'Open (note)<-{hello}'
        def parsed = docSource.parse('r1', source)
        assert parsed.success

        when: 'null or empty inputs'
        def nullDocId = scanner.locate(null, 'r1', source, parsed.doc)
        def emptyDocId = scanner.locate('', 'r1', source, parsed.doc)
        def nullRev = scanner.locate('doc', null, source, parsed.doc)
        def nullSource = scanner.locate('doc', 'r1', null, parsed.doc)
        def nullDoc = scanner.locate('doc', 'r1', source, null)

        then:
        [nullDocId, emptyDocId, nullRev, nullSource, nullDoc].every {
            !it.resolved && it.status == WtiRegionLookupResult.Status.UNMAPPED
        }

        when: 'revision mismatch'
        def stale = scanner.locate('doc', 'r2', source, parsed.doc)

        then:
        !stale.resolved
        stale.status == WtiRegionLookupResult.Status.STALE_REVISION
        stale.regions.empty

        when: 'synthetic WtiDoc with wrong embed label'
        def wrongLabelEmbed = new WtiDocEmbed('0.0.0.0', 'other', true, true, [])
        def wrongLabelDoc = new WtiDoc('r1', [new WtiDocSection('0.0', [new WtiDocRow('0.0.0', [wrongLabelEmbed], 0)])])
        def labelMismatch = scanner.locate('doc', 'r1', source, wrongLabelDoc)

        then:
        !labelMismatch.resolved
        labelMismatch.status == WtiRegionLookupResult.Status.AMBIGUOUS

        when: 'synthetic WtiDoc with wrong inline flag'
        def wrongInlineEmbed = new WtiDocEmbed('0.0.0.0', 'note', false, true, [])
        def wrongInlineDoc = new WtiDoc('r1', [new WtiDocSection('0.0', [new WtiDocRow('0.0.0', [wrongInlineEmbed], 0)])])
        def inlineMismatch = scanner.locate('doc', 'r1', source, wrongInlineDoc)

        then:
        !inlineMismatch.resolved
        inlineMismatch.status == WtiRegionLookupResult.Status.AMBIGUOUS

        when: 'synthetic WtiDoc with wrong small flag'
        def wrongSmallEmbed = new WtiDocEmbed('0.0.0.0', 'note', true, false, [])
        def wrongSmallDoc = new WtiDoc('r1', [new WtiDocSection('0.0', [new WtiDocRow('0.0.0', [wrongSmallEmbed], 0)])])
        def smallMismatch = scanner.locate('doc', 'r1', source, wrongSmallDoc)

        then:
        !smallMismatch.resolved
        smallMismatch.status == WtiRegionLookupResult.Status.AMBIGUOUS

        when: 'synthetic WtiDoc with wrong embed count'
        def countMismatch = scanner.locate('doc', 'r1', source, WtiDoc.empty('r1'))

        then:
        !countMismatch.resolved
        countMismatch.status == WtiRegionLookupResult.Status.AMBIGUOUS

        when: 'unclosed embed brace accepted by legacy Wti.jjt at EOF'
        def unclosedSource = 'Open (note)<-{missing close'
        def unclosedParsed = docSource.parse('u1', unclosedSource)
        def unclosedResult = scanner.locate('doc', 'u1', unclosedSource, unclosedParsed.doc)

        then:
        unclosedParsed.success
        !unclosedResult.resolved
        unclosedResult.status in [WtiRegionLookupResult.Status.UNMAPPED, WtiRegionLookupResult.Status.AMBIGUOUS]

        when: 'stray closing brace'
        def strayResult = scanner.locate('doc', 'r1', 'before } after', WtiDoc.empty('r1'))

        then:
        !strayResult.resolved
        strayResult.status in [WtiRegionLookupResult.Status.UNMAPPED, WtiRegionLookupResult.Status.AMBIGUOUS]
    }

    def "escaped closing brace inside embed body stays inside body while double backslash allows closing"() {
        given:
        def escapedSource = 'Wrap (esc)<-{literal \\} stays inside}'
        def escapedParsed = docSource.parse('esc@r1', escapedSource)
        def doubleSlashSource = 'Wrap (slash)<-{path\\\\} after'
        def doubleSlashParsed = docSource.parse('ds@r1', doubleSlashSource)

        when:
        def escapedResult = scanner.locate('esc', 'esc@r1', escapedSource, escapedParsed.doc)
        def doubleSlashResult = scanner.locate('ds', 'ds@r1', doubleSlashSource, doubleSlashParsed.doc)

        then:
        escapedParsed.success
        escapedResult.resolved
        escapedResult.regions[0].bodyText == 'literal \\} stays inside'
        doubleSlashParsed.success
        doubleSlashResult.resolved
        doubleSlashResult.regions[0].bodyText == 'path\\\\'
    }

    def "section starting with permalink drops embed from WtiLegacyDocSource and scanner fails closed"() {
        given:
        def source = '[sec-id] (dropped)<-{body}\n'
        def parsed = docSource.parse('drop@r1', source)

        when:
        def result = scanner.locate('drop', 'drop@r1', source, parsed.doc)

        then:
        parsed.success
        flattenEmbeds(parsed.doc).empty
        !result.resolved
        result.status == WtiRegionLookupResult.Status.AMBIGUOUS
    }

    private static List<WtiDocEmbed> flattenEmbeds(WtiDoc document) {
        def out = []
        collectFromSections(document.sections, out)
        return out
    }

    private static void collectFromSections(List<WtiDocSection> sections, List<WtiDocEmbed> out) {
        for (WtiDocSection section : sections) {
            for (WtiDocRow row : section.rows) {
                for (def item : row.items) {
                    if (item instanceof WtiDocEmbed) {
                        def embed = item as WtiDocEmbed
                        out.add(embed)
                        collectFromSections(embed.body, out)
                    }
                }
            }
        }
    }
}
