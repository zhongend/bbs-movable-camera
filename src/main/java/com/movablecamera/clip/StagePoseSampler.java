package com.movablecamera.clip;

import com.movablecamera.core.Vec3;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;

/**
 * Render-pose sampling for the placement stage's temporary character entities.
 *
 * <p>Separates animation simulation (entity/form tick updates, which must keep running for limb
 * motion and keep their real velocity) from render pose sampling at the continuous preview time.
 * After sampling the seven spatial channels at the exact fractional tick, every previous-pose field
 * is set equal to the current sampled field (the same approach BBS's FilmEditorController uses for
 * fractional scrubbing). BBS's renderer interpolates {@code lerp(prev, cur, transition)}, so with
 * {@code prev == cur} the rendered position, yaw, pitch, headYaw and bodyYaw are exactly the sampled
 * pose at {@code sample} for any transition, never one tick behind.</p>
 *
 * <p>Never applies client actions or replays formal actor states.</p>
 */
public final class StagePoseSampler
{
    private StagePoseSampler()
    {}

    /** Spatial channel bundle so production passes Replay's channels and tests pass plain channels. */
    public record Channels(
        KeyframeChannel<Double> x,
        KeyframeChannel<Double> y,
        KeyframeChannel<Double> z,
        KeyframeChannel<Double> yaw,
        KeyframeChannel<Double> pitch,
        KeyframeChannel<Double> headYaw,
        KeyframeChannel<Double> bodyYaw
    )
    {}

    public static Channels channelsOf(Replay replay)
    {
        return new Channels(
            replay.keyframes.x,
            replay.keyframes.y,
            replay.keyframes.z,
            replay.keyframes.yaw,
            replay.keyframes.pitch,
            replay.keyframes.headYaw,
            replay.keyframes.bodyYaw
        );
    }

    /**
     * Writes the exact fractional spatial pose (plus {@code delta}) and synchronizes all previous
     * fields to it. Call after {@code keyframes.apply} (which fills non-spatial channels) so that
     * pose and camera-reference curves agree at the exact same fractional tick.
     */
    public static void applySpatialAndSync(Channels c, float sample, IEntity entity, Vec3 delta)
    {
        if (c == null || entity == null)
        {
            return;
        }

        double dx = delta == null ? 0D : delta.x;
        double dy = delta == null ? 0D : delta.y;
        double dz = delta == null ? 0D : delta.z;

        double x = c.x().interpolate(sample) + dx;
        double y = c.y().interpolate(sample) + dy;
        double z = c.z().interpolate(sample) + dz;
        float yaw = c.yaw().interpolate(sample).floatValue();
        float pitch = c.pitch().interpolate(sample).floatValue();
        float headYaw = c.headYaw().interpolate(sample).floatValue();
        float bodyYaw = c.bodyYaw().interpolate(sample).floatValue();

        entity.setPosition(x, y, z);
        entity.setYaw(yaw);
        entity.setPitch(pitch);
        entity.setHeadYaw(headYaw);
        entity.setBodyYaw(bodyYaw);

        /* Previous == current: BBS render lerp(prev, cur, transition) collapses to exact cur. */
        entity.setPrevX(x);
        entity.setPrevY(y);
        entity.setPrevZ(z);
        entity.setPrevYaw(yaw);
        entity.setPrevPitch(pitch);
        entity.setPrevHeadYaw(headYaw);
        entity.setPrevBodyYaw(bodyYaw);
    }
}
