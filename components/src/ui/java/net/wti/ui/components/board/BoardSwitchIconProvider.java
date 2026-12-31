package net.wti.ui.components.board;

import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/// Resolves an optional icon {@link Drawable} for a {@link BoardSwitchItem}.
///
/// Implementations must stay pure and must not perform IO or network calls.
/// Return {@code null} to fall back to the default icon drawable or text badge.
@FunctionalInterface
public interface BoardSwitchIconProvider {

    /// Returns the icon drawable for {@code item}, or {@code null} if unavailable.
    Drawable iconFor(BoardSwitchItem item, Skin skin);

    /// Default provider that looks up {@link BoardSwitchItem#getIconKey()} in the active {@link Skin}.
    BoardSwitchIconProvider SKIN_DEFAULT = new BoardSwitchIconProvider() {
        @Override
        public Drawable iconFor(final BoardSwitchItem item, final Skin skin) {
            if (item == null || skin == null || item.getIconKey() == null) {
                return null;
            }
            return skin.optional(item.getIconKey(), Drawable.class);
        }
    };
}
