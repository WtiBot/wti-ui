package net.wti.ui.components.board;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Scaling;

/// Builds a non-touchable icon actor for a board entry, falling back to a readable text badge.
final class BoardSwitcherIconSlot {

    private BoardSwitcherIconSlot() {
    }

    /// Creates an {@link Image} when a drawable resolves, or a single-line {@link Label} badge.
    static Actor create(
            final BoardSwitchItem item,
            final Skin skin,
            final BoardSwitcherStyle style,
            final BoardSwitchIconProvider iconProvider,
            final String actorName
    ) {
        final Drawable drawable = resolveDrawable(item, skin, style, iconProvider);
        final Actor iconActor;
        if (drawable != null) {
            iconActor = new Image(drawable, Scaling.fit);
        } else {
            final Label.LabelStyle labelStyle = style.iconBadgeLabelStyle != null
                    ? style.iconBadgeLabelStyle
                    : style.itemLabelStyle;
            final String badgeText = item != null ? item.resolvedIconBadge() : "?";
            final Label badge = new Label(badgeText, labelStyle);
            badge.setAlignment(Align.center);
            badge.setWrap(false);
            iconActor = badge;
        }
        iconActor.setName(actorName);
        iconActor.setTouchable(Touchable.disabled);
        return iconActor;
    }

    private static Drawable resolveDrawable(
            final BoardSwitchItem item,
            final Skin skin,
            final BoardSwitcherStyle style,
            final BoardSwitchIconProvider iconProvider
    ) {
        if (item != null && iconProvider != null) {
            final Drawable provided = iconProvider.iconFor(item, skin);
            if (provided != null) {
                return provided;
            }
        }
        if (item != null) {
            final Drawable fromSkin = BoardSwitchIconProvider.SKIN_DEFAULT.iconFor(item, skin);
            if (fromSkin != null) {
                return fromSkin;
            }
        }
        return style.defaultIcon;
    }
}
