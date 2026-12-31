package com.movablecamera.client;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.settings.values.numeric.ValueDouble;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Editor for one binding switch ({@link AnchorSegment}): its start tick, whether it follows a
 * character or fixes the layer in the world, the character, follow-pitch, and the anchor offset in
 * the binding's reference frame. All edits are written through the value system immediately; on
 * close the schedule is re-sorted and the clip panel refreshes.
 */
public class UISegmentEditOverlay extends UIOverlayPanel
{
    private final Film film;
    private final MovableCameraClip clip;
    private final AnchorSegment segment;
    private final Runnable onChanged;

    private UIButton entityButton;
    private UIToggle followPitch;
    private UICirculate mode;

    public UISegmentEditOverlay(Film film, MovableCameraClip clip, AnchorSegment segment, Runnable onChanged)
    {
        super(MCKeys.SEG_EDIT_TITLE);

        this.film = film;
        this.clip = clip;
        this.segment = segment;
        this.onChanged = onChanged;

        UIElement body = new UIElement();
        body.relative(this.content).xy(8, 6).w(1F, -16).h(1F, -12);
        body.column(4).stretch().vertical().height(20);

        /* Start tick (clip-relative). */
        body.add(UI.label(MCKeys.SEG_START));
        body.add(this.floatTrackpad(segment.start));

        /* Binding kind: fixed world pose or character frame. */
        body.add(UI.label(MCKeys.SEG_BINDING));
        this.mode = new UICirculate((b) -> this.onModeChanged(b.getValue()));
        this.mode.addLabel(MCKeys.MODE_WORLD);
        this.mode.addLabel(MCKeys.BIND_CHARACTER);
        body.add(this.mode);

        this.entityButton = new UIButton(IKey.EMPTY, (b) -> this.openEntityPicker());
        body.add(this.entityButton);

        this.followPitch = new UIToggle(MCKeys.FOLLOW_PITCH, segment.followPitch.get(), (t) -> BaseValue.edit(segment.followPitch, (v) -> v.set(t.getValue())));
        body.add(this.followPitch);

        body.add(UI.label(MCKeys.SEG_OFFSET_POS));
        body.add(UI.row(this.pointTrackpad(segment.pos, 0), this.pointTrackpad(segment.pos, 1), this.pointTrackpad(segment.pos, 2)));

        body.add(UI.label(MCKeys.SEG_OFFSET_ROT));
        body.add(UI.row(this.doubleTrackpad(segment.yaw), this.doubleTrackpad(segment.pitch), this.doubleTrackpad(segment.roll)));

        UIButton remove = new UIButton(MCKeys.SEG_REMOVE, (b) ->
        {
            BaseValue.edit(clip, (c) -> clip.segments.removeSegment(segment));
            this.close();
        });
        remove.color(0x8c2f2f);

        UIButton done = new UIButton(UIKeys.GENERAL_OK, (b) -> this.close());

        body.add(UI.row(remove, done));
        this.content.add(body);

        this.refreshLabels();

        this.onClose((event) ->
        {
            BaseValue.edit(clip, (c) -> clip.segments.sortByStart());

            if (this.onChanged != null)
            {
                this.onChanged.run();
            }
        });
    }

    private void refreshLabels()
    {
        boolean entity = this.segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY;

        this.mode.setValue(entity ? MovableCameraClip.ANCHOR_ENTITY : MovableCameraClip.ANCHOR_WORLD);
        this.entityButton.setVisible(entity);
        this.followPitch.setVisible(entity);
        this.entityButton.label = IKey.constant(this.entityLabel());
    }

    private String entityLabel()
    {
        String id = this.segment.entity.get();

        if (id == null || id.isEmpty())
        {
            return MCKeys.ENTITY_NONE.get();
        }

        Replay replay = this.film == null ? null : this.film.replays.getById(id);

        return replay == null ? "#" + id : replay.getName();
    }

