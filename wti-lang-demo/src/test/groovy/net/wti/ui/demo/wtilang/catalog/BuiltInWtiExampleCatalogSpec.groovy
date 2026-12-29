package net.wti.ui.demo.wtilang.catalog

import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import spock.lang.Specification

/// Verifies loading, uniqueness, immutability, status coverage, and lookup behavior for
/// BuiltInWtiExampleCatalog against the 13 bundled .wti resources.
class BuiltInWtiExampleCatalogSpec extends Specification {

    def "loads all 13 unique non-empty examples with pinned legacy dialect metadata"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def expectedPin = WtiDialectPin.legacyPinned()

        when:
        def entries = catalog.entries

        then:
        entries.size() == 13
        entries*.id.unique(false).size() == 13
        entries.every { it.sourceText != null && !it.sourceText.trim().isEmpty() }
        entries.every { it.title != null && !it.title.trim().isEmpty() }
        entries.every { it.status != null }
        entries.every { it.testReference != null && !it.testReference.trim().isEmpty() }
        catalog.dialectPin.wtiUiCommit == expectedPin.wtiUiCommit
        catalog.dialectPin.parserRepoCommit == expectedPin.parserRepoCommit
        catalog.dialectPin.grammarCommit == expectedPin.grammarCommit
        catalog.dialectPin.grammarSha256 == expectedPin.grammarSha256
        catalog.dialectPin.dialectLabel == expectedPin.dialectLabel
        catalog.dialectPin.rendererLabel == expectedPin.rendererLabel
    }

    def "covers all three honest feature statuses"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()

        when:
        def statuses = catalog.entries*.status as Set

        then:
        statuses.containsAll([
            WtiFeatureStatus.WORKS,
            WtiFeatureStatus.PARTIAL,
            WtiFeatureStatus.UNSUPPORTED
        ])
    }

    def "findById returns the exact entry for known ids and null for unknown or null ids"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()

        expect:
        catalog.findById(id)?.id == expectedId

        where:
        id                         | expectedId
        '01-plain-and-sections'    | '01-plain-and-sections'
        '06-nested-inline-small'   | '06-nested-inline-small'
        '12-malformed-syntax'      | '12-malformed-syntax'
        '13-combined-showcase'     | '13-combined-showcase'
        'does-not-exist'           | null
        null                       | null
    }

    def "getEntries returns an unmodifiable list"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()

        when:
        catalog.entries.add(catalog.entries.first())

        then:
        thrown(UnsupportedOperationException)
    }

    def "expected example ids match the ordered catalog set"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()

        expect:
        catalog.entries*.id == [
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
            '12-malformed-syntax',
            '13-combined-showcase'
        ]
    }
}
