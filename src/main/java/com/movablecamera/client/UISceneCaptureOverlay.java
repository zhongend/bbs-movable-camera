package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.ScrollDirection;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dialog that creates a character-camera preset (or a pure character preset when no movable camera
 * layer is selected): the chosen replays — and the selected camera layer, if any — become one
 * self-contained relative-coordinate package.
 *
 * <p>When the camera layer references a character, that character is forced in and locked: it is
 * the package's reference frame, so the preset would not be self-contained (or portable across
 * saves) without it.</p>
 */
public class UISceneCaptureOverlay extends UIOverlayPanel
{
    public interface CaptureCallback
    {
        /** Returns true only when the preset was captured and persisted; false keeps the dialog open. */
        boolean captured(String name, String category, String tags, String description, List<Replay> replays);
    }

    private final Film film;
    private final MovableCameraClip clip;
    private final CaptureCallback callback;

    private final Map<String, Boolean> chosen = new LinkedHashMap<>();
    private final Set<String> lockedIds = new LinkedHashSet<>();
    private final UITextbox name;
    private final UITextbox category;
    private final UITextbox tags;
    private final UITextbox description;

    public UISceneCaptureOverlay(Film film, MovableCameraClip clip, CaptureCallback callback)
    {
        super(clip != null ? MCKeys.BROWSE_CAPTURE_SCENE_TITLE : MCKeys.BROWSE_CAPTURE_CHARS_TITLE);

        this.film = film;
        this.clip = clip;
        this.callback = callback;

        String primaryId = null;

        if (clip != null)
        {
            /* Lock the reference character plus every character used by binding switches. */
            for (String id : clip.referencedCharacterIds())
            {
                if (id != null && !id.isEmpty() && film.replays.getById(id) != null)
                {
                    this.lockedIds.add(id);

                    if (primaryId == null)
                    {
                        primaryId = id;
                    }
                }
            }
        }

        UILabel hint = new UILabel(clip != null ? MCKeys.BROWSE_CAPTURE_SCENE_HINT : MCKeys.BROWSE_CAPTURE_CHARS_HINT, 0xaaaaaa);
        hint.relative(this.content).xy(8, 6).w(1F, -16).h(18);

        UIScrollView list = new UIScrollView(ScrollDirection.VERTICAL);
        list.relative(this.content).xy(8, 28).w(1F, -16).h(1F, -172);
        list.column(3).stretch().vertical().height(20);
        list.scroll.cancelScrolling();

        List<Replay> replays = film.replays.getList();

        if (replays.isEmpty())
        {
            list.add(UI.label(MCKeys.BROWSE_CAPTURE_NO_REPLAYS));
        }

        for (Replay replay : replays)
        {
            String id = replay.getId();

            if (this.lockedIds.contains(id))
            {
                this.chosen.put(id, true);
                list.add(UI.label(IKey.constant("● " + replay.getName() + "  ·  " + MCKeys.ENTITY_BOUND_TOOLTIP.get()), 20, 0x8fd3ff));
            }
            else
            {
                this.chosen.put(id, false);
                list.add(new UIToggle(IKey.constant(replay.getName()), false, (toggle) -> this.chosen.put(id, toggle.getValue())));
            }
        }

        this.name = new UITextbox(100, (t) -> {});
        this.name.placeholder(MCKeys.META_NAME);
        this.name.relative(this.content).x(8).y(1F, -138).w(1F, -16).h(18);

        this.category = new UITextbox(100, (t) -> {});
        this.category.placeholder(MCKeys.META_CATEGORY);

        /* Borrowed from BBS replay presets: the character's replay folder travels with it, so a
         * bundled character seeds the preset's category field (editable). */
        Replay referenceForCategory = primaryId != null ? film.replays.getById(primaryId) : null;

        if (referenceForCategory != null && referenceForCategory.category.get() != null)
        {
            this.category.setText(referenceForCategory.category.get());
        }

        this.category.relative(this.content).x(8).y(1F, -116).w(1F, -16).h(18);

        this.tags = new UITextbox(200, (t) -> {});
        this.tags.placeholder(MCKeys.META_TAGS);
        this.tags.relative(this.content).x(8).y(1F, -94).w(1F, -16).h(18);

        this.description = new UITextbox(300, (t) -> {});
        this.description.placeholder(MCKeys.META_DESCRIPTION);
        this.description.relative(this.content).x(8).y(1F, -72).w(1F, -16).h(18);

        UIButton confirm = new UIButton(MCKeys.BTN_CREATE_PRESET, (b) -> this.createPreset());
        UIButton cancel = new UIButton(UIKeys.GENERAL_CLOSE, (b) -> this.close());

        UIElement buttons = UI.row(confirm, cancel);
        buttons.relative(this.content).x(8).y(1F, -46).w(1F, -16).h(20);

        this.content.add(hint, list, this.name, this.category, this.tags, this.description, buttons);
    }

    private void createPreset()
    {
        List<Replay> selected = this.collectSelected();

        if (this.clip == null && selected.isEmpty())
        {
            PresetUi.notify(this.getContext(), true, MCKeys.MSG_PICK_CHARACTER.get());

            return;
        }

        String sceneName = this.name.getText() == null ? "" : this.name.getText().trim();

        if (sceneName.isEmpty())
        {
            sceneName = this.clip != null ? MCKeys.NEW_SCENE_DEFAULT_NAME.get() : MCKeys.NEW_CHARS_DEFAULT_NAME.get();
        }

        boolean created = this.callback.captured(
            sceneName,
            this.category.getText(),
            this.tags.getText(),
            this.description.getText(),
            selected
        );

        if (created)
        {
            this.close();
        }
    }

    private List<Replay> collectSelected()
    {
        List<Replay> selected = new ArrayList<>();

        for (Replay replay : this.film.replays.getList())
        {
            String id = replay.getId();

            if (this.lockedIds.contains(id) || Boolean.TRUE.equals(this.chosen.get(id)))
            {
                selected.add(replay);
            }
        }

        return selected;
    }
}