    private void onModeChanged(int value)
    {
        int old = this.segment.mode.get();

        if (old == value)
        {
            this.refreshLabels();

            return;
        }

        float filmTime = this.clip.tick.get() + this.segment.start.get();
        Rig offset = this.segment.offset();
        String entityId = this.segment.entity.get();

        if (value == MovableCameraClip.ANCHOR_WORLD)
        {
            /* Character -> world: freeze the world anchor at the switch tick,
             * A_world = E(T) o Offset, so the switch keeps its world pose. */
            Replay replay = entityId == null || entityId.isEmpty() || this.film == null ? null : this.film.replays.getById(entityId);

            if (replay != null)
            {
                offset = RigMath.compose(MovableCameraClip.replayEntityFrame(replay, filmTime, this.segment.followPitch.get()), offset);
            }

            Rig converted = offset;
            BaseValue.edit(this.clip, (c) ->
            {
                this.segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
                this.segment.setOffset(converted);
                this.segment.entity.set("");
            });
        }
        else
        {
            /* World -> character: O = E(T)^-1 o A_world(T); the first available replay is used when
             * none is bound yet (the user can pick another one right after). */
            Replay replay = entityId == null || entityId.isEmpty() || this.film == null ? null : this.film.replays.getById(entityId);

            if (replay == null && this.film != null && !this.film.replays.getList().isEmpty())
            {
                replay = this.film.replays.getList().get(0);
            }

            if (replay == null)
            {
                this.refreshLabels();

                return;
            }

            Rig converted = RigMath.relative(MovableCameraClip.replayEntityFrame(replay, filmTime, this.segment.followPitch.get()), offset);
            String chosenId = replay.getId();

            BaseValue.edit(this.clip, (c) ->
            {
                this.segment.mode.set(MovableCameraClip.ANCHOR_ENTITY);
                this.segment.entity.set(chosenId);
                this.segment.setOffset(converted);
            });
        }

        this.refreshLabels();
    }

    private void openEntityPicker()
    {
        UIContext context = this.getContext();

        if (context == null || this.film == null)
        {
            return;
        }

        Map<String, String> byLabel = new LinkedHashMap<>();
        UIListOverlayPanel picker = new UIListOverlayPanel(MCKeys.PICK_REPLAY_TITLE, null);

        picker.callback((picked) ->
        {
            String id = picked == null || picked.isEmpty() ? null : byLabel.get(picked.get(0));

            picker.close();

            if (id != null)
            {
                BaseValue.edit(this.segment.entity, (v) -> v.set(id));
                BaseValue.edit(this.segment.mode, (v) -> v.set(MovableCameraClip.ANCHOR_ENTITY));
                this.refreshLabels();
            }
        });

        for (Replay replay : this.film.replays.getList())
        {
            String label = replay.getName() + "  (" + replay.getId() + ")";

            byLabel.put(label, replay.getId());
            picker.addValues(Collections.singletonList(label));
        }

        UIOverlay.addOverlay(context, picker, 280, 0.55F);
    }

    private UITrackpad floatTrackpad(ValueFloat value)
    {
        UITrackpad trackpad = new UITrackpad((v) -> BaseValue.edit(value, (f) -> f.set(v.floatValue())));

        trackpad.limit(0D, 100000D);

        return this.bindTrackpad(trackpad, value::get);
    }

    private UITrackpad doubleTrackpad(ValueDouble value)
    {
        return this.bindTrackpad(new UITrackpad((v) -> BaseValue.edit(value, (d) -> d.set(v))), value::get);
    }

    private UITrackpad pointTrackpad(ValuePoint point, int axis)
    {
        return this.bindTrackpad(new UITrackpad((v) -> BaseValue.edit(point, (value) ->
        {
            Point p = value.get();

            if (axis == 0) p.x = v;
            else if (axis == 1) p.y = v;
            else p.z = v;

            value.set(p);
        })), () ->
        {
            Point p = point.get();

            return axis == 0 ? p.x : axis == 1 ? p.y : p.z;
        });
    }

    private UITrackpad bindTrackpad(UITrackpad trackpad, java.util.function.DoubleSupplier getter)
    {
        trackpad.valueBinding(() -> trackpad.setValue(getter.getAsDouble()));

        return trackpad;
    }
}
