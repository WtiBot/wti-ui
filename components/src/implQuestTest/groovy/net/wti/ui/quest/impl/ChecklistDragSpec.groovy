package net.wti.ui.quest.impl

import spock.lang.Specification
import spock.lang.Unroll

class ChecklistDragSpec extends Specification {
    /** Each row is 100 high from the top down: a(b(c, d), e), f, g(h). */
    def rows = [['a', null, 0], ['b', 'a', 1], ['c', 'b', 2], ['d', 'b', 2], ['e', 'a', 1], ['f', null, 0], ['g', null, 0], ['h', 'g', 1]]
            .withIndex().collect { row, i -> new ChecklistDrag.Row(row[0], row[1], row[2], null).at((row[2] * 24) as float, (800 - i * 100) as float, (700 - i * 100) as float) }
            .with { all -> all.each { row -> row.first = all.find { it.parent == row.quest }?.quest }; all }

    private String aim(String quest, String row, float share, float x = 1000) {
        def over = ChecklistDrag.find(rows, row)
        def drop = ChecklistDrag.target(rows, quest, x, (over.top - share * 100) as float)
        drop == null ? 'none' : "${drop.parent ?: 'top'}<${drop.before ?: 'end'}"
    }

    @Unroll
    def 'dragging #quest to #share of #row at #x lands at #place'() {
        expect:
        aim(quest, row, share as float, x as float) == place

        where:
        quest | row | share | x    || place
        'f'   | 'a' | 0.1   | 1000 || 'top<a'
        'f'   | 'a' | 0.5   | 1000 || 'a<b'
        'f'   | 'a' | 0.9   | 1000 || 'a<b'
        'f'   | 'c' | 0.9   | 1000 || 'b<d'
        'f'   | 'd' | 0.9   | 1000 || 'b<end'
        'f'   | 'd' | 0.9   | 30   || 'a<e'
        'f'   | 'd' | 0.9   | 0    || 'a<e'
        'g'   | 'e' | 0.9   | 0    || 'top<f'
        'c'   | 'd' | 0.9   | 1000 || 'b<end'
        'd'   | 'c' | 0.1   | 1000 || 'b<c'
        'e'   | 'h' | 0.9   | 0    || 'top<end'
        'c'   | 'f' | 0.5   | 1000 || 'f<end'
        'a'   | 'h' | 0.5   | 1000 || 'h<end'
        'd'   | 'b' | 0.5   | 1000 || 'b<c'
        'c'   | 'a' | 0.5   | 1000 || 'a<b'
    }

    @Unroll
    def 'dropping #quest at #share of #row changes nothing'() {
        expect:
        aim(quest, row, share as float) == 'none'

        where:
        quest | row | share
        'c'   | 'd' | 0.1
        'd'   | 'c' | 0.9
        'c'   | 'b' | 0.5
        'h'   | 'g' | 0.5
        'a'   | 'a' | 0.5
        'a'   | 'd' | 0.5
        'f'   | 'g' | 0.1
        'h'   | 'g' | 0.9
    }

    def 'above the first row and below the last one still name a place'() {
        expect:
        ChecklistDrag.target(rows, 'f', 0, 2000).before == 'a'
        ChecklistDrag.target(rows, 'f', 0, -2000).with { it.parent == null && it.before == null }
    }

    @Unroll
    def 'the space under a goal is outside of it: #quest goes to #place'() {
        given: 'a(b, c) with 40 free below, then d'
        def spaced = [['a', null, 0, 400, 350], ['b', 'a', 1, 340, 300], ['c', 'a', 1, 290, 250], ['d', null, 0, 210, 160]]
                .collect { q, parent, depth, top, bottom -> new ChecklistDrag.Row(q, parent, depth, null).at((depth * 24) as float, top as float, bottom as float) }
        spaced[0].first = 'b'

        when:
        def drop = ChecklistDrag.target(spaced, quest, 1000, y as float)

        then:
        (drop == null ? 'none' : "${drop.parent ?: 'top'}<${drop.before ?: 'end'}") == place

        where:
        quest | y   || place
        'b'   | 255 || 'a<end'
        'b'   | 230 || 'top<d'
        'c'   | 255 || 'none'
        'c'   | 230 || 'top<d'
        'd'   | 230 || 'none'
        'd'   | 245 || 'a<end'
        'a'   | 230 || 'none'
    }
}
