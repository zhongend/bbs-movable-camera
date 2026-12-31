package com.movablecamera.client;

import com.movablecamera.clip.MovableCameraClip;
import com.movablecamera.core.Rig;
import com.movablecamera.core.RigMath;
import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.data.Point;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.camera.values.ValuePoint;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UIKeyframeClip;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIListOverlayPanel;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.clips.ClipContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Properties panel of {@link MovableCameraClip}. Everything a stock keyframe clip has is inherited
 * (channels, envelope, additive toggle, the keyframe editor); this adds the anchor section that
 * makes the whole layer movable and lets it ride a replay entity.
 */
public class UIMovableCameraClip extends UIKeyframeClip
{
    private UISection anchorSection;
    private UICirculate mode;
    private UIButton entityButton;
    private UIToggle followPitch;
    private UIButton rebaseButton;
    private UIButton resetButton;

    public UIMovableCameraClip(MovableCameraClip clip, IUIClipsDelegate editor)
    {
        super(clip, editor);
    }

    @Override
    protected void registerPanels()
    {
        super.registerPanels();

        this.anchorSection = this.buildAnchorSection();
        this.panels.add(this.anchorSection);
    }

    private UISection buildAnchorSection()
    {
        /* this.clip is assigned by UIClip's constructor before registerPanels() runs. */
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        /* The mode switch is a change of reference frame, not a reset: onModeChanged converts the
         * anchor so the layer keeps its world pose at the cursor tick. */
        this.mode = new UICirculate((b) -> this.onModeChanged(b.getValue()));
        this.mode.addLabel(MCKeys.MODE_WORLD);
        this.mode.addLabel(MCKeys.MODE_ENTITY);

        this.entityButton = new UIButton(MCKeys.ENTITY_NONE, (b) -> this.openEntityPicker());
        this.entityButton.tooltip(MCKeys.ENTITY_SELECT_TOOLTIP);

        this.followPitch = this.toggle(MCKeys.FOLLOW_PITCH, clip.followPitch);
        this.followPitch.tooltip(MCKeys.FOLLOW_PITCH_TOOLTIP);

        UITrackpad x = this.pointTrackpad(clip.anchorPos, 0);
        UITrackpad y = this.pointTrackpad(clip.anchorPos, 1);
        UITrackpad z = this.pointTrackpad(clip.anchorPos, 2);

        x.tooltip(MCKeys.ANCHOR_POS_X);
        y.tooltip(MCKeys.ANCHOR_POS_Y);
        z.tooltip(MCKeys.ANCHOR_POS_Z);
        UITrackpad yaw = this.trackpad(clip.anchorYaw);
        UITrackpad pitch = this.trackpad(clip.anchorPitch);
        UITrackpad roll = this.trackpad(clip.anchorRoll);

        yaw.tooltip(MCKeys.ANCHOR_YAW);
        pitch.tooltip(MCKeys.ANCHOR_PITCH);
        roll.tooltip(MCKeys.ANCHOR_ROLL);

        this.rebaseButton = new UIButton(MCKeys.BTN_REBASE, (b) -> this.rebaseToCamera());
        this.rebaseButton.tooltip(MCKeys.BTN_REBASE_TOOLTIP);

        this.resetButton = new UIButton(MCKeys.BTN_RESET, (b) -> this.resetAnchor());
        this.resetButton.tooltip(MCKeys.BTN_RESET_TOOLTIP);

        /* Initial visibility before the first fillData() call. */
        boolean entityMode = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;

        this.entityButton.setVisible(entityMode);
        this.followPitch.setVisible(entityMode);
        this.rebaseButton.setVisible(!entityMode);

        return this.section(
            MCKeys.SECTION_ANCHOR,
            this.mode,
            this.entityButton,
            this.followPitch,
            UI.row(x, y, z),
            UI.row(yaw, pitch, roll),
            UI.row(this.rebaseButton, this.resetButton)
        );
    }

