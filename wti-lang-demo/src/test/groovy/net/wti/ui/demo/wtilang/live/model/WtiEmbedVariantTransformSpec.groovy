package net.wti.ui.demo.wtilang.live.model

import de.mocra.cy.lang.ast.Document
import de.mocra.cy.lang.ast.Embed
import de.mocra.cy.lang.parse.Reparser
import spock.lang.Specification
import spock.lang.Unroll

import static net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.INLINE_LARGE
import static net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.INLINE_SMALL
import static net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.SEPARATE_LARGE
import static net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.SEPARATE_SMALL

class WtiEmbedVariantTransformSpec extends Specification {
    @Unroll
    def "changing #raw to #variant keeps the same semantic label and all non-header text"() {
        given:
        String prefix = 'Before \u2603 '
        String gap = ' \t'
        String tail = '\r\nbody [nested]->{keep (me)}\r\n} and after'
        String original = prefix + raw + gap + '->' + gap + '{' + tail
        Document oldDoc = Document.parse(original)
        Embed oldEmbed = soleTopLevelEmbed(oldDoc)
        int caret = original.indexOf('keep') + 2

        when:
        def plan = WtiDocumentTransform.changeEmbedVariant(original, oldEmbed.syntax(), caret, variant)
        String changed = plan.edit.applyTo(original)
        Document newDoc = Document.parse(changed)
        Embed newEmbed = soleTopLevelEmbed(newDoc)
        Document incremental = Document.of(Reparser.reparse(oldDoc.result(), plan.edit).result())

        then:
        oldDoc.result().diagnostics().empty
        newDoc.result().diagnostics().empty
        incremental.result().diagnostics().empty
        incremental.source() == changed
        soleTopLevelEmbed(incremental).label() == text
        oldEmbed.label() == text
        newEmbed.label() == text
        newEmbed.isClosed()
        WtiParserContextHelper.variantOf(newEmbed.syntax()) == variant
        plan.edit.start() == prefix.length()
        plan.edit.end() == original.indexOf(tail)
        changed == prefix + rewritten + gap + variant.getArrow() + gap + '{' + tail
        changed.substring(plan.newCaret) == original.substring(caret)

        when: 'return to the original variant, then convert again'
        def reverse = WtiDocumentTransform.changeEmbedVariant(
                changed, newEmbed.syntax(), plan.newCaret, WtiParserContextHelper.variantOf(oldEmbed.syntax()))
        String roundTrip = reverse.edit.applyTo(changed)
        Document roundDoc = Document.parse(roundTrip)
        Embed roundEmbed = soleTopLevelEmbed(roundDoc)
        def repeat = WtiDocumentTransform.changeEmbedVariant(roundTrip, roundEmbed.syntax(), reverse.newCaret, variant)

        then:
        roundDoc.result().diagnostics().empty
        roundEmbed.label() == text
        roundTrip.endsWith(tail)
        repeat.edit.applyTo(roundTrip) == changed

        where:
        raw                                 | rewritten                             | variant        | text
        '[see (v2)]'                         | '(see \\(v2\\))'                      | INLINE_LARGE   | 'see (v2)'
        '(read [a] & [b])'                   | '[read \\[a\\] & \\[b\\]]'            | SEPARATE_SMALL | 'read [a] & [b]'
        '[see \\(v1\\) and (v2)]'            | '(see \\(v1\\) and \\(v2\\))'         | INLINE_SMALL   | 'see (v1) and (v2)'
        '[path \\\\(tmp) with \\q \\]]'      | '(path \\\\\\(tmp\\) with \\q \\])'   | INLINE_LARGE   | 'path \\(tmp) with \\q ]'
        '(used \\[literal\\] and [new])'     | '[used \\[literal\\] and \\[new\\]]'  | SEPARATE_LARGE | 'used [literal] and [new]'
        '[click \\] (v2,\r\n  again)]'       | '(click \\] \\(v2,\r\n  again\\))'   | INLINE_LARGE   | 'click ] (v2,\r\n  again)'
    }

    def "toggling size preserves whitespace, escapes and a caret before the opener"() {
        given:
        String original = 'Preamble [note \\(v2\\)]\t ->  {body}'
        Embed embed = soleTopLevelEmbed(Document.parse(original))

        when:
        def plan = WtiDocumentTransform.changeEmbedVariant(original, embed.syntax(), 2, SEPARATE_SMALL)

        then:
        plan.edit.applyTo(original) == 'Preamble [note \\(v2\\)]\t <-  {body}'
        plan.newCaret == 2
        WtiDocumentTransform.changeEmbedVariant(original, embed.syntax(), 2, SEPARATE_LARGE) == null
    }

    private static Embed soleTopLevelEmbed(Document document) {
        List<Embed> embeds = document.sections().collectMany { it.embeds() }
        assert embeds.size() == 1
        return embeds[0]
    }
}
