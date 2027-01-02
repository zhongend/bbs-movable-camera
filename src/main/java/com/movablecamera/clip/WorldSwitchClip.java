package com.movablecamera.clip;

import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueInt;
import mchorse.bbs_mod.utils.clips.ClipContext;

import java.util.function.Consumer;

/** A timeline cue. Evaluating a camera (including thumbnails, paths and exports) never runs a cue. */
public final class WorldSwitchClip extends CameraClip
{
    public static final Link LINK = new Link("movablecamera", "world_switch");
    public static final int BLACK = 0, WHITE = 1, FREEZE = 2;
    public static Consumer<WorldSwitchClip> defaults = clip -> {};

    public final ValueString world = new ValueString("world", "");
    public final ValueString film = new ValueString("film", "");
    public final ValueInt start = new ValueInt("start", 0, 0, Integer.MAX_VALUE);
    public final ValueBoolean autoplay = new ValueBoolean("autoplay", true);
    public final ValueInt effect = new ValueInt("effect", BLACK, BLACK, FREEZE);
    public final ValueInt out = new ValueInt("out", 10, 0, 1200);
    public final ValueInt hold = new ValueInt("hold", 0, 0, 1200);
    public final ValueInt in = new ValueInt("in", 10, 0, 1200);
    public final ValueBoolean smooth = new ValueBoolean("smooth", true);

    public WorldSwitchClip()
    {
        add(world);
        add(film);
        add(start);
        add(autoplay);
        add(effect);
        add(out);
        add(hold);
        add(in);
        add(smooth);
    }

    /* UIClips calls this only for a new clip. Never reinterpret saved values on load or copy. */
    @Override public void fromCamera(Camera camera) { defaults.accept(this); }

    @Override protected WorldSwitchClip create() { return new WorldSwitchClip(); }

    @Override protected void applyClip(ClipContext context, Position position) {}
}
