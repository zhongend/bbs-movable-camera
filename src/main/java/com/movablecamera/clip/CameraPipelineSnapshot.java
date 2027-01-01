package com.movablecamera.clip;

import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.clips.modifiers.EntityClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.factory.IFactory;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Isolated camera-pipeline snapshot: holds deep copies of camera clips inside its own {@link Clips}
 * container and its own {@link CameraClipContext}. Evaluating through this snapshot runs BBS's real
 * layer pipeline ({@code CameraClipContext.apply} -> {@code CameraClip.apply} with envelope and
 * additive handling) without ever invoking {@code apply} on a formal film's live {@link Clip} objects
 * (so {@code MovableCameraClip.underneath/evaluated}, {@code DragClip.cached/prevX}, {@code MathClip}
 * value fields and other runtime caches on the formal film are never touched).
 *
 * <p>Character frames for {@code context.entities} come from a supplied {@link MovableCameraClip.FrameLookup}
 * at the evaluated film time; proxy entities mirror current and previous fields to that exact pose so
 * BBS modifiers ({@code LookClip}, {@code OrbitClip}) and {@code contextLookup} read the exact fractional
 * pose for any interpolation fraction.</p>
 *
 * <p>One snapshot is meant to be reused for a whole sampling task (e.g. one trajectory curve), sampling
 * in ascending time order when clips depend on history.</p>
 */
public final class CameraPipelineSnapshot
{
    private final Clips isolated;
    private final CameraClipContext context;
    private final IdentityHashMap<Clip, Clip> copyBySource = new IdentityHashMap<>();
    private final Set<String> knownEntityIds = new LinkedHashSet<>();
    private final Map<String, double[]> proxyStates = new LinkedHashMap<>();
    private final Map<String, IEntity> proxyEntities = new LinkedHashMap<>();

    public CameraPipelineSnapshot(Clips source, IFactory<Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> factory)
    {
        IFactory<Clip, mchorse.bbs_mod.camera.clips.ClipFactoryData> f = factory != null
            ? factory
            : source != null ? source.getFactory() : null;

        this.isolated = new Clips("mc_camera_snapshot", f);
        this.context = new CameraClipContext();
        this.context.clips = this.isolated;

        if (source != null)
        {
            for (Clip clip : source.get())
            {
                if (clip instanceof CameraClip)
                {
                    Clip copy = clip.copy();

                    this.isolated.addClip(copy);
                    this.copyBySource.put(clip, copy);
                    this.trackIds(copy);
                }
            }
        }
    }

    /** Isolated container; clips added here must already be detached copies owned by the snapshot. */
    public Clips getIsolatedClips()
    {
        return this.isolated;
    }

    /** Returns the isolated copy of a source clip copied in the constructor, or null. */
    public Clip copyOf(Clip sourceClip)
    {
        return sourceClip == null ? null : this.copyBySource.get(sourceClip);
    }

    /** Registers character ids referenced by an isolated clip so entity proxies cover it. */
    public void trackIds(Clip isolatedClip)
    {
        if (isolatedClip instanceof MovableCameraClip mc)
        {
            this.knownEntityIds.addAll(mc.referencedCharacterIds());
        }

        if (isolatedClip instanceof EntityClip ec)
        {
            String id = ec.selector.get();

            if (id != null && !id.isEmpty())
            {
                this.knownEntityIds.add(id);
            }
        }
    }

    /**
     * Shared clip-pipeline time mapping: maps a clip-local time (possibly fractional or at the
     * exclusive end boundary) to integer context ticks and transition fraction. Kept identical to
     * BBS's evaluation semantics so trajectory paths and live playback agree at keys and at clip end.
     */
    public static float[] ticksAndFraction(float clipStartTick, float clipDuration, float localTime)
    {
        float filmTime = clipStartTick + localTime;
        int tick = (int) Math.floor(filmTime);
        float frac = filmTime - tick;

        if (clipDuration > 0F && filmTime >= clipStartTick + clipDuration)
        {
            tick = (int) clipStartTick + (int) Math.ceil(clipDuration) - 1;
            frac = filmTime - tick;

            if (frac > 1F)
            {
                frac = 1F;
            }
        }

        return new float[] {tick, frac};
    }

