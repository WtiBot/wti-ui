package net.wti.ui.quest.impl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

class ChecklistDefinitionDetailsSpec extends Specification {
    def 'current definition is labeled in the same details without replacing the original text'() {
        given:
        def row = row('Original run text', QuestStatus.ACTIVE,
                new ChecklistSnapshot.DefinitionText('Updated title', 'New line one\nNew line two'))

        expect:
        ChecklistDescription.displayText(row) == 'Original run text\n\nCurrent quest definition (read only)\nUpdated title\nNew line one\nNew line two'
        row.description == 'Original run text'
        row.title == 'Original title'
    }

    def 'ordinary unchanged or finished rows keep the existing wording'() {
        expect:
        ChecklistDescription.displayText(row('Original run text', QuestStatus.ACTIVE, null)) == 'Original run text'
        ChecklistDescription.displayText(row('Recorded snapshot', QuestStatus.FINISHED,
                new ChecklistSnapshot.DefinitionText('Not a historical edit', 'Current text'))) == 'Recorded snapshot'
    }

    def 'explicitly cleared definition text does not erase the occurrence'() {
        expect:
        ChecklistDescription.displayText(row('Recorded snapshot', QuestStatus.ACTIVE,
                new ChecklistSnapshot.DefinitionText('Original title', null))) ==
                'Recorded snapshot\n\nCurrent quest definition (read only)\nNo description'
    }


    def 'visually blank descriptions do not create a revision label'() {
        given:
        def row = row('  ', QuestStatus.ACTIVE, new ChecklistSnapshot.DefinitionText('Original title', null))
        expect:
        row.currentDefinitionText == null
        ChecklistDescription.displayText(row) == '  '
    }


    def 'the existing scene2d description actor keeps the per-run preview collapsed and shows comparison only when expanded'() {
        given:
        def row = row(original, QuestStatus.ACTIVE,
                new ChecklistSnapshot.DefinitionText('Original title', 'Shared source instructions'))
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        def skin = new Skin()
        skin.add('default', new Label.LabelStyle(font, Color.WHITE))
        def description = new ChecklistDescription(skin, 'definition',
                ChecklistDescription.displayText(row), 'occurrence', new HashSet<String>())
        Label text = description.findActor('description:definition')
        Label toggle = description.findActor('description-toggle:definition')

        expect:
        text.text.toString() == preview
        toggle.visible
        toggle.text.toString() == 'More'

        when:
        description.showFull(true)

        then:
        text.text.toString() == preview + '\n\nCurrent quest definition (read only)\nShared source instructions'
        toggle.text.toString() == 'Less'

        when:
        description.showFull(false)

        then:
        text.text.toString() == preview
        toggle.text.toString() == 'More'
        row.description == original

        cleanup:
        skin?.dispose()
        font?.dispose()

        where:
        original                | preview
        'My short per-run edit' | 'My short per-run edit'
        null                    | 'No description for this run'
    }

    private static ChecklistSnapshot.Entry row(String original, QuestStatus status, ChecklistSnapshot.DefinitionText current) {
        new ChecklistSnapshot.Entry('definition', 'occurrence', 'Original title', original, 1, status,
                true, true, null, 0, false, null, current)
    }
}
