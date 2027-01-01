package com.movablecamera.client;

import com.movablecamera.clip.AnchorSegment;
import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Rig;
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
    private final java.util.function.DoubleSupplier cursorTicks;

    private UIButton entityButton;
    private UIToggle followPitch;
    private UICirculate mode;

    public UISegmentEditOverlay(Film film, MovableCameraClip clip, AnchorSegment segment, Runnable onChanged)
    {
        this(film, clip, segment, onChanged, null);
    }

    public UISegmentEditOverlay(Film film, MovableCameraClip clip, AnchorSegment segment, Runnable onChanged, java.util.function.DoubleSupplier cursorTicks)
    {
        super(MCKeys.SEG_EDIT_TITLE);

        this.film = film;
        this.clip = clip;
        this.segment = segment;
        this.onChanged = onChanged;
        this.cursorTicks = cursorTicks;

        UIElement body = new UIElement();
        body.relative(this.content).xy(8, 6).w(1F, -16).h(1F, -12);
        body.column(4).stretch().vertical().height(20);

        /* Start tick (clip-relative). Moving it keeps the switch continuous at the new time. */
        body.add(UI.label(MCKeys.SEG_START));
        body.add(this.startTrackpad());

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
            /* Never delete segments on close: keep sorted; changeStart already resolves collisions. */
            BaseValue.edit(clip, (c) -> clip.segments.sortByStart());

            if (this.onChanged != null)
            {
                this.onChanged.run();
            }
        });
    }

    private UITrackpad startTrackpad()
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.changeStart(v.floatValue()));

        trackpad.limit(0D, 100000D);
        trackpad.valueBinding(() -> trackpad.setValue(this.segment.start.get()));

        return trackpad;
    }

    /**
     * Moves the switch to a clamped new time and re-solves its offset so the world anchor stays
     * continuous with the previous binding at the new switch tick (no unexplained jump).
     */
    private void changeStart(float requested)
    {
        float duration = this.clip.duration.get();
        float newStart = Math.max(0F, Math.min(Math.max(0F, duration), requested));
        float oldStart = this.segment.start.get();

        if (newStart == oldStart)
        {
            return;
        }

        /* Resolve collision to the actual free start FIRST so the offset is solved at the exact time
         * that gets written. Other segments' starts are never moved and no binding is deleted. */
        float freeStart = this.clip.segments.findFreeStart(newStart, duration, this.segment);
        float filmTime = this.clip.tick.get() + freeStart;
        MovableCameraClip.FrameLookup frames = MovableCameraClip.curveFrames(this.film, filmTime);
        Rig previousWorld = this.clip.bindingWorldBefore(this.segment, freeStart, frames);
        Rig newOffset = null;

        if (this.segment.mode.get() == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = this.segment.entity.get();

            if (id != null && !id.isEmpty() && frames != null)
            {
                Rig frame = frames.frame(id, this.segment.followPitch.get());

                if (frame != null)
                {
                    newOffset = com.movablecamera.core.RigMath.relative(frame, previousWorld);
                }
            }
        }
        else
        {
            newOffset = previousWorld;
        }

        final Rig offset = newOffset;
        final float finalStart = freeStart;

        BaseValue.edit(this.clip, (c) ->
        {
            float written = this.clip.segments.setStartClamped(this.segment, finalStart, duration);

            if (offset != null && Math.abs(written - finalStart) < 1E-5F)
            {
                this.segment.setOffset(offset);
            }
        });

        if (this.onChanged != null)
        {
            this.onChanged.run();
        }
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

    /** Reference local tick for no-jump conversion: cursor tick inside segment, else switch tick. */
    private float referenceTime()
    {
        if (this.cursorTicks == null)
        {
            return this.segment.start.get();
        }

        float cursorLocal = (float) this.cursorTicks.getAsDouble() - this.clip.tick.get();

        return this.clip.segmentReferenceTime(this.segment, cursorLocal);
    }

    private void onModeChanged(int value)
    {
        int old = this.segment.mode.get();

        if (old == value)
        {
            this.refreshLabels();

            return;
        }

        float segTime = this.referenceTime();
        float filmTime = this.clip.tick.get() + segTime;
        MovableCameraClip.FrameLookup frames = MovableCameraClip.curveFrames(this.film, filmTime);

        if (value == MovableCameraClip.ANCHOR_WORLD)
        {
            /* Character -> world: freeze the segment's world anchor A_world = E(T) o Offset. */
            Rig world = this.clip.segmentWorldAnchor(this.segment, frames);

            BaseValue.edit(this.clip, (c) ->
            {
                this.segment.mode.set(MovableCameraClip.ANCHOR_WORLD);
                this.segment.setOffset(world);
                this.segment.entity.set("");
            });
        }
        else
        {
            /* World -> character: O = E(T)^-1 o A_world(T), via the shared no-jump conversion. */
            String entityId = this.segment.entity.get();
            Replay replay = entityId == null || entityId.isEmpty() || this.film == null
                ? null
                : this.film.replays.getById(entityId);

            if (replay == null && this.film != null && !this.film.replays.getList().isEmpty())
            {
                replay = this.film.replays.getList().get(0);
            }

            if (replay == null || !this.clip.rebindSegmentToCharacter(this.segment, replay.getId(), frames, this.segment.followPitch.get()))
            {
                this.refreshLabels();

                return;
            }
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
                float segTime = this.referenceTime();
                MovableCameraClip.FrameLookup frames = MovableCameraClip.curveFrames(this.film, this.clip.tick.get() + segTime);

                if (!this.clip.rebindSegmentToCharacter(this.segment, id, frames, this.segment.followPitch.get()))
                {
                    this.refreshLabels();

                    return;
                }

                this.refreshLabels();

                if (this.onChanged != null)
                {
                    this.onChanged.run();
                }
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
            Point current = value.get();

            value.set(new Point(
                axis == 0 ? v : current.x,
                axis == 1 ? v : current.y,
                axis == 2 ? v : current.z
            ));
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