    /**
     * Evaluates the isolated camera pipeline at {@code (ticks, frac)}.
     *
     * @param initial              starting position (null = default Position)
     * @param frames               character frame lookup at the evaluated film time (may be null)
     * @param maxLayer             highest layer applied (matching ascending layer order)
     * @param selfCopyForBoundary  optional isolated target copy exempt from the maxLayer stop (or null)
     */
    public Position evaluate(int ticks, float frac, Position initial, MovableCameraClip.FrameLookup frames, int maxLayer, Clip selfCopyForBoundary)
    {
        this.context.setup(ticks, frac);
        this.syncEntities(frames);

        Position position = new Position();

        if (initial != null)
        {
            position.copy(initial);
        }

        for (Clip clip : this.isolated.getClips(ticks))
        {
            if (clip.layer.get() > maxLayer && clip != selfCopyForBoundary)
            {
                break;
            }

            this.context.apply(clip, position);
        }

        return position;
    }

    /** Full-pipeline pose at filmTime starting from the given initial Position. */
    public com.movablecamera.core.Rig evaluatePose(float filmTime, Position initial, MovableCameraClip.FrameLookup frames)
    {
        int ticks = (int) Math.floor(filmTime);
        float frac = filmTime - ticks;
        Position position = this.evaluate(ticks, frac, initial, frames, Integer.MAX_VALUE, null);

        return MovableCameraClip.poseOf(position);
    }

    private void syncEntities(MovableCameraClip.FrameLookup frames)
    {
        for (String id : this.knownEntityIds)
        {
            com.movablecamera.core.Rig frame = frames == null ? null : frames.frame(id, true);

            if (frame == null)
            {
                this.context.entities.remove(id);
                continue;
            }

            double[] state = this.proxyStates.get(id);

            if (state == null)
            {
                state = new double[8];
                this.proxyStates.put(id, state);

                IEntity proxy = createProxy(state);
                this.proxyEntities.put(id, proxy);
            }

            state[0] = frame.x;
            state[1] = frame.y;
            state[2] = frame.z;
            state[3] = frame.yaw - 180D;
            state[4] = frame.pitch;
            state[5] = state[3];
            state[6] = state[3];
            state[7] = frame.roll;

            this.context.entities.put(id, this.proxyEntities.get(id));
        }
    }

    private static IEntity createProxy(double[] state)
    {
        InvocationHandler handler = new InvocationHandler()
        {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args)
            {
                String name = method.getName();

                switch (name)
                {
                    case "getX":
                    case "getPrevX":
                        return state[0];
                    case "getY":
                    case "getPrevY":
                        return state[1];
                    case "getZ":
                    case "getPrevZ":
                        return state[2];
                    case "getYaw":
                    case "getPrevYaw":
                    case "getHeadYaw":
                    case "getPrevHeadYaw":
                    case "getBodyYaw":
                    case "getPrevBodyYaw":
                        return (float) state[3];
                    case "getPitch":
                    case "getPrevPitch":
                        return (float) state[4];
                    case "getRoll":
                    case "getPrevRoll":
                        return (float) state[7];
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    case "toString":
                        return "IsolatedEntityProxy";
                    default:
                        break;
                }

                Class<?> ret = method.getReturnType();

                if (ret == boolean.class) return Boolean.FALSE;
                if (ret == int.class) return 0;
                if (ret == float.class) return 0F;
                if (ret == double.class) return 0D;
                if (ret == long.class) return 0L;
                if (ret == short.class) return (short) 0;
                if (ret == byte.class) return (byte) 0;
                if (ret == char.class) return (char) 0;

                if (name.equals("getPos"))
                {
                    return new net.minecraft.util.math.Vec3d(state[0], state[1], state[2]);
                }

                return null;
            }
        };

        return (IEntity) Proxy.newProxyInstance(IEntity.class.getClassLoader(), new Class<?>[] {IEntity.class}, handler);
    }

    /** Convenience: copies an isolated list of clips (never mutates inputs). */
    public static List<Clip> copyClips(List<Clip> clips)
    {
        List<Clip> out = new ArrayList<>();

        if (clips != null)
        {
            for (Clip c : clips)
            {
                if (c != null)
                {
                    out.add(c.copy());
                }
            }
        }

        return out;
    }
}
