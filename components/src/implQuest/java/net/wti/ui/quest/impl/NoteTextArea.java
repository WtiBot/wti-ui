package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;

/** The stock text selection owns a drag starting in the editor, not its surrounding pane. */
final class NoteTextArea extends TextArea {
    NoteTextArea(String text, Skin skin) {
        super(text, skin);
        // Installed after TextArea's own input listener. Stop the handled press from bubbling
        // to the ScrollPane flick listener without cancelling it or adding another touch focus.
        addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!isDisabled() && (button==Input.Buttons.LEFT || button==-1)) event.stop();
                return false;
            }
        });
    }
}