    /** A trackpad editing one component of a {@link ValuePoint}, undo/selection aware. */
    private UITrackpad pointTrackpad(ValuePoint point, int axis)
    {
        UITrackpad trackpad = new UITrackpad((v) -> this.editor.editMultiple(point, (value) ->
        {
            Point p = value.get();

            if (axis == 0) p.x = v;
            else if (axis == 1) p.y = v;
            else p.z = v;

            value.set(p);
        }));

        return this.bind(trackpad, () ->
        {
            Point p = point.get();

            trackpad.setValue(axis == 0 ? p.x : axis == 1 ? p.y : p.z);
        });
    }

    @Override
    public void fillData()
    {
        super.fillData();

        MovableCameraClip clip = (MovableCameraClip) this.clip;
        boolean entityMode = clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY;

        this.mode.setValue(entityMode ? MovableCameraClip.ANCHOR_ENTITY : MovableCameraClip.ANCHOR_WORLD);
        this.entityButton.label = IKey.constant(this.entityLabel(clip.anchorEntity.get()));
        this.entityButton.setVisible(entityMode);
        this.followPitch.setVisible(entityMode);
        this.rebaseButton.setVisible(!entityMode);
    }

    private String entityLabel(String id)
    {
        if (id == null || id.isEmpty())
        {
            return MCKeys.ENTITY_NONE.get();
        }

        Film film = this.editor.getFilm();

        if (film != null)
        {
            Replay replay = film.replays.getById(id);

            if (replay != null)
            {
                return replay.getName();
            }
        }

        return "#" + id;
    }

    private ClipContext clipContext()
    {
        if (this.editor instanceof UIClipsPanel panel)
        {
            return panel.filmPanel.getRunner().getContext();
        }

        return null;
    }

    /**
     * Anchor pose to pull a world-space key back into the layer frame. Prefers the live entity
     * from the runner context; falls back to the bound replay's own curve at the cursor when the
     * entity map is not populated yet, so keying a character-referenced layer never silently uses
     * the raw offset as a world anchor.
     */
    private Rig anchorForKeying(MovableCameraClip clip, ClipContext context)
    {
        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = clip.anchorEntity.get();
            boolean live = context instanceof mchorse.bbs_mod.camera.clips.CameraClipContext cameraContext
                && id != null && cameraContext.entities.containsKey(id);
            Replay replay = this.boundReplay(this.editor.getFilm(), id);

            if (!live && replay != null)
            {
                Rig frame = MovableCameraClip.replayEntityFrame(replay, this.editor.getCursor(), clip.followPitch.get());

                return RigMath.compose(frame, clip.anchorOffset());
            }
        }

        return clip.anchorWorld(context);
    }

    /* ------------------------------------------------------------ actions */

    private void openEntityPicker()
    {
        UIContext context = this.getContext();
        Film film = this.editor.getFilm();

        if (context == null || film == null)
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
                /* Picking a character switches the reference while keeping the layer's world
                 * anchor pose at the cursor tick — the camera does not jump. */
                this.rebindToCharacter(id);
                this.fillData();
            }
        });

        for (Replay replay : film.replays.getList())
        {
            String label = replay.getName() + "  (" + replay.getId() + ")";

            byLabel.put(label, replay.getId());
            picker.addValues(Collections.singletonList(label));
        }

        UIOverlay.addOverlay(context, picker, 280, 0.55F);
    }

    private void notify(String key, boolean error)
    {
        UIContext context = this.getContext();

        if (context == null)
        {
            return;
        }

        if (error)
        {
            context.notifyError(IKey.constant(key));
        }
        else
        {
            context.notifySuccess(IKey.constant(key));
        }
    }

    /**
     * Moves the layer's pivot to the current camera while keeping the world path unchanged:
     * every local key is re-expressed in the new anchor frame. The anchor lands on the camera's
     * position with zero rotation, so anchoring later edits to the camera is a no-op for the shot.
     */
    private void rebaseToCamera()
    {
        Camera camera = this.editor.getCamera();

        if (camera == null)
        {
            return;
        }

        MovableCameraClip clip = (MovableCameraClip) this.clip;
        Rig target = MovableCameraClip.poseOf(new Position(camera));

        BaseValue.edit(clip, (c) -> clip.rebaseAnchor(this.clipContext(), target));

        this.fillData();
        this.notify(MCKeys.MSG_REBASED.get(), false);
    }

    private Replay boundReplay(Film film, String id)
    {
        return film == null || id == null || id.isEmpty() ? null : film.replays.getById(id);
    }

    /**
     * The layer anchor's world pose at the cursor tick, evaluated from the clip's own data and the
     * bound replay's keyframe curves (no live entity map required).
     */
    private Rig anchorWorldAtCursor(MovableCameraClip clip)
    {
        Rig offset = clip.anchorOffset();

        if (clip.anchorMode.get() == MovableCameraClip.ANCHOR_ENTITY)
        {
            Replay replay = this.boundReplay(this.editor.getFilm(), clip.anchorEntity.get());

            if (replay != null)
            {
                Rig frame = MovableCameraClip.replayEntityFrame(replay, this.editor.getCursor(), clip.followPitch.get());

                return RigMath.compose(frame, offset);
            }
        }

        return offset;
    }

    private static void setAnchorValues(MovableCameraClip clip, Rig rig)
    {
        clip.anchorPos.set(new Point(rig.x, rig.y, rig.z));
        clip.anchorYaw.set(rig.yaw);
        clip.anchorPitch.set(rig.pitch);
        clip.anchorRoll.set(rig.roll);
    }

    /**
     * Re-roots a character-referenced layer on {@code entityId} while keeping its world anchor pose
     * at the cursor tick: {@code O_new = E_new(t)^-1 o A_world(t)}. This is the no-jump conversion
     * from world mode to character reference and the no-jump way to re-shoot the same framing with
     * another character.
     */
    private void rebindToCharacter(String entityId)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        Film film = this.editor.getFilm();
        Replay target = this.boundReplay(film, entityId);

        if (target == null)
        {
            this.notify(MCKeys.MSG_ENTITY_MISSING.get(), true);

            return;
        }

        Rig worldBefore = this.anchorWorldAtCursor(clip);
        Rig frame = MovableCameraClip.replayEntityFrame(target, this.editor.getCursor(), clip.followPitch.get());
        Rig offset = RigMath.relative(frame, worldBefore);

        BaseValue.edit(clip, (c) ->
        {
            clip.anchorMode.set(MovableCameraClip.ANCHOR_ENTITY);
            clip.anchorEntity.set(entityId);
            clip.anchorSlot.set(0);
            setAnchorValues(clip, offset);
        });
    }

    /**
     * Reference-frame change. Both directions are chosen so the layer's world anchor pose at the
     * cursor tick stays continuous:
     * <ul>
     *   <li>world -> character: {@code O = E(t)^-1 o A_world(t)} (if a character is already chosen;
     *       otherwise the anchor falls back to the world pose until a character is picked, and
     *       picking one performs the same conversion);</li>
     *   <li>character -> world: {@code A_world = E(t) o O}.</li>
     * </ul>
     */
    private void onModeChanged(int newMode)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        int oldMode = clip.anchorMode.get();

        if (newMode == oldMode)
        {
            this.fillData();

            return;
        }

        if (newMode == MovableCameraClip.ANCHOR_ENTITY)
        {
            String id = clip.anchorEntity.get();

            if (this.boundReplay(this.editor.getFilm(), id) != null)
            {
                this.rebindToCharacter(id);
            }
            else
            {
                /* No character yet: the layer keeps its world pose (anchorWorld falls back to the
                 * offset while no entity is bound) and the next character pick converts it. */
                BaseValue.edit(clip, (c) -> clip.anchorMode.set(MovableCameraClip.ANCHOR_ENTITY));
            }
        }
        else
        {
            Rig worldAtCursor = this.anchorWorldAtCursor(clip);

            BaseValue.edit(clip, (c) ->
            {
                clip.anchorMode.set(MovableCameraClip.ANCHOR_WORLD);
                clip.anchorSlot.set(0);
                setAnchorValues(clip, worldAtCursor);
            });
        }

        this.fillData();
    }

    private void resetAnchor()
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;

        BaseValue.edit(clip, (c) ->
        {
            clip.anchorPos.set(new Point(0, 0, 0));
            clip.anchorYaw.set(0D);
            clip.anchorPitch.set(0D);
            clip.anchorRoll.set(0D);
        });

        this.fillData();
        this.notify(MCKeys.MSG_RESET.get(), false);
    }

    /* ------------------------------------------------------------ world -> local keying */

    @Override
    public void editClip(Position position)
    {
        MovableCameraClip clip = (MovableCameraClip) this.clip;
        ClipContext clipContext = this.clipContext();
        UIContext context = this.getContext();
        float tick = this.editor.getKeyframeCursor(context == null ? 0F : context.getTransition()) - clip.tick.get();
        float factor = clip.envelope.factorEnabled(clip.duration.get(), tick);

        Rig anchor = this.anchorForKeying(clip, clipContext);

        if (clip.additive.get())
        {
            Position underneath = clip.getUnderneath();

            if (underneath == null || tick <= 0F || factor == 0F || !clip.enabled.get())
            {
                return;
            }

            /* World delta -> local delta: rotate the offset vector back by the anchor. */
            Vec3 delta = RigMath.vector(RigMath.inverse(anchor), new Vec3(
                position.point.x - underneath.point.x,
                position.point.y - underneath.point.y,
                position.point.z - underneath.point.z
            ));

            this.insertAdditiveKeyframe(tick, clip.x, delta.x / factor);
            this.insertAdditiveKeyframe(tick, clip.y, delta.y / factor);
            this.insertAdditiveKeyframe(tick, clip.z, delta.z / factor);
            this.insertAdditiveKeyframe(tick, clip.yaw, (position.angle.yaw - underneath.angle.yaw) / factor);
            this.insertAdditiveKeyframe(tick, clip.pitch, (position.angle.pitch - underneath.angle.pitch) / factor);
            this.insertAdditiveKeyframe(tick, clip.roll, (position.angle.roll - underneath.angle.roll) / factor);
            this.insertAdditiveKeyframe(tick, clip.fov, (position.angle.fov - underneath.angle.fov) / factor);

            return;
        }

        /* The key equation in the other direction: Local = Anchor^-1 o World. */
        Position local = new Position();
        Rig localRig = RigMath.relative(anchor, MovableCameraClip.poseOf(position));

        local.point.set(localRig.x, localRig.y, localRig.z);
        local.angle.set((float) localRig.yaw, (float) localRig.pitch, (float) localRig.roll, position.angle.fov);

        if (!clip.distance.isEmpty())
        {
            double distance = clip.distance.interpolate(tick);

            if (distance != 0D)
            {
                org.joml.Vector3f rotation = mchorse.bbs_mod.utils.joml.Matrices.rotation(
                    mchorse.bbs_mod.utils.MathUtils.toRad(local.angle.pitch),
                    mchorse.bbs_mod.utils.MathUtils.toRad(-local.angle.yaw - 180)
                );

                local.point.x -= rotation.x * distance;
                local.point.y -= rotation.y * distance;
                local.point.z -= rotation.z * distance;
            }
        }

        this.insertKeyframe(tick, clip.x, local.point.x);
        this.insertKeyframe(tick, clip.y, local.point.y);
        this.insertKeyframe(tick, clip.z, local.point.z);
        this.insertKeyframe(tick, clip.yaw, local.angle.yaw);
        this.insertKeyframe(tick, clip.pitch, local.angle.pitch);
        this.insertKeyframe(tick, clip.roll, local.angle.roll);
        this.insertKeyframe(tick, clip.fov, local.angle.fov);
    }

    private void insertKeyframe(float tick, mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> channel, double value)
    {
        mchorse.bbs_mod.utils.keyframes.KeyframeSegment<Double> segment = channel.findSegment(tick);
        int insert = channel.insert(tick, value);

        if (segment != null)
        {
            channel.get(insert).copyOverExtra(segment.a);
        }
    }

    private void insertAdditiveKeyframe(float tick, mchorse.bbs_mod.utils.keyframes.KeyframeChannel<Double> channel, double offset)
    {
        double reference = channel.isEmpty() ? 0D : channel.interpolate(0F);
        boolean hasZero = false;

        for (int i = 0; i < channel.getKeyframes().size(); i++)
        {
            if (channel.getKeyframes().get(i).getTick() == 0F)
            {
                hasZero = true;

                break;
            }
        }

        if (!hasZero)
        {
            this.insertKeyframe(0F, channel, reference);
        }

        this.insertKeyframe(tick, channel, reference - offset);
    }
}
